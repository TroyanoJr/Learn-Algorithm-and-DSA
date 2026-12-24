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
                assertTrue(midpoint.top > motion.destination.bottom)
                val childTop = layout.nodeBounds.getValue(child).top
                assertTrue(midpoint.bottom < childTop)
            }
            assertEquals(motion.source, mergeFullMotionPosition(motion, 0f))
            assertEquals(motion.destination, mergeFullMotionPosition(motion, 1f))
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

    @Test fun transferCornersAreContinuousAndReverseUsesTheSamePath() {
        frames.filter { it.meta.traceStep.event == FullMergeEvent.WRITE_BUFFER || it.meta.traceStep.event == FullMergeEvent.FLUSH_REMAINING }
            .forEach { frame ->
                val motion = mergeFullMotions(frame, layout(frame)).single()
                listOf(.3f, .7f).forEach { corner ->
                    val before = mergeFullMotionPosition(motion, corner - .001f)
                    val at = mergeFullMotionPosition(motion, corner)
                    val after = mergeFullMotionPosition(motion, corner + .001f)
                    assertTrue(kotlin.math.abs(before.left - at.left) < .02f && kotlin.math.abs(after.left - at.left) < .02f)
                    assertTrue(kotlin.math.abs(before.top - at.top) < .02f && kotlin.math.abs(after.top - at.top) < .02f)
                }
                val forward = (0..20).map { mergeFullMotionPosition(motion, it / 20f) }
                val reverse = (20 downTo 0).map { mergeFullMotionPosition(motion, it / 20f) }
                assertEquals(forward, reverse.reversed())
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
