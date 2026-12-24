package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import androidx.compose.ui.unit.IntSize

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
    fun depthRelocationKeepsOneEnvelopeAndNodesSeparatedAtIntermediatePositions() {
        val frames = build(listOf(38, 27, 38, 3, 9))
        val baseline = MergeSortFullSceneLayout.calculate(frames)
        frames.forEachIndexed { index, frame ->
            val depth = mergeFullExpandedDepth(frame)
            val before = frames.getOrNull(index - 1)?.let(::mergeFullExpandedDepth) ?: depth
            listOf(0f, .25f, .5f, .75f, 1f).forEach { progress ->
                val position = before + (depth - before) * progress
                val layout = MergeSortFullSceneLayout.calculate(frames, expandedDepth = depth, expandedDepthPosition = position)
                assertEquals(baseline.requiredSceneWidth, layout.requiredSceneWidth)
                assertEquals(baseline.requiredSceneHeight, layout.requiredSceneHeight)
                layout.nodeBounds.values.forEachIndexed { nodeIndex, node ->
                    layout.nodeBounds.values.drop(nodeIndex + 1).forEach { other -> assertTrue(!overlaps(node, other)) }
                }
            }
        }
    }

    @Test
    fun optInFitEnlargesOnlyWhenBothViewportDimensionsPermit() {
        val layout = MergeSortFullSceneLayout.calculate(build(listOf(38, 27, 38, 3, 9)))
        val size = IntSize(layout.requiredSceneWidth.toInt(), layout.requiredSceneHeight.toInt())
        val original = VisualizerCanvasState(autoFitMaxScale = 1f)
        val expanded = VisualizerCanvasState(autoFitMaxScale = 1.25f)
        listOf(original, expanded).forEach { it.updateContentSize(size); it.updateViewportSize(IntSize(400, 320)) }
        assertEquals(1f, original.scale)
        assertTrue(expanded.scale > original.scale)
        assertTrue(size.width * expanded.scale <= 400f && size.height * expanded.scale <= 320f)
        listOf(original, expanded).forEach { it.updateViewportSize(IntSize(400, 220)) }
        assertEquals(original.scale, expanded.scale, .0001f)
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

    @Test fun revealedDepthUsesOnlyVisibleLevelsAndReclaimsTheFinalLane() {
        val frames = build(listOf(38, 27, 38, 3, 9))
        val full = MergeSortFullSceneLayout.calculate(frames)
        frames.forEachIndexed { index, frame ->
            val depth = mergeFullVisibleDepth(frame)
            val gap = mergeFullReserveGap(frames, frame)
            val layout = MergeSortFullSceneLayout.calculate(frames, expandedDepth = mergeFullExpandedDepth(frame),
                visibleDepthLimit = depth, reserveBufferGap = gap)
            frame.meta.visibleNodes.forEach { node ->
                assertTrue(layout.nodeBounds.getValue(node.nodeId).bottom <= layout.requiredSceneHeight)
            }
            if (mergeFullHasBuffer(frame)) {
                val node = frame.meta.traceStep.activeNodeId!!
                assertTrue(gap && layout.bufferCells.getValue(node).isNotEmpty())
                assertTrue(layout.bufferCells.getValue(node).values.all { it.bottom <= layout.requiredSceneHeight })
            }
            if (index > 0 && mergeFullVisibleDepth(frames[index - 1]) == depth &&
                mergeFullReserveGap(frames, frames[index - 1]) == gap) {
                val previous = MergeSortFullSceneLayout.calculate(frames, expandedDepth = mergeFullExpandedDepth(frames[index - 1]),
                    visibleDepthLimit = depth, reserveBufferGap = gap)
                assertEquals(previous.requiredSceneHeight, layout.requiredSceneHeight)
                assertEquals(previous.requiredSceneWidth, layout.requiredSceneWidth)
            }
            if (depth < 3 || !gap) assertTrue(layout.requiredSceneHeight < full.requiredSceneHeight)
        }
        val last = frames.last()
        assertTrue(!mergeFullReserveGap(frames, last))
        assertEquals(9, last.meta.visibleNodes.size)
    }

    @Test fun responsiveSlotWidthUsesSurplusWithoutReducingFit() {
        val frames = build(listOf(38, 27, 38, 3, 9))
        frames.forEach { frame ->
            val depth = mergeFullVisibleDepth(frame)
            val gap = mergeFullReserveGap(frames, frame)
            val base = MergeSortFullSceneLayout.calculate(frames, visibleDepthLimit = depth, reserveBufferGap = gap)
            listOf(400f to 220f, 240f to 224f, 400f to 320f, 320f to 180f).forEach { (w, h) ->
                val expanded = mergeFullResponsiveCellWidth(48f, 5, base.requiredSceneWidth, base.requiredSceneHeight, w, h)
                val next = MergeSortFullSceneLayout.calculate(frames, expanded, visibleDepthLimit = depth, reserveBufferGap = gap)
                val fit = minOf(w / base.requiredSceneWidth, h / base.requiredSceneHeight, 1.25f)
                val actual = minOf(w / next.requiredSceneWidth, h / next.requiredSceneHeight, 1.25f)
                assertTrue(expanded >= 48f && actual + .0001f >= fit)
            }
        }
    }


    @Test fun directCanvasFitKeepsEveryAutomaticFrameInsideActualPane() {
        val frames = build(listOf(38, 27, 38, 3, 9))
        val panes = listOf(509f to 287f, 400f to 220f, 240f to 224f, 720f to 360f, 160f to 100f)
        val metrics = listOf(Triple(48f, 30f, 14f), Triple(90f, 48f, 24f))
        for (frame in frames) for ((cellW, cellH, headerH) in metrics) for ((w, h) in panes) {
            val depth = mergeFullVisibleDepth(frame)
            val gap = mergeFullReserveGap(frames, frame)
            val layout = MergeSortFullSceneLayout.calculate(frames, cellW, cellH, headerH,
                expandedDepth = mergeFullExpandedDepth(frame), visibleDepthLimit = depth, reserveBufferGap = gap)
            val fit = assertNotNull(mergeFullCanvasFit(w, h, layout.requiredSceneWidth, layout.requiredSceneHeight))
            assertTrue(fit.scale > 0f && fit.scale <= 1.25f)
            assertTrue(fit.x >= 0f && fit.y >= 0f)
            assertTrue(fit.x + fit.scale * layout.requiredSceneWidth <= w + .001f)
            assertTrue(fit.y + fit.scale * layout.requiredSceneHeight <= h + .001f)
            val visible = frame.meta.visibleNodes.map { layout.nodeBounds.getValue(it.nodeId) } +
                if (mergeFullHasBuffer(frame)) layout.bufferCells.getValue(frame.meta.traceStep.activeNodeId!!).values else emptyList()
            visible.forEach { rect ->
                assertTrue(fit.x + fit.scale * rect.left >= 0f && fit.y + fit.scale * rect.top >= 0f)
                assertTrue(fit.x + fit.scale * rect.right <= w + .001f && fit.y + fit.scale * rect.bottom <= h + .001f)
            }
            mergeFullMotions(frame, layout).forEach { motion ->
                (0..20).forEach { t ->
                    val rect = mergeFullMotionPosition(motion, t / 20f)
                    assertTrue(fit.x + fit.scale * rect.left >= 0f && fit.y + fit.scale * rect.top >= 0f)
                    assertTrue(fit.x + fit.scale * rect.right <= w + .001f && fit.y + fit.scale * rect.bottom <= h + .001f)
                }
            }
        }
        assertEquals(null, mergeFullCanvasFit(0f, 200f, 300f, 200f))
        assertEquals(null, mergeFullCanvasFit(400f, 200f, Float.NaN, 200f))
    }
}
