# EAI: Configured Extraction and TKL Delivery

status=in-progress
execution_started=true
updated_at=2026-12-28
availability_date=2026-12-11
owner=textus-enterprise-application-integration
checklist=inline INT-01..05 and CD-EAI-01..04 below

## Purpose and responsibility

EAI defines reusable extraction sources, extraction conditions and integration destinations. The selected binding reads Gmail mail and delivers originals through TKL Material registration. Knowledge interpretation and Candidate formation belong to Commons.

The [responsibility/formation specification](../../../../Project2026/nict-knowledgehub-commons/docs/spec/knowledge-responsibilities-and-formation-routes.md) governs the shared boundaries.
The [Commons tracking register](../../../../Project2026/nict-knowledgehub-commons/docs/strategy/related-project-tracking.md) coordinates dependencies with Phase 1 RB-01..05 and D1-P01..07.
This is a bounded owner workstream. Existing numbered Phase states, accepted checklists and unrelated work remain unchanged.

This document is the canonical progress, remaining-work and next-Task ledger for the existing CD-EAI workstream. The [strategy entry](../strategy/commons-delivery-plan.md) is a reference only.

The [source/conditions/destination specification](../spec/source-extraction-destination-binding.md) defines the reusable contract and its first Gmail-to-TKL binding.

## Contract and selected baseline

