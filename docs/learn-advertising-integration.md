# Learn advertising integration — work in progress

## Batch F source audit (partially installed; local validation pending)

The current policy record version is 7. In addition to the V6 Rewarded resolution identity, it
stores the last resolved sequenced Practice identity/disposition and Interstitial identity/fact.
Older records remain readable; where they lack exact resolution evidence, recovery cannot infer
that an unrelated operation was acknowledged. This is bounded last-record evidence, not an
unbounded replay log. The shared cutover reconciliation helper validates existing records and
retries recorded operations. The Debug startup coordinator persists and resumes a staged plan.
An explicit Debug action can authorize clean accounting only if the policy, all producer records,
the cutover marker, and the separate authorization record are absent. The authorization and plan
are retained in separate no-backup AtomicFiles and bound by an exact ID. Existing historical
records are not treated as verified legacy provenance and remain blocked without an independent source.

The Debug application advertising path fails closed at startup when its provenance provider cannot
verify a plan. The explicit clean-accounting action may retry a blocked clean initialization.
The normal application graph does not expose policy owners,
Practice advertising accounting, or Rewarded acquisition while blocked; the final SDK authority
also checks startup admission. Ordinary educational flows remain available. The separate official
test-ad Debug controls continue to use the shared consent and fullscreen foundation. READY requires
the explicit local authorization and reconciliation; it does not establish commercial entitlement
or bypass consent, SDK, host, route, and fullscreen checks.
The authorization only applies to a new Debug accounting history; it never migrates an existing
legacy record. Interrupted plans resume using their original identity and persisted stages. An
uncommitted Interstitial sequence can advance only from a durably recorded exact never-invoked fact;
no presentation count or dismissal is invented. A prepared operation without a fact remains pending.
Startup reconciliation checks all producer records and policy identities before replay. It retains
unconfirmed Practice evidence, active or unbound attempts, and Rewarded or Interstitial operations
without sufficient terminal evidence; such state blocks advertising admission without changing
educational navigation. The non-backed-up local authorization is a user-approved Debug trust
decision, not independently verified historical provenance. Existing legacy records require an
independent verifier which is not installed. Automated tests, compilation, backup/transfer behavior,
and actual SDK callbacks remain pending local and device validation.

### Android backup boundaries

The Debug manifest references legacy full-backup and Android 12+ data-extraction rules. Both
exclude the four dedicated advertising preferences files (`interstitial_policy_v5.xml`,
`interstitial_sequence_v1.xml`, `rewarded_sequence_v1.xml`, and `practice_completion_v1.xml`)
from cloud backup; the Android 12+ rules also exclude them from device transfer. The separate
`monetization_v1.xml` remains eligible for backup because it also contains legitimate Lesson Pass
and entitlement data. Educational settings and progress are not excluded by these rules.

These rules affect backups created under this configuration; they do not prove the origin or
freshness of records from an older backup, and they cannot distinguish every restore of missing
records from a fresh installation. Explicit Debug authorization is a bounded product choice, not
proof that an older backup did not omit advertising records. The local authorization marker and
backup exclusions cannot detect coordinated rollback of all local state.
Do not treat exclusion as arbitrary local rollback protection or as permission to reset missing
watermarks. Android backup and transfer behavior still requires device validation.

The explicit Debug validation graph is distinct from the application advertising graph: it uses the process-owned
`DebugConsentProcess` foundation, a Debug-only non-premium test entitlement, and the official test
ad backends. `FullscreenAdController.show` acquires its own gate token. The E1/E2 interstitial
owner already holds the policy permit and token at its gateway boundary, so forwarding that call to
`show` would acquire the gate twice. The Debug `PolicyInterstitialGateway` uses the same
single-load controller's policy-owned path instead; it captures the exact ready ad and leaves gate
settlement to the policy. It still requires a real serialized authorization implementation before
use. The
Rewarded coordinator also explicitly rejects official test-ad provenance for monetization. Do not
turn either test path into evidence of commercial entitlement or an earned Lesson Pass.
The Debug Rewarded backend now exposes typed dismissal and failure callbacks separately from its
earned callback. The installed test-only `TestRewardedSdkGateway` retains single-use, one-hour freshness
and preserves a late earned callback independently of dismissal. Its provenance is explicitly
official test advertising and `commercial` is false, so it cannot grant Lesson Pass progress.

