package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class BacktrackingFundamentalsTraceTest {

    @Test
    fun createTraceGeneratesAllBinaryStringsOfLength2() {
        val steps = BacktrackingFundamentalsTrace.createTrace(targetLength = 2)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(BacktrackingFundamentalsAction.FINISHED, lastStep.action)
        assertEquals(listOf("00", "01", "10", "11"), lastStep.generatedStrings)
        assertEquals(4, lastStep.generatedStrings.size)
    }
    @Test
    fun emptyStringAndBoundedDepthPreserveCompleteBinarySearch() {
        assertEquals(listOf(""), BacktrackingFundamentalsTrace.createTrace(0).last().generatedStrings)
        val trace = BacktrackingFundamentalsTrace.createTrace(5)
        val last = trace.last()
        assertEquals(32, last.generatedStrings.size)
        assertEquals(32, last.generatedStrings.toSet().size)
        assertTrue(last.generatedStrings.all { it.length == 5 && it.all { bit -> bit == '0' || bit == '1' } })
        assertTrue(trace.all { it.decisionLevel == it.currentString.length })
        assertEquals("", last.currentString)
        assertFailsWith<IllegalArgumentException> { BacktrackingFundamentalsTrace.createTrace(-1) }
        assertFailsWith<IllegalArgumentException> { BacktrackingFundamentalsTrace.createTrace(8) }
    }

}
