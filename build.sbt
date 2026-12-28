import org.goldenport.cozy.CozyPlugin.autoImport._
import org.goldenport.cozy.CozyProjectIdentityContract
lazy val sharedScalaLintReporter = settingKey[Option[org.simplemodeling.scalalint.ScalaLintAdmission.Reporter]]("Selected native lint attribution reporter")
lazy val sharedScalaLintMain = taskKey[Unit]("Check selected handwritten Compile sources")
lazy val sharedScalaLintTest = taskKey[Unit]("Check selected handwritten Test sources")
lazy val sharedScalaLintCheck = taskKey[Unit]("Report selected lint diagnostics")
lazy val cleanCozyGeneration = taskKey[Unit]("Remove EAI Cozy generated sources and their path manifest")

def requireOnlyLintFindings(result: Result[Unit]): Unit = result match {
  case Value(_) => ()
  case Inc(failure) =>
    val exceptions = Incomplete.allExceptions(failure)
    if (exceptions.isEmpty || !exceptions.forall {
      case error: _root_.scalafix.sbt.ScalafixFailed => error.errors.nonEmpty && error.errors.forall(_ == _root_.scalafix.interfaces.ScalafixError.LinterError)
      case _ => false
    }) throw failure
}

val cncfVersion = "0.5.11"
val cozyVersion = "0.3.9"
val coreVersion = "0.4.3"
val modelVersion = "0.2.3"
val collaboratorApiVersion = "0.2.0"
val circeVersion = "0.14.6"

