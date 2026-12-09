# Billing purchase foundation (D.1)

## Implemented boundary

`DurablePurchaseRepository` stores purchase observations, verification outcomes, ownership decisions,
conflicts, reconciliation progress, and acknowledgement recovery in one versioned JSON record. It is
not connected to Premium UI, lesson progress, advertising, `AppContainer`, or the production
entitlement source. No BillingClient query or acknowledgement call is started by D.1.

Android stores the record under `Context.noBackupFilesDir` using `AtomicFile`; this avoids Android
cloud backup and device transfer for this record. Repository read-modify-write transactions are
serialized process-wide by storage key. Disk I/O uses `Dispatchers.IO`. This does not coordinate
other Android processes or make the record transactional with Google Play.

## Schema and storage recovery

The schema remains version 1 with additive optional fields for exact reconciliation operations,
evidence revisions, signed-payload history, and acknowledgement attempts. Records written by the
earlier D.1 contract are migrated in memory. Its `REVOKED` state was used both for query absence and
explicit revocation, so migration preserves that evidence as `UNCERTAIN` and requires a new
successful reconciliation. Reads do not delete or rewrite the old record merely to migrate it.
Unsupported versions, invalid JSON, invalid semantic combinations, and storage failures remain
blocked; they are never treated as empty purchase history.

`AtomicFile.finishWrite` is followed by a bounded read-back comparison. This checks the visible
record after replacement; it does not prove physical media durability or protect against device
failure. A failed read or write marks the path for recovery. A later successful read clears that
temporary write gate, while the repository still validates the record before any read-modify-write.
Corrupt records and orphaned AtomicFile artifacts remain errors and are not silently replaced.

Records are capped at 2 MiB. The adapter throws an explicit capacity failure and does not truncate,
evict evidence, or replace the existing record. If a record exceeds the limit, the current foundation
cannot read or repair it; a later D.3 recovery/compaction path must preserve evidence and reconcile
against an authoritative purchase enumeration before making storage usable again.

## Evidence and verification

SDK observations retain exact token, product IDs, purchase time, state, original signed payload, and
signature. Token, product list, and purchase time define the immutable identity used for payload
evolution. An eligible changed Purchased observation is verified before replacement. A valid
Purchased replacement preserves the former payload/signature, requires fresh ownership
reconciliation, and does not reset acknowledgement recovery. Invalid replacements preserve the original evidence and conflicting observation. Temporary
inconclusive verification or clock uncertainty preserves the exact candidate in unverifiedObservations
without classifying it as a permanent contradiction. A stale Pending observation is recorded
separately and cannot downgrade Purchased evidence.

The repository does not assume that Google Play acknowledgement changes any particular signed
payload field. The available SDK integration must provide the original payload and signature as
returned by the purchase record; D.2 must confirm that contract and preserve the raw SDK evidence
without reconstruction. Until then, acceptance of a changed signed payload means only that the local
verifier accepted it and its immutable identity matched; it does not establish why Google Play issued
that variant.

The Android verifier checks the exact UTF-8 payload bytes with `SHA1withRSA`, validates the key and
signature encoding, then checks package, canonical product, token, purchase timestamp, and Purchased
state in the authenticated JSON. Missing or malformed key configuration is `INCONCLUSIVE`; malformed
signature data or a signature mismatch is `INVALID`; unavailable cryptographic infrastructure is
`INCONCLUSIVE`. Production key configuration is not supplied in D.1. Local verification authenticates
payload bytes, not current account ownership, refund status, or current Play state.

## Reconciliation lifecycle

An authorized caller is responsible for starting a reconciliation only around a successful owned
purchase enumeration. The repository has no SDK query of its own. The operation has a persisted
monotonic ID and evidence revision:

| State | Meaning |
| --- | --- |
| `REQUIRED` | No current completed authoritative enumeration is available. |
| `IN_PROGRESS` | An exact operation is persisted; enumeration has not yet been recorded. It can be resumed after process recreation. |
| `ENUMERATED` | The exact successful query result is durably staged. It must be completed before a new operation can replace it. |
| `COMPLETE` | Every returned purchase was classified and verified, and pending purchases were recorded without granting ownership. |
| `INCOMPLETE` | At least one returned purchase was unknown, contradictory, revoked, or could not be verified. Evidence remains preserved. |

