# Interstitial policy contract

> Reconciliation (Batch 4.6H.2): the owner-confirmed Batch 4.5 simplification supersedes
> older statements below about a 20–30 minute interval, 20-minute Rewarded cooldown,
> three-per-session cap and repeated-question-set cooldown. The approved values are a fixed
> 15-minute active-use interval, 10-minute Rewarded dismissal cooldown, five per UTC day,
> no per-session cap and no repeated-quiz cooldown. On December 18, 2026 the owner also
> removed first-session suppression and the two-activity minimum. Other historical sections
> below are not evidence that the earlier integration prerequisites remain current.

This is shared, provider-neutral policy infrastructure. It does not load or show an ad, initialize
an SDK, modify educational progress, or enable commercial advertising. The existing Debug test-ad
controls are separate. E1/E2 must not connect these APIs until the platform prerequisites below are
implemented and validated in F.

The process must own one `InterstitialPolicy` and pass it the same `FullscreenGate` used by the
existing `AdvertisingCoordinator`. The owner requires a separate, versioned, complete-record
`InterstitialPolicyStorage`; `null` means genuinely absent, and unreadable or corrupt data must
throw. No platform adapter is included in this batch. A future adapter must serialize access, make
whole-record replacement atomic to its stated platform guarantees, give all wrappers of one record
the same process-local coordination key, and fail-stop after ambiguous writes. The policy itself
also fail-stops every owner sharing that key after a reported write failure. A new object is not a
new process. Fake storage tests do not establish restart durability, power-loss durability, or
tamper resistance on Android or iOS.

## Time, sessions and limits

The assigned active interval is sampled once from the inclusive 20–30 minute range at initial
tracking and after each committed presentation. Invalid values fail closed. There is no automatic
ad when the interval is reached. Only time between reported process foreground and background
boundaries is counted. Before any Rewarded, Interstitial or consent fullscreen starts, the process
integration must call `fullscreenChanged(id, true)` and call it with `false` only after that exact
fullscreen ends. Overlapping IDs and duplicate notifications are supported. If the gate is busy
without a reported boundary, the unobservable span is discarded. A fullscreen that starts and ends
entirely between unreported checkpoints cannot be reconstructed; accurate, ordered lifecycle and
fullscreen reporting is therefore a release prerequisite. Time since the last durable checkpoint
may be lost on process death; it is never manufactured on recreation.
If a background boundary cannot be recorded, the process-local tracker immediately stops and
invalidates open transitions; the unknown interval is discarded. A failed fullscreen-start
notification similarly stops accrual until its matching end. Invalid or overflowing fullscreen
ownership notifications fail closed for the remaining process lifetime.

A session changes only when a confirmed process background interval reaches 30 minutes, inclusive.
The first session always blocks interstitials. Session count is capped at three and UTC-day count at
five; a new session resets only the former, and a new UTC day only the latter. Neither resets active
time or educational activity. App resume, Activity recreation, and navigation do not themselves
create a session or an ad opportunity.

Before invoking a Rewarded presentation, future integration must durably record its stable ID via
`rewardedPresentationStarted`. This marker blocks interstitials while presentation outcome is
unresolved, but does not start the 20-minute dismissal interval and must never prevent a voluntary
Rewarded ad. `rewardedDismissed` records the actual dismissal once, clears its matching marker, and
starts the interval. Only a separately verified definitely-never-invoked marker may be cleared
without a dismissal. An invalid dismissal identity or exhausted Rewarded identity capacity is
persistently unresolved; a clock or storage failure while tracking Rewarded fail-stops interstitial
policy for the process. If the pre-invocation marker itself cannot be confirmed but Rewarded proceeds,
the platform integration must durably retain that uncertainty or apply a conservative recovery hold
after a genuine process restart. This is a release prerequisite: an event never durably recorded
cannot be recovered solely from this local record.

The clock supplies UTC epoch milliseconds, monotonic elapsed milliseconds and a stable boot ID.
Persisted monotonic values are usable only with the same boot ID. A fixed boot anchor compares UTC
with monotonic elapsed time within one second, preventing repeated wall-clock adjustments from
advancing the logical UTC day or cooldowns. A UTC day advances only when both observed UTC and the
monotonic-derived time have crossed midnight. Rollback, large forward changes, invalid samples,
monotonic regression and a different boot ID fail closed. Trusted platform proof for explicit clock
recovery after reboot or uncertain clock state remains a release prerequisite.
Local timezone changes do not change UTC-day accounting. Local clocks and storage are not
tamper-proof.

## Education and transitions

