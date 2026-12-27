package org.simplemodeling.textus.enterpriseapplicationintegration

import io.circe.{Decoder, Json, parser}
import org.goldenport.Consequence
import org.goldenport.bag.Bag
import org.goldenport.cncf.action.ActionCall
import org.goldenport.datatype.{ContentType, MimeBody}
import org.goldenport.http.HttpResponse
import org.goldenport.protocol.{Property, Request}
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.io.RecordEncoder

import scala.util.{Try, Using}

/** Advance one Lake stage using the authorized CNCF child operation context. */
/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class TklMaterialDeliveryClient(dispatch: Request => Consequence[OperationResponse]) {
  import TklMaterialDeliveryClient.*
  import TklMaterialDestinationAdapter.{Delivery, Expectation}

  /**
   * The owner passes any pending intent from its durable continuation.
   * admit must retain the exact intent before dispatch and enforce the owner's stop policy.
   * A pending intent can only be inspected here. The owner settles it after EffectObserved.
   */
  def advance(
    delivery: Delivery,
    pending: Option[Intent],
    admit: Intent => Either[Error, Unit]
  ): Either[Error, Progress] = {
    inspect(delivery.expectation, pending).flatMap {
      case Decision.Observed(progress) => Right(progress)
      case Decision.Proposed(intent) =>
        val bytes = intent.command match {
          case Command.Upload(_, resource) => delivery.originals.find(_.resourceId == resource)
          case _ => None
        }
        admit(intent).flatMap(_ => _dispatch_admitted(delivery.expectation, intent, bytes))
    }
  }

  /** Inspect authoritative state without a mutation or a Gmail body. */
  def inspect(expectation: Expectation, pending: Option[Intent]): Either[Error, Decision] = {
    if (pending.exists(_.requestId != expectation.requestId)) Left(Error.Conflict)
    else _find(expectation).flatMap { snapshot =>
      pending match {
        case Some(intent) =>
          val observation = snapshot match {
            case Some(current) => _observe(intent, current) match {
              case Progress.AwaitingObservation(_) if current.actionrequired.isEmpty &&
                  _next(current).contains(Some(intent.command)) =>
                Progress.ReadmissionAllowed(intent)
              case observed => observed
            }
            case None if intent.command == Command.Prepare => Progress.ReadmissionAllowed(intent)
            case None => Progress.AwaitingObservation(intent)
          }
          Right(Decision.Observed(observation))
        case None => snapshot match {
          case None => _destination(expectation).map(_ => Decision.Proposed(Intent(expectation.requestId, Command.Prepare)))
          case Some(current) =>
            current.materialref match {
              case Some(material) => Right(Decision.Observed(Progress.Registered(material)))
              case None => _next(current).map {
                case None => Decision.Observed(Progress.AwaitingLake)
                case Some(command) => Decision.Proposed(Intent(expectation.requestId, command))
              }
            }
        }
      }
    }
  }

  /** Read exact originals back through ordinary caller-authorized Material Operations. */
  def verifyOriginals(delivery: Delivery, materialRef: String): Either[Error, Unit] =
    _find(delivery.expectation).flatMap {
      case Some(value) if value.materialref.contains(materialRef) =>
        delivery.originals.foldLeft[Either[Error, Unit]](Right(())) { (result, original) =>
          result.flatMap { _ =>
            _invoke("Material", "readOriginal", "materialRef" -> materialRef, "resourceId" -> original.resourceId)
              .toOption.toRight(Error.Unavailable).flatMap {
                case OperationResponse.Http(binary: HttpResponse.Binary)
                    if binary.status.code == 200 && (binary.contentType.mimeType.print: String) == (original.mediaType: String) &&
                      original.bytes.size < Int.MaxValue =>
                  Try {
                    Using.resource(binary.bag.openInputStream())(_.readNBytes(original.bytes.size + 1).toVector)
                  }.toEither.left.map(_ => Error.Unavailable)
                    .flatMap(bytes => Either.cond(bytes == original.bytes, (), Error.OriginalMismatch))
                case _ => Left(Error.OriginalMismatch)
              }
          }
        }
      case _ => Left(Error.Conflict)
    }

  /** Confirm the configured destination and the original resource limit before acquiring source data. */
  def admitDestination(destination: TklMaterialDestination): Either[Error, Long] = for {
    body <- _record("getDestination")
    state <- _decode(body.hcursor.get[String]("availability"))
    _ <- Either.cond(state == "available", (), Error.DestinationUnavailable)
    id <- _decode(body.hcursor.get[String]("destinationId"))
    route <- _decode(body.hcursor.get[String]("transferMethod"))
    integrity <- _decode(body.hcursor.get[String]("contentIntegrity"))
    limit <- _decode(body.hcursor.get[Long]("maxResourceBytes"))
    _ <- Either.cond(id == destination.scopeRef && route == "tklMultipart" && integrity == "sha256",
      (), Error.DestinationUnavailable)
    _ <- Either.cond(limit > 0, (), Error.BudgetExceeded)
  } yield limit

  private def _destination(delivery: Expectation): Either[Error, Unit] =
    admitDestination(delivery.expectedDestination).flatMap { limit =>
      Either.cond(delivery.declaredOriginals.forall(_.hcursor.get[Long]("byteLength")
        .exists(length => length >= 0 && length <= limit)), (), Error.BudgetExceeded)
    }

  private def _find(delivery: Expectation): Either[Error, Option[Snapshot]] = for {
    response <- _record("findForRequest", "requestId" -> delivery.requestId)
    found <- _decode(response.hcursor.get[Boolean]("found"))
    payload <- _decode(response.hcursor.get[Option[Json]]("delivery"))
    result <- (found, payload) match {
      case (true, Some(body)) => _snapshot(delivery, body).map(Some(_))
      case (false, None) => Right(None)
      case _ => Left(Error.InvalidResponse)
    }
  } yield result

  private def _next(snapshot: Snapshot): Either[Error, Option[Command]] = snapshot.state match {
    case "prepared" | "transferring" =>
      Right(snapshot.resources.find(_.state == "pending").map(part => Command.Upload(snapshot.reference, part.identity)))
    case "readyToRegister" if snapshot.resources.forall(_.verified) => Right(Some(Command.Finalize(snapshot.reference)))
    case "verifying" if snapshot.resources.forall(_.state == "uploaded") =>
      Right(Some(Command.Finalize(snapshot.reference)))
    case "verificationFailed" => Left(Error.VerificationFailed)
    case _ => Right(None)
  }

  private def _observe(intent: Intent, current: Snapshot): Progress = intent.command match {
    case Command.Prepare => Progress.EffectObserved(intent, None)
    case Command.Upload(reference, resource) if current.reference == reference &&
        current.resources.exists(part => part.identity == resource && part.state == "uploaded") =>
      Progress.EffectObserved(intent, None)
    case Command.Finalize(reference) if current.reference == reference && current.materialref.nonEmpty =>
      Progress.EffectObserved(intent, current.materialref)
    case _ => Progress.AwaitingObservation(intent)
  }

  /** Dispatch once after the native owner persists the proposed intent. Recovery uses inspect. */
  private[enterpriseapplicationintegration] def _dispatch_admitted(
    expectation: Expectation,
    intent: Intent,
    original: Option[TklMaterialDestinationAdapter.OriginalResource]
  ): Either[Error, Progress] = {
    val command = intent.command match {
      case Command.Prepare => Right(("prepare", Vector("requestId" -> expectation.requestId, "contribution" -> expectation.contribution)))
      case Command.Upload(reference, resource) =>
        original.filter(value => value.resourceId == resource && expectation.matches(value)).toRight(Error.Conflict).map { value =>
          ("uploadOriginal", Vector("deliveryRef" -> reference, "resourceId" -> resource,
            "content" -> MimeBody(ContentType.parse(value.mediaType), Bag.binary(value.bytes.toArray))))
        }
      case Command.Finalize(reference) => Right(("finalize", Vector("deliveryRef" -> reference)))
    }
    for {
      _ <- Either.cond(intent.requestId == expectation.requestId, (), Error.Conflict)
      selected <- command
      response = _invoke("MaterialDelivery", selected._1, selected._2*)
      outcome <- response.toOption match {
        case Some(consequence) => _record_json(consequence).flatMap(_snapshot(expectation, _)).map { current =>
          intent.command match {
            case Command.Finalize(reference) if current.reference == reference && current.state == "verifying" =>
              Progress.EffectObserved(intent, None)
            case _ => _observe(intent, current)
          }
        }
        case None => Right(Progress.AwaitingObservation(intent))
      }
    } yield outcome
  }

  private def _snapshot(delivery: Expectation, body: Json): Either[Error, Snapshot] = {
    val fields = body.hcursor
    val declared = delivery.declaredOriginals
    for {
      id <- _decode(fields.get[String]("requestId"))
      reference <- _decode(fields.get[String]("deliveryRef"))
      revision <- _decode(fields.get[Long]("revision"))
      destination <- _decode(fields.get[String]("destinationId"))
      route <- _decode(fields.get[String]("transferMethod"))
      state <- _decode(fields.get[String]("state"))
      actionrequired <- _decode(fields.get[Option[String]]("actionRequired"))
      material <- _decode(fields.get[Option[String]]("materialRef"))
      resources <- _decode(fields.get[Vector[Json]]("resources"))
      _ <- Either.cond(reference.nonEmpty && revision > 0 && id == delivery.requestId &&
        destination == delivery.expectedDestination.scopeRef && route == "tklMultipart" &&
        declared.nonEmpty && declared.size == resources.size, (), Error.Conflict)
      _ <- Either.cond(_states.contains(state), (), Error.InvalidResponse)
      parts <- declared.zip(resources).foldLeft[Either[Error, Vector[Resource]]](Right(Vector.empty)) {
        case (result, (expected, actual)) => result.flatMap(parts => _resource(expected, actual).map(parts :+ _))
      }
      _ <- Either.cond(if (state == "registered") material.exists(value => value.startsWith("urn:textus:klake:")) &&
        parts.forall(_.verified) else material.isEmpty, (), Error.InvalidResponse)
    } yield Snapshot(reference, state, material, parts, actionrequired)
  }

  private def _resource(expected: Json, actual: Json): Either[Error, Resource] = {
    val fields = actual.hcursor
    for {
      identity <- _decode(fields.get[String]("resourceId"))
      state <- _decode(fields.get[String]("state"))
      verification <- _decode(fields.get[String]("verificationState"))
      _ <- Either.cond(Vector("resourceId", "mediaType", "byteLength", "contentDigest").forall { key =>
        val value: Option[Json] = expected.hcursor.downField(key).focus
        value.isDefined && value == (fields.downField(key).focus: Option[Json])
      }, (), Error.Conflict)
      _ <- Either.cond(_resource_states.contains(state) && _verification_states.contains(verification), (), Error.InvalidResponse)
    } yield Resource(identity, state, state == "uploaded" && verification == "verified")
  }

  private def _record(operation: String, params: (String, Any)*): Either[Error, Json] =
    _invoke("MaterialDelivery", operation, params*).toOption.toRight(Error.Unavailable).flatMap(_record_json)

  private def _record_json(response: OperationResponse): Either[Error, Json] = response match {
    case OperationResponse.RecordResponse(record) =>
      RecordEncoder.jsonC(record).toOption.toRight(Error.InvalidResponse)
        .flatMap(value => parser.parse(value).left.map(_ => Error.InvalidResponse))
    case _ => Left(Error.InvalidResponse)
  }

  private def _invoke(service: String, operation: String, params: (String, Any)*): Consequence[OperationResponse] =
    dispatch(Request.of(component = "org.simplemodeling.textus.KnowledgeLake", service = service,
      operation = operation, properties = params.map { case (name, argument) => Property(name, argument, None) }.toList))

  private def _decode[A](result: Decoder.Result[A]): Either[Error, A] = result.left.map(_ => Error.InvalidResponse)
}

