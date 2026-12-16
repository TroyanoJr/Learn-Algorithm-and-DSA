package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GreedyCounterexamplesTraceTest {

    @Test
    fun createTraceProvesGreedyCounterexample() {
        val steps = GreedyCounterexamplesTrace.createTrace(target = 6, denominations = listOf(4, 3, 1))
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(CounterexampleStatus.FINISHED, lastStep.status)

        // Verify greedy result: [4, 1, 1] (3 coins)
        assertEquals(listOf(4, 1, 1), lastStep.greedyCoins)
        assertEquals(3, lastStep.greedyCoins.size)

        // Verify optimal result: [3, 3] (2 coins)
        assertEquals(listOf(3, 3), lastStep.optimalCoins)
        assertEquals(2, lastStep.optimalCoins.size)

        // Confirm optimal is strictly better than greedy for target 6
        assertTrue(lastStep.optimalCoins.size < lastStep.greedyCoins.size)
    }

    @Test
    fun defaultTraceRetainsSkippedCoinsAndArithmetic() {
        val steps = GreedyCounterexamplesTrace.createTrace()
        assertEquals(6, steps.size)
        assertTrue(steps[2].explanation.contains("Coin 4 > 2 (skip)"))
        assertTrue(steps[2].explanation.contains("Coin 3 > 2 (skip)"))
        assertTrue(steps[2].explanation.contains("2 - 1 = 1"))
        assertTrue(steps[4].explanation.contains("3 + 3 = 6"))
        assertTrue(steps[4].explanation.contains("2 coins < 3 coins"))
    }

    @Test
    fun customScenariosDistinguishIncompleteOptimalAndImpossibleRuns() {
        val incomplete = GreedyCounterexamplesTrace.createTrace(6, listOf(4, 3)).last()
        assertTrue(incomplete.optimalExists)
        assertEquals(2, incomplete.greedyRemaining)
        assertEquals(listOf(3, 3), incomplete.optimalCoins)
        assertTrue(incomplete.badgeText.contains("INCOMPLETE"))
        val equal = GreedyCounterexamplesTrace.createTrace(8, listOf(1, 4, 2, 4)).last()
        assertEquals(listOf(4, 4), equal.greedyCoins)
        assertEquals(equal.greedyCoins, equal.optimalCoins)
        assertTrue(equal.explanation.contains("does not prove"))
        val impossible = GreedyCounterexamplesTrace.createTrace(7, listOf(4, 2)).last()
        assertFalse(impossible.optimalExists)
        assertTrue(impossible.optimalCoins.isEmpty())
        assertEquals(1, impossible.greedyRemaining)
        assertTrue(impossible.badgeText.contains("NO SOLUTION"))
        val zero = GreedyCounterexamplesTrace.createTrace(0, emptyList()).last()
        assertTrue(zero.optimalExists)
        assertEquals(0, zero.greedyRemaining)
        assertTrue(zero.optimalCoins.isEmpty())
    }

    @Test
    fun repeatedChoicesUseActualOrdinalAndConserveAmount() {
        val steps = GreedyCounterexamplesTrace.createTrace(5, listOf(1))
        assertEquals(8, steps.size)
        assertTrue(steps[4].explanation.contains("Greedy Choice 4"))
        assertTrue(greedyCounterexampleStatusText(steps[4]).contains("GREEDY CHOICE 4"))
        steps.forEach { step ->
            assertEquals(step.targetAmount, step.greedyCoins.sum() + step.greedyRemaining)
            assertEquals(step.targetAmount, step.optimalCoins.sum())
        }
        assertFailsWith<IllegalArgumentException> { GreedyCounterexamplesTrace.createTrace(-1) }
        assertFailsWith<IllegalArgumentException> { GreedyCounterexamplesTrace.createTrace(201) }
        assertFailsWith<IllegalArgumentException> { GreedyCounterexamplesTrace.createTrace(5, listOf(0)) }
        assertFailsWith<IllegalArgumentException> { GreedyCounterexamplesTrace.createTrace(5, listOf(-1)) }
    }
}
