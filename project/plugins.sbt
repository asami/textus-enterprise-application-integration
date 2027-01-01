resolvers ++= Seq(Resolver.defaultLocal,
  "SimpleModeling.org" at "https://www.simplemodeling.org/repository/maven")
addSbtPlugin("org.goldenport" % "sbt-cozy" % "1.0.0")

addSbtPlugin("ch.epfl.scala" % "sbt-scalafix" % "0.12.1")
libraryDependencies += "com.typesafe" % "config" % "1.4.10"

// Compile only the published host helpers needed by this build.
libraryDependencies += ("org.simplemodeling" % "scala-lint-rules_2.13" % "0.1.0" classifier "sources").intransitive()
// The published 0.1.0 host sources use the Scalameta 4.9 API (Token.LFLF and internal.semanticdb).
libraryDependencies += "org.scalameta" %% "scalameta" % "4.9.3"

Compile / sourceGenerators += Def.task {
  val allowed = Seq("ScalaLintInput.scala", "ScalaLintDelta.scala", "ScalaLintAdmission.scala", "ScalaLintSemanticdb.scala")
  val artifacts = update.value.configurations.flatMap(_.modules).filter { report =>
    report.module.organization == "org.simplemodeling" && report.module.name == "scala-lint-rules_2.13" &&
      report.module.revision == "0.1.0"
  }.flatMap(_.artifacts.collect { case (artifact, file) if artifact.classifier.contains("sources") => file }).distinct
  require(artifacts.size == 1, "Expected exactly one resolved scala-lint-rules sources artifact")
  val archive = new java.util.zip.ZipFile(artifacts.head)
  try {
    import scala.collection.JavaConverters._
    val entries = archive.entries().asScala.toVector
    val destination = (Compile / sourceManaged).value / "scala-lint-helpers"
    allowed.map { name =>
      val matches = entries.filter(entry => entry.getName == name && !entry.isDirectory)
      require(matches.size == 1, "Expected exactly one published lint helper: " + name)
      val out = destination / name
      IO.createDirectory(destination)
      val input = archive.getInputStream(matches.head)
      try java.nio.file.Files.copy(input, out.toPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
      finally input.close()
      out
    }
  } finally archive.close()
}.taskValue
