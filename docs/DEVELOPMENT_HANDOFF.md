# Batch 4.5 final advertising simplification � source changes, unvalidated

User reports 1786/1786 tests passed and device validation of Learn and Practice Interstitials, Rewarded and Lesson Pass before these changes. The session cap and repeated question-set restriction are removed; durable legacy fields remain readable. Daily limit, active-use interval, Rewarded cooldown and exact attempt deduplication remain. Debug status is simplified and reminds testers to prepare another opportunity after consumption. No builds or tests were run for these changes; local regression and device validation remain necessary. Earlier notes are historical where superseded here.

# Practice Interstitial correction - source work in progress

Developer reports baseline 1781/1781. Results exits and queued completion accounting are being updated, together with variable-length Practice completion eligibility. Changes are not compiled or tested. Debug last-decision diagnostics and full regression review remain outstanding.

# Batch 4.5R - source implementation, unvalidated

The developer reports a validated baseline of 1768/1768 tests, with Debug and Release successful. Batch 4.5R source work adds pending-lesson confirmation preservation, Rewarded preload paths, a fixed 15-minute Interstitial interval, first-session eligibility, a 10-minute Rewarded cooldown, and simplified Debug controls. These source changes and focused regression tests have not been compiled or executed. Grouped regression and manual device validation remain outstanding. A fresh valid educational transition, session/day limits and the 30-minute session gap remain required. Billing validation and Batch 5 optimization remain outstanding.

Manual smoke check after local validation: earn one reward for Arrays Lesson 4, open Lesson 5 and review the switch on the first action. Cancel and verify Lesson 4 progress, then reopen and confirm. Ad readiness should not be required to review the switch.

# Current state - bounded audit corrections (unvalidated)

Developer-validated baseline: Shared 1451/1451; Android 228/228; total 1679/1679; Debug and Release compilation successful. Subsequent FIX-01, FIX-02, INT-01 and audit corrections have not been compiled or tested.

Android package com.troyadev.learndsandalgorithm; versionName 1.2; versionCode 4; DEVELOPMENT. The developer reports premium_lifetime INAPP created and active, lifetime purchase option, USD 4.99 base price, Play payments profile created, licensing RSA public key and license testers configured. Actual license purchase remains unvalidated; AdMob approval and live commercial delivery remain pending.

The mode-transition failure and rollback correction remains incomplete. Device recreation and integrated-ad validation remain pending. Historical notes below describe earlier states and do not supersede this section.

# Development handoff — Learn DS and Algorithms

Snapshot: 2026-12-10. This is a handoff, not a live repository audit. Refresh after user validation; do not infer completion from implementation alone.

## Project and working agreement
- Kotlin Multiplatform, Compose Multiplatform, Android + iOS. Android package `com.troyadev.learndsandalgorithm`; namespace `com.example.learndsandalgorithm`.
- Windows repository: `C:\Users\Victor\AndroidStudioProjects\LearnDSAndAlgorithm`. Work from repository root. Preserve existing uncommitted work; no commits without approval. Read `AGENTS.md` and task-specific prompt.
- User performs local PowerShell/Gradle and device validation; ChatGPT designs, reviews and handles routine corrections. Codex implements selected complex changes and writes tests only. No build/test execution by Codex.

## Last verified baseline
- User-reported latest local validation: Shared 1428/1428 and Android 198/198, global 1626/1626; Debug and Release compilation and Git diff check successful. This baseline includes the Release integration wiring described below and predates the process-ownership edits in this turn.
- Rewarded cancellation, late callbacks, deferred settlement, atomic credit application, ordinary lesson switching, history compaction and reward notifications were included in that validated baseline.
- Known nonblocking warnings: Windows cannot build iOS targets, AGP 9.1.0 tested up to compile SDK 36.1 while project uses 37, Gradle deprecations. Do not upgrade in this scope.

