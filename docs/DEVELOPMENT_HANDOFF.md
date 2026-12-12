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
