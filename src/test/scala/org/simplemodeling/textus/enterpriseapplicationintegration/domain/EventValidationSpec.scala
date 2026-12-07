package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import java.time.Instant
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import ValidatedEvent.*

/**
 * Typed Event validation, rejection precedence and unchanged accepted input.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class EventValidationSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _scope = ConfiguredEventScope(
    "fixture-document-source", VersionedReference("fixture-document", "document-v1")
  )
  private val _event = EnterpriseEvent(
    EnterpriseEvent.SCHEMA_VERSION,
    _scope.sourceIdentity,
    "event-1",
    EventType.FileArrived,
    Instant.parse("2026-10-02T00:00:00Z"),
    FileArrived(_scope.document.identity, _scope.document.revision),
    VersionedReference("fixture-observation", "1")
  )
  private val _nonempty_identity = Gen.nonEmptyListOf(Gen.alphaNumChar).map(_.mkString)
  private val _instant = Gen.choose(-1000000000L, 1000000000L).map(Instant.ofEpochSecond(_))
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)

  "ValidatedEvent" should {
    "admit typed input within independently configured scope" which {
      "exposes the unchanged Event, key and input type" in {
        Given("the fixed source/document configuration and an exact valid Event")
        val event = _event
        val scope = _scope
        When("the Event is validated against the independent configuration")
        val result = ValidatedEvent.validate(event, scope)
        Then("the accepted input, exact key and declared input type are retained")
        result.map(_.event) shouldBe Right(event)
        result.map(_.key) shouldBe Right(EventKey(scope.sourceIdentity, event.eventId))
        result.map(_.inputTypeIdentity) shouldBe Right("teai.file-arrived.v1")
      }

      "uses lexical nonempty strings without trimming or adding format policy" in {
        Given("independent whitespace-containing configuration and nonempty whitespace identities")
        val scope = ConfiguredEventScope(" ", VersionedReference(" ", " "))
        val event = _event.copy(
          sourceIdentity = " ", eventId = " ", payload = FileArrived(" ", " "),
          provenance = VersionedReference(" ", " ")
        )
        When("the typed Event is validated")
        val result = ValidatedEvent.validate(event, scope)
        Then("the exact nonempty values are accepted unchanged")
        result.map(_.event) shouldBe Right(event)
      }

      "admits generated nonempty event IDs and occurrence times unchanged" in {
        Given("nonempty event IDs and varying explicitly generated Instants")
        val property = Prop.forAll(_nonempty_identity, _instant) { (eventid, occurredat) =>
          Given("a generated Event within the fixed configured document/source")
          val event = _event.copy(eventId = eventid, occurredAt = occurredat)
          When("the generated input is validated")
          val result = ValidatedEvent.validate(event, _scope)
          Then("the complete Event and exact key are unchanged")
          result.map(_.event) shouldBe Right(event)
          result.map(_.key) shouldBe Right(EventKey(_scope.sourceIdentity, eventid))
          true
        }
        When("at least 100 generated cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("every generated valid Event is admitted unchanged")
        result.passed shouldBe true
      }
    }

    "distinguish expected rejection values" which {
      val configurationcases = Vector(
        ("sourceIdentity", _scope.copy(sourceIdentity = "")),
        ("document.identity", _scope.copy(document = _scope.document.copy(identity = ""))),
        ("document.revision", _scope.copy(document = _scope.document.copy(revision = "")))
      )
      configurationcases.foreach { case (field, scope) =>
        s"rejects an empty configured $field" in {
          Given(s"an otherwise valid Event and configuration with empty $field")
          val event = _event
          When("the Event is validated against that configuration")
          val result = ValidatedEvent.validate(event, scope)
          Then("the exact invalid configuration field is reported")
          result shouldBe Left(EventRejection.InvalidConfiguration(field))
        }
      }

      val rejectioncases: Vector[(String, EnterpriseEvent, EventRejection)] = Vector(
        ("unsupported schema", _event.copy(schemaVersion = "teai.enterprise-event.v2"),
          EventRejection.UnsupportedSchemaVersion("teai.enterprise-event.v2")),
        ("empty schema", _event.copy(schemaVersion = ""), EventRejection.UnsupportedSchemaVersion("")),
        ("empty source", _event.copy(sourceIdentity = ""), EventRejection.EmptySourceIdentity),
        ("unconfigured source", _event.copy(sourceIdentity = "other-source"),
          EventRejection.UnconfiguredSource("other-source", _scope.sourceIdentity)),
        ("empty event ID", _event.copy(eventId = ""), EventRejection.EmptyEventId),
        ("document identity outside scope", _event.copy(payload = FileArrived("other-document", "document-v1")),
          EventRejection.DocumentOutsideScope(VersionedReference("other-document", "document-v1"), _scope.document)),
        ("document revision outside scope", _event.copy(payload = FileArrived("fixture-document", "document-v2")),
          EventRejection.DocumentOutsideScope(VersionedReference("fixture-document", "document-v2"), _scope.document)),
        ("empty provenance identity", _event.copy(provenance = _event.provenance.copy(identity = "")),
          EventRejection.InvalidProvenanceReference("identity")),
        ("empty provenance revision", _event.copy(provenance = _event.provenance.copy(revision = "")),
          EventRejection.InvalidProvenanceReference("revision"))
      )
      rejectioncases.foreach { case (label, event, rejection) =>
        s"reports $label without admitting input" in {
          Given(s"the fixed configuration and an Event with $label")
          val scope = _scope
          When("that typed Event is validated")
          val result = ValidatedEvent.validate(event, scope)
          Then("the corresponding closed rejection retains its diagnostic values")
          result shouldBe Left(rejection)
        }
      }

      "rejects generated nonmatching schema, source and document revisions" in {
        Given("generated suffixes that always differ from the configured lexical values")
        val property = Prop.forAll(_nonempty_identity) { suffix =>
          Given("three generated inputs independently outside schema, source and document revision")
          val schema = EnterpriseEvent.SCHEMA_VERSION + ":" + suffix
          val source = _scope.sourceIdentity + ":" + suffix
          val revision = _scope.document.revision + ":" + suffix
          val schemaevent = _event.copy(schemaVersion = schema)
          val sourceevent = _event.copy(sourceIdentity = source)
          val documentevent = _event.copy(payload = _event.payload.copy(documentRevision = revision))
          When("each independently invalid generated input is validated")
          val schemaresult = ValidatedEvent.validate(schemaevent, _scope)
          val sourceresult = ValidatedEvent.validate(sourceevent, _scope)
          val documentresult = ValidatedEvent.validate(documentevent, _scope)
          Then("each mismatch is rejected with the actual and configured values")
          schemaresult shouldBe Left(EventRejection.UnsupportedSchemaVersion(schema))
          sourceresult shouldBe Left(EventRejection.UnconfiguredSource(source, _scope.sourceIdentity))
          documentresult shouldBe Left(EventRejection.DocumentOutsideScope(
            VersionedReference(_scope.document.identity, revision), _scope.document
          ))
          true
        }
        When("at least 100 generated mismatch cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("no generated nonmatching input is admitted")
        result.passed shouldBe true
      }
    }

    "report the first failure in contract order" which {
      "prioritizes configured source, document identity and document revision" in {
        Given("an invalid Event and progressively repaired independently invalid configuration")
        val event = _event.copy(schemaVersion = "", sourceIdentity = "", eventId = "")
        val empty = ConfiguredEventScope("", VersionedReference("", ""))
        val sourcefixed = empty.copy(sourceIdentity = _scope.sourceIdentity)
        val identityfixed = sourcefixed.copy(document = VersionedReference(_scope.document.identity, ""))
        When("each configuration is validated before Event validation")
        val results = Vector(empty, sourcefixed, identityfixed).map(ValidatedEvent.validate(event, _))
        Then("configuration failures follow the exact declared field order")
        results shouldBe Vector(
          Left(EventRejection.InvalidConfiguration("sourceIdentity")),
          Left(EventRejection.InvalidConfiguration("document.identity")),
          Left(EventRejection.InvalidConfiguration("document.revision"))
        )
      }

      "prioritizes schema, source, event ID, document and provenance identity then revision" in {
        Given("inputs with simultaneous failures that are progressively repaired in contract order")
        val invalid = _event.copy(
          schemaVersion = "", sourceIdentity = "", eventId = "",
          payload = FileArrived("outside", "outside"), provenance = VersionedReference("", "")
        )
        val schemafixed = invalid.copy(schemaVersion = EnterpriseEvent.SCHEMA_VERSION)
        val sourcepresent = schemafixed.copy(sourceIdentity = "outside")
        val sourcefixed = sourcepresent.copy(sourceIdentity = _scope.sourceIdentity)
        val idfixed = sourcefixed.copy(eventId = "event-1")
        val documentfixed = idfixed.copy(payload = _event.payload)
        val provenancefixed = documentfixed.copy(provenance = VersionedReference("observation", ""))
        val events = Vector(invalid, schemafixed, sourcepresent, sourcefixed, idfixed, documentfixed, provenancefixed)
        When("each progressively repaired Event is validated")
        val results = events.map(ValidatedEvent.validate(_, _scope))
        Then("only the earliest remaining failure is reported")
        results shouldBe Vector(
          Left(EventRejection.UnsupportedSchemaVersion("")),
          Left(EventRejection.EmptySourceIdentity),
          Left(EventRejection.UnconfiguredSource("outside", _scope.sourceIdentity)),
          Left(EventRejection.EmptyEventId),
          Left(EventRejection.DocumentOutsideScope(VersionedReference("outside", "outside"), _scope.document)),
          Left(EventRejection.InvalidProvenanceReference("identity")),
          Left(EventRejection.InvalidProvenanceReference("revision"))
        )
      }
    }
  }
}
