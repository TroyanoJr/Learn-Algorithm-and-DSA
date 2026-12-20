package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.unit.IntSize

class QueueSceneLayoutTest {
    @Test fun largeFrontLabelRemainsWithinTheSequenceScene() {
        val layout = QueueSceneLayout.calculate(
            QueueSceneLayoutArgs(capacity = 5, maxItems = 3, showLinked = true, frontTextHeightDp = 90f)
        )
        assertTrue(layout.linkedFrontBounds.top >= 0f)
        assertTrue(layout.linkedFrontBounds.bottom <= layout.requiredSceneHeight)
        assertTrue(layout.linkedNullBounds.bottom <= layout.requiredSceneHeight)
    }
    @Test
    fun slotTransitionKeepsOldAndNewValuesThroughInsertionAndRemoval() {
        val entered = queueSlotGlyphs(null, "A", 0.5f).single()
        assertEquals("A", entered.text)
        assertEquals(0.5f, entered.alpha)
        val removed = queueSlotGlyphs("A", null, 0.5f)
        assertEquals(listOf("A", "·"), removed.map { it.text })
        assertTrue(removed.all { it.alpha == 0.5f })
        assertEquals(listOf(QueueSlotGlyph("A", 1f, 0f)), queueSlotGlyphs("A", "A", 0f))
        assertEquals(listOf(QueueSlotGlyph("·", 1f, 0f)), queueSlotGlyphs(null, null, 1f))
    }
    @Test
    fun linkedTargetsFollowOccurrenceIdentityAcrossFrontRemoval() {
        val steps = QueueTrace.generate(
            listOf(QueueOperation.Dequeue, QueueOperation.Enqueue("X")), 5,
            initialValues = listOf("X", "X", "Y"), representation = QueueRepresentation.ARRAY_AND_LINKED
        )
        val scenes = QueueSceneBuilder.buildScenes(steps)
        val layout = QueueSceneLayout.calculate(5, steps.maxOf { it.size }, showLinked = true)
        val before = queueLinkedTargets(scenes[0], layout)
        val after = queueLinkedTargets(scenes[1], layout)
        assertEquals(3, before.size)
        assertTrue("queue:item:initial:0" !in after)
        assertTrue(after.getValue("queue:item:initial:1").left < before.getValue("queue:item:initial:1").left)
        assertTrue(after.getValue("queue:item:initial:2").left < before.getValue("queue:item:initial:2").left)
        assertEquals(layout.linkedNodeBounds.getValue("queue_linked:0"), after.getValue("queue:item:initial:1"))
    }
    @Test
    fun adaptiveFitHelpsCompactQueueScenesWithoutBreakingContainment() {
        listOf(4, 5).forEach { capacity ->
            val layout = QueueSceneLayout.calculate(capacity, capacity, showLinked = false)
            val state = VisualizerCanvasState(autoFitMaxScale = 1.25f)
            state.updateViewportSize(IntSize(460, 250))
            state.updateContentSize(IntSize(layout.requiredSceneWidth.toInt(), layout.requiredSceneHeight.toInt()))
            assertEquals(1.25f, state.scale)
            assertTrue(layout.requiredSceneWidth * state.scale <= 460f)
            assertTrue(layout.requiredSceneHeight * state.scale <= 250f)
            state.updateViewportSize(IntSize(200, 100))
            assertTrue(state.scale < 1f)
        }
    }
    @Test
    fun allQueueSnapshotsShareCapacityGeometryAndStayContained() {
        QueueDemonstration.entries.forEach { demo ->
            val steps = QueueTrace.stepsFor(demo)
            val showLinked = steps.first().representation == QueueRepresentation.ARRAY_AND_LINKED
            val maxItems = steps.maxOf { it.values.size }
            val layouts = steps.map { QueueSceneLayout.calculate(it.capacity, maxItems, showLinked) }
            assertEquals(1, layouts.distinct().size)
            val layout = layouts.first()
            val rects = layout.arraySlotBounds.values + layout.arrayIndexBounds.values + layout.arrayValueBounds.values + layout.frontRearLabelBounds.values +
                layout.linkedHeadingBounds + layout.linkedNodeBounds.values + layout.linkedFrontBounds + layout.linkedNullBounds
            assertTrue(rects.all { it.left >= 0f && it.top >= 0f && it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
            layout.arraySlotBounds.values.sortedBy { it.left }.zipWithNext().forEach { (a, b) -> assertTrue(a.right <= b.left) }
            layout.linkedNodeBounds.values.sortedBy { it.left }.zipWithNext().forEach { (a, b) -> assertTrue(a.right < b.left) }
            if (showLinked && layout.linkedNodeBounds.isNotEmpty()) {
                assertTrue(layout.linkedHeadingBounds.bottom < layout.linkedNodeBounds.values.minOf { it.top })
            }
            steps.forEach { step ->
                val front = layout.frontRearLabelBounds.getValue(step.frontIndex)
                val rear = layout.frontRearLabelBounds.getValue(step.nextRearIndex)
                assertEquals(layout.arraySlotBounds.getValue(step.frontIndex).left, front.left)
                assertEquals(layout.arraySlotBounds.getValue(step.nextRearIndex).left, rear.left)
            }
        }
    }

    @Test
    fun nextArrowSegmentsHaveClearanceAndRemainWithinBounds() {
        val layout = QueueSceneLayout.calculate(capacity = 5, maxItems = 5, showLinked = true)
        layout.linkedNodeBounds.values.sortedBy { it.left }.zipWithNext().forEach { (a, b) ->
            assertTrue(b.left - a.right >= 7f)
        }
        layout.linkedConnectionLines.values.forEach { line ->
            assertTrue(line.start.x >= 0f && line.end.x <= layout.requiredSceneWidth)
            assertTrue(line.start.y >= 0f && line.start.y <= layout.requiredSceneHeight)
        }
        assertTrue(layout.linkedNullBounds.left > layout.linkedNodeBounds.values.maxOf { it.right })
    }

    @Test
    fun fitIncludesCompleteSceneAndUsesBothAxes() {
        val layout = QueueSceneLayout.calculate(5, 5, true)
        assertEquals(minOf(1f, 360f / layout.requiredSceneWidth, 200f / layout.requiredSceneHeight), QueueSceneLayout.initialFitScale(layout, 360f, 200f))
        assertEquals(1f, QueueSceneLayout.initialFitScale(layout, 1000f, 1000f))
        val circular = QueueSceneLayout.calculate(4, 4, false)
        assertTrue(QueueSceneLayout.initialFitScale(circular, 320f, 180f) in 0f..1f)
    }
}
