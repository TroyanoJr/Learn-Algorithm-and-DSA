package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MergeSortFullMotionTest {
    private val frames = MergeSortFullSceneBuilder.build(MergeSortFullTrace.stepsForFullSort())
    private fun layout(frame: MergeSortFullSceneFrame) = MergeSortFullSceneLayout.calculate(frames, expandedDepth = mergeFullExpandedDepth(frame))

    @Test fun adjacentTransitionsReverseAndInterruptionsSnap() {
        assertEquals(FullMergeTransition.FORWARD, mergeFullTransition(4, 5, false, false))
        assertEquals(FullMergeTransition.REVERSE, mergeFullTransition(5, 4, false, false))
        assertEquals(FullMergeTransition.SNAP, mergeFullTransition(5, 0, true, false))
        assertEquals(FullMergeTransition.SNAP, mergeFullTransition(5, 6, false, true))
        assertEquals(FullMergeTransition.SNAP, mergeFullTransition(1, 8, false, false))
        assertEquals(5, mergeFullTransitionDisplayedIndex(4, 5, FullMergeTransition.FORWARD))
        assertEquals(5, mergeFullTransitionDisplayedIndex(5, 4, FullMergeTransition.REVERSE))
        assertEquals(0, mergeFullTransitionDisplayedIndex(5, 0, FullMergeTransition.SNAP))
    }

    @Test fun speedChangesContinueManualMotionWhileAutoplayPauseHoldsIt() {
        assertTrue(mergeFullShouldContinueMotion(false, false, false))
        assertTrue(!mergeFullShouldContinueMotion(false, false, true))
        assertTrue(mergeFullShouldContinueMotion(true, false, true))
        assertTrue(mergeFullShouldContinueMotion(false, true, true))
    }

    @Test fun interruptionReversesOnlyToTheCurrentTransitionStart() {
        assertTrue(mergeFullCanReverseInFlight(false, true, 4, 4, 5))
        assertTrue(mergeFullCanReverseInFlight(false, true, 5, 5, 4))
        assertTrue(!mergeFullCanReverseInFlight(true, true, 4, 4, 5))
        assertTrue(!mergeFullCanReverseInFlight(false, false, 4, 4, 5))
        assertTrue(!mergeFullCanReverseInFlight(false, true, 6, 4, 5))
    }

    @Test fun transferMotionsUseTheSelectedIdentityAndExactSlots() {
        frames.filter { it.meta.traceStep.event in setOf(FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING, FullMergeEvent.COPY_BACK) }.forEach { frame ->
            val step = frame.meta.traceStep
            val layout = layout(frame)
            val motion = mergeFullMotions(frame, layout).single()
            assertEquals(step.selectedElement, motion.element)
            if (step.event == FullMergeEvent.COPY_BACK) {
                val index = step.copyBackIndex!!
                val nodeId = step.activeNodeId!!
                assertEquals(layout.bufferCells.getValue(nodeId).getValue(index), motion.source)
                assertEquals(layout.nodeCells.getValue(nodeId).getValue(index), motion.destination)
            } else {
                val node = frame.meta.visibleNodes.single { it.nodeId == step.activeNodeId }
                val child = if (step.selectedSource == FullMergeSource.LEFT) node.leftChildId!! else node.rightChildId!!
                val index = if (step.selectedSource == FullMergeSource.LEFT) step.pointersBeforeTransfer!!.left else step.pointersBeforeTransfer!!.right
                assertEquals(layout.nodeCells.getValue(child).getValue(index), motion.source)
                assertEquals(layout.bufferCells.getValue(node.nodeId).getValue(step.newlyWrittenBufferSlot!!), motion.destination)
                val midpoint = mergeFullMotionPosition(motion, .5f)
                assertTrue(midpoint.left.isFinite() && midpoint.top.isFinite())
            }
            assertEquals(motion.source, mergeFullMotionPosition(motion, 0f))
            assertEquals(motion.destination, mergeFullMotionPosition(motion, 1f))
        }
    }

    @Test fun repeatedValuesKeepTheirOwnOccurrenceIdentityInMotion() {
        val repeated = MergeSortFullSceneBuilder.build(MergeSortFullTrace.stepsForFullSort(listOf(2, 2, 2, 1)))
        val identities = mutableSetOf<String>()
        repeated.filter { it.meta.traceStep.event == FullMergeEvent.WRITE_BUFFER || it.meta.traceStep.event == FullMergeEvent.FLUSH_REMAINING }
            .forEach { frame ->
                val geometry = MergeSortFullSceneLayout.calculate(repeated, expandedDepth = mergeFullExpandedDepth(frame))
                val motion = mergeFullMotions(frame, geometry).single()
                assertEquals(frame.meta.traceStep.selectedElement, motion.element)
                if (motion.element.value == 2) identities.add(motion.element.identity)
                assertEquals(motion.source, mergeFullMotionPosition(motion, 0f))
                assertEquals(motion.destination, mergeFullMotionPosition(motion, 1f))
            }
        assertEquals(3, identities.size)
    }

    @Test fun motionDescriptorInterpolationKeepsIdentityAndEndpointGeometry() {
        frames.filter { it.meta.traceStep.event == FullMergeEvent.DIVIDE }.forEach { frame ->
            val before = MergeSortFullSceneLayout.calculate(frames, measuredCellWidth = 48f)
            val after = MergeSortFullSceneLayout.calculate(frames, measuredCellWidth = 64f)
            val start = mergeFullMotions(frame, before)
            val end = mergeFullMotions(frame, after)
            assertEquals(start, mergeFullInterpolateMotions(start, end, 0f))
            assertEquals(end, mergeFullInterpolateMotions(start, end, 1f))
            assertEquals(end.map { it.element.identity }, mergeFullInterpolateMotions(start, end, .5f).map { it.element.identity })
        }
    }

    @Test fun divideAndReturnUseNodeReferencesAndPreserveOccurrences() {
        frames.filter { it.meta.traceStep.event == FullMergeEvent.DIVIDE }.forEach { frame ->
            val motions = mergeFullMotions(frame, layout(frame))
            assertEquals(frame.meta.traceStep.activeRange!!.size, motions.size)
            assertEquals(frame.meta.traceStep.workingElements.subList(frame.meta.traceStep.activeRange!!.start, frame.meta.traceStep.activeRange!!.endExclusive).map { it.identity }.toSet(), motions.map { it.element.identity }.toSet())
            assertTrue(motions.all { it.kind == FullMergeMotionKind.DIVIDE && it.sourceSlot == it.destinationSlot })
        }
        frames.filter { it.meta.traceStep.event == FullMergeEvent.RETURN && it.meta.traceStep.returnToNodeId != null }.forEach { frame ->
            assertTrue(mergeFullMotions(frame, layout(frame)).all { it.kind == FullMergeMotionKind.RETURN && it.sourceSlot == it.destinationSlot })
        }
    }

    @Test fun transferCorridorIsFiniteContinuousAndReverseUsesTheSamePath() {
        frames.filter { it.meta.traceStep.event == FullMergeEvent.WRITE_BUFFER || it.meta.traceStep.event == FullMergeEvent.FLUSH_REMAINING }
            .forEach { frame ->
                val motion = mergeFullMotions(frame, layout(frame)).single()
                val forward = (0..1000).map { mergeFullMotionPosition(motion, it / 1000f) }
                assertTrue(forward.all { it.left.isFinite() && it.top.isFinite() })
                forward.zipWithNext().forEach { (a, b) ->
                    assertTrue(kotlin.math.abs(a.left - b.left) < 2f && kotlin.math.abs(a.top - b.top) < 2f)
                }
                val reverse = (1000 downTo 0).map { mergeFullMotionPosition(motion, it / 1000f) }
                assertEquals(forward, reverse.reversed())
            }
    }

    @Test fun degenerateTransferCorridorHasFiniteEndpoints() {
        assertEquals(4f to 5f, mergeFullTransferPoint(4f, 5f, 4f, 5f, 5f, .5f))
        for (i in 0..100) {
            val point = mergeFullTransferPoint(4f, 20f, 4f, 0f, 10f, i / 100f)
            assertTrue(point.first.isFinite() && point.second.isFinite())
        }
    }

    @Test fun transferAvoidsOtherBufferAndSourceRunCells() {
        frames.filter { it.meta.traceStep.event == FullMergeEvent.WRITE_BUFFER || it.meta.traceStep.event == FullMergeEvent.FLUSH_REMAINING }
            .forEach { frame ->
                val geometry = layout(frame)
                val motion = mergeFullMotions(frame, geometry).single()
                val visibleIds = frame.meta.visibleNodes.map { it.nodeId }.toSet()
                val obstacles = geometry.nodeCells.filterKeys { it in visibleIds }.flatMap { (id, slots) ->
                    slots.filterKeys { id != motion.sourceNodeId || it != motion.sourceSlot }.values
                } +
                    geometry.bufferCells[motion.destinationNodeId].orEmpty().filterKeys { it != motion.destinationSlot }.values
                for (i in 0..500) {
                    val moving = mergeFullMotionPosition(motion, i / 500f)
                    obstacles.forEach { other ->
                        assertTrue(moving.right <= other.left || other.right <= moving.left ||
                            moving.bottom <= other.top || other.bottom <= moving.top, "collision at $i: $moving / $other")
                    }
                }
            }
    }

    @Test fun mergeFramesDoNotNeedToRelocateAnOccupiedBufferGap() {
        frames.forEachIndexed { index, frame ->
            if (frame.meta.traceStep.event in setOf(FullMergeEvent.MERGE_START, FullMergeEvent.COMPARE,
                    FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING, FullMergeEvent.COPY_BACK)) {
                assertTrue(index > 0)
                assertEquals(mergeFullExpandedDepth(frames[index - 1]), mergeFullExpandedDepth(frame),
                    "buffer depth changes at trace step $index")
            }
        }
    }

    @Test fun gapRelocationInterpolatesMatchingGeometryAtBothEndpoints() {
        val a = MergeSortFullSceneLayout.calculate(frames, expandedDepth = 1, expandedDepthPosition = 0f)
        val b = MergeSortFullSceneLayout.calculate(frames, expandedDepth = 1, expandedDepthPosition = 1f)
        assertEquals(a.nodeBounds, mergeFullInterpolateLayout(a, b, 0f).nodeBounds)
        assertEquals(b.nodeBounds, mergeFullInterpolateLayout(a, b, 1f).nodeBounds)
        val middle = mergeFullInterpolateLayout(a, b, .5f)
        middle.nodeBounds.forEach { (id, box) ->
            assertTrue(box.top.isFinite())
            assertEquals((a.nodeBounds.getValue(id).top + b.nodeBounds.getValue(id).top) / 2f, box.top, .001f)
        }
    }

    @Test fun progressiveStageEndpointsAndIntermediateBoundsRemainContained() {
        frames.zipWithNext().forEach { (previous, current) ->
            fun stage(frame: MergeSortFullSceneFrame) = MergeSortFullSceneLayout.calculate(frames,
                expandedDepth = mergeFullExpandedDepth(frame),
                visibleDepthLimit = mergeFullVisibleDepth(frame), reserveBufferGap = mergeFullReserveGap(frames, frame))
            val before = stage(previous)
            val after = stage(current)
            for (i in 0..100) {
                val progress = i / 100f
                val forward = mergeFullInterpolateLayout(before, after, progress)
                val reverse = mergeFullInterpolateLayout(before, after, 1f - (100 - i) / 100f)
                forward.nodeBounds.forEach { (id, box) ->
                    assertEquals(box.top, reverse.nodeBounds.getValue(id).top, .001f)
                    assertEquals(box.left, reverse.nodeBounds.getValue(id).left, .001f)
                }
                forward.nodeBounds.forEach { (_, box) ->
                    assertTrue(box.left.isFinite() && box.top.isFinite())
                    assertTrue(box.left >= 0f && box.top >= 0f &&
                        box.right <= forward.requiredSceneWidth + .01f && box.bottom <= forward.requiredSceneHeight + .01f)
                }
            }
            assertEquals(after.nodeBounds, mergeFullInterpolateLayout(before, after, 1f).nodeBounds)
        }
    }

    @Test fun bufferFadesBeforeCorridorMovesInEitherDirection() {
        for (i in 0..100) {
            val t = i / 100f
            val opacity = mergeFullExitBufferAlpha(t)
            val geometry = mergeFullExitGeometryProgress(t)
            assertTrue(opacity in 0f..1f && geometry in 0f..1f)
            if (opacity > 0f) assertEquals(0f, geometry)
            if (geometry > 0f) assertEquals(0f, opacity)
            assertEquals(opacity, mergeFullExitBufferAlpha(1f - (100 - i) / 100f), .00001f)
        }
    }

    @Test fun allocationEnvelopeStaysIndependentOfProgressiveDrawingFit() {
        val reference = mergeFullAllocationEnvelope(frames, 48f, 30f, 14f)
        val first = MergeSortFullSceneLayout.calculate(frames, 48f, 30f, 14f,
            visibleDepthLimit = mergeFullVisibleDepth(frames.first()), reserveBufferGap = false)
        assertTrue(first.requiredSceneHeight < reference.requiredSceneHeight)
        val earlyFit = mergeFullCanvasFit(400f, 170f, first.requiredSceneWidth, first.requiredSceneHeight)!!
        val envelopeFit = mergeFullCanvasFit(400f, 170f, reference.requiredSceneWidth, reference.requiredSceneHeight)!!
        assertTrue(earlyFit.scale > envelopeFit.scale)
        for (frame in frames) {
            val stage = MergeSortFullSceneLayout.calculate(frames, 48f, 30f, 14f,
                expandedDepth = mergeFullExpandedDepth(frame), visibleDepthLimit = mergeFullVisibleDepth(frame),
                reserveBufferGap = mergeFullReserveGap(frames, frame))
            assertTrue(stage.requiredSceneHeight <= reference.requiredSceneHeight)
            assertEquals(reference.requiredSceneWidth, stage.requiredSceneWidth)
        }
    }

    @Test fun conciseExplanationPreservesTransferAndStabilityFacts() {
        val steps = frames.map { it.meta.traceStep }
        steps.forEach { step ->
            val explanation = mergeFullEducationalExplanation(step)
            assertTrue(explanation.isNotBlank())
            assertTrue(!Regex("#[0-9]+").containsMatchIn(explanation))
            when (step.event) {
                FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING -> {
                    assertTrue(explanation.contains(step.selectedElement!!.value.toString()))
                    assertTrue(explanation.contains("buffer[${step.newlyWrittenBufferSlot}]"))
                    assertTrue(explanation.contains(step.selectedSource!!.name.lowercase()))
                    if (step.event == FullMergeEvent.WRITE_BUFFER && step.currentComparison?.let { it.leftElement.value == it.rightElement.value } == true)
                        assertTrue(explanation.contains("Equal keys") && explanation.contains("first"))
                }
                FullMergeEvent.COPY_BACK -> {
                    assertTrue(explanation.contains(step.selectedElement!!.value.toString()))
                    assertTrue(explanation.contains("buffer[${step.copyBackIndex}]") && explanation.contains("working[${step.copyBackIndex}]"))
                }
                else -> Unit
            }
        }
    }

}
