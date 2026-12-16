package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class QuickSortPartitionTraceTest {
    @Test fun nonemptyContractAndEqualPivotPartitionAreExplicit() {
        assertFailsWith<IllegalArgumentException> { QuickSortPartitionTrace.stepsForPartition(emptyList()) }
        listOf(listOf(5), listOf(5, 5), listOf(3, 1, 3, 2, 3)).forEach { input ->
            val steps = QuickSortPartitionTrace.stepsForPartition(input)
            val last = steps.last()
            val pivot = last.finalPivotPosition!!
            assertTrue(last.array.take(pivot).all { it <= last.pivotValue })
            assertTrue(last.array.drop(pivot + 1).all { it > last.pivotValue })
            assertEquals(input.sorted(), last.array.sorted())
            assertTrue(last.explanation.contains("≤ ${last.pivotValue}"))
            val place = steps.first { it.event == QuickPartitionEvent.PLACE_PIVOT }
            if (place.finalPivotPosition == place.high) assertTrue(place.explanation.contains("no exchange"))
        }
    }

    @Test
    fun stepsForPartitionRearrangesElementsAroundPivotInPlace() {
        val initial = listOf(10, 7, 8, 9, 1, 5)
        val steps = QuickSortPartitionTrace.stepsForPartition(initial)

        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(QuickPartitionEvent.PARTITION_COMPLETE, lastStep.event)

        val finalPivotIndex = lastStep.finalPivotPosition!!
        val pivotVal = lastStep.pivotValue

        // Verify elements left of pivot are <= pivot
        for (k in 0 until finalPivotIndex) {
            assertTrue(lastStep.array[k] <= pivotVal, "Element at $k should be <= $pivotVal")
        }

        // Verify elements right of pivot are >= pivot
        for (k in (finalPivotIndex + 1) until lastStep.array.size) {
            assertTrue(lastStep.array[k] >= pivotVal, "Element at $k should be >= $pivotVal")
        }
    }
}
