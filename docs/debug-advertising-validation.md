# Debug test-ad validation

This Debug-only control uses Google's official Rewarded and Interstitial test
ad units. It simulates verified non-premium entitlement solely for these test
ads; it does not change premium status or the monetization repository. Normal
advertising remains disabled. No SDK initialization, load, or show is started
automatically. Initialization may itself cause SDK network activity.

1. Install a Debug APK on a disposable emulator, open Settings, expand
   **Consent validation · Debug**, and explicitly request or refresh consent.
2. If request permission is not granted or a required form remains pending,
   test advertising is blocked. Do not reset or bypass UMP permission.
3. Expand **Advertising validation · Debug** and select **Initialize test
   advertising**. Wait for the completion callback state.
4. Select **Load Rewarded test ad**, wait for READY, then **Show Rewarded test
   ad**. Observe the reward callback independently of dismissal. No Lesson
   Pass, XP, premium access, or other educational reward is granted.
5. Load and show an Interstitial test ad. Observe dismissal or failure and the
   return to unavailable. Try a second show without reloading.
6. While a form or ad is visible, rotate or replace the Activity and verify no
   second fullscreen operation begins. Check failure and offline handling.

The controller uses a one-hour maximum age from load request as a conservative local policy;
the current Next-Gen single-load guides do not establish a Rewarded or
Interstitial lifetime. Ad objects are single-use and discarded after show.
Google documents background ad callbacks, so callbacks are dispatched to the
process-owned main scope. Reward and dismissal callback ordering is not
specified in the current Next-Gen guides; a late reward callback is recorded
once against its original presentation even after dismissal. Test-ad evidence is in memory only,
is never commercial authorization, and is not reconciled or persisted.

An exception or cancellation after SDK show invocation begins does not prove
that presentation failed to start. Ownership is retained until a terminal SDK
callback; a missing callback can leave the gate occupied for the process
lifetime. Screen disposal, Activity destruction, and caller cancellation do not
force its release. The existing UMP invocation ambiguity (AB07-R1) remains.
These lifecycle assumptions and actual SDK behavior require separate device
validation; fake-backed tests do not establish them.

References: [Next-Gen setup](https://developers.google.com/admob/android/next-gen/quick-start),
[Rewarded single load](https://developers.google.com/admob/android/next-gen/rewarded/single-load),
[Interstitial single load](https://developers.google.com/admob/android/next-gen/interstitial/single-load),
and [background callbacks](https://developers.google.com/admob/android/next-gen/migration/handle-callbacks).
