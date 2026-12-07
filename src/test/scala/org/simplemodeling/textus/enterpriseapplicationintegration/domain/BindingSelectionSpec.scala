package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import java.time.Instant
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import ValidatedEvent.*

/**
 * Fresh Binding matching without receipt, dispatch or runtime interpretation.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
class BindingSelectionSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _scope = ConfiguredEventScope(
    "fixture-document-source", VersionedReference("fixture-document", "document-v1")
  )
  private val _event = EnterpriseEvent(
    EnterpriseEvent.SCHEMA_VERSION, _scope.sourceIdentity, "event-1", EventType.FileArrived,
    Instant.parse("2026-10-02T00:00:00Z"),
    FileArrived(_scope.document.identity, _scope.document.revision),
    VersionedReference("fixture-observation", "1")
  )
  private val _validated_event: ValidatedEvent = ValidatedEvent.validate(_event, _scope).fold(
    rejection => fail(s"Invalid Binding specification input: $rejection"),
    identity
  )
  private val _binding = IntegrationBinding(
    bindingId = "fixture-document-summary",
    bindingVersion = "1",
    sourceIdentity = _scope.sourceIdentity,
    eventType = EventType.FileArrived,
    inputTypeIdentity = "teai.file-arrived.v1",
    componentIdentity = "EnterpriseApplicationIntegration",
    startOperation = "SummaryWorkflowService.startSummary",
    workflowIdentity = "DocumentSummary",
    workflowRevision = "document-summary-v1",
    inputMappingRevision = "1",
    deterministicEndpoint = "fixture-document-read",
    delegationEndpoint = "fixture-goal-delegation",
    resultTypeIdentity = "teai.goal-outcome.v1",
    resultContractRevision = "1"
  )
  private val _nonempty_identity = Gen.nonEmptyListOf(Gen.alphaNumChar).map(_.mkString)
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)

  "BindingSelection" should {
    "interpret exact fresh-admission matches" which {
      "rejects an empty candidate collection with the Event key" in {
        Given("a validated Event and no candidate Bindings")
        val event = _validated_event
        val candidates = Vector.empty[IntegrationBinding]
        When("fresh matching is requested")
        val result = BindingSelection.select(event, candidates)
        Then("the absence of a match carries the exact source/event key")
        result shouldBe Left(BindingRejection.NoMatch(_event.key))
      }

      "retains every field of the single exact Binding" in {
        Given("a validated Event and the complete declared fourteen-field fixture Binding")
        val event = _validated_event
        val candidates = Vector(_binding)
        When("fresh matching is requested")
        val result = BindingSelection.select(event, candidates)
        Then("the full Binding is selected unchanged")
        result shouldBe Right(_binding)
      }

      val mismatchcases = Vector(
        "source identity" -> _binding.copy(sourceIdentity = "other-source"),
        "input type identity" -> _binding.copy(inputTypeIdentity = "teai.other-input.v1"),
        "source whitespace" -> _binding.copy(sourceIdentity = _binding.sourceIdentity + " "),
        "input type whitespace" -> _binding.copy(inputTypeIdentity = _binding.inputTypeIdentity + " ")
      )
      mismatchcases.foreach { case (label, candidate) =>
        s"does not coerce a mismatched $label into a match" in {
          Given(s"a validated Event and a Binding differing only in $label")
          val event = _validated_event
          val candidates = Vector(candidate)
          When("fresh matching is requested")
          val result = BindingSelection.select(event, candidates)
          Then("the exact mismatch yields NoMatch")
          result shouldBe Left(BindingRejection.NoMatch(_event.key))
        }
      }
    }

    "reject ambiguous matches" which {
      "counts identical duplicate entries instead of selecting one" in {
        Given("a validated Event and two equal matching Binding entries")
        val event = _validated_event
        val candidates = Vector(_binding, _binding)
        When("fresh matching is requested")
        val result = BindingSelection.select(event, candidates)
        Then("both entries contribute to the actual ambiguity count")
        result shouldBe Left(BindingRejection.Ambiguous(_event.key, 2))
      }

      "counts all matching entries while excluding mismatches" in {
        Given("three matching Bindings with different metadata and one source mismatch")
        val event = _validated_event
        val candidates = Vector(
          _binding, _binding.copy(bindingVersion = "2"),
          _binding.copy(bindingId = "another-binding"), _binding.copy(sourceIdentity = "other-source")
        )
        When("fresh matching is requested")
        val result = BindingSelection.select(event, candidates)
        Then("the result reports three matches without choosing by metadata or order")
        result shouldBe Left(BindingRejection.Ambiguous(_event.key, 3))
      }
    }

    "remain independent of candidate order" which {
      "selects the complete sole match across generated permutations" in {
        Given("all permutations of one match and two independently mismatching candidates")
        val candidates = Vector(
          _binding,
          _binding.copy(sourceIdentity = "other-source"),
          _binding.copy(inputTypeIdentity = "teai.other-input.v1")
        )
        val orders = Gen.oneOf(candidates.permutations.toVector)
        val property = Prop.forAll(orders) { bindings =>
          Given("a validated Event and a generated ordering containing exactly one match")
          val event = _validated_event
          When("that candidate ordering is interpreted")
          val result = BindingSelection.select(event, bindings)
          Then("the complete original fixture Binding is retained")
          result shouldBe Right(_binding)
          true
        }
        When("at least 100 generated orderings are interpreted")
        val result = Test.check(_parameters, property)
        Then("candidate order never changes the unique selection")
        result.passed shouldBe true
      }

      "ignores generated nonmatching sources and input types without changing selected metadata" in {
        Given("generated lexical suffixes and positions for a unique exact match")
        val property = Prop.forAll(_nonempty_identity, Gen.choose(0, 2)) { (suffix, position) =>
          Given("a selected Binding with varying metadata and two generated mismatches")
          val event = _validated_event
          val selected = _binding.copy(
            bindingId = _binding.bindingId + suffix,
            bindingVersion = suffix,
            componentIdentity = _binding.componentIdentity + suffix,
            startOperation = _binding.startOperation + suffix,
            workflowIdentity = _binding.workflowIdentity + suffix,
            workflowRevision = _binding.workflowRevision + suffix,
            inputMappingRevision = suffix,
            deterministicEndpoint = _binding.deterministicEndpoint + suffix,
            delegationEndpoint = _binding.delegationEndpoint + suffix,
            resultTypeIdentity = _binding.resultTypeIdentity + suffix,
            resultContractRevision = suffix
          )
          val mismatches = Vector(
            _binding.copy(sourceIdentity = _scope.sourceIdentity + ":" + suffix),
            _binding.copy(inputTypeIdentity = _binding.inputTypeIdentity + ":" + suffix)
          )
          val candidates = mismatches.patch(position, Vector(selected), 0)
          When("the candidates with one exact match are interpreted")
          val result = BindingSelection.select(event, candidates)
          Then("nonmatching candidates cannot change any selected metadata")
          result shouldBe Right(selected)
          true
        }
        When("at least 100 generated mismatch and metadata cases are interpreted")
        val result = Test.check(_parameters, property)
        Then("the exact matching Binding is always preserved in full")
        result.passed shouldBe true
      }

      "rejects multiple-match permutations including identical entries" in {
        Given("all permutations of two equal matching entries, another match and a mismatch")
        val candidates = Vector(
          _binding, _binding, _binding.copy(bindingVersion = "2"),
          _binding.copy(inputTypeIdentity = "teai.other-input.v1")
        )
        val orders = Gen.oneOf(candidates.permutations.toVector)
        val property = Prop.forAll(orders) { bindings =>
          Given("a validated Event and a generated ordering containing three matches")
          val event = _validated_event
          When("that candidate ordering is interpreted")
          val result = BindingSelection.select(event, bindings)
          Then("the actual ambiguity count remains three in every ordering")
          result shouldBe Left(BindingRejection.Ambiguous(_event.key, 3))
          true
        }
        When("at least 100 generated ambiguous orderings are interpreted")
        val result = Test.check(_parameters, property)
        Then("candidate order never chooses a winner among multiple matches")
        result.passed shouldBe true
      }
    }
  }
}
