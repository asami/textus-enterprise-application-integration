package org.simplemodeling.textus.enterpriseapplicationintegration.domain

/**
 * Typed input validation against independently supplied configuration.
 * Configuration and validation do not establish caller authority.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
opaque type ValidatedEvent = EnterpriseEvent

object ValidatedEvent {
  def validate(
    event: EnterpriseEvent,
    scope: ConfiguredEventScope
  ): Either[EventRejection, ValidatedEvent] = {
    val document = VersionedReference(event.payload.documentId, event.payload.documentRevision)
    if (scope.sourceIdentity.isEmpty)
      Left(EventRejection.InvalidConfiguration("sourceIdentity"))
    else if (scope.document.identity.isEmpty)
      Left(EventRejection.InvalidConfiguration("document.identity"))
    else if (scope.document.revision.isEmpty)
      Left(EventRejection.InvalidConfiguration("document.revision"))
    else if (event.schemaVersion != EnterpriseEvent.SCHEMA_VERSION)
      Left(EventRejection.UnsupportedSchemaVersion(event.schemaVersion))
    else if (event.sourceIdentity.isEmpty)
      Left(EventRejection.EmptySourceIdentity)
    else if (event.sourceIdentity != scope.sourceIdentity)
      Left(EventRejection.UnconfiguredSource(event.sourceIdentity, scope.sourceIdentity))
    else if (event.eventId.isEmpty)
      Left(EventRejection.EmptyEventId)
    else if (document != scope.document)
      Left(EventRejection.DocumentOutsideScope(document, scope.document))
    else if (event.provenance.identity.isEmpty)
      Left(EventRejection.InvalidProvenanceReference("identity"))
    else if (event.provenance.revision.isEmpty)
      Left(EventRejection.InvalidProvenanceReference("revision"))
    else
      Right(event)
  }

  extension (validatedEvent: ValidatedEvent) {
    def event: EnterpriseEvent = validatedEvent
    def key: EventKey = validatedEvent.key
    def inputTypeIdentity: String = "teai.file-arrived.v1"
  }
}

final case class ConfiguredEventScope(
  sourceIdentity: String,
  document: VersionedReference
)

enum EventRejection {
  case InvalidConfiguration(fieldName: String)
  case UnsupportedSchemaVersion(actual: String)
  case EmptySourceIdentity
  case UnconfiguredSource(actual: String, expected: String)
  case EmptyEventId
  case DocumentOutsideScope(actual: VersionedReference, expected: VersionedReference)
  case InvalidProvenanceReference(fieldName: String)
}