object TklMaterialDeliveryClient {
  enum Error {
    case Stopped, Unavailable, DestinationUnavailable, InvalidResponse, BudgetExceeded, Conflict, VerificationFailed, OriginalMismatch
  }

  enum Command {
    case Prepare
    case Upload(deliveryRef: String, resourceId: String)
    case Finalize(deliveryRef: String)
    override def toString: String = "LakeCommand(<private>)"
  }

  final case class Intent(requestId: String, command: Command) {
    override def toString: String = "LakeIntent(<private>)"
  }

  enum Decision {
    case Proposed(intent: Intent)
    case Observed(progress: Progress)
  }

  enum Progress {
    case AwaitingLake
    case AwaitingObservation(intent: Intent)
    case ReadmissionAllowed(intent: Intent)
    case EffectObserved(intent: Intent, materialRef: Option[String])
    case Registered(materialRef: String)
    override def toString: String = "LakeProgress(<private>)"
  }

  private final case class Resource(identity: String, state: String, verified: Boolean)
  private final case class Snapshot(reference: String, state: String, materialref: Option[String], resources: Vector[Resource],
      actionrequired: Option[String])
  private val _states = Set("prepared", "transferring", "readyToRegister", "registering", "registered",
    "verifying", "verificationFailed", "reconciliationRequired")
  private val _resource_states = Set("pending", "transferring", "uploaded", "reconciliationRequired")
  private val _verification_states = Set("pending", "verifying", "verified", "failed")

  def fromAction(core: ActionCall.Core): TklMaterialDeliveryClient =
    new TklMaterialDeliveryClient(request => core.component.flatMap(_.subsystem) match {
      case Some(subsystem) => subsystem.executeOperationResponseInChildContext(request, core.executionContext)
      case None => Consequence.serviceUnavailable("Material delivery owning subsystem is unavailable")
    })
}
