package com.example.learndsandalgorithm.data.repository

import kotlin.test.Test
import kotlin.test.assertEquals

class StudyStreakTransitionTest {
    @Test fun firstSameDayConsecutiveGapAndSaturation() {
        val first = StudyStreakRecord(10, 100, 1)
        assertEquals(StudyStreakTransition.Accepted(first), applyStudyStreakEvent(null, StudyStreakEvent(100, 10, null, null)))
        assertEquals(StudyStreakTransition.Accepted(first), applyStudyStreakEvent(first, StudyStreakEvent(120, 10, first, 10)))
        assertEquals(StudyStreakTransition.Accepted(StudyStreakRecord(11, 200, 2)),
            applyStudyStreakEvent(first, StudyStreakEvent(200, 11, first, 10)))
        assertEquals(StudyStreakTransition.Accepted(StudyStreakRecord(15, 500, 1)),
            applyStudyStreakEvent(first, StudyStreakEvent(500, 15, first, 10)))
        val max = StudyStreakRecord(10, 100, Int.MAX_VALUE)
        assertEquals(StudyStreakTransition.Accepted(StudyStreakRecord(11, 200, Int.MAX_VALUE)),
            applyStudyStreakEvent(max, StudyStreakEvent(200, 11, max, 10)))
    }

    @Test fun rejectsClockRollbackAndTimeZoneDoubleCredit() {
        val previous = StudyStreakRecord(10, 100, 3)
        assertEquals(StudyStreakTransition.Rejected, applyStudyStreakEvent(previous, StudyStreakEvent(99, 11, previous, 10)))
        assertEquals(StudyStreakTransition.Rejected, applyStudyStreakEvent(previous, StudyStreakEvent(101, 9, previous, 9)))
        assertEquals(StudyStreakTransition.Rejected, applyStudyStreakEvent(previous, StudyStreakEvent(101, 11, previous, 11)))
    }

    @Test fun capturedTimeZoneAndOriginalTimeAreUsedForRetry() {
        val previous = StudyStreakRecord(10, 100, 3)
        val captured = StudyStreakEvent(200, 11, previous, 10)
        assertEquals(StudyStreakTransition.Accepted(StudyStreakRecord(11, 200, 4)),
            applyStudyStreakEvent(previous, captured))
        val newer = StudyStreakRecord(12, 300, 5)
        assertEquals(StudyStreakTransition.Conflict, applyStudyStreakEvent(newer, captured))
        assertEquals(StudyStreakTransition.Conflict, applyStudyStreakEvent(previous, captured.copy(previousDayInEventZone = null)))
    }
}
