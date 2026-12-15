package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeapSortTraceTest {

    @Test
    fun stepsForHeapSortSortsArrayInAscendingOrder() {
        val initial = listOf(4, 1, 3, 2)
        val steps = HeapSortTrace.stepsForHeapSort(initial)

        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(HeapSortEvent.SORT_COMPLETE, lastStep.event)
        assertEquals(listOf(1, 2, 3, 4), lastStep.array)
    }
    @Test
    fun emptyAndSingletonSortWithoutAccessingAMissingRoot() {
        val empty = HeapSortTrace.stepsForHeapSort(emptyList())
        assertEquals(listOf(HeapSortEvent.START, HeapSortEvent.SORT_COMPLETE), empty.map { it.event })
        assertEquals(-1, empty.last().heapBoundaryIndex)
        assertTrue(empty.last().array.isEmpty())
        assertTrue(empty.last().isTerminal)
        assertEquals(listOf(9), HeapSortTrace.stepsForHeapSort(listOf(9)).last().array)
        assertEquals(listOf(1, 1, 2), HeapSortTrace.stepsForHeapSort(listOf(1, 2, 1)).last().array)
    }

}