## Recovery and Release process � implemented, not yet execution-validated
- Release now constructs one process-owned advertising graph and AppContainer using the existing UMP foundation, Billing entitlement owner, fullscreen gate, SDK adapters, policy, producers, startup cutover and Learn/Practice bridges. Release accounting uses separate commercial preference names and backup exclusions. Commercial advertising remains explicitly disabled; purchases remain disabled.
- Recorded SDK facts and earned evidence continue through existing exact-identity recovery; failed startup or unresolved accounting keeps advertising admission closed without blocking ordinary educational navigation.
- Unvalidated source changes bind newly issued Rewarded, Interstitial and Practice operations to the OS-lock process identity. Startup accepts previous-process recovery only for the exact recorded owner confirmed by the retained exclusive-lock history; legacy operations without ownership remain blocked. Recorded earned evidence is replayed without inventing SDK outcomes or timestamps. Prior-process interstitials remain counted; unfinished Practice attempts may be released only after owner verification. Activity recreation does not prove process death.
- Android API 33+ clock recovery uses independently sampled OS network time with stable boot/elapsed observations and the existing policy's conservative daily and cooldown holds. Network time can be unavailable, inaccurate or insecure; no tamper-proof guarantee is claimed. Unsupported or unverifiable clocks remain blocked.
- The user reports Debug and Release compilation successful at the 1626-test baseline. The later process-ownership changes have not been compiled or executed by Codex; user validation is still required. The local cutover marker establishes only ordinary local persistence and is not tamper-proof.

## Monetization state
- Release UMP consent integration and Settings privacy access are installed. Commercial adapters are wired to the Release process; the user reports Debug and Release compilation at the 1626-test baseline. No live commercial ad requests or purchases authorized. Debug continues to use isolated test ads/simulations.
- Startup local commercial provenance (`LocalCommercialCutoverProvenance.kt`, `AdvertisingCutoverPlan.kt`, `AdvertisingStartupCoordinator.kt`) validated by unit tests. PREPARED → SEALED marker in noBackupFilesDir authorizes exact plan; reject inconsistent/partial or corrupt records; cannot detect coordinated full deletion/tampering. Wired to the Release process at the reported 1626-test baseline. Do not revert to missing-records-as-proof or invent a production trust authority.
- Billing authority and Play merchant profile are not configured; `premium_lifetime` planned, not created. Preserve UNKNOWN suppression and actual purchase verification; decide real trust model separately. Do not implement a backend without approval.
- AdMob app registered, commercial units configured in Release source; GDPR and US privacy messages published. Privacy policy updated by user on GitHub (public exact content still needs verification). app-ads.txt, public store linking/review, Data Safety, payment profile and authentic commercial testing remain pending.
- Emulator with Google Play for Billing license tests, UMP and test ads; Huawei Nova 7 without GMS for graceful fallback and educational compatibility. Never click live ads or spend real money in testing. Test ads do not grant production lesson passes; any end-to-end reward test must use explicitly isolated accounting.

## Remaining work
1. Run focused and full local regression and compile both Android variants. The owner-binding, previous-process and Android clock recovery changes are source-only and unvalidated. Verify OS locks, startup, storage exclusions, fail-closed behavior, Activity recreation and process termination on devices.
2. Preserve blocked admission for missing/corrupt ownership, legacy unowned operations, ambiguous records, unavailable independent time and any mismatched policy/producer evidence.
3. Configure and verify the actual commercial Billing trust authority, merchant profile and product; no synthetic Premium or unverified negative entitlement.
4. Perform authentic isolated emulator tests for UMP, Rewarded/Interstitial, license purchases, restore and unavailable-service fallback, plus Huawei compatibility. Official test ads must not create commercial rewards; never click live ads.
5. Complete app-ads.txt, Play linking/review, Data Safety, privacy verification and payment readiness. Do not close 4.5 or proceed to 4.6 before commercial functionality and manual acceptance are validated.

## Local validation (for user, never execute in Codex)
From repository root: `.\gradlew.bat :shared:testAndroidHostTest :androidApp:testDebugUnitTest :androidApp:compileReleaseKotlin --offline --console=plain` (targeted test filters as appropriate). ChatGPT supplies clipboard report with exact totals and diff check. Later full regression includes `:androidApp:assembleDebug`; iOS remains unverified on Windows.

