package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeapInsertSiftUpTraceTest {

    @Test
    fun stepsForInsertPerformsSiftUpAndRestoresMinHeap() {
        val initial = listOf(2, 5, 3, 9, 7, 8)
        val steps = HeapInsertSiftUpTrace.stepsForInsert(initial, valueToInsert = 1)

        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(InsertSiftUpEvent.SIFT_UP_COMPLETE, lastStep.event)
        assertEquals(listOf(1, 5, 2, 9, 7, 8, 3), lastStep.heap)
    }
    @Test
    fun stoppingBelowRootReportsTheActualComparison() {
        val steps = HeapInsertSiftUpTrace.stepsForInsert(valueToInsert = 8)
        val comparison = steps.last { it.event == InsertSiftUpEvent.COMPARE_PARENT }
        assertEquals(6, comparison.currentIndex)
        assertTrue(comparison.explanation.contains("8 >= parent 3"))
        assertTrue(comparison.explanation.contains("no swap"))
        assertEquals("COMPARE 8 >= PARENT 3", comparison.badgeText)
        assertTrue(steps.last().explanation.contains("Stopped at index 6"))
        assertEquals(6, steps.last().currentIndex)
        assertEquals(listOf(2, 5, 3, 9, 7, 8, 8), steps.last().heap)
    }

    @Test
    fun acceptsEmptyAndRejectsInvalidMinHeap() {
        assertEquals(listOf(4), HeapInsertSiftUpTrace.stepsForInsert(emptyList(), 4).last().heap)
        assertFailsWith<IllegalArgumentException> { HeapInsertSiftUpTrace.stepsForInsert(listOf(2, 1), 3) }
    }

}
