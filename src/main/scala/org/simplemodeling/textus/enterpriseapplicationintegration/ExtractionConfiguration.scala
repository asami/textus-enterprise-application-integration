package org.simplemodeling.textus.enterpriseapplicationintegration

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path} // cncf-car-lint: ignore - Explicit host configuration file provider; not component data persistence.
import java.time.{LocalDate, OffsetDateTime, ZoneId}
import java.util.{Locale, Properties}
import scala.jdk.CollectionConverters.*
import scala.util.{Try, Using}

/**
  * @since   Nov. 27, 2026
  * @version Dec. 29, 2026
  */
object ExtractionConfiguration {
  type GmailToLake = ExtractionBinding[GmailSource, GmailConditions, TklMaterialDestination]

  enum Error {
    case InvalidProperties
  }

  private val _keys = Set(
    "binding.id", "binding.revision", "source.kind", "source.accountRef", "source.credentialRef",
    "gmail.participantDomains", "gmail.participantAddresses", "gmail.period.start",
    "gmail.period.endExclusive", "gmail.period.timeZone", "gmail.selection.cutoffExclusive",
    "limits.messagesPerBatch", "limits.messagesTotal", "limits.outputBytesTotal", "limits.retryCutoffExclusive",
    "destination.kind", "destination.scopeRef"
  )

  private val _domain = """[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?(?:\.[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?)+""".r

  def load(path: Path, checkout: Path): Either[Error, GmailToLake] = {
    Try {
    require(path.isAbsolute)
    val file = path.toRealPath()
    require(Files.isRegularFile(file) && !file.startsWith(checkout.toRealPath()))
    val properties = new Properties {
      override def put(key: AnyRef, value: AnyRef): AnyRef = {
        require(!containsKey(key))
        super.put(key, value)
      }
    }
    Using.resource(Files.newBufferedReader(file, StandardCharsets.UTF_8))(properties.load) // cncf-car-lint: ignore - Read only the admitted private host configuration file.
    val builder = Map.newBuilder[String, String]
    properties.stringPropertyNames().asScala.iterator.foreach { key =>
      builder += key -> properties.getProperty(key).trim
    }
    val values: Map[String, String] = builder.result()
    _read(values)
    }.toEither.left.map(_ => Error.InvalidProperties)
  }

  private def _read(values: Map[String, String]): GmailToLake = {
    require(values.keySet == _keys)
    require(values("source.kind") == "gmail" && values("destination.kind") == "tkl-material")
    val revision = values("binding.revision").toLong
    val zone = ZoneId.of(values("gmail.period.timeZone"))
    val start = LocalDate.parse(values("gmail.period.start"))
    val end = LocalDate.parse(values("gmail.period.endExclusive"))
    require(start == LocalDate.of(2026, 1, 1) && end == LocalDate.of(2027, 1, 1))
    val lower = start.atStartOfDay(zone).toInstant
    val upper = end.atStartOfDay(zone).toInstant
    val cutoff = OffsetDateTime.parse(values("gmail.selection.cutoffExclusive")).toInstant
    require(cutoff.isAfter(lower) && !cutoff.isAfter(upper))
    val retrycutoff = OffsetDateTime.parse(values("limits.retryCutoffExclusive")).toInstant
    require(retrycutoff.isAfter(cutoff))

    val domains = _filters(values("gmail.participantDomains"))
    val addresses = _filters(values("gmail.participantAddresses"))
    require(domains.nonEmpty || addresses.nonEmpty)
    require(domains.forall(_domain.matches))
    require(addresses.forall(value => value.matches("""[^@\s<>,:;"]+@[^@\s<>,:;"]+""") &&
      _domain.matches(value.substring(value.indexOf('@') + 1))))
    val perbatch = values("limits.messagesPerBatch").toInt
    val total = values("limits.messagesTotal").toInt
    val bytes = values("limits.outputBytesTotal").toLong
    require(revision > 0 && perbatch > 0 && total >= perbatch && bytes > 0)
    ExtractionBinding(
      _reference(values("binding.id")),
      revision,
      GmailSource(_reference(values("source.accountRef")), _reference(values("source.credentialRef"))),
      GmailConditions(domains, addresses, zone, lower, upper, cutoff),
      TklMaterialDestination(_reference(values("destination.scopeRef"))),
      ExtractionLimits(perbatch, total, bytes),
      retrycutoff
    )
  }

  private def _filters(value: String): Set[String] = {
    if (value.isEmpty) Set.empty
    else value.split(",", -1).iterator.map(_.trim.toLowerCase(Locale.ROOT)).toSet
  }

  private def _reference(value: String): String = {
    require(value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}"))
    value
  }
}
