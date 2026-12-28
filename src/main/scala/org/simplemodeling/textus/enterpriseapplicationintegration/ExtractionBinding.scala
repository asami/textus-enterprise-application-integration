package org.simplemodeling.textus.enterpriseapplicationintegration

import java.time.{Instant, ZoneId}

/**
  * @since   Nov. 27, 2026
  * @version Nov. 27, 2026
  */
final case class ExtractionBinding[Source, Conditions, Destination](
  identity: String,
  revision: Long,
  source: Source,
  conditions: Conditions,
  destination: Destination,
  limits: ExtractionLimits,
  retryCutoffExclusive: Instant
) {
  override def toString: String = "ExtractionBinding(<private>)"
}

final case class ExtractionLimits(messagesPerBatch: Int, messagesTotal: Int, outputBytesTotal: Long)

final case class GmailSource(accountRef: String, credentialRef: String) {
  override def toString: String = "GmailSource(<private>)"
}

final case class TklMaterialDestination(scopeRef: String) {
  override def toString: String = "TklMaterialDestination(<private>)"
}

final case class GmailConditions(
  participantDomains: Set[String],
  participantAddresses: Set[String],
  timeZone: ZoneId,
  startInclusive: Instant,
  endExclusive: Instant,
  cutoffExclusive: Instant
) {
  override def toString: String = "GmailConditions(<private>)"
}
