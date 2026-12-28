package org.simplemodeling.textus.enterpriseapplicationintegration

import cats.Id
import cats.arrow.FunctionK
import cats.effect.{IO, Ref}
import cats.effect.unsafe.implicits.global
import java.nio.file.{Files, Path}
import java.time.{Instant, ZoneId}
import org.goldenport.Consequence
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.datastore.sql.SqlDataStore
import org.goldenport.cncf.entity.{EntityConcurrencyPolicy, EntityPersistent, EntitySnapshot, EntityStore}
import org.goldenport.cncf.entity.runtime.{EntityCollection, EntityDescriptor, EntityLoader, EntityMemoryPolicy,
  EntityRealm, EntityRealmState, EntityRuntimePlan, EntityStorage, PartitionStrategy}
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.enterpriseapplicationintegration.ExtractionProgressEntity.{Draft, Row, collectionId, revisionBinding}
import org.simplemodeling.textus.enterpriseapplicationintegration.TklMaterialDeliveryClient.{Command, Intent, Progress}
import org.goldenport.cncf.entity.EntityStoreRowMapping
import org.goldenport.record.Record

/**
  * @since   Nov. 27, 2026
  * @version Dec. 29, 2026
  */
final class ExtractionProgressSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  private val _owner = "synthetic-operator"
  private val _start = Instant.parse("2026-01-01T00:00:00Z")
  private val _conditions = GmailConditions(Set("team.example"), Set.empty, ZoneId.of("UTC"), _start,
    Instant.parse("2027-01-01T00:00:00Z"), Instant.parse("2026-12-04T00:00:00Z"))
  private val _binding = ExtractionBinding("binding", 1L, GmailSource("synthetic-account", "synthetic-key"),
    _conditions, TklMaterialDestination("test-lake"), ExtractionLimits(1, 2, 5), Instant.parse("2026-12-09T00:00:00Z"))
  private val _messages = Vector(
    ExtractionProgress.SelectedMessage("message1", "thread", true),
    ExtractionProgress.SelectedMessage("message2", "thread", true)
  )

  private def _deliver(message: ExtractionProgress.SelectedMessage, bytes: Vector[Byte]) = {
    val metadata = GmailSourceAdapter.Metadata(message.messageId, message.threadId, _start,
      Vector("author@team.example"), Vector.empty, Vector.empty)
    val original = GmailReadClient.Original(metadata, Vector(GmailReadClient.BodyPart("part", "text/plain", bytes)),
      partialThread = message.partialThread)
    TklMaterialDestinationAdapter.prepare(_binding, "selection1", original).toOption.value
  }

  private def _get[A](result: Consequence[A]): A = result.getOrElse(fail(result.toString))

  private def _with_store[A](file: Path)(run: ExecutionContext => A): A = {
    val provider = SqlDataStore.jdbc(s"jdbc:sqlite:$file")
    val context = ExecutionContext.create()
    context.dataStoreSpace.useDataStore(provider)
    val name = collectionId.print
    val state = Ref.unsafe[IO, EntityRealmState[Row]](EntityRealmState(Map.empty)).mapK(new FunctionK[IO, Id] {
      def apply[A](effect: IO[A]): A = effect.unsafeRunSync()
    })
    val realm = new EntityRealm[Row](name, EntityLoader[Row](_ => None), state)
    val descriptor = EntityDescriptor(collectionId,
      EntityRuntimePlan(entityName = name, memoryPolicy = EntityMemoryPolicy.LoadToMemory, workingSet = None,
        partitionStrategy = PartitionStrategy.byOrganizationMonthUTC, maxPartitions = 1, maxEntitiesPerPartition = 16,
        concurrencyPolicy = EntityConcurrencyPolicy.Optimistic),
      summon[EntityPersistent[Row]], revisionBinding = Some(revisionBinding))
    context.entitySpace.registerEntity(name, new EntityCollection(descriptor, EntityStorage(realm)))
    try run(context) finally _get(provider.closeC())
  }

  private def _state(snapshot: EntitySnapshot[Row]): ExtractionProgress =
    _get(ExtractionProgressEntity.decode(snapshot)).progress

  private def _save(snapshot: EntitySnapshot[Row], state: ExtractionProgress)(using ExecutionContext): EntitySnapshot[Row] =
    _get(EntityStore.standard().update(snapshot.entity.withProgress(ExtractionProgress._encode_json(state)), snapshot.revision))

  "CNCF-backed extraction progress" should {
    "read existing raw JSON checkpoint rows and preserve their physical representation" in {
      Given("the raw JSON written before progress used the semantic JSON datatype")
      val state = _get(ExtractionProgress.open(_owner, "selection1", _binding, _messages))
      val physical = ExtractionProgress._encode(state)
      val draft = _get(ExtractionProgressEntity.draft(state))
      val persistent = summon[EntityPersistent[Row]]
      val field = persistent.storeRowMapping.value.fields.find(_.logicalName == "progress").value
      val mapping = EntityStoreRowMapping(Vector(field))
      When("the current generated mapping reads that old physical field")
      val decoded = _get(mapping.decode(collectionId, Record.data("progress" -> physical)))
      Then("it returns the application checkpoint and writes the same raw JSON without a wrapper")
      decoded.getAny("progress").value shouldBe draft.progress
      _get(mapping.encode(collectionId, Record.data("progress" -> draft.progress)))
        .getString("progress").value shouldBe physical
    }

    "allow the same preparation after authoritative absence while retaining the reserved message" in {
      Given("a native preparation reservation persisted before any Lake operation")
      val root = Files.createDirectories(Path.of("target/eai-progress-spec")).toAbsolutePath
      val database = Files.createTempDirectory(root, "prepare-").resolve("extraction.sqlite")
      val seed = _get(ExtractionProgress.open(_owner, "selection1", _binding, _messages))
      val draft = _get(ExtractionProgressEntity.draft(seed))
      val delivery = _deliver(_messages.headOption.value, Vector[Byte](7, 8, 9))
      val intent = Intent(delivery.requestId, Command.Prepare)
      _with_store(database) { context =>
        given ExecutionContext = context
        val store = EntityStore.standard()
        _get(store.claimOrLoad[Draft, Row](draft))
        val opened = _get(store.loadSnapshot[Row](draft.id.value)).value
        val reserved = _save(opened, _get(_state(opened).reserveNext(_owner)))
        val retained = _save(reserved, _get(_state(reserved).retainDelivery(_owner, _binding, delivery.expectation)))
        val pending = _save(retained, _get(_state(retained).admit(_owner, intent)))
        _save(pending, _get(_state(pending).setStopped(_owner, true)))
      }

      When("the new owner observes absence while stopped and again after resuming")
      _with_store(database) { context =>
        given ExecutionContext = context
        val snapshot = _get(EntityStore.standard().loadSnapshot[Row](draft.id.value)).value
        val stopped = _state(snapshot)
        stopped.current.flatMap(_.pending) shouldBe Some(intent)
        stopped.observe(_owner, Progress.ReadmissionAllowed(intent)).toOption shouldBe Some(stopped)
        val resumed = _save(snapshot, _get(stopped.setStopped(_owner, false)))
        val active = _state(resumed)
        active.observe(_owner, Progress.AwaitingObservation(intent)).toOption shouldBe Some(active)
        _save(resumed, _get(active.observe(_owner, Progress.ReadmissionAllowed(intent))))
      }

      Then("a later advance can admit exactly the same request without freeing message or byte capacity")
      _with_store(database) { context =>
        given ExecutionContext = context
        val snapshot = _get(EntityStore.standard().loadSnapshot[Row](draft.id.value)).value
        val active = _state(snapshot)
        active.current.flatMap(_.pending) shouldBe None
        active.current.flatMap(_.delivery).map(_.expectation) shouldBe Some(delivery.expectation)
        active.chargedInBatch shouldBe 1
        active.remainingBytes shouldBe 2L
        _get(active.admit(_owner, intent)).current.flatMap(_.pending) shouldBe Some(intent)
      }
    }

    "retain the stopped state, pending registration and budget across separate SQLite opens" in {
      Given("one selected message admitted in a finite batch and a second waiting in the same selection")
      val root = Files.createDirectories(Path.of("target/eai-progress-spec")).toAbsolutePath
      val database = Files.createTempDirectory(root, "selection-").resolve("extraction.sqlite")
      val seed = _get(ExtractionProgress.open(_owner, "selection1", _binding, _messages))
      val draft = _get(ExtractionProgressEntity.draft(seed))
      val delivery = _deliver(_messages.headOption.value, Vector[Byte](7, 8, 9))
      val intent = Intent(delivery.requestId, Command.Finalize("synthetic-delivery"))
      _with_store(database) { context =>
        given ExecutionContext = context
        val store = EntityStore.standard()
        _get(store.claimOrLoad[Draft, Row](draft))
        val opened = _get(store.loadSnapshot[Row](draft.id.value)).value
        val reserved = _save(opened, _get(_state(opened).reserveNext(_owner)))
        val retained = _save(reserved, _get(_state(reserved).retainDelivery(_owner, _binding, delivery.expectation)))
        val pending = _save(retained, _get(_state(retained).admit(_owner, intent)))
        _save(pending, _get(_state(pending).setStopped(_owner, true)))
        store.update(retained.entity, retained.revision).isSuccess shouldBe false
      }

      When("a new native provider opens the database and receives the same confirmed registration")
      _with_store(database) { context =>
        given ExecutionContext = context
        val snapshot = _get(EntityStore.standard().loadSnapshot[Row](draft.id.value)).value
        val state = _state(snapshot)
        state.stopped shouldBe true
        state.current.flatMap(_.pending) shouldBe Some(intent)
        state.chargedInBatch shouldBe 1
        state.remainingBytes shouldBe 2L
        state.reserveNext(_owner).isSuccess shouldBe false
        state.setStopped("another-operator", false).isSuccess shouldBe false
        state.observe(_owner, Progress.AwaitingObservation(intent)).toOption shouldBe Some(state)
        val known = _get(state.observe(_owner, Progress.EffectObserved(intent, Some("urn:textus:klake:test:material:first"))))
        _save(snapshot, known)
      }

      Then("the reservation is settled once and the next batch reuses the remaining original budget")
      _with_store(database) { context =>
        given ExecutionContext = context
        val snapshot = _get(EntityStore.standard().loadSnapshot[Row](draft.id.value)).value
        val state = _state(snapshot)
        state.completed.map(_.materialRef) shouldBe Vector("urn:textus:klake:test:material:first")
        state.current shouldBe None
        val unstopped = _get(state.setStopped(_owner, false))
        unstopped.reserveNext(_owner).isSuccess shouldBe false
        val next = _get(_get(unstopped.nextBatch(_owner)).reserveNext(_owner))
        next.current.map(_.message) shouldBe Some(_messages(1))
        next.chargedMessages shouldBe 2
        next.chargedInBatch shouldBe 1
        next.remainingBytes shouldBe 2L
        next.retainDelivery(_owner, _binding, _deliver(_messages(1), Vector[Byte](1, 2, 3)).expectation).isSuccess shouldBe false
        val second = _get(next.retainDelivery(_owner, _binding, _deliver(_messages(1), Vector[Byte](1, 2)).expectation))
        second.remainingBytes shouldBe 0L
        _save(snapshot, second)
      }
    }
  }
}