## Batch 4.5 partial corrections - not validated
- User-reported verified baseline: 1644/1644. No builds or tests run for these changes.
- Matching NEVER_INVOKED evidence now permits unearned reservation recovery; journal coverage checks pending and acknowledged evidence, identity mismatch, and earned rejection.
- Process graph creation is synchronized and same-process lease acquisition rejects a retained canonical path before opening a competing channel.
- Release blockers remain: earned recovery is coupled to clock and other producers; transient startup failure remains blocked; API 24-32 lacks independently verified UTC after reboot. Preserving the UTC daily cap requires a trusted time source or an explicit policy decision. End-to-end recovery and concurrent lease tests remain needed.
- Local compilation, regression execution and device validation remain required. Commercial advertising and purchases remain disabled.

## Further recovery corrections - source only
- Startup now invokes exact journal/repository earned-evidence replay independently of clock, Practice, Interstitial and advertising admission. Policy accounting remains subject to the existing reconciliation checks.
- Startup retries are serialized and limited to CLOCK_UNCERTAIN or an unconfirmed pending Practice candidate; process owners trigger another attempt on Activity attachment. Invalid and ambiguous records remain blocked. Automatic entitlement and background event retries are not implemented.
- Added source tests for actual NEVER_INVOKED reservation recovery, replay with advertising disabled, retry after clock evidence becomes available, blocked admission with producer corruption, and concurrent file-lease attempts. These have not been run.
- The requested monotonic rolling-window fallback is not implemented. API 24-32 and unavailable network time continue to block clock-dependent advertising recovery. Implementing it safely requires a persisted rolling timestamp ledger, reboot handling and verified-UTC transition that preserve existing counts and holds. No UTC claims are derived from wall time.
- User-reported baseline remains 1644/1644. Local compilation, focused and full regression, and device validation remain required; commercial advertising and purchases remain disabled.

## Monotonic clock recovery - source implementation, unvalidated
- Policy storage version 8 adds a persisted monotonic fallback, reboot hold and rolling commit ledger. An unverifiable new boot retains counters, starts a 24-hour admission hold, restarts cooldowns, and uses elapsed time rather than wall time for its synthetic accounting anchor. Further unverifiable reboots restart the hold.
- Fallback commits retain a rolling five-per-24-hour limit. Verified clock recovery carries the rolling guard forward and applies the existing conservative daily hold. Never-invoked commits remain in the rolling ledger conservatively. No previously unobserved foreground time is credited.
- Process owners retry serialized startup on Activity attachment, background transitions and verified non-premium entitlement observations. Corrupt/ambiguous records remain blocked. Commercial ads and purchases remain disabled.
- Added source tests for fallback reboot and recreation, repeated reboot, accounting preservation, rolling restriction through verified-clock transition and pending Practice verification. The user-reported last verified baseline is 1644/1644; none of these changes has been compiled or tested. Local regression and Android device validation remain required, including API 24-32, reboot and Billing lifecycle cases.
- Remaining lifecycle limitation: if a clock-uncertain boundary is processed before startup recovery, the existing lifecycle observer can permanently mark observation lost; recovery remains fail-closed and requires further integration work. Verified entitlement and background retry ordering also needs device validation.

## Batch 4.5 lifecycle integration corrections - source only
- User reports the latest regression baseline as 1653/1653, with Gradle tasks UP-TO-DATE. No build or test execution was performed for these new changes.
- Debug and Release attach Android lifecycle observation before advertising readiness. Boundary processing remains paused until startup reconciliation and a fresh foreground/fullscreen synchronization complete; unavailable observation is retryable and actual observation loss fails closed.
- Startup coordinator serializes ordinary retries, explicit Debug authorization, admission and readiness publication. Already-ready initialization skips reward and policy replay; independently requested earned-evidence replay has its own serialized entry point.
- Unverifiable reboot preserves a pending interstitial's original accounting day. Added regression sources cover paused lifecycle recovery and observation loss, serialized retries/readiness, and a prior-day pending presentation across reboot.
- Source changes require local compilation, regression and device validation, including Activity recreation, fullscreen transitions and Billing retry ordering. Commercial ads and purchases remain disabled.

