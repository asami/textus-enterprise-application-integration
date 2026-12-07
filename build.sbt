ThisBuild / organization := "org.textus"
ThisBuild / version := "0.1.0-SNAPSHOT"
ThisBuild / scalaVersion := "3.3.8"

lazy val root = (project in file("."))
  .settings(
    name := "textus-enterprise-application-integration",
    resolvers += "SimpleModeling.org" at "https://www.simplemodeling.org/repository/maven",
    libraryDependencies ++= Seq(
      "org.goldenport" %% "goldenport-cncf" % "0.5.3-SNAPSHOT",
      "io.circe" %% "circe-core" % "0.14.6",
      "org.scalatest" %% "scalatest" % "3.2.19" % Test,
      "org.scalacheck" %% "scalacheck" % "1.17.1" % Test
    ),
    Compile / unmanagedSources ++= {
      val generated = baseDirectory.value / "target" / "teai" / "phase1" / "d6-generation-r3" / "first" /
        "target" / "scala-3.3.8" / "src_managed" / "main" / "scala"
      val sources = Seq(
        "domain/statemachine/workflow/StateMachineWorkflowAbi.scala",
        "domain/statemachine/workflow/StateMachineWorkflowComponentFactoryBootstrap.scala",
        "domain/statemachine/workflow/DocumentSummaryStateMachineWorkflow1.scala",
        "domain/statemachine/providedapi/StateMachineProvidedApiAbi.scala",
        "domain/statemachine/providedapi/StateMachineProvidedApiComponentFactoryBootstrap.scala",
        "domain/statemachine/providedapi/DocumentSummaryStateMachineProvidedApi1.scala"
      ).map(generated / _)
      sources.foreach { source =>
        require(source.isFile, "D6 prerequisite: generate the actual Cozy entry ABI source: " + source)
      }
      sources
    }
  )
