# R5-B1 read-only inspection (source checkpoint)

Baseline: owner confirmed R4 closure; HEAD `96b5162914bf3111c9eeab91ac90783f7e2d65bd`, clean before this batch. R5-B1 is **not complete**. The summary model and history store and their tests are not wired to the app. Topic selection now groups categories and shows eligible counts including unavailable topics; its result rows are outstanding. No build or test was run.

## REQ-004 — canonical general-question pools

Static inspection of the 446 records in `questions.json` found 164 distinct valid general questions, using the predicates in `isValidQuickQuestion` and the general-pool filter. The table follows `topics.json` curriculum order. Permanent Free means at least one nonempty alternative requirement group in `GeneralQuestionAccessCatalog` is entirely in `FreeLessonCatalog`; Premium can access all valid general questions. An active lesson pass can make additional groups eligible, but its effect depends on the active lesson and is not included in the permanent-Free baseline. DEVELOPMENT currently disables enforcement, so its effective counts are the Premium column. Shortfall is relative to eight permanent-Free questions, not a recommendation to change access or content.

| Topic ID | Permanent Free | Premium / total | Free shortfall |
|---|---:|---:|---:|
| introduction_ds | 8 | 8 | 0 |
| arrays | 5 | 8 | 3 |
| linked_list | 4 | 8 | 4 |
| stack | 5 | 8 | 3 |
| queues | 4 | 8 | 4 |
| hash_tables | 5 | 8 | 3 |
| trees | 4 | 8 | 4 |
| heap | 3 | 8 | 5 |
| graphs | 5 | 12 | 3 |
| introduction_algo | 8 | 8 | 0 |
| linear_search | 8 | 8 | 0 |
| sorting | 3 | 8 | 5 |
| brute_force | 5 | 12 | 3 |
| iteration_recursion | 5 | 8 | 3 |
| divide_conquer | 4 | 8 | 4 |
| greedy | 4 | 12 | 4 |
| backtracking | 4 | 8 | 4 |
| dynamic_programming | 4 | 8 | 4 |
| branch_bound | 4 | 8 | 4 |

The historical 16-topic deficit remains. This is a static catalog calculation, not an entitlement integration or device test. Content and access changes require a separate product decision.

## REQ-005 — source findings, separate B3

`LessonDetailScreen.kt` renders correct and selected-wrong marks after selection, but places the explanation inside the selected option's `Surface`, not independently below the options list. This is a confirmed source discrepancy against REQ-005; no correction is authorized in B1. `LessonViewModel.kt` loads saved answers and writes the original option index, while `SettingsProgressRepository.kt` stores them by lesson; restoration also depends on the existing option mapping. These are source observations, not proof of device rendering or persistence under failures.

`TopicQuizFlow.kt` requires an answer before advancing, confirms leaving an in-progress quiz, reconstructs and validates saved question/answer snapshots, revalidates canonical access on retry, assigns a new attempt ID, and retains answers for read-only review. Results navigation uses ownership and pending-navigation checks. Process-death restoration under enforced access deliberately fails closed when in-memory authorization cannot be established. Execution, accessibility and lifecycle validation remain for B3; none was run here.

## Historical checkpoint before independent integration

The isolated history store has not been integrated or validated: begin/complete ownership, restoration after uncertain writes, stale saved attempts and reset ordering require further work before production use. Completion wiring, reset integration, recent-practice UI, topic result rows, recommendation navigation/highlight and access refresh remain unimplemented. Topic selection groups both categories and exposes zero-count unavailable cards, but requires regression and device validation. The isolated summary model compares score fractions without rounding, separates Quick Quiz from topic results and uses a strict below-70% weak threshold with curriculum-order ties; its tests are unexecuted. Integration must retain original attempt identity across restore and uncertain writes without changing advertising accounting or lesson progress.


## R5-B1 independent integration candidate — 28 December 2026

The owner-approved P01/P03/P05/P03-UI-01 concepts are implemented in the source candidate: two recent completed attempts, separate per-topic best fractions, grouped cards and current eligible counts, and direct recommendation navigation to a highlighted selection (not automatic quiz start). Existing Practice modes, Home direct-topic start, quiz authorization, question content, XP/streak and advertising events are preserved. No B2/B3 correction or future functionality is authorized here. The earlier inspection matrix remains the evidence for REQ-004/005.

Persistence: `practice_history_v1` is one bounded local Settings record, owned by the existing SettingsProgressRepository. A new generation-bound ticket is issued only on a fresh canonical start or retry; completed-only writes reuse the existing attempt ID and exact topic/total, and restore never reissues a ticket. Recent and best are read separately. Reset advances the generation and clears practice results before other learning data, preserving commercial/preference keys and the existing partial-reset error path. Unreadable records are not treated as empty; uncertain completion writes are reconciled with the same result and timestamp. Old installations have no fabricated history. Legacy or unconfirmed saved sessions without a valid ticket cannot backfill a result. Storage failures are noncommercial and do not authorize ads or alter question access. A live, fresh attempt may retry its uncommitted reservation; a restored attempt may only reconcile its existing durable ticket. This is process-local consistency, not a guarantee against OS/power-loss persistence failure.

Added focused common tests and two instrumented integration methods. Source review is not a successful Gradle build or device run. The owner must execute the consolidated validation, verify the approved visual concepts, and commit only after acceptance. The 2,244 previous unit reports are historical. R5-B2 and B3 remain separate; deferred current-release items and future-version scope are unchanged.


## R5-B1 acceptance and closure — 28 December 2026

P01 Recent Practice, P03 Topic Quiz Progress, P05 Recommended Practice and P03-UI-01 grouped Topic Quiz are accepted. The owner supplied a combined validation report: 771 normalized source hashes verified, 756 protected paths, 15 intervention paths, diff checks PASS, fresh Android host 1984/1984 (15 new methods), Android app 275/275, total 2259/2259 with zero failures/errors/skips, debug install PASS, and two targeted Compose device methods PASS. The instrumented tests use actual Compose screens with fixture questions, MapSettings and simulated advertising events; they are not live billing tests. Owner manual acceptance A–E all PASS, including real quiz results, recommendation navigation, visual layout and persistence after reopening. Owner observation: “Funcionan perfectamente bien, no he visto fallos por ahora.” This supersedes earlier incomplete checkpoint and candidate-only status. No fresh iOS build; no additional validation run required for this closure. REQ-004 remains a separate B2 product decision: 92 permanent-Free eligible general questions across 19 topics, 16 pools below eight, cumulative shortfall 60, 164 unrestricted valid general questions. REQ-005 remains B3. Existing access policy and question content remain unchanged. Current-release deferred scope and future-release scope remain unchanged.
