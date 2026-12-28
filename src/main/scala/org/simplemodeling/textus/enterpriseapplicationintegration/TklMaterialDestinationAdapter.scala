package org.simplemodeling.textus.enterpriseapplicationintegration

import io.circe.Json
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.HexFormat

/** Prepare the existing Lake contribution from original selected Gmail body parts. */
/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
object TklMaterialDestinationAdapter {
  final case class OriginalResource(resourceId: String, mediaType: String, bytes: Vector[Byte]) {
    override def toString: String = "OriginalResource(<private>)"
  }

  final case class Delivery(
    requestId: String,
    expectedDestination: TklMaterialDestination,
    contribution: Json,
    originals: Vector[OriginalResource]
  ) {
    def expectation: Expectation = Expectation(requestId, expectedDestination, contribution)
    override def toString: String = "MaterialDelivery(<private>)"
  }

  final case class Expectation(requestId: String, expectedDestination: TklMaterialDestination, contribution: Json) {
    def declaredOriginals: Vector[Json] = contribution.hcursor.get[Vector[Json]]("originals").toOption.getOrElse(Vector.empty)

    def matches(original: OriginalResource): Boolean = declaredOriginals.exists { declared =>
      val fields = declared.hcursor
      fields.get[String]("resourceId").contains(original.resourceId) &&
        fields.get[String]("mediaType").contains(original.mediaType) &&
        fields.get[Long]("byteLength").contains(original.bytes.size.toLong) &&
        fields.downField("contentDigest").get[String]("value").contains(_digest(original.bytes.toArray))
    }

    private[enterpriseapplicationintegration] def _accepts_replay(observed: Expectation): Boolean = {
      val retainedcharset = contribution.hcursor.downField("provenance").downField("bodyCharsets").succeeded
      val originalprovenance = observed.contribution.hcursor.get[Json]("provenance").toOption
      (this: Expectation) == observed || (!retainedcharset && originalprovenance.exists { provenance =>
        val beforecharset = provenance.mapObject(_.remove("bodyCharsets"))
        val legacy = observed.contribution.mapObject(_.add("provenance", beforecharset))
        (this: Expectation) == (observed.copy(contribution = legacy): Expectation)
      })
    }

    override def toString: String = "MaterialDeliveryExpectation(<private>)"
  }

  enum Error {
    case InvalidOriginal, IneligibleOriginal, BudgetExceeded
  }

  /** selectionIdentity identifies the retained private selection and stays fixed on retry. */
  def prepare(
    binding: ExtractionConfiguration.GmailToLake,
    selectionIdentity: String,
    original: GmailReadClient.Original
  ): Either[Error, Delivery] = {
    val message = original.message
    val parts = original.parts
    val partids: Vector[String] = parts.map[String](_.partId)
    val mediatypes: Set[String] = Set("text/plain", "text/html")
    for {
      _ <- Either.cond(selectionIdentity.matches("[A-Za-z0-9_-]{1,128}") && parts.nonEmpty &&
        partids.distinct.size == parts.size &&
        parts.forall(part => mediatypes.contains(part.mediaType) &&
          part.declaredCharset.forall(GmailReadClient.BodyPart._is_charset_token)), (), Error.InvalidOriginal)
      selection <- GmailSourceAdapter.selectThread(message.threadId, Vector(message), completeInventory = false, conditions = binding.conditions)
        .left.map(_ => Error.InvalidOriginal)
      _ <- Either.cond(selection.eligible.nonEmpty, (), Error.IneligibleOriginal)
      _ <- Either.cond(parts.map(_.bytes.size.toLong).sum <= binding.limits.outputBytesTotal, (), Error.BudgetExceeded)
    } yield {
      val resources = parts.zipWithIndex.map { case (part, index) =>
        OriginalResource(s"body-$index", part.mediaType, part.bytes)
      }
      val charsets = resources.zip(parts).flatMap { case (resource, part) =>
        part.declaredCharset.map(value => resource.resourceId -> Json.fromString(value))
      }
      val provenance = Json.obj(
        "sourceKind" -> Json.fromString("gmail"),
        "messageId" -> Json.fromString(message.messageId),
        "threadId" -> Json.fromString(message.threadId),
        "threadCoverage" -> Json.fromString(if (original.partialThread) "partial" else "complete")
      )
      val contribution = Json.obj(
        "schema" -> Json.fromString("textus.material-contribution/1"),
        "title" -> Json.fromString("Gmail message"),
        "createdAt" -> Json.fromString(message.internalDate.toString),
        "classifications" -> Json.arr(),
        "provenance" -> (if (charsets.isEmpty) provenance
          else provenance.mapObject(_.add("bodyCharsets", Json.obj(charsets*)))),
        "originals" -> Json.fromValues(resources.zip(parts).map { case (resource, part) =>
          Json.obj(
            "resourceId" -> Json.fromString(resource.resourceId),
            "role" -> Json.fromString("body"),
            "mediaType" -> Json.fromString(resource.mediaType),
            "byteLength" -> Json.fromLong(resource.bytes.size.toLong),
            "sourceReference" -> Json.obj("partId" -> Json.fromString(part.partId)),
            "contentDigest" -> Json.obj("algorithm" -> Json.fromString("sha256"),
              "value" -> Json.fromString(_digest(resource.bytes.toArray)))
          )
        }),
        "documents" -> Json.arr()
      )
      Delivery(_request_id(binding, selectionIdentity, message.messageId), binding.destination, contribution, resources)
    }
  }

  private[enterpriseapplicationintegration] def _request_id(
    binding: ExtractionConfiguration.GmailToLake,
    selectionidentity: String,
    messageid: String
  ): String = {
    val fields = Vector(binding.source.accountRef, binding.identity, binding.revision.toString,
      binding.destination.scopeRef, selectionidentity, messageid)
    "gmail-" + _request_key(fields)
  }

  private def _request_key(fields: Vector[String]): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    fields.foreach { field =>
      val bytes = field.getBytes(UTF_8)
      digest.update(ByteBuffer.allocate(4).putInt(bytes.length).array())
      digest.update(bytes)
    }
    HexFormat.of().formatHex(digest.digest())
  }

  private def _digest(bytes: Array[Byte]): String =
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
}
