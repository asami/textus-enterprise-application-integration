package org.simplemodeling.textus.enterpriseapplicationintegration.domain

/**
 * The complete declared integration mapping, retained verbatim on selection.
 *
 * @since Oct.  2, 2026
 * @version Oct.  2, 2026
 */
final case class IntegrationBinding(
  bindingId: String,
  bindingVersion: String,
  sourceIdentity: String,
  eventType: EventType,
  inputTypeIdentity: String,
  componentIdentity: String,
  startOperation: String,
  workflowIdentity: String,
  workflowRevision: String,
  inputMappingRevision: String,
  deterministicEndpoint: String,
  delegationEndpoint: String,
  resultTypeIdentity: String,
  resultContractRevision: String
)
