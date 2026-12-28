package org.simplemodeling.textus.enterpriseapplicationintegration

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.Comparator
import scala.util.Using
import org.goldenport.Consequence
import org.goldenport.cncf.component.{ComponentCreate, ComponentId, ComponentOrigin}
import org.goldenport.cncf.component.repository.ComponentRepository
import org.goldenport.cncf.subsystem.DefaultSubsystemFactory
import org.goldenport.configuration.{Configuration, ConfigurationTrace, ConfigurationValue, ResolvedConfiguration}
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
  * @since   Dec. 28, 2026
  * @version Dec. 28, 2026
  */
final class CarLoadIntegrationSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  "The EAI CAR" should {
    "load its MailExtraction operations from the packaged component through CNCF discovery" in {
      Given("the locally generated and packaged CAR and an isolated, local subsystem")
      val archive = Using.resource(Option(getClass.getResourceAsStream("/eai-car-path.txt")).value) { input =>
        Path.of(new String(input.readAllBytes(), UTF_8))
      }
      val root = Files.createTempDirectory("eai-car-load-")
      try {
        val cache = Files.createDirectory(root.resolve("cache"))
        val config = ResolvedConfiguration(Configuration(Map(
          "cncf.component.cache.root" -> ConfigurationValue.StringValue(cache.toString),
          "textus.local-data.root" -> ConfigurationValue.StringValue(root.resolve("state").toString),
          "textus.component.datastores.application.policy" -> ConfigurationValue.StringValue("local-only")
        )), ConfigurationTrace.empty)
        val subsystem = DefaultSubsystemFactory.default(Some("server"), config)
        try {
          val params = ComponentCreate(subsystem, ComponentOrigin.Repository("component-file"))
          val repository = ComponentRepository.ComponentFileRepository.Specification(archive).build(params)

          When("the ordinary CNCF file repository admits the CAR and discovers its component")
          val components = ComponentRepository.discoverAssemblyC(Vector(repository)) match {
            case Consequence.Success(value) => value
            case Consequence.Failure(conclusion) => fail(conclusion.display)
          }

          Then("the admitted component comes from that CAR and exposes the operator operations")
          val componentid = ComponentId("org.simplemodeling.textus.EnterpriseApplicationIntegration")
          components.map(_.componentId) shouldBe Vector(componentid)
          val component = components.headOption.value
          val artifact = component.artifactMetadata.value
          artifact.sourceType shouldBe "car"
          artifact.archivePath shouldBe Some(archive.toString)
          val codesource = Option(component.getClass.getProtectionDomain.getCodeSource).value
          Path.of(codesource.getLocation.toURI).toRealPath().startsWith(cache.toRealPath()) shouldBe true
          val operationnames: Vector[String] = component.operationDefinitions.map(_.name).toVector
          operationnames should contain ("findEligibleThreads")
          operationnames should contain ("openThreadSelection")
          operationnames should contain ("getProgress")
          operationnames should contain ("advance")
          operationnames should contain ("setStopped")
        } finally subsystem.shutdown()
      } finally {
        Using.resource(Files.walk(root)) { paths =>
          paths.sorted(Comparator.reverseOrder[Path]()).forEach(path => Files.delete(path))
        }
      }
    }
  }
}