lazy val root = project.in(file("."))
  .enablePlugins(org.goldenport.cozy.CozyPlugin)
  .settings(
    organization := CozyProjectIdentityContract.requireAdmitted(cozyProjectMetadata.value, scalaBinaryVersion.value).organization.get,
    moduleName := CozyProjectIdentityContract.requireAdmitted(cozyProjectMetadata.value, scalaBinaryVersion.value).moduleName.get,
    name := moduleName.value,
    version := CozyProjectIdentityContract.requireAdmitted(cozyProjectMetadata.value, scalaBinaryVersion.value).effectiveVersion,
    scalaVersion := "3.3.8",
    useCoursier := false,
    resolvers ++= Seq(Resolver.defaultLocal, Resolver.mavenLocal,
      "SimpleModeling.org" at "https://www.simplemodeling.org/repository/maven"),
    libraryDependencies ++= Seq(
      "org.goldenport" % "goldenport-cncf_3" % cncfVersion,
      "org.goldenport" % "goldenport-core_3" % coreVersion,
      "org.simplemodeling" % "simplemodeling-model_3" % modelVersion,
      "org.goldenport" % "cncf-collaborator-api" % collaboratorApiVersion,
      "org.typelevel" %% "cats-core" % "2.10.0",
      "org.typelevel" %% "cats-effect" % "3.5.4" % Test,
      "io.circe" %% "circe-core" % circeVersion,
      "io.circe" %% "circe-parser" % circeVersion,
      "io.circe" %% "circe-generic" % circeVersion,
      "javax.mail" % "mail" % "1.4.7",
      "org.scalatest" %% "scalatest" % "3.2.19" % Test,
      "org.scalacheck" %% "scalacheck" % "1.18.1" % Test
    ),
    cozyGeneratorBackend := "cozy",
    cozySkipUnchangedGeneration := false,
    cozyTargetDir := (Compile / sourceManaged).value / "scala",
    cleanCozyGeneration := {
      IO.delete(cozyTargetDir.value)
      IO.delete(target.value / "sbt-cozy" / "generated-files.txt")
    },
    cozyGenerate := cozyGenerate.dependsOn(cleanCozyGeneration).value,
    cozyDelegateProjectDir := None,
    cozyDelegateCommand := Seq(sys.props.getOrElse("eai.cozy.executable", "cozy")) ++
      sys.props.get("eai.cozy.launcherConfig").filter(_.nonEmpty).toSeq.flatMap(path =>
        Seq("--launcher-config", path)
      ) ++ Seq("--runtime", cozyVersion),
    cozyGenerationVersionOverrides ++= Map(
      "generation.versions.cozy" -> cozyVersion,
      "generation.versions.cncf" -> cncfVersion,
      "generation.versions.simplemodeling-model" -> modelVersion,
      "generation.versions.cncf-collaborator-api" -> collaboratorApiVersion
    ),
    cozyManifestMetadata := CozyProjectIdentityContract.requireAdmitted(
      cozyProjectMetadata.value, scalaBinaryVersion.value).manifestMetadata ++ Map(
        "boundedContext" -> "integration", "domain" -> "enterprise-application-integration"),
    scalafixScalaBinaryVersion := "2.13",
    scalafixDependencies += "org.simplemodeling" % "scala-lint-rules_2.13" % "0.1.0-SNAPSHOT",
    semanticdbEnabled := true,
    sharedScalaLintReporter := {
      val base = baseDirectory.value
      val output = target.value / "scala-lint" / "diagnostics.jsonl"
      org.simplemodeling.scalalint.ScalaLintInput.selected(sys.props.toMap).map { input =>
        IO.createDirectory(output.getParentFile)
        IO.write(output, "", java.nio.charset.StandardCharsets.UTF_8)
        new org.simplemodeling.scalalint.ScalaLintAdmission.Reporter(base.toPath, input, text => output.synchronized {
          System.out.println(text)
          IO.append(output, text + "\n", java.nio.charset.StandardCharsets.UTF_8)
        })
      }
    },
    ThisBuild / scalafixCallback := (LocalRootProject / sharedScalaLintReporter).value
      .getOrElse((ThisBuild / scalafixCallback).value),
    scalafixConfig := org.simplemodeling.scalalint.ScalaLintInput.selected(sys.props.toMap).map { selected =>
      val destination = target.value / "scala-lint" / "effective-input.conf"
      IO.write(destination, selected.json, java.nio.charset.StandardCharsets.UTF_8)
      destination
    },
    Compile / scalafix / unmanagedSources := {
      val sources = (Compile / unmanagedSources).value
      sharedScalaLintReporter.value.fold(sources)(reporter => sources.filter(reporter.selected))
    },
    Test / scalafix / unmanagedSources := {
      val sources = (Test / unmanagedSources).value
      sharedScalaLintReporter.value.fold(sources)(reporter => sources.filter(reporter.selected))
    },
    Compile / scalafix / managedSources := Nil,
    Test / scalafix / managedSources := Nil,
    Compile / scalafix / aggregate := false,
    Test / scalafix / aggregate := false,
    sharedScalaLintMain := Def.taskDyn {
      val selected = sharedScalaLintReporter.value.getOrElse(sys.error("Selected native lint input is absent"))
      val selectedSources = (Compile / unmanagedSources).value.filter(selected.selected)
      if (selectedSources.isEmpty) Def.task { () }
      else Def.taskDyn {
        (Compile / compile).value
        val prepared = org.simplemodeling.scalalint.ScalaLintSemanticdb.prepare(
          (ThisBuild / baseDirectory).value.toPath, (Compile / semanticdbTargetRoot).value.toPath,
          (Compile / sources).value.map(_.toPath), selectedSources.map(_.toPath),
          (target.value / "scala-lint" / "semanticdb-input").toPath)
        val args = try prepared.map(org.simplemodeling.scalalint.ScalaLintSemanticdb.argument).getOrElse(" --check")
        catch { case error: Throwable =>
          prepared.foreach(org.simplemodeling.scalalint.ScalaLintSemanticdb.delete)
          throw error
        }
        Def.task {
          val result = (Compile / scalafix).toTask(args).result.value
          try requireOnlyLintFindings(result)
          finally prepared.foreach(org.simplemodeling.scalalint.ScalaLintSemanticdb.delete)
        }
      }
    }.value,
    sharedScalaLintTest := Def.taskDyn {
      val selected = sharedScalaLintReporter.value.getOrElse(sys.error("Selected native lint input is absent"))
      val selectedSources = (Test / unmanagedSources).value.filter(selected.selected)
      if (selectedSources.isEmpty) Def.task { () }
      else Def.taskDyn {
        (Test / compile).value
        val prepared = org.simplemodeling.scalalint.ScalaLintSemanticdb.prepare(
          (ThisBuild / baseDirectory).value.toPath, (Test / semanticdbTargetRoot).value.toPath,
          (Test / sources).value.map(_.toPath), selectedSources.map(_.toPath),
          (target.value / "scala-lint" / "semanticdb-input").toPath)
        val args = try prepared.map(org.simplemodeling.scalalint.ScalaLintSemanticdb.argument).getOrElse(" --check")
        catch { case error: Throwable =>
          prepared.foreach(org.simplemodeling.scalalint.ScalaLintSemanticdb.delete)
          throw error
        }
        Def.task {
          val result = (Test / scalafix).toTask(args).result.value
          try requireOnlyLintFindings(result)
          finally prepared.foreach(org.simplemodeling.scalalint.ScalaLintSemanticdb.delete)
        }
      }
    }.value,
    sharedScalaLintCheck := {
      sharedScalaLintMain.value
      sharedScalaLintTest.value
      sharedScalaLintReporter.value.getOrElse(sys.error("Selected native lint input is absent")).finish()
    },
    Test / parallelExecution := false,
    // The CNCF embedding fixture installs process-global state that its API cannot clear.
    Test / testGrouping := {
      val tests = (Test / definedTests).value
      val (gmail, other) = tests.partition(_.name ==
        "org.simplemodeling.textus.enterpriseapplicationintegration.GmailMaterialAcquisitionSpec")
      Seq(Tests.Group("other-tests", other, Tests.InProcess)) ++
        gmail.map(test => Tests.Group("gmail-isolated", Seq(test), Tests.SubProcess(ForkOptions())))
    },
    Test / resourceGenerators += Def.task {
      val archive = cozyBuildCar.value
      val out = (Test / resourceManaged).value / "eai-car-path.txt"
      IO.write(out, archive.getCanonicalPath, java.nio.charset.StandardCharsets.UTF_8)
      Seq(out)
    }.taskValue,
    Compile / resourceGenerators += Def.task {
      // cncf-car-lint: allow-service-loader - Strict explicit factory binding selects the production bundle with operator admission and optimistic persistence.
      val out = (Compile / resourceManaged).value / "META-INF" / "services" / "org.goldenport.cncf.component.Component$BundleFactory"
      IO.createDirectory(out.getParentFile)
      IO.write(out, "org.simplemodeling.textus.enterpriseapplicationintegration.impl.ComponentFactory\n")
      Seq(out)
    }.taskValue
  )

addCommandAlias("fixCheck", "sharedScalaLintCheck")
