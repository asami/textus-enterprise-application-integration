package org.simplemodeling.textus.enterpriseapplicationintegration.impl

import cats.syntax.all.*
import java.nio.file.Path
import java.time.Clock
import scala.util.Try
import org.goldenport.Consequence
import org.goldenport.cncf.oauth.{GoogleGmailRead, OAuthConnectionRuntime}
import org.goldenport.cncf.action.ActionCall
import org.goldenport.cncf.component.{Component, ComponentCreate}
import org.goldenport.cncf.config.ComponentParameterKey
import org.goldenport.cncf.entity.EntityConcurrencyPolicy
import org.goldenport.cncf.security.SecuritySubject
import org.goldenport.cncf.unitofwork.ExecUowM
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.Record

import org.simplemodeling.textus.enterpriseapplicationintegration.*
import org.simplemodeling.textus.enterpriseapplicationintegration.ExtractionConfiguration.GmailToLake
import org.simplemodeling.textus.enterpriseapplicationintegration.ExtractionProgressEntity.Saved
import org.simplemodeling.textus.enterpriseapplicationintegration.TklMaterialDeliveryClient.{Command, Decision}

/**
  * @since   Nov. 27, 2026
  * @version Dec. 29, 2026
  */
final class ComponentFactory private (
    gmailProvider: Option[GmailToLake => Consequence[GmailReadClient]], clock: Option[Clock])
    extends Component.BundleFactory {
  def this(gmailProvider: GmailToLake => Consequence[GmailReadClient], clock: Clock) = this(Some(gmailProvider), Some(clock))
  def this(gmailProvider: GmailToLake => Consequence[GmailReadClient]) = this(Some(gmailProvider), None)
  def this() = this(None, None)

  override val primaryFactory: Component.PrimaryComponentFactory = new ExtractionPrimaryFactory(gmailProvider, clock)
  override def componentletFactories: Vector[Component.ComponentletFactory] = Vector.empty
}

private final class ExtractionPrimaryFactory(gmailProvider: Option[GmailToLake => Consequence[GmailReadClient]], clock: Option[Clock])
    extends EnterpriseApplicationIntegrationComponent.Factory with Component.PrimaryComponentFactory {
  private val _checkout_root = Path.of("").toAbsolutePath.normalize()
  override val MailExtraction: EnterpriseApplicationIntegrationComponent.MailExtractionServiceFactory =
    new MailExtractionFactory

  override def initializationParameterDeclarations: Vector[ComponentParameterKey[?]] =
    super.initializationParameterDeclarations ++ Vector(ExtractionPrimaryComponent.operatorKey, ExtractionPrimaryComponent.propertiesKey,
      ExtractionPrimaryComponent.gmailAccountKey, OAuthConnectionRuntime.configurationKey)

  override protected def create_Component(params: ComponentCreate): Component =
    new ExtractionPrimaryComponent(gmailProvider, clock, _checkout_root)

  override protected def create_Core(params: ComponentCreate, comp: Component): Component.Core =
    spec_create(EnterpriseApplicationIntegrationComponent.name, EnterpriseApplicationIntegrationComponent.componentId,
      Vector(EnterpriseApplicationIntegrationComponent.MailExtractionService))
}

