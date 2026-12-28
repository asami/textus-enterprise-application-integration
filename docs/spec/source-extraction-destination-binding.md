# Source, Extraction Conditions and Integration Destination

Updated: 2026-12-28. status=draft. The private MailExtraction binding is implemented in the integrated baseline. The [owner delivery plan](../phase/commons-delivery-plan.md#owner-status-ledger) records completed integration, validation and GitHub synchronization, and the remaining connected acceptance.
Owner: Textus Enterprise Application Integration.

## Purpose and scope

EAI defines a reusable extraction binding with three parts: an extraction source, extraction conditions and an integration destination.
A source adapter reads eligible external content; a destination adapter hands that content to a selected application contract.
The first selected binding extracts Gmail mail and delivers it through TKL Material registration.
Extraction here means source acquisition and selection. Commons owns knowledge extraction, matching, grouping and Candidate proposals.

This contract specializes existing [integration boundaries](../design/minimum-teai-integration-boundaries.md) and
[Phase 2 delivery responsibilities](../phase/phase-2.md). It creates no second Job/Workflow engine.
The [owner delivery plan](../phase/commons-delivery-plan.md) records implementation and acceptance. The [binding design](../design/commons-extraction-binding.md) describes the generated MailExtraction Operations and their native host configuration.

## Binding model

Table 1 identifies the configuration and authority required for a bounded extraction.
Use typed common fields plus typed source/destination-specific options. Validate provider capabilities before execution; do not use unvalidated free-form strings or opaque JSON to hide required semantics.

| Part | Required meaning | First binding |
| --- | --- | --- |
| Binding identity/version | Explicit selected configuration and compatibility version retained for retries | Operator-selected mail-to-Material binding; changes do not retarget an unresolved delivery |
| Extraction source | Registered source kind, logical account reference and adapter capability | Gmail mail; account/credential-store references are private |
| Extraction conditions | Source-supported predicates and bounded selection, with explicit timezone and limits | Actual From/To/Cc participant match, half-open 2026 time interval, finite message/output limits |
| Integration destination | Registered destination kind, authorized logical scope and typed destination mapping | TKL Material registration; owner/source/original/resource/provenance inputs follow TKL contracts |
| Execution context | Caller/owner authorization, policy version, stop state, stage bounds and correlation | Reuse CNCF native execution plus the bound EAI/TKL intent/result lookup |

Properties select the binding and its supported source/conditions/destination values; real values stay outside Git.
Use existing credential stores. Destination configuration selects an admitted adapter and logical operation, not arbitrary commands or credential-bearing URLs.
A trusted configuration maps account/source to authorized destination scope. Sender text or matching an address filter does not establish resource ownership.

## Gmail conditions and TKL handoff

The Gmail adapter reads the operator's selected account without sending, deleting, labeling or marking messages read.
Match the configured NICT participant set against actual From/To/Cc headers, not quoted text or display-name guesses.
Use 2026-01-01 inclusive to 2027-01-01 exclusive with the private configured timezone.
Use the Gmail message's `internalDate` to validate the configured interval and the retained selection cutoff after the provider search.
The previously inspected ten headers are a sample, not an agreed retrieval limit.

Retrieve original body/resources and actual message/thread/source correspondence within the configured budgets.
Keep plain/HTML normalization, signature/quote removal and statement segmentation as explicit derived work without replacing the source original.
Preserve eligible inline plain-text and HTML MIME bodies as separate byte resources. Retain message and thread correspondence and mark thread coverage partial when a sibling is outside the selection or the inventory is incomplete.
Do not invent source versions or statement spans. Private native source IDs are translated only through the bound provenance contract.

EAI hands the original and source evidence to the TKL destination adapter; TKL confirms logical registration and durable original/resource availability.
A message can support multiple later Candidates, and multiple Materials can support one Candidate. Neither EAI nor TKL approves knowledge.
A successful mailbox search, extraction or transfer is distinct from TKL registration; only the latter's authoritative result identifies a registered Material.
Keep per-item results when a bounded batch is partial.

Evaluate eligibility per message even when Gmail returns a thread. For a thread containing an eligible message and an out-of-period or unmatched reply, register only eligible originals and retain their thread correspondence with partial coverage. Preserve quotations within an eligible original verbatim. Quoted headers do not qualify another message, and an excluded reply body must not enter Material or serve as independent extraction evidence.

For the December edition, bind a finite selection at the agreed cutoff and process it in bounded batches. With two eligible messages and a per-run limit of one, confirm the first registration, resume and confirm the other. Recollecting either delivery returns its original Material reference. Resolve an unknown registration outcome before marking that item processed. Synchronizing later arrivals is a post-release selection.

## Stop, limits and recovery

Validate required filters, destination authorization, supported adapter capability and finite limits before source effects or destination writes.
Honor the current stop policy before each admitted source/destination stage; started work is reported in flight and reconciled.
Retain binding version, source/destination correspondence, limits and unresolved outcomes in native durable owner state.
The private persisted checkpoint uses the standard semantic JSON datatype
for the application's versioned serialized representation. Decode it through
the existing extraction codec and validate its owner/selection identity before
resuming; selecting a storage datatype does not relax those checks or grant
provider authority. Existing raw JSON checkpoint columns remain readable and
are written without an extra wrapper. Public identifier, cursor, reference and
outcome-payload fields use nonempty nominal string datatypes; their external
wire values remain strings and their application validation remains mandatory.
Use the agreed delivery/registration intent and owner lookup to distinguish same-intent retry, changed input and deliberate new extraction.
After a timeout or crash, query authoritative state before any repeat effect. Restart does not reset consumed limits or convert unknown results to success.
Destination failure never grants publication authority; unsupported required conditions fail explicitly rather than widening selection.
Generic runner mechanics remain reusable; Gmail predicates and TKL DTO mapping stay in their respective adapters. A second live provider/destination is not an initial acceptance prerequisite.

## Acceptance mapping

Table 2 links the contract to owner tasks and Commons acceptance. Reusable tests use synthetic data; actual connected mail evidence stays private.

| Check | Required result | Delivery task |
| --- | --- | --- |
| Configuration | Changing supported source conditions/destination configuration uses the common binding runner; invalid kinds, missing required fields and unsupported predicates reject before effects | CD-EAI-01/02 |
| Selection | Boundary dates, From/To/Cc, quoted addresses, incomplete threads and finite limits yield the specified eligible set | CD-EAI-02 |
| Delivery | One actual eligible Gmail body/thread is registered/read as durable TKL Material with attributable original evidence; search or attachment-only fixtures are insufficient | CD-EAI-03; CD-TKL-02/03; KR-AC01/04 |
| Recovery | Stop, repeated delivery, partial batch and lost response retain the same binding/intent/Material correspondence without duplicate registration or budget reset | CD-EAI-04; CD-TKL-04; KR-AC06 |
| Separation | Acquisition never creates approved Information; credentials, original content and actual source IDs remain outside Git and team Web assets | CD-EAI-03/04; KR-AC05/08 |

KR-AC definitions and shared responsibilities are in the
[Commons specification](../../../../Project2026/nict-knowledgehub-commons/docs/spec/knowledge-responsibilities-and-formation-routes.md).
