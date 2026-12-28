package com.example.learndsandalgorithm.data.repository

/** Time-zone-dependent values must be captured at the event, not during recovery. */
internal data class StudyStreakEvent(
    val millis: Long,
    val localDay: Long,
    val previous: StudyStreakRecord?,
    val previousDayInEventZone: Long?
)

internal sealed interface StudyStreakTransition {
    data class Accepted(val streak: StudyStreakRecord) : StudyStreakTransition
    data object Rejected : StudyStreakTransition
    data object Conflict : StudyStreakTransition
}

/**
 * [event.previous] binds the captured time-zone calculation to the exact predecessor.
 * An event must be reconciled in order; an out-of-order retry must not overwrite newer state.
 */
internal fun applyStudyStreakEvent(
    current: StudyStreakRecord?,
    event: StudyStreakEvent
): StudyStreakTransition {
    if (event.previous != current) return StudyStreakTransition.Conflict
    if (current == null) {
        if (event.previousDayInEventZone != null) return StudyStreakTransition.Conflict
        return StudyStreakTransition.Accepted(StudyStreakRecord(event.localDay, event.millis, 1))
    }
    if (event.previousDayInEventZone == null) return StudyStreakTransition.Conflict
    if (event.millis < current.lastMillis || event.localDay < current.lastDay) return StudyStreakTransition.Rejected
    if (event.localDay == current.lastDay) return StudyStreakTransition.Accepted(current)
    if (event.previousDayInEventZone >= event.localDay) return StudyStreakTransition.Rejected
    val consecutive = current.lastDay != Long.MAX_VALUE && event.localDay == current.lastDay + 1
    val count = if (consecutive) (current.count.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 1
    return StudyStreakTransition.Accepted(StudyStreakRecord(event.localDay, event.millis, count))
}