private final class ExtractionPrimaryComponent(gmailProvider: Option[GmailToLake => Consequence[GmailReadClient]], clock: Option[Clock], checkoutroot: Path)
    extends EnterpriseApplicationIntegrationComponent with OAuthConnectionRuntime {
  import ExtractionPrimaryComponent.*

  override def componentDescriptors: Vector[org.goldenport.cncf.component.ComponentDescriptor] =
    super.componentDescriptors.map(descriptor => descriptor.copy(
      entityRuntimeDescriptors = descriptor.entityRuntimeDescriptors.map { entity =>
        if ((entity.collectionId: org.simplemodeling.model.datatype.EntityCollectionId) == ExtractionProgressEntity.collectionId)
          entity.copy(concurrencyPolicy = Some(EntityConcurrencyPolicy.Optimistic))
        else entity
      }
    ))

  override def mcpReadyServices: Set[String] = Set.empty

  final def admitOperator(core: ActionCall.Core): Consequence[Unit] = for {
    operator <- initializationParameters.resolve(operatorKey)
    subject = SecuritySubject.from(core.executionContext.security)
    _ <- if (subject.isAuthenticated && (subject.isProviderAuthenticated || subject.isTrustedLocalAuthenticated) &&
      operator.value.contains(subject.subjectId)) Consequence.unit
      else Consequence.securityPermissionDenied("Mail extraction requires the configured operator")
  } yield ()

  final def operatorBinding(core: ActionCall.Core): Consequence[GmailToLake] = for {
    _ <- admitOperator(core)
    properties <- initializationParameters.resolve(propertiesKey)
    path <- properties.value.flatMap(value => Try(Path.of(value)).toOption)
      .fold[Consequence[Path]](Consequence.configurationInvalid("Private EAI properties are unavailable"))(Consequence.success)
    binding <- ExtractionConfiguration.load(path, checkoutroot).fold(
      _ => Consequence.configurationInvalid("Private EAI properties are invalid"), Consequence.success
    )
  } yield binding

  final def admitRetryWindow(binding: GmailToLake, core: ActionCall.Core): Consequence[Unit] =
    if (clock.getOrElse(core.executionContext.clock).instant().isBefore(binding.retryCutoffExclusive)) Consequence.unit
    else Consequence.stateConflict("The extraction retry deadline has passed")

  /** Injected clients are trusted capabilities; the default route uses the current native UoW. */
  def gmailProgram(binding: GmailToLake): Consequence[GmailReadClient.Program[ExecUowM]] =
    gmailProvider match {
      case Some(provider) => provider(binding).map(_._program[ExecUowM])
      case None => for {
        account <- initializationParameters.resolve(gmailAccountKey)
        _ <- if (account.value.contains(binding.source.accountRef)) Consequence.unit
          else Consequence.securityPermissionDenied("Gmail does not authorize the configured extraction account")
      } yield new GmailReadClient.Program[ExecUowM]((_, request) => {
        val response = request match {
          case GmailReadClient.Request.ListMessages(after, before, size, token, limit) =>
            GoogleGmailRead.listMessages(binding.source.credentialRef, after, before, size, token, limit.toLong)
          case GmailReadClient.Request.ThreadMetadata(id, limit) =>
            GoogleGmailRead.threadMetadata(binding.source.credentialRef, id, limit.toLong)
          case GmailReadClient.Request.MessageOriginal(id, limit) =>
            GoogleGmailRead.messageOriginal(binding.source.credentialRef, id, limit.toLong)
        }
        response.map(value => GmailReadClient._decode_json(value.json))
      })
    }
}

object ExtractionPrimaryComponent {
  val operatorKey = ComponentParameterKey.optionalString("extraction.operator.subject")
  val propertiesKey = ComponentParameterKey.optionalString("extraction.properties.path")
  val gmailAccountKey = ComponentParameterKey.optionalString("extraction.gmail.accountRef")
}

final class MailExtractionFactory extends EnterpriseApplicationIntegrationComponent.MailExtractionServiceFactory {
  import EnterpriseApplicationIntegrationComponent.MailExtractionService.*
  import MailExtractionFactory.*

  override def createFindEligibleThreadsActionCall(core: ActionCall.Core, action: ThreadDiscoveryInput): FindEligibleThreadsActionCall =
    FindThreadsCall(core, action)

  override def createOpenThreadSelectionActionCall(core: ActionCall.Core, action: ThreadSelectionInput): OpenThreadSelectionActionCall =
    OpenCall(core, action)
  override def createGetProgressActionCall(core: ActionCall.Core, action: ProgressInput): GetProgressActionCall =
    ProgressCall(core, action)
  override def createAdvanceActionCall(core: ActionCall.Core, action: AdvanceInput): AdvanceActionCall =
    AdvanceCall(core, action)
  override def createSetStoppedActionCall(core: ActionCall.Core, action: StopInput): SetStoppedActionCall =
    StopCall(core, action)
}

