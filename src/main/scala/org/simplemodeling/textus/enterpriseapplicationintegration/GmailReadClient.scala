package org.simplemodeling.textus.enterpriseapplicationintegration

import cats.{Id, Monad}
import cats.data.EitherT
import cats.syntax.all.*
import io.circe.{Decoder, Json}
import java.net.{URI, URLEncoder}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.Instant
import java.util.{Base64, Locale}
import javax.mail.internet.{ContentType, InternetAddress}
import scala.util.Try

/** Gmail acquisition through an authenticated, bounded GET transport. */
/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class GmailReadClient(transport: GmailReadClient.Transport) {
  import GmailReadClient.*

  private val _client = new Program[Id](_acquire)

  private[enterpriseapplicationintegration] def _program[F[_]: Monad]: Program[F] =
    new Program[F]((source, request) => Monad[F].pure(_acquire(source, request)))

  private def _acquire(source: GmailSource, request: Request): Either[Error, Json] = {
    val (path, parameters, maxbytes) = request match {
      case Request.ListMessages(after, before, size, token, limit) =>
        ("messages", Vector("maxResults" -> size.toString, "q" -> s"after:$after before:$before",
          "includeSpamTrash" -> "true", "fields" -> "messages(id,threadId),nextPageToken") ++
          token.toVector.map("pageToken" -> _), limit)
      case Request.ThreadMetadata(id, limit) =>
        (s"threads/$id", Vector("format" -> "metadata", "metadataHeaders" -> "From",
          "metadataHeaders" -> "To", "metadataHeaders" -> "Cc",
          "fields" -> "id,messages(id,threadId,internalDate,payload(headers))"), limit)
      case Request.MessageOriginal(id, limit) =>
        (s"messages/$id", Vector("format" -> "full", "fields" -> "id,threadId,internalDate,payload"), limit)
    }
    val query = parameters.map { case (name, value) => s"$name=${URLEncoder.encode(value, UTF_8)}" }.mkString("&")
    val uri = URI.create(s"https://gmail.googleapis.com/gmail/v1/users/me/$path?$query")
    transport.get(source, uri, maxbytes).flatMap { response =>
      if (response.length > maxbytes) Left(Error.BudgetExceeded)
      else _decode_json(new String(response, UTF_8))
    }
  }

  def list(source: GmailSource, conditions: GmailConditions, pageSize: Int, pageToken: Option[String]): Either[Error, Page] =
    _client.list(source, conditions, pageSize, pageToken).value

  def findEligibleThreads(source: GmailSource, conditions: GmailConditions, pageSize: Int,
      pageToken: Option[String]): Either[Error, ThreadPage] =
    _client.findEligibleThreads(source, conditions, pageSize, pageToken).value

  def selectThread(source: GmailSource, threadId: String, conditions: GmailConditions): Either[Error, GmailSourceAdapter.Selection] =
    _client.selectThread(source, threadId, conditions).value

  def readOriginal(source: GmailSource, selection: GmailSourceAdapter.Selection, messageId: String,
      conditions: GmailConditions, maxOriginalBytes: Long): Either[Error, Original] =
    _client.readOriginal(source, selection, messageId, conditions, maxOriginalBytes).value
}

object GmailReadClient {
  /** Closed acquisition operations; native consumers never translate an arbitrary URI. */
  private[enterpriseapplicationintegration] enum Request {
    case ListMessages(after: Long, before: Long, size: Int, token: Option[String], limit: Int)
    case ThreadMetadata(id: String, limit: Int)
    case MessageOriginal(id: String, limit: Int)
  }

  private[enterpriseapplicationintegration] def _decode_json(json: String): Either[Error, Json] =
    io.circe.parser.parse(json).left.map(_ => Error.InvalidResponse)

