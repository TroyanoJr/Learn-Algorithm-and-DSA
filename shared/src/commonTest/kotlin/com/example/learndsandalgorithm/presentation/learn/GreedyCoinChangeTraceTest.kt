package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class GreedyCoinChangeTraceTest {
    @Test fun failedGreedyRunIsNotAnImpossibilityProof() {
        val last = GreedyCoinChangeTrace.createTrace(6, listOf(4, 3)).last()
        assertEquals(listOf(4), last.selectedCoins)
        assertEquals(2, last.remainingAmount)
        assertTrue(last.explanation.contains("does not prove"))
        assertTrue(greedyCoinChangeStatusText(last).contains("REMAINDER 2"))
        assertEquals(0, GreedyCoinChangeTrace.createTrace(0, emptyList()).last().remainingAmount)
        assertEquals(0, GreedyCoinChangeTrace.createTrace(4, listOf(2, 2)).last().remainingAmount)
        listOf(listOf(0), listOf(-1)).forEach { coins -> assertFailsWith<IllegalArgumentException> { GreedyCoinChangeTrace.createTrace(5, coins) } }
        assertFailsWith<IllegalArgumentException> { GreedyCoinChangeTrace.createTrace(-1) }
    }

    @Test
    fun snapshotLimitDependsOnCoinCountInsteadOfTargetMagnitude() {
        val large = GreedyCoinChangeTrace.createTrace(987654, listOf(987654, 1)).last()
        assertEquals(listOf(987654), large.selectedCoins)
        assertEquals(0, large.remainingAmount)
        assertEquals(listOf(Int.MAX_VALUE), GreedyCoinChangeTrace.createTrace(Int.MAX_VALUE, listOf(Int.MAX_VALUE)).last().selectedCoins)
        assertFailsWith<IllegalArgumentException> { GreedyCoinChangeTrace.createTrace(1001, listOf(1)) }
        assertFailsWith<IllegalArgumentException> { GreedyCoinChangeTrace.createTrace(0, List(1001) { 1 }) }
    }

    @Test
    fun createTraceComputesCorrectCoinsForTarget11() {
        val steps = GreedyCoinChangeTrace.createTrace(target = 11, denominations = listOf(4, 3, 1))
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(CoinChangeStatus.FINISHED, lastStep.status)
        assertEquals(listOf(4, 4, 3), lastStep.selectedCoins)
        assertEquals(0, lastStep.remainingAmount)
        assertEquals(3, lastStep.selectedCoins.size)
    }
}
