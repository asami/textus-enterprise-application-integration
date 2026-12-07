package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import io.circe.{Json, JsonObject}
import java.time.Instant
import java.time.format.DateTimeParseException

/**
 * Closed Event AST conversion, independent of configured and runtime admission.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
object EnterpriseEventJson {
  val typeIdentity: String = EnterpriseEvent.SCHEMA_VERSION

  def encode(event: EnterpriseEvent): Json = {
    val tag = event.eventType match {
      case EventType.FileArrived => "FileArrived"
    }
    Json.obj(
      "schemaVersion" -> Json.fromString(event.schemaVersion),
      "sourceIdentity" -> Json.fromString(event.sourceIdentity),
      "eventId" -> Json.fromString(event.eventId),
      "eventType" -> Json.fromString(tag),
      "occurredAt" -> Json.fromString(event.occurredAt.toString),
      "payload" -> Json.obj(
        "documentId" -> Json.fromString(event.payload.documentId),
        "documentRevision" -> Json.fromString(event.payload.documentRevision)
      ),
      "provenance" -> Json.obj(
        "identity" -> Json.fromString(event.provenance.identity),
        "revision" -> Json.fromString(event.provenance.revision)
      )
    )
  }

  def decode(json: Json): Either[EnterpriseEventJsonRejection, EnterpriseEvent] = {
    for {
      fields <- _object(json, Vector.empty)
      _ <- _shape(fields, Vector("schemaVersion", "sourceIdentity", "eventId", "eventType",
        "occurredAt", "payload", "provenance"), Vector.empty)
      schemaversion <- _string(fields, "schemaVersion", Vector.empty)
      sourceidentity <- _string(fields, "sourceIdentity", Vector.empty)
      eventid <- _string(fields, "eventId", Vector.empty)
      tag <- _string(fields, "eventType", Vector.empty)
      eventtype <- tag match {
        case "FileArrived" => Right(EventType.FileArrived)
        case actual => Left(EnterpriseEventJsonRejection.UnknownEventType(actual))
      }
      occurrence <- _string(fields, "occurredAt", Vector.empty)
      occurredat <- _instant(occurrence)
      payloadjson <- _field(fields, "payload", Vector.empty)
      payload <- _payload(payloadjson)
      provenancejson <- _field(fields, "provenance", Vector.empty)
      provenance <- _provenance(provenancejson)
    } yield EnterpriseEvent(schemaversion, sourceidentity, eventid, eventtype, occurredat, payload, provenance)
  }

  private def _instant(actual: String): Either[EnterpriseEventJsonRejection, Instant] = {
    try {
      Right(Instant.parse(actual))
    } catch {
      case _: DateTimeParseException =>
        Left(EnterpriseEventJsonRejection.InvalidOccurredAt(Vector("occurredAt"), actual))
    }
  }

  private def _object(json: Json, path: Vector[String]): Either[EnterpriseEventJsonRejection, JsonObject] = {
    json.asObject.toRight(EnterpriseEventJsonRejection.ObjectRequired(path))
  }

  private def _field(fields: JsonObject, name: String, path: Vector[String]): Either[EnterpriseEventJsonRejection, Json] = {
    fields(name).toRight(EnterpriseEventJsonRejection.MissingField(path :+ name))
  }

  private def _string(fields: JsonObject, name: String, path: Vector[String]): Either[EnterpriseEventJsonRejection, String] = {
    _field(fields, name, path).flatMap { json =>
      json.asString.toRight(EnterpriseEventJsonRejection.StringRequired(path :+ name))
    }
  }

  private def _shape(
    fields: JsonObject, required: Vector[String], path: Vector[String]
  ): Either[EnterpriseEventJsonRejection, Unit] = {
    required.find(name => !fields.contains(name)) match {
      case Some(name) => Left(EnterpriseEventJsonRejection.MissingField(path :+ name))
      case None =>
        val extras = fields.keys.filterNot(required.contains).toVector.sorted
        if (extras.nonEmpty) {
          Left(EnterpriseEventJsonRejection.UnknownFields(path, extras))
        } else {
          Right(())
        }
    }
  }

  private def _payload(json: Json): Either[EnterpriseEventJsonRejection, FileArrived] = {
    val path = Vector("payload")
    for {
      fields <- _object(json, path)
      _ <- _shape(fields, Vector("documentId", "documentRevision"), path)
      documentid <- _string(fields, "documentId", path)
      documentrevision <- _string(fields, "documentRevision", path)
    } yield FileArrived(documentid, documentrevision)
  }

  private def _provenance(json: Json): Either[EnterpriseEventJsonRejection, VersionedReference] = {
    val path = Vector("provenance")
    for {
      fields <- _object(json, path)
      _ <- _shape(fields, Vector("identity", "revision"), path)
      identity <- _string(fields, "identity", path)
      revision <- _string(fields, "revision", path)
    } yield VersionedReference(identity, revision)
  }
}

enum EnterpriseEventJsonRejection {
  case ObjectRequired(path: Vector[String])
  case MissingField(path: Vector[String])
  case UnknownFields(path: Vector[String], fieldNames: Vector[String])
  case StringRequired(path: Vector[String])
  case UnknownEventType(actual: String)
  case InvalidOccurredAt(path: Vector[String], actual: String)
}