  /** Shared acquisition/validation pipeline, with transport errors left in the owning effect. */
  private[enterpriseapplicationintegration] final class Program[F[_]: Monad](
      acquire: (GmailSource, Request) => F[Either[Error, Json]]) {
    def list(source: GmailSource, conditions: GmailConditions, pageSize: Int, pageToken: Option[String])
        : EitherT[F, Error, Page] = for {
      _ <- _local(Either.cond(pageSize >= 1 && pageSize <= 500 &&
        !pageToken.exists(token => token.isEmpty || token.length > 2048), (), Error.InvalidRequest))
      body <- EitherT(acquire(source, Request.ListMessages(conditions.startInclusive.minusSeconds(1).getEpochSecond,
        conditions.cutoffExclusive.plusSeconds(1).getEpochSecond, pageSize, pageToken, 1024 * 1024)))
      page <- _local(_page(body, pageSize, pageToken))
    } yield page

    def findEligibleThreads(source: GmailSource, conditions: GmailConditions, pageSize: Int, pageToken: Option[String])
        : EitherT[F, Error, ThreadPage] = for {
      page <- list(source, conditions, pageSize, pageToken)
      threadids: Vector[String] = page.messages.map[String](_.threadId)
      selections <- threadids.distinct.traverse { threadid =>
        selectThread(source, threadid, conditions).map(selection => threadid -> selection.eligible.nonEmpty)
      }
    } yield ThreadPage(selections.collect { case (threadid, true) => threadid }, page.nextPageToken)

    def selectThread(source: GmailSource, threadId: String, conditions: GmailConditions)
        : EitherT[F, Error, GmailSourceAdapter.Selection] = for {
      id <- _local(_identifier(threadId).left.map(_ => Error.InvalidRequest))
      response <- EitherT(acquire(source, Request.ThreadMetadata(id, 4 * 1024 * 1024)))
      selection <- _local(_selection(response, id, conditions))
    } yield selection

    def readOriginal(source: GmailSource, selection: GmailSourceAdapter.Selection, messageId: String,
        conditions: GmailConditions, maxOriginalBytes: Long): EitherT[F, Error, Original] = {
      val metadataoverhead = 1024L * 1024L
      val transportlimit = ((Int.MaxValue.toLong - 1L - metadataoverhead) / 4L) * 3L
      val bodylimit = math.min(maxOriginalBytes, transportlimit)
      val responsebound = ((bodylimit + 2L) / 3L) * 4L + metadataoverhead
      for {
        message <- _local(selection.eligible.find(_.messageId == messageId).toRight(Error.InvalidRequest))
        id <- _local(_identifier(message.messageId).left.map(_ => Error.InvalidRequest))
        selected <- _local(GmailSourceAdapter.selectThread(message.threadId, Vector(message),
          completeInventory = false, conditions = conditions).left.map(_ => Error.InvalidRequest))
        _ <- _local(Either.cond(selected.eligible.nonEmpty && bodylimit > 0, (), Error.InvalidRequest))
        response <- EitherT(acquire(source, Request.MessageOriginal(id, responsebound.toInt)))
        original <- _local(_original(response, message, bodylimit.toInt, selection.partial))
      } yield original
    }

    private def _local[A](result: Either[Error, A]): EitherT[F, Error, A] = EitherT.fromEither[F](result)
  }

  private def _page(body: Json, pagesize: Int, pagetoken: Option[String]): Either[Error, Page] = for {
    messages <- _read(body.hcursor.get[Option[Vector[Json]]]("messages"))
    token <- _read(body.hcursor.get[Option[String]]("nextPageToken"))
    items <- _traverse(messages.getOrElse(Vector.empty)) { message => for {
      id <- _read(message.hcursor.get[String]("id")).flatMap(_identifier)
      thread <- _read(message.hcursor.get[String]("threadId")).flatMap(_identifier)
    } yield ListedMessage(id, thread) }
    messageids: Vector[String] = items.map[String](_.messageId)
    _ <- Either.cond(items.size <= pagesize && messageids.distinct.size == items.size &&
      !token.exists(value => value.isEmpty || value.length > 2048 || pagetoken.contains(value)), (), Error.InvalidResponse)
  } yield Page(items, token)

  private def _selection(response: Json, id: String, conditions: GmailConditions): Either[Error, GmailSourceAdapter.Selection] = for {
    returned <- _read(response.hcursor.get[String]("id"))
    _ <- Either.cond(returned == id, (), Error.InvalidResponse)
    messages <- _read(response.hcursor.get[Vector[Json]]("messages"))
    decoded <- _traverse(messages)(_metadata)
    selected <- GmailSourceAdapter.selectThread(id, decoded, completeInventory = true, conditions = conditions)
      .left.map(_ => Error.InvalidResponse)
  } yield selected

  private def _original(response: Json, message: GmailSourceAdapter.Metadata, bodylimit: Int,
      partial: Boolean): Either[Error, Original] = for {
    observed <- _metadata(response)
    _ <- Either.cond(observed == message, (), Error.SourceChanged)
    payload <- _read(response.hcursor.get[Json]("payload"))
    parts <- _body_parts(payload, bodylimit, depth = 0)
    _ <- Either.cond(parts.nonEmpty, (), Error.NoTextBody)
  } yield Original(observed, parts, partial)

  private def _metadata(body: Json): Either[Error, GmailSourceAdapter.Metadata] = for {
    id <- _read(body.hcursor.get[String]("id")).flatMap(_identifier)
    thread <- _read(body.hcursor.get[String]("threadId")).flatMap(_identifier)
    instant <- _read(body.hcursor.get[String]("internalDate")).flatMap(value =>
      Try(Instant.ofEpochMilli(value.toLong)).toEither.left.map(_ => Error.InvalidResponse))
    headers <- _read(body.hcursor.downField("payload").get[Vector[Header]]("headers"))
    from <- _addresses(headers, "From")
    to <- _addresses(headers, "To")
    cc <- _addresses(headers, "Cc")
  } yield GmailSourceAdapter.Metadata(id, thread, instant, from, to, cc)

  private def _addresses(headers: Vector[Header], name: String): Either[Error, Vector[String]] =
    Try {
      headers.filter(_.name.equalsIgnoreCase(name)).flatMap { header =>
        InternetAddress.parseHeader(header.value, true).toVector.flatMap { address =>
          if (address.isGroup) Option(address.getGroup(true)).toVector.flatMap(_.toVector)
          else Vector(address)
        }.map { address =>
          address.validate()
          address.getAddress
        }
      }
    }.toEither.left.map(_ => Error.InvalidResponse)

