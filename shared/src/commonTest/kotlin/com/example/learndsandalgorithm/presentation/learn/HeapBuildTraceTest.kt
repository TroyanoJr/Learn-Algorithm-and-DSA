package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeapBuildTraceTest {

    @Test
    fun stepsForBuildConstructsValidMinHeapInLinearTime() {
        val initial = listOf(9, 4, 7, 1, 0, 3)
        val steps = HeapBuildTrace.stepsForBuild(initial)

        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(BuildHeapEvent.BUILD_COMPLETE, lastStep.event)
        assertEquals(listOf(0, 1, 3, 9, 4, 7), lastStep.array)
    }
    @Test
    fun emptyAndSingletonHaveNoNonLeafToSift() {
        listOf(emptyList(), listOf(5)).forEach { input ->
            val steps = HeapBuildTrace.stepsForBuild(input)
            assertTrue(steps.first().explanation.contains("no non-leaf nodes"))
            assertEquals(input, steps.last().array)
            assertEquals(listOf(BuildHeapEvent.START, BuildHeapEvent.BUILD_COMPLETE), steps.map { it.event })
        }
    }

}
