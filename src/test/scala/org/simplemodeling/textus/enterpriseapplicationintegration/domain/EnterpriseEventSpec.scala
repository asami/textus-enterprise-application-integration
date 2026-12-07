package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import java.time.Instant
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
 * Event equality and source-issued key semantics.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class EnterpriseEventSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _event = EnterpriseEvent(
    EnterpriseEvent.SCHEMA_VERSION,
    "fixture-document-source",
    "event-1",
    EventType.FileArrived,
    Instant.parse("2026-10-02T00:00:00Z"),
    FileArrived("fixture-document", "document-v1"),
    VersionedReference("fixture-observation", "1")
  )
  private val _nonempty_identity = Gen.nonEmptyListOf(Gen.alphaNumChar).map(_.mkString)
  private val _instant = Gen.choose(-1000000000L, 1000000000L).map(Instant.ofEpochSecond(_))
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)

  "EnterpriseEvent" should {
    "separate enterprise identity from delivery" which {
      "retains equal Events and keys across distinct attempts" in {
        Given("one complete typed Event and two independently recorded delivery attempts")
        val first = (_event, DeliveryAttempt("attempt-1", _event.occurredAt))
        val second = (_event.copy(), DeliveryAttempt("attempt-2", _event.occurredAt.plusSeconds(3)))
        When("the enterprise input and source-issued key are compared")
        val equality = first._1 == second._1
        val keys = (first._1.key, second._1.key)
        Then("delivery differences leave the complete Event and key equal")
        first._2 should not be second._2
        equality shouldBe true
        keys._1 shouldBe keys._2
      }

      "does not treat equal keys as complete Event equality" in {
        Given("two observations with the same source and event ID but different occurrence times")
        val changed = _event.copy(occurredAt = _event.occurredAt.plusSeconds(1))
        When("keys and complete Events are compared")
        val keys = (_event.key, changed.key)
        val equality = _event == changed
        Then("the keys agree while the complete Events differ")
        keys._1 shouldBe keys._2
        equality shouldBe false
      }

      "preserves lexical identities and equality for generated inputs and independent deliveries" in {
        Given("nonempty source/event IDs and independently generated delivery IDs and times")
        val property = Prop.forAll(
          _nonempty_identity, _nonempty_identity, _nonempty_identity,
          _nonempty_identity, _instant, _instant
        ) { (source, eventid, firstid, secondid, firsttime, secondtime) =>
          Given("a generated Event and two delivery records outside that Event")
          val event = _event.copy(sourceIdentity = source, eventId = eventid)
          val first = (event, DeliveryAttempt(firstid, firsttime))
          val second = (event.copy(), DeliveryAttempt(secondid, secondtime))
          val sourcechange = event.copy(sourceIdentity = source + " ")
          val idchange = event.copy(eventId = eventid + " ")
          When("the generated Events and exact keys are compared")
          val equality = first._1 == second._1
          val keys = (first._1.key, second._1.key, sourcechange.key, idchange.key)
          Then("attempts do not change equality and each lexical identity change separates its key")
          equality shouldBe true
          keys._1 shouldBe EventKey(source, eventid)
          keys._2 shouldBe keys._1
          keys._3 should not be keys._1
          keys._4 should not be keys._1
          true
        }
        When("at least 100 generated cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("every generated identity and delivery case satisfies the contract")
        result.passed shouldBe true
      }
    }

    "compare every available enterprise field" which {
      val fieldchanges = Vector(
        "schema version" -> _event.copy(schemaVersion = "teai.enterprise-event.v2"),
        "source identity" -> _event.copy(sourceIdentity = "other-source"),
        "event ID" -> _event.copy(eventId = "event-2"),
        "occurrence time" -> _event.copy(occurredAt = _event.occurredAt.plusNanos(1)),
        "document identity" -> _event.copy(payload = _event.payload.copy(documentId = "other-document")),
        "document revision" -> _event.copy(payload = _event.payload.copy(documentRevision = "document-v2")),
        "provenance identity" -> _event.copy(provenance = _event.provenance.copy(identity = "other-observation")),
        "provenance revision" -> _event.copy(provenance = _event.provenance.copy(revision = "2"))
      )
      fieldchanges.foreach { case (label, changed) =>
        s"distinguishes a changed $label" in {
          Given(s"a complete Event and a copy differing only in $label")
          val original = _event
          When("the complete typed Events are compared")
          val equality = original == changed
          Then("the changed field makes the Events unequal")
          equality shouldBe false
        }
      }

      "retains the sole closed EventType value in equality" in {
        Given("the closed EventType vocabulary and an Event using FileArrived")
        val available = EventType.values.toVector
        When("an Event is copied with the available FileArrived value")
        val copied = _event.copy(eventType = EventType.FileArrived)
        Then("FileArrived is the only available value and the complete copy remains equal")
        available shouldBe Vector(EventType.FileArrived)
        copied shouldBe _event
      }
    }
  }
}
