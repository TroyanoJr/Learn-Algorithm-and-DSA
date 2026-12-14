# Monetization debug environment

Batch 4.5R source changes and focused tests are unvalidated. For a smoke
check, use partial Arrays Lesson 4 progress, open Lesson 5, review the switch on
the first action, cancel and verify the original progress, then reopen and
confirm. Ad readiness should not be required to review the switch.

Normal Debug policy advertising uses its own authorized Interstitial controller;
manual SDK controls remain separate from policy presentation.

Android debug builds expose **Monetization Debug** in Settings. Release builds
do not include the debug screen, scenarios, clock, storage, or Premium simulator.
Select a scenario and apply it, then return to the existing app screens. Disable
validation to return to the normal dependency graph.

The debug record is process-local memory, separate from the production
monetization preferences and Premium provider. Applying or resetting a scenario
replaces only that record, resets the simulated clock to 1,700,000,000,000 ms
UTC, and clears simulated failure flags. It does not modify learning progress,
XP, saved answers, playback preferences, or real monetization data. **Ordinary
learning and playback interactions in the app still use the real progress and
preference repositories while debug monetization is enabled.** The environment and integrated mode survive Activity recreation within the same process. Process termination resets them.

The canonical targets are `lesson_arrays_4` and `lesson_arrays_5`; the
environment checks the catalog before applying a fixture. All fixtures use
the repository's lesson-only V4 persisted format:

| Scenario | Constructed state |
| --- | --- |
| Free user | Empty record; enforcement enabled. |
| Lifetime Premium | Empty record; simulated verified Premium. |
| Lesson Pass — Partial | One earned lesson reward. |
| Lesson Pass — Ready | Two earned lesson rewards pending activation. |
| Lesson Pass — Active | One active lesson pass and one activation. |
| Expired Pass | Expired lesson pass with activation history retained. |
| Acquisition Limits Exhausted | Two sequential expired lesson passes; the lesson counter is exhausted. |
| Monetization Storage Unavailable | Empty record with simulated storage failure. |
| Premium Verification Unavailable | Empty record with simulated verification failure. |
| Pending Target Conflict | One lesson reward pending for lesson 4; lesson 5 is an alternative. |
| Protected Pending Target | Two earned rewards pending for lesson 4; switching is protected. |

Active expirations use the 12-hour Lesson Pass duration. Fully earned
pending fixtures represent a deferred reward after an entitlement changed; they
are not preactivated. Clock controls advance simulated time only. The reward
buttons call `selectPendingTarget`, `beginRewardSession`, and
`recordEarnedReward` and display the actual stage and result, including
rejection, deferred recording, and unavailable dependencies. No real ad,
purchase, or reward XP is produced.

Opening controls disposes the active debug navigation and dependency graph;
returning creates a new graph using the same isolated debug state. Normal
dependencies remain owned by the normal ViewModel and are not closed merely
because an Activity is recreated. The controls serialize debug actions and
propagate coroutine cancellation. Visual layout and device lifecycle behavior
still require manual validation; the clock and debug state do not persist across process restart.

## Normal Debug educational Interstitial validation

This procedure exercises the normal Debug process, not Monetization Debug simulation.
It requires a real verified non-Premium Billing entitlement; UNKNOWN and Premium
suppress policy-driven ads. Leave Monetization Debug validation disabled. In
Settings, open **Advertising validation · Debug**. Where accounting is genuinely
clean, choose **Authorize clean Debug accounting** and confirm the displayed ready
status; existing inconsistent records are retained and can keep it blocked.
Complete any required UMP consent form, choose **Initialize test advertising**,
then **Load Interstitial test ad** and wait for READY. These controls use official
Google test identifiers. The manual **Show Interstitial test ad** action is an
isolated SDK test and does not demonstrate educational policy accounting.