object MailExtractionFactory {
  import EnterpriseApplicationIntegrationComponent.MailExtractionService.*

  private final case class FindThreadsCall(core: ActionCall.Core, override val action: ThreadDiscoveryInput)
      extends FindEligibleThreadsActionCall with OperatorAction {
    protected def build_Program: ExecUowM[OperationResponse] = for {
      binding <- exec_from(operator_binding)
      input <- exec_from(value.ThreadDiscoveryInput.createC(action.request.toRecord))
      maximum = math.min(100, binding.limits.messagesPerBatch)
      size = input.pageSize.getOrElse(maximum)
      _ <- exec_from(if (size >= 1 && size <= maximum &&
        input.pageToken.forall(token => token.nonEmpty && token.length <= 2048)) Consequence.unit
        else Consequence.argumentInvalid("Gmail discovery page input is outside its limits"))
      _ <- exec_from(admit_retry_window(binding))
      _ <- exec_from(admit_destination(binding))
      _ <- exec_from(admit_retry_window(binding))
      client <- exec_from(configured_gmail(binding))
      page <- client.findEligibleThreads(binding.source, binding.conditions, size, input.pageToken).value.flatMap(result => exec_from(source_result(result)))
    } yield {
      val fields = Record.data("threadIds" -> page.threadIds)
      OperationResponse.RecordResponse(page.nextPageToken.fold(fields)(token => fields ++ Record.data("nextPageToken" -> token)))
    }
  }

  private final case class OpenCall(core: ActionCall.Core, override val action: ThreadSelectionInput)
      extends OpenThreadSelectionActionCall with OperatorAction {
    protected def build_Program: ExecUowM[OperationResponse] = for {
      binding <- exec_from(operator_binding)
      input <- exec_from(value.ThreadSelectionInput.createC(action.request.toRecord))
      existing <- find_extraction(input.selectionId)
      saved <- existing match {
        case Some(snapshot) => exec_from {
          val retained = snapshot.progress
          if ((retained.bindingFingerprint: String) == (ExtractionProgress.fingerprint(binding): String) &&
              retained.selected.forall(_.threadId == input.threadId)) Consequence.success(snapshot)
          else Consequence.stateConflict("The retained thread selection cannot be replaced")
        }
        case None => for {
          _ <- exec_from(admit_retry_window(binding))
          _ <- exec_from(admit_destination(binding))
          _ <- exec_from(admit_retry_window(binding))
          client <- exec_from(configured_gmail(binding))
          selected <- client.selectThread(binding.source, input.threadId, binding.conditions).value.flatMap(result => exec_from(source_result(result)))
          messages = selected.eligible.take(binding.limits.messagesTotal).map(message =>
            ExtractionProgress.SelectedMessage(message.messageId, message.threadId,
              selected.partial || selected.eligible.size > binding.limits.messagesTotal))
          _ <- exec_from(if (messages.nonEmpty) Consequence.unit
            else Consequence.stateConflict("The selected thread has no eligible messages"))
          result <- open_extraction(input.selectionId, binding, messages)
        } yield result
      }
    } yield status_response(saved)
  }

  private final case class ProgressCall(core: ActionCall.Core, override val action: ProgressInput)
      extends GetProgressActionCall with OperatorAction {
    protected def build_Program: ExecUowM[OperationResponse] = for {
      _ <- exec_from(admit_operator)
      input <- exec_from(value.ProgressInput.createC(action.request.toRecord))
      saved <- read_extraction(input.selectionId)
    } yield status_response(saved)
  }

