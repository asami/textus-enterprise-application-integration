package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
 * Exact application outcome values and declared business success.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class GoalOutcomeSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _document = VersionedReference("fixture-document", "document-v1")
  private val _other = VersionedReference("fixture-observation", "observation-v1")
  private val _facts = Vector(_document, _other, _document)
  private val _evidence = Vector(_other, _document, _other)
  private val _succeeded: GoalOutcome.Succeeded = GoalOutcome.Succeeded("summary", _facts, _evidence)
  private val _failed: GoalOutcome.Failed = GoalOutcome.Failed("source-error", "could not summarize", _facts, _evidence)
  private val _cancelled: GoalOutcome.Cancelled = GoalOutcome.Cancelled("requested cancellation", _facts, _evidence)
  private val _text = Gen.nonEmptyListOf(Gen.alphaNumChar).map(_.mkString)
  private val _reference = for {
    identity <- _text
    revision <- _text
  } yield VersionedReference(identity, revision)
  private val _references = Gen.listOf(_reference).map(_.toVector)
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)

  "GoalOutcome" should {
    "retain declared variant fields" which {
      "retains Succeeded summary and exact reference collections" in {
        Given("a summary and facts/evidence with distinct order and duplicates")
        val summary = "summary"
        val facts = _facts
        val evidence = _evidence
        When("a successful application outcome is declared")
        val outcome: GoalOutcome.Succeeded = GoalOutcome.Succeeded(summary, facts, evidence)
        Then("every field and common projection is unchanged and business success is declared")
        outcome.summary shouldBe summary
        outcome.facts shouldBe facts
        outcome.evidence shouldBe evidence
        outcome.documentFactReferences shouldBe facts
        outcome.evidenceReferences shouldBe evidence
        outcome.isBusinessSuccess shouldBe true
      }

      "retains Failed error and message without declaring business success" in {
        Given("an error code, message and complete reference collections")
        val errorcode = "source-error"
        val message = "could not summarize"
        When("a failed application outcome is declared")
        val outcome: GoalOutcome.Failed = GoalOutcome.Failed(errorcode, message, _facts, _evidence)
        Then("the error and references remain exact and the declaration is non-success")
        outcome.errorCode shouldBe errorcode
        outcome.message shouldBe message
        outcome.facts shouldBe _facts
        outcome.evidence shouldBe _evidence
        outcome.documentFactReferences shouldBe _facts
        outcome.evidenceReferences shouldBe _evidence
        outcome.isBusinessSuccess shouldBe false
        outcome should not be _succeeded
      }

      "retains Cancelled reason without declaring business success" in {
        Given("a cancellation reason and complete reference collections")
        val reason = "requested cancellation"
        When("a cancelled application outcome is declared")
        val outcome: GoalOutcome.Cancelled = GoalOutcome.Cancelled(reason, _facts, _evidence)
        Then("the reason and references remain exact and the declaration is non-success")
        outcome.reason shouldBe reason
        outcome.facts shouldBe _facts
        outcome.evidence shouldBe _evidence
        outcome.documentFactReferences shouldBe _facts
        outcome.evidenceReferences shouldBe _evidence
        outcome.isBusinessSuccess shouldBe false
        outcome should not be _succeeded
        outcome should not be _failed
      }
    }

    "compare complete typed values" which {
      val textchanges: Vector[(String, GoalOutcome, GoalOutcome)] = Vector(
        ("summary", _succeeded, _succeeded.copy(summary = "different summary")),
        ("error code", _failed, _failed.copy(errorCode = "other-error")),
        ("failure message", _failed, _failed.copy(message = "other message")),
        ("cancellation reason", _cancelled, _cancelled.copy(reason = "other reason"))
      )
      textchanges.foreach { case (label, original, changed) =>
        s"distinguishes a changed $label" in {
          Given(s"two outcomes differing only in their required $label")
          val values = (original, changed)
          When("the complete typed outcomes are compared")
          val equality = values._1 == values._2
          Then("the required field difference makes the values unequal")
          equality shouldBe false
        }
      }

      val referencechanges = Vector(
        ("identity", _facts.updated(0, _document.copy(identity = "other-document"))),
        ("revision", _facts.updated(0, _document.copy(revision = "document-v2"))),
        ("order", Vector(_other, _document, _document)),
        ("duplicate count", Vector(_document, _other))
      )
      referencechanges.foreach { case (label, references) =>
        s"distinguishes facts $label for every variant" in {
          Given(s"all three variants and facts differing in $label")
          val pairs = Vector(
            (_succeeded, _succeeded.copy(facts = references)),
            (_failed, _failed.copy(facts = references)),
            (_cancelled, _cancelled.copy(facts = references))
          )
          When("each original is compared with its changed facts value")
          val equalities = pairs.map { case (original, changed) => original == changed }
          Then("every variant distinguishes the facts difference")
          equalities shouldBe Vector(false, false, false)
        }
      }

      val evidencechanges = Vector(
        ("identity", _evidence.updated(0, _other.copy(identity = "other-evidence"))),
        ("revision", _evidence.updated(0, _other.copy(revision = "observation-v2"))),
        ("order", Vector(_document, _other, _other)),
        ("duplicate count", Vector(_other, _document))
      )
      evidencechanges.foreach { case (label, references) =>
        s"distinguishes evidence $label for every variant" in {
          Given(s"all three variants and evidence differing in $label")
          val pairs = Vector(
            (_succeeded, _succeeded.copy(evidence = references)),
            (_failed, _failed.copy(evidence = references)),
            (_cancelled, _cancelled.copy(evidence = references))
          )
          When("each original is compared with its changed evidence value")
          val equalities = pairs.map { case (original, changed) => original == changed }
          Then("every variant distinguishes the evidence difference")
          equalities shouldBe Vector(false, false, false)
        }
      }

      "preserves generated complete copies and reference projections across all variants" in {
        Given("nonempty generated text and versioned reference vectors")
        val property = Prop.forAll(_text, _text, _references, _references) {
          (text, message, facts, evidence) =>
            Given("three generated variant declarations with the same supplied references")
            val succeeded: GoalOutcome.Succeeded = GoalOutcome.Succeeded(text, facts, evidence)
            val failed: GoalOutcome.Failed = GoalOutcome.Failed(text, message, facts, evidence)
            val cancelled: GoalOutcome.Cancelled = GoalOutcome.Cancelled(text, facts, evidence)
            val outcomes = Vector(succeeded, failed, cancelled)
            When("complete copies, projections and required-text changes are interpreted")
            val copies = Vector(succeeded.copy(), failed.copy(), cancelled.copy())
            val projections = outcomes.map(o => (o.documentFactReferences, o.evidenceReferences))
            val success = outcomes.map(_.isBusinessSuccess)
            val textchanges = Vector(
              succeeded.copy(summary = text + " "),
              failed.copy(errorCode = text + " "),
              failed.copy(message = message + " "),
              cancelled.copy(reason = text + " ")
            )
            Then("copies retain all values, text changes distinguish values and non-success remains explicit")
            copies shouldBe outcomes
            projections shouldBe Vector.fill(3)((facts, evidence))
            success shouldBe Vector(true, false, false)
            textchanges(0) should not be succeeded
            textchanges(1) should not be failed
            textchanges(2) should not be failed
            textchanges(3) should not be cancelled
            failed should not be succeeded
            cancelled should not be succeeded
            GoalOutcome.TYPE_IDENTITY shouldBe "teai.goal-outcome.v1"
            true
        }
        When("at least 100 generated value cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("all generated variants preserve exact value semantics")
        result.passed shouldBe true
      }
    }
  }
}
