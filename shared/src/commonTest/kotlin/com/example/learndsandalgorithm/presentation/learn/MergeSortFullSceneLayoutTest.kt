package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MergeSortFullSceneLayoutTest {
    private fun build(input: List<Int>) = MergeSortFullSceneBuilder.build(MergeSortFullTrace.stepsForFullSort(input))
    private fun overlaps(a: Rect2D, b: Rect2D): Boolean =
        a.left < b.right && b.left < a.right && a.top < b.bottom && b.top < a.bottom

    @Test
    fun allFramesUseOneStableSlotAlignedTree() {
        val frames = build(listOf(38, 27, 38, 3, 9))
        val layout = MergeSortFullSceneLayout.calculate(frames)
        assertEquals(layout, MergeSortFullSceneLayout.calculate(frames.reversed()))
        assertEquals(9, layout.nodeBounds.size)
        layout.nodeCells.forEach { (nodeId, cells) ->
            val node = layout.nodeBounds.getValue(nodeId)
            cells.forEach { (index, cell) ->
                assertTrue(cell.left >= node.left && cell.right <= node.right)
                layout.nodeCells.values.mapNotNull { it[index] }.forEach { sameSlot ->
                    assertEquals(cell.left, sameSlot.left)
                    assertEquals(cell.width, sameSlot.width)
                }
            }
        }
        layout.nodeBounds.values.forEachIndexed { index, node ->
            layout.nodeBounds.values.drop(index + 1).forEach { other -> assertTrue(!overlaps(node, other)) }
        }
    }

    @Test
    fun bufferIsAlignedWithDestinationAndClearOfEveryNodeAtEveryDepth() {
        val frames = build(listOf(9, 2, 8, 1, 7, 3, 6, 4, 5))
        val envelope = MergeSortFullSceneLayout.calculate(frames)
        frames.filter { it.meta.traceStep.event == FullMergeEvent.MERGE_START }.forEach { frame ->
            val layout = MergeSortFullSceneLayout.calculate(frames, expandedDepth = mergeFullExpandedDepth(frame))
            assertEquals(envelope.requiredSceneHeight, layout.requiredSceneHeight)
            assertEquals(envelope.requiredSceneWidth, layout.requiredSceneWidth)
            val node = frame.meta.traceStep.activeNodeId!!
            val parent = layout.nodeBounds.getValue(node)
            val children = layout.parentIds.filterValues { it == node }.keys.map(layout.nodeBounds::getValue)
            val slots = layout.bufferCells.getValue(node)
            assertEquals(layout.nodeRanges.getValue(node).size, slots.size)
            slots.forEach { (index, buffer) ->
                val destination = layout.nodeCells.getValue(node).getValue(index)
                assertEquals(destination.left, buffer.left)
                assertEquals(destination.width, buffer.width)
                assertTrue(buffer.top > parent.bottom)
                assertTrue(children.all { buffer.bottom < it.top })
                layout.nodeBounds.values.forEach { other -> assertTrue(!overlaps(buffer, other)) }
            }
        }
    }

    @Test
    fun edgesConnectTheirNodesWithoutCrossingUnrelatedNodeInteriors() {
        val layout = MergeSortFullSceneLayout.calculate(build((12 downTo 0).toList()))
        layout.parentIds.forEach { (childId, parentId) ->
            if (parentId == null) return@forEach
            val edge = layout.connectionLines.getValue(MergeSortFullSceneBuilder.branchKey(parentId, childId))
            val parent = layout.nodeBounds.getValue(parentId)
            val child = layout.nodeBounds.getValue(childId)
            assertEquals(parent.center.x, edge.start.x)
            assertEquals(parent.bottom, edge.start.y)
            assertEquals(child.center.x, edge.end.x)
            assertEquals(child.top, edge.end.y)
            layout.nodeBounds.filterKeys { it != parentId && it != childId }.values.forEach { node ->
                val boundingBox = Rect2D(minOf(edge.start.x, edge.end.x), edge.start.y,
                    kotlin.math.abs(edge.end.x - edge.start.x), edge.end.y - edge.start.y)
                assertTrue(!overlaps(boundingBox, node))
            }
        }
    }

    @Test
    fun previewsAndCompletedNodesExposeOccurrenceSnapshots() {
        val frames = build(listOf(4, 4, -12, 100))
        val divide = frames.first { it.meta.traceStep.event == FullMergeEvent.DIVIDE }
        val preview = divide.meta.visibleNodes.single { it.nodeId == "merge_node:0:2" }
        assertTrue(!preview.hasEntered)
        assertEquals(listOf("input:0", "input:1"), preview.currentElements.map { it.identity })
        assertEquals(listOf(4, 4), preview.currentElements.map { it.value })
        val last = frames.last().meta.visibleNodes.single { it.nodeId == "merge_node:0:2" }
        assertEquals(listOf("input:0", "input:1"), last.currentElements.map { it.identity })
        assertEquals(listOf(4, 4), last.currentValues)
    }

    @Test
    fun rendererUsesFrozenRunsWhileWorkingDestinationsAreCopiedBack() {
        val frames = build(listOf(9, 8, 2, 1))
        val frame = frames.first { it.meta.traceStep.event == FullMergeEvent.COPY_BACK &&
            it.meta.traceStep.activeRange == MergeIndexRange(0, 4) }
        val step = frame.meta.traceStep
        val parent = frame.meta.visibleNodes.single { it.nodeId == step.activeNodeId }
        val left = frame.meta.visibleNodes.single { it.nodeId == parent.leftChildId }
        val right = frame.meta.visibleNodes.single { it.nodeId == parent.rightChildId }
        assertEquals(step.leftRun, mergeFullNodeElements(left, parent, step))
        assertEquals(step.rightRun, mergeFullNodeElements(right, parent, step))
        assertEquals(step.workingElements, mergeFullNodeElements(parent, parent, step))
        assertEquals(listOf(8, 9), mergeFullNodeElements(left, parent, step).map { it.value })
        assertEquals(1, step.workingElements.first().value)
    }

    @Test
    fun oneActiveGapPreservesEnvelopeAndAllNodesAtEveryStep() {
        val frames = build(listOf(38, 27, 38, 3, 9))
        val initial = MergeSortFullSceneLayout.calculate(frames)
        assertTrue(initial.requiredSceneHeight < 340f, "Avoid reserving a full buffer and transfer lane at every depth")
        frames.forEach { frame ->
            val layout = MergeSortFullSceneLayout.calculate(frames, expandedDepth = mergeFullExpandedDepth(frame))
            assertEquals(initial.requiredSceneHeight, layout.requiredSceneHeight)
            assertEquals(initial.requiredSceneWidth, layout.requiredSceneWidth)
            assertEquals(initial.nodeCells.mapValues { it.value.mapValues { slot -> slot.value.left } },
                layout.nodeCells.mapValues { it.value.mapValues { slot -> slot.value.left } })
            layout.nodeBounds.values.forEachIndexed { index, node ->
                assertTrue(node.bottom <= layout.requiredSceneHeight)
                layout.nodeBounds.values.drop(index + 1).forEach { other -> assertTrue(!overlaps(node, other)) }
            }
        }
    }

    @Test
    fun emptySingletonAndMeasuredLargeTextStayWithinTheScene() {
        listOf(emptyList(), listOf(Int.MIN_VALUE), listOf(Int.MIN_VALUE, -1, 0, Int.MAX_VALUE)).forEach { input ->
            val layout = MergeSortFullSceneLayout.calculate(build(input), 180f, 76f, 42f)
            assertTrue(layout.requiredSceneWidth > 0 && layout.requiredSceneHeight > 0)
            layout.nodeBounds.values.forEach { node ->
                assertTrue(node.left >= 0 && node.top >= 0)
                assertTrue(node.right <= layout.requiredSceneWidth && node.bottom <= layout.requiredSceneHeight)
            }
            layout.bufferCells.values.flatMap { it.values }.forEach { buffer ->
                assertTrue(buffer.left >= 0 && buffer.top >= 0)
                assertTrue(buffer.right <= layout.requiredSceneWidth && buffer.bottom <= layout.requiredSceneHeight)
            }
            assertNotNull(layout.nodeBounds.values.firstOrNull())
        }
    }
}
