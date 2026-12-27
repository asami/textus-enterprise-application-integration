# EAI: Configured Extraction and TKL Delivery

status=in-progress
execution_started=true
updated_at=2026-12-27
availability_date=2026-12-11

## Purpose and responsibility

EAI defines reusable extraction sources, extraction conditions and integration destinations. The selected binding reads Gmail mail and delivers originals through TKL Material registration. Knowledge interpretation and Candidate formation belong to Commons.

The [responsibility/formation specification](../../../../Project2026/nict-knowledgehub-commons/docs/spec/knowledge-responsibilities-and-formation-routes.md) governs the shared boundaries.
The [Commons tracking register](../../../../Project2026/nict-knowledgehub-commons/docs/strategy/related-project-tracking.md) coordinates dependencies with Phase 1 RB-01..05 and D1-P01..07.
This is a bounded owner workstream. Existing numbered Phase states, accepted checklists and unrelated work remain unchanged.

The [source/conditions/destination specification](../spec/source-extraction-destination-binding.md) defines the reusable contract and its first Gmail-to-TKL binding.

## Existing contract and implementation boundary

The combined source includes bounded Gmail thread discovery and message selection, exact original-body acquisition, and TKL MaterialDelivery through the private MailExtraction operations. CNCF manages read-only Gmail authorization and the persistent extraction entity. The adapter admits each Lake intent before dispatch and can reconcile an unresolved outcome across stop and restart. [Extraction binding design](../design/commons-extraction-binding.md)

SBT 1.9.7 and Scala 3.3.8 use sbt-cozy `0.1.20-SNAPSHOT` and Cozy `0.3.3-SNAPSHOT` to generate both the MailExtraction component and DocumentSummary entry descriptors from [the component CML](../../src/main/cozy/document-summary.cml). Scala lint also requires sbt-scalafix `0.12.1`, normally published binary and sources artifacts for `org.simplemodeling:scala-lint-rules_2.13:0.1.0-SNAPSHOT`, Config `1.4.3`, and Scalameta `4.9.3`. The meta-build consumes the sources artifact and generates shared helper sources locally under `project/target`; it does not depend on a sibling checkout.

The selected CNCF `org.goldenport:goldenport-cncf_3:0.5.6-SNAPSHOT` dependency must supply the managed Gmail `GoogleGmailRead` API alongside the Workflow/Continuation interfaces. Normal runtime-owned `publishLocal` from producer commit `7ecca90c143ccbccb548d5e62b3b6b34814db02d` completed with exit code zero, and the resulting local JAR contains `GoogleGmailRead`. Native compile, full test, Scala lint and supplemental tests succeeded on integration tree `60cbae31dc47e35375660f61cc9cd0cb4b000861`; the documentation repair and its review follow that validation.

Start from the [native contract or delivery ledger](../phase/phase-2.md). Additional Studio development/new integration remains on hold.
Studio and Heritage Curator direct editing is a lifecycle comparison, not a new application implementation dependency.

## Pre-release work

Table 1 maps deliverables to prerequisites and observable acceptance. Dates are coordination targets, not execution evidence.
CD-COM-01 accepts the combined binding inventory before effects; each owner's first item can be prepared in parallel.

| Task | Target | Dependencies | Deliverable | Acceptance |
| --- | --- | --- | --- | --- |
| CD-EAI-01 | 2026-11-20 | Existing producer contracts; no CD prerequisite | Specify a reusable source/conditions/destination binding and inventory its actual runnable entry, build, typed Operations, adapter and storage prerequisites. | Approve the source-specific condition and destination-specific input/result types, trusted owner mapping and compatibility policy; select Gmail mail to TKL Material as the first binding. At CD-COM-01 identify the build entry, runnable adapter or missing implementation, authoritative timestamp and timezone, message-level eligibility, batch selection cutoff and owner of resume progress. Document actual missing runtime capabilities rather than presenting logical Operation names as implementations. |
| CD-EAI-02 | 2026-11-25 | CD-COM-01 | Implement the bounded extraction runner and selected Gmail source adapter using the generic binding. | Private properties select source, conditions and destination; eligible From/To/Cc and the configured 2026 interval are enforced with finite message/output budgets, private body/thread/source preservation and no mailbox mutation. Verify a mixed-eligibility thread and advance to a second bounded batch in the same finite selection. Preserve original quotes and exclude ineligible sibling bodies. Unsupported or missing required conditions fail before effects. |
| CD-EAI-03 | 2026-11-27 | CD-EAI-02; CD-TKL-02 | Implement the TKL destination adapter and qualify one real Gmail-to-TKL delivery. | TKL confirms durable Material registration with original body/thread correspondence. Delivery status is distinct from approval; header searches and attachment-only fixtures do not pass. Use a bounded two-batch case with TKL to verify distinct eligible messages yield distinct confirmed registrations and same-intent retry returns the original reference. |
| CD-EAI-04 | 2026-12-08 | CD-EAI-03 | Verify bounded batches, stop/restart, duplicates and unknown outcomes on the adopted route. | Stopped work does not start a new extraction/delivery stage; completed and unresolved work is recovered without blind replay or budget reset. Credentials, real properties, native mail IDs and original content remain private. |

