package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StackSceneLayoutTest {
    @Test
    fun enteringAndExitingElementsMoveWithinReservedSceneBounds() {
        listOf(false, true).forEach { linked ->
            val layout = StackSceneLayout.calculate(maxDepth = 6, includeLinked = linked)
            val bounds = if (linked) layout.linkedNodeBounds.getValue("stack_linked:0") else layout.arrayBounds.getValue("stack_array:5")
            val enteringStart = stackTransitionPose(bounds, 0f, entering = true, linked = linked)
            val enteringEnd = stackTransitionPose(bounds, 1f, entering = true, linked = linked)
            val exitingStart = stackTransitionPose(bounds, 0f, entering = false, linked = linked)
            val exitingEnd = stackTransitionPose(bounds, 1f, entering = false, linked = linked)
            assertEquals(0f, enteringStart.alpha)
            assertEquals(bounds, enteringEnd.bounds)
            assertEquals(1f, enteringEnd.alpha)
            assertEquals(bounds, exitingStart.bounds)
            assertEquals(0f, exitingEnd.alpha)
            listOf(enteringStart.bounds, enteringEnd.bounds, exitingStart.bounds, exitingEnd.bounds).forEach { rect ->
                assertTrue(rect.left >= 0f && rect.top >= 0f && rect.right <= layout.requiredSceneWidth && rect.bottom <= layout.requiredSceneHeight)
            }
        }
    }

    @Test
    fun linkedPushAndPopKeepExistingIdentitiesInTheSameReservedColumns() {
        val steps = StackTrace.stepsFor(StackDemonstration.IMPLEMENTATIONS)
        val scenes = StackSceneBuilder.buildScenes(steps)
        val maxDepth = steps.maxOf { it.values.size }
        val columnsById = mutableMapOf<String, String>()
        scenes.forEach { scene ->
            val entities = scene.subScenes.single { it.subPaneId == "stack_linked" }.entities
            entities.forEach { entity ->
                val column = stackLinkedReservedSlot(entity.slotKey, entities.size, maxDepth)
                val prior = columnsById[entity.elementId]
                if (prior != null) assertEquals(prior, column)
                columnsById[entity.elementId] = column
            }
        }
    }

    @Test
    fun sequenceLayoutsAreStableAndContainStackCellsAndLabels() {
        val sequence = StackTrace.stepsFor(StackDemonstration.FUNDAMENTALS)
        val maxDepth = sequence.maxOf { it.values.size }
        val layouts = sequence.map { StackSceneLayout.calculate(maxDepth) }
        assertEquals(1, layouts.distinct().size)
        layouts.forEach { layout ->
            val all = layout.arrayBounds.values + layout.arrayIndexBounds.values + layout.topLabelBounds + layout.bottomLabelBounds
            assertTrue(all.all { it.left >= 0f && it.top >= 0f && it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
            layout.arrayBounds.values.sortedBy { it.top }.zipWithNext().forEach { (a, b) -> assertTrue(a.bottom <= b.top) }
            val topIndex = maxDepth - 1
            if (topIndex >= 0) assertEquals(layout.arrayBounds.getValue("stack_array:$topIndex").top, layout.arrayBounds.values.minOf { it.top })
        }
    }

    @Test
    fun linkedNodesAndArrowClearanceFitTheSceneAtStableMaximumDepth() {
        val steps = StackTrace.stepsFor(StackDemonstration.IMPLEMENTATIONS)
        val maxDepth = steps.maxOf { it.values.size }
        val layout = StackSceneLayout.calculate(maxDepth, includeLinked = true)
        assertEquals(1, steps.map { StackSceneLayout.calculate(maxDepth, includeLinked = true) }.distinct().size)
        val nodes = layout.linkedNodeBounds.values
        assertEquals(maxDepth, nodes.size)
        nodes.sortedBy { it.left }.zipWithNext().forEach { (a, b) ->
            assertTrue(a.right < b.left)
            assertTrue(b.left - a.right >= 7f)
        }
        assertTrue(layout.headLabelBounds.right <= nodes.first().left)
        assertTrue(nodes.last().right < layout.nullBounds.left)
        val all = nodes + layout.headLabelBounds + layout.nullBounds
        assertTrue(all.all { it.left >= 0f && it.top >= 0f && it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
        assertTrue(layout.requiredSceneHeight < StackSceneLayout.calculate(maxDepth).requiredSceneHeight)
        layout.linkedConnectionLines.values.forEach { line ->
            assertTrue(line.start.x >= 0f && line.end.x <= layout.requiredSceneWidth)
            assertTrue(line.start.y >= 0f && line.start.y <= layout.requiredSceneHeight)
        }
    }

    @Test
    fun fitUsesBothViewportDimensionsAndCapsAtNaturalScale() {
        val layout = StackSceneLayout.calculate(6)
        assertEquals(minOf(1f, 360f / layout.requiredSceneWidth, 200f / layout.requiredSceneHeight), StackSceneLayout.initialFitScale(layout, 360f, 200f))
        assertEquals(1f, StackSceneLayout.initialFitScale(layout, 1000f, 1000f))
        val linked = StackSceneLayout.calculate(6, includeLinked = true)
        assertTrue(StackSceneLayout.initialFitScale(linked, 360f, 200f) in 0f..1f)
    }

    @Test
    fun emptyStateAndBottomLabelHaveReservedNonOverlappingBounds() {
        val layout = StackSceneLayout.calculate(maxDepth = 0, includeEmptyState = true)
        assertTrue(layout.emptyStateBounds.left >= 0f)
        assertTrue(layout.emptyStateBounds.top >= 0f)
        assertTrue(layout.emptyStateBounds.right <= layout.requiredSceneWidth)
        assertTrue(layout.emptyStateBounds.bottom <= layout.requiredSceneHeight)
        assertTrue(layout.emptyStateBounds.bottom + 6f <= layout.bottomLabelBounds.top)
        assertTrue(layout.bottomLabelBounds.bottom <= layout.requiredSceneHeight)
    }

    @Test
    fun measuredIndexAndNullLabelsExpandTheirContainingGeometry() {
        val layout = StackSceneLayout.calculate(
            maxDepth = 4,
            includeLinked = true,
            headerWidthDp = 260f,
            indexLabelWidthDp = 38f,
            nullLabelWidthDp = 74f,
            nullLabelHeightDp = 24f
        )
        assertTrue(layout.arrayIndexBounds.values.all { it.width >= 38f })
        assertTrue(layout.nullBounds.width >= 74f)
        assertTrue(layout.topLabelBounds.right < layout.requiredSceneWidth)
        assertTrue(layout.nullBounds.right < layout.requiredSceneWidth)
        assertTrue(layout.nullBounds.bottom <= layout.requiredSceneHeight)
    }

    @Test
    fun longValuesAndPointerFieldsReserveIndependentSpace() {
        val layout = StackSceneLayout.calculate(maxDepth = 3, includeLinked = true,
            maxValueWidthDp = 60f, pointerWidthDp = 25f, topMarkerWidthDp = 70f)
        assertTrue(layout.linkedNodeBounds.values.all { it.width >= 60f + 25f + 4f })
        assertTrue(layout.requiredSceneWidth >= layout.arrayBounds.values.first().right + 6f + 70f + 8f)
    }
}
