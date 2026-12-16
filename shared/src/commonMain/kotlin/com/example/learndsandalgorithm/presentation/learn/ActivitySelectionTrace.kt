package com.example.learndsandalgorithm.presentation.learn

internal data class Activity(
    val name: String,
    val start: Int,
    val finish: Int
)

internal enum class ActivitySelectionStatus {
    INIT,
    SORTED,
    CHECKING,
    SELECTED,
    REJECTED,
    FINISHED
}

internal data class ActivitySelectionStep(
    val allActivities: List<Activity> = emptyList(),
    val sortedActivities: List<Activity> = emptyList(),
    val lastFinish: Int? = null,
    val currentActivityIndex: Int? = null,
    val currentActivity: Activity? = null,
    val selectedActivities: List<Activity> = emptyList(),
    val rejectedActivities: List<Activity> = emptyList(),
    val status: ActivitySelectionStatus = ActivitySelectionStatus.INIT,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false
)

internal object ActivitySelectionTrace {

    val defaultActivities = listOf(
        Activity("A", 1, 4),
        Activity("B", 3, 5),
        Activity("C", 0, 6),
        Activity("D", 5, 7),
        Activity("E", 3, 9),
        Activity("F", 5, 9),
        Activity("G", 8, 11),
        Activity("H", 8, 12),
        Activity("I", 2, 14),
        Activity("J", 12, 16)
    )

    fun createTrace(activities: List<Activity> = defaultActivities): List<ActivitySelectionStep> {
        require(activities.all { it.start <= it.finish }) { "Activity start must not exceed finish" }
        val steps = mutableListOf<ActivitySelectionStep>()
        // For equal finish times, process earlier starts first. A nonempty interval
        // ending at t can then be followed by all zero-duration activities at t.
        val sorted = activities.sortedWith(compareBy<Activity> { it.finish }.thenBy { it.start })
        val selected = mutableListOf<Activity>()
        val rejected = mutableListOf<Activity>()
        var lastFinish: Int? = null

        // Step 0: INIT
        steps.add(
            ActivitySelectionStep(
                allActivities = activities,
                sortedActivities = sorted,
                lastFinish = lastFinish,
                status = ActivitySelectionStatus.INIT,
                explanation = "Activity Selection: Given ${activities.size} activities. Goal: select maximum number of non-overlapping activities in chronological order (next start ≥ previous finish).",
                badgeText = "READY · ${activities.size} ACTIVITIES"
            )
        )

        // Step 1: SORTED
        steps.add(
            ActivitySelectionStep(
                allActivities = activities,
                sortedActivities = sorted,
                lastFinish = lastFinish,
                status = ActivitySelectionStatus.SORTED,
                explanation = "Sort activities by finish time ascending: ${sorted.map { "${it.name}(${it.start},${it.finish})" }}. Earliest finish leaves maximum space for future activities. Ties use earlier start first, so an interval can precede an instant at its finish.",
                badgeText = "SORTED BY FINISH TIME"
            )
        )

        for ((idx, act) in sorted.withIndex()) {
            val previousFinish = lastFinish
            val isCompatible = previousFinish == null || act.start >= previousFinish

            // CHECKING
            steps.add(
                ActivitySelectionStep(
                    allActivities = activities,
                    sortedActivities = sorted,
                    lastFinish = lastFinish,
                    currentActivityIndex = idx,
                    currentActivity = act,
                    selectedActivities = selected.toList(),
                    rejectedActivities = rejected.toList(),
                    status = ActivitySelectionStatus.CHECKING,
                    explanation = if (previousFinish == null) {
                        "Check activity ${act.name} (${act.start}, ${act.finish}). It is the first activity, so no previous finish boundary applies."
                    } else {
                        "Check activity ${act.name} (${act.start}, ${act.finish}). Start time ${act.start} vs last finish $previousFinish."
                    },
                    badgeText = if (previousFinish == null) {
                        "CHECK ${act.name} (${act.start}..${act.finish}) · NO PREVIOUS FINISH"
                    } else {
                        "CHECK ${act.name} (${act.start}..${act.finish}) VS LAST FINISH $previousFinish"
                    }
                )
            )

            if (isCompatible) {
                selected.add(act)
                lastFinish = act.finish

                // SELECTED
                steps.add(
                    ActivitySelectionStep(
                        allActivities = activities,
                        sortedActivities = sorted,
                        lastFinish = lastFinish,
                        currentActivityIndex = idx,
                        currentActivity = act,
                        selectedActivities = selected.toList(),
                        rejectedActivities = rejected.toList(),
                        status = ActivitySelectionStatus.SELECTED,
                        explanation = if (previousFinish == null) {
                            "Select activity ${act.name} (${act.start}, ${act.finish}). It is the first activity, so no previous finish boundary applies. Updated lastFinish = ${act.finish}."
                        } else {
                            "Select activity ${act.name} (${act.start}, ${act.finish}). Compatible because start ${act.start} ≥ prev finish $previousFinish. Updated lastFinish = ${act.finish}."
                        },
                        badgeText = "SELECTED ${act.name} · LAST FINISH = $lastFinish"
                    )
                )
            } else {
                rejected.add(act)
                val acceptedFinish = requireNotNull(previousFinish)

                // REJECTED
                steps.add(
                    ActivitySelectionStep(
                        allActivities = activities,
                        sortedActivities = sorted,
                        lastFinish = lastFinish,
                        currentActivityIndex = idx,
                        currentActivity = act,
                        selectedActivities = selected.toList(),
                        rejectedActivities = rejected.toList(),
                        status = ActivitySelectionStatus.REJECTED,
                        explanation = "Reject activity ${act.name} (${act.start}, ${act.finish}). Overlaps with previously selected activity (start ${act.start} < last finish $acceptedFinish).",
                        badgeText = "REJECTED ${act.name} (OVERLAPS)"
                    )
                )
            }
        }

        // FINISHED
        steps.add(
            ActivitySelectionStep(
                allActivities = activities,
                sortedActivities = sorted,
                lastFinish = lastFinish,
                selectedActivities = selected.toList(),
                rejectedActivities = rejected.toList(),
                status = ActivitySelectionStatus.FINISHED,
                explanation = "Greedy activity selection complete! Selected ${selected.size} non-overlapping activities: ${selected.map { it.name }}. Earliest-finish rule is globally optimal. Complexity: O(N log N).",
                badgeText = "COMPLETE: ${selected.size} ACTIVITIES SELECTED",
                isTerminal = true
            )
        )

        return steps
    }
}
