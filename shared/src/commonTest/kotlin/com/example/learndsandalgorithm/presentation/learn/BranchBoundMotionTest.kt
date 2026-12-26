package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BranchBoundMotionTest {
    @Test fun onlyDirectTreeDescentsAnimate() {
        val steps = BranchBoundFundamentalsTrace.createTrace()
        assertEquals(listOf("Root" to "Node A", "Node A" to "Leaf A", "Node C" to "Leaf C"),
            steps.zipWithNext().mapNotNull { (a, b) -> bbTreeMotion(a, b) })
        assertNull(bbTreeMotion(steps[2], steps[3]))
        assertNull(bbTreeMotion(steps[3], steps[4]))
        assertEquals(0f, bbTreeReveal(0f))
        assertEquals(1f, bbTreeReveal(.94f))
        assertEquals(1f, bbTreeReveal(1f))
    }

    @Test fun onlyActualMinimumExtractionAnimates() {
        val steps = BestFirstSearchTrace.createTrace()
        val eligible = steps.zipWithNext().filter { (a, b) -> bbQueueExtraction(a, b) }
        assertEquals(1, eligible.size)
        val (before, after) = eligible.single()
        assertEquals("Node 4", after.extractedNode?.id)
        assertEquals(listOf("Node 2", "Node 1", "Node 3"), after.priorityQueue.map { it.id })
        assertFalse(bbQueueExtraction(before, after.copy(priorityQueue = after.priorityQueue.reversed())))
        assertFalse(bbQueueExtraction(before, after.copy(extractedNode = after.priorityQueue.first())))
    }

    @Test fun queueMovementStaysInsideSceneAndAvoidsIntersections() {
        val layout = BestFirstSearchSceneLayoutCalculator.calculate(4)
        fun overlaps(a: Rect2D, b: Rect2D): Boolean = a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom
        assertEquals(layout.queue.first(), bbExtractedRect(layout.queue.first(), layout.extracted, 0f))
        assertEquals(layout.extracted, bbExtractedRect(layout.queue.first(), layout.extracted, 1f))
        for (i in 0..100) {
            val p = i / 100f
            val extracted = bbExtractedRect(layout.queue.first(), layout.extracted, p)
            val others = List(3) { j -> bbQueueMixRect(layout.queue[j + 1], layout.queue[j], bbQueueShift(p)) }
            val all = listOf(extracted) + others
            assertTrue(all.all { it.left >= 0f && it.right <= layout.width && it.top >= 0f && it.bottom <= layout.height })
            for (a in all.indices) for (b in a + 1 until all.size) assertFalse(overlaps(all[a], all[b]))
        }
        assertEquals(0f, bbQueueShift(.45f))
        assertEquals(1f, bbQueueDrop(.45f))
    }

    @Test fun rootBoundUsesOnlyActualFractionalContributions() {
        val steps = KnapsackBranchBoundTrace.createTrace()
        val root = steps[1]
        assertTrue(bbBoundMotion(steps[0], root))
        val node = requireNotNull(root.currentNode)
        assertEquals(100.0, node.upperBound)
        assertEquals(listOf(4.0, 6.0), node.fractionalContributions.map { it.weight })
        assertEquals(4.0, bbVisibleBoundWeight(0.0, 10.0, .4f), 1e-6)
        assertEquals(10.0, bbVisibleBoundWeight(0.0, 10.0, 1f))
        val segments = KnapsackBranchBoundSceneBuilder.build(steps)[1].capacitySegments
        assertTrue(bbRelaxationStarted(segments, segments[0].id, 2.0))
        assertFalse(bbRelaxationStarted(segments, segments[1].id, 4.0))
        assertTrue(bbRelaxationStarted(segments, segments[1].id, 4.1))
    }

    @Test fun boundMotionSkipsRejectedPrunedAndRepeatedNodes() {
        val steps = KnapsackBranchBoundTrace.createTrace()
        assertTrue(steps.zipWithNext().any { (a, b) -> bbBoundMotion(a, b) })
        steps.zipWithNext().forEach { (a, b) ->
            if (b.action in setOf(KnapsackBbAction.PRUNE_NODE, KnapsackBbAction.REJECT_INFEASIBLE, KnapsackBbAction.UPDATE_INCUMBENT, KnapsackBbAction.FINISHED)) assertFalse(bbBoundMotion(a, b))
            if (bbBoundMotion(a, b)) {
                val node = requireNotNull(b.currentNode)
                assertTrue(node.currentWeight + node.fractionalContributions.sumOf { it.weight } <= b.capacity + 1e-6)
                assertTrue(node.fractionalContributions.none { it.itemIndex in node.itemIndices })
                assertFalse(bbBoundMotion(b, b))
            }
        }
    }

    @Test fun fixedIntegerPrefixRemainsVisibleAndBoundFillIsMonotone() {
        val steps = KnapsackBranchBoundTrace.createTrace()
        val frame = steps.zipWithNext().first { (a, b) -> bbBoundMotion(a, b) && requireNotNull(b.currentNode).currentWeight > 0 }.second
        val node = requireNotNull(frame.currentNode)
        val fixed = node.currentWeight.toDouble()
        val relaxation = node.fractionalContributions.sumOf { it.weight }
        val samples = (0..100).map { bbVisibleBoundWeight(fixed, relaxation, it / 100f) }
        assertEquals(fixed, samples.first())
        assertEquals(fixed + relaxation, samples.last())
        assertTrue(samples.zipWithNext().all { (a, b) -> a <= b })
        assertTrue(samples.all { it >= fixed && it <= frame.capacity + 1e-6 })
    }
}
