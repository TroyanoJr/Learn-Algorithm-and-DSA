package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeapExtractSiftDownTraceTest {

    @Test
    fun stepsForExtractRemovesRootAndRestoresMinHeap() {
        val initial = listOf(1, 5, 2, 9, 7, 8, 3)
        val steps = HeapExtractSiftDownTrace.stepsForExtract(initial)

        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(ExtractSiftDownEvent.EXTRACT_COMPLETE, lastStep.event)
        assertEquals(1, lastStep.extractedMin)
        assertEquals(listOf(2, 5, 3, 9, 7, 8), lastStep.heap)
    }
    @Test
    fun comparisonReportsWhenSiftingStopsWithoutSwap() {
        val steps = HeapExtractSiftDownTrace.stepsForExtract()
        val comparison = steps.last { it.event == ExtractSiftDownEvent.COMPARE_CHILDREN }
        assertTrue(comparison.explanation.contains("3) <= smaller child[5] (8)"))
        assertTrue(comparison.explanation.contains("no swap"))
        assertEquals("COMPARE 3 <= CHILD 8", comparison.badgeText)
        assertEquals(ExtractSiftDownEvent.EXTRACT_COMPLETE, steps.last().event)
    }

    @Test
    fun singletonAndInvalidInputsHaveExplicitBehavior() {
        val singleton = HeapExtractSiftDownTrace.stepsForExtract(listOf(7))
        assertEquals(listOf(ExtractSiftDownEvent.START, ExtractSiftDownEvent.EXTRACT_COMPLETE), singleton.map { it.event })
        assertEquals(emptyList(), singleton.last().heap)
        assertEquals(7, singleton.last().extractedMin)
        assertFailsWith<IllegalArgumentException> { HeapExtractSiftDownTrace.stepsForExtract(emptyList()) }
        assertFailsWith<IllegalArgumentException> { HeapExtractSiftDownTrace.stepsForExtract(listOf(2, 1)) }
    }

}
