# Debug UMP validation

This development-only integration uses Google's sample application ID. It does not
initialize Mobile Ads, load an advertisement, grant rewards, or change progress.
No network request is made until a developer explicitly requests a consent update.

1. Install the Debug APK on a disposable emulator or test device and open Settings.
2. Expand **Consent validation · Debug** and select **Request or refresh consent**.
3. Observe request permission, privacy-options requirement, and any error. An
   update can complete without granting request permission. A previous-session
   UMP decision may be available immediately after the request begins, including
   when the update later fails. The displayed permission is UMP's raw
   `canRequestAds()` result, not a personalized-ad consent decision. Operational
   advertising readiness is separately blocked while a required-form flow is
   pending, including after a failed presentation or a missing host. When no
   required flow is unresolved, an update error does not discard valid prior
   permission. A successful form callback restores readiness only if UMP still
   permits requests. Eligibility is a point-in-time snapshot and is not atomic
   authorization to initialize, load, or present advertising.
4. If a consent form is required, follow it. If another fullscreen operation or
   a missing foreground Activity prevents it, return to Settings and select
   **Retry required consent form**. If UMP reports privacy options required,
   use **Privacy Options** to open them and confirm the state refreshes.
5. Rotate, replace, or background the Activity during an active form. Verify no
   duplicate form is presented and the fullscreen gate stays owned until the
   terminal callback. Reopen Settings and check retry after a missing host or
   failed presentation. Consent and Privacy Options remain accessible without
   advertising eligibility.

The process-owned controller does not cancel an active SDK form when a screen or
caller is disposed. A known pre-presentation cancellation releases its exact
token; after presentation only a confirmed terminal callback releases it. Stale
or duplicate callbacks cannot release a newer owner's token. These guarantees
depend on UMP delivering a terminal callback for a started form; fake-backed
tests cannot establish its behavior across Activity replacement, process death,
or device-specific lifecycle events. No timeout or forced release is used.

An eligible-launch consent update remains deferred: this debug flow currently
requires a developer to request the update explicitly, and must not be treated
as a completed production launch integration.

The sample ID may not have a configured privacy message for the test geography;
do not treat absence of a form as proof of full behavior. This build does not
force a geography or reset UMP consent. For a fresh-install scenario use a
disposable emulator profile; clearing an existing app's data also removes its
educational and monetization data. Consult Google's [UMP testing guidance](https://developers.google.com/admob/android/privacy#testing)
for test-device registration and geography configuration. Actual device tests
must be recorded separately; fake-backed unit tests do not validate Google UMP.
