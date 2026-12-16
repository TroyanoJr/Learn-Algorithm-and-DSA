package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GreedyFundamentalsTraceTest {
    @Test
    fun nonnegativeIndependentCostsAndBudgetKeepEverySelectionFeasible() {
        kotlin.test.assertFailsWith<IllegalArgumentException> { GreedyFundamentalsTrace.createTrace(budget = -1) }
        kotlin.test.assertFailsWith<IllegalArgumentException> { GreedyFundamentalsTrace.createTrace(listOf(-1, 2), 3) }
        val zero = GreedyFundamentalsTrace.createTrace(listOf(0, 0, 1), 0)
        assertEquals(listOf(0, 0), zero.last().chosenDistances)
        assertEquals(0, zero.last().remainingBudget)
        assertTrue(zero.all { it.remainingBudget in 0..it.totalBudget })
        val extreme = GreedyFundamentalsTrace.createTrace(listOf(Int.MAX_VALUE, 1), Int.MAX_VALUE)
        assertEquals(listOf(1), extreme.last().chosenDistances)
        assertTrue(extreme.all { it.chosenDistances.sumOf(Int::toLong) + it.remainingBudget == it.totalBudget.toLong() })
        assertTrue(GreedyFundamentalsTrace.createTrace(emptyList(), 0).last().chosenDistances.isEmpty())
    }


    @Test
    fun createTraceComputesCorrectGreedyStops() {
        val steps = GreedyFundamentalsTrace.createTrace(listOf(2, 3, 4, 6), budget = 10)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(GreedyFundamentalsStatus.FINISHED, lastStep.status)
        assertEquals(listOf(2, 3, 4), lastStep.chosenDistances)
        assertEquals(1, lastStep.remainingBudget)
        assertEquals(3, lastStep.chosenDistances.size)
    }
}
