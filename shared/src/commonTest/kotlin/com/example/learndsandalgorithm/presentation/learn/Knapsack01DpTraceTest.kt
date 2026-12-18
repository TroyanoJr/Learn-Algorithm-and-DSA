package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class Knapsack01DpTraceTest {
    @Test
    fun invalidWeightsAndCapacityAreRejectedAndZeroWeightIsUsedOnce() {
        assertFailsWith<IllegalArgumentException> { Knapsack01DpTrace.createTrace(capacity = -1) }
        assertFailsWith<IllegalArgumentException> { Knapsack01DpTrace.createTrace(listOf(Knapsack01Item("X", -1, 3)), 2) }
        val trace = Knapsack01DpTrace.createTrace(listOf(Knapsack01Item("X", 0, 3)), 0)
        assertEquals(3L, trace.last().dpTable[0])
        assertEquals(1, trace.count { it.action == Knapsack01Action.UPDATE_DP })
    }

    @Test
    fun createTraceComputes01KnapsackMaxVal7() {
        val items = listOf(Knapsack01Item("A", 2, 3), Knapsack01Item("B", 3, 4))
        val steps = Knapsack01DpTrace.createTrace(items = items, capacity = 5)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(Knapsack01Action.FINISHED, lastStep.action)
        assertEquals(7L, lastStep.dpTable[5])
    }

    @Test
    fun evaluationBadgeUsesReadableCapacityLabel() {
        val trace = Knapsack01DpTrace.createTrace()
        assertEquals(16, trace.size)
        val step = trace[13]
        assertEquals(Knapsack01Action.EVALUATE_ITEM_CAP, step.action)
        assertEquals("EVAL B AT CAP 3: EX=3 vs INC=4", step.badgeText)
        assertTrue(trace.none { " @ CAP " in it.badgeText })
        assertEquals(7L, trace.last().dpTable[5])
    }

    @Test
    fun largeValuesRemainExactInTraceAndPresentation() {
        val trace = Knapsack01DpTrace.createTrace(listOf(Knapsack01Item("A", 1, Int.MAX_VALUE), Knapsack01Item("B", 1, Int.MAX_VALUE)), 2)
        assertEquals(4294967294L, trace.last().dpTable[2])
        val frame = Knapsack01DpSceneBuilder.build(trace).frames.first { it.bestCandidate == 4294967294L }
        assertEquals(Int.MAX_VALUE.toLong(), frame.sourceValueBeforeUpdate)
        assertFailsWith<IllegalArgumentException> { Knapsack01DpTrace.createTrace(capacity = Int.MAX_VALUE) }
    }
}