## Batch 4.5 Billing inspection - incomplete
- User-reported latest verified baseline: 1656/1656 (shared 1448, Android 208), Debug and Release compilation and Git diff check successful. No validation was run in this session.
- Production Billing still supplies a null Play licensing key and UnconfiguredCommercialAuthority. The existing authority contract requires authenticated, re-verifiable positive and negative proofs, whereas a client-only successful Play ownership query is a local observation. Production client-only authority and its offline persistence/reconciliation remain unimplemented; do not enable purchases.
- Play Console needs a payments profile, the premium_lifetime INAPP non-consumable product and the app's actual licensing public key configured through an appropriate deployment mechanism. Verify product activation, tester accounts and Play-distributed license-test purchase, acknowledgement, restoration and refund/revocation behavior before release. Advertising and purchase activation remain disabled.
- Remaining work: implement and review the client-only authority and production wiring without weakening the future backend contract, add focused regression tests, then run local compilation and tests and perform device validation.

## Batch 4.5 local Play authority - source only
- User-reported last verified baseline remains 1656/1656 (shared 1448, Android 208), with Debug and Release compilation and Git diff check successful before these changes. No builds or tests were run for this implementation.
- Android Billing now queries INAPP ownership for a locally authenticated, seven-day entitlement receipt. Purchased evidence is rechecked against the Play licensing public key and signed payload; a complete empty query supports local non-ownership. Pending, malformed or ambiguous evidence fails closed; ordinary query failures retain the existing bounded offline policy. The durable repository suppresses an older Premium authorization after a later successful reconciliation observes its token absent.
- Receipts use an installation-local Android Keystore HMAC and device wall clock. They are not Google-signed query results, trusted time, account identity verification or backend attestation. Rooted or instrumented devices, clock manipulation and coordinated local data deletion are outside this local threat model. Inconclusive-query suppression in the local authority is process-local; the existing durable recovery evidence also gates stored authorizations. Verify these limitations and account-switch behavior on devices before release.
- Supply the actual Base64 Play licensing public key as Gradle property `playLicensingPublicKey`; it is public and packaged in Android manifest metadata. Missing or malformed configuration fails closed. Configure the Play payments profile, active `premium_lifetime` INAPP product, license testers and Play-distributed test build; validate localized price, purchase, acknowledgement retry, duplicate callbacks, restore, pending, offline expiry, refunds and revoked ownership. Keep purchases and commercial ads disabled until explicitly authorized.
- Added source tests for generated RSA purchase signatures, invalid and pending evidence, empty and failed query, local receipt integrity, offline expiration, subsequent empty query, and absent key. Run the local regression and compile commands in the validation section, then conduct device tests; neither source nor tests are validated yet.

## Cancelled pending purchase recovery - source only
- User-reported verified baseline: 1660/1660 tests and successful compilation of both Android variants before this correction. No builds or tests were run for these changes.
- Negative authorization now permits retained pending evidence only when the latest complete reconciliation records the same token and product as NOT_OBSERVED. Active pending, incomplete/failed reconciliation, revision changes and unresolved recovery still fail closed; pending evidence is retained and cannot be acknowledged or grant Premium.
- Added regression coverage for active pending, failed query, successful subsequent absence, preserved evidence, no acknowledgement, repository recreation and offline expiration. Local regression and device validation remain required; commercial activation remains disabled.

