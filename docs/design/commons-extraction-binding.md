# Commons mail extraction binding

The first source slice loads a private properties file into a typed extraction
binding. Its source is Gmail, its conditions select eligible message metadata,
and its destination is a logical Knowledge Lake Material scope. The example
contains synthetic references. The actual file belongs outside Git.

The private properties reader is an explicit host configuration provider. Its
filesystem access is limited to the configured external file; it does not serve
as an application data store. The factory captures the checkout root at host
construction so file admission does not inspect process properties per action.
Retry admission uses the current CNCF execution clock by default. An explicitly
injected clock remains available to controlled provider fixtures. The production
bundle uses explicit ServiceLoader selection to retain operator admission and
optimistic checkpoint persistence rather than selecting a generated bare factory.

The source checks Gmail's `internalDate` in the configured timezone's 2026
interval and before the retained selection cutoff. The binding separately requires
`limits.retryCutoffExclusive`, an offset timestamp later than the selection cutoff.
At that deadline, new selections and advances that could start source or Lake
effects are refused. An already pending Lake intent can still be reconciled.
The configured deadline is part of the retained binding fingerprint. The provider adapter must
parse only the top-level From, To and Cc headers into mailbox addresses.
Selection uses exact configured domains or full addresses and takes place
before original content is retrieved. Thread coverage is partial when the
provider has an incomplete inventory or when a sibling is outside the
selection. [Gmail Message resource](https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages)

## Reading the selected original

The Gmail client lists message IDs in bounded pages and retrieves thread
metadata before reading an original. It matches the eligible message and
thread IDs, timestamp, and parsed recipient headers against the selected
metadata before accepting the full-message response. The default component
constructs CNCF `GoogleGmailRead` programs in the current Action's `ExecUowM`.
These programs expose only bounded message-list, thread-metadata and
message-original reads. CNCF owns grant custody and the read-only Gmail
transport. EAI receives the JSON result without projecting credentials or
running another UnitOfWork interpreter.
The cumulative original-byte budget is tracked across messages. Each read
uses the lower of the remaining budget and the largest original that fits
in a single transport response after encoding and metadata overhead.
The operator receives a permission denial for a rejected Gmail grant, a
state conflict for changed eligibility or an original that exceeds the
admitted capacity, and service unavailability for a temporary upstream
failure. These responses do not include mailbox references or source data.

