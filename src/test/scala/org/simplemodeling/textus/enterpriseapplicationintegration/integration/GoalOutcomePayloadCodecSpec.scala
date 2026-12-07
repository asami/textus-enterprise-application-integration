package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import io.circe.Json
import org.goldenport.Consequence
import org.goldenport.cncf.component.ComponentId
import org.goldenport.cncf.workflow.{ContextReference, ContextSnapshot, ContinuationIdentity,
  StateMachineRevision, StateMachineRunIdentity, WorkflowResultJsonV1, WorkflowTerminalJsonV1}
import org.goldenport.cncf.workflow.WorkflowInstancePersistence.{InstanceIdentity, WorkflowDefinitionIdentity, WorkflowDefinitionRevision}
import org.goldenport.cncf.workflow.WorkflowProtocolV1.*
import org.goldenport.observation.Taxonomy
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.enterpriseapplicationintegration.domain.{GoalOutcome, GoalOutcomeJsonRejection, VersionedReference}

/**
 * Lossless application outcomes in genuine native Terminal and result wire values.
 * Serialization fixtures do not demonstrate persisted completion or admission.
 *
 * @since Oct.  3, 2026
 * @version Oct.  3, 2026
 */
class GoalOutcomePayloadCodecSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _facts = Vector(VersionedReference("document", "v1"), VersionedReference("観測", "β"),
    VersionedReference("document", "v1"))
  private val _evidence = Vector(VersionedReference("proof", "r1"), VersionedReference("proof", "r1"),
    VersionedReference("別証拠", "r2"))
  private val _facts_ast = Json.arr(
    Json.obj("identity" -> Json.fromString("document"), "revision" -> Json.fromString("v1")),
    Json.obj("identity" -> Json.fromString("観測"), "revision" -> Json.fromString("β")),
    Json.obj("identity" -> Json.fromString("document"), "revision" -> Json.fromString("v1")))
  private val _evidence_ast = Json.arr(
    Json.obj("identity" -> Json.fromString("proof"), "revision" -> Json.fromString("r1")),
    Json.obj("identity" -> Json.fromString("proof"), "revision" -> Json.fromString("r1")),
    Json.obj("identity" -> Json.fromString("別証拠"), "revision" -> Json.fromString("r2")))
  private val _fixtures: Vector[GoalOutcome] = Vector(
    GoalOutcome.Succeeded("要約λ🙂\"\\\n", _facts, _evidence),
    GoalOutcome.Failed("error\tβ", "message\"\\\n", _facts, _evidence),
    GoalOutcome.Cancelled("理由\tλ", _facts, _evidence)
  )
  private val _fixture_asts = Vector(
    Json.obj("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString("要約λ🙂\"\\\n"),
      "facts" -> _facts_ast, "evidence" -> _evidence_ast),
    Json.obj("outcome" -> Json.fromString("Failed"), "errorCode" -> Json.fromString("error\tβ"),
      "message" -> Json.fromString("message\"\\\n"), "facts" -> _facts_ast, "evidence" -> _evidence_ast),
    Json.obj("outcome" -> Json.fromString("Cancelled"), "reason" -> Json.fromString("理由\tλ"),
      "facts" -> _facts_ast, "evidence" -> _evidence_ast)
  )
  private val _tags = Vector("Succeeded", "Failed", "Cancelled")
  private val _handle = WorkflowHandle(ComponentId("org.simplemodeling.textus.EnterpriseApplicationIntegration"),
    WorkflowDefinitionIdentity("DocumentSummary"), WorkflowDefinitionRevision("document-summary-v1"),
    InstanceIdentity("fixture-instance-1"), "cncf.workflow-protocol.v1")
  private val _presentation = MinimalPresentation("Fixture outcome", "Declared terminal result",
    Some("fixture summary"), Some("inspect fixture"), Some("fixture reason"), Some("fixture progress"))
  private val _handle_ast = Json.obj(
    "componentIdentity" -> Json.fromString("org.simplemodeling.textus.EnterpriseApplicationIntegration"),
    "workflowIdentity" -> Json.fromString("DocumentSummary"),
    "workflowRevision" -> Json.fromString("document-summary-v1"),
    "instanceIdentity" -> Json.fromString("fixture-instance-1"),
    "protocolVersion" -> Json.fromString("cncf.workflow-protocol.v1"))
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)
  private val _text = Gen.frequency(
    2 -> Gen.const(""), 2 -> Gen.const(" \t\n"),
    3 -> Gen.oneOf("日本語λ🙂", "\"\\\n\r\t", "é漢字"),
    5 -> Gen.listOf(Gen.oneOf('a', 'Z', '0', '漢', 'λ', '\n', '\t', '\\', '"')).map(_.mkString)
  )
  private val _reference = for {
    identity <- _text
    revision <- _text
  } yield VersionedReference(identity, revision)
  private val _references = for {
    size <- Gen.choose(1, 5)
    references <- Gen.listOfN(size, _reference)
  } yield references.toVector ++ references.headOption.toVector

  private def _terminal(payload: GoalOutcome): WorkflowInteraction[Nothing, GoalOutcome] = {
    WorkflowInteraction[Nothing, GoalOutcome](_handle,
      WorkflowContinuation.Terminal(TypedValue("teai.goal-outcome.v1", payload), _presentation))
  }

  private def _result(payload: GoalOutcome): ContinuationResult[GoalOutcome] = {
    ContinuationResult(_handle, StateMachineRunIdentity("fixture-run-1"),
      ContinuationIdentity("fixture-continuation-1"), StateMachineRevision("revision-1"),
      ContextSnapshot("document-summary-v1", Some("model-v1"), Some("workspace-v1"), Some("evidence-v1")),
      TypedValue("teai.goal-outcome.v1", payload), ContextReference("fixture-result", "revision1"),
      Vector(ContextReference("outer-fact-1", "v1"), ContextReference("outer-fact-2", "v2")),
      ExecutionEvidence(Vector(ContextReference("outer-proof-1", "v1"), ContextReference("outer-proof-2", "v2")),
        Some("fixture-worker"), Some("fixture-model"), None))
  }

  private def _terminal_ast(payload: Json): Json = {
    Json.obj(
      "schemaVersion" -> Json.fromString("cncf.workflow-protocol.v1"), "kind" -> Json.fromString("TERMINAL"),
      "handle" -> _handle_ast,
      "result" -> Json.obj("typeIdentity" -> Json.fromString("teai.goal-outcome.v1"), "value" -> payload),
      "presentation" -> Json.obj("title" -> Json.fromString("Fixture outcome"),
        "currentSituation" -> Json.fromString("Declared terminal result"),
        "summary" -> Json.fromString("fixture summary"), "nextAction" -> Json.fromString("inspect fixture"),
        "reason" -> Json.fromString("fixture reason"), "progress" -> Json.fromString("fixture progress")))
  }

  private def _result_ast(payload: Json): Json = {
    Json.obj(
      "schemaVersion" -> Json.fromString("cncf.workflow-protocol.v1"),
      "kind" -> Json.fromString("CONTINUATION_RESULT"), "handle" -> _handle_ast,
      "runId" -> Json.fromString("fixture-run-1"), "continuationId" -> Json.fromString("fixture-continuation-1"),
      "expectedRevision" -> Json.fromString("revision-1"),
      "contextSnapshot" -> Json.obj("workflowRevision" -> Json.fromString("document-summary-v1"),
        "modelRevision" -> Json.fromString("model-v1"), "workspaceRevision" -> Json.fromString("workspace-v1"),
        "evidenceRevision" -> Json.fromString("evidence-v1")),
      "result" -> Json.obj("typeIdentity" -> Json.fromString("teai.goal-outcome.v1"), "value" -> payload,
        "reference" -> Json.obj("identity" -> Json.fromString("fixture-result"), "revision" -> Json.fromString("revision1"))),
      "completionFacts" -> Json.arr(
        Json.obj("identity" -> Json.fromString("outer-fact-1"), "revision" -> Json.fromString("v1")),
        Json.obj("identity" -> Json.fromString("outer-fact-2"), "revision" -> Json.fromString("v2"))),
      "executionEvidence" -> Json.obj("references" -> Json.arr(
        Json.obj("identity" -> Json.fromString("outer-proof-1"), "revision" -> Json.fromString("v1")),
        Json.obj("identity" -> Json.fromString("outer-proof-2"), "revision" -> Json.fromString("v2"))),
        "workerIdentity" -> Json.fromString("fixture-worker"), "modelIdentity" -> Json.fromString("fixture-model"),
        "skillDispatch" -> Json.Null))
  }

  private def _replace(json: Json, path: List[String], value: Json): Json = {
    path match {
      case Nil => value
      case name :: tail => json.mapObject { fields =>
        fields.add(name, _replace(fields(name).getOrElse(Json.Null), tail, value))
      }
    }
  }

  private def _state_conflict[A](outcome: Consequence[A]): Unit = {
    outcome match {
      case Consequence.Failure(conclusion) => conclusion.observation.taxonomy shouldBe Taxonomy.stateConflict
      case other => fail(s"native serialization must reject with structured stateConflict: $other")
    }
  }

  "GoalOutcomePayloadCodec" should {
    "preserve independently authored application values" which {
      _tags.zip(_fixtures.zip(_fixture_asts)).foreach { case (tag, (outcome, ast)) =>
        s"encodes and decodes the complete $tag fixture" in {
          Given(s"an independent $tag value and its exact AST with ordered duplicate references")
          val payload = outcome
          val fixture = ast
          When("the adapter encodes the value and decodes the independent fixture")
          val encoded = GoalOutcomePayloadCodec.encode(payload)
          val decoded = GoalOutcomePayloadCodec.decode(fixture)
          Then("all fields, ordered duplicates and the declared business-success flag remain exact")
          encoded shouldBe fixture
          decoded shouldBe Right(payload)
          decoded.map(_.documentFactReferences) shouldBe Right(_facts)
          decoded.map(_.evidenceReferences) shouldBe Right(_evidence)
          decoded.map(_.isBusinessSuccess) shouldBe Right(tag == "Succeeded")
          GoalOutcomePayloadCodec.typeIdentity shouldBe "teai.goal-outcome.v1"
          GoalOutcomePayloadCodec.typeIdentity shouldBe GoalOutcome.TYPE_IDENTITY
          GoalOutcomePayloadCodec.typeIdentity should not be "GoalOutcomeResult"
        }
      }

      Vector(
        ("unknown outcome", _replace(_fixture_asts.head, List("outcome"), Json.fromString("Unknown")),
          GoalOutcomeJsonRejection.UnknownOutcome("Unknown")),
        ("missing field", _fixture_asts.head.mapObject(_.remove("summary")),
          GoalOutcomeJsonRejection.MissingField(Vector("summary"))),
        ("extra root member", _fixture_asts.head.deepMerge(Json.obj("extra" -> Json.True)),
          GoalOutcomeJsonRejection.UnknownFields(Vector.empty, Vector("extra"))),
        ("wrong field type", _replace(_fixture_asts.head, List("summary"), Json.Null),
          GoalOutcomeJsonRejection.StringRequired(Vector("summary"))),
        ("malformed nested reference", _replace(_fixture_asts.head, List("facts"),
          Json.arr(Json.obj("identity" -> Json.fromString("document")))),
          GoalOutcomeJsonRejection.MissingField(Vector("facts", "0", "revision"))),
        ("non-object root", Json.arr(), GoalOutcomeJsonRejection.ObjectRequired(Vector.empty))
      ).foreach { case (label, ast, rejection) =>
        s"preserves the existing diagnostic for $label and subsequent valid decoding" in {
          Given(s"a malformed AST with $label and an independently specified rejection enum")
          val fixture = ast
          val expected = rejection.toString
          val original = _fixture_asts.head
          When("the adapter decodes the malformed AST and then the original")
          val rejected = GoalOutcomePayloadCodec.decode(fixture)
          val accepted = GoalOutcomePayloadCodec.decode(original)
          Then("the first rejection retains its existing tag and path and the original remains intact")
          rejected shouldBe Left(expected)
          accepted shouldBe Right(_fixtures.head)
        }
      }

      Vector(
        ("Succeeded", GoalOutcome.Succeeded("", Vector.empty, Vector.empty),
          Json.obj("outcome" -> Json.fromString("Succeeded"), "summary" -> Json.fromString(""),
            "facts" -> Json.arr(), "evidence" -> Json.arr()), true),
        ("Failed", GoalOutcome.Failed("", "", Vector.empty, Vector.empty),
          Json.obj("outcome" -> Json.fromString("Failed"), "errorCode" -> Json.fromString(""),
            "message" -> Json.fromString(""), "facts" -> Json.arr(), "evidence" -> Json.arr()), false),
        ("Cancelled", GoalOutcome.Cancelled("", Vector.empty, Vector.empty),
          Json.obj("outcome" -> Json.fromString("Cancelled"), "reason" -> Json.fromString(""),
            "facts" -> Json.arr(), "evidence" -> Json.arr()), false)
      ).foreach { case (tag, outcome, ast, success) =>
        s"structurally retains empty $tag values without domain validation" in {
          Given(s"an independent $tag AST containing empty text and reference arrays")
          val fixture = ast
          val expected: GoalOutcome = outcome
          When("the adapter structurally decodes it")
          val decoded = GoalOutcomePayloadCodec.decode(fixture)
          Then("emptiness is retained and Failed or Cancelled remain declared business nonsuccess")
          decoded shouldBe Right(expected)
          decoded.map(_.isBusinessSuccess) shouldBe Right(success)
        }
      }
    }

    "retain complete genuine native wire values" which {
      _tags.zip(_fixtures.zip(_fixture_asts)).foreach { case (tag, (outcome, ast)) =>
        s"decodes and roundtrips the independent $tag TERMINAL envelope" in {
          Given("a manually authored Terminal serialization fixture with complete handle and presentation")
          val fixture = _terminal_ast(ast).noSpaces
          val expected = _terminal(outcome)
          When("the native Terminal codec decodes the fixture and roundtrips the typed interaction")
          val decoded = WorkflowTerminalJsonV1.decodeC(fixture, GoalOutcomePayloadCodec)
          val roundtrip = WorkflowTerminalJsonV1.encodeC(expected, GoalOutcomePayloadCodec)
            .flatMap(text => WorkflowTerminalJsonV1.decodeC(text, GoalOutcomePayloadCodec))
          Then("the whole handle, protocol, presentation and exact payload remain equal")
          decoded.toOption shouldBe Some(expected)
          roundtrip.toOption shouldBe Some(expected)
        }

        s"decodes and roundtrips the independent $tag CONTINUATION_RESULT envelope" in {
          Given("a result wire fixture with run, continuation, revision, snapshot, reference and unique outer evidence")
          val fixture = _result_ast(ast).noSpaces
          val expected = _result(outcome)
          When("the native result codec decodes the fixture and roundtrips the typed result")
          val decoded = WorkflowResultJsonV1.decodeC(fixture, GoalOutcomePayloadCodec)
          val roundtrip = WorkflowResultJsonV1.encodeC(expected, GoalOutcomePayloadCodec)
            .flatMap(text => WorkflowResultJsonV1.decodeC(text, GoalOutcomePayloadCodec))
          Then("every correlation and evidence field remains equal while inner duplicates are retained")
          decoded.toOption shouldBe Some(expected)
          roundtrip.toOption shouldBe Some(expected)
          decoded.toOption.map(_.result.value.documentFactReferences) shouldBe Some(_facts)
          decoded.toOption.map(_.result.value.evidenceReferences) shouldBe Some(_evidence)
        }
      }
    }

    "reject incompatible native result and Terminal identities" which {
      Vector("GoalOutcomeResult", "unknown.result.v1").foreach { identity =>
        s"rejects TERMINAL result identity $identity and subsequently accepts the original" in {
          Given("an independent Terminal envelope changing only its logical result identity")
          val fixture = _replace(_terminal_ast(_fixture_asts.head), List("result", "typeIdentity"), Json.fromString(identity)).noSpaces
          val original = _terminal_ast(_fixture_asts.head).noSpaces
          When("the native Terminal decoder reads the wrong identity and then the original")
          val rejected = WorkflowTerminalJsonV1.decodeC(fixture, GoalOutcomePayloadCodec)
          val accepted = WorkflowTerminalJsonV1.decodeC(original, GoalOutcomePayloadCodec)
          Then("the identity mismatch is a structured conflict and the original remains valid")
          _state_conflict(rejected)
          accepted.toOption shouldBe Some(_terminal(_fixtures.head))
        }

        s"rejects CONTINUATION_RESULT identity $identity and subsequently accepts the original" in {
          Given("an independent result envelope changing only its logical result identity")
          val fixture = _replace(_result_ast(_fixture_asts.head), List("result", "typeIdentity"), Json.fromString(identity)).noSpaces
          val original = _result_ast(_fixture_asts.head).noSpaces
          When("the native result decoder reads the wrong identity and then the original")
          val rejected = WorkflowResultJsonV1.decodeC(fixture, GoalOutcomePayloadCodec)
          val accepted = WorkflowResultJsonV1.decodeC(original, GoalOutcomePayloadCodec)
          Then("the identity mismatch is a structured conflict and the original remains valid")
          _state_conflict(rejected)
          accepted.toOption shouldBe Some(_result(_fixtures.head))
        }
      }

      "rejects a Terminal TypedValue using the physical result identity during encoding" in {
        Given("a manual Terminal interaction whose typed result has the physical result name")
        val interaction = WorkflowInteraction[Nothing, GoalOutcome](_handle,
          WorkflowContinuation.Terminal(TypedValue("GoalOutcomeResult", _fixtures.head), _presentation))
        val original = _terminal(_fixtures.head)
        When("the native Terminal encoder reads the incompatible interaction and then the original")
        val rejected = WorkflowTerminalJsonV1.encodeC(interaction, GoalOutcomePayloadCodec)
        val accepted = WorkflowTerminalJsonV1.encodeC(original, GoalOutcomePayloadCodec)
          .flatMap(text => WorkflowTerminalJsonV1.decodeC(text, GoalOutcomePayloadCodec))
        Then("the mismatched type is a structured conflict and the original still roundtrips")
        _state_conflict(rejected)
        accepted.toOption shouldBe Some(original)
      }

      "rejects a ContinuationResult TypedValue using the physical result identity during encoding" in {
        Given("a manual result whose typed value alone has the physical result name")
        val original = _result(_fixtures.head)
        val submitted = original.copy(result = TypedValue("GoalOutcomeResult", _fixtures.head))
        When("the native result encoder reads the incompatible value and then the original")
        val rejected = WorkflowResultJsonV1.encodeC(submitted, GoalOutcomePayloadCodec)
        val accepted = WorkflowResultJsonV1.encodeC(original, GoalOutcomePayloadCodec)
          .flatMap(text => WorkflowResultJsonV1.decodeC(text, GoalOutcomePayloadCodec))
        Then("the mismatched type is a structured conflict and the original still roundtrips")
        _state_conflict(rejected)
        accepted.toOption shouldBe Some(original)
      }
    }

    "reject malformed native envelopes without progression authority" which {
      Vector(
        ("malformed payload AST", List("result", "value"), Json.arr()),
        ("unknown schema", List("schemaVersion"), Json.fromString("unknown.v1")),
        ("extra payload field", List("result", "value", "extra"), Json.True)
      ).foreach { case (label, path, value) =>
        s"rejects TERMINAL $label and subsequently accepts the original" in {
          Given(s"an independent Terminal envelope changing only $label")
          val fixture = _replace(_terminal_ast(_fixture_asts.head), path, value).noSpaces
          val original = _terminal_ast(_fixture_asts.head).noSpaces
          When("the native Terminal decoder reads the malformed fixture and then the original")
          val rejected = WorkflowTerminalJsonV1.decodeC(fixture, GoalOutcomePayloadCodec)
          val accepted = WorkflowTerminalJsonV1.decodeC(original, GoalOutcomePayloadCodec)
          Then("the malformed envelope is a structured conflict and the valid serialization remains possible")
          _state_conflict(rejected)
          accepted.toOption shouldBe Some(_terminal(_fixtures.head))
        }

        s"rejects CONTINUATION_RESULT $label and subsequently accepts the original" in {
          Given(s"an independent result envelope changing only $label")
          val fixture = _replace(_result_ast(_fixture_asts.head), path, value).noSpaces
          val original = _result_ast(_fixture_asts.head).noSpaces
          When("the native result decoder reads the malformed fixture and then the original")
          val rejected = WorkflowResultJsonV1.decodeC(fixture, GoalOutcomePayloadCodec)
          val accepted = WorkflowResultJsonV1.decodeC(original, GoalOutcomePayloadCodec)
          Then("the malformed envelope is a structured conflict and the valid serialization remains possible")
          _state_conflict(rejected)
          accepted.toOption shouldBe Some(_result(_fixtures.head))
        }
      }
    }

    "preserve all three arbitrary outcome variants through AST, Terminal and result roundtrips" in {
      Given("finite text and independently generated ordered duplicate payload-reference vectors")
      val values = for {
        text <- _text
        message <- _text
        facts <- _references
        evidence <- _references
      } yield Vector[GoalOutcome](GoalOutcome.Succeeded(text, facts, evidence),
        GoalOutcome.Failed(text, message, facts, evidence), GoalOutcome.Cancelled(text, facts, evidence))
      val property = Prop.forAll(values) { outcomes =>
        outcomes.foreach { payload =>
          Given("one generated variant with duplicate inner references and fixed nonempty unique outer metadata")
          val terminal = _terminal(payload)
          val result = _result(payload)
          When("the adapter AST and actual native Terminal and result codecs roundtrip the value")
          val decoded = GoalOutcomePayloadCodec.decode(GoalOutcomePayloadCodec.encode(payload))
          val terminalroundtrip = WorkflowTerminalJsonV1.encodeC(terminal, GoalOutcomePayloadCodec)
            .flatMap(text => WorkflowTerminalJsonV1.decodeC(text, GoalOutcomePayloadCodec))
          val resultroundtrip = WorkflowResultJsonV1.encodeC(result, GoalOutcomePayloadCodec)
            .flatMap(text => WorkflowResultJsonV1.decodeC(text, GoalOutcomePayloadCodec))
          Then("the exact payload and every fixed metadata field remain equal in this trial")
          decoded shouldBe Right(payload)
          terminalroundtrip.toOption shouldBe Some(terminal)
          resultroundtrip.toOption shouldBe Some(result)
        }
        true
      }
      When("ScalaCheck checks all three variants in at least one hundred successful trials")
      val checked = Test.check(_parameters, property)
      Then("the property passes its required trial count")
      checked.passed shouldBe true
      checked.succeeded should be >= 100
    }
  }
}