  private final case class StopCall(core: ActionCall.Core, override val action: StopInput)
      extends SetStoppedActionCall with OperatorAction {
    protected def build_Program: ExecUowM[OperationResponse] = for {
      _ <- exec_from(admit_operator)
      input <- exec_from(value.StopInput.createC(action.request.toRecord))
      saved <- read_extraction(input.selectionId)
      result <- change_extraction(saved.id, input.expectedRevision)((state, actor) => state.setStopped(actor, input.stopped))
    } yield status_response(result)
  }

  private final case class AdvanceCall(core: ActionCall.Core, override val action: AdvanceInput)
      extends AdvanceActionCall with OperatorAction {
    protected def build_Program: ExecUowM[OperationResponse] = for {
      _ <- exec_from(admit_operator)
      input <- exec_from(value.AdvanceInput.createC(action.request.toRecord))
      saved <- read_extraction(input.selectionId)
      _ <- exec_from(if (saved.revision.value == input.expectedRevision) Consequence.unit
        else Consequence.stateConflict("Extraction revision has changed"))
      result <- if (saved.progress.current.exists(_.pending.nonEmpty))
        advance_lake(saved.id, saved.revision.value, None)
      else if (saved.progress.stopped) exec_pure(saved)
      else for {
        binding <- exec_from(operator_binding)
        _ <- exec_from(if ((saved.progress.bindingFingerprint: String) == (ExtractionProgress.fingerprint(binding): String))
          Consequence.unit else Consequence.stateConflict("Extraction binding has changed"))
        _ <- exec_from(if (saved.progress.completed.size == saved.progress.selected.size) Consequence.unit
          else admit_retry_window(binding))
        updated <- advance_selection(binding, saved)
      } yield updated
    } yield status_response(result)
  }

  private trait OperatorAction extends ExtractionProgressActions {
    protected final def admit_operator: Consequence[Unit] =
      _component.flatMap(_.admitOperator(core))

    protected final def operator_binding: Consequence[GmailToLake] =
      _component.flatMap(_.operatorBinding(core))
    protected final def admit_retry_window(binding: GmailToLake): Consequence[Unit] =
      _component.flatMap(_.admitRetryWindow(binding, core))

    protected final def admit_destination(binding: GmailToLake): Consequence[Long] =
      TklMaterialDeliveryClient.fromAction(core).admitDestination(binding.destination).fold(
        _ => Consequence.serviceUnavailable("The configured Knowledge Lake destination is unavailable"), Consequence.success)

    protected final def configured_gmail(binding: GmailToLake): Consequence[GmailReadClient.Program[ExecUowM]] =
      _component.flatMap(_.gmailProgram(binding))

    protected final def source_result[A](result: Either[GmailReadClient.Error, A]): Consequence[A] =
      result match {
        case Right(value) => Consequence.success(value)
        case Left(GmailReadClient.Error.InvalidRequest) =>
          Consequence.argumentInvalid("The Gmail extraction request is invalid")
        case Left(GmailReadClient.Error.InvalidResponse | GmailReadClient.Error.Unavailable) =>
          Consequence.serviceUnavailable("Gmail did not return a usable extraction response")
        case Left(GmailReadClient.Error.NotAuthorized) =>
          Consequence.securityPermissionDenied("Gmail did not authorize the configured extraction")
        case Left(GmailReadClient.Error.BudgetExceeded) =>
          Consequence.stateConflict("The Gmail response exceeds the admitted extraction capacity")
        case Left(GmailReadClient.Error.SourceChanged) =>
          Consequence.stateConflict("The selected Gmail original has changed")
        case Left(GmailReadClient.Error.NoTextBody) =>
          Consequence.stateConflict("The selected Gmail original has no eligible text body")
        case Left(GmailReadClient.Error.ExternalTextPart) =>
          Consequence.stateConflict("The selected Gmail text body is outside the inline extraction route")
      }

    protected final def status_response(snapshot: Saved): OperationResponse = {
      val state = snapshot.progress
      OperationResponse.RecordResponse(Record.data(
        "revision" -> snapshot.revision.value, "stopped" -> state.stopped, "selected" -> state.selected.size,
        "completed" -> state.completed.size, "remainingBytes" -> state.remainingBytes,
        "pendingLake" -> state.current.flatMap(_.pending).nonEmpty,
        "materialRefs" -> state.completed.map(_.materialRef)
      ))
    }