## Batch 4.5 Play Billing functional validation correction - source only
- User-reported baseline: 1661 passing tests; Billing 9.1.0; versionName 1.2, versionCode 4. User reports a Play-distributed Release test through GBox on Huawei Nova 7: all lessons accessible, store price unavailable, purchase disabled, restore reported check complete, and no Play order. BILLING permission and licensing public key were verified in the AAB. No Gradle, build, test, bundle generation or release was performed for this correction.
- Confirmed: Release constructed AppContainer without its access enforcement flag, whose default is false; Home unconditionally said purchases were unavailable. Release now explicitly passes the centralized profile's access flag to the process-owned container, which controls both lesson and question access. Home reports the actual purchase capability and store state, and the Premium purchase button requires the existing verified admission checks and real product price. No actual cause of the observed missing price has been established.
- AndroidCommercialActivation defaults to DEVELOPMENT: purchases=false, advertising=false, access enforcement=false, diagnostics=false. For the next explicitly authorized controlled Billing validation build only, change the profile to BILLING_VALIDATION: purchases=true, advertising=false, access enforcement=true, diagnostics=true; restore DEVELOPMENT afterward. PRODUCTION is defined as true/true/true with diagnostics=false and is not activated. Keep versionCode 4 unless separately instructed.
- The controlled Premium screen shows a sanitized store diagnostic reference: response=BillingResult code; fetch=unfetched-product status or none; fetched, offers and eligible are counts; reject lists fixed rejection categories; outcome identifies query/selection, timeout or connection status. No token, signed payload, account or price is included. Retry triggers a fresh connection and product query; the genuine Play price remains mandatory. These diagnostics do not prove GBox, network, account or Play configuration was the cause.
- Added profile, offer rejection/diagnostic sanitization and Home capability-state tests; extended timeout/stale callback and access coverage. Existing tests cover selection, offer handles, reconciliation and entitlement boundaries. Debug tests do not compile Release source: inspect the explicit Release AppContainer argument and compile the Release variant during user validation. Run local regression, then verify the controlled Play-distributed build on a supported Play device and, separately, GBox as available. Real successful license purchase, acknowledgement, restoration and access checks remain required before declaring Billing complete. Commercial purchase and advertising switches remain disabled in source.

## Batch 4.5 final corrections — partial, unvalidated
- Android Settings now formats the installed package version name and code. Premium opens the existing privacy URL, removes the unavailable Terms action, and Retry requests purchase restoration as well as refreshing presentation and price. These changes have not been compiled or tested. Verify repeated restore requests against the process owner during local validation.
- Integrated official test Rewarded acquisition, its regression coverage, and Interstitial procedure have not been implemented or reviewed to completion. Official test provenance must remain excluded from commercial reward evidence. Terms destination remains unresolved. Process-local simulation data cannot establish persistence across process restart.

## Batch 4.5 continuation — still incomplete, source only
- Added a testable installed-version formatter and source tests for version name, long code and missing name. Android reads PackageManager longVersionCode on API 28+ and versionCode on API 24–27. No tests or compilation run.
- Reviewed Premium recovery: AndroidPurchaseRecoveryOwner.requestReconciliation synchronously publishes CHECKING and queues a conflated request on one worker; PremiumBillingActions refuses requests while CHECKING. The existing common test covers immediate repeated restoration. No additional UI mutex was added.
- Debug README now documents normal policy-driven Interstitial validation, its verified non-Premium Billing prerequisite and manual reload after each consumption. The normal bridge uses the official test controller and policy; this has not been device validated.
- Integrated Debug Rewarded adapter, its mode control and requested lifecycle tests remain unimplemented. LearnRewardedAcquisition was not changed; sealedness is authorized to change but is not considered a blocker. The repository requires an exact reserved target/session and warns cancellation requires proof no earned callback can arrive. A safe adapter still needs process-owned callback handling and exclusion of reset/mode changes during unresolved operations. Do not interpret this note as a validated baseline.

