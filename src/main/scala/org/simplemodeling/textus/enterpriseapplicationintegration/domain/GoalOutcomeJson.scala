package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import io.circe.{Json, JsonObject}

/**
 * Closed application AST conversion, independent of domain and runtime admission.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
object GoalOutcomeJson {
  val typeIdentity: String = GoalOutcome.TYPE_IDENTITY

  def encode(outcome: GoalOutcome): Json = {
    val fields = outcome match {
      case GoalOutcome.Succeeded(summary, _, _) =>
        Vector("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString(summary))
      case GoalOutcome.Failed(errorcode, message, _, _) =>
        Vector("outcome" -> Json.fromString("Failed"), "errorCode" -> Json.fromString(errorcode),
          "message" -> Json.fromString(message))
      case GoalOutcome.Cancelled(reason, _, _) =>
        Vector("outcome" -> Json.fromString("Cancelled"), "reason" -> Json.fromString(reason))
    }
    Json.fromFields(fields ++ Vector(
      "facts" -> _encode_references(outcome.documentFactReferences),
      "evidence" -> _encode_references(outcome.evidenceReferences)
    ))
  }

  def decode(json: Json): Either[GoalOutcomeJsonRejection, GoalOutcome] = {
    for {
      fields <- _object(json, Vector.empty)
      tag <- _string(fields, "outcome", Vector.empty)
      outcome <- tag match {
        case "Succeeded" => _decode_succeeded(fields)
        case "Failed" => _decode_failed(fields)
        case "Cancelled" => _decode_cancelled(fields)
        case actual => Left(GoalOutcomeJsonRejection.UnknownOutcome(actual))
      }
    } yield outcome
  }

  private def _encode_references(references: Vector[VersionedReference]): Json = {
    Json.fromValues(references.map { reference =>
      Json.obj("identity" -> Json.fromString(reference.identity), "revision" -> Json.fromString(reference.revision))
    })
  }

  private def _decode_succeeded(fields: JsonObject): Either[GoalOutcomeJsonRejection, GoalOutcome] = {
    for {
      _ <- _shape(fields, Vector("outcome", "summary", "facts", "evidence"), Vector.empty)
      summary <- _string(fields, "summary", Vector.empty)
      facts <- _references(fields, "facts")
      evidence <- _references(fields, "evidence")
    } yield GoalOutcome.Succeeded(summary, facts, evidence)
  }

  private def _decode_failed(fields: JsonObject): Either[GoalOutcomeJsonRejection, GoalOutcome] = {
    for {
      _ <- _shape(fields, Vector("outcome", "errorCode", "message", "facts", "evidence"), Vector.empty)
      errorcode <- _string(fields, "errorCode", Vector.empty)
      message <- _string(fields, "message", Vector.empty)
      facts <- _references(fields, "facts")
      evidence <- _references(fields, "evidence")
    } yield GoalOutcome.Failed(errorcode, message, facts, evidence)
  }

  private def _decode_cancelled(fields: JsonObject): Either[GoalOutcomeJsonRejection, GoalOutcome] = {
    for {
      _ <- _shape(fields, Vector("outcome", "reason", "facts", "evidence"), Vector.empty)
      reason <- _string(fields, "reason", Vector.empty)
      facts <- _references(fields, "facts")
      evidence <- _references(fields, "evidence")
    } yield GoalOutcome.Cancelled(reason, facts, evidence)
  }

  private def _object(json: Json, path: Vector[String]): Either[GoalOutcomeJsonRejection, JsonObject] = {
    json.asObject.toRight(GoalOutcomeJsonRejection.ObjectRequired(path))
  }

  private def _field(fields: JsonObject, name: String, path: Vector[String]): Either[GoalOutcomeJsonRejection, Json] = {
    fields(name).toRight(GoalOutcomeJsonRejection.MissingField(path :+ name))
  }

  private def _string(fields: JsonObject, name: String, path: Vector[String]): Either[GoalOutcomeJsonRejection, String] = {
    _field(fields, name, path).flatMap { json =>
      json.asString.toRight(GoalOutcomeJsonRejection.StringRequired(path :+ name))
    }
  }

  private def _shape(
    fields: JsonObject, required: Vector[String], path: Vector[String]
  ): Either[GoalOutcomeJsonRejection, Unit] = {
    required.find(name => !fields.contains(name)) match {
      case Some(name) => Left(GoalOutcomeJsonRejection.MissingField(path :+ name))
      case None =>
        val extras = fields.keys.filterNot(required.contains).toVector.sorted
        if (extras.nonEmpty) {
          Left(GoalOutcomeJsonRejection.UnknownFields(path, extras))
        } else {
          Right(())
        }
    }
  }

  private def _references(fields: JsonObject, name: String): Either[GoalOutcomeJsonRejection, Vector[VersionedReference]] = {
    val path = Vector(name)
    for {
      json <- _field(fields, name, Vector.empty)
      items <- json.asArray.toRight(GoalOutcomeJsonRejection.ArrayRequired(path))
      references <- items.zipWithIndex.foldLeft[Either[GoalOutcomeJsonRejection, Vector[VersionedReference]]](Right(Vector.empty)) {
        case (accumulated, (item, index)) =>
          accumulated.flatMap { references =>
            _reference(item, path :+ index.toString).map(references :+ _)
          }
      }
    } yield references
  }

  private def _reference(json: Json, path: Vector[String]): Either[GoalOutcomeJsonRejection, VersionedReference] = {
    for {
      fields <- _object(json, path)
      _ <- _shape(fields, Vector("identity", "revision"), path)
      identity <- _string(fields, "identity", path)
      revision <- _string(fields, "revision", path)
    } yield VersionedReference(identity, revision)
  }
}

enum GoalOutcomeJsonRejection {
  case ObjectRequired(path: Vector[String])
  case MissingField(path: Vector[String])
  case UnknownFields(path: Vector[String], fieldNames: Vector[String])
  case StringRequired(path: Vector[String])
  case ArrayRequired(path: Vector[String])
  case UnknownOutcome(actual: String)
}
