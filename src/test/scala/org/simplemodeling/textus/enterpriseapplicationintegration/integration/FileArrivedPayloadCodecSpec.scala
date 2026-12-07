package org.simplemodeling.textus.enterpriseapplicationintegration.integration

import io.circe.Json
import org.goldenport.Consequence
import org.goldenport.cncf.workflow.{StateMachineOperationIdentity, WorkflowStartJsonV1}
import org.goldenport.cncf.workflow.WorkflowInstancePersistence.{WorkflowDefinitionIdentity, WorkflowDefinitionRevision}
import org.goldenport.cncf.workflow.WorkflowProtocolV1.{TypedValue, WorkflowStartRequest}
import org.goldenport.observation.Taxonomy
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.GivenWhenThen
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import org.simplemodeling.textus.enterpriseapplicationintegration.domain.FileArrived

/**
 * Logical input shape and genuine native Start serialization, without execution.
 *
 * @since Oct.  3, 2026
 * @version Oct.  3, 2026
 */
class FileArrivedPayloadCodecSpec extends AnyWordSpec with Matchers with GivenWhenThen {
  private val _fixture = FileArrived("文書λ🙂\"\\\n", "revision\tβ")
  private val _ast = Json.obj(
    "documentId" -> Json.fromString("文書λ🙂\"\\\n"),
    "documentRevision" -> Json.fromString("revision\tβ")
  )
  private val _operation = StateMachineOperationIdentity("SummaryWorkflowService", "startSummary")
  private val _workflow = WorkflowDefinitionIdentity("DocumentSummary")
  private val _revision = WorkflowDefinitionRevision("document-summary-v1")
  private val _parameters = Test.Parameters.default.withMinSuccessfulTests(100)
  private val _text = Gen.frequency(
    2 -> Gen.const(""), 2 -> Gen.const(" \t\n"),
    3 -> Gen.oneOf("日本語λ🙂", "\"\\\n\r\t", "é漢字"),
    5 -> Gen.listOf(Gen.oneOf('a', 'Z', '0', '漢', 'λ', '\n', '\t', '\\', '"')).map(_.mkString)
  )
  private val _wrong_types = Vector(
    "null" -> Json.Null, "array" -> Json.arr(), "object" -> Json.obj(),
    "boolean" -> Json.True, "number" -> Json.fromInt(1)
  )

  private def _start_ast(payload: Json): Json = {
    Json.obj(
      "schemaVersion" -> Json.fromString("cncf.workflow-protocol.v1"),
      "kind" -> Json.fromString("START"),
      "startOperation" -> Json.obj("service" -> Json.fromString("SummaryWorkflowService"),
        "operation" -> Json.fromString("startSummary")),
      "workflowIdentity" -> Json.fromString("DocumentSummary"),
      "workflowRevision" -> Json.fromString("document-summary-v1"),
      "input" -> Json.obj("typeIdentity" -> Json.fromString("teai.file-arrived.v1"), "value" -> payload),
      "invocationReference" -> Json.fromString("fixture-invocation-1"),
      "idempotencyKey" -> Json.fromString("fixture-idempotency-1")
    )
  }

  private def _request(payload: FileArrived): WorkflowStartRequest[FileArrived] = {
    WorkflowStartRequest(_operation, _workflow, _revision, TypedValue("teai.file-arrived.v1", payload),
      "fixture-invocation-1", "fixture-idempotency-1")
  }

