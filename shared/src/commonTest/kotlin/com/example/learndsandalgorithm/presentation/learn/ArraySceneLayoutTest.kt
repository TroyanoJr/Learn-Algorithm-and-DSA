package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ArraySceneLayoutTest {
    @Test
    fun shiftTargetsFollowElementIdentityForBothDirectionsAndDuplicateValues() {
        val values = listOf("10", "20", "30", "40", "50", "60", "70", "80", "100", "100")
        val frames = ArraySceneBuilder.buildInsertDeleteFrames(ArrayTrace.insertDeleteSteps("INSERT", values), "INSERT")
        val layout = ArraySceneLayout.calculate(frames)
        val before = arrayValueTargets(frames[1], layout).associateBy { it.entity.elementId }
        val after = arrayValueTargets(frames[2], layout).associateBy { it.entity.elementId }
        val moved = "array:item:initial:9"
        val otherDuplicate = "array:item:initial:8"
        assertEquals("100", before.getValue(moved).entity.dataValue)
        assertEquals("100", before.getValue(otherDuplicate).entity.dataValue)
        assertEquals(layout.regionLayouts.getValue("array").cellBounds.getValue(9), before.getValue(moved).bounds)
        assertEquals(layout.regionLayouts.getValue("array").cellBounds.getValue(10), after.getValue(moved).bounds)
        assertEquals(before.getValue(otherDuplicate).bounds, after.getValue(otherDuplicate).bounds)
        // Reversing the same pair restores the original target for the same identity.
        assertEquals(before.getValue(moved).bounds, arrayValueTargets(frames[1], layout).first { it.entity.elementId == moved }.bounds)
    }

    @Test
    fun resizeCopyRetainsEachIdentityBetweenTheOldAndNewStorage() {
        val frames = ArraySceneBuilder.buildResizeFrames(ArrayTrace.resizeSteps())
        val layout = ArraySceneLayout.calculate(frames)
        val old = arrayValueTargets(frames[2], layout).associateBy { it.entity.elementId }
        val copied = arrayValueTargets(frames[3], layout).associateBy { it.entity.elementId }
        assertEquals(old.keys, copied.keys)
        old.forEach { (id, source) ->
            val destination = copied.getValue(id)
            assertEquals(source.entity.dataValue, destination.entity.dataValue)
            assertTrue(source.bounds.top < destination.bounds.top)
        }
    }

    @Test
    fun resizeSceneContainsBothArraysInReadableSingleRowsWithoutOverlap() {
        val frames = ArraySceneBuilder.buildResizeFrames(ArrayTrace.resizeSteps())
        val layout = ArraySceneLayout.calculate(frames)
        val repeated = ArraySceneLayout.calculate(frames)
        assertEquals(layout, repeated)
        assertEquals(setOf("primary", "secondary"), layout.regionLayouts.keys)

        layout.regionLayouts.values.forEach { region ->
            val bounds = listOf(region.headerBounds) + region.cellBounds.values + region.indexBounds.values + region.continuationBounds.values
            assertTrue(bounds.all { it.left >= 0f && it.top >= 0f && it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
            region.cellBounds.values.forEach { cell ->
                assertTrue(region.indexBounds.values.any { index -> index.left == cell.left && index.top >= cell.bottom })
            }
            region.cellBounds.values.sortedWith(compareBy<Rect2D> { it.top }.thenBy { it.left }).zipWithNext().forEach { (a, b) ->
                assertTrue(a.right <= b.left || a.bottom <= b.top || b.right <= a.left || b.bottom <= a.top)
            }
        }
        val old = layout.regionLayouts.getValue("primary")
        val new = layout.regionLayouts.getValue("secondary")
        assertTrue(old.cellBounds.values.maxOf { it.bottom } < new.headerBounds.top)
        assertTrue(old.cellBounds.values.all { it.height >= 44f })
        assertTrue(new.cellBounds.values.all { it.height >= 44f })
        assertEquals(emptySet(), old.continuationBounds.keys)
        assertEquals(emptySet(), new.continuationBounds.keys)
        assertEquals(5, old.cellBounds.size)
        assertEquals(10, new.cellBounds.size)
        assertTrue(layout.requiredSceneWidth > 0f && layout.requiredSceneHeight > 0f)
    }

    @Test
    fun traversalAndEditSequencesHaveStableContainedCellAndIndexGeometry() {
        val scenarios = listOf(
            ArraySceneBuilder.buildTraversalFrames(ArrayTrace.traversalSteps()),
            ArraySceneBuilder.buildInsertDeleteFrames(ArrayTrace.insertDeleteSteps("INSERT"), "INSERT"),
            ArraySceneBuilder.buildInsertDeleteFrames(ArrayTrace.insertDeleteSteps("DELETE"), "DELETE")
        )
        scenarios.forEach { frames ->
            val layout = ArraySceneLayout.calculate(frames)
            assertEquals(layout, ArraySceneLayout.calculate(frames))
            val region = layout.regionLayouts.getValue("array")
            val all = region.cellBounds.values + region.indexBounds.values + region.continuationBounds.values + region.headerBounds
            assertTrue(all.all { it.left >= 0f && it.top >= 0f && it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
            assertTrue(region.cellBounds.keys.all { it in region.indexBounds.keys })
            assertEquals(0, region.continuationBounds.size)
            region.cellBounds.values.sortedBy { it.left }.zipWithNext().forEach { (left, right) ->
                assertEquals(4f, right.left - left.right)
            }
            assertTrue(layout.requiredSceneWidth <= 24f + region.cellBounds.size * 36f + (region.cellBounds.size - 1) * 4f)
        }
    }

    @Test
    fun initialFitUsesBothNaturalSceneDimensionsAtShortLandscapeSizes() {
        val frames = ArraySceneBuilder.buildResizeFrames(ArrayTrace.resizeSteps())
        val layout = ArraySceneLayout.calculate(frames)
        listOf(640f to 320f, 740f to 360f, 840f to 393f).forEach { (width, height) ->
            val scale = ArraySceneLayout.initialFitScale(layout, width * 0.55f, height * 0.62f)
            assertTrue(scale in 0f..1f)
            assertTrue(layout.requiredSceneWidth * scale <= width * 0.55f + 0.01f)
            assertTrue(layout.requiredSceneHeight * scale <= height * 0.62f + 0.01f)
        }
        assertEquals(
            minOf(1f, 300f / layout.requiredSceneWidth, 180f / layout.requiredSceneHeight),
            ArraySceneLayout.initialFitScale(layout, 300f, 180f)
        )
    }

    @Test
    fun largerMeasuredTextExpandsBoundsRatherThanClipping() {
        val frames = ArraySceneBuilder.buildResizeFrames(ArrayTrace.resizeSteps())
        val normal = ArraySceneLayout.calculate(frames)
        val scaled = ArraySceneLayout.calculate(
            frames,
            valueTextWidthDp = 52f,
            valueTextHeightDp = 31f,
            indexTextWidthDp = 30f,
            indexTextHeightDp = 22f,
            headerTextWidthDp = 360f,
            headerTextHeightDp = 28f,
            continuationTextWidthDp = 180f,
            continuationTextHeightDp = 22f
        )
        assertTrue(scaled.requiredSceneWidth >= normal.requiredSceneWidth)
        assertTrue(scaled.requiredSceneHeight >= normal.requiredSceneHeight)
        scaled.regionLayouts.values.forEach { region ->
            assertTrue((region.cellBounds.values + region.indexBounds.values + region.continuationBounds.values + region.headerBounds).all {
                it.left >= 0f && it.top >= 0f && it.right <= scaled.requiredSceneWidth && it.bottom <= scaled.requiredSceneHeight
            })
        }
    }
}