E1 supplies `CompletionResult.Completed` only from a genuinely new, confirmed persisted lesson
completion; a review, unconfirmed result, topic celebration, or duplicate is not a new activity.
The final lesson represents topic completion once. Canonical lesson IDs must remain stable across
catalog revisions. Removing a lesson does not remove its retained ID; if catalog growth exhausts
the existing 4,096 lesson slots, qualification remains blocked until an exact catalog migration is
designed. E2 supplies a confirmed completed attempt with
exactly eight distinct validated question IDs, all eight answered, and at least 60 seconds of valid
active attempt time. Score is irrelevant. The integration must measure valid attempt time and validate
IDs against the authoritative catalog; the current Practice UI's displayed duration is not that
proof. Legacy attempt IDs remain permanent compatibility keys. Question sets are canonicalized independent of
order and cannot qualify again for 30 minutes of real monotonic elapsed time. Even an attempt rejected
for this cooldown stays deduplicated after the cooldown expires.

At least two qualifying activities are required since tracking began or the last committed
presentation. IDs and counters survive record recreation. Exact lesson, attempt, Rewarded dismissal,
presentation and transition legacy identities are retained up to 4,096 per category; legacy capacity
exhaustion fails closed rather than pruning replay protection. New recurring operations use the
separate sequence contracts below. Expired question-set cooldown entries may be
pruned because attempt identities remain retained. No answers, SDK advertising identifiers, or
personal profile data are stored; presentation and transition IDs are app-generated operation IDs.
Confirmed completions received while presentation accounting is unresolved are persisted as new
activities; a proven never-invoked rollback restores the prior count in addition to those events.

Only a fresh `LESSON_CONTINUE` following the new completion celebration or a fresh
`PRACTICE_RESULTS_BACK` following a qualifying attempt can produce a transition handle. A topic
completion has no second transition. Opening a handle consumes the process-local completion
opportunity; it cannot be reconstructed from restored UI state. The integration must close the
handle when the user leaves that transition, and expire an unused activity opportunity when its
celebration/results transition ends. Backgrounding invalidates already-open transition handles;
an unconsumed current completion may be used only by a later explicit button press in the same
process, never automatically on resume. A locked destination is rejected and consumes the opportunity. No generic navigation,
launch, resume, lesson, visualizer, question, attempt, answer-review, celebration, Settings,
purchase or Unlock Modal transition is represented by the allowed transition type.

## Evaluation, commitment and recovery

Evaluation consumes no presentation count. It requires the frequency rules, a fresh handle,
`AdvertisingCoordinator` permission and verified non-premium entitlement, initialized SDK, a live
foreground host, an already prepared usable unexpired ad, and the shared gate. E1/E2 must not wait
for an ad to load or queue an ad after navigation. Revalidation is required at commitment and again
through `revalidateBeforeInvocation`; platform integration must serialize the final SDK invocation
with the transition and host lifecycle. Its readiness source must describe the exact selected ad
and currently valid host, including expiry, at each check. External state checks are snapshots, not an atomic lock on
UMP, billing, the host or the SDK.

Commit acquires the shared gate and atomically writes session/day counts, reset interval and activity
counts, stable transition/presentation IDs and an unresolved accounting entry. Only a successful
write returns a live permit. This commitment is conservative accounting, not proof of SDK invocation,
an impression or revenue. Duplicate presentation IDs never return another permit. A definitely
never-invoked live permit may be aborted, restoring the prior interval and counters while retaining
IDs against replay. A confirmed terminal callback clears the pending record and releases its exact
gate token. If terminal persistence fails, the token is still released and accounting remains
unresolved/fail-stopped. Missing terminal callbacks do not trigger a timeout or forced gate release.
For the policy's own interstitial, revalidate the permit first, report the fullscreen start immediately
before SDK invocation, and report its end after the terminal callback. A process-owned integration
must retain the permit and settle or abort it even if the requesting screen is disposed or cancelled.
If cancellation prevents permit delivery after the durable write, `recoverAbandonedPermit` can
abort that exact live permit only when the authority proves both that invocation never occurred and
that the original requester has ended and cannot invoke later. The process owner must serialize the
proof with invocation. Unverified claims retain the gate and pending record; the default authority
rejects them. Recovery consumes the committed IDs, restores the prior accounting and releases only
the permit's own token.

An ambiguous committed record remains counted and blocks new commitments after recreation.
`recoverAccounting` requires the exact presentation ID, no live permit or fullscreen owner, and a
typed fact established by the integration: definitely never invoked, confirmed terminal, or a
genuinely ended previous process. A separately supplied platform-owned `AccountingRecoveryAuthority`
must verify that fact for the exact ID and ad format; the default authority rejects every claim. A previous-process or terminal resolution preserves the committed
counts; a proven never-invoked resolution restores the saved counters. Recreating an object or an
Activity is not proof that a process ended. No resolution creates an educational event, reward,
impression or revenue claim. If proof, reliable storage or clock continuity is unavailable, remain
blocked and allow educational navigation to continue.