Verification runs outside the repository lock. Commit succeeds only if the same operation ID,
enumeration, and evidence revision are still current. Evidence arrival, explicit revocation, a newer
operation, or another relevant change makes an older result stale. A process restart can retrieve the
current operation and finish a persisted enumeration; an unfinished pre-enumeration operation can be
retried with a fresh successful query. A staged enumeration cannot be overwritten or silently
discarded.

Purchases returned as Pending receive `PENDING` ownership and can never authorize Premium or be
acknowledged. A returned Purchased token is eligible only after exact evidence verification and
identity checks. An inconclusive verification throws while preserving the exact `ENUMERATED` operation for retry,
including after repository recreation. Invalid evidence or contradiction leaves reconciliation
`INCOMPLETE` and preserves the observations. A token absent from a successful enumeration becomes `NOT_OBSERVED`, not
`REVOKED`; later authorized enumeration may restore it if verified evidence is returned. Local
signature verification cannot clear an explicit `REVOKED` decision. Only a trusted caller may record
that explicit decision; D.1 does not invent revocation evidence or provide backend authority.

## Acknowledgement recovery

Acknowledgement operations require Purchased evidence, valid local verification, completed ownership
reconciliation, and an exact active owner. `beginAcknowledgement` persists a monotonically increasing
operation ID; completion applies only to that current ID and evidence revision. A stale callback cannot
overwrite a newer attempt. `RETRY_REQUIRED` and `ACKNOWLEDGED` survive identical or stale observations;
acknowledgement state never refreshes the offline authorization timestamp. Pending purchases are
ineligible. D.1 persists recovery state but does not call Play's acknowledgement API.

## Offline authorization

`OfflinePurchaseAuthorizationPolicy` is a pure local decision and is not wired to an entitlement
consumer. It requires a complete current reconciliation and at least one authenticated, Purchased,
active ownership record whose timestamps and product identity agree. The seven-day window starts
at the staged enumeration timestamp, not delayed verification completion. This timestamp is local
and does not establish server-side freshness. A separate historical token does
not automatically veto that eligible purchase:

| Current evidence | Decision |
| --- | --- |
| At least one consistent active Purchased token verified and reconciled less than 604,800,000 ms ago; no current uncertainty or relevant conflict | `AUTHORIZED` |
| Reconciliation incomplete or missing; relevant conflict or current uncertainty; corrupted state; invalid/future timestamp; clock rollback; or no eligible active token without confirmed revocation | `UNKNOWN` |
| No active ownership records and a trusted explicit `REVOKED` record remains | `REVOKED` |

Historical Pending, `NOT_OBSERVED`, or revoked tokens do not block a different valid active token. A
conflict for a token absent from the latest successful enumeration does not contradict a separate
current active token, but remains stored. A conflict for a current active/uncertain token blocks the
decision. If multiple active records exist, each must be internally consistent; at least one must be
inside the seven-day window. The expiration boundary is exclusive, so exactly seven days yields
`UNKNOWN`. Missing local data never proves verified non-Premium. The policy does not provide
backend-equivalent security: local data can be modified or deleted, and a manipulated device clock,
offline refund, account change, or app reinstall cannot be authoritatively detected here.

## Deferred integration and validation

D.2 must supply configured Play key material, preserve raw signed purchase fields, query owned
purchases, and feed only successful query results into the staged repository contract. It must connect
acknowledgement operations to the SDK while retaining exact callback identity. D.3 must define safe
process-death recovery, capacity recovery/compaction, and authoritative reconciliation without deleting
unresolved evidence. D.4 must decide whether trusted server verification supersedes local verification
and wire a verified entitlement source. Commercial purchase activation remains disabled.

These guarantees are based on source inspection only. Compilation, tests, Android process-death and
device-storage validation, AtomicFile failure behavior, and official Play test-purchase validation are
pending local validation.
