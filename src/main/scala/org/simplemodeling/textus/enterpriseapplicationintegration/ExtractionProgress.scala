package org.simplemodeling.textus.enterpriseapplicationintegration

import io.circe.{Codec, Decoder, Encoder, Json, parser}
import io.circe.generic.semiauto.deriveCodec
import java.nio.charset.StandardCharsets.UTF_8
import java.security.MessageDigest
import java.util.HexFormat
import org.goldenport.Consequence
import org.simplemodeling.textus.enterpriseapplicationintegration.TklMaterialDeliveryClient.{Command, Intent, Progress}
import org.simplemodeling.textus.enterpriseapplicationintegration.TklMaterialDestinationAdapter.Expectation

/** Durable selection state. The CNCF entity revision is the write admission boundary. */
/**
  * @since   Nov. 27, 2026
  * @version Dec. 29, 2026
  */
final case class ExtractionProgress private (
  owner: String,
  selectionId: String,
  bindingFingerprint: String,
  destination: TklMaterialDestination,
  limits: ExtractionLimits,
  selected: Vector[ExtractionProgress.SelectedMessage],
  stopped: Boolean,
  batchStart: Int,
  completed: Vector[ExtractionProgress.Completed],
  current: Option[ExtractionProgress.Current]
) {
  import ExtractionProgress.*

  def chargedMessages: Int = completed.size + current.size
  def chargedInBatch: Int = chargedMessages - batchStart
  def chargedBytes: Long = completed.map(_.bytes).sum + current.flatMap(_.delivery).map(_.bytes).getOrElse(0L)
  def remainingBytes: Long = limits.outputBytesTotal - chargedBytes

  def permits(actor: String): Boolean = owner == actor

  def setStopped(actor: String, value: Boolean): Consequence[ExtractionProgress] =
    _authorized(actor).map(_ => copy(stopped = value))

  def nextBatch(actor: String): Consequence[ExtractionProgress] = for {
    _ <- _authorized(actor)
    _ <- _active
    _ <- _require(current.isEmpty && completed.size < selected.size && chargedInBatch == limits.messagesPerBatch,
      "The previous extraction batch has not closed")
  } yield copy(batchStart = completed.size)

  /** Charge the message before its original can be read. Do not repeat the charge on restart. */
  def reserveNext(actor: String): Consequence[ExtractionProgress] = for {
    _ <- _authorized(actor)
    _ <- _active
    _ <- _require(current.isEmpty && chargedInBatch < limits.messagesPerBatch &&
      chargedMessages < limits.messagesTotal && remainingBytes > 0, "Extraction capacity is unavailable")
    message <- selected.lift(completed.size).fold[Consequence[SelectedMessage]](
      Consequence.stateConflict("The retained selection is exhausted"))(Consequence.success)
  } yield copy(current = Some(Current(message, None, None)))

  /** Retain only private delivery metadata. Original body bytes do not enter this entity. */
  def retainDelivery(
    actor: String,
    binding: ExtractionConfiguration.GmailToLake,
    expectation: Expectation
  ): Consequence[ExtractionProgress] = for {
    _ <- _authorized(actor)
    _ <- _active
    stage <- _current
    _ <- _require(bindingFingerprint == fingerprint(binding) &&
      (expectation.requestId: String) == (TklMaterialDestinationAdapter._request_id(binding, selectionId, stage.message.messageId): String),
      "Extraction binding or request identity changed")
    retained <- _bind_delivery(destination, stage.message, expectation)
    _ <- _require(stage.delivery.forall((delivery: RetainedDelivery) => delivery == retained), "The selected delivery cannot be replaced")
    _ <- _require(stage.delivery.nonEmpty || retained.bytes <= remainingBytes, "The extraction byte budget is exhausted")
  } yield copy(current = Some(stage.copy(delivery = Some(retained))))

  def admit(actor: String, intent: Intent): Consequence[ExtractionProgress] = for {
    _ <- _authorized(actor)
    _ <- _active
    stage <- _current
    delivery <- _delivery(stage)
    _ <- _require(stage.pending.isEmpty && intent.requestId == delivery.expectation.requestId &&
      _command_matches(delivery.expectation, intent.command), "Another delivery operation is pending or mismatched")
  } yield copy(current = Some(stage.copy(pending = Some(intent))))

  /** This input comes from the Lake client's authorized observation, never from a participant request. */
  def observe(actor: String, observed: Progress): Consequence[ExtractionProgress] = for {
    _ <- _authorized(actor)
    stage <- _current
    delivery <- _delivery(stage)
    result <- observed match {
      case Progress.EffectObserved(intent, material) if stage.pending.contains(intent) =>
        material match {
          case Some(reference) if intent.command.isInstanceOf[Command.Finalize] =>
            _registered(stage, delivery, reference)
          case None => Consequence.success(copy(current = Some(stage.copy(pending = None))))
          case _ => Consequence.stateConflict("The observed result cannot register this Material")
        }
      case Progress.Registered(reference) if stage.pending.isEmpty =>
        _registered(stage, delivery, reference)
      case Progress.ReadmissionAllowed(intent) if stage.pending.contains(intent) =>
        if (stopped) Consequence.success(this)
        else Consequence.success(copy(current = Some(stage.copy(pending = None))))
      case Progress.AwaitingObservation(intent) if stage.pending.contains(intent) => Consequence.success(this)
      case Progress.AwaitingLake if stage.pending.isEmpty => Consequence.success(this)
      case _ => Consequence.stateConflict("Lake observation does not match the retained operation")
    }
  } yield result

  private def _active: Consequence[Unit] = _require(!stopped, "Extraction is stopped")

  private def _authorized(actor: String): Consequence[Unit] =
    if (permits(actor)) Consequence.unit else Consequence.securityPermissionDenied("Extraction owner does not match")

  private def _current: Consequence[Current] =
    current.fold[Consequence[Current]](Consequence.stateConflict("There is no reserved message"))(Consequence.success)

  private def _delivery(stage: Current): Consequence[RetainedDelivery] =
    stage.delivery.fold[Consequence[RetainedDelivery]](Consequence.stateConflict("There is no retained delivery"))(Consequence.success)

  private def _registered(stage: Current, delivery: RetainedDelivery, reference: String): Consequence[ExtractionProgress] =
    _require(_material_reference(reference), "Lake did not confirm a Material reference").map { _ =>
      copy(completed = completed :+ Completed(stage.message, delivery.expectation.requestId, reference, delivery.bytes), current = None)
    }

  override def toString: String = "ExtractionProgress(<private>)"
}

