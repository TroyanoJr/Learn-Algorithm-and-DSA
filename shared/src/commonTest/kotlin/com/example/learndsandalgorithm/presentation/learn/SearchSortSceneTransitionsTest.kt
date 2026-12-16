package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchSortSceneTransitionsTest {
    @Test fun selectionExchangePreservesIdentitiesAndReverseEndpoints() {
        val frames = SearchSortSceneBuilder.buildSelectionSortFrames(SelectionSortTrace.generate(listOf(2, 2, 1)))
        val index = frames.indexOfFirst { it.meta.selectionEvent == SelectionSortEvent.SWAP }
        val layout = SearchSortSceneLayout.calculate(frames)
        val a = sortingElementPoses(frames[index - 1], layout, 2).associateBy { it.entity.elementId }
        val b = sortingElementPoses(frames[index], layout, 2).associateBy { it.entity.elementId }
        assertEquals(a.mapValues { it.value.body }, sortingTransitionPoses(frames[index - 1], frames[index], layout, 2, 0f).associate { it.entity.elementId to it.body })
        assertEquals(b.mapValues { it.value.body }, sortingTransitionPoses(frames[index], frames[index - 1], layout, 2, 0f).associate { it.entity.elementId to it.body })
        assertEquals(a.getValue("selection:elem:1").body, b.getValue("selection:elem:1").body)
        assertTrue(sortingAdjacentMotionStep(index - 1, index, sortingMotionSteps(frames)))
        val middle = sortingTransitionPoses(frames[index - 1], frames[index], layout, 2, .5f).associateBy { it.entity.elementId }
        assertTrue(middle.getValue("selection:elem:0").label.top != middle.getValue("selection:elem:2").label.top)
        val end = sortingTransitionPoses(frames[index - 1], frames[index], layout, 2, 1f).associateBy { it.entity.elementId }
        assertEquals(b.mapValues { it.value.label }, end.mapValues { it.value.label })
        assertFalse(sortingAdjacentMotionStep(0, index + 1, sortingMotionSteps(frames)))
    }

    @Test fun insertionKeepsHeldKeyAtPassAnchorDuringShifts() {
        val frames = SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.generate(listOf(2, 2, 1)))
        val shifts = frames.filter { it.meta.insertionEvent == InsertionSortEvent.SHIFT }
        val layout = SearchSortSceneLayout.calculate(frames)
        val held = shifts.map { frame -> sortingElementPoses(frame, layout, 2).single { it.held } }
        assertEquals(held.first().body, held.last().body)
        assertEquals("insertion:elem:2", held.first().entity.elementId)
        assertEquals(1, held.first().value)
        assertEquals(3, sortingElementPoses(shifts.first(), layout, 2).size)
        shifts.forEach { frame ->
            val entities = frame.scene.subScenes.single().entities
            assertEquals(3, entities.map { it.elementId }.distinct().size)
            assertTrue(entities.none { it.slotKey == "array_slot:${frame.meta.holeIndex}" })
        }
    }

    @Test fun bubbleComparisonAndEmptyInputsAreSafe() {
        val frames = SearchSortSceneBuilder.buildBubbleSortFrames(BubbleSortTrace.generate(listOf(1, 2, 3)))
        assertTrue(sortingMotionSteps(frames).isEmpty())
        val empty = SearchSortSceneBuilder.buildBubbleSortFrames(BubbleSortTrace.generate(emptyList()))
        assertTrue(sortingElementPoses(empty.single(), SearchSortSceneLayout.calculate(empty), 1).isEmpty())
    }

    @Test fun bubbleSwapAndInsertionShiftReachRecordedEndpoints() {
        val bubble = SearchSortSceneBuilder.buildBubbleSortFrames(BubbleSortTrace.generate(listOf(1, 3, 2)))
        val swap = bubble.indexOfFirst { it.meta.bubbleSwapped }
        val bubbleLayout = SearchSortSceneLayout.calculate(bubble)
        assertTrue(sortingAdjacentMotionStep(swap - 1, swap, sortingMotionSteps(bubble)))
        val start = sortingElementPoses(bubble[swap - 1], bubbleLayout, 3).associateBy { it.entity.elementId }
        val end = sortingElementPoses(bubble[swap], bubbleLayout, 3).associateBy { it.entity.elementId }
        assertEquals(start.getValue("bubble:elem:1").body.left, end.getValue("bubble:elem:2").body.left)
        val insertion = SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.generate(listOf(2, 2, 1)))
        val shift = insertion.indexOfFirst { it.meta.insertionEvent == InsertionSortEvent.SHIFT }
        val layout = SearchSortSceneLayout.calculate(insertion)
        val before = sortingElementPoses(insertion[shift - 1], layout, 2).associateBy { it.entity.elementId }
        val after = sortingElementPoses(insertion[shift], layout, 2).associateBy { it.entity.elementId }
        assertEquals(before.getValue("insertion:elem:2").body, after.getValue("insertion:elem:2").body)
        assertEquals(after.mapValues { it.value.body }, sortingTransitionPoses(insertion[shift - 1], insertion[shift], layout, 2, 1f).associate { it.entity.elementId to it.body })
    }

    @Test fun reinsertionReverseAndIntermediatePosesStayWithinScene() {
        val frames = SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.generate(listOf(3, 2, 1)))
        val layout = SearchSortSceneLayout.calculate(frames)
        val insert = frames.indexOfFirst { it.meta.insertionEvent == InsertionSortEvent.INSERT }
        assertTrue(sortingAdjacentMotionStep(insert, insert - 1, sortingMotionSteps(frames)))
        for (t in listOf(0f, .25f, .5f, .75f, 1f)) {
            val forward = sortingTransitionPoses(frames[insert - 1], frames[insert], layout, 3, t).associateBy { it.entity.elementId }
            val reverse = sortingTransitionPoses(frames[insert], frames[insert - 1], layout, 3, 1f - t).associateBy { it.entity.elementId }
            assertEquals(forward.mapValues { it.value.body }, reverse.mapValues { it.value.body })
            forward.values.forEach { pose ->
                listOf(pose.body, pose.label).forEach { rect ->
                    assertTrue(rect.left.isFinite() && rect.top.isFinite() && rect.right.isFinite() && rect.bottom.isFinite())
                    assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= layout.requiredSceneWidth && rect.bottom <= layout.requiredSceneHeight)
                }
            }
        }
    }

    @Test fun selectionNoOpAndSingletonDoNotAnimate() {
        val frames = SearchSortSceneBuilder.buildSelectionSortFrames(SelectionSortTrace.generate(listOf(1, 2, 3)))
        assertTrue(sortingMotionSteps(frames).isEmpty())
        val single = SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.generate(listOf(7)))
        assertTrue(sortingMotionSteps(single).isEmpty())
        assertEquals(1, sortingElementPoses(single.single(), SearchSortSceneLayout.calculate(single), 7).size)
    }

    @Test fun everyDuplicateIdentityRetainsItsOriginalValueThroughAllFrames() {
        val input = listOf(2, 2, 1)
        val sequences = listOf(
            SearchSortSceneBuilder.buildBubbleSortFrames(BubbleSortTrace.generate(input)),
            SearchSortSceneBuilder.buildSelectionSortFrames(SelectionSortTrace.generate(input)),
            SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.generate(input))
        )
        sequences.forEach { frames ->
            val layout = SearchSortSceneLayout.calculate(frames)
            frames.forEach { frame ->
                val poses = sortingElementPoses(frame, layout, 2)
                assertEquals(input.size, poses.size)
                assertEquals(input.size, poses.map { it.entity.elementId }.distinct().size)
                poses.forEach { pose ->
                    val originalIndex = pose.entity.elementId.substringAfterLast(':').toInt()
                    assertEquals(input[originalIndex], pose.value)
                }
            }
            assertEquals(input.sorted(), frames.last().values)
        }
    }

    @Test fun extractionAndReinsertionUseOneKeyIdentity() {
        val frames = SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.generate(listOf(3, 2, 1)))
        val extraction = frames.indices.first { i -> i > 0 && frames[i].meta.insertionEvent == InsertionSortEvent.COMPARISON &&
            frames[i - 1].meta.passIndex != frames[i].meta.passIndex }
        val layout = SearchSortSceneLayout.calculate(frames)
        assertTrue(sortingAdjacentMotionStep(extraction - 1, extraction, sortingMotionSteps(frames)))
        val source = sortingElementPoses(frames[extraction - 1], layout, 3)
        val destination = sortingElementPoses(frames[extraction], layout, 3)
        val held = destination.single { it.held }
        assertEquals(source.single { it.entity.elementId == held.entity.elementId }.body,
            sortingTransitionPoses(frames[extraction - 1], frames[extraction], layout, 3, 0f).single { it.entity.elementId == held.entity.elementId }.body)
        assertEquals(held.body, layout.heldKeyBounds.getValue(frames[extraction].meta.passIndex!!))
        assertTrue(sortingAdjacentMotionStep(extraction, extraction - 1, sortingMotionSteps(frames)))
    }

    @Test fun allDefaultMotionPosesRemainFiniteAndInsideSequenceGeometry() {
        val sequences = listOf(
            SearchSortSceneBuilder.buildBubbleSortFrames(BubbleSortTrace.steps),
            SearchSortSceneBuilder.buildSelectionSortFrames(SelectionSortTrace.steps),
            SearchSortSceneBuilder.buildInsertionSortFrames(InsertionSortTrace.steps)
        )
        sequences.forEach { frames ->
            val layout = SearchSortSceneLayout.calculate(frames)
            val max = frames.flatMap { it.values }.maxOrNull() ?: 1
            sortingMotionSteps(frames).forEach { step ->
                listOf(0f, .25f, .5f, .75f, 1f).forEach { fraction ->
                    val poses = sortingTransitionPoses(frames[step - 1], frames[step], layout, max, fraction)
                    assertEquals(frames[step].values.size, poses.size)
                    poses.forEach { pose ->
                        listOf(pose.body, pose.label).forEach { rect ->
                            assertTrue(rect.left.isFinite() && rect.top.isFinite() && rect.right.isFinite() && rect.bottom.isFinite())
                            assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= layout.requiredSceneWidth && rect.bottom <= layout.requiredSceneHeight)
                        }
                    }
                }
            }
        }
    }
}
