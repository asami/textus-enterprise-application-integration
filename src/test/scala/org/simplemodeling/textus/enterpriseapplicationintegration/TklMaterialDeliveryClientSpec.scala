package org.simplemodeling.textus.enterpriseapplicationintegration

import java.time.{Instant, ZoneId}
import io.circe.Json
import org.goldenport.Consequence
import org.goldenport.bag.Bag
import org.goldenport.datatype.{ContentType, MimeBody}
import org.goldenport.http.{HttpResponse, HttpStatus}
import org.goldenport.protocol.Request
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.Record
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec
import scala.util.Using

/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class TklMaterialDeliveryClientSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  import TklMaterialDeliveryClient.*

  private val _start = Instant.parse("2026-01-01T00:00:00Z")
  private val _bytes = Vector[Byte](0, 13, 10, -1, 7)
  private val _conditions = GmailConditions(Set("team.example"), Set.empty, ZoneId.of("UTC"), _start,
    Instant.parse("2027-01-01T00:00:00Z"), Instant.parse("2026-12-04T00:00:00Z"))
  private val _binding = ExtractionBinding("binding", 1L, GmailSource("test-account", "test-key"), _conditions,
    TklMaterialDestination("test-lake"), ExtractionLimits(1, 2, 1024), Instant.parse("2026-12-09T00:00:00Z"))
  private val _original = GmailReadClient.Original(
    GmailSourceAdapter.Metadata("message", "thread", _start, Vector("member@team.example"), Vector.empty, Vector.empty),
    Vector(GmailReadClient.BodyPart("part", "text/plain", _bytes)), partialThread = true)
  private val _delivery = TklMaterialDestinationAdapter.prepare(_binding, "retained-selection", _original).toOption.value
  private val _reference = "delivery-1"
  private val _material = "urn:textus:klake:test:material:mail"
  private val _digest = _delivery.contribution.hcursor.get[Vector[Json]]("originals").toOption.value.headOption.value.hcursor
    .downField("contentDigest").get[String]("value").toOption.value

  private def _snapshot(state: String, resource: String, verification: String, digest: String = _digest): Record = {
    val value = Record.data("deliveryRef" -> _reference, "requestId" -> _delivery.requestId, "revision" -> 1L,
      "destinationId" -> "test-lake", "transferMethod" -> "tklMultipart", "state" -> state,
      "resources" -> Vector(Record.data(
        "resourceId" -> "body-0", "mediaType" -> "text/plain", "byteLength" -> _bytes.size.toLong,
        "state" -> resource, "verificationState" -> verification,
        "contentDigest" -> Record.data("algorithm" -> "sha256", "value" -> digest))))
    if (state == "registered") value ++ Record.data("materialRef" -> _material) else value
  }

  private final class NativeLake {
    var calls = Vector.empty[Request]
    var snapshot: Option[Record] = None
    var loseFinalize = false
    var retainedBody = _bytes
    var destinationId = "test-lake"
    var needVerification = false

    def dispatch(request: Request): Consequence[OperationResponse] = {
      request.component shouldBe Some("org.simplemodeling.textus.KnowledgeLake")
      calls = calls :+ request
      request.operation match {
        case "findForRequest" =>
          request.service shouldBe Some("MaterialDelivery")
          request.properties.find(property => (property.name: String) == "requestId").map(_.value) shouldBe Some(_delivery.requestId)
          _response(snapshot.fold(Record.data("found" -> false))(value => Record.data("found" -> true, "delivery" -> value)))
        case "getDestination" =>
          _response(Record.data("destinationId" -> destinationId, "availability" -> "available",
            "transferMethod" -> "tklMultipart", "contentIntegrity" -> "sha256", "maxResourceBytes" -> 1024L))
        case "prepare" =>
          request.properties.find(property => (property.name: String) == "contribution").map(_.value) shouldBe Some(_delivery.contribution)
          snapshot = Some(_snapshot("prepared", "pending", "pending"))
          _response(snapshot.value)
        case "uploadOriginal" =>
          val data = request.properties.find(property => (property.name: String) == "content").value.value.asInstanceOf[MimeBody]
          Using.resource(data.value.openInputStream())(_.readAllBytes().toVector) shouldBe _bytes
          snapshot = Some(if (needVerification) _snapshot("verifying", "uploaded", "verifying")
            else _snapshot("readyToRegister", "uploaded", "verified"))
          _response(snapshot.value)
        case "finalize" =>
          snapshot = Some(_snapshot("registered", "uploaded", "verified"))
          if (loseFinalize) Consequence.serviceUnavailable("Synthetic lost reply")
          else _response(snapshot.value)
        case "readOriginal" =>
          request.service shouldBe Some("Material")
          Consequence.success(OperationResponse.Http(HttpResponse.Binary(HttpStatus.Ok, ContentType.parse("text/plain"),
            Bag.binary(retainedBody.toArray))))
        case _ => fail("Unexpected Lake operation")
      }
    }

    private def _response(value: Record): Consequence[OperationResponse] =
      Consequence.success(OperationResponse.RecordResponse(value))
  }

  "The CNCF MaterialDelivery client" should {
    "record an intent before each mutation and confirm original readback" in {
      Given("a native operation boundary with no retained delivery")
      val lake = new NativeLake
      val client = new TklMaterialDeliveryClient(lake.dispatch)
      var intents = Vector.empty[Intent]
      def _admit_(value: Intent): Either[Error, Unit] = {
        intents = intents :+ value
        val mutations: Set[String] = Set("prepare", "uploadOriginal", "finalize")
        lake.calls.count(call => mutations.contains((call.operation: String))) shouldBe intents.size - 1
        Right(())
      }
      When("each confirmed stage advances once")
      client.advance(_delivery, None, _admit_) shouldBe Right(Progress.EffectObserved(Intent(_delivery.requestId, Command.Prepare), None))
      client.advance(_delivery, None, _admit_) shouldBe
        Right(Progress.EffectObserved(Intent(_delivery.requestId, Command.Upload(_reference, "body-0")), None))
      client.advance(_delivery, None, _admit_) shouldBe
        Right(Progress.EffectObserved(Intent(_delivery.requestId, Command.Finalize(_reference)), Some(_material)))
      Then("the registered reference and exact authorized original return")
      client.advance(_delivery, None, _admit_) shouldBe Right(Progress.Registered(_material))
      client.verifyOriginals(_delivery, _material) shouldBe Right(())
      lake.retainedBody = _bytes.updated(0, 1.toByte)
      client.verifyOriginals(_delivery, _material) shouldBe Left(Error.OriginalMismatch)
    }

    "resolve a lost finalization reply by lookup without repeating the command" in {
      Given("a ready delivery and a Lake that commits registration before losing its response")
      val lake = new NativeLake
      lake.snapshot = Some(_snapshot("readyToRegister", "uploaded", "verified"))
      lake.loseFinalize = true
      val client = new TklMaterialDeliveryClient(lake.dispatch)
      val intent = Intent(_delivery.requestId, Command.Finalize(_reference))
      When("the retained intent is resumed")
      client.advance(_delivery, None, _ => Right(())) shouldBe Right(Progress.AwaitingObservation(intent))
      val recovered = client.advance(_delivery, Some(intent), _ => fail("Pending intent cannot admit a new mutation"))
      Then("the original registration is confirmed with no repeated finalize")
      recovered shouldBe Right(Progress.EffectObserved(intent, Some(_material)))
      lake.calls.map(_.operation) shouldBe Vector("findForRequest", "finalize", "findForRequest")
    }

    "allow the Lake to verify stored bytes before it finalizes" in {
      Given("a Lake that reports the original as transferred before digest verification")
      val lake = new NativeLake
      lake.snapshot = Some(_snapshot("prepared", "pending", "pending"))
      lake.needVerification = true
      val client = new TklMaterialDeliveryClient(lake.dispatch)
      When("the original is transferred and the native finalization operation verifies it")
      client.advance(_delivery, None, _ => Right(())) shouldBe
        Right(Progress.EffectObserved(Intent(_delivery.requestId, Command.Upload(_reference, "body-0")), None))
      val registered = client.advance(_delivery, None, _ => Right(()))
      Then("verification produces the only registration result")
      registered shouldBe Right(Progress.EffectObserved(Intent(_delivery.requestId, Command.Finalize(_reference)), Some(_material)))
    }

    "readmit only the exact next command confirmed by the Lake snapshot" in {
      Given("an original and a finalization with retained delivery identities")
      val lake = new NativeLake
      val client = new TklMaterialDeliveryClient(lake.dispatch)
      val upload = Intent(_delivery.requestId, Command.Upload(_reference, "body-0"))
      val finalize = Intent(_delivery.requestId, Command.Finalize(_reference))
      val mismatched = Intent(_delivery.requestId, Command.Finalize("different-delivery"))
      When("the committed snapshot permits upload, then permits finalization")
      lake.snapshot = Some(_snapshot("prepared", "pending", "pending"))
      client.inspect(_delivery.expectation, Some(upload)) shouldBe Right(Decision.Observed(Progress.ReadmissionAllowed(upload)))
      lake.snapshot = Some(_snapshot("readyToRegister", "uploaded", "verified"))
      client.inspect(_delivery.expectation, Some(finalize)) shouldBe Right(Decision.Observed(Progress.ReadmissionAllowed(finalize)))
      client.inspect(_delivery.expectation, Some(mismatched)) shouldBe Right(Decision.Observed(Progress.AwaitingObservation(mismatched)))

      Then("a remaining checkpoint or operator instruction prevents readmission")
      lake.snapshot = Some(_snapshot("reconciliationRequired", "pending", "pending"))
      client.inspect(_delivery.expectation, Some(upload)) shouldBe Right(Decision.Observed(Progress.AwaitingObservation(upload)))
      lake.snapshot = Some(_snapshot("readyToRegister", "uploaded", "verified") ++
        Record.data("actionRequired" -> "operatorReconciliationRequired"))
      client.inspect(_delivery.expectation, Some(finalize)) shouldBe Right(Decision.Observed(Progress.AwaitingObservation(finalize)))
      lake.calls.map(_.operation) shouldBe Vector.fill(5)("findForRequest")
    }

    "distinguish confirmed preparation absence from an unresolved transfer without dispatching either" in {
      Given("a new intent, a Lake with confirmed absence, and a changed destination")
      val lake = new NativeLake
      val client = new TklMaterialDeliveryClient(lake.dispatch)
      val intent = Intent(_delivery.requestId, Command.Prepare)
      val upload = Intent(_delivery.requestId, Command.Upload(_reference, "body-0"))
      When("the owner stops admission or inspects a retained intent")
      client.advance(_delivery, None, _ => Left(Error.Stopped)) shouldBe Left(Error.Stopped)
      client.advance(_delivery, Some(intent), _ => fail("Observation must not admit a new mutation")) shouldBe
        Right(Progress.ReadmissionAllowed(intent))
      client.advance(_delivery, Some(upload), _ => fail("Absence cannot replay an upload")) shouldBe
        Right(Progress.AwaitingObservation(upload))
      lake.destinationId = "other-lake"
      Then("no Lake mutation is submitted")
      client.advance(_delivery, None, _ => fail("Unbound destination cannot admit a mutation")) shouldBe
        Left(Error.DestinationUnavailable)
      val operations: Vector[String] = lake.calls.map[String](_.operation)
      operations.toSet[String] shouldBe Set[String]("getDestination", "findForRequest")
    }
  }
}
