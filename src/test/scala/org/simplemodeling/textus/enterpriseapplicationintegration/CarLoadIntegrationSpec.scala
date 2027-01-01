package org.simplemodeling.textus.enterpriseapplicationintegration

import scala.language.strictEquality
import java.io.OutputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.security.{DigestInputStream, MessageDigest}
import java.util.{Comparator, HexFormat}
import java.util.jar.JarInputStream
import java.util.zip.ZipFile
import scala.jdk.CollectionConverters.*
import scala.util.Using
import org.goldenport.Consequence
import org.goldenport.cncf.component.{Component, ComponentCreate, ComponentId, ComponentOrigin}
import org.goldenport.cncf.component.repository.ComponentRepository
import org.goldenport.cncf.oauth.GoogleGmailRead
import org.goldenport.cncf.subsystem.DefaultSubsystemFactory
import org.goldenport.configuration.{Configuration, ConfigurationTrace, ConfigurationValue, ResolvedConfiguration}
import org.simplemodeling.model.datatype.EntityCollectionId
import org.scalatest.{GivenWhenThen, OptionValues}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/**
  * @since   Dec. 28, 2026
  * @version Jan.  1, 2027
  */
final class CarLoadIntegrationSpec extends AnyWordSpec with Matchers with GivenWhenThen with OptionValues {
  private given _component_id_equality: CanEqual[ComponentId, ComponentId] = CanEqual.derived
  private given _path_equality: CanEqual[Path, Path] = CanEqual.derived

  "The EAI CAR" should {
    "load its MailExtraction operations from the packaged component through CNCF discovery" in {
      Given("the locally generated and packaged CAR and an isolated, local subsystem")
      val archive = Using.resource(Option(getClass.getResourceAsStream("/eai-car-path.txt")).value) { input =>
        Path.of(new String(input.readAllBytes(), UTF_8))
      }
      val resources = Using.resource(new ZipFile(archive.toFile)) { car =>
        Using.resource(new JarInputStream(car.getInputStream(Option(car.getEntry("component/main.jar")).value))) { jar =>
          Iterator.continually(Option(jar.getNextJarEntry)).takeWhile(_.isDefined).flatten.map(_.getName).toVector
        }
      }
      resources should not contain ("META-INF/services/org.goldenport.cncf.component.Component$BundleFactory")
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

          When("the ordinary CNCF file repository admits the CAR and discovers its component")
          val digest = _sha256(archive)
          val repository = ComponentRepository.ComponentFileRepository.Specification(archive).build(params)
          val components = ComponentRepository.discoverAssemblyC(Vector(repository)) match {
            case Consequence.Success(value) => value
            case Consequence.Failure(conclusion) => fail(conclusion.display)
          }

          Then("the admitted component comes from that CAR and exposes the operator operations")
          val componentid = ComponentId("org.simplemodeling.textus.EnterpriseApplicationIntegration")
          components.map(_.componentId) shouldBe Vector(componentid)
          val component = components.headOption.value
          component.getClass.getName shouldBe "org.simplemodeling.textus.enterpriseapplicationintegration.impl.ExtractionPrimaryComponent"
          val artifact = component.artifactMetadata.value
          artifact.sourceType shouldBe "car"
          artifact.archivePath shouldBe Some(archive.toString)
          _origin(component.getClass).startsWith(cache.toRealPath()) shouldBe true
          _sha256(archive) shouldBe digest
          val operationnames: Vector[String] = component.operationDefinitions.map(_.name).toVector
          operationnames should contain ("findEligibleThreads")
          operationnames should contain ("openThreadSelection")
          operationnames should contain ("getProgress")
          operationnames should contain ("advance")
          operationnames should contain ("setStopped")

          And("the loaded component uses exactly one runtime definition of each foundation class")
          val loader = component.getClass.getClassLoader
          val foundations = Vector(
            "CNCF component" -> classOf[Component],
            "CNCF Gmail" -> GoogleGmailRead.getClass,
            "Model" -> EntityCollectionId.getClass,
            "Core" -> classOf[Consequence[?]]
          )
          val observations = foundations.map { case (name, cls) =>
            loader.loadClass(cls.getName) should be theSameInstanceAs cls
            val resource = cls.getName.replace('.', '/') + ".class"
            loader.getResources(resource).asScala.toVector.distinct should have size 1
            val jar = _origin(cls)
            jar.getFileName.toString should endWith (".jar")
            val observation = s"EAI runtime $name SHA-256 ${_sha256(jar)} $jar"
            info(observation)
            observation
          }
          _origin(classOf[Component]) shouldBe _origin(GoogleGmailRead.getClass)
          val carobservation = s"EAI loaded CAR SHA-256 $digest $archive"
          info(carobservation)
          val evidence = Files.createDirectories(Path.of("target", "eai-car-observations"))
          val record = Files.createTempFile(evidence, "car-load-", ".txt")
          Files.writeString(record, (observations :+ carobservation).mkString("", "\n", "\n"), UTF_8)
        } finally subsystem.shutdown()
      } finally {
        Using.resource(Files.walk(root)) { paths =>
          paths.sorted(Comparator.reverseOrder[Path]()).forEach(path => Files.delete(path))
        }
      }
    }
  }

  private def _origin(cls: Class[?]): Path = {
    val source = Option(cls.getProtectionDomain.getCodeSource).value
    Path.of(source.getLocation.toURI).toRealPath()
  }

  private def _sha256(path: Path): String = {
    val digest = MessageDigest.getInstance("SHA-256")
    Using.resource(new DigestInputStream(Files.newInputStream(path), digest))(_.transferTo(OutputStream.nullOutputStream()))
    HexFormat.of().formatHex(digest.digest())
  }
}