`AdvertisingFoundation` defaults to disabled advertising and unknown commercial entitlement. The
only non-premium result found in the Android application graph belongs to the isolated Debug test controller.
The Debug composition root now installs a process-owned V5 policy, Android storage and clock,
Interstitial journal, gateway and lifecycle stream for the normal app container. Its actual
commercial entitlement remains UNKNOWN, no verified entitlement updater is installed, and the
gateway therefore cannot present an ad. A process-owned Rewarded coordinator is connected with
the official test-only gateway, which refuses Lesson Pass acquisition. The normal Debug app also
feeds its Practice events and lifecycle boundaries to the process-owned tracker and candidate
journal. Its verifier deliberately refuses confirmation until a trusted original-attempt and
entitlement authority is available, so no Practice completion can be counted or presented yet.
The simulation container is kept
separate from this graph. An implementation
must coordinate final entitlement, consent, current host, exact ready ad, route lease and Practice
authorization with revocation and the actual SDK call; point-in-time `eligibility()` and a later
`show()` alone do not establish that atomic boundary. `LearnRouteLease.invokeWhileCurrent` now
serializes lease invalidation with the non-suspending gateway invocation; this covers the route
lease only and does not claim to serialize the other authorization sources. The policy also
nonblockingly holds its exact live permit, transition and existing gate token over invocation;
failure to acquire any of those locks skips the opportunity. Learn and Practice pass their current
opportunity predicate to the final gateway check. The gateway invocation must remain short and must
not wait for work that needs the policy, gate, transition or route-lease locks.
The invocation path additionally holds the current Learn completion and lesson-session locks, or
the current Practice bridge lock, so their in-process invalidations cannot cross the invocation.
The invocation lock order is policy, transition, fullscreen gate, route lease, then the applicable
completion/bridge and lesson-session lock. Consent state can serialize its own updates via
`runIfPermitted`, but the platform authority and producer must establish and document a compatible
lock order for consent, entitlement, host and question authorization before installing the gateway.

The Debug process lifecycle adapter aggregates started Android Activities using weak,
identity-matched references and reports duplicate starts and stops idempotently. An unexpected
missing boundary fails observation closed. The shared gate can provide one process-owned stream of
occupied/unoccupied boundaries to `AdvertisingLifecycleBoundaries`, which submits Practice
environment events at their source. The policy marks an interval uncertain synchronously until
the queued boundary is processed, discards the open interval, and uses the captured foreground
time for session transitions. Out-of-order or lost observations suppress further reliable
accounting. This adapter is installed in the Debug process graph and has not been
validated on an Activity or device.

In Debug, the existing process-owned UMP controller requests one consent refresh when a bound host
is resumed. A required form left pending can be retried on a later resumed host or from the existing
Debug controls; the existing privacy-options control remains conditional on UMP's status. The
controller reads the SDK's `canRequestAds` snapshot and shares the fullscreen gate. This lifecycle
wiring does not install a commercial entitlement provider or enable the policy gateway.
The Learn owner now captures an ad identity at the tap as Practice already did. The SDK adapter
checks that same identity on invocation; replacing the ready object cannot satisfy the earlier tap.
Legacy test gateways retain their existing default adapter and do not establish this SDK guarantee.

Android monetization currently writes one `monetization.v1.state` preference via synchronous
`commit` and fail-stops after an ambiguous failure. A Debug Android adapter now provides
a separate V5 policy record with the same fail-stop behavior and a process-wide coordination key.
A Debug Android policy clock samples wall time, `elapsedRealtime`, and the OS boot count;
an unavailable boot count throws rather than inventing a new identity. Its device behavior and
backup/reinstall characteristics have not been validated.
Neither the monetization record nor the independent policy
write supplies an atomic transaction across producer allocation, policy accounting and reward
settlement. A producer must durably retain the original sequence and operation, and recover
idempotently around each separate write; it must not interpret a failed commit as proof that the
write did not happen. The iOS adapter itself documents that durable persistence is not established.

