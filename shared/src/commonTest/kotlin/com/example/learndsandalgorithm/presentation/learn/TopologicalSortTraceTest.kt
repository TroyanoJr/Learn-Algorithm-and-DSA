package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TopologicalSortTraceTest {

    @Test
    fun stepsForTopoSortSchedulesVerticesByInDegreeZero() {
        val steps = TopologicalSortTrace.stepsForTopoSort()
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(listOf("A", "B", "C", "D", "E"), lastStep.topoOrder)
    }
    @Test
    fun bReducesCFromOneToZero() {
        val steps = TopologicalSortTrace.stepsForTopoSort()
        val a = steps.first { it.currentVertex == "A" }
        val b = steps.first { it.currentVertex == "B" }
        assertEquals(1, a.inDegrees["C"])
        assertEquals(0, b.inDegrees["C"])
        assertTrue(b.explanation.contains("C (1→0"))
    }

}
