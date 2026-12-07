package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import io.circe.Json
import org.goldenport.cncf.workflow.WorkflowResultJsonV1.PayloadCodec
import org.simplemodeling.textus.enterpriseapplicationintegration.domain.FileArrived

/**
 * Logical Workflow input conversion, separate from event and domain admission.
 *
 * @since Oct.  3, 2026
 * @version Oct.  3, 2026
 */
object FileArrivedPayloadCodec extends PayloadCodec[FileArrived] {
  val typeIdentity: String = "teai.file-arrived.v1"

  def encode(value: FileArrived): Json = {
    Json.obj(
      "documentId" -> Json.fromString(value.documentId),
      "documentRevision" -> Json.fromString(value.documentRevision)
    )
  }

  def decode(value: Json): Either[String, FileArrived] = {
    for {
      fields <- value.asObject.toRight("FileArrived payload must be an object")
      idjson <- fields("documentId").toRight("FileArrived payload requires documentId")
      revisionjson <- fields("documentRevision").toRight("FileArrived payload requires documentRevision")
      _ <- if (fields.keys.exists(name => name != "documentId" && name != "documentRevision")) {
        Left("FileArrived payload contains unknown fields")
      } else {
        Right(())
      }
      id <- idjson.asString.toRight("FileArrived payload documentId must be a string")
      revision <- revisionjson.asString.toRight("FileArrived payload documentRevision must be a string")
    } yield FileArrived(id, revision)
  }
}
