package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import ValidatedGoalOutcome.*

/**
 * Pure outcome validation, exact document references and first-failure order.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class GoalOutcomeValidationSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _document = VersionedReference("fixture-document", "document-v1")
  private val _other = VersionedReference("fixture-observation", "observation-v1")
  private val _facts = Vector(_document, _other, _document)
  private val _evidence = Vector(_other, _document, _other)
  private val _text = Gen.nonEmptyListOf(Gen.alphaNumChar).map(_.mkString)
  private val _additional_reference = for {
    identity <- _text
    revision <- _text
  } yield VersionedReference("additional:" + identity, revision)
  private val _additional_references = Gen.listOf(_additional_reference).map(_.toVector)
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)

  private def _variants(
    text: String, message: String,
    facts: Vector[VersionedReference], evidence: Vector[VersionedReference]
  ): Vector[GoalOutcome] = {
    Vector(
      GoalOutcome.Succeeded(text, facts, evidence),
      GoalOutcome.Failed(text, message, facts, evidence),
      GoalOutcome.Cancelled(text, facts, evidence)
    )
  }

  "ValidatedGoalOutcome" should {
    "retain valid application declarations" which {
      "accepts all three variants with the independently configured document" in {
        Given("the independent fixture document and complete success, failure and cancellation values")
        val document = _document
        val outcomes = _variants("summary or reason", "failure message", _facts, _evidence)
        When("each value is validated against the configured document")
        val results = outcomes.map(ValidatedGoalOutcome.validate(_, document))
        Then("all declarations and projections remain exact while failed and cancelled values remain non-success")
        results.map(_.map(_.outcome)) shouldBe outcomes.map(Right(_))
        results.map(_.map(_.typeIdentity)) shouldBe Vector.fill(3)(Right("teai.goal-outcome.v1"))
        results.map(_.map(_.isBusinessSuccess)) shouldBe Vector(Right(true), Right(false), Right(false))
        results.map(_.map(_.outcome.documentFactReferences)) shouldBe Vector.fill(3)(Right(_facts))
        results.map(_.map(_.outcome.evidenceReferences)) shouldBe Vector.fill(3)(Right(_evidence))
      }

      "accepts nonempty whitespace without trimming configuration, text or references" in {
        Given("an independent whitespace document and three whitespace-only variant declarations")
        val document = VersionedReference(" ", "\t")
        val facts = Vector(document, VersionedReference("\t", " "))
        val evidence = Vector(VersionedReference(" ", " "), document)
        val outcomes = _variants(" ", "\t", facts, evidence)
        When("each lexical nonempty input is validated")
        val results = outcomes.map(ValidatedGoalOutcome.validate(_, document))
        Then("the complete whitespace-containing declarations are accepted unchanged")
        results.map(_.map(_.outcome)) shouldBe outcomes.map(Right(_))
      }

      "preserves additional references, duplicates and their supplied order" in {
        Given("three declarations with well-formed additional references and duplicate document references")
        val facts = Vector(_other, _document, _other, _document)
        val evidence = Vector(_document, _document, _other)
        val outcomes = _variants("declared text", "failure message", facts, evidence)
        When("each declaration is validated")
        val results = outcomes.map(ValidatedGoalOutcome.validate(_, _document))
        Then("validation returns every supplied field and ordered duplicate reference unchanged")
        results.map(_.map(_.outcome)) shouldBe outcomes.map(Right(_))
        results.map(_.map(_.outcome.documentFactReferences)) shouldBe Vector.fill(3)(Right(facts))
        results.map(_.map(_.outcome.evidenceReferences)) shouldBe Vector.fill(3)(Right(evidence))
      }
    }

    "distinguish closed rejection reasons" which {
      val configurationcases = Vector(
        ("document.identity", _document.copy(identity = "")),
        ("document.revision", _document.copy(revision = ""))
      )
      configurationcases.foreach { case (field, document) =>
        s"rejects empty configured $field for every variant" in {
          Given(s"all valid variants and an independently configured empty $field")
          val outcomes = _variants("text", "message", _facts, _evidence)
          When("each outcome is validated against the invalid configuration")
          val results = outcomes.map(ValidatedGoalOutcome.validate(_, document))
          Then("the configured field is reported without admission")
          results shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.InvalidConfiguration(field)))
        }
      }

      val emptytextcases: Vector[(String, GoalOutcome, GoalOutcomeRejection)] = Vector(
        ("summary", GoalOutcome.Succeeded("", _facts, _evidence), GoalOutcomeRejection.EmptySummary),
        ("error code", GoalOutcome.Failed("", "message", _facts, _evidence), GoalOutcomeRejection.EmptyErrorCode),
        ("failure message", GoalOutcome.Failed("error", "", _facts, _evidence), GoalOutcomeRejection.EmptyFailureMessage),
        ("cancellation reason", GoalOutcome.Cancelled("", _facts, _evidence), GoalOutcomeRejection.EmptyCancellationReason)
      )
      emptytextcases.foreach { case (label, outcome, rejection) =>
        s"rejects empty required $label" in {
          Given(s"the valid document and references with an empty required $label")
          val document = _document
          When("the outcome is validated")
          val result = ValidatedGoalOutcome.validate(outcome, document)
          Then("the dedicated required-text rejection is returned")
          result shouldBe Left(rejection)
        }
      }

      val malformedcases = Vector(
        (0, "identity", Vector(VersionedReference("", "revision"), _document)),
        (0, "revision", Vector(VersionedReference("identity", ""), _document)),
        (2, "identity", Vector(_document, _other, VersionedReference("", "revision"))),
        (2, "revision", Vector(_document, _other, VersionedReference("identity", "")))
      )
      malformedcases.foreach { case (index, field, references) =>
        s"rejects facts with empty $field at index $index for every variant" in {
          Given(s"three variants with malformed facts $field at the original index $index")
          val outcomes = _variants("text", "message", references, _evidence)
          When("each outcome is validated")
          val results = outcomes.map(ValidatedGoalOutcome.validate(_, _document))
          Then("the original zero-based facts index and exact field are reported")
          results shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.InvalidFactReference(index, field)))
        }

        s"rejects evidence with empty $field at index $index for every variant" in {
          Given(s"three variants with malformed evidence $field at the original index $index")
          val outcomes = _variants("text", "message", _facts, references)
          When("each outcome is validated")
          val results = outcomes.map(ValidatedGoalOutcome.validate(_, _document))
          Then("the original zero-based evidence index and exact field are reported")
          results shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.InvalidEvidenceReference(index, field)))
        }
      }

      val missingcases = Vector(
        ("empty collection", Vector.empty[VersionedReference]),
        ("absent document", Vector(_other)),
        ("wrong document identity", Vector(_document.copy(identity = "other-document"))),
        ("wrong document revision", Vector(_document.copy(revision = "document-v2")))
      )
      missingcases.foreach { case (label, references) =>
        s"rejects facts with $label for every variant" in {
          Given(s"three variants whose facts have $label while evidence includes the expected document")
          val outcomes = _variants("text", "message", references, _evidence)
          When("the declarations are validated against the independent expected document")
          val results = outcomes.map(ValidatedGoalOutcome.validate(_, _document))
          Then("the exact independently expected fact reference is reported missing")
          results shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.MissingDocumentFact(_document)))
        }

        s"rejects evidence with $label for every variant" in {
          Given(s"three variants whose evidence has $label while facts include the expected document")
          val outcomes = _variants("text", "message", _facts, references)
          When("the declarations are validated against the independent expected document")
          val results = outcomes.map(ValidatedGoalOutcome.validate(_, _document))
          Then("the exact independently expected evidence reference is reported missing")
          results shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.MissingDocumentEvidence(_document)))
        }
      }
    }

    "report the first failure in declared order" which {
      val malformed = Vector(VersionedReference("", ""))
      val precedencecases: Vector[(String, GoalOutcome, VersionedReference, GoalOutcomeRejection)] = Vector(
        ("configured identity before revision and variant", GoalOutcome.Succeeded("", malformed, malformed),
          VersionedReference("", ""), GoalOutcomeRejection.InvalidConfiguration("document.identity")),
        ("configured revision before variant", GoalOutcome.Succeeded("", malformed, malformed),
          _document.copy(revision = ""), GoalOutcomeRejection.InvalidConfiguration("document.revision")),
        ("summary before facts and evidence", GoalOutcome.Succeeded("", malformed, malformed),
          _document, GoalOutcomeRejection.EmptySummary),
        ("error code before message, facts and evidence", GoalOutcome.Failed("", "", malformed, malformed),
          _document, GoalOutcomeRejection.EmptyErrorCode),
        ("failure message before facts and evidence", GoalOutcome.Failed("error", "", malformed, malformed),
          _document, GoalOutcomeRejection.EmptyFailureMessage),
        ("cancellation reason before facts and evidence", GoalOutcome.Cancelled("", malformed, malformed),
          _document, GoalOutcomeRejection.EmptyCancellationReason),
        ("malformed fact before missing fact and evidence", GoalOutcome.Succeeded("text", malformed, malformed),
          _document, GoalOutcomeRejection.InvalidFactReference(0, "identity")),
        ("missing fact before malformed evidence", GoalOutcome.Succeeded("text", Vector(_other), malformed),
          _document, GoalOutcomeRejection.MissingDocumentFact(_document)),
        ("malformed evidence before missing evidence", GoalOutcome.Succeeded("text", _facts, malformed),
          _document, GoalOutcomeRejection.InvalidEvidenceReference(0, "identity"))
      )
      precedencecases.foreach { case (label, outcome, document, rejection) =>
        s"prioritizes $label" in {
          Given(s"simultaneous invalid fields requiring $label")
          val input = outcome
          When("the declaration is validated against its independent configuration")
          val result = ValidatedGoalOutcome.validate(input, document)
          Then("only the first remaining failure is returned")
          result shouldBe Left(rejection)
        }
      }

      "checks the original reference index before later fields in facts and evidence" in {
        Given("an earlier empty revision followed by an empty identity and revision")
        val references = Vector(_document, VersionedReference("identity", ""), VersionedReference("", ""))
        val factoutcome = GoalOutcome.Succeeded("summary", references, _evidence)
        val evidenceoutcome = GoalOutcome.Succeeded("summary", _facts, references)
        When("the two independently malformed collections are validated")
        val factresult = ValidatedGoalOutcome.validate(factoutcome, _document)
        val evidenceresult = ValidatedGoalOutcome.validate(evidenceoutcome, _document)
        Then("the earlier index wins even though a later identity is also empty")
        factresult shouldBe Left(GoalOutcomeRejection.InvalidFactReference(1, "revision"))
        evidenceresult shouldBe Left(GoalOutcomeRejection.InvalidEvidenceReference(1, "revision"))
      }

      "checks identity before revision at the same later index in each collection" in {
        Given("a valid document followed by a reference with both fields empty")
        val references = Vector(_document, VersionedReference("", ""))
        val factoutcome = GoalOutcome.Succeeded("summary", references, _evidence)
        val evidenceoutcome = GoalOutcome.Succeeded("summary", _facts, references)
        When("both declarations are validated")
        val factresult = ValidatedGoalOutcome.validate(factoutcome, _document)
        val evidenceresult = ValidatedGoalOutcome.validate(evidenceoutcome, _document)
        Then("identity is the first malformed field at the actual index")
        factresult shouldBe Left(GoalOutcomeRejection.InvalidFactReference(1, "identity"))
        evidenceresult shouldBe Left(GoalOutcomeRejection.InvalidEvidenceReference(1, "identity"))
      }
    }

    "preserve generated reference semantics" which {
      "accepts generated complete declarations and permuted collections unchanged" in {
        Given("generated nonempty text and varied well-formed additional references")
        val property = Prop.forAll(_text, _text, _additional_references, _additional_references) {
          (text, message, additionalfacts, additionalevidence) =>
            Given("all variants with the expected document twice and independent additional references")
            val facts = Vector(_document) ++ additionalfacts ++ Vector(_document)
            val evidence = Vector(_document) ++ additionalevidence ++ Vector(_document)
            val outcomes = _variants(text, message, facts, evidence)
            val permuted = _variants(text, message, facts.reverse, evidence.reverse)
            When("the original declarations and reverse permutations are validated")
            val results = outcomes.map(ValidatedGoalOutcome.validate(_, _document))
            val permutationresults = permuted.map(ValidatedGoalOutcome.validate(_, _document))
            Then("admissibility is unchanged and every supplied order, duplicate and variant is retained")
            results.map(_.map(_.outcome)) shouldBe outcomes.map(Right(_))
            permutationresults.map(_.map(_.outcome)) shouldBe permuted.map(Right(_))
            results.map(_.map(_.isBusinessSuccess)) shouldBe Vector(Right(true), Right(false), Right(false))
            permutationresults.map(_.map(_.outcome.documentFactReferences)) shouldBe Vector.fill(3)(Right(facts.reverse))
            permutationresults.map(_.map(_.outcome.evidenceReferences)) shouldBe Vector.fill(3)(Right(evidence.reverse))
            results.map(_.map(_.typeIdentity)) shouldBe Vector.fill(3)(Right("teai.goal-outcome.v1"))
            true
        }
        When("at least 100 generated declarations and permutations are interpreted")
        val result = Test.check(_parameters, property)
        Then("all valid generated inputs are returned without normalization")
        result.passed shouldBe true
      }

      "requires the exact document after every duplicate is removed from either collection" in {
        Given("generated additional references that cannot equal the independent fixture document")
        val property = Prop.forAll(_text, _additional_references, _additional_references) {
          (text, additionalfacts, additionalevidence) =>
            Given("valid duplicate document references with every exact document removed from one side")
            val facts = Vector(_document, _document) ++ additionalfacts
            val evidence = additionalevidence ++ Vector(_document, _document)
            val withoutfacts = _variants(text, text, facts.filterNot(_ == _document), evidence)
            val withoutevidence = _variants(text, text, facts, evidence.filterNot(_ == _document))
            When("all variants missing their exact document on each independent side are validated")
            val factresults = withoutfacts.map(ValidatedGoalOutcome.validate(_, _document))
            val evidenceresults = withoutevidence.map(ValidatedGoalOutcome.validate(_, _document))
            Then("each collection independently requires the expected document")
            factresults shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.MissingDocumentFact(_document)))
            evidenceresults shouldBe Vector.fill(3)(Left(GoalOutcomeRejection.MissingDocumentEvidence(_document)))
            true
        }
        When("at least 100 generated document-removal cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("no declaration lacking an exact document on either side is accepted")
        result.passed shouldBe true
      }

      "rejects generated near-miss document identities and revisions for every variant" in {
        Given("nonempty generated suffixes for exact identity and revision differences")
        val property = Prop.forAll(_text) { suffix =>
          Given("well-formed near-miss references on each independent side of every variant")
          val nearidentity = _document.copy(identity = _document.identity + ":" + suffix)
          val nearrevision = _document.copy(revision = _document.revision + ":" + suffix)
          val missingfacts = Vector(nearidentity, nearrevision).flatMap { reference =>
            _variants(suffix, suffix, Vector(reference), _evidence)
          }
          val missingevidence = Vector(nearidentity, nearrevision).flatMap { reference =>
            _variants(suffix, suffix, _facts, Vector(reference))
          }
          When("the near-miss declarations are validated against the unchanged configured document")
          val factresults = missingfacts.map(ValidatedGoalOutcome.validate(_, _document))
          val evidenceresults = missingevidence.map(ValidatedGoalOutcome.validate(_, _document))
          Then("both exact identity and exact revision are required without adopting submitted references")
          factresults shouldBe Vector.fill(6)(Left(GoalOutcomeRejection.MissingDocumentFact(_document)))
          evidenceresults shouldBe Vector.fill(6)(Left(GoalOutcomeRejection.MissingDocumentEvidence(_document)))
          true
        }
        When("at least 100 generated near-miss cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("no generated near miss establishes the expected document")
        result.passed shouldBe true
      }
    }

    "remain independent across pure validation calls" which {
      "accepts a later valid declaration after rejecting an invalid declaration" in {
        Given("one invalid summary and one complete valid summary with the same independent document")
        val invalid = GoalOutcome.Succeeded("", _facts, _evidence)
        val valid = GoalOutcome.Succeeded("summary", _facts, _evidence)
        When("the invalid declaration and then the valid declaration are purely validated")
        val rejected = ValidatedGoalOutcome.validate(invalid, _document)
        val accepted = ValidatedGoalOutcome.validate(valid, _document)
        Then("the rejected input leaves no hidden validation state affecting the valid value")
        rejected shouldBe Left(GoalOutcomeRejection.EmptySummary)
        accepted.map(_.outcome) shouldBe Right(valid)
      }
    }
  }
}
