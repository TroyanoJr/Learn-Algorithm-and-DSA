package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BestFirstSearchTraceTest {

    @Test
    fun createTracePopsMostPromisingNodeFirstAndPrunesPq() {
        val steps = BestFirstSearchTrace.createTrace()
        assertTrue(steps.isNotEmpty())
        assertEquals(6, steps.size)

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(BestFirstAction.FINISHED, lastStep.action)
        assertEquals(7, lastStep.incumbentCost)

        // Verify remaining PQ nodes were pruned after finding cost 7
        val pruneStep = steps.find { it.action == BestFirstAction.PRUNE_REMAINING_PQ }
        assertTrue(pruneStep != null)
        assertEquals(3, pruneStep.prunedNodes.size)
        assertEquals(listOf("Node 4", "Node 2", "Node 1", "Node 3"), steps[1].priorityQueue.map { it.id })

        val frames = BestFirstSearchSceneBuilder.build(steps)
        assertEquals(null, frames.first().incumbent)
        assertEquals(7, frames.last().incumbent?.cost)
        val layout = BestFirstSearchSceneLayoutCalculator.calculate(0)
        assertTrue(layout.width >= 422f)
        assertTrue(layout.pruned.right <= layout.width)
    }
    @Test
    fun queuePruningRequiresFeasibleThresholdAndEveryBoundToBeSafe() {
        val queue = listOf(PqNode("A", 8), PqNode("B", 7), PqNode("C", 15))
        assertFalse(BestFirstSearchTrace.canPruneRemaining(queue, null))
        assertFalse(BestFirstSearchTrace.canPruneRemaining(queue, 8))
        assertFalse(BestFirstSearchTrace.canPruneRemaining(emptyList(), 7))
        assertTrue(BestFirstSearchTrace.canPruneRemaining(queue, 7))
        val steps = BestFirstSearchTrace.createTrace()
        assertTrue(steps.all { it.priorityQueue.zipWithNext().all { (a, b) -> a.bound <= b.bound } })
        assertEquals(steps[1].priorityQueue.first(), steps[2].extractedNode)
        assertEquals(steps[1].priorityQueue.drop(1), steps[2].priorityQueue)
        assertEquals(steps[3].priorityQueue, steps[4].prunedNodes)
        assertTrue(steps[4].priorityQueue.isEmpty())
        assertTrue(steps.last().prunedNodes.all { it.bound >= requireNotNull(steps.last().incumbentCost) })
    }

    @Test
    fun pruneLabelsHaveSeparateContainedColumnsAndPreserveThreshold() {
        val frames = BestFirstSearchSceneBuilder.build(BestFirstSearchTrace.createTrace())
        assertTrue(frames.take(4).all { it.pruned.isEmpty() })
        assertEquals(frames[4].pruned, frames.last().pruned)
        assertEquals(listOf(8, 12, 15), frames.last().pruned.map { it.bound })
        assertTrue(frames.last().pruned.all { it.threshold == 7 })
        val layout = BestFirstSearchSceneLayoutCalculator.calculate(frames.last().queueCapacity)
        val slots = BestFirstSearchSceneLayoutCalculator.prunedNodeSlots(layout.pruned, 3)
        assertEquals(3, slots.size)
        assertTrue(slots.all { it.left >= layout.pruned.left && it.right <= layout.pruned.right && it.top >= layout.pruned.top && it.bottom <= layout.pruned.bottom })
        assertTrue(slots.zipWithNext().all { (a, b) -> a.right < b.left })
        assertTrue(slots.all { it.width >= 50f && it.height >= 24f })
        assertEquals(emptyList(), BestFirstSearchSceneLayoutCalculator.prunedNodeSlots(layout.pruned, 0))
    }
}