Accumulate 15 minutes of active use, including in the first session. Use a
supported post-completion continuation after a newly recorded lesson completion,
or a qualifying completed Practice transition. Practice has its own attempt and
completion rules. A recent Rewarded dismissal adds a 10-minute
cooldown; the five-per-UTC-day limit also applies. Navigation
continues immediately if authorization or the ad is unavailable. No ordinary
navigation, launch, exit, or unlock should show an Interstitial.

The controller consumes the loaded ad when shown and requests another after
resolved terminal accounting. Consent, host, readiness, accounting and entitlement
are rechecked at invocation, so satisfying the timing conditions does not promise
a presentation. This runtime procedure does not validate commercial ads or
commercial purchase verification. Automated commercial coordinator tests cover
different boundaries and must be run separately by the developer.

## Integrated Rewarded educational validation

1. In Settings, open **Consent validation · Debug** and complete any required UMP
   consent. Under **Advertising validation · Debug**, choose **Initialize test
   advertising** and wait for its completion callback. The manual Rewarded
   load/show buttons remain isolated SDK tests and grant no educational credits.
2. Open **Monetization Debug**, apply **Free user** to start with a clean isolated
   state, and choose **Enable integrated test ads**. The screen labels the mode
   **INTEGRATED TEST ADS — no commercial rewards or purchases**. Return to the app.
3. Open a locked lesson such as `lesson_arrays_4`. Select Lesson Pass in its
   existing unlock dialog and request **Watch Rewarded ad**. Complete the official
   test ad. Its actual earned callback records one isolated credit; check the
   1 / 2 progress in the dialog or My Passes. While availability is checked or
   the advertisement loads, the dialog shows progress. **Cancel** or dismissing
   the dialog revokes that request's permission to present; a later load must not
   open an advertisement. After SDK invocation, closing the dialog does not stop
   the process-owned reward callback or release an unresolved fullscreen owner.
4. Request and complete another test ad for the same lesson. The existing
   repository activates the earned 12-hour Lesson Pass automatically on the
   second credit; open the lesson or check My Passes. If an already-complete
   pending pass is displayed, use its existing **Activate pass** action.
5. Dismissal or failure without an earned callback adds no credit. After a
   definitive dismissal the interface can be used again. A late earned callback
   is accepted only for the still-current operation; starting another request,
   resetting a scenario or exiting the mode retires it. Retired callbacks are
   discarded, so this is not a commercial recovery guarantee.
6. In Monetization Debug, use **Advance 12 hours** or **Advance beyond pass
   expiration** to check expiry. Apply **Lifetime Premium** or toggle Premium
   verification failure to check that test acquisition is suppressed. Restore
   **Free user** for further test rewards.
7. Disable integrated test ads, or choose **Disable validation** under advanced
   diagnostics, after any
   presentation or recovery completes. Reset, mode changes and simulated rewards
   are disabled while an operation is unresolved. If a storage failure occurs,
   restore storage availability and choose **Retry test reward recovery**; it
   retains the original session and event identities. An ambiguous SDK invocation
   remains blocked until a definitive terminal callback; a timeout does not free
   the fullscreen gate.

Eligible unlock opportunities prepare one Rewarded ad per acquisition environment.
Presentation still requires an explicit request and final authorization. Loading
can fail or expire; no preload creates a reward session. The separate manual SDK
controller remains isolated from educational acquisition.

Newly activated passes consume their pending target when no earned progress or
unapplied evidence needs it. Existing V4/V5 records can contain an expired pass
and a zero-credit pending target from either an old activation or a later genuine
selection. Those cases cannot be distinguished from the stored data alone, so
such selections remain intact and an explicit target-switch confirmation may be
required. Pass history, event identities, and unresolved evidence are retained.

The SDK ad has official test provenance. Credits are written only to the
process-local Debug simulation repository, with no commercial reward journal or
purchase records. A process restart loses this state and cannot demonstrate
commercial persistence or recovery. Manual device validation and the separately
run automated commercial coordinator tests remain necessary.

### Integrated Interstitial validation (source work in progress)

