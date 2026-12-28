# Private Gmail extraction user guide

Use this component to acquire a bounded selection of eligible Gmail originals
and register them through the admitted Knowledge Lake delivery contract.

## Prerequisites

Use a compatible CNCF host, an admitted private Gmail read-only connection and
a Knowledge Lake destination binding. An operator must configure the trusted
component parameters listed in the [reference](index.md). Fill the repository's
properties template into a private file outside the checkout, with explicit
participant filters, timezone, cutoff and finite message/byte limits. Never
include credentials in that file or in requests.

## First extraction

1. Authenticate as the configured operator and use generated MailExtraction
   help to inspect the current typed request schemas.
2. Call `findEligibleThreads` with bounded page size; use its page token only
   with the same admitted binding.
3. Call `openThreadSelection` with the selection identity and thread identity.
   Retain the submitted selection identity and the returned revision.
4. Call `advance` for that selection and expected revision. Read `getProgress` and retain
   authoritative Material references. Continue within the persisted budgets.
5. Use `setStopped` with the expected revision to change the stop
   flag. Already started work remains subject to reconciliation.

## Troubleshooting

For permission rejection, verify the configured operator, account pin and native
OAuth connection scope. For configuration rejection, check required template
keys, private file placement, filters, dates and positive finite limits. For a
stale revision, read status before retrying the intended update. For pending
Knowledge Lake registration, reconcile the existing intent; do not create a
replacement selection merely because a response was lost.

The [source/destination contract](https://github.com/asami/textus-enterprise-application-integration/blob/main/docs/spec/source-extraction-destination-binding.md)
defines retry and ownership behavior. A successful synthetic test is not real
mailbox or destination acceptance; arrange connected qualification under the
owner plan before production use.
