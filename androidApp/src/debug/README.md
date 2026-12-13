# Monetization debug environment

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

The first session is suppressed. Background the app for at least 30 minutes,
return to the foreground, and accumulate the policy's randomly selected 20–30
minutes of active use and at least two qualifying educational activities. Use a
supported post-completion continuation after a newly recorded lesson completion,
or a qualifying completed Practice transition. Practice has its own attempt and
question-set eligibility rules. A recent Rewarded dismissal adds a 20-minute
cooldown; the three-per-session and five-per-UTC-day limits also apply. Navigation
continues immediately if authorization or the ad is unavailable. No ordinary
navigation, launch, exit, or unlock should show an Interstitial.

The controller consumes the loaded ad when shown and does not automatically
reload it. Return to Settings and load another test Interstitial before testing a
later eligible transition. Consent, host, readiness, accounting and entitlement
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
7. Disable integrated test ads, or choose **Disable validation**, after any
   presentation or recovery completes. Reset, mode changes and simulated rewards
   are disabled while an operation is unresolved. If a storage failure occurs,
   restore storage availability and choose **Retry test reward recovery**; it
   retains the original session and event identities. An ambiguous SDK invocation
   remains blocked until a definitive terminal callback; a timeout does not free
   the fullscreen gate.

Rewarded loading remains request-driven. The separate manual SDK controller has
its own single-ad cache and manual show action; it is not the educational
acquisition owner and is not reused for educational Rewarded presentation.
Network and SDK latency can therefore remain noticeable. No background retry or
preload is implied by opening a lesson.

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
integrated test ads in Monetization Debug, then use **Load integrated Interstitial
test ad**. The policy display shows its real session, randomly chosen active-use
threshold, counted activities, Rewarded cooldown and policy-accounted presentation counts. These counters include policy reservations and are not AdMob-confirmed impression metrics. Its
general policy status is diagnostic; a real, valid educational transition and
the final host, consent and entitlement checks are still required.

Complete actual eligible educational activities in the app. Use the simulated
foreground-time and 30-minute background-interval controls to exercise the real
policy thresholds and session separation. The UTC-day control advances the same
isolated wall and monotonic clock; elapsed time while the simulated policy is
foreground may also count as active use. Practice question eligibility and its
minimum real active duration are not simulated. A test Rewarded dismissal starts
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
educational completions. Reload the integrated test ad after each presentation.
The general diagnostic can report an earlier suppression reason before a later
one, so satisfy earlier conditions before checking the next reason.

1. Reset the isolated policy, enable integrated test ads, load an ad and complete
   a real lesson. Its continuation should suppress the ad in the first session.
2. Simulate a 30-minute background interval. Check the displayed active-use
   amount and threshold; a new session does not necessarily reset active use.
3. If active use is below the threshold, check time suppression and advance it
   until the displayed threshold is reached. With only the first qualifying
   activity, check activity suppression.
4. Complete enough real activities, finish a new lesson and use its continuation.
   An eligible transition should present the loaded official test ad; dismiss it
   and verify the session and UTC-day counts increase once.
5. Reload, advance to the new threshold and complete real activities including a
   valid eight-question Practice attempt with all questions answered and at least
   one minute of actual active time. Leave through its eligible results transition.
   Reusing the same question set inside 30 minutes does not qualify again.
6. Navigate through ordinary screens without completing an activity. No
   Interstitial should be requested or shown.
7. Dismiss an integrated test Rewarded ad, then satisfy the other conditions.
   Verify the displayed 20-minute cooldown suppresses Interstitials until the
   simulated foreground-time control advances it to zero.
8. For each subsequent Interstitial, reload and meet the newly displayed time
   threshold and two fresh qualifying activities. After three in one session,
   another eligible continuation should be suppressed by the session limit.
9. Simulate another 30-minute background interval, then meet the real activity
   and time requirements for two further Interstitials. After five on one UTC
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
