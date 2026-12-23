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
}
