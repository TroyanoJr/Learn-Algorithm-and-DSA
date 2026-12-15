package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.assertFailsWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphDfsTraceTest {

    @Test
    fun stepsForDfsExploresDeepBeforeBacktracking() {
        val steps = GraphDfsTrace.stepsForDfs("A")
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(listOf("A", "B", "D", "C", "E"), lastStep.visited)
    }
    @Test
    fun completeTraceUnwindsStackAndRejectsUnsupportedStart() {
        val steps = GraphDfsTrace.stepsForDfs()
        assertTrue(steps.last().callStack.isEmpty())
        assertEquals(listOf("A", "B", "D", "C", "E"), steps.last().visited)
        assertFailsWith<IllegalArgumentException> { GraphDfsTrace.stepsForDfs("B") }
    }

}
