package com.example.learndsandalgorithm.presentation.practice

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PracticeSummaryTest {
    private fun result(id: String, topic: String?, correct: Int, total: Int) =
        PracticeResult(id, topic, correct, total, 1L)

    @Test fun bestUsesExactFractionsAndKeepsOriginalDenominator() {
        val best = bestTopicResults(listOf(result("a", "arrays", 1, 2), result("b", "arrays", 3, 5),
            result("c", "arrays", 2, 4), result("quick", null, 8, 8)))
        assertEquals(result("b", "arrays", 3, 5), best["arrays"])
        assertEquals(1, best.size)
    }

    @Test fun zeroIsAnAttemptAndInvalidResultsAreIgnored() {
        val best = bestTopicResults(listOf(result("a", "arrays", 0, 8), result("b", "trees", 1, 0)))
        assertEquals(0, best.getValue("arrays").correct)
        assertNull(best["trees"])
    }

    @Test fun recommendationsPrioritizeLowThenUnattemptedThenReinforcement() {
        val ids = listOf("arrays", "trees", "graphs")
        assertEquals("arrays", recommendPracticeTopic(ids, emptyList()))
        assertEquals("trees", recommendPracticeTopic(ids, listOf(result("a", "arrays", 7, 10))))
        assertEquals("arrays", recommendPracticeTopic(ids, listOf(result("a", "arrays", 6, 10))))
        assertEquals("trees", recommendPracticeTopic(ids, listOf(result("a", "arrays", 8, 10),
            result("b", "trees", 7, 10), result("c", "graphs", 9, 10))))
    }

    @Test fun tiesFollowEligibleOrderAndUnavailableTopicsAreExcluded() {
        val results = listOf(result("a", "arrays", 1, 2), result("b", "trees", 2, 4))
        assertEquals("trees", recommendPracticeTopic(listOf("trees", "arrays"), results))
        assertEquals("arrays", recommendPracticeTopic(listOf("arrays"), results))
        assertNull(recommendPracticeTopic(emptyList(), results))
    }

    @Test fun thresholdUsesExactFractionAndExcludesQuickResults() {
        val ids = listOf("arrays", "trees")
        assertEquals("trees", recommendPracticeTopic(ids, listOf(result("a", "arrays", 7, 10))))
        assertEquals("arrays", recommendPracticeTopic(ids, listOf(result("a", "arrays", 69, 100))))
        assertEquals("arrays", recommendPracticeTopic(ids, listOf(result("q", null, 0, 8))))
        assertEquals("trees", recommendPracticeTopic(ids, listOf(result("a", "arrays", 70, 100))))
    }
    @Test fun resultDisplayRetainsFractionsAndRealCalendarDays() {
        assertEquals("87.5%", formatPracticePercent(7, 8))
        assertEquals("0%", formatPracticePercent(0, 5))
        assertEquals("100%", formatPracticePercent(8, 8))
        assertEquals("66.7%", formatPracticePercent(2, 3))
        val today = com.example.learndsandalgorithm.data.repository.studyDayNumber(2026, 12, 28)
        assertEquals("Today", formatPracticeDay(today, today))
        assertEquals("Yesterday", formatPracticeDay(today - 1, today))
        assertEquals("2026-12-25", formatPracticeDay(today - 3, today))
        assertEquals("2024-02-29", formatPracticeDay(com.example.learndsandalgorithm.data.repository.studyDayNumber(2024, 2, 29), today))
    }

    @Test fun changingEligibilityDoesNotChangeRecordedDenominator() {
        val attempt = result("a", "arrays", 2, 5)
        assertEquals("trees", recommendPracticeTopic(listOf("trees"), listOf(attempt)))
        assertEquals("arrays", recommendPracticeTopic(listOf("arrays", "trees"), listOf(attempt)))
        assertEquals(attempt, bestTopicResults(listOf(attempt))["arrays"])
    }
}