  private def _body_parts(payload: Json, budget: Int, depth: Int): Either[Error, Vector[BodyPart]] = {
    if (depth > 32) Left(Error.InvalidResponse)
    else {
      val cursor = payload.hcursor
      for {
        media <- _read(cursor.get[String]("mimeType")).map(_.toLowerCase(Locale.ROOT))
        filename <- _read(cursor.get[Option[String]]("filename"))
        headers <- _read(cursor.get[Option[Vector[Header]]]("headers")).map(_.getOrElse(Vector.empty))
        attachment = filename.exists(_.nonEmpty) || headers.exists(header =>
          header.name.equalsIgnoreCase("Content-Disposition") &&
            header.value.takeWhile(_ != ';').trim.equalsIgnoreCase("attachment"))
        parts <- if (attachment) Right(Vector.empty)
          else if (media.startsWith("multipart/")) _read(cursor.get[Vector[Json]]("parts")).flatMap { children =>
            children.foldLeft[Either[Error, Vector[BodyPart]]](Right(Vector.empty)) { (result, child) =>
              result.flatMap(previous =>
                _body_parts(child, budget - previous.map(_.bytes.size).sum, depth + 1).map(previous ++ _))
            }
          } else if (media == "text/plain" || media == "text/html") _text_part(payload, media, _declared_charset(media, headers), budget).map(Vector(_))
          else Right(Vector.empty)
      } yield parts
    }
  }

  private def _declared_charset(media: String, headers: Vector[Header]): Option[String] =
    headers.filter(_.name.equalsIgnoreCase("Content-Type")) match {
      case Vector(header) => Try(new ContentType(header.value)).toOption
        .filter(_.getBaseType.equalsIgnoreCase(media))
        .flatMap(value => Option(value.getParameter("charset")))
        .filter(BodyPart._is_charset_token)
      case _ => None
    }

  private def _text_part(payload: Json, media: String, charset: Option[String], budget: Int): Either[Error, BodyPart] = {
    val body = payload.hcursor.downField("body")
    for {
      size <- _read(body.get[Int]("size"))
      external <- _read(body.get[Option[String]]("attachmentId"))
      _ <- Either.cond(!external.exists(_.nonEmpty), (), Error.ExternalTextPart)
      _ <- Either.cond(size >= 0 && size <= budget, (), Error.BudgetExceeded)
      data <- _read(body.get[Option[String]]("data"))
      _ <- Either.cond(data.forall(_.length <= ((size.toLong + 2L) / 3L) * 4L), (), Error.InvalidResponse)
      octets <- Try(Base64.getUrlDecoder.decode(data.getOrElse(""))).toEither.left.map(_ => Error.InvalidResponse)
      _ <- Either.cond(octets.length == size, (), Error.InvalidResponse)
      part <- _read(payload.hcursor.get[Option[String]]("partId"))
    } yield BodyPart(part.getOrElse(""), media, octets.toVector, charset)
  }

  private def _identifier(value: String): Either[Error, String] =
    Either.cond(value.matches("[A-Za-z0-9_-]{1,256}"), value, Error.InvalidResponse)

  private def _read[A](value: Decoder.Result[A]): Either[Error, A] = value.left.map(_ => Error.InvalidResponse)

  private def _traverse[A, B](items: Vector[A])(f: A => Either[Error, B]): Either[Error, Vector[B]] =
    items.foldLeft[Either[Error, Vector[B]]](Right(Vector.empty))((result, item) =>
      result.flatMap(values => f(item).map(values :+ _)))

  /** The composition resolves the account/credential reference and binds read-only Gmail authorization. */
  trait Transport {
    def get(source: GmailSource, uri: URI, maxResponseBytes: Int): Either[Error, Array[Byte]]
  }

  enum Error {
    case InvalidRequest, InvalidResponse, Unavailable, NotAuthorized, BudgetExceeded, SourceChanged, NoTextBody, ExternalTextPart
  }

  final case class ThreadPage(threadIds: Vector[String], nextPageToken: Option[String]) {
    override def toString: String = "GmailThreadPage(<private>)"
  }

  final case class ListedMessage(messageId: String, threadId: String) {
    override def toString: String = "ListedMessage(<private>)"
  }

  final case class Page(messages: Vector[ListedMessage], nextPageToken: Option[String]) {
    override def toString: String = "GmailPage(<private>)"
  }

  final case class BodyPart(partId: String, mediaType: String, bytes: Vector[Byte],
      declaredCharset: Option[String] = None) {
    override def toString: String = "GmailBodyPart(<private>)"
  }

  object BodyPart {
    private[enterpriseapplicationintegration] def _is_charset_token(value: String): Boolean =
      value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")
  }

  final case class Original(message: GmailSourceAdapter.Metadata, parts: Vector[BodyPart], partialThread: Boolean) {
    override def toString: String = "GmailOriginal(<private>)"
  }

  private final case class Header(name: String, value: String)
  private object Header {
    given Decoder[Header] = Decoder.forProduct2("name", "value")(Header.apply)
  }
}
