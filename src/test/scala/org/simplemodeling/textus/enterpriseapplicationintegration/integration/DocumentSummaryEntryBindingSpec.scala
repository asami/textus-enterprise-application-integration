package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import domain.statemachine.workflow.{StateMachineWorkflowAbi => WorkflowAbi, DocumentSummaryStateMachineWorkflow1}
import domain.statemachine.providedapi.{StateMachineProvidedApiAbi => ProvidedAbi, DocumentSummaryStateMachineProvidedApi1}
import org.goldenport.Consequence
import org.goldenport.cncf.workflow.{GeneratedEntryWorkflowAbi, WorkflowInstancePersistence}
import org.goldenport.observation.Taxonomy
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
 * Authentic generated declarations admitted by the native CNCF entry boundary.
 * Malformed copies are negative specimens only.
 *
 * @since Oct.  2, 2026
 * @version Dec.  7, 2026
 */
class DocumentSummaryEntryBindingSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _workflow = DocumentSummaryStateMachineWorkflow1.workflow
  private val _provided = DocumentSummaryStateMachineProvidedApi1.workflow
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)

  private def _binding_value(
    outcome: Consequence[WorkflowInstancePersistence.DefinitionBinding]
  ): WorkflowInstancePersistence.DefinitionBinding = {
    outcome match {
      case Consequence.Success(binding) => binding
      case other => fail(s"native entry admission must succeed: $other")
    }
  }

  private def _state_conflict(
    outcome: Consequence[WorkflowInstancePersistence.DefinitionBinding]
  ): Unit = {
    outcome match {
      case Consequence.Failure(conclusion) => conclusion.observation.taxonomy shouldBe Taxonomy.stateConflict
      case other => fail(s"entry admission must reject with structured stateConflict: $other")
    }
  }

  private def _projection(binding: WorkflowInstancePersistence.DefinitionBinding) = {
    (binding.workflowIdentity, binding.workflowRevision, binding.sourceCorrelation,
      binding.producerAbiIdentity, binding.workflowAbiIdentity, binding.bootstrapAbiIdentity,
      binding.producerRevision)
  }

  private def _workflow_source(rootline: Option[Int], definitionline: Option[Int]) = {
    _workflow.copy(source = _workflow.source.copy(
      root = _workflow.source.root.copy(line = rootline),
      definition = _workflow.source.definition.copy(line = definitionline)
    ))
  }

  private def _provided_source(rootline: Option[Int], definitionline: Option[Int]) = {
    _provided.copy(source = _provided.source.copy(
      root = _provided.source.root.copy(line = rootline),
      definition = _provided.source.definition.copy(line = definitionline)
    ))
  }

  private def _operation_copy(
    change: ProvidedAbi.Operation => ProvidedAbi.Operation
  ): ProvidedAbi.WorkflowDescriptor = {
    _provided.copy(providedOperations = _provided.providedOperations.map(change))
  }

  "DocumentSummaryEntryBinding" should {
    "admit the real generated entry" which {
      "returns a native binding that validates with the authored source correlation" in {
        Given("the actual compiled Cozy DocumentSummary Workflow and Provided API descriptors")
        val descriptors = (_workflow, _provided)
        When("the generated entry is admitted and the native binding validates itself")
        val binding = _binding_value(DocumentSummaryEntryBinding.bindGeneratedC)
        val validated = binding.validateC
        Then("native CNCF retains the fixed definition and actual producer provenance")
        _binding_value(validated) shouldBe binding
        binding.workflowIdentity.value shouldBe "DocumentSummary"
        binding.workflowRevision.value shouldBe "document-summary-v1"
        binding.producerAbiIdentity.value shouldBe GeneratedEntryWorkflowAbi.producerIdentity
        binding.workflowAbiIdentity.value shouldBe descriptors._1.schemaVersion
        binding.bootstrapAbiIdentity.value shouldBe descriptors._2.schemaVersion
        binding.producerRevision.value shouldBe "document-summary-v1"
        binding.sourceCorrelation.root.resource shouldBe "src/main/cozy/document-summary.cml"
        binding.sourceCorrelation.definition.resource shouldBe "src/main/cozy/document-summary.cml"
        binding.sourceCorrelation.root.line shouldBe 9
        binding.sourceCorrelation.definition.line shouldBe 11
        descriptors._1.source.root.line shouldBe Some(binding.sourceCorrelation.root.line)
        descriptors._1.source.definition.line shouldBe Some(binding.sourceCorrelation.definition.line)
        descriptors._2.source shouldBe ProvidedAbi.WorkflowSourceCorrelation(
          ProvidedAbi.SourceIdentity(Some(9)), ProvidedAbi.SourceIdentity(Some(11)))
        descriptors._2.providedOperations.map(_.inputType) shouldBe Vector(Some("FileArrivedCommand"))
        descriptors._2.providedOperations.map(_.resultType) shouldBe Vector(Some("GoalOutcomeResult"))
      }

      "preserves equal public projections through repeated native admissions" in {
        Given("the unchanged genuine generated descriptors")
        val descriptors = (_workflow, _provided)
        When("the typed adapter admits the same entry three times")
        val bindings = Vector.fill(3)(_binding_value(
          DocumentSummaryEntryBinding.bindC(descriptors._1, descriptors._2)))
        val validations = bindings.map(_.validateC)
        Then("all native bindings validate and their public projections agree")
        validations.map(_binding_value) shouldBe bindings
        bindings.map(_projection).distinct.size shouldBe 1
      }
    }

    "pin the TEAI identity, revision, State and Provided Operation" which {
      val variants = Vector(
        ("Workflow identity", _workflow.copy(identity = "OtherWorkflow"), _provided),
        ("Provided identity", _workflow, _provided.copy(identity = "OtherWorkflow")),
        ("correlated alternate identity", _workflow.copy(identity = "OtherWorkflow"), _provided.copy(identity = "OtherWorkflow")),
        ("Workflow revision", _workflow.copy(version = "other-v1"), _provided),
        ("Provided revision", _workflow, _provided.copy(version = "other-v1")),
        ("correlated alternate revision", _workflow.copy(version = "other-v1"), _provided.copy(version = "other-v1")),
        ("blank Workflow identity", _workflow.copy(identity = ""), _provided),
        ("blank Provided revision", _workflow, _provided.copy(version = "")),
        ("alternate State", _workflow.copy(states = _workflow.states.map(_.copy(name = "OtherPending"))), _provided),
        ("no State", _workflow.copy(states = Vector.empty), _provided),
        ("multiple States", _workflow.copy(states = _workflow.states ++ _workflow.states), _provided),
        ("alternate service", _workflow, _operation_copy(_.copy(service = "OtherService"))),
        ("alternate start operation", _workflow, _operation_copy(_.copy(name = "startOther"))),
        ("no Provided Operation", _workflow, _provided.copy(providedOperations = Vector.empty)),
        ("multiple Provided Operations", _workflow, _provided.copy(providedOperations = _provided.providedOperations ++ _provided.providedOperations)),
        ("unsupported Workflow schema", _workflow.copy(schemaVersion = "unsupported"), _provided),
        ("unsupported Provided schema", _workflow, _provided.copy(schemaVersion = "unsupported")),
        ("unsupported generator", _workflow, _provided.copy(generator = "unsupported")),
        ("missing input type", _workflow, _operation_copy(_.copy(inputType = None))),
        ("missing result type", _workflow, _operation_copy(_.copy(resultType = None))),
        ("blank input type", _workflow, _operation_copy(_.copy(inputType = Some("")))),
        ("blank result type", _workflow, _operation_copy(_.copy(resultType = Some("")))),
        ("alternate input type", _workflow, _operation_copy(_.copy(inputType = Some("other-input")))),
        ("alternate result type", _workflow, _operation_copy(_.copy(resultType = Some("other-result")))),
        ("correlated alternate types", _workflow, _operation_copy(_.copy(inputType = Some("other-type"), resultType = Some("other-type"))))
      )
      variants.foreach { case (label, workflow, provided) =>
        s"rejects $label while preserving subsequent genuine admission" in {
          Given(s"genuine descriptor copies malformed only for $label")
          val descriptors = (workflow, provided)
          When("the malformed pair and then the unchanged genuine pair request native admission")
          val rejected = DocumentSummaryEntryBinding.bindC(descriptors._1, descriptors._2)
          val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
          Then("the malformed pair is a structured conflict and the genuine pair remains admissible")
          _state_conflict(rejected)
          _binding_value(recovered).workflowIdentity.value shouldBe "DocumentSummary"
        }
      }
    }

    "distinguish declared physical types from logical wire identities" which {
      "rejects the logical input wire ID while preserving subsequent genuine admission" in {
        Given("a genuine Provided descriptor copy with the logical FileArrived wire ID as its input type")
        val provided = _operation_copy(_.copy(inputType = Some("teai.file-arrived.v1")))
        When("the malformed pair and then the unchanged genuine pair request native admission")
        val rejected = DocumentSummaryEntryBinding.bindC(_workflow, provided)
        val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
        Then("the wire ID is a structured conflict and the declared physical input still admits")
        _state_conflict(rejected)
        _binding_value(recovered).workflowIdentity.value shouldBe "DocumentSummary"
      }

      "rejects the logical result wire ID while preserving subsequent genuine admission" in {
        Given("a genuine Provided descriptor copy with the logical GoalOutcome wire ID as its result type")
        val provided = _operation_copy(_.copy(resultType = Some("teai.goal-outcome.v1")))
        When("the malformed pair and then the unchanged genuine pair request native admission")
        val rejected = DocumentSummaryEntryBinding.bindC(_workflow, provided)
        val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
        Then("the wire ID is a structured conflict and the declared physical result still admits")
        _state_conflict(rejected)
        _binding_value(recovered).workflowRevision.value shouldBe "document-summary-v1"
      }
    }

    "preserve actual source positions for native compatibility checking" which {
      val positions = Vector(None, Some(0), Some(-1))
      val missingorinvalid = positions.flatMap { position =>
        Vector(
          (s"Workflow root $position", _workflow_source(position, _workflow.source.definition.line), _provided),
          (s"Workflow definition $position", _workflow_source(_workflow.source.root.line, position), _provided),
          (s"Provided root $position", _workflow, _provided_source(position, _provided.source.definition.line)),
          (s"Provided definition $position", _workflow, _provided_source(_provided.source.root.line, position)),
          (s"State source $position", _workflow.copy(states = _workflow.states.map(state => state.copy(source = state.source.copy(line = position)))), _provided),
          (s"Operation source $position", _workflow, _operation_copy(operation => operation.copy(source = operation.source.copy(line = position))))
        )
      }
      val mismatched = Vector(
        ("positive Workflow root mismatch", _workflow_source(Some(10), _workflow.source.definition.line), _provided),
        ("positive Workflow definition mismatch", _workflow_source(_workflow.source.root.line, Some(12)), _provided),
        ("positive Provided root mismatch", _workflow, _provided_source(Some(10), _provided.source.definition.line)),
        ("positive Provided definition mismatch", _workflow, _provided_source(_provided.source.root.line, Some(12)))
      )
      (missingorinvalid ++ mismatched).foreach { case (label, workflow, provided) =>
        s"rejects $label without consuming the genuine entry" in {
          Given(s"actual descriptor copies with $label and otherwise unchanged contracts")
          val descriptors = (workflow, provided)
          When("the malformed pair and then the original pair request admission")
          val rejected = DocumentSummaryEntryBinding.bindC(descriptors._1, descriptors._2)
          val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
          Then("source incompatibility is stateConflict and the original source still admits")
          _state_conflict(rejected)
          _binding_value(recovered).sourceCorrelation.root.line shouldBe 9
        }
      }
    }

    "retain non-entry declaration counts" which {
      // These declarations are malformed negative specimens, never positive generator evidence.
      val operation = WorkflowAbi.Operation("NegativeService", "negativeOperation", None, None, WorkflowAbi.SourceIdentity(Some(42)))
      val action = WorkflowAbi.Action("negative-action", "negative", operation, None, WorkflowAbi.SourceIdentity(Some(42)))
      val required = WorkflowAbi.WorkflowRequiredOperationDescriptor(
        WorkflowAbi.StateMachineRequiredOperationIdentity("negative-capability"), "negative-action",
        WorkflowAbi.StateMachineOperationIdentity("NegativeService", "negativeOperation"), None, None,
        WorkflowAbi.SourceIdentity(Some(42)), WorkflowAbi.SourceIdentity(Some(42)))
      val variants = Vector(
        "Action" -> _workflow.copy(actions = Vector(action)),
        "Required SPI" -> _workflow.copy(requiredOperations = Vector(required)),
        "Action and Required SPI" -> _workflow.copy(actions = Vector(action), requiredOperations = Vector(required))
      )
      variants.foreach { case (label, workflow) =>
        s"allows native admission to reject injected $label" in {
          Given(s"a genuine Workflow copy with a nonempty $label declaration")
          val descriptor = workflow
          When("the injected copy and then the genuine pair request native admission")
          val rejected = DocumentSummaryEntryBinding.bindC(descriptor, _provided)
          val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
          Then("native count validation rejects and the unchanged entry remains valid")
          _state_conflict(rejected)
          _binding_value(recovered).workflowRevision.value shouldBe "document-summary-v1"
        }
      }
    }

    "reject varying incompatible contracts without affecting subsequent admission" which {
      "pins both descriptor identities and revisions for at least 100 generated trials" in {
        Given("incompatible prefixed text including Unicode and whitespace with varying suffixes")
        val text = for {
          prefix <- Gen.oneOf("別名 ", " \t", "Ω-name-")
          suffix <- Gen.choose(1, 1000000)
        } yield prefix + suffix.toString
        val property = Prop.forAll(text, text, text, text) { (workflowid, providedid, workflowrevision, providedrevision) =>
          Given("independently varying incompatible descriptor identities and revisions")
          val variants = Vector(
            (_workflow.copy(identity = workflowid), _provided),
            (_workflow, _provided.copy(identity = providedid)),
            (_workflow.copy(version = workflowrevision), _provided),
            (_workflow, _provided.copy(version = providedrevision)),
            (_workflow.copy(identity = workflowid, version = workflowrevision), _provided.copy(identity = workflowid, version = workflowrevision)),
            (_workflow.copy(identity = workflowid, version = workflowrevision), _provided.copy(identity = providedid, version = providedrevision))
          )
          When("each malformed generated pair is followed by genuine native admission")
          val outcomes = variants.map { case (workflow, provided) =>
            val rejected = DocumentSummaryEntryBinding.bindC(workflow, provided)
            val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
            (rejected, recovered)
          }
          Then("TEAI pinning rejects even correlated alternatives and preserves genuine admission")
          outcomes.foreach { case (rejected, recovered) =>
            _state_conflict(rejected)
            _binding_value(recovered).workflowIdentity.value shouldBe "DocumentSummary"
          }
          true
        }
        When("ScalaCheck interprets at least 100 varying contract trials")
        val result = Test.check(_parameters, property)
        Then("every incompatible trial rejects and every original pair admits")
        result.passed shouldBe true
      }

      "checks positive unequal and nonpositive source lines for at least 100 generated trials" in {
        Given("positive source positions excluding the authored 9/11 and varying nonpositive positions")
        val positive = Gen.choose(20, 1000000)
        val nonpositive = Gen.choose(-1000000, 0)
        val property = Prop.forAll(positive, nonpositive) { (line, invalidline) =>
          Given("varying unequal root/definition positions and invalid source positions")
          val variants = Vector(
            (_workflow_source(Some(line), Some(line + 1)), _provided_source(Some(line + 2), Some(line + 3))),
            (_workflow_source(Some(line), _workflow.source.definition.line), _provided),
            (_workflow_source(_workflow.source.root.line, Some(line)), _provided),
            (_workflow, _provided_source(Some(line), _provided.source.definition.line)),
            (_workflow, _provided_source(_provided.source.root.line, Some(line))),
            (_workflow_source(Some(invalidline), _workflow.source.definition.line), _provided),
            (_workflow_source(_workflow.source.root.line, Some(invalidline)), _provided),
            (_workflow, _provided_source(Some(invalidline), _provided.source.definition.line)),
            (_workflow, _provided_source(_provided.source.root.line, Some(invalidline))),
            (_workflow.copy(states = _workflow.states.map(state => state.copy(source = state.source.copy(line = Some(invalidline))))), _provided),
            (_workflow, _operation_copy(operation => operation.copy(source = operation.source.copy(line = Some(invalidline)))))
          )
          When("each invalid source pair is followed by native admission of the original pair")
          val outcomes = variants.map { case (workflow, provided) =>
            val rejected = DocumentSummaryEntryBinding.bindC(workflow, provided)
            val recovered = DocumentSummaryEntryBinding.bindC(_workflow, _provided)
            (rejected, recovered)
          }
          Then("entry admission rejects incompatible positions and retains the genuine authored correlation")
          outcomes.foreach { case (rejected, recovered) =>
            _state_conflict(rejected)
            _binding_value(recovered).sourceCorrelation.definition.line shouldBe 11
          }
          true
        }
        When("ScalaCheck interprets at least 100 varying source trials")
        val result = Test.check(_parameters, property)
        Then("every malformed source rejects while the original remains admissible")
        result.passed shouldBe true
      }
    }
  }
}
