package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.assertFailsWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphBfsTraceTest {

    @Test
    fun stepsForBfsExploresGraphInAlphabeticalLayerOrder() {
        val steps = GraphBfsTrace.stepsForBfs("A")
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(listOf("A", "B", "C", "D", "E"), lastStep.visited)
    }
    @Test
    fun dequeueDoesNotAnnounceEnqueuesBeforeTheyOccur() {
        val steps = GraphBfsTrace.stepsForBfs()
        val a = steps.first { it.currentVertex == "A" && it.event == BfsStepEvent.DEQUEUE_VERTEX }
        assertTrue(a.queue.isEmpty())
        assertTrue(a.explanation.contains("Next, inspect"))
        assertFailsWith<IllegalArgumentException> { GraphBfsTrace.stepsForBfs("B") }
    }

}