  private def _decode_start(text: String): Consequence[WorkflowStartRequest[FileArrived]] = {
    WorkflowStartJsonV1.decodeBoundC(text, FileArrivedPayloadCodec, _operation, _workflow, _revision)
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

  "FileArrivedPayloadCodec" should {
    "preserve the closed logical payload" which {
      "encodes and decodes the independently authored Unicode and escaping fixture" in {
        Given("a FileArrived value and an independent two-field AST")
        val payload = _fixture
        val fixture = _ast
        When("the value is encoded and the fixture is decoded")
        val encoded = FileArrivedPayloadCodec.encode(payload)
        val decoded = FileArrivedPayloadCodec.decode(fixture)
        Then("both fields and the logical identity remain exact")
        encoded shouldBe fixture
        encoded.asObject.map(_.keys.toVector) shouldBe Some(Vector("documentId", "documentRevision"))
        decoded shouldBe Right(payload)
        FileArrivedPayloadCodec.typeIdentity shouldBe "teai.file-arrived.v1"
        FileArrivedPayloadCodec.typeIdentity should not be "FileArrivedCommand"
        FileArrivedPayloadCodec.typeIdentity should not be "teai.enterprise-event.v1"
      }

      Vector("empty" -> "", "whitespace" -> " \t\n").foreach { case (label, text) =>
        s"retains $label fields without domain admission" in {
          Given(s"an independent AST whose document fields contain $label strings")
          val fixture = Json.obj("documentId" -> Json.fromString(text), "documentRevision" -> Json.fromString(text))
          When("the structural payload codec decodes it")
          val decoded = FileArrivedPayloadCodec.decode(fixture)
          Then("the submitted strings remain unchanged for separately configured event validation")
          decoded shouldBe Right(FileArrived(text, text))
        }
      }

      Vector(false, true).foreach { reversed =>
        s"accepts root member order reversed=$reversed" in {
          Given("the same independent fields in one of the two possible root orders")
          val fields = Vector("documentId" -> Json.fromString(_fixture.documentId),
            "documentRevision" -> Json.fromString(_fixture.documentRevision))
          val fixture = Json.fromFields(if (reversed) fields.reverse else fields)
          When("the root is structurally decoded")
          val decoded = FileArrivedPayloadCodec.decode(fixture)
          Then("member order does not change the payload")
          decoded shouldBe Right(_fixture)
        }
      }
    }

    "return the first specified structural rejection" which {
      Vector("null" -> Json.Null, "array" -> Json.arr(), "string" -> Json.fromString("object"),
        "number" -> Json.fromInt(1), "boolean" -> Json.True).foreach { case (label, ast) =>
        s"rejects a $label root" in {
          Given(s"a non-object $label AST")
          val fixture = ast
          When("the payload codec decodes it")
          val decoded = FileArrivedPayloadCodec.decode(fixture)
          Then("an object is required")
          decoded shouldBe Left("FileArrived payload must be an object")
        }
      }

      Vector(
        ("documentId", Json.obj("documentRevision" -> Json.fromString("v1")), "FileArrived payload requires documentId"),
        ("documentRevision", Json.obj("documentId" -> Json.fromString("document")), "FileArrived payload requires documentRevision"),
        ("both fields", Json.obj(), "FileArrived payload requires documentId")
      ).foreach { case (label, ast, diagnostic) =>
        s"rejects missing $label" in {
          Given(s"an independent object missing $label")
          val fixture = ast
          When("the payload codec decodes it")
          val decoded = FileArrivedPayloadCodec.decode(fixture)
          Then("the first missing field uses its frozen diagnostic")
          decoded shouldBe Left(diagnostic)
        }
      }

      Vector(
        ("unknown field", _ast.deepMerge(Json.obj("extra" -> Json.True)), "FileArrived payload contains unknown fields"),
        ("physical command wrapper", _ast.deepMerge(Json.obj("FileArrivedCommand" -> _ast)), "FileArrived payload contains unknown fields"),
        ("event wrapper", _ast.deepMerge(Json.obj("EnterpriseEvent" -> _ast)), "FileArrived payload contains unknown fields"),
        ("claim wrapper", _ast.deepMerge(Json.obj("claim" -> Json.fromString("claim"))), "FileArrived payload contains unknown fields"),
        ("missing field before extra", Json.obj("documentId" -> Json.Null, "extra" -> Json.True), "FileArrived payload requires documentRevision"),
        ("extra before wrong type", Json.obj("documentId" -> Json.Null, "documentRevision" -> Json.Null, "extra" -> Json.True), "FileArrived payload contains unknown fields")
      ).foreach { case (label, ast, diagnostic) =>
        s"rejects $label in shape-first order" in {
          Given(s"an independent object with $label")
          val fixture = ast
          When("the payload codec decodes it")
          val decoded = FileArrivedPayloadCodec.decode(fixture)
          Then("shape rejection precedes content rejection")
          decoded shouldBe Left(diagnostic)
        }
      }

      Vector("documentId", "documentRevision").foreach { name =>
        _wrong_types.foreach { case (label, ast) =>
          s"rejects $label as $name" in {
            Given(s"a complete closed object with a present $label $name")
            val fixture = _replace(_ast, List(name), ast)
            When("the payload codec decodes it")
            val decoded = FileArrivedPayloadCodec.decode(fixture)
            Then("null is a wrong type and every nonstring uses the field diagnostic")
            decoded shouldBe Left(s"FileArrived payload $name must be a string")
          }
        }
      }

      "rejects documentId before documentRevision when both have wrong types" in {
        Given("a closed object with two present null fields")
        val fixture = Json.obj("documentId" -> Json.Null, "documentRevision" -> Json.Null)
        When("the payload codec decodes it")
        val decoded = FileArrivedPayloadCodec.decode(fixture)
        Then("the first content rejection identifies documentId")
        decoded shouldBe Left("FileArrived payload documentId must be a string")
      }
    }

    "bind the genuine native Start wire codec" which {
      "decodes an independent START fixture and roundtrips the complete request" in {
        Given("a wire fixture with the selected profile pins and explicit invocation and idempotency references")
        val fixture = _start_ast(_ast).noSpaces
        val expected = _request(_fixture)
        When("the native bound decoder reads the fixture and the native encoder roundtrips the typed request")
        val decoded = _decode_start(fixture)
        val roundtrip = WorkflowStartJsonV1.encodeC(expected, FileArrivedPayloadCodec).flatMap(_decode_start)
        Then("the actual request retains every selector, correlation field and exact payload")
        decoded.toOption shouldBe Some(expected)
        roundtrip.toOption shouldBe Some(expected)
      }

      Vector("FileArrivedCommand", "unknown.input.v1", "teai.enterprise-event.v1").foreach { identity =>
        s"rejects input identity $identity and subsequently accepts the original fixture" in {
          Given("an independent Start envelope changing only the logical input identity")
          val fixture = _replace(_start_ast(_ast), List("input", "typeIdentity"), Json.fromString(identity)).noSpaces
          val original = _start_ast(_ast).noSpaces
          When("the native decoder reads the wrong identity and then the original")
          val rejected = _decode_start(fixture)
          val accepted = _decode_start(original)
          Then("the incompatible identity is a structured conflict and the original remains valid")
          _state_conflict(rejected)
          accepted.toOption shouldBe Some(_request(_fixture))
        }
      }

      "rejects a mismatched TypedValue identity during native encoding" in {
        Given("a valid typed request whose input identity alone is the physical command name")
        val request = _request(_fixture).copy(input = TypedValue("FileArrivedCommand", _fixture))
        When("the native encoder serializes the mismatched request and then the original")
        val rejected = WorkflowStartJsonV1.encodeC(request, FileArrivedPayloadCodec)
        val accepted = WorkflowStartJsonV1.encodeC(_request(_fixture), FileArrivedPayloadCodec).flatMap(_decode_start)
        Then("encoding rejects a structured conflict and the original still roundtrips")
        _state_conflict(rejected)
        accepted.toOption shouldBe Some(_request(_fixture))
      }

      Vector(
        ("service", List("startOperation", "service"), Json.fromString("OtherService")),
        ("operation", List("startOperation", "operation"), Json.fromString("startOther")),
        ("workflow", List("workflowIdentity"), Json.fromString("OtherWorkflow")),
        ("revision", List("workflowRevision"), Json.fromString("other-v1")),
        ("schema", List("schemaVersion"), Json.fromString("unknown.v1")),
        ("malformed payload", List("input", "value"), Json.arr())
      ).foreach { case (label, path, value) =>
        s"rejects a one-field $label mismatch and subsequently accepts the original" in {
          Given(s"an independent Start envelope changing only $label")
          val fixture = _replace(_start_ast(_ast), path, value).noSpaces
          val original = _start_ast(_ast).noSpaces
          When("the selected native bound decoder reads the changed envelope and then the original")
          val rejected = _decode_start(fixture)
          val accepted = _decode_start(original)
          Then("the changed envelope is a structured conflict and the original retains its selected profile")
          _state_conflict(rejected)
          accepted.toOption shouldBe Some(_request(_fixture))
        }
      }
    }

    "preserve arbitrary finite document strings through AST and native Start roundtrips" in {
      Given("a finite text generator including empty, whitespace, Unicode and escaping values")
      val values = for { id <- _text; revision <- _text } yield FileArrived(id, revision)
      val property = Prop.forAll(values) { payload =>
        Given("one generated pair and independently fixed Start selectors and correlation")
        val expected = _request(payload)
        When("the adapter AST and actual native Start codecs roundtrip the pair")
        val decoded = FileArrivedPayloadCodec.decode(FileArrivedPayloadCodec.encode(payload))
        val roundtrip = WorkflowStartJsonV1.encodeC(expected, FileArrivedPayloadCodec).flatMap(_decode_start)
        Then("the payload and complete fixed metadata are exact in this trial")
        decoded shouldBe Right(payload)
        roundtrip.toOption shouldBe Some(expected)
        true
      }
      When("ScalaCheck checks at least one hundred successful trials")
      val checked = Test.check(_parameters, property)
      Then("the property passes its required trial count")
      checked.passed shouldBe true
      checked.succeeded should be >= 100
    }
  }
}
