package org.simplemodeling.textus.enterpriseapplicationintegration

import scala.language.strictEquality
import cats.syntax.functor.*
import io.circe.Json
import java.net.URI
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.nio.file.attribute.PosixFilePermissions
import java.time.{Clock, Instant, ZoneId, ZoneOffset}
import java.util.{Base64, Comparator}
import scala.util.{Try, Using}
import org.goldenport.Consequence
import org.goldenport.bag.Bag
import org.goldenport.cncf.bootstrap.BootstrapConfig
import org.goldenport.cncf.cli.CncfRuntime
import org.goldenport.cncf.component.{Component, ComponentCreate, ComponentId, ComponentInstanceId, ComponentInstanceMetadata, ComponentOrigin}
import org.goldenport.cncf.component.repository.ComponentRepository
import org.goldenport.cncf.config.CncfConfigurationParameterCatalog
import org.goldenport.cncf.context.{ExecutionContext, GlobalContext, GlobalRuntimeContext, PrincipalId}
import org.goldenport.cncf.http.HttpDriver
import org.goldenport.cncf.log.LogBackendHolder
import org.goldenport.cncf.naming.NamingConventions
import org.goldenport.cncf.oauth.{GoogleGmailRead, OAuthConnectionRuntime}
import org.goldenport.cncf.security.{AuthenticationProvider, AuthenticationRequest, AuthenticationResult, IngressSecurityResolver}
import org.goldenport.cncf.subsystem.{GenericSubsystemAuthenticationBinding,
  GenericSubsystemAuthenticationProviderBinding, GenericSubsystemComponentBinding, GenericSubsystemDescriptor,
  GenericSubsystemSecurityBinding, Subsystem}
import org.goldenport.cncf.unitofwork.{ExecUowM, UnitOfWork, UnitOfWorkInterpreter, UnitOfWorkOp}
import org.goldenport.cncf.context.RuntimeContext
import org.goldenport.cncf.action.{Action, ActionEngine}
import cats.~>
import org.goldenport.datatype.{ContentType, MimeType}
import org.goldenport.http.{HttpResponse, HttpStatus}
import org.goldenport.protocol.{Property, Protocol, Request}
import org.goldenport.protocol.operation.OperationResponse
import org.goldenport.record.Record
import org.scalacheck.{Gen, Prop, Test}
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
  * @since   Nov. 27, 2026
  * @version Jan.  1, 2027
  */
final class GmailMaterialAcquisitionSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  private given _component_id_equality: CanEqual[ComponentId, ComponentId] = CanEqual.derived
  private given _gmail_error_equality: CanEqual[GmailReadClient.Error, GmailReadClient.Error] = CanEqual.derived
  private given _lake_error_equality: CanEqual[TklMaterialDeliveryClient.Error, TklMaterialDeliveryClient.Error] = CanEqual.derived
  private given _delivery_equality: CanEqual[TklMaterialDestinationAdapter.Delivery, TklMaterialDestinationAdapter.Delivery] = CanEqual.derived
  private given _destination_equality: CanEqual[TklMaterialDestination, TklMaterialDestination] = CanEqual.derived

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
      client.readOriginal(_binding.source, selected, "excluded", _conditions, 1024).left.toOption.value shouldBe
        GmailReadClient.Error.InvalidRequest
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
      result.left.toOption.value shouldBe GmailReadClient.Error.SourceChanged
      limited.left.toOption.value shouldBe GmailReadClient.Error.BudgetExceeded
    }
  }

  "Gmail acquisition through the CNCF managed read API" should {
    "read only the eligible original after checking the bound mailbox before each request" in {
      Given("the EAI acquisition program, a saved synthetic read-only grant and mixed thread metadata")
      _with_native_gmail { (context, driver) =>
        val client = _native_program
        When("the native interpreter lists messages, selects a thread and reads the eligible original")
        val program = for {
          page <- client.list(_binding.source, _conditions, 1, None)
          selection <- client.selectThread(_binding.source, page.messages.headOption.value.threadId, _conditions)
          original <- client.readOriginal(_binding.source, selection, "eligible", _conditions, 1024)
        } yield (selection, original)
        val (selection, original) = _run_native(context, driver, program.value).TAKE.toOption.value

        Then("each bounded content GET follows a mailbox check, with the exact selected bytes returned")
        driver.paths.map(new URI(_).getPath) shouldBe Vector(
          _profile_path, "/gmail/v1/users/me/messages",
          _profile_path, "/gmail/v1/users/me/threads/thread1",
          _profile_path, "/gmail/v1/users/me/messages/eligible")
        selection.eligible.map(_.messageId) shouldBe Vector("eligible")
        original.partialThread shouldBe true
        original.parts.map(_.bytes) shouldBe Vector(_plain, _html)
      }
    }

    "deny different mailboxes before any content is fetched" in {
      Given("an operator with a saved grant bound to one exact synthetic mailbox")
      _with_native_gmail { (context, driver) =>
        val client = _native_program
        val foreignmailboxes = Gen.choose(1, 999999).map(index => s"foreign-$index@example.invalid")
        When("generated foreign mailbox identities are returned by the profile endpoint")
        val result = Test.check(Test.Parameters.default.withMinSuccessfulTests(30), Prop.forAll(foreignmailboxes) { mailbox =>
          driver.setMailbox(mailbox)
          val program = client.list(_binding.source, _conditions, 1, None)
          val outcome = _run_native(context, driver, program.value)
          val actualpaths: Vector[String] = driver.paths.map(path => new URI(path).getPath)
          val expectedpaths: Vector[String] = Vector(_profile_path)
          _web_status(outcome) == 403 && actualpaths == expectedpaths
        })
        Then("every attempt receives a denial and stops at the profile check")
        result.passed shouldBe true
        result.succeeded should be >= 30
      }
    }

    "surface a provider authorization denial without starting thread selection" in {
      Given("a matching synthetic mailbox and a content response that denies authorization")
      _with_native_gmail { (context, driver) =>
        driver.denyContent()
        val client = _native_program
        When("the EAI discovery program requests the first page through CNCF")
        val result = _run_native(context, driver, client.findEligibleThreads(_binding.source, _conditions, 1, None).value)
        Then("CNCF returns a structured denial after only the profile and list requests")
        _web_status(result) shouldBe 403
        driver.paths.map(new URI(_).getPath) shouldBe Vector(_profile_path, "/gmail/v1/users/me/messages")
      }
    }
  }

  "Lake contribution preparation" should {
    "deliver a controlled Gmail original to the public Lake 1.0.0 CAR and read its Material reference" in {
      Given("the published Lake CAR, an authenticated synthetic operator and a controlled Google provider")
      _with_native_host { (context, gmail, subsystem, root) =>
        val archive = Using.resource(Option(getClass.getResourceAsStream("/public-lake-car-path.txt")).value) { input =>
          Path.of(new String(input.readAllBytes(), UTF_8))
        }
        val id = ComponentId("org.simplemodeling.textus.KnowledgeLake")
        val connection = _write_drive_grant(root)
        val configuration = Json.obj("schema" -> Json.fromString("textus.material-delivery-configuration/1"),
          "id" -> Json.fromString("test-lake"), "label" -> Json.fromString("Controlled EAI destination"),
          "allowedSubjects" -> Json.arr(Json.fromString(_operator)), "connectionId" -> Json.fromString("fixture-drive"),
          "storeName" -> Json.fromString("fixture-drive"), "parentKey" -> Json.fromString("SelectedParent"),
          "lake" -> Json.fromString("eai-release"), "logicalParent" -> Json.fromString("gmail"),
          "maxResourceBytes" -> Json.fromLong(1048576), "preferDirect" -> Json.False)
        val readbindings = Json.obj("schema" -> Json.fromString("textus.knowledge-lake.material-read-bindings/1"),
          "bindings" -> Json.arr(Json.obj("id" -> Json.fromString("test-lake"), "provider" -> Json.fromString("google-drive"),
            "connectionId" -> Json.fromString("fixture-drive"), "storeName" -> Json.fromString("fixture-drive"))))
        val settings = Map("material.reference.mode" -> "registered", "material.delivery.configuration" -> configuration.noSpaces,
          "material.reference.registered.bindings" -> readbindings.noSpaces,
          OAuthConnectionRuntime.configurationKey.name -> connection.toUri.toString)
        val params = ComponentCreate(subsystem, ComponentOrigin.Repository("public-lake-release-fixture"))
          .withInstanceMetadata(ComponentInstanceMetadata(id.name, ComponentInstanceId.default(id).instance, settings, componentId = Some(id)))
        val repository = ComponentRepository.ComponentFileRepository.Specification(archive).build(params)
        val components = ComponentRepository.discoverAssemblyC(Vector(repository)).TAKE
        components.map(_.componentId) shouldBe Vector(id)
        val lake = components.headOption.value
        lake.artifactMetadata.value.sourceType shouldBe "car"
        lake.artifactMetadata.value.version shouldBe "1.0.0"
        new org.goldenport.cncf.component.ComponentFactory().bootstrapC(lake).TAKE
        subsystem.add(lake)
        lake.withScopeContext(subsystem.globalRuntimeContext)
        org.goldenport.cncf.testutil.RuntimeBindingAdmissionFixture.admit(subsystem)
        val peer = new PublicLakeDrivePeer
        def _dispatch_(request: Request): Consequence[OperationResponse] = {
          val base = context.withScope(lake.scopeContext)
          lazy val uow: UnitOfWork = new PublicLakeUnitOfWork(selected, peer)
          lazy val interpreter = new UnitOfWorkInterpreter(uow)
          lazy val transform: UnitOfWorkOp ~> Consequence = new (UnitOfWorkOp ~> Consequence) {
            def apply[A](operation: UnitOfWorkOp[A]): Consequence[A] = interpreter.interpret(operation)
          }
          lazy val runtime = new RuntimeContext(lake.scopeContext.core, () => uow, transform,
            work => { work.commit(); () }, work => { work.abort(); () }, _ => (), "eai-public-lake")
          lazy val selected = ExecutionContext.withRuntimeContext(base, runtime)
          lake.logic.makeOperationRequest(request).flatMap {
            case action: Action => ActionEngine.create().execute(lake.logic.createActionCall(action, selected))
            case _ => Consequence.argumentInvalid("Expected a Lake operation")
          }
        }
        val client = new TklMaterialDeliveryClient(_dispatch_)
        val program = for {
          page <- _native_program.list(_binding.source, _conditions, 1, None)
          selection <- _native_program.selectThread(_binding.source, page.messages.headOption.value.threadId, _conditions)
          original <- _native_program.readOriginal(_binding.source, selection, "eligible", _conditions, 1024)
        } yield original
        When("the native Gmail read becomes one neutral contribution and is admitted by the released Lake")
        val original = _run_native(context, gmail, program.value).TAKE.toOption.value
        val delivery = TklMaterialDestinationAdapter.prepare(_binding, "public-lake-selection", original).toOption.value
        client.admitDestination(_binding.destination) shouldBe Right(1048576L)
        val observations = Vector.fill(8)(()).scanLeft[Either[TklMaterialDeliveryClient.Error, TklMaterialDeliveryClient.Progress]](
          Right(TklMaterialDeliveryClient.Progress.AwaitingLake)) { (previous, _) =>
          previous match {
            case Right(done: TklMaterialDeliveryClient.Progress.Registered) => Right(done)
            case Left(error) => Left(error)
            case _ => client.advance(delivery, None, _ => Right(()))
          }
        }
        Then("the real Lake registers a Material reference")
        val registered = observations.lastOption.value.toOption.value match {
          case TklMaterialDeliveryClient.Progress.Registered(reference) => reference
          case other => fail(s"Public Lake did not register: $other; $observations")
        }
        registered should startWith ("urn:textus:klake:eai-release:")

        When("the registered Material's originals are read through the released Lake API")
        val readback = client.verifyOriginals(delivery, registered)
        Then("the authorized original bytes are unchanged")
        readback shouldBe Right(())

        When("the client selects a different Material reference or a different destination binding")
        val wrongreference = client.verifyOriginals(delivery, registered + "-wrong")
        val wrongdestination = client.admitDestination(TklMaterialDestination("other-lake"))
        Then("both mismatches are rejected")
        wrongreference.left.toOption.value shouldBe TklMaterialDeliveryClient.Error.Conflict
        wrongdestination.left.toOption.value shouldBe TklMaterialDeliveryClient.Error.DestinationUnavailable

        Given("the provider now refuses reads of the same registered original")
        peer.denyReads = true
        When("the client requests the original again")
        val denied = client.verifyOriginals(delivery, registered)
        Then("the provider refusal prevents readback without substituting content")
        denied.isLeft shouldBe true
        peer.deniedReads shouldBe 1
        info(s"Public Lake 1.0.0 admitted ${delivery.requestId}; Material $registered; original verified; refusal controls passed")
      }
    }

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

  private val _operator = "synthetic-gmail-operator"
  private val _mailbox = "fixture-mailbox@example.invalid"
  private val _access_token = "synthetic-gmail-access"
  private val _scope = "https://www.googleapis.com/auth/gmail.readonly"
  private val _gmail_origin = "https://gmail.googleapis.com"
  private val _profile_path = "/gmail/v1/users/me/profile"
  private val _clock = Clock.fixed(Instant.parse("2026-12-03T00:00:00Z"), ZoneOffset.UTC)

  // Compose the EAI acquisition pipeline directly so that the real UoW can use a test HTTP driver.
  private def _native_program: GmailReadClient.Program[ExecUowM] = new GmailReadClient.Program[ExecUowM]((source, request) => {
    import GmailReadClient.Request
    val response = request match {
      case Request.ListMessages(after, before, size, token, limit) =>
        GoogleGmailRead.listMessages(source.credentialRef, after, before, size, token, limit.toLong)
      case Request.ThreadMetadata(id, limit) => GoogleGmailRead.threadMetadata(source.credentialRef, id, limit.toLong)
      case Request.MessageOriginal(id, limit) => GoogleGmailRead.messageOriginal(source.credentialRef, id, limit.toLong)
    }
    response.map(value => GmailReadClient._decode_json(value.json))
  })

  private def _run_native[A](context: ExecutionContext, driver: HttpDriver, program: ExecUowM[A]): Consequence[A] = {
    val uow = new UnitOfWork(context) {
      override def httpDriver: HttpDriver = driver
    }
    new UnitOfWorkInterpreter(uow).run(program)
  }

  private def _web_status(outcome: Consequence[?]): Int = outcome match {
    case Consequence.Failure(conclusion) => conclusion.status.webCode.code
    case Consequence.Success(_) => 200
  }

  private final class NativeDriver extends HttpDriver {
    private var _paths = Vector.empty[String]
    private var _profile_mailbox = _mailbox
    private var _deny_content = false

    def paths: Vector[String] = _paths
    def setMailbox(mailbox: String): Unit = {
      _profile_mailbox = mailbox
      _paths = Vector.empty
    }
    def denyContent(): Unit = { _deny_content = true }

    override def get(path: String, headers: Map[String, String], properties: Vector[Property]): HttpResponse = {
      _paths = _paths :+ path
      val uri = new URI(path)
      uri.getHost shouldBe "gmail.googleapis.com"
      headers.get("Authorization") shouldBe Some(s"Bearer ${_access_token}")
      properties should contain (Property("http.follow-redirects", "false", None))
      uri.getPath match {
        case `_profile_path` =>
          uri.getQuery shouldBe "fields=emailAddress"
          _response(HttpStatus.Ok, Json.obj("emailAddress" -> Json.fromString(_profile_mailbox)))
        case "/gmail/v1/users/me/messages" if _deny_content =>
          _response(HttpStatus.fromInt(403).value, Json.obj("error" -> Json.fromString("synthetic denial")))
        case "/gmail/v1/users/me/messages" =>
          uri.getQuery should include ("maxResults=1")
          _response(HttpStatus.Ok, _list)
        case "/gmail/v1/users/me/threads/thread1" =>
          uri.getQuery should include ("format=metadata")
          _response(HttpStatus.Ok, _thread)
        case "/gmail/v1/users/me/messages/eligible" =>
          uri.getQuery should include ("format=full")
          _response(HttpStatus.Ok, _body)
        case _ => fail("Unexpected synthetic Gmail GET")
      }
    }
    override def post(path: String, body: Option[String], headers: Map[String, String], properties: Vector[Property]): HttpResponse =
      fail("The synthetic grant needs no token exchange")
    override def put(path: String, body: Option[String], headers: Map[String, String], properties: Vector[Property]): HttpResponse =
      fail("Gmail acquisition issues only GET requests")

    private def _response(status: HttpStatus, body: Json): HttpResponse =
      HttpResponse.Text(status, ContentType(MimeType("application/json"), Some(UTF_8)), Bag.text(body.noSpaces, UTF_8), Record.empty)
  }

  private def _with_native_gmail[A](body: (ExecutionContext, NativeDriver) => A): A =
    _with_native_host((context, driver, _, _) => body(context, driver))

  private def _with_native_host[A](body: (ExecutionContext, NativeDriver, Subsystem, Path) => A): A = {
    val mode = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
    val root = Files.createTempDirectory("eai-native-gmail-", mode).toRealPath()
    val previousruntime = GlobalRuntimeContext.current
    val previousglobal = Try(GlobalContext.globalContext).toOption
    val previouslog = LogBackendHolder.backend
    val runtime = new CncfRuntime()
    try {
      val id = EnterpriseApplicationIntegrationComponent.componentId
      val arguments = _write_host_configuration(root, id)
      val handle = runtime.initializeHandle(BootstrapConfig(cwd = root, args = arguments)).TAKE
      try {
        val subsystem = handle.subsystem
        val connection = _write_native_grant(root, id)
        val settings = Map(OAuthConnectionRuntime.configurationKey.name -> connection.toUri.toString)
        val params = ComponentCreate(subsystem, ComponentOrigin.Repository("eai-native-gmail-spec"))
          .withInstanceMetadata(ComponentInstanceMetadata(id.name, ComponentInstanceId.default(id).instance,
            settings, componentId = Some(id)))
        val bundle = new impl.ComponentFactory().create(params)
        subsystem.add(bundle)
        _add_authentication(subsystem, root)
        val base = ExecutionContext.create(_clock)
        val component = bundle.primary
        component.withScopeContext(subsystem.globalRuntimeContext)
        val context = IngressSecurityResolver.resolve(base.withScope(component.scopeContext),
          Map("access_token" -> "synthetic-operator-token")).TAKE.executionContext.withScope(component.scopeContext)
        body(context, new NativeDriver, subsystem, root)
      } finally handle.close()
    } finally {
      try runtime.closeEmbedding()
      finally {
        GlobalRuntimeContext.current = previousruntime
        previousglobal.foreach(GlobalContext.set)
        previouslog.foreach(LogBackendHolder.install)
        Using.resource(Files.walk(root)) { paths =>
          paths.sorted(Comparator.reverseOrder[Path]()).forEach(path => Files.delete(path))
        }
      }
    }
  }

  private def _write_host_configuration(root: Path, id: ComponentId): Array[String] = {
    val plan = Json.obj("schema" -> Json.fromString("cncf.runtime-http-execution.v1"),
      "baseUrl" -> Json.fromString(_gmail_origin + "/"),
      "limits" -> Json.obj("connectTimeoutMillis" -> Json.fromInt(1000), "readTimeoutMillis" -> Json.fromInt(1000),
        "responseBytes" -> Json.fromInt(1048576)),
      "grants" -> Json.arr(Json.obj("componentId" -> Json.fromString(id.name),
        "origins" -> Json.arr(Json.fromString(_gmail_origin)), "methods" -> Json.arr(Json.fromString("GET"))),
        Json.obj("componentId" -> Json.fromString("org.simplemodeling.textus.KnowledgeLake"),
          "origins" -> Json.arr(Json.fromString("https://www.googleapis.com")),
          "methods" -> Json.arr(Json.fromString("GET"), Json.fromString("POST"), Json.fromString("PUT")))))
    val config = Json.obj(CncfConfigurationParameterCatalog.SUBSYSTEM_HTTP_EXECUTION_PLAN_KEY -> Json.fromString(plan.noSpaces),
      "textus.component.datastores.application.policy" -> Json.fromString("local-only"))
    Files.writeString(Files.createDirectories(root.resolve(".textus")).resolve("config.json"), config.noSpaces, UTF_8)
    val descriptor = root.resolve("test.yaml")
    Files.writeString(descriptor,
      """kind: test-descriptor
        |execution:
        |  profile: controlled
        |  key: eai-native-gmail
        |  time:
        |    mode: manual
        |    start-at: '2026-12-03T00:00:00Z'
        |  random:
        |    mode: seeded
        |    seed: eai-native-gmail
        |  ids:
        |    mode: deterministic
        |  scheduler:
        |    mode: manual
        |  ordering:
        |    mode: deterministic
        |""".stripMargin, UTF_8)
    Array(s"--textus.test.descriptor=$descriptor", s"--textus.test.home.path=${root.resolve("home")}",
      "--textus.test.home.inherit.runtime=false", "--textus.test.home.inherit.repositories=false",
      "--textus.test.home.inherit.local-data=false")
  }

  private def _add_authentication(subsystem: Subsystem, root: Path): Unit = {
    val owner = subsystem
    val id = ComponentId("org.example.SyntheticGmailAuth")
    val name = "synthetic-gmail-auth"
    val provider = new AuthenticationProvider {
      override val name: String = "synthetic-operator"
      override def authenticate(request: AuthenticationRequest)(using ExecutionContext): Consequence[Option[AuthenticationResult]] =
        Consequence.success(Option.when(request.accessToken.contains("synthetic-operator-token"))(
          AuthenticationResult(PrincipalId(_operator))))
    }
    val component = new Component {
      override val core: Component.Core = Component.Core.create(id.name, id, ComponentInstanceId.default(id), Protocol.empty)
      override def subsystem: Option[Subsystem] = Some(owner)
      override def authenticationProviders: Vector[AuthenticationProvider] = Vector(provider)
    }.withArtifactMetadata(Component.ArtifactMetadata(sourceType = "spec", name = id.name, version = "0.0.0", component = Some(name)))
    subsystem.withDescriptor(GenericSubsystemDescriptor(root.resolve("subsystem.yaml"), subsystem.name,
      componentBindings = Vector(GenericSubsystemComponentBinding(name)),
      security = Some(GenericSubsystemSecurityBinding(authentication = Some(GenericSubsystemAuthenticationBinding(
        convention = Some("enabled"), fallbackPrivilege = Some("disabled"),
        providers = Vector(GenericSubsystemAuthenticationProviderBinding(provider.name, name, enabled = Some(true)))))))))
    subsystem.add(component)
  }

  private def _write_native_grant(root: Path, id: ComponentId): Path = {
    val connection = _binding.source.credentialRef
    val segment = NamingConventions.toNormalizedSegment(id.localId.value())
    val redirect = s"http://127.0.0.1:8123/web/$segment/connections/$connection/callback"
    val client = "synthetic-gmail-client"
    val provider = "google-gmail"
    val scopes = Json.arr(Json.fromString(_scope))
    val grant = root.resolve("grant.json")
    val config = root.resolve("connection.json")
    val common = Vector("connectionId" -> Json.fromString(connection), "ownerId" -> Json.fromString(_operator))
    val clientbinding = Json.obj("providerId" -> Json.fromString(provider),
      "authorizationEndpoint" -> Json.fromString("https://accounts.google.com/o/oauth2/v2/auth"),
      "tokenEndpoint" -> Json.fromString("https://oauth2.googleapis.com/token"),
      "clientId" -> Json.fromString(client), "redirectUri" -> Json.fromString(redirect), "requestedScopes" -> scopes)
    _write_private(grant, Json.obj((common ++ Vector("schema" -> Json.fromString("cncf.oauth-credential/1"),
      "client" -> clientbinding, "accessToken" -> Json.fromString(_access_token), "grantedScopes" -> scopes,
      "expiresAt" -> Json.fromString(_clock.instant().plusSeconds(3600).toString)))*))
    _write_private(config, Json.obj((common ++ Vector("schema" -> Json.fromString("cncf.oauth-connection/1"),
      "provider" -> Json.fromString(provider), "gmailMailbox" -> Json.fromString(_mailbox),
      "clientId" -> Json.fromString(client), "redirectUri" -> Json.fromString(redirect), "scopes" -> scopes,
      "credentialFile" -> Json.fromString(grant.toString), "returnPath" -> Json.fromString(s"/web/$segment/home")))*))
    config
  }

  private def _write_drive_grant(root: Path): Path = {
    val scope = Json.arr(Json.fromString("https://www.googleapis.com/auth/drive"))
    val redirect = "http://127.0.0.1:8123/web/knowledge-lake/connections/fixture-drive/callback"
    val grant = root.resolve("drive-grant.json")
    val config = root.resolve("drive-connection.json")
    val common = Vector("connectionId" -> Json.fromString("fixture-drive"), "ownerId" -> Json.fromString(_operator))
    val client = Json.obj("providerId" -> Json.fromString("google-drive"),
      "authorizationEndpoint" -> Json.fromString("https://accounts.google.com/o/oauth2/v2/auth"),
      "tokenEndpoint" -> Json.fromString("https://oauth2.googleapis.com/token"), "clientId" -> Json.fromString("fixture-client"),
      "redirectUri" -> Json.fromString(redirect), "requestedScopes" -> scope)
    _write_private(grant, Json.obj((common ++ Vector("schema" -> Json.fromString("cncf.oauth-credential/1"),
      "client" -> client, "accessToken" -> Json.fromString("synthetic-drive-access"), "grantedScopes" -> scope,
      "expiresAt" -> Json.fromString("2099-01-01T00:00:00Z")))*))
    _write_private(config, Json.obj((common ++ Vector("schema" -> Json.fromString("cncf.oauth-connection/1"),
      "provider" -> Json.fromString("google-drive"), "clientId" -> Json.fromString("fixture-client"),
      "redirectUri" -> Json.fromString(redirect), "scopes" -> scope, "credentialFile" -> Json.fromString(grant.toString),
      "returnPath" -> Json.fromString("/web/knowledge-lake/home")))*))
    config
  }

  private def _write_private(path: Path, json: Json): Unit = {
    val permissions = PosixFilePermissions.fromString("rw-------")
    Files.createFile(path, PosixFilePermissions.asFileAttribute(permissions))
    Files.writeString(path, json.noSpaces, UTF_8)
    ()
  }
}
