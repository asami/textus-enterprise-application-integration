package org.simplemodeling.textus.enterpriseapplicationintegration

import cats.syntax.all.*
import org.goldenport.Consequence
import org.goldenport.cncf.action.FunctionalActionCall
import org.goldenport.cncf.directive.Query
import org.goldenport.cncf.entity.{EntityQuery, EntitySearchScope, EntityVisibilityScope}
import org.goldenport.cncf.security.SecuritySubject
import org.goldenport.cncf.unitofwork.ExecUowM
import org.goldenport.record.Record
import org.simplemodeling.model.datatype.EntityId
import org.simplemodeling.textus.enterpriseapplicationintegration.TklMaterialDeliveryClient.Decision
import org.simplemodeling.textus.enterpriseapplicationintegration.TklMaterialDestinationAdapter.OriginalResource

/** EAI-owned UnitOfWork operations for the bounded extraction continuation. */
/**
  * @since   Nov. 27, 2026
  * @version Dec. 29, 2026
  */
private[enterpriseapplicationintegration] trait ExtractionProgressActions extends FunctionalActionCall {
  import ExtractionProgressEntity.{Draft, Row, Saved}

  protected final def open_extraction(
    selectionId: String,
    binding: ExtractionConfiguration.GmailToLake,
    selected: Vector[ExtractionProgress.SelectedMessage]
  ): ExecUowM[Saved] = for {
    actor <- exec_from(_actor())
    progress <- exec_from(ExtractionProgress.open(actor, selectionId, binding, selected))
    draft <- exec_from(ExtractionProgressEntity.draft(progress))
    _ <- use_component_application_datastore()
    claimed <- entity_claim_or_load[Draft, Row](draft)
    saved <- _load(actor, claimed.id)
    _ <- exec_from(if (saved.progress.bindingFingerprint == progress.bindingFingerprint &&
      saved.progress.selected == progress.selected) Consequence.unit
      else Consequence.stateConflict("The retained extraction selection cannot be replaced"))
  } yield saved

  protected final def find_extraction(selectionId: String): ExecUowM[Option[Saved]] = for {
    actor <- exec_from(_actor())
    id <- exec_from(ExtractionProgressEntity.identity(actor, selectionId))
    _ <- use_component_application_datastore()
    matches <- entity_search(EntityQuery[Row](ExtractionProgressEntity.collectionId,
      Query.plan(Record.empty, where = Query.Eq("id", id.value), limit = Some(2)),
      scope = EntitySearchScope.Store, visibilityScope = Some(EntityVisibilityScope.Owner)))
    found <- matches.data.toVector match {
      case Vector() => exec_pure(Option.empty[Saved])
      case Vector(row) if row.id == id => _load(actor, id).map(Some(_))
      case _ => exec_from(Consequence.stateConflict("The retained extraction identity is ambiguous"))
    }
  } yield found

  protected final def read_extraction(selectionId: String): ExecUowM[Saved] = for {
    actor <- exec_from(_actor())
    id <- exec_from(ExtractionProgressEntity.identity(actor, selectionId))
    result <- _load(actor, id)
  } yield result

  protected final def change_extraction(id: EntityId, expectedRevision: Long)(
    change: (ExtractionProgress, String) => Consequence[ExtractionProgress]
  ): ExecUowM[Saved] = for {
    actor <- exec_from(_actor())
    before <- _load(actor, id)
    _ <- exec_from(_revision(before, expectedRevision))
    after <- exec_from(change(before.progress, actor))
    saved <- _save(before, after)
  } yield saved

  protected final def advance_lake(
    id: EntityId,
    expectedRevision: Long,
    original: Option[OriginalResource]
  ): ExecUowM[Saved] = for {
    actor <- exec_from(_actor())
    before <- _load(actor, id)
    _ <- exec_from(_revision(before, expectedRevision))
    stage <- exec_from(before.progress.current.fold[Consequence[ExtractionProgress.Current]](
      Consequence.stateConflict("There is no reserved extraction"))(Consequence.success))
    delivery <- exec_from(stage.delivery.fold[Consequence[ExtractionProgress.RetainedDelivery]](
      Consequence.stateConflict("There is no retained Lake contribution"))(Consequence.success))
    client = TklMaterialDeliveryClient.fromAction(core)
    step <- exec_from(_lake(client.inspect(delivery.expectation, stage.pending)))
    saved <- step match {
      case Decision.Observed(progress) =>
        exec_from(before.progress.observe(actor, progress)).flatMap(_save(before, _))
      case Decision.Proposed(intent) => for {
        _ <- exec_from(intent.command match {
          case TklMaterialDeliveryClient.Command.Upload(_, resource)
              if !original.exists(value => value.resourceId == resource && delivery.expectation.matches(value)) =>
            Consequence.stateConflict("The retained upload requires its exact original")
          case _ => Consequence.unit
        })
        admitted <- exec_from(before.progress.admit(actor, intent))
        reserved <- _save(before, admitted)
        result = client._dispatch_admitted(delivery.expectation, intent, original).fold(
          _ => TklMaterialDeliveryClient.Progress.AwaitingObservation(intent), identity)
        observed <- exec_from(reserved.progress.observe(actor, result))
        updated <- _save(reserved, observed)
      } yield updated
    }
  } yield saved

  private def _actor(): Consequence[String] = {
    val subject = SecuritySubject.from(core.executionContext.security)
    if (subject.isAuthenticated && (subject.isProviderAuthenticated || subject.isTrustedLocalAuthenticated))
      Consequence.success(subject.subjectId)
    else Consequence.securityAuthenticationRequired("Extraction requires an authenticated operator")
  }

  private def _load(actor: String, id: EntityId): ExecUowM[Saved] = for {
    _ <- exec_from(if ((id.collection: org.simplemodeling.model.datatype.EntityCollectionId) == ExtractionProgressEntity.collectionId) Consequence.unit
      else Consequence.argumentInvalid("Invalid extraction identity"))
    _ <- use_component_application_datastore()
    current <- entity_load_snapshot[Row](id)
    decoded <- exec_from(ExtractionProgressEntity.decode(current))
    _ <- exec_from(if (decoded.progress.permits(actor)) Consequence.unit
      else Consequence.securityPermissionDenied("Extraction owner does not match"))
  } yield decoded

  private def _save(before: Saved, after: ExtractionProgress): ExecUowM[Saved] =
    if (before.progress == after) exec_pure(before)
    else use_component_application_datastore().flatMap(_ =>
      entity_update(before.snapshot.entity.withProgress(ExtractionProgress._encode_json(after)), before.revision))
      .flatMap(snapshot => exec_from(ExtractionProgressEntity.decode(snapshot)))

  private def _revision(before: Saved, expected: Long): Consequence[Unit] =
    if (before.revision.value == expected) Consequence.unit else Consequence.stateConflict("Extraction revision changed")

  private def _lake[A](value: Either[TklMaterialDeliveryClient.Error, A]): Consequence[A] =
    value.fold(_ => Consequence.stateConflict("Lake delivery is unresolved"), Consequence.success)
}
