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
preference repositories while debug monetization is enabled.** Activity or
process recreation resets the debug environment and disables validation.

The canonical targets are `lesson_arrays_4`, `lesson_arrays_5`, and topic
`arrays`; the environment checks the catalog before applying a fixture.
All fixtures use the repository's V3 persisted format:

| Scenario | Constructed state |
| --- | --- |
| Free user | Empty record; enforcement enabled. |
| Lifetime Premium | Empty record; simulated verified Premium. |
| Lesson Pass — Partial | One earned lesson reward. |
| Lesson Pass — Ready | Two earned lesson rewards pending activation. |
| Lesson Pass — Active | One active lesson pass and one activation. |
| Topic Pass — Partial | Two earned topic rewards. |
| Topic Pass — Ready | Four earned topic rewards pending activation. |
| Topic Pass — Active | One active topic pass and one activation. |
| Expired Pass | Expired lesson pass with activation history retained. |
| Acquisition Limits Exhausted | Two sequential expired lesson passes and one expired topic pass; both counters exhausted. |
| Monetization Storage Unavailable | Empty record with simulated storage failure. |
| Premium Verification Unavailable | Empty record with simulated verification failure. |
| Pending Target Conflict | One lesson reward pending for lesson 4; lesson 5 is an alternative. |
| Protected Pending Target | Two earned rewards pending for lesson 4; switching is protected. |
| Overlapping Passes | Active lesson and topic passes covering lesson 4. |

Active expirations use their respective `PassKind` durations. Fully earned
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
still require manual validation; the clock and debug state do not persist across
Activity or process recreation.