E1/E2 must supply real lifecycle, confirmed completion and transition evidence, safe process-owned
storage, foreground host and SDK readiness, stable IDs, boot-aware clocks, and exact fullscreen
boundaries. F must validate those integrations and actual SDK callbacks on devices. Production
advertising remains disabled pending those prerequisites and commercial configuration.

## Corrective audit: recovery and identity limits

`recoverClock` accepts an independently verified current wall time and boot identity only while the
process is backgrounded and no fullscreen owner or live permit exists. The platform authority must
attest that the replacement is authentic and current; it must not infer elapsed time by comparing
monotonic samples from different boots. A backward wall sample is rejected. The default authority
rejects all claims. Recovery preserves accounting and unresolved records, carries the daily count
for at least 24 hours and until a later UTC day, and restarts outstanding cooldowns conservatively.
Repeated recovery restarts the hold rather than resetting counts. No active time is credited.
Newly written policy records use version 5 and require the recovery and sequence fields;
legacy versions 1 through 4 remain readable. An incomplete current record fails closed instead of
dropping a hold or watermark.

Rewarded recovery requires a platform authority to establish the exact operation and proof. Verified
failure means no dismissal occurred and no later callback can contradict that conclusion. A confirmed
previous-process outcome or a resolved tracking uncertainty restarts a full 20-minute protective hold;
neither is recorded as a dismissal or reward. The uncertainty proof must establish that all unknown
tracking outcomes have been accounted for; it does not clear unrelated known pending operations.
Activity recreation or a timeout is not proof that a process ended. E1/F must establish these facts
from actual process ownership and SDK behavior; this batch adds no platform proof implementation.

Closed or background-invalidated transition handles are not retained by the policy. A live committed
permit retains its own handle until settlement. A new qualifying completion supersedes older
uncommitted handles, including while an external eligibility check is suspended.

The retained legacy 4,096-entry permanent histories cannot be safely compacted. Arbitrary opaque IDs have neither a
bounded lifetime nor an ordering guarantee, so finite storage cannot distinguish every possible old
replay from every new ID. Lesson IDs need a trusted finite canonical lesson universe; attempt,
Rewarded, presentation and transition IDs need a durable producer epoch and strictly monotonic,
non-reused sequence (including defined retry and out-of-order rules), or an independently trusted
durable replay authority. Qualified attempts can be compacted only when no live opportunity or
accumulated or pending activity accounting depends on them; question-set timestamps can expire after the validated cooldown. Neither fact makes the
remaining permanent histories safely discardable. New sequential operations use separate bounded
watermarks, subject to the trusted producer contract below.

The strictly ordered Practice sequence consumer's authority must establish a
durably allocated, stable one-to-one mapping from sequence to logical attempt, including that the
attempt was not delivered through the legacy API. It must also prove an abandonment is permanent
before a gap can be skipped. The consumer defers gaps and retains a contiguous watermark; after the
first resolved sequence it rejects the legacy Practice API to prevent a sequenced attempt being
replayed as an opaque ID. The authority defaults to rejection and no platform producer is supplied.
Rewarded and interstitial policy operations have separate strictly ordered streams, each backed by
a single watermark. The Rewarded stream permits one pending operation and retains its exact original
presentation ID; a higher sequence is deferred until its verified terminal outcome. Interstitial
commitment advances its watermark atomically with its pending entry and frequency accounting; the
pending entry keeps the exact presentation ID and sequence until settlement. Rollback retains the
watermark. New transition histories are not stored: process-owned fresh activity opportunities and
handles enforce their lifetime. Legacy histories remain untouched and are checked before accepting
sequential identities. Switching a stream to sequential mode closes its legacy input path.

Producers must durably allocate each positive number and original ID before delivery, never reuse
either for a different logical operation, retry using the exact same pair, and deliver in sequence.
The authority must independently verify that association and exclude legacy replay. A gap is
explicitly deferred; Practice and interstitial allocations may be advanced only with a verified
permanent abandonment. Rewarded registers its pending marker and resolves it with an independently
verified terminal fact; an allocation never invoked may instead be explicitly resolved on proof.
The consumer never invents a dismissal. The single unresolved
slot provides backpressure without evicting a pending operation. A `Long.MAX_VALUE` watermark
exhausts the stream permanently rather than wrapping; this implementation has no epoch renewal.

E1 must provide canonical lesson completion and original Rewarded presentation associations; E2
must provide durable Practice attempts, valid active duration and explicit abandoned allocations; F
must provide process-owned durable allocation, atomic or recoverable delivery, stable coordination
keys, trusted verifiers and verified SDK and lifecycle facts. None is implemented by this shared
module. Storage write ambiguity remains fail-stopped. No arbitrary opaque history has been deleted.
The sequence producer's allocation storage is outside these bounded policy records. Outstanding
platform integration and independent audit remain necessary before production use.
