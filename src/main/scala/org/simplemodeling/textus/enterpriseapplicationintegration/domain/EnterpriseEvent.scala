package org.simplemodeling.textus.enterpriseapplicationintegration.domain

import java.time.Instant

/**
 * Immutable enterprise input, independent of its delivery attempts.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
final case class EnterpriseEvent(
  schemaVersion: String,
  sourceIdentity: String,
  eventId: String,
  eventType: EventType,
  occurredAt: Instant,
  payload: FileArrived,
  provenance: VersionedReference
) {
  def key: EventKey = EventKey(sourceIdentity, eventId)
}

object EnterpriseEvent {
  val SCHEMA_VERSION: String = "teai.enterprise-event.v1"
}

enum EventType {
  case FileArrived
}

final case class FileArrived(documentId: String, documentRevision: String)

final case class VersionedReference(identity: String, revision: String)

final case class DeliveryAttempt(attemptId: String, receivedAt: Instant)

final case class EventKey(sourceIdentity: String, eventId: String)