`DurableRewardedSequences` can persist one unresolved Rewarded allocation
and its exact session, presentation and event IDs in a separate record. It records a received
terminal or verified-never-invoked fact before V5 verifies that fact, and acknowledges it only after
V5 accepts or recognizes it. Reopening the journal retains the original pending entry; a write
failure poisons the record for that process. Only one pending entry and the most recent acknowledged
entry are stored. The same record now issues IDs from a persisted namespace and monotonic counter;
the Debug Android factory creates its namespace with `UUID.randomUUID()`. An identity issued
but not yet bound blocks further issuance until an independent proof establishes no reservation or
presentation exists. The Rewarded process owner now requires this journal to be the exact policy
tracking producer, and can clear an unbound identity while the monetization repository lock proves
there is no live reservation or pending evidence. The separate journal write remains ambiguous on
failure and is retried only from the persisted original identity. A restored or cloned backup can roll back the local counter or duplicate the
namespace; cross-installation uniqueness is not established by this local record alone.
This is not yet a complete trusted producer: migration from an existing V5 watermark and
rollback-resistant identity authority remain outstanding.
The coordinator can now record the exact earned callback and its observed timestamp in the Rewarded
journal. On restart, the journal can reconstruct evidence only when all saved IDs still match the
repository's original binding; repository reconciliation remains responsible for idempotent pass
progress. An earned callback without a reliable timestamp remains unresolved rather than receiving
an invented timestamp. A process death before callback evidence reaches durable storage can still
lose that evidence.
`PolicyRewardedTracking.recoverDurable` can replay an already recorded exact terminal fact and
idempotently acknowledge it after V5 accepts it; the Rewarded coordinator calls this only when no
live operation is owned. The Debug coordinator installs this recovery path. A pending entry
without a recorded fact remains unresolved. The journal cannot establish lost callback evidence, and must not be wired
as commercial authority until those prerequisites are addressed. The Practice producer is installed
in the Debug graph with the conservative verifier described below.

When durable Rewarded identities are used, `RewardedProcessOwner` now requires the matching
tracking producer and an `AtomicRewardedPresentationGateway`. Immediately before that gateway call,
the coordinator holds the exact repository binding and existing fullscreen token. The gateway
must still serialize the current SDK ad, host, actual consent and independently verified commercial
entitlement with revocation; no production implementation is installed. The Debug Android
authorization adapter defaults to unknown entitlement, re-reads UMP's actual `canRequestAds`,
checks the resumed host and exact policy invocation window, and serializes permission and
entitlement updates. A verified entitlement source and complete Practice verifier remain absent.
An official test gateway
remains ineligible for Lesson Pass accounting. The action under the repository and gate locks must
be short, synchronous and must not wait for work requiring those locks.

The Debug `DurablePracticeCompletions` journal retains one unconfirmed candidate emitted by
its tracker before calling an independently supplied verifier. The normal Debug quiz requests a
durable namespace-and-counter attempt ID for an eligible eight-question set; if issuance is
unavailable, the quiz falls back to its existing UI-only identity. The dispatcher rejects an
unissued start before tracker mutation without suppressing subsequent events. The next identity
request waits for prior events and retries the oldest durable record before allocation.
Only a verified original can receive
the next Practice sequence; acknowledgement requires the exact confirmed record and an accepted V5
result. A new pending candidate revokes the previously acknowledged presentation authorization.
The included tests use a fake verifier. The Debug graph binds its issued identity and exact
canonical question set durably before capturing the candidate. Its verifier requires verified
non-Premium entitlement and uses the same serialized consent and entitlement boundary at
presentation. No verified entitlement source is installed, so it currently refuses confirmation and
presentation. V5 cutover, backup-rollback protection and an independently verified entitlement
adapter remain absent, so this is not production activation.
Identity issuance waits only briefly for earlier dispatcher events; timeout or storage failure falls
back to a UI-only ID and cannot create advertising evidence. An issued-but-unbound or legacy
unverified record is retained for recovery. Issuing a later attempt permanently revokes an earlier
Practice opportunity, including when the later attempt does not qualify.
The durable Practice producer refuses final invocation unless its verifier also implements a
serialized revocation boundary; a snapshot-only verifier is insufficient.

