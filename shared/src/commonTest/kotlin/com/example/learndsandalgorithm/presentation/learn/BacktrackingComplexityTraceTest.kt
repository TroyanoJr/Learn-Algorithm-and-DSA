package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class BacktrackingComplexityTraceTest {

    @Test
    fun createTraceComparesPrunedVsUnprunedElementChecks() {
        val steps = BacktrackingComplexityTrace.createTrace(array = listOf(1, 2, 5, 8), limit = 2)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(ComplexityAction.FINISHED, lastStep.action)

        // Unpruned evaluates all 4 elements
        assertEquals(4, lastStep.unprunedElementChecks)

        // Pruned halts at element 5 (> 2), resulting in 3 element checks
        assertEquals(3, lastStep.prunedElementChecks)
        assertTrue(lastStep.prunedElementChecks < lastStep.unprunedElementChecks)
    }
    @Test
    fun bothStrategiesFindExactlyTheSameValidPositionsForSortedAndUnsortedInputs() {
        for (input in listOf(listOf(5, 1, 1), listOf(1, 2, 5, 8), listOf(3, 2, 1, 0), emptyList(), listOf(-1, 2, 2))) {
            val trace = BacktrackingComplexityTrace.createTrace(input, 2)
            val exhaustive = trace.filter { it.action == ComplexityAction.EVALUATE_UNPRUNED && (it.currentValue ?: error("missing value")) <= 2 }.map { it.currentIndex }
            val pruned = trace.filter { it.action == ComplexityAction.EVALUATE_PRUNED }.map { it.currentIndex }
            assertEquals(exhaustive, pruned)
            val final = BacktrackingComplexitySceneBuilder.build(trace).frames.last()
            assertEquals(input.indices.filter { input[it] <= 2 }, final.pruned.indices.filter { final.pruned[it] == ComplexityElementState.VALID })
            if (!final.sortedInput) {
                assertEquals(input.size, final.step.prunedElementChecks)
                assertEquals(null, final.haltIndex)
                assertEquals(0, final.savedElementChecks)
            }
        }
    }

}
