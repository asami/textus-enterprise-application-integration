package org.simplemodeling.textus.enterpriseapplicationintegration

import io.circe.Json
import java.net.URI
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets.UTF_8
import java.time.{Instant, ZoneId}
import java.util.Base64
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class GmailMaterialAcquisitionSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  private val _conditions = GmailConditions(Set("team.example"), Set.empty, ZoneId.of("UTC"),
    Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2027-01-01T00:00:00Z"), Instant.parse("2026-12-04T00:00:00Z"))
  private val _binding = ExtractionBinding("test-binding", 1L, GmailSource("test-account", "credential-ref"),
    _conditions, TklMaterialDestination("test-lake"), ExtractionLimits(1, 2, 1024), Instant.parse("2026-12-09T00:00:00Z"))
  private val _instant = Instant.parse("2026-01-01T00:00:00Z")

  private final class FakeTransport(listing: Json, thread: Json, body: Json) extends GmailReadClient.Transport {
    var calls = Vector.empty[URI]
    override def get(source: GmailSource, uri: URI, maxResponseBytes: Int): Either[GmailReadClient.Error, Array[Byte]] = {
      calls = calls :+ uri
      val response = uri.getPath match {
        case "/gmail/v1/users/me/messages" => listing
        case "/gmail/v1/users/me/threads/thread1" => thread
        case "/gmail/v1/users/me/messages/eligible" => body
        case _ => fail("Unexpected Gmail endpoint")
      }
      Right(response.noSpaces.getBytes(UTF_8))
    }
  }

  private def _header(name: String, value: String): Json =
    Json.obj("name" -> Json.fromString(name), "value" -> Json.fromString(value))

  private def _message(id: String, recipient: String, instant: Instant, extras: (String, Json)*): Json = {
    val metadata = _header("To", recipient)
    Json.obj("id" -> Json.fromString(id), "threadId" -> Json.fromString("thread1"),
      "internalDate" -> Json.fromString(instant.toEpochMilli.toString),
      "payload" -> Json.obj((Vector("headers" -> Json.arr(metadata)) ++ extras)*))
  }

  private def _part(id: String, media: String, content: Vector[Byte], filename: String = ""): Json =
    Json.obj("partId" -> Json.fromString(id), "mimeType" -> Json.fromString(media),
      "filename" -> Json.fromString(filename),
      "body" -> Json.obj("size" -> Json.fromInt(content.size),
        "data" -> Json.fromString(Base64.getUrlEncoder.withoutPadding.encodeToString(content.toArray))))

  private val _recipient = "Example Person <member@team.example>"
  private val _eligible = _message("eligible", _recipient, _instant)
  private val _excluded = _message("excluded", "member@outside.example", _instant)
  private val _list = Json.obj("messages" -> Json.arr(Json.obj("id" -> Json.fromString("eligible"),
    "threadId" -> Json.fromString("thread1"))), "nextPageToken" -> Json.fromString("second-page"))
  private val _thread = Json.obj("id" -> Json.fromString("thread1"), "messages" -> Json.arr(_eligible, _excluded))
  private val _plain = "本文\r\n> 引用を保持\r\n".getBytes(UTF_8).toVector
  private val _html = "<p>本文</p>".getBytes(UTF_8).toVector
  private val _body = _message("eligible", _recipient, _instant,
    "mimeType" -> Json.fromString("multipart/mixed"), "parts" -> Json.arr(
      _part("p1", "text/plain", _plain), _part("p2", "text/html", _html),
      _part("p3", "text/plain", Vector[Byte](1, 2), "attached.txt")))

  "Gmail acquisition" should {
    "use bounded listing, metadata selection and only the selected message body" in {
      Given("a thread containing an eligible message, an unrelated reply and a text attachment")
      val provider = new FakeTransport(_list, _thread, _body)
      val client = new GmailReadClient(provider)
      When("the account lists one result and resolves its metadata")
      val page = client.list(_binding.source, _conditions, 1, None).toOption.value
      val selected = client.selectThread(_binding.source, page.messages.headOption.value.threadId, _conditions).toOption.value
      Then("only the real top-level addressee qualifies and coverage remains partial")
      page.nextPageToken shouldBe Some("second-page")
      selected.eligible.map(_.messageId) shouldBe Vector("eligible")
      selected.partial shouldBe true
      provider.calls.lastOption.value.getQuery should include ("format=metadata")

      When("the caller requests an excluded body and then the eligible body")
      client.readOriginal(_binding.source, selected, "excluded", _conditions, 1024) shouldBe
        Left(GmailReadClient.Error.InvalidRequest)
      val original = client.readOriginal(_binding.source, selected, "eligible", _conditions, 1024).toOption.value
      Then("the excluded sibling is never fetched and the exact plain and HTML bytes survive")
      provider.calls.map(_.getPath) shouldBe Vector(
        "/gmail/v1/users/me/messages", "/gmail/v1/users/me/threads/thread1", "/gmail/v1/users/me/messages/eligible")
      original.parts.map(_.bytes) shouldBe Vector(_plain, _html)
    }

    "keep a declared Japanese encoding without transcoding or guessing a missing value" in {
      Given("an ISO-2022-JP original with an unambiguous MIME declaration")
      val bytes = "本文と引用".getBytes(Charset.forName("ISO-2022-JP")).toVector
      val plain = _part("p1", "text/plain", bytes).mapObject(_.add("headers",
        Json.arr(_header("Content-Type", "text/plain; charset=\"ISO-2022-JP\""))))
      val html = _part("p2", "text/html", _html).mapObject(_.add("headers",
        Json.arr(_header("Content-Type", "text/html; charset=UTF-8"), _header("Content-Type", "text/html; charset=US-ASCII"))))
      val body = _message("eligible", _recipient, _instant,
        "mimeType" -> Json.fromString("multipart/mixed"), "parts" -> Json.arr(plain, html))
      val client = new GmailReadClient(new FakeTransport(_list, _thread, body))
      val selected = client.selectThread(_binding.source, "thread1", _conditions).toOption.value
      When("the body is acquired and prepared as a typed TKL contribution")
      val original = client.readOriginal(_binding.source, selected, "eligible", _conditions, 1024).toOption.value
      val delivery = TklMaterialDestinationAdapter.prepare(_binding, "selection1", original).toOption.value
      Then("the original bytes and MIME type stay exact and ambiguous metadata stays absent")
      original.parts.map(_.declaredCharset) shouldBe Vector(Some("ISO-2022-JP"), None)
      delivery.originals.headOption.value.bytes shouldBe bytes
      delivery.originals.headOption.value.mediaType shouldBe "text/plain"
      val charsets = delivery.contribution.hcursor.downField("provenance").get[Map[String, String]]("bodyCharsets")
      charsets shouldBe Right(Map("body-0" -> "ISO-2022-JP"))

      val previous = TklMaterialDestinationAdapter.prepare(_binding, "selection1",
        original.copy(parts = original.parts.map(_.copy(declaredCharset = None)))).toOption.value
      val changed = TklMaterialDestinationAdapter.prepare(_binding, "selection1",
        original.copy(parts = original.parts.updated(0, original.parts.headOption.value.copy(declaredCharset = Some("UTF-8"))))).toOption.value
      previous.expectation._accepts_replay(delivery.expectation) shouldBe true
      delivery.expectation._accepts_replay(changed.expectation) shouldBe false
      val changedbytes = TklMaterialDestinationAdapter.prepare(_binding, "selection1",
        original.copy(parts = original.parts.updated(0, original.parts.headOption.value.copy(bytes = Vector[Byte](1))))).toOption.value
      previous.expectation._accepts_replay(changedbytes.expectation) shouldBe false
    }

    "reject a stale provider identity and a body above the supplied budget" in {
      Given("eligible metadata and an exact body previously observed within the selection")
      val provider = new FakeTransport(_list, _thread, _body)
      val client = new GmailReadClient(provider)
      val selected = client.selectThread(_binding.source, "thread1", _conditions).toOption.value
      val changed = new GmailReadClient(new FakeTransport(_list, _thread,
        _body.mapObject(_.add("threadId", Json.fromString("changed")))))
      When("the thread identifier changes or the permitted byte budget is exhausted")
      val result = changed.readOriginal(_binding.source, selected, "eligible", _conditions, 1024)
      val limited = client.readOriginal(_binding.source, selected, "eligible", _conditions, 1)
      Then("no original is returned")
      result shouldBe Left(GmailReadClient.Error.SourceChanged)
      limited shouldBe Left(GmailReadClient.Error.BudgetExceeded)
    }
  }

  "Lake contribution preparation" should {
    "preserve the bytes, partial thread and stable request correlation" in {
      Given("two original text representations of one selected Gmail message")
      val client = new GmailReadClient(new FakeTransport(_list, _thread, _body))
      val selected = client.selectThread(_binding.source, "thread1", _conditions).toOption.value
      val original = client.readOriginal(_binding.source, selected, "eligible", _conditions, 1024).toOption.value
      When("the same retained selection is prepared again")
      val first = TklMaterialDestinationAdapter.prepare(_binding, "selection1", original).toOption.value
      val retry = TklMaterialDestinationAdapter.prepare(_binding, "selection1", original).toOption.value
      Then("the deterministic request, contribution and exact original bytes match")
      retry shouldBe first
      first.requestId should fullyMatch regex "gmail-[a-f0-9]{64}"
      first.expectedDestination shouldBe _binding.destination
      first.originals.map(_.bytes) shouldBe Vector(_plain, _html)
      first.contribution.hcursor.downField("provenance").get[String]("threadCoverage") shouldBe Right("partial")
      first.contribution.hcursor.get[Vector[Json]]("documents") shouldBe Right(Vector.empty)
      first.contribution.noSpaces should not include "member@team.example"
      val resources = first.contribution.hcursor.get[Vector[Json]]("originals").toOption.value
      resources.headOption.value.hcursor.get[Long]("byteLength") shouldBe Right(_plain.size.toLong)
      resources.headOption.value.hcursor.downField("contentDigest").get[String]("value").toOption.value should fullyMatch regex "[a-f0-9]{64}"
    }
  }
}