The [extraction design](../design/commons-extraction-binding.md) describes the generated MailExtraction Operations, managed authorization and retained delivery behavior. [Build and validation prerequisites](../../README.md#build-and-validation) identify the SBT, Scala, Cozy and shared lint coordinates and the normal artifact-resolution boundary.

The frozen integration baseline is [commit `c444c997`](https://github.com/asami/textus-enterprise-application-integration/commit/c444c997035d81f01c6403a2d98a75202660a6dc). It combines the managed Gmail and MaterialDelivery source from `79a93d627e86c8c6bd61a544864c7ce9f686a088` with the Workflow/Continuation contracts on `889f362476523cbb2c5152ba20575f3578e19746`.

The frozen baseline used CNCF `0.5.6-SNAPSHOT` for the managed Gmail `GoogleGmailRead` API and Workflow/Continuation. The producer supplied the artifact through normal `publishLocal` from commit `7ecca90c143ccbccb548d5e62b3b6b34814db02d`. The final integration tree `dbb0f20709d4d8e19cfe2b4a095c5983f4f374d4` passed native compile, full test, Scala lint FixCheck and supplemental tests, followed by independent review and the integration commit.

The prior Scala 3.3.8 candidate qualification used CNCF `0.5.11-SNAPSHOT` with published Model `0.2.3` and Core `0.4.3`. Local commit `084ab43c46a66bdeabfb58b6bea3f555816dbff0` retains that completed qualification. Published CNCF `0.5.11` and Cozy `0.3.9` subsequently passed clean generation, compile, full test (341 tests in 16 suites), selected Scala lint, focused regression (76 tests in six suites), ordinary CAR loading and independent review. Native local commit `89252395394f61a436d5223cccd08171bc556057` records the qualified source. The [qualification ledger](scala-3.3.8-foundation-qualification.md#stage-3--published-foundation-consumer-qualification) retains the artifact evidence and coverage limits. GitHub convergence is recorded through RepositorySync; publication remains a Mini operation. Connected binding adoption and CD-EAI acceptance remain open through their respective ledgers.

The broader mail-Excel and mobile delivery scope remains in [Phase 2](phase-2.md). Additional Studio development/new integration remains on hold.
Studio and Heritage Curator direct editing is a lifecycle comparison, not a new application implementation dependency.

## Pre-release work

Table 1 maps deliverables to prerequisites and observable acceptance. Dates are coordination targets, not execution evidence.
CD-COM-01 accepts the combined binding inventory before effects; each owner's first item can be prepared in parallel.
The November and December dates below are the original coordination targets. The remaining work and next Task are identified in the owner ledger and next-Task section.

| Task | Target | Dependencies | Deliverable | Acceptance |
| --- | --- | --- | --- | --- |
| CD-EAI-01 | 2026-11-20 | Existing producer contracts; no CD prerequisite | Specify a reusable source/conditions/destination binding and inventory its actual runnable entry, build, typed Operations, adapter and storage prerequisites. | Approve the source-specific condition and destination-specific input/result types, trusted owner mapping and compatibility policy; select Gmail mail to TKL Material as the first binding. At CD-COM-01 identify the build entry, runnable adapter or missing implementation, authoritative timestamp and timezone, message-level eligibility, batch selection cutoff and owner of resume progress. Document actual missing runtime capabilities rather than presenting logical Operation names as implementations. |
| CD-EAI-02 | 2026-11-25 | CD-COM-01 | Implement the bounded extraction runner and selected Gmail source adapter using the generic binding. | Private properties select source, conditions and destination; eligible From/To/Cc and the configured 2026 interval are enforced with finite message/output budgets, private body/thread/source preservation and no mailbox mutation. Verify a mixed-eligibility thread and advance to a second bounded batch in the same finite selection. Preserve original quotes and exclude ineligible sibling bodies. Unsupported or missing required conditions fail before effects. |
| CD-EAI-03 | 2026-11-27 | CD-EAI-02; CD-TKL-02 | Implement the TKL destination adapter and qualify one real Gmail-to-TKL delivery. | TKL confirms durable Material registration with original body/thread correspondence. Delivery status is distinct from approval; header searches and attachment-only fixtures do not pass. Use a bounded two-batch case with TKL to verify distinct eligible messages yield distinct confirmed registrations and same-intent retry returns the original reference. |
| CD-EAI-04 | 2026-12-08 | CD-EAI-03 | Verify bounded batches, stop/restart, duplicates and unknown outcomes on the adopted route. | Stopped work does not start a new extraction/delivery stage; completed and unresolved work is recovered without blind replay or budget reset. Credentials, real properties, native mail IDs and original content remain private. |

## Owner status ledger

The INT checklist covers the completed repository integration scope. CD-EAI-01..04 remain the closure basis for the delivery workstream. `[~]` means partial implementation or evidence exists and acceptance is incomplete.

### Stage 1 — Integrated baseline

Stage Status:
- Current status: DONE
- Owner: EAI
- Update rule: INT-01..05 are the closure basis for the frozen integration baseline; retain their completed states and evidence references. This Stage does not close CD-EAI delivery acceptance.

- [x] INT-01: Integrate the Gmail/MaterialDelivery source and preserve existing Workflow/Continuation behavior in `c444c997`, using genuine native generation and normally resolved artifacts.
- [x] INT-02: Pass native compile, full test, shared Scala lint FixCheck and focused test-only on final tree `dbb0f20709d4d8e19cfe2b4a095c5983f4f374d4`. The focused run completed six suites and 73 tests. The full-test receipt records success separately; 73 is not the full-suite total.
- [x] INT-03: Resolve the independent review's two documentation findings, pass independent re-review with no findings, and complete the actual local integration commit. Corrected GoalTask `e31bea74f951a7b443076d32ea57ab1d` terminated Completed.
- [x] INT-04: Synchronize `c444c997` to GitHub main by explicitly authorized non-force manual Git on 2026-12-28. Local main, origin/main and the fresh GitHub main observation matched that commit; the validated tree was unchanged.
- [x] INT-05: Retain complete Git history and the old worktree's files, including 17 untracked files, in verified backups; remove obsolete worktrees and work branches. At completion the EAI repository had one root worktree, only local main, and a clean tree.

The final-tree receipts supersede the pre-repair validation on tree `60cbae31dc47e35375660f61cc9cd0cb4b000861` for this baseline. The earlier main's 320 tests and the standalone extraction reports are historical evidence, not counts for the integrated run. The retained completion reference is `2026/12/28/textus-enterprise-application-integration/main-consolidation-071041/manual-git-completion.json` under the dated local backup root; detailed checks, review and preservation records remain outside Git. The earlier native RepositorySync retains its historical Indeterminate result for the wrong destination. GitHub convergence was established by the separate authorized manual result.

### Stage 2 — Connected delivery acceptance

Stage Status:
- Current status: IN_PROGRESS
- Owner: EAI
- Update rule: CD-EAI-01..04 and the unchanged acceptance in [Pre-release work](#pre-release-work) and [Joined-route acceptance](#joined-route-acceptance-and-release-boundary) are the closure basis. Complete all four items before declaring this Stage DONE.
- Next task: CD-EAI-01 evidence and binding adoption; proposed, not started.

The [Commons register](../../../../Project2026/nict-knowledgehub-commons/docs/strategy/related-project-tracking.md) reports one connected Gmail original, confirmed registration, byte-for-byte original readback after restart, and a review-eligible Workbench draft. Its [binding record](../../../../Project2026/nict-knowledgehub-commons/docs/design/phase-1-contract-bindings.md#connected-operator-preflight-and-first-original) also describes recovery of the same stopped delivery without another Gmail read or original upload. These are reusable owner-evidence candidates. Their exact private artifact/configuration receipts and compatibility with the frozen EAI baseline still need adoption; this integration did not rerun or qualify those live operations.

The live route requires an authorized operator, the bound Gmail account and read-only grant, persistent CNCF application datastores, and an authorized TKL MaterialDelivery destination configured for mediated upload. [Connected host requirements](../design/commons-extraction-binding.md#connected-host-requirements)

The following CD checkboxes are the authoritative delivery-task state. The Commons register remains a dated coordination snapshot.

- [~] CD-EAI-01: Binding specification, build and runnable Operations are present. Exact selected runtime/artifact inventory, trusted owner mapping and CD-COM-01 owner agreement remain to be adopted.
- [~] CD-EAI-02: Bounded selection and extraction implementation and synthetic specifications are integrated and validated. Adopt applicable owner evidence for the selected configuration, mixed-eligibility thread and second bounded batch.
- [~] CD-EAI-03: TKL destination implementation is integrated. Adopt the historical connected registration/readback evidence where compatible, confirm CD-TKL-02, and close the two-batch and same-intent retry acceptance with independent review.
- [~] CD-EAI-04: Retained stop/restart and unknown-outcome specifications pass locally. Adopt applicable connected recovery evidence and close remaining stop, duplicate, unknown-result and budget-continuity cases on the selected route.

Table 2 maps the remaining acceptance work to its owners and dependencies.

| Remaining work | Owner/task | Completion evidence |
| --- | --- | --- |
| Adopt the exact source/condition/destination binding and frozen artifact selection | EAI CD-EAI-01 with Commons CD-COM-01 and CNCF/TKL owners | Attributable contract inventory and owner agreement; matching actual artifacts, generated entry, timestamp/timezone, cutoffs, finite limits, caller/account/grant and destination bindings |
| Qualify mixed eligibility and two bounded batches | EAI CD-EAI-02/03 with TKL CD-TKL-02 | Retained evidence for eligible originals only, distinct confirmed registrations and same-intent retry returning the original reference; use compatible prior receipts before running missing cases |
| Qualify connected recovery | EAI CD-EAI-04 with TKL recovery owner | Same retained selection/intent across stop and restart, authoritative reconciliation, no duplicate registration or budget reset; identify exactly which cases prior receipts already cover |
| Accept the registered Material through the consumer and team route | Commons, Workbench, Hub and BoK owners | Applicable connected consumer and human-review evidence, plus deployed access/restart acceptance in their existing ledgers; EAI integration does not close those items |

Check an item only after its actual behavior, applicable executable checks, producer/consumer compatibility and independent review pass at the delivered scope.
Record the selected artifact/configuration boundary, validation result and evidence reference beside that item. Reuse valid owner evidence; retain native release gates.
Keep real originals, accounts, addresses, membership, source IDs, credentials, private properties and live logs outside Git. Tracked tests/examples use synthetic data.
Only sanitized summaries and non-sensitive evidence references belong in these documents. Private evidence references are logical locators, not secret URLs or actual source IDs.

### Next Task: CD-EAI-01 evidence and binding adoption

The next bounded Task is to reconcile the existing Commons evidence with the frozen EAI baseline and prepare the owner acceptance decision. It is proposed and has not started. This establishes which qualification remains necessary before another live run. It progresses CD-EAI-01 and attributes evidence relevant to CD-EAI-02..04.

Inputs are EAI `c444c997`, the CNCF `0.5.6-SNAPSHOT` producer/resolution evidence, the retained Commons producer handoff and connected receipts, the selected TKL artifact, and the CD-COM-01 binding inventory. Exact account, grant, destination and original references stay in private owner records.

The Task produces a sanitized acceptance matrix for CD-EAI-01..04. For each applicable prior receipt it identifies the candidate/artifacts/configuration and accepted scope, or records the precise compatibility or evidence gap. It confirms the agreed owner mapping, `internalDate`/timezone, participant predicates, selection/retry cutoffs, finite budgets and resume owner against the selected runnable Operations. Missing private evidence or owner agreement produces an explicit readiness blocker rather than inferred acceptance.

Completion requires an independently reviewed readiness decision and the resulting CD ledger updates or named blockers. A blocked readiness decision records the missing prerequisite and leaves the affected CD item incomplete; it does not satisfy that item's original acceptance. This Task performs evidence/configuration inspection and owner coordination; any uncovered implementation repair or live qualification is a separately bounded follow-up. It does not initiate Gmail reads, ingestion, grant changes or deployment.

After adoption, proceed to the uncovered CD-EAI-02/03 selection/delivery cases, then the uncovered CD-EAI-04 recovery cases. Reuse valid checks and connected receipts at their actual scope. Continue the existing Commons consumer acceptance separately; the broader mail-Excel, mobile/Drive and EAI Phase 2 checklist remains open in its own plan.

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
