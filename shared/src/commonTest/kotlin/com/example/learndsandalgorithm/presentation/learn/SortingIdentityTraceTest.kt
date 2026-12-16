package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SortingIdentityTraceTest {
    @Test
    fun bubbleTracksActualAdjacentSwapsAndKeepsEqualElementsOrdered() {
        val steps = BubbleSortTrace.generate(listOf(2, 1, 2))
        assertTrue(steps.first().didSwap)
        assertEquals(listOf(1, 0, 2), steps.first().elementIds)
        assertFalse(steps[1].didSwap)
        assertEquals(steps[0].elementIds, steps[1].elementIds)
        assertEquals(listOf(1, 0, 2), steps.last().elementIds)
        assertEquals(listOf(1, 2, 2), steps.last().array)
    }

    @Test
    fun selectionMovesOnlyOnRealExchangeAndDoesNotAssumeStability() {
        val steps = SelectionSortTrace.generate(listOf(2, 2, 1))
        val swap = steps.indexOfFirst { it.event == SelectionSortEvent.SWAP }
        assertEquals(listOf(0, 1, 2), steps[swap - 1].elementIds)
        assertEquals(listOf(2, 1, 0), steps[swap].elementIds)
        val noOp = steps.indexOfFirst { it.event == SelectionSortEvent.PASS_COMPLETE }
        assertEquals(steps[noOp - 1].elementIds, steps[noOp].elementIds)
        assertEquals(listOf(2, 1, 0), steps.last().elementIds)
    }

    @Test
    fun insertionCarriesKeyIdentityThroughHoleAndKeepsDuplicatesStable() {
        val steps = InsertionSortTrace.generate(listOf(2, 2, 1))
        val shifts = steps.filter { it.event == InsertionSortEvent.SHIFT }
        assertEquals(listOf(0, 2, 1), shifts[0].elementIds)
        assertEquals(listOf(2, 0, 1), shifts[1].elementIds)
        assertEquals(2, shifts[0].elementIds[shifts[0].holeIndex!!])
        assertEquals(2, shifts[1].elementIds[shifts[1].holeIndex!!])
        assertEquals(listOf(2, 0, 1), steps.last().elementIds)
        assertEquals(listOf(1, 2, 2), steps.last().array)
        assertEquals(2, shifts.size)
    }
}