The Debug `DurableInterstitialSequences` journal retains one allocation, its exact activity
and presentation identity, and a conservative invocation phase. A prepared entry does not establish
invocation or a terminal outcome; only the live owner may record verified non-invocation or the
matching terminal callback. `LearnInterstitialProcess` records these facts before V5 settlement
and acknowledges after successful policy resolution. Recovery can replay a recorded fact or
reconcile an already settled original sequence; a prepared entry without a fact remains unresolved.
The policy and producer use separate writes, so an ambiguous producer write retains the entry and
fail-stops that process. The Debug graph installs this journal and storage, but they do not
establish process-death proof and still need V5 cutover and an available verified entitlement.

For the installed Next-Gen SDK family, Google's [Rewarded guide](https://developers.google.com/admob/android/next-gen/rewarded)
shows a separate earned-reward listener, and the [fullscreen event reference](https://developers.google.com/admob/android/next-gen/reference/com/google/android/libraries/ads/mobile/sdk/common/AdEventCallback)
describes dismissal and presentation-failure events. The consulted Next-Gen references do not
establish that dismissal proves no earned callback can arrive later. The callback-order claim for
the Legacy SDK cannot be applied to this SDK family. A process death before an earned callback is
durably recorded cannot be repaired from a dismissal, a timeout, or a restored Results screen.
These are source observations, not device validation or a claim that F is implemented.

The Learn view model submits only a new `CompletionResult.Completed` from its active authorized
`LessonSession`. The educational completion and XP have already been committed before this call;
an exception from the accounting sink cannot reverse the success state. Already-completed,
unconfirmed, failed and review flows do not submit a new completion.

`LearnCompletionBridge` accepts an independently owned process scope and the existing
`InterstitialPolicy`. It checks the exact active canonical session before placing immutable
completion records into a bounded, ordered queue. Queue overflow, stopped scope, policy failure or
invalid accounting marks `accountingReliable` false. A future continuation owner must refuse
advertising when this state is false. If the process ends between educational persistence and
advertising accounting, the educational completion remains valid but the activity may be lost;
the policy must not invent it from a restored screen.

The normal Debug app now supplies its process-owned container, sink, policy and Interstitial owner
after the lesson catalog is available. Release and iOS retain the disabled defaults. The process
scope is independent of the composable and Activity, and commercial authorization remains unknown.

Celebration Continue has its own callback, separate from ordinary Next and Back. Navigation
accepts it only while the original session, completion event and next-lesson selection remain
current. If a process-owned `LearnInterstitialProcess` is injected, it checks the recorded
completion and destination authorization, opens the policy transition, evaluates readiness, and
allocates a verified sequence only after eligibility. It rechecks destination, route lease and
policy immediately before invoking the gateway. Ineligible or unavailable opportunities follow
the ordinary authorized navigation path without waiting for ad loading. A live or ambiguous
presentation waits for its real terminal callback; a stale UI lease cannot navigate afterward.
An unrelated continuation receives `BUSY`, not another lease's presentation result, and may
retry after the fullscreen owner ends. The UI clears only its own lease on failure or cancellation
and performs the immediate route mutation under an atomic availability check on the existing shared
gate. No fullscreen owner can acquire that gate during the non-suspending route action. A verified terminal callback is owned by a
separate live-process settlement scope, so cancellation of the opportunity or UI waiter does not
discard it. If no terminal callback arrives, the exact permit and accounting remain unresolved.

The interstitial owner retains only immutable IDs, one lease and the policy permit, not a screen,
Activity or navigation callback. Its gateway must atomically serialize the final route/host check
with invocation, use the existing policy gate without acquiring another, and distinguish proven
non-invocation from ambiguity. The sequence producer must durably allocate and attest abandonment.
The Debug graph supplies a test-ad gateway, allocator and lifecycle wiring; their executable and
device validation remains pending. A cancelled process owner after an ambiguous invocation leaves the policy
unresolved rather than fabricating termination. If allocation is known but commitment was not
attempted, verified abandonment is attempted. After a cancelled commitment call, abandonment is
attempted only when a readable record proves there is no pending commitment; an ambiguous write
retains the original producer-owned identity for F recovery. Allocation failures before the
identity is returned likewise require the producer's durable allocation record for recovery.

Unlock can accept a process-owned `LearnRewardedAcquisition`. It rechecks the canonical target and
pending-target state, uses the existing repository to select that target, and only requests an ad
after the user's explicit action. A fully earned pass uses the repository activation path instead.
The owner rejects duplicate requests, official test-ad gateways, and unresolved recovery states;
its scope and the coordinator's settlement outlive the modal. Progress is refreshed from the
repository, and a refresh or settlement failure does not request another ad.

`RewardedCoordinator` accepts a process-owned tracking boundary after exact identity binding and
before invocation. It reports never-invoked aborts and verified terminal callbacks to the boundary;
a dismissal is reported before releasing the gate. `PolicyRewardedTracking` connects that boundary
to the existing policy and an injected durable sequence producer. If tracking is unavailable,
voluntary acquisition can proceed only when an injected durable suppression proves interstitials
will remain blocked. No such platform producer, suppression or SDK fact authority is installed by
default. The optional legacy coordinator default preserves standalone behavior and is not sufficient
for a Learn integration. If suppression was used with an allocated but untracked sequence, its exact
session, presentation, event, sequence and terminal fact remain associated until the producer
confirms durable recovery ownership. Suppression resolution must be durable and idempotent; partial
success is retried without repeating a confirmed step. Process-death recovery of those records is
an F prerequisite and never treats an invoked presentation as never invoked.

E2 and platform/SDK work in F remain separate prerequisites. The shared integration is still being
verified; no platform producer or actual advertisement presentation is claimed here.

## Practice integration in progress

Practice currently saves a new opaque UI attempt ID alongside its original question snapshots;
restoration and review do not create a new ID. This ID alone is not proof of durable allocation,
authorization, completion, or a policy sequence. A platform producer must bind the exact original
attempt and ordered sequence durably and supply the policy's independent authority. An old saved
attempt without an ID must not receive a replacement solely to make advertising possible.

`PracticeCompletionBridge` serializes delivery of the producer's oldest confirmed immutable record
to the existing V5 policy. The producer must retain an ambiguous original operation and retry that
same record. Counted, duplicate, and cooldown outcomes can be acknowledged; a duplicate never
recreates a fresh in-process opportunity. A failed or ambiguous acknowledgement suppresses the
opportunity. The policy canonicalizes question sets independent of question order and retains its
existing cooldown. Before presentation, the producer must recheck current authorization of the
same canonical questions and synchronously revoke that authorization when entitlement or catalog
state changes; both checks default to refusal. The owner checks that revocation after its final
fullscreen accounting suspension. The bridge is not installed by default and does not create
producer authority.
For a permanently abandoned allocation, `abandonOldest` submits the original sequence to the same
V5 policy, which independently verifies the producer's abandonment proof. The producer must expose
the oldest record across completions and abandonments and durably acknowledge the exact result;
missing proof, gaps or ambiguous acknowledgement remain unresolved. Defaults reject abandonment.
An empty poll preserves a prior counted opportunity only when the producer independently proves
that no unresolved records exist; the default cannot prove this. New allocation must synchronously
revoke the prior authorization before that allocation becomes visible.
The F gateway must serialize that final question-authorization/lease check, current consent,
verified commercial entitlement, host and ad readiness with actual SDK invocation and revocation;
a cached Boolean with independently changing entitlement is insufficient. The Practice gateway
capability defaults to disabled, so a Learn-only gateway does not allocate Practice presentation
accounting; its Practice entry point also defaults to verified non-invocation. Practice checks a
nonblocking ready snapshot and the currently counted, authorized attempt at the tap before scheduling
any opportunity. It also captures an opaque identity for the ready ad; the F gateway must verify that
same identity at invocation and cannot substitute a later-loaded ad. An ad loaded or an activity
accounted afterward cannot satisfy that request. Calls
to its process-owned predicate begun after the invocation method returns are rejected; the gateway
must also serialize any in-flight predicate call with invocation and revocation.

`LearnInterstitialProcess` now exposes a Practice operation through the same process-owned lock,
policy permit, fullscreen gate and terminal settlement used for Learn. Its producer must explicitly
implement durable Practice presentation allocation; the default rejects allocation. The explicit
Results action calls this owner only for Practice-origin routes when a bridge is injected; its
route lease is invalidated on review, retry, Back or disposal. Navigation commits under the shared
gate. Home-origin return, generic Back and all other transitions do not request a presentation.
An invalid saved origin may still use the existing navigation fallback, but is never advertising
evidence and cannot request a Practice presentation.
Results actions recheck the current attempt and screen state before requesting a presentation and
again before committing navigation; retained callbacks from review, retry, loading or a replaced
attempt cannot start an old opportunity. Review and retry route changes also use the gate.
With the owner installed, generic quiz Back and loading-error returns also commit through the shared
gate; if it is occupied, they remain on the current screen rather than crossing a fullscreen owner.
When no interstitial owner is installed, Practice navigation still checks the application's gate.
An injected owner using a different gate is rejected for Practice navigation; platform construction
must supply one shared gate to the application, policy and all fullscreen operations.
The optional Practice event port reports attempt and answer transitions, but none of these UI
notifications is authoritative: the producer must independently verify every fact, retain its own
durable records, and treat abandonment as a claim rather than proof of permanent non-invocation.
The process-local tracker can decline events for a nonqualifying or unverified attempt. A producer
must not reserve an ordered qualification sequence merely on `started`; it must allocate only for
an independently verified candidate or retain explicit durable recovery/abandonment ownership.
`PracticeAttemptDispatcher` offers a bounded ordered process-scope handoff; dropped events, stopped
scope or delegate failure suppress that bridge for the rest of the process. The producer must still
recover any durable operations using their original identities. Its consumer defaults to
`Dispatchers.Default`, keeping producer work out of the UI callback; any platform override and
clock source must preserve that nonblocking property. Timestamp capture and queue insertion are
serialized together across UI and platform submitters; the platform must still report each actual
foreground and fullscreen boundary at the correct time.
The optional `PracticeAttemptTracker` accumulates eight distinct valid question IDs, observed answers
and eligible monotonic time without using score. It emits an **unconfirmed candidate**, never a
policy completion. `PracticeAttemptDispatcher` can timestamp events at submission and feed this
tracker, but only when a platform owner supplies a monotonic clock and serializes a complete stream
of foreground and shared-fullscreen boundaries. Unobserved intervals are discarded, restored UI
cannot reconstruct missing process evidence, and regressing timestamps discard the attempt.
Disposal suspends the attempt without declaring abandonment; only restoration of the same ID and
question order can resume it. Completion notifications while it is suspended cannot qualify it.
Timing starts only when the active question screen has entered the composition; loading and the
interval between restoration and display do not count.
Each visible screen has an opaque process-local owner token. Answer, completion, suspension and
abandonment events must match that exact owner; a late event from a retired screen cannot alter the
new screen's evidence, including when the late event carries an older timestamp. These tokens
contain no screen, Activity or navigation reference.
The producer must independently validate current question authorization and durably bind the
candidate to its original sequence before confirming it. The candidate sink may return only after
durably accepting the exact record. If it throws, the tracker retains that original candidate in
memory and refuses to replace it. Recovery observes the dispatcher failure and waits for its worker
to stop before retrying that same candidate; it must not race the consumer. Process
death before durable acceptance still requires F recovery and cannot be reconstructed from Results.
The current educational completion
does not have a durable Practice completion record, and no trusted lifecycle or fullscreen source is
installed by default. Consequently this partial integration cannot yet
submit a verified Practice completion or present a Practice interstitial. F must provide and validate
the lifecycle, fullscreen observation, durable sequence and recovery guarantees before enabling it.

Catalog inspection (current JSON, distinct general-question IDs): Linked List has five questions;
the other 16 topics have eight each. With access enforcement enabled and only permanently free
lessons available, the respective counts are Arrays 5, Backtracking 4, Branch and Bound 4,
Brute Force 2, Divide and Conquer 4, Dynamic Programming 4, Graphs 2, Greedy 1, Hash Tables 5,
Heap 3, Iteration and Recursion 5, Linear Search 8, Linked List 2, Queues 4, Sorting 3,
Stack 5, and Trees 4. Unlocks and verified Premium can change these counts. Quick Quiz's valid
distinct pool contains 403 questions with unrestricted access and 173 with only the permanently
free lessons, applying the existing canonical access mapping. Neither selection nor educational
access is changed by the advertising threshold.

Before any F activation, local and device validation must cover: an eight-question attempt at and
below 60 seconds; a seven-answer or abandoned attempt; pause, background, fullscreen interruption,
restore, review and retry; the 30-minute reordered-question cooldown; free, unlocked and Premium
question access; explicit Results Back to Practice versus Home-origin and system Back; unavailable
ads; repeated taps; consent and Rewarded contention; cancellation, duplicate callbacks, missing
terminal callback and process recovery. Confirm that quiz scoring and navigation remain unchanged.
No live form or actual ad presentation is established by these shared-code changes.

### E2 source and validation status

| Area | Current source boundary | Remaining validation or dependency |
| --- | --- | --- |
| E2.1 identity | A new attempt gets a saveable UI ID and retains its question snapshot; the producer must attest the original identity. | Durable uniqueness, process-death recovery, and actual Compose restoration require validation. |
| E2.2 qualification | The tracker requires eight distinct validated IDs, eight observed answers, and 60 seconds; V5 owns the question-set cooldown. | A trusted canonical authorization source is required; tests are unexecuted. |
| E2.3 active time | Source-stamped visible-screen, foreground, and fullscreen boundaries drive a conservative monotonic accumulator. | F must supply and validate a complete serialized platform boundary stream. |
| E2.4 delivery | The bridge delivers the oldest confirmed producer record or verified abandonment through V5, retaining ambiguity for recovery. | F must provide durable sequence ownership, authority, and recovery. |
| E2.5 Results action | The explicit Results callback is guarded by attempt, screen owner, saved origin, and shared-gate navigation. | Actual UI trigger coverage and device behavior remain unverified. |
| E2.6 shared safety | Learn and Practice share the process owner, lease, policy permit, gate, and terminal settlement; Practice gateway invocation defaults to non-invocation. | F must implement the atomic platform gateway contract and validate ambiguous SDK callbacks. |
| E2.7 review | Focused source tests and this documentation are present. | Compilation, test execution, build/isolation checks, and manual acceptance are pending locally. |

The E2 tests are written but have not been run. The existing reported E1 baseline is not a new test
execution. At the repository root, the requested local Android checks are:

```powershell
.\gradlew.bat :shared:testAndroidHostTest :androidApp:testDebugUnitTest --console=plain
.\gradlew.bat :androidApp:assembleDebug :androidApp:assembleRelease --console=plain
git diff --check
git status --short --branch
```

After both Gradle commands succeed, these PowerShell commands inspect the Release dependency tree,
packaged manifest and defined DEX classes. They use the SDK location and build-tools version observed
in this workspace; print and confirm the selected APK before interpreting the output. Each search
should have no matching lines. The DEX extraction directory is left in the temporary directory for
inspection.

```powershell
.\gradlew.bat :androidApp:dependencies --configuration releaseRuntimeClasspath --console=plain | Select-String 'com\.google\.android\.libraries\.ads\.mobile\.sdk|com\.google\.android\.ump|ads-mobile-sdk|user-messaging-platform'
$releaseApk = (Get-ChildItem .\androidApp\build\outputs\apk\release -Filter '*.apk' | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
$releaseApk
$aapt = 'D:\Android\Sdk\Sdk\build-tools\36.1.0\aapt.exe'
$dexdump = 'D:\Android\Sdk\Sdk\build-tools\36.1.0\dexdump.exe'
& $aapt dump xmltree $releaseApk AndroidManifest.xml | Select-String 'com\.google\.android\.gms\.ads|com\.google\.android\.ump|com\.google\.android\.libraries\.ads'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$dexDir = Join-Path $env:TEMP ('practice-release-dex-' + [guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $dexDir | Out-Null
$zip = [System.IO.Compression.ZipFile]::OpenRead($releaseApk)
try { $zip.Entries | Where-Object { $_.FullName -match '^classes\d*\.dex$' } | ForEach-Object { [System.IO.Compression.ZipFileExtensions]::ExtractToFile($_, (Join-Path $dexDir $_.Name)) } } finally { $zip.Dispose() }
Get-ChildItem $dexDir -Filter '*.dex' | ForEach-Object { & $dexdump $_.FullName | Select-String 'Lcom/google/android/libraries/ads/mobile/sdk/|Lcom/google/android/ump/|Lcom/example/learndsandalgorithm/(DebugAdvertisingIntegration|DebugConsentIntegration|GoogleRewardedBackend|GoogleInterstitialBackend)' }
```

None of these checks has been executed for E2. The absence of matching output is meaningful only
after confirming that the commands succeeded, that the selected APK is the intended freshly built
Release artifact, and that at least one DEX file was extracted.