## Integrated Debug Rewarded validation - source only, unvalidated
- The Debug-only acquisition uses shared UMP permission and fullscreen gate and the official test SDK gateway. Its process-owned operation binds target and identities; only an earned callback can settle in isolated simulation storage. Dismissed operations may be retired, after which late callbacks are discarded. Uncertain invocation and storage recovery remain blocked until a definitive callback or exact-identity retry.
- Monetization Debug provides an explicit default-off integrated test mode and prevents reset, simulation and mode changes while the original operation needs its environment. Debug state is process-local and does not demonstrate commercial restart recovery. Manual SDK controls grant no educational credit.
- Added deterministic fake-callback source tests. No compilation or tests were executed; user validation is required. User-reported baseline remains 1664/1664. Commercial provenance and purchase authority remain unchanged; DEVELOPMENT remains active. See the Debug README for the device procedure and limitations.

## Batch 4.5 presentation intent - partial source work
- Added a per-request presentation intent, connected modal dismissal and cancellation to Debug and commercial invocation checks, and added a Debug delayed-load source regression. Added initial loading and failure feedback. This work has not been compiled, tested, or fully audited; do not treat FIX-01 as complete. Request cancellation cleanup, exact invocation-boundary races, commercial tests and phantom target rollback remain to be addressed.
- FIX-02 and INT-01 remain unimplemented. User-reported validated baseline before these changes: 1679/1679 with Debug and Release compilation. No Gradle or tests were run by Codex.

- A pre-handoff selection lease is marked abandoned before cleanup. If cleanup fails, a later unlock in the same process retries the exact abandoned lease; active handed-off claims are not included. This remains source-only and requires regression and lifecycle audit. Process restart does not retain this in-memory claim.

## Rewarded request cancellation - further source work, not validated
- The modal owns a per-request presentation intent and exposes cancellation during the initial availability read and SDK load. Debug and commercial paths recheck it at presentation, and callback settlement remains process-owned after invocation. The separate manual SDK cache is not used as educational Rewarded preloading.
- A process-local exact selection lease is used for newly created empty targets. Pre-handoff abandonment and never-invoked cleanup have retry paths; exact before/after candidates are retained for ambiguous writes. These paths require an independent source review and local regression, especially concurrent replacement, storage failures and lifecycle cancellation. Lease state does not survive process restart.
- Added source tests for the request lifetime, lease, loading, final invocation and cleanup paths. No Gradle, compilation or tests were executed. FIX-02 and integrated Interstitial validation remain outstanding; do not treat this note as acceptance of FIX-01.

## Integrated Interstitial work in progress - not validated
- The Debug-only graph, controlled clock, isolated policy records, lifecycle observation and test Rewarded cooldown tracking are source changes in progress. The graph is not yet connected to educational Interstitial transitions; mode controls, safe clock manipulation, diagnostics, integration coverage and manual instructions remain incomplete.
- No Gradle, compilation or tests were run for this work. Do not treat these source changes or unexecuted tests as validated, and do not update the validated baseline from them.

## Integrated Debug advertising - later source work, not validated
- Superseding the earlier work-in-progress notes: source now includes consumed pending-target cleanup and a Debug-only Interstitial graph connected to lesson and Practice bridges, with isolated in-memory policy and sequence records, controlled policy time, diagnostics, test-ad loading, Rewarded cooldown tracking and an idle-only graph reset. The Debug README contains a proposed device procedure.
- This is not an accepted baseline. The integrated graph, lifecycle and reset ownership, Practice revocation, Rewarded cancellation and recovery, and legacy pass compatibility still require a full independent static review followed by user-executed compilation, regression and device checks. No Gradle, compilation or tests were run by Codex. Preserve the existing user-reported 1679-test baseline and DEVELOPMENT 1.2 (4).

## Bounded finalization - source only
- Static review corrected Debug Rewarded gate-token acquisition so cancellation cannot interrupt ownership assignment, and drains normal Debug event queues before isolated simulation accounting is suspended.
- Source-level integration and focused regression cases exist for all three corrections, but the full requested independent audit and developer-executed validation remain outstanding. No Gradle, compilation or tests were run. Rewarded loading remains request-driven; legacy ambiguous zero-credit selections remain preserved. Integrated test advertising uses process-local state and does not establish commercial persistence, Billing or live-ad delivery.
