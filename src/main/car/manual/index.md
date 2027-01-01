# Enterprise Application Integration reference

This CAR provides private operator Gmail acquisition and controlled delivery of
original resources to Knowledge Lake. It does not approve Information or expose
credentials to clients. Runtime compatibility is CNCF 1.0.0 on Java 17 or newer;
the build uses Scala 3.9.0 and Cozy 1.0.1.

## Configuration and authority

Configure the component's `extraction.operator.subject`, `extraction.properties.path`,
`extraction.gmail.accountRef` and native OAuth connection parameters before use.
The properties file is private and outside the checkout. See the
[binding contract](https://github.com/asami/textus-enterprise-application-integration/blob/main/docs/design/commons-extraction-binding.md) and
[configuration template](https://github.com/asami/textus-enterprise-application-integration/blob/main/config/eai-extraction.properties.example)
for the exact fields. Do not put tokens or actual mail content in source control.
The configured Gmail account must match the binding. Only the authenticated
configured operator may invoke extraction; source filters confer no authority.

## MailExtraction service

`findEligibleThreads` performs one bounded discovery page. `openThreadSelection`
retains a selected thread. `advance` acquires the next permitted batch
and reconciles Knowledge Lake registrations. `getProgress` reads the
selection's current state; `setStopped` updates its stop state using
the expected revision. Consult generated operation help for typed input and
output schemas. Acquisition uses Gmail read-only access and native CNCF HTTP
execution; it does not label, delete, send or mark mail read.

Failures retain structured CNCF consequences. Invalid configuration, account or
operator mismatch, stale revisions, unavailable providers and indeterminate
registration outcomes do not permit a new delivery intent or budget reset.
Resolve pending Knowledge Lake outcomes before continuing. Job completion does
not imply a completed Workflow business result.

## Limits and navigation

The release covers the implemented bounded private extraction route and
controlled specifications. Real provider and connected Material acceptance
remain governed by the [owner plan](https://github.com/asami/textus-enterprise-application-integration/blob/main/docs/phase/commons-delivery-plan.md).
This archive does not establish production mail delivery, distributed
exactly-once recovery or the separate Phase 1 Workflow acceptance.

Use the [user guide](user-guide.md) for initial setup. CNCF provides generated
component help and platform `/openapi.json` and `/mcp` discovery; availability
depends on the host's routing and authorization configuration.