## Owner status ledger

Current status is OPEN. The integration candidate includes the reviewed source and synthetic executable specifications from `79a93d627e86c8c6bd61a544864c7ce9f686a088`, together with the Workflow/Continuation source and specifications on `889f362476523cbb2c5152ba20575f3578e19746`.

The pinned main commit records 320 EAI tests. The standalone extraction work recorded 21 controlled checks and one focused follow-up check using the Gmail-capable CNCF producer build at `7ecca90c143ccbccb548d5e62b3b6b34814db02d`. The retained native receipts record successful compile, full test, Scala lint and supplemental tests against integration tree `60cbae31dc47e35375660f61cc9cd0cb4b000861`, based on `889f362476523cbb2c5152ba20575f3578e19746`. The supplemental run covered six suites and 73 tests. Independent review identified documentation discrepancies; review of their repair and the local integration commit remain pending. These receipts precede the documentation repair and are distinct from the historical source evidence.

The live route requires an authorized operator, the bound Gmail account and read-only grant, a persistent CNCF application datastore, and an authorized TKL MaterialDelivery destination configured for mediated upload. Live registration and original readback, connected stop and recovery, and qualification of the Commons consumer are pending. [Connected host requirements](../design/commons-extraction-binding.md#connected-host-requirements)

The following checkboxes are the authoritative task state for this workstream; the Commons register is a dated coordination snapshot.

- [ ] CD-EAI-01
- [ ] CD-EAI-02
- [ ] CD-EAI-03
- [ ] CD-EAI-04

Check an item only after its actual behavior, applicable executable checks, producer/consumer compatibility and independent review pass at the delivered scope.
Record the selected artifact/configuration boundary, validation result and evidence reference beside that item. Reuse valid owner evidence; retain native release gates.
Keep real originals, accounts, addresses, membership, source IDs, credentials, private properties and live logs outside Git. Tracked tests/examples use synthetic data.
Only sanitized summaries and non-sensitive evidence references belong in these documents. Private evidence references are logical locators, not secret URLs or actual source IDs.

## Joined-route acceptance and release boundary

The selected input is the operator's Gmail mail with designated NICT participants in From/To/Cc,
2026-01-01 inclusive to 2027-01-01 exclusive, under private configured timezone and finite budgets.
Credentials are store references in Git-excluded properties. The earlier ten-header inspection is a sample, not a batch limit or Material-ingestion result.
EAI uses TKL registration; Commons extracts/matches/groups knowledge from saved Material and presents Candidates through the common foundation/Workbench.
Human review is on the private operator route. The team Web is read-only and contains only reviewed authorized reference projections.
Originals and operator capabilities do not reach the browser. Native authentication and community Authority are checked at their bound operations.
Formal Information admission, publication selection and BoK adoption are separate; unconnected projections are labeled truthfully.

Targets are working integration by December 4, actual content/access/recovery verification by December 8,
and Commons Phase 1 completion by December 10 for team use on December 11. This plan starts no runtime, ingestion or native Session.
Report missing prerequisites to the owner and the Commons register with their impact; do not substitute a direct Commons-to-Gmail connector.

## After December 11

Additional source adapters, additional typed conditions and destination adapters can reuse the binding. Ongoing synchronization of later arrivals, attachments and other providers are selected separately. A connector for every provider, mobile migration and the full existing EAI Phase 2 are not December release prerequisites.

The [later S1 backlog](../../../../Project2026/nict-knowledgehub-commons/docs/notes/s1-update-integration-backlog.md) retains unadopted update contracts.
Planning and partial integration do not close that backlog or entire related Phases.