    protected final def advance_selection(binding: GmailToLake, saved: Saved): ExecUowM[Saved] = {
      val state = saved.progress
      val id = saved.id
      val revision = saved.revision.value
      state.current match {
        case _ if state.stopped || state.completed.size == state.selected.size => exec_pure(saved)
        case None if state.chargedInBatch == state.limits.messagesPerBatch =>
          change_extraction(id, revision)((value, actor) => value.nextBatch(actor))
        case None =>
          change_extraction(id, revision)((value, actor) => value.reserveNext(actor))
        case Some(stage) => stage.delivery match {
          case None => for {
            original <- _read_body(binding, state, stage, state.remainingBytes)
            result <- change_extraction(id, revision)((value, actor) => value.retainDelivery(actor, binding, original.expectation))
          } yield result
          case Some(retained) =>
            val lake = TklMaterialDeliveryClient.fromAction(core)
            lake.inspect(retained.expectation, None) match {
              case Right(Decision.Proposed(TklMaterialDeliveryClient.Intent(_, Command.Upload(_, resource)))) => for {
                replay <- _read_body(binding, state, stage, retained.bytes)
                _ <- exec_from(if (retained.expectation._accepts_replay(replay.expectation)) Consequence.unit
                  else Consequence.stateConflict("The authorized Gmail original has changed"))
                _ <- exec_from(admit_retry_window(binding))
                result <- advance_lake(id, revision, replay.originals.find(_.resourceId == resource))
              } yield result
              case Right(_) => exec_from(admit_retry_window(binding)).flatMap(_ => advance_lake(id, revision, None))
              case Left(_) => exec_from(Consequence.serviceUnavailable("Knowledge Lake did not return an authoritative status"))
            }
        }
      }
    }

    private def _component: Consequence[ExtractionPrimaryComponent] =
      core.component.collect { case value: ExtractionPrimaryComponent => value }
        .fold[Consequence[ExtractionPrimaryComponent]](
          Consequence.serviceUnavailable("Mail extraction component is unavailable"))(Consequence.success)

    private def _read_body(binding: GmailToLake, state: ExtractionProgress, stage: ExtractionProgress.Current, limit: Long)
        : ExecUowM[TklMaterialDestinationAdapter.Delivery] = for {
      _ <- exec_from(if (limit >= 0) Consequence.unit
        else Consequence.stateConflict("Remaining extraction capacity cannot be read"))
      resourcelimit <- exec_from(admit_destination(binding))
      _ <- exec_from(admit_retry_window(binding))
      gmail <- exec_from(configured_gmail(binding))
      found <- gmail.selectThread(binding.source, stage.message.threadId, binding.conditions).value
        .flatMap(result => exec_from(source_result(result)))
      _ <- exec_from(if (found.eligible.exists(_.messageId == stage.message.messageId)) Consequence.unit
        else Consequence.stateConflict("The retained Gmail message is no longer eligible"))
      admitted = found.copy(partial = stage.message.partialThread)
      _ <- exec_from(admit_retry_window(binding))
      body <- gmail.readOriginal(binding.source, admitted, stage.message.messageId,
        binding.conditions, math.max(1L, limit)).value.flatMap(result => exec_from(source_result(result)))
      delivery <- exec_from(TklMaterialDestinationAdapter.prepare(binding, state.selectionId, body).fold(
        _ => Consequence.stateConflict("Gmail original does not satisfy the retained Lake contribution"), Consequence.success))
      _ <- exec_from(if (delivery.originals.map(_.bytes.size.toLong).sum <= limit &&
        delivery.originals.forall(_.bytes.size.toLong <= resourcelimit)) Consequence.unit
        else Consequence.stateConflict("The original exceeds the extraction or destination capacity"))
    } yield delivery
  }
}
