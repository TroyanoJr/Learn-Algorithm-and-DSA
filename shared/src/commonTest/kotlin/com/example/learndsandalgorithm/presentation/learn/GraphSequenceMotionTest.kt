package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GraphSequenceMotionTest {
    @Test
    fun onlyAdjacentStepsInTheSameEpochAnimate() {
        val first = GraphTransitionFrame(stepIndex = 0, epoch = 4)
        val second = GraphTransitionFrame(stepIndex = 1, epoch = 4)
        assertTrue(graphIsAdjacentTransition(first, second))
        assertTrue(graphIsAdjacentTransition(second, first))
        assertFalse(graphIsAdjacentTransition(first, first))
        assertFalse(graphIsAdjacentTransition(first, GraphTransitionFrame(3, 4)))
        assertFalse(graphIsAdjacentTransition(second, GraphTransitionFrame(0, 5)))
    }

    @Test
    fun insertionMatchingHandlesDuplicatesReorderingAndReverse() {
        assertEquals(setOf(1), graphInsertedIndices(listOf("A", "A"), listOf("A", "B", "A")))
        assertTrue(graphInsertedIndices(listOf("A", "B"), listOf("B", "A")).isEmpty())
        assertTrue(graphInsertedIndices(listOf("B", "C"), emptyList()).isEmpty())
        assertEquals(setOf(0, 1), graphInsertedIndices(emptyList(), listOf("B", "C")))
    }

    @Test
    fun bfsAndDfsInsertionsFollowTheirRecordedDestinationStates() {
        val bfs = GraphBfsTrace.stepsForBfs()
        val enqueue = bfs.indexOfFirst { it.event == BfsStepEvent.ENQUEUE_NEIGHBORS }
        assertTrue(enqueue > 0)
        assertEquals(listOf("B", "C"), bfs[enqueue].queue)
        assertEquals(setOf(0, 1), graphInsertedIndices(bfs[enqueue - 1].queue, bfs[enqueue].queue))
        assertTrue(graphInsertedIndices(bfs[enqueue].queue, bfs[enqueue - 1].queue).isEmpty())

        val dfs = GraphDfsTrace.stepsForDfs()
        val backtrack = dfs.indexOfFirst { it.event == DfsStepEvent.BACKTRACK }
        assertTrue(backtrack > 0)
        assertTrue(graphInsertedIndices(dfs[backtrack - 1].callStack, dfs[backtrack].callStack).isEmpty())
        val restored = graphInsertedIndices(dfs[backtrack].callStack, dfs[backtrack - 1].callStack)
        assertEquals(setOf(dfs[backtrack - 1].callStack.lastIndex), restored)
    }
    @Test
    fun priorityReplacementAndTopologicalOutputUseRecordedValues() {
        val dijkstra = DijkstraTrace.stepsForDijkstra()
        fun entries(step: DijkstraTraceStep) = step.priorityQueue.map { "(${it.first}, ${it.second})" }
        val before = entries(dijkstra[1])
        val after = entries(dijkstra[2])
        assertEquals(listOf("(1, C)", "(4, B)"), before)
        assertEquals(listOf("(3, B)", "(6, D)"), after)
        assertEquals(setOf(0, 1), graphInsertedIndices(before, after))

        val topo = TopologicalSortTrace.stepsForTopoSort()
        assertEquals(listOf("A"), topo[1].topoOrder)
        assertEquals(setOf(0), graphInsertedIndices(topo[0].topoOrder, topo[1].topoOrder))
        assertEquals(listOf("C", "D"), topo[2].queue)
        assertEquals(setOf(0, 1), graphInsertedIndices(topo[1].queue, topo[2].queue))
    }

}
