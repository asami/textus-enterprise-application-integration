package org.simplemodeling.textus.enterpriseapplicationintegration

import scala.language.strictEquality
import io.circe.{Json, parser}
import java.net.URI
import java.nio.charset.StandardCharsets.UTF_8
import scala.util.Using
import org.goldenport.bag.Bag
import org.goldenport.cncf.http.HttpDriver
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.unitofwork.UnitOfWork
import org.goldenport.datatype.{ContentType, MimeType}
import org.goldenport.http.{HttpResponse, HttpStatus}
import org.goldenport.protocol.Property
import org.goldenport.record.Record

/** Controlled Drive transport; the released Lake owns admission, persistence and Material APIs.
  * @since   Jan.  1, 2027
  * @version Jan.  1, 2027
  */
private final case class PublicLakeFile(key: String, parent: String, label: String, media: String, bytes: Vector[Byte])

private final class PublicLakeUnitOfWork(context: ExecutionContext, driver: HttpDriver) extends UnitOfWork(context) {
  private val _driver = driver
  override def withContext(ctx: ExecutionContext): UnitOfWork = new PublicLakeUnitOfWork(ctx, _driver)
  override def httpDriver: HttpDriver = _driver
}

private final class PublicLakeDrivePeer extends HttpDriver {
  var denyReads: Boolean = false
  private var _denied_reads = 0
  def deniedReads: Int = _denied_reads
  private var _files = Vector.empty[PublicLakeFile]
  private var _pending = Vector.empty[(String, PublicLakeFile)]
  private var _serial = 0
  private val _folder = "application/vnd.google-apps.folder"

  def get(path: String, headers: Map[String, String], properties: Vector[Property]): HttpResponse = {
    val uri = URI.create(path)
    require(uri.getHost == "www.googleapis.com", "Only the controlled Drive origin is admitted")
    val key = uri.getPath.split('/').lastOption.getOrElse(throw new IllegalArgumentException("Drive request has no resource key"))
    if (key == "generateIds") {
      _serial += 1
      _json(Json.obj("ids" -> Json.arr(Json.fromString("ReservedResource_" + _serial)),
        "space" -> Json.fromString("drive"), "kind" -> Json.fromString("drive#generatedIds")))
    } else if (key == "SelectedParent") _json(_metadata(PublicLakeFile(key, "Root", "destination", _folder, Vector.empty)))
    else _files.find(_.key == key) match {
      case None => _json(Json.obj(), 404)
      case Some(_) if denyReads =>
        _denied_reads += 1
        _json(Json.obj(), 403)
      case Some(file) if Option(uri.getQuery).exists(_.contains("alt=media")) =>
        HttpResponse.Binary(HttpStatus.Ok, ContentType.parse(file.media), Bag.binary(file.bytes.toArray))
      case Some(file) => _json(_metadata(file))
    }
  }

  def post(path: String, body: Option[String], headers: Map[String, String], properties: Vector[Property]): HttpResponse = {
    require(URI.create(path).getHost == "www.googleapis.com", "Only the controlled Drive origin is admitted")
    val fields = parser.parse(body.getOrElse(throw new IllegalArgumentException("Creation JSON is required"))).toOption
      .getOrElse(throw new IllegalArgumentException("Invalid creation JSON")).hcursor
    _serial += 1
    val key = fields.get[Option[String]]("id").toOption.flatten.getOrElse("ConfirmedResource_" + _serial)
    val file = PublicLakeFile(key, fields.get[Vector[String]]("parents").toOption.flatMap(_.headOption).getOrElse(""),
      fields.get[String]("name").toOption.getOrElse(""), fields.get[String]("mimeType").toOption.getOrElse(""), Vector.empty)
    if (file.media == _folder) {
      _files :+= file
      _json(_metadata(file), 201)
    } else {
      require(path.contains("uploadType=resumable"), "Only native resumable file uploads are expected")
      val location = "https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&upload_id=" + key
      _pending :+= location -> file
      _json(Json.obj()).withHeader(Record.data("Location" -> location))
    }
  }

  def put(path: String, body: Option[String], headers: Map[String, String], properties: Vector[Property]): HttpResponse =
    throw new IllegalArgumentException("The Lake must transfer a binary Bag")

  override def putBag(path: String, body: Option[Bag], headers: Map[String, String], properties: Vector[Property]): HttpResponse = {
    val file = _pending.find(entry => (entry._1: String) == path).map(_._2).getOrElse(throw new IllegalArgumentException("Unknown upload"))
    val bytes = Using.resource(body.getOrElse(throw new IllegalArgumentException("Upload content is required")).openInputStream())(
      _.readAllBytes().toVector)
    val stored = file.copy(bytes = bytes)
    _files :+= stored
    _pending = _pending.filterNot(entry => (entry._1: String) == path)
    _json(_metadata(stored), 201)
  }

  private def _metadata(file: PublicLakeFile): Json = {
    val base = Json.obj("id" -> Json.fromString(file.key), "name" -> Json.fromString(file.label),
      "mimeType" -> Json.fromString(file.media), "parents" -> Json.arr(Json.fromString(file.parent)), "trashed" -> Json.False)
    if (file.media == _folder) base
    else {
      // Drive's sha256Checksum is the protocol integrity field verified by the released Lake.
      val digest = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(file.bytes.toArray))
      base.mapObject(_.add("size", Json.fromString(file.bytes.size.toString)).add("sha256Checksum", Json.fromString(digest)))
    }
  }

  private def _json(body: Json, status: Int = 200): HttpResponse =
    HttpResponse.Text(HttpStatus.fromInt(status).getOrElse(HttpStatus.Ok), ContentType(MimeType("application/json"), Some(UTF_8)),
      Bag.text(body.noSpaces, UTF_8), Record.empty)
}