The client retains eligible inline plain-text and HTML MIME parts as separate
byte resources. It preserves quotations and line endings and excludes
attachment parts. An external text body that exceeds this inline acquisition
route is reported explicitly. EAI retains a declared body-part charset in
the contribution's private provenance, keyed by logical resource ID. It
keeps the original octets and the parameter-free media type expected by TKL.
A missing or ambiguous MIME declaration leaves that resource's charset
unspecified. A previously retained contribution without this metadata keeps
its original layout when replaying the same bytes. [Gmail message retrieval](https://developers.google.com/workspace/gmail/api/reference/rest/v1/users.messages/get)

The EAI adapter prepares the existing `textus.material-contribution/1` input
with original byte lengths and SHA-256 digests. Its request ID stays stable
for the retained selection, message, binding and destination. It carries
message and thread correspondence without embedding participant headers in
the contribution. The Lake runtime owns registration and storage.

## Material delivery and recovery

The delivery client invokes the existing Knowledge Lake Operations through
the owning CNCF Action context. It checks the authenticated Lake destination,
the mediated transfer method and the resource limit before preparation.
It supplies binary original bytes and checks returned resource identities,
lengths and digests before use. Only a confirmed registered Material reference
can be used for authorized byte-for-byte original readback.

## Retained extraction progress

The EAI progress entity pins the operator, selected message identities,
configuration fingerprint, batch position and original-byte budget. The
configuration fingerprint lets the operator detect a changed account,
conditions, cutoff, or destination while keeping the private settings out
of the record. A new batch starts only after the previous batch has used
its admitted message slots and has no unresolved item. Charging a slot
precedes reading its original. Charging bytes and retaining the immutable
Lake contribution precede any Lake write.

The CNCF action admits one exact Lake intent using the current optimistic
Entity revision and persists it before dispatch. A stopped operator or
stale writer cannot reserve a new intent. When an intent is already
pending, the action inspects the same Lake request using its stored
expectation. It can record an authoritative result while stopped, without
reading Gmail again. An unavailable or inconclusive response keeps the
intent pending. If TKL confirms the caller's exact preparation request
has no delivery, an active selection can clear that pending preparation.
A later advance may admit the same request and contribution under the
ordinary limits. TKL claims preparation by that exact caller and request.
For a retained upload or finalization, EAI first resolves that same caller's
delivery and matches its opaque delivery reference. It clears the pending
intent only if that committed snapshot requires no operator action and the
ordinary TKL stage selection identifies exactly the same command. TKL
records a revision-checked checkpoint before any physical write and projects
an unresolved checkpoint as requiring reconciliation. A later EAI advance
rechecks the current binding, retry deadline and destination. An upload also
rechecks the exact original against the retained contribution. A stopped
selection keeps its pending intent. Missing, unreadable, inconsistent or
reconciliation-required delivery state cannot release an upload or finalization.
The progress entity stores contribution metadata and
registration references. The binary body remains private and outside this
record.

Local executable specifications use controlled Gmail and Lake responses to
exercise provider response shape, byte preservation, partial threads, refusal
of new writes after stop, lost finalization responses and original readback.
The component specifications check default-factory registration and optimistic
entity metadata; their behavioral case injects a Gmail client. The managed
route compiles against CNCF `GoogleGmailRead`. Connected managed authorization
and delivery qualification remain open.

## Private operator entry

The generated EAI component exposes private MailExtraction operations.
`findEligibleThreads` lists one Gmail results page and checks each distinct
thread's metadata against the configured interval and participant conditions.
It returns only matching thread IDs and the provider continuation token.
The page size is bounded by the configured messages-per-batch limit and an
absolute maximum of 100. Opening a selection separately rechecks the thread
and retains the eligible message IDs. Discovery retrieves no original bodies.
`openThreadSelection` captures eligible messages from one selected thread,
up to the configured total. `getProgress` reports the revision, budget and
confirmed Material references. `advance` performs one retained stage.
`setStopped` records the operator's stop or resume decision against the
current revision. Existing selections retain their original membership.
The assembled component enables optimistic revisions on the generated
progress Entity.

Trusted host configuration supplies `extraction.operator.subject` and
`extraction.properties.path`. The selected properties file is outside Git.
Only the configured native operator can invoke these actions. The default
service-loaded factory uses CNCF managed OAuth. Its component implements
`OAuthConnectionRuntime`, and its factory declares the exact
`OAuthConnectionRuntime.configurationKey` object for
`oauth.connection.configuration`. CNCF resolves that opaque private
configuration reference during component initialization.

The default route also requires the optional trusted native parameter
`extraction.gmail.accountRef` to equal the binding's `source.accountRef`.
An absent or mismatched pin denies acquisition before any Gmail read. The
binding's `source.credentialRef` is passed unchanged as the native connection
ID; it is an opaque identifier, not a token or a secret-file reference. CNCF
enforces the configured component, instance, authenticated operator, mailbox
and Gmail read-only scope for the connection before external calls. Native
failures retain their CNCF `Consequence`; EAI applies its existing source
error mapping to local decoding and selection failures.

A trusted host can still construct `ComponentFactory(gmailProvider)` or
`ComponentFactory(gmailProvider, clock)` with an account-bound Gmail client
resolver supplied by the credential owner. These explicit injected adapters
retain the synchronous bounded URI transport. Both routes share the same
typed acquisition pipeline and response decoders. The default route uses
only the closed native operations. Pending Lake reconciliation uses retained
expectations and can proceed without acquiring Gmail credentials.

The operator runtime requires a persistent CNCF application datastore for
progress. Standalone development can set the EAI application datastore
policy to `local-only` with a private local-data root. A deployment that
supplies an external application datastore can select `external-required`.

## Connected host requirements

The Lake call inherits the EAI operator's native execution context. TKL
MaterialDelivery requires provider authentication and the configured allowed
subject. When participant policy is enabled, it also requires the configured
provider and a user access session established by a bearer header. Bind the
same admitted subject at both components. Configure the selected Lake
destination for mediated upload. EAI checks the destination identifier,
`tklMultipart` transfer, SHA-256 and a positive original resource limit
before requesting Gmail data. The check honors the current Lake binding
again before original capture or replay. A pending Lake intent uses its
retained state for observation.

The managed Gmail connection reuses CNCF private grant custody and exposes
only the authorized Gmail read effect. The private connection configuration
must select the same account as the EAI account pin and use Gmail read-only
authorization. The binding must select that connection's exact ID. Destination
admission and the retry deadline precede Gmail acquisition; original capture
and upload replay revalidate source eligibility and exact original bytes.
The composition must demonstrate that an operator, connection or scope
mismatch fails before provider calls. A mailbox mismatch allows only the
authenticated profile read used to check the account.

Connected registration requires the live read grant, the actual TKL destination
and an attributable original readback through the TKL Material operation. The
[extraction contract](../spec/source-extraction-destination-binding.md) governs
the retained acceptance evidence.