When integrated test ads are enabled, the Debug graph connects the existing
lesson and Practice completion bridges to an isolated instance of the normal
Interstitial policy. The policy, Practice journal and Interstitial journal use
separate process-local records. Educational progress still uses the application's
normal progress repository; simulated entitlement and Lesson Pass state use the
Debug environment. Normal Debug policy accounting is suspended before entering
simulation, so isolated lifecycle and test-ad events do not write its policy
records. Normal observation resumes with a fresh time anchor on exit. No
simulated policy records are written to commercial stores.

Initialize test advertising and grant actual UMP request permission first. Enable
integrated test ads in Monetization Debug, then use **Prepare Interstitial test**.
The status shows readiness or the current blocking reason. It is diagnostic; a real, valid educational transition and
the final host, consent and entitlement checks are still required.

Complete actual eligible educational activities in the app. Use the simulated
foreground-time and 30-minute background-interval controls to exercise the real
policy thresholds and session separation. The UTC-day control advances the same
isolated wall and monotonic clock; elapsed time while the simulated policy is
foreground may also count as active use. Practice completion must be genuine, with every assigned question answered. A test Rewarded dismissal starts
the policy's ordinary cooldown. An unloaded or unavailable Interstitial must
leave the educational continuation available.

**Reset isolated advertising policy** replaces the in-memory policy and its
journals only after fullscreen ownership and pending Rewarded and Practice
accounting are clear. It disables integrated test ads; enable them again to
start a fresh first session. It does not reset lesson progress or the simulated
Lesson Pass environment. If observations or accounting are unresolved, reset
is refused rather than treating elapsed time as proof of completion.

The integrated UI uses composition-owned dependencies keyed to the process-owned
container. Activity recreation disposes the UI owner without closing that graph;
graph replacement supplies a different container and resets navigation state.
The mode-transition failure and rollback paths still need the requested final
correction and device verification before relying on them.

For device validation, use unused lessons and real Practice attempts: resetting
the isolated policy does not erase completed lesson history or create new
educational completions. A resolved presentation requests a reload. The general
diagnostic can report an earlier suppression reason before a later one.

1. Reset the isolated policy and enable integrated test ads. Complete a real
   lesson before 15 minutes and verify its continuation does not show an ad.
2. Use preparation to advance isolated active time and request a test ad.
3. Complete a fresh lesson and use its continuation in the first session.
4. Check that an eligible transition can present the loaded official test ad; dismiss it
   and verify the presentation is accounted once.
5. Advance to the new threshold and complete a Practice quiz with all assigned
   questions answered. Leave through either results exit. Practice advertising
   eligibility does not require eight questions or a minimum duration.
   A new completed attempt can reuse the same question set; the exact attempt cannot be counted twice.
6. Navigate through ordinary screens without completing an activity. No
   Interstitial should be shown.
7. Dismiss an integrated test Rewarded ad, then satisfy the other conditions.
   Verify the displayed 10-minute cooldown suppresses Interstitials until the
   simulated foreground-time control advances it to zero.
8. Prepare again for each immediate retest and use a fresh qualifying completion.
9. After five Interstitials on one UTC
   day, check daily suppression; advance to the next simulated UTC day and
   verify the daily count rolls over while other conditions still apply.
10. Select simulated Premium, then simulated verification failure, and verify
    each suppresses integrated advertising. Restore the free scenario afterward.
11. Deny or revoke actual UMP request permission and check that loading and
    presenting are suppressed. Restore the real consent setting for later checks.
12. With no loaded integrated test ad, use an otherwise eligible educational
    continuation and verify navigation proceeds without waiting for a load.

Manual SDK controls under Advertising validation are separate from integrated
educational testing: they do not manufacture qualifications or policy impressions.
Automated commercial policy tests and later real commercial runtime validation
exercise different boundaries. This source integration and the final Rewarded
token-ownership correction have not been compiled, tested or validated on a device.
Process restart discards the isolated policy
and cannot validate commercial persistence, Billing or live ad delivery.
