package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class QuickSortPartitionTraceTest {
    @Test fun conciseNarrativePreservesSpaceAndPartitionInvariants() {
        val steps = QuickSortPartitionTrace.stepsForPartition()
        val first = steps.first().explanation
        val last = steps.last().explanation
        assertTrue(first.contains("O(1)"))
        assertTrue(last.contains("≤") && last.contains(">"))
        assertTrue(last.contains("not necessarily sorted"))
        assertTrue(last.contains(steps.last().finalPivotPosition.toString()))
    }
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
            if (place.finalPivotPosition == place.high) {
                assertTrue(place.explanation.contains("no exchange"))
                assertNull(place.swappedIndices)
                val frames = QuickSortPartitionSceneBuilder.build(steps)
                val placementIndex = frames.indexOfFirst { it.meta.event == QuickPartitionEvent.PLACE_PIVOT }
                val frame = frames[placementIndex]
                assertNull(frame.meta.swappedIndices)
                val before = frames[placementIndex - 1].scene.subScenes.single { it.subPaneId == QuickSortPartitionSceneBuilder.ARRAY_SCENE_ID }
                val after = frame.scene.subScenes.single { it.subPaneId == QuickSortPartitionSceneBuilder.ARRAY_SCENE_ID }
                assertEquals(before.entities.map { it.elementId to it.slotKey }, after.entities.map { it.elementId to it.slotKey })
            }
        }
    }

    @Test fun pivotPlacementMetadataDistinguishesRealExchangeAndSelfPlacement() {
        val moved = QuickSortPartitionTrace.stepsForPartition(listOf(3, 1, 2))
        val movedStep = moved.first { it.event == QuickPartitionEvent.PLACE_PIVOT }
        assertEquals(1 to 2, movedStep.swappedIndices)
        assertEquals(movedStep.swappedIndices, QuickSortPartitionSceneBuilder.build(moved)
            .first { it.meta.event == QuickPartitionEvent.PLACE_PIVOT }.meta.swappedIndices)
        val invalid = moved.map { if (it.event == QuickPartitionEvent.PLACE_PIVOT) it.copy(swappedIndices = null) else it }
        assertFailsWith<IllegalArgumentException> { QuickSortPartitionSceneBuilder.build(invalid) }
    }

    @Test fun singletonPivotExplainsThatNoScanIsNeeded() {
        val steps = QuickSortPartitionTrace.stepsForPartition(listOf(5))
        val select = steps.single { it.event == QuickPartitionEvent.SELECT_PIVOT }
        assertTrue(select.explanation.contains("no elements before the pivot"))
        assertTrue(steps.none { it.event == QuickPartitionEvent.SCAN_COMPARE })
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
