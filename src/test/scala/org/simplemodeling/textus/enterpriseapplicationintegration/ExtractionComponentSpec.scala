package org.simplemodeling.textus.enterpriseapplicationintegration

import cats.data.NonEmptyVector
import java.nio.file.{Files, Path}
import java.time.{Clock, Instant, ZoneId}
import java.util.Comparator
import scala.util.Using
import org.goldenport.Consequence
import org.goldenport.cncf.action.{ActionCall, FunctionalActionCall, QueryAction}
import org.goldenport.cncf.component.{Component, ComponentCreate, ComponentId, ComponentInit, ComponentInstanceId,
  ComponentInstanceMetadata, ComponentOrigin}
import org.goldenport.cncf.context.ExecutionContext
import org.goldenport.cncf.entity.{EntityConcurrencyPolicy, EntityRevisionRepresentation}
import org.goldenport.cncf.security.{IngressSecurityResolver, SecuritySubject}
import org.goldenport.cncf.subsystem.{DefaultSubsystemFactory, GenericSubsystemAuthenticationBinding,
  GenericSubsystemDescriptor, GenericSubsystemLocalSubjectBinding, GenericSubsystemSecurityBinding, Subsystem}
import org.goldenport.cncf.testutil.RuntimeBindingAdmissionFixture
import org.goldenport.cncf.unitofwork.ExecUowM
import org.goldenport.configuration.{Configuration, ConfigurationTrace, ConfigurationValue, ResolvedConfiguration}
import org.goldenport.protocol.{Property, Protocol, Request}
import org.goldenport.protocol.handler.ProtocolHandler
import org.goldenport.protocol.spec.{OperationDefinition, OperationDefinitionGroup, RequestDefinition, ResponseDefinition, ServiceDefinition, ServiceDefinitionGroup}
import org.goldenport.protocol.operation.{OperationRequest, OperationResponse}
import org.goldenport.record.Record
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final class ExtractionComponentSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  "The EAI component" should {
    "register its generated operator operations and optimistic progress entity" in {
      Given("the default native subsystem and the production EAI bundle factory")
      val subsystem = DefaultSubsystemFactory.default(Some("server"))
      try {
        When("the factory creates its primary participant")
        val primary = new impl.ComponentFactory().create(ComponentCreate(subsystem,
          ComponentOrigin.Repository("eai-component-spec"))).primary
        Then("the parsed component identity, selected operations and persisted revision policy agree")
        primary.core.componentId shouldBe EnterpriseApplicationIntegrationComponent.componentId
        val names: Vector[String] = primary.operationDefinitions.toVector.map[String](_.name)
        names.toSet[String] should contain allOf
          ("findEligibleThreads", "openThreadSelection", "getProgress", "advance", "setStopped")
        val descriptor = primary.componentDescriptors.flatMap(_.entityRuntimeDescriptors)
          .find { entity =>
            val actual: org.simplemodeling.model.datatype.EntityCollectionId = entity.collectionId
            val expected: org.simplemodeling.model.datatype.EntityCollectionId = ExtractionProgressEntity.collectionId
            actual == expected
          }.value
        descriptor.revisionRepresentation shouldBe Some(EntityRevisionRepresentation.Embedded)
        descriptor.concurrencyPolicy shouldBe Some(EntityConcurrencyPolicy.Optimistic)
      } finally subsystem.shutdown()
    }

    "admit one original, retain stop across calls and block new reads at the retry cutoff" in {
      Given("a private synthetic binding, the trusted standalone operator and a local SQLite store")
      val root = Files.createTempDirectory("eai-operator-spec").toRealPath()
      val config = ResolvedConfiguration(Configuration(Map(
        "textus.subsystem.user-mode" -> ConfigurationValue.StringValue("standalone"),
        "textus.local-data.root" -> ConfigurationValue.StringValue(root.resolve("state").toString),
        "textus.component.datastores.application.policy" -> ConfigurationValue.StringValue("local-only")
      )), ConfigurationTrace.empty)
      val subsystem = DefaultSubsystemFactory.default(Some("server"), config)
      try {
        val budget = Int.MaxValue.toLong + 1024L
        val example = Files.readString(Path.of("config/eai-extraction.properties.example"))
        val properties = Files.writeString(root.resolve("extraction.properties"),
          example.replace("limits.outputBytesTotal=1048576", s"limits.outputBytesTotal=$budget"))
        val operator = "synthetic-operator"
        subsystem.withDescriptor(GenericSubsystemDescriptor(root.resolve("subsystem.yaml"), subsystem.name,
          security = Some(GenericSubsystemSecurityBinding(authentication = Some(GenericSubsystemAuthenticationBinding(
            convention = Some("disabled"), fallbackPrivilege = Some("disabled"),
            localSubject = Some(GenericSubsystemLocalSubjectBinding(operator))))))))
        val timestamp = Instant.parse("2026-06-01T00:00:00Z").toEpochMilli
        val metadata = s""""id":"message1","threadId":"thread1","internalDate":"$timestamp""""
        val headers = """"headers":[{"name":"From","value":"member@team.example"}]"""
        val thread = s"""{"id":"thread1","messages":[{$metadata,"payload":{$headers}}]}"""
        val listing = """{"messages":[{"id":"message1","threadId":"thread1"},{"id":"message2","threadId":"thread2"}],"nextPageToken":"page-2"}"""
        val otherthread = thread.replace("thread1", "thread2").replace("message1", "message2")
          .replace("member@team.example", "member@outside.example")
        val original = s"""{$metadata,"payload":{$headers,"mimeType":"text/plain","body":{"size":3,"data":"YWJj"}}}"""
        var reads = Vector.empty[String]
        var providerfailure = Option.empty[GmailReadClient.Error]
        var eligible = true
        val client = new GmailReadClient((source, uri, maximum) => {
          source.accountRef shouldBe "synthetic-account"
          reads = reads :+ uri.getPath
          val body = uri.getPath match {
            case "/gmail/v1/users/me/messages" =>
              uri.getQuery should include ("maxResults=2")
              listing
            case "/gmail/v1/users/me/threads/thread1" =>
              if (eligible) thread else thread.replace("member@team.example", "member@outside.example")
            case "/gmail/v1/users/me/threads/thread2" => otherthread
            case "/gmail/v1/users/me/messages/message1" =>
              maximum should be > 0
              maximum should be < Int.MaxValue
              original
            case _ => fail("Unexpected controlled Gmail request")
          }
          providerfailure.toLeft(body.getBytes(java.nio.charset.StandardCharsets.UTF_8))
        })
        val id = EnterpriseApplicationIntegrationComponent.componentId
        val settings = Map("extraction.operator.subject" -> operator, "extraction.properties.path" -> properties.toString)
        val params = ComponentCreate(subsystem, ComponentOrigin.Repository("eai-operator-spec"))
          .withInstanceMetadata(ComponentInstanceMetadata(id.name, ComponentInstanceId.default(id).instance, settings,
            componentId = Some(id)))
        val deadline = Instant.parse("2026-12-08T15:00:00Z")
        var now = deadline.minusSeconds(1)
        val clock = new Clock {
          override def instant(): Instant = now
          override def getZone(): ZoneId = java.time.ZoneOffset.UTC
          override def withZone(zone: ZoneId): Clock = Clock.fixed(now, zone)
        }
        val bundle = new impl.ComponentFactory(_ => Consequence.success(client), clock).create(params)
        subsystem.add(bundle)
        var admitted = false
        _add_lake(subsystem, operator, () => admitted)
        RuntimeBindingAdmissionFixture.admit(subsystem)

        def _execute_(operation: String, fields: Seq[(String, Any)], selectionid: String = "selection1")
            : Consequence[OperationResponse] = {
          val parameters = if (operation == "findEligibleThreads") fields else Vector("selectionId" -> selectionid) ++ fields
          val request = Request.of(component = bundle.primary.name, service = "MailExtraction", operation = operation,
            properties = parameters.map {
              case (name, value) => Property(name, value, None)
            }.toList)
          val base = ExecutionContext.create().withScope(bundle.primary.scopeContext)
          val context = IngressSecurityResolver.resolve(base, Map.empty[String, String]).TAKE.executionContext
          subsystem.executeOperationResponseInContext(request, context)
        }

        def _call_(operation: String, fields: (String, Any)*): Record =
          _execute_(operation, fields).TAKE match {
            case OperationResponse.RecordResponse(record) => record
            case _ => fail("Expected the generated extraction status")
          }

        def _revision_(record: Record): Long = record.getLong("revision").value

        def _status_(result: Consequence[OperationResponse]): Int = result match {
          case failure: Consequence.Failure[?] => failure.conclusion.status.webCode.code
          case _ => fail("Expected a structured extraction failure")
        }

        _execute_("findEligibleThreads", Vector("pageSize" -> 2)).isSuccess shouldBe false
        _execute_("openThreadSelection", Vector("threadId" -> "thread1")).isSuccess shouldBe false
        reads shouldBe empty
        admitted = true
        _execute_("findEligibleThreads", Vector("pageSize" -> 6)).isSuccess shouldBe false
        reads shouldBe empty

        When("the provider first rejects access and then reports temporary unavailability")
        providerfailure = Some(GmailReadClient.Error.NotAuthorized)
        _status_(_execute_("findEligibleThreads", Vector("pageSize" -> 2))) shouldBe 403
        providerfailure = Some(GmailReadClient.Error.Unavailable)
        _status_(_execute_("findEligibleThreads", Vector("pageSize" -> 2))) shouldBe 503
        Then("neither discovery failure reaches thread metadata")
        reads shouldBe Vector.fill(2)("/gmail/v1/users/me/messages")
        providerfailure = None
        reads = Vector.empty

        Given("one discovery page with one matching and one unrelated thread")
        val found = _call_("findEligibleThreads", "pageSize" -> 2)
        found.getAny("threadIds") shouldBe Some(Vector("thread1"))
        found.getString("nextPageToken") shouldBe Some("page-2")
        reads shouldBe Vector("/gmail/v1/users/me/messages", "/gmail/v1/users/me/threads/thread1", "/gmail/v1/users/me/threads/thread2")
        reads = Vector.empty

        When("the operator selects the thread, reserves the next message and stops")
        val opened = _call_("openThreadSelection", "threadId" -> "thread1")
        opened.getInt("selected") shouldBe Some(1)
        val reserved = _call_("advance", "expectedRevision" -> _revision_(opened))
        val stopped = _call_("setStopped", "expectedRevision" -> _revision_(reserved), "stopped" -> true)
        _call_("advance", "expectedRevision" -> _revision_(stopped)).getBoolean("stopped") shouldBe Some(true)
        reads shouldBe Vector("/gmail/v1/users/me/threads/thread1")

        When("the resumed selection temporarily loses eligibility for the retained message")
        val resumed = _call_("setStopped", "expectedRevision" -> _revision_(stopped), "stopped" -> false)
        eligible = false
        _status_(_execute_("advance", Vector("expectedRevision" -> _revision_(resumed)))) shouldBe 409
        Then("the body is not fetched and the retained revision and budget are unchanged")
        reads shouldBe Vector.fill(2)("/gmail/v1/users/me/threads/thread1")
        val unchanged = _call_("getProgress")
        _revision_(unchanged) shouldBe _revision_(resumed)
        unchanged.getLong("remainingBytes") shouldBe Some(budget)

        When("eligible metadata returns under the same retained selection")
        eligible = true
        _call_("advance", "expectedRevision" -> _revision_(resumed))
        Then("the response bound admits the small original and the cumulative budget retains its exact charge")
        _call_("getProgress").getLong("remainingBytes") shouldBe Some(budget - 3L)
        reads shouldBe Vector.fill(3)("/gmail/v1/users/me/threads/thread1") :+ "/gmail/v1/users/me/messages/message1"

        When("the retry window reaches its exclusive deadline")
        val beforedeadline = _call_("getProgress")
        now = deadline
        val beforecalls = reads
        _execute_("findEligibleThreads", Vector("pageSize" -> 2)).isSuccess shouldBe false
        _execute_("openThreadSelection", Vector("threadId" -> "thread1"), "new-selection").isSuccess shouldBe false
        _execute_("advance", Vector("expectedRevision" -> _revision_(beforedeadline))).isSuccess shouldBe false
        Then("no provider read or progress change occurs, and the existing selection remains readable")
        reads shouldBe beforecalls
        _revision_(_call_("getProgress")) shouldBe _revision_(beforedeadline)
        _revision_(_call_("openThreadSelection", "threadId" -> "thread1")) shouldBe _revision_(beforedeadline)
      } finally {
        subsystem.shutdown()
        Using.resource(Files.walk(root))(_.sorted(Comparator.reverseOrder[Path]()).forEach(Files.deleteIfExists(_)))
      }
    }
  }

  private def _add_lake(subsystem: Subsystem, operator: String, admitted: () => Boolean): Unit = {
    val id = ComponentId("org.simplemodeling.textus.KnowledgeLake")
    val destination = new OperationDefinition {
      override val specification: OperationDefinition.Specification = OperationDefinition.Specification(
        name = "getDestination", request = RequestDefinition(), response = ResponseDefinition.void)

      override def createOperationRequest(input: Request): Consequence[OperationRequest] = {
        Consequence.success(new QueryAction {
          override val request: Request = input
          override def createCall(actionCore: ActionCall.Core): ActionCall = {
            new FunctionalActionCall {
            override val core: ActionCall.Core = actionCore

            override protected def build_Program: ExecUowM[OperationResponse] = exec_from {
              SecuritySubject.from(core.executionContext.security).subjectId shouldBe operator
              if (admitted()) Consequence.success(OperationResponse.RecordResponse(Record.data(
                "destinationId" -> "synthetic-lake", "availability" -> "available",
                "transferMethod" -> "tklMultipart", "contentIntegrity" -> "sha256",
                "maxResourceBytes" -> 1024L)))
              else Consequence.securityPermissionDenied("Synthetic destination denied")
            }
            }
          }
        })
      }
    }
    val service = ServiceDefinition(name = "MaterialDelivery", operations = OperationDefinitionGroup(NonEmptyVector.of(destination)))
    val lake = new Component {}.initialize(ComponentInit(subsystem,
      Component.Core.create(id.name, id, ComponentInstanceId.default(id),
        Protocol(services = ServiceDefinitionGroup(Vector(service)), handler = ProtocolHandler.default)), ComponentOrigin.Main))
    subsystem.add(lake)
  }
}
