package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class UniquePathsDpTraceTest {

    @Test
    fun createTraceComputesUniquePathsIn3x3Grid() {
        val steps = UniquePathsDpTrace.createTrace(rows = 3, cols = 3)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(UniquePathsDpAction.FINISHED, lastStep.action)
        assertEquals(6L, lastStep.dpGrid[2][2])
    }

    @Test
    fun largeExactGridAndOverflowAreDistinguished() {
        assertEquals(7219428434016265740L, UniquePathsDpTrace.createTrace(34, 34).last().dpGrid.last().last())
        assertFailsWith<IllegalArgumentException> { UniquePathsDpTrace.createTrace(35, 35) }
        assertFailsWith<IllegalArgumentException> { UniquePathsDpTrace.createTrace(Int.MAX_VALUE, 2) }
        assertEquals(1L, UniquePathsDpTrace.createTrace(1, 20).last().dpGrid.last().last())
    }
}