object ExtractionProgress {
  final case class SelectedMessage(messageId: String, threadId: String, partialThread: Boolean) {
    override def toString: String = "SelectedMessage(<private>)"
  }

  final case class Completed(message: SelectedMessage, requestId: String, materialRef: String, bytes: Long) {
    override def toString: String = "ExtractionCompletion(<private>)"
  }

  final case class RetainedDelivery(expectation: Expectation, bytes: Long) {
    override def toString: String = "RetainedExtractionDelivery(<private>)"
  }

  final case class Current(message: SelectedMessage, delivery: Option[RetainedDelivery], pending: Option[Intent]) {
    override def toString: String = "CurrentExtraction(<private>)"
  }

  def open(
    owner: String,
    selectionId: String,
    binding: ExtractionConfiguration.GmailToLake,
    selected: Vector[SelectedMessage]
  ): Consequence[ExtractionProgress] = _validate(ExtractionProgress(
    owner, selectionId, fingerprint(binding), binding.destination, binding.limits, selected,
    false, 0, Vector.empty, None
  ))

  /** Detects changed private conditions and limits without storing an account or credential reference. */
  def fingerprint(binding: ExtractionConfiguration.GmailToLake): String = {
    val conditions = binding.conditions
    val limits = binding.limits
    val fields = Json.arr(
      Json.fromString(binding.identity), Json.fromLong(binding.revision),
      Json.fromString(binding.source.accountRef), Json.fromString(binding.source.credentialRef),
      Json.fromString(binding.destination.scopeRef), Json.fromString(conditions.timeZone.getId),
      Json.fromString(conditions.startInclusive.toString), Json.fromString(conditions.endExclusive.toString),
      Json.fromString(conditions.cutoffExclusive.toString),
      Json.fromValues(conditions.participantDomains.toVector.sorted.map(Json.fromString)),
      Json.fromValues(conditions.participantAddresses.toVector.sorted.map(Json.fromString)),
      Json.fromInt(limits.messagesPerBatch), Json.fromInt(limits.messagesTotal), Json.fromLong(limits.outputBytesTotal),
      Json.fromString(binding.retryCutoffExclusive.toString)
    )
    HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(fields.noSpaces.getBytes(UTF_8)))
  }

  private[enterpriseapplicationintegration] def _encode(state: ExtractionProgress): String =
    _encode_json(state).noSpaces

  private[enterpriseapplicationintegration] def _encode_json(state: ExtractionProgress): Json =
    Json.obj("schema" -> Json.fromString("textus.eai-extraction-progress/1"), "progress" -> _codec(state))

  private[enterpriseapplicationintegration] def _decode(text: String): Consequence[ExtractionProgress] = {
    val parsed = for {
      json <- parser.parse(text).toOption
      document <- json.asObject.filter { value =>
        value.size == 2 && value.contains("schema") && value.contains("progress")
      }
      _ <- document("schema").flatMap(_.asString).filter((schema: String) => schema == "textus.eai-extraction-progress/1")
      raw <- document("progress").flatMap(_codec.decodeJson(_).toOption)
    } yield raw
    parsed.fold[Consequence[ExtractionProgress]](Consequence.argumentInvalid("Invalid extraction progress"))(_validate)
  }

  private def _validate(state: ExtractionProgress): Consequence[ExtractionProgress] = {
    val candidates = state.selected
    val messageids: Vector[String] = candidates.map[String](_.messageId)
    val recorded = state.completed.map(_.message) ++ state.current.map(_.message)
    val bytes = state.completed.map(item => BigInt(item.bytes)).sum +
      state.current.flatMap(_.delivery).map(value => BigInt(value.bytes)).getOrElse(BigInt(0))
    val limits = state.limits
    val valid = _owner(state.owner) && state.selectionId.matches("[A-Za-z0-9_-]{1,128}") &&
      state.bindingFingerprint.matches("[a-f0-9]{64}") && _token(state.destination.scopeRef) &&
      limits.messagesPerBatch > 0 && limits.messagesTotal >= limits.messagesPerBatch && limits.outputBytesTotal > 0 &&
      candidates.size <= limits.messagesTotal && candidates.forall(message => _token(message.messageId) && _token(message.threadId)) &&
      messageids.distinct.size == candidates.size && candidates.startsWith(recorded) &&
      state.batchStart >= 0 && state.batchStart <= state.completed.size &&
      state.batchStart % limits.messagesPerBatch == 0 && state.chargedInBatch <= limits.messagesPerBatch &&
      bytes <= limits.outputBytesTotal && state.completed.forall(item =>
        item.bytes >= 0 && _token(item.requestId) && _material_reference(item.materialRef)) &&
      state.current.forall(stage => stage.delivery.forall(delivery =>
        _bind_delivery(state.destination, stage.message, delivery.expectation).toOption.contains(delivery)) &&
        stage.pending.forall(intent => stage.delivery.exists(delivery =>
          intent.requestId == delivery.expectation.requestId && _command_matches(delivery.expectation, intent.command))))
    if (valid) Consequence.success(state) else Consequence.argumentInvalid("Invalid extraction progress")
  }

  private def _bind_delivery(destination: TklMaterialDestination, message: SelectedMessage, expectation: Expectation)
      : Consequence[RetainedDelivery] = {
    val provenance = expectation.contribution.hcursor.downField("provenance")
    val originals = expectation.declaredOriginals
    val lengths = originals.map(_.hcursor.get[Long]("byteLength").toOption.filter(_ >= 0))
    val total = lengths.flatten.map(BigInt(_)).sum
    _require(expectation.expectedDestination == destination && _token(expectation.requestId) &&
      provenance.get[String]("messageId").contains(message.messageId) &&
      provenance.get[String]("threadId").contains(message.threadId) &&
      provenance.get[String]("threadCoverage").contains(if (message.partialThread) "partial" else "complete") &&
      originals.nonEmpty && lengths.forall(_.nonEmpty) && total.isValidLong,
      "Lake contribution does not match the retained message").map(_ => RetainedDelivery(expectation, total.toLong))
  }

  private def _command_matches(delivery: Expectation, command: Command): Boolean = command match {
    case Command.Prepare => true
    case Command.Upload(reference, id) =>
      _reference(reference) && delivery.declaredOriginals.exists(_.hcursor.get[String]("resourceId").contains(id))
    case Command.Finalize(reference) => _reference(reference)
  }

  private def _reference(text: String): Boolean =
    text.nonEmpty && text.length <= 2048 && !text.exists(ch => Character.isISOControl(ch) || ch.isWhitespace)
  private def _material_reference(text: String): Boolean = _reference(text) && text.startsWith("urn:textus:klake:")
  private def _owner(text: String): Boolean = text.nonEmpty && text.length <= 256 && !text.exists(Character.isISOControl)
  private def _token(text: String): Boolean = text.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,255}")
  private def _require(test: Boolean, message: String): Consequence[Unit] =
    if (test) Consequence.unit else Consequence.stateConflict(message)

  private given Codec.AsObject[ExtractionLimits] = deriveCodec
  private given Codec.AsObject[TklMaterialDestination] = deriveCodec
  private given Codec.AsObject[Expectation] = deriveCodec
  private given Codec.AsObject[SelectedMessage] = deriveCodec
  private given Codec.AsObject[Completed] = deriveCodec
  private given Codec.AsObject[RetainedDelivery] = deriveCodec
  private given Codec[Command] = Codec.from(
    Decoder.instance { cursor =>
      cursor.get[String]("kind").flatMap {
        case "prepare" => Right(Command.Prepare)
        case "upload" => for {
          reference <- cursor.get[String]("deliveryRef")
          original <- cursor.get[String]("resourceId")
        } yield Command.Upload(reference, original)
        case "finalize" => cursor.get[String]("deliveryRef").map(Command.Finalize.apply)
        case _ => Left(io.circe.DecodingFailure("Invalid Lake command", cursor.history))
      }
    },
    Encoder.instance {
      case Command.Prepare => Json.obj("kind" -> Json.fromString("prepare"))
      case Command.Upload(reference, resource) => Json.obj("kind" -> Json.fromString("upload"),
        "deliveryRef" -> Json.fromString(reference), "resourceId" -> Json.fromString(resource))
      case Command.Finalize(reference) => Json.obj("kind" -> Json.fromString("finalize"), "deliveryRef" -> Json.fromString(reference))
    }
  )
  private given Codec.AsObject[Intent] = deriveCodec
  private given Codec.AsObject[Current] = deriveCodec
  private val _codec: Codec.AsObject[ExtractionProgress] = deriveCodec
}
