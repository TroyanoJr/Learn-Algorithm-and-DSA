package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class DequeSceneLayoutTest {
    @Test fun measuredMarkersAndLabelsHaveClearBounds() {
        val layout = DequeSceneLayout.calculate(5, labelWidth = 230f, labelHeight = 14f, markerHeight = 12f)
        val all = layout.physical.values + layout.logical.values + layout.indices.values + layout.markers.values + listOf(layout.physicalHeading, layout.logicalHeading, layout.nextRearLabel)
        assertTrue(all.all { it.left >= 0f && it.top >= 0f && it.right <= layout.width && it.bottom <= layout.height })
        layout.indices.forEach { (i, rect) -> assertEquals(layout.physical.getValue(i).left + layout.physical.getValue(i).width / 2, rect.left + rect.width / 2) }
        layout.markers.forEach { (i, rect) -> assertEquals(layout.physical.getValue(i).left + layout.physical.getValue(i).width / 2, rect.left + rect.width / 2); assertTrue(rect.width >= 24f) }
        val large = DequeSceneLayout.calculate(5, labelWidth = 300f, labelHeight = 24f, markerHeight = 20f)
        assertTrue(large.markers.values.all { it.bottom <= large.logicalHeading.top })
        assertTrue(large.nextRearLabel.bottom <= large.height)
    }
    @Test fun cellsStayWithinSceneAndReadable() {
        val layout = DequeSceneLayout.calculate(5)
        val cells = layout.physical.values + layout.logical.values
        assertTrue(cells.all { it.left >= 0 && it.top >= 0 && it.right <= layout.width && it.bottom <= layout.height })
        assertTrue(layout.physical.values.maxOf { it.bottom } < layout.logical.values.minOf { it.top })
        assertTrue(layout.physical.values.toList().zipWithNext().all { (a, b) -> a.right < b.left })
        assertTrue(layout.logical.values.minOf { it.top } - layout.physical.values.maxOf { it.bottom } >= 35f)
        assertTrue(layout.indices.all { (index, bounds) -> bounds.bottom <= layout.markers.getValue(index).top })
        assertTrue(layout.markers.values.all { it.bottom <= layout.logicalHeading.top })
        assertTrue(layout.nextRearLabel.bottom <= layout.height)
        // Representative visual pane after modal chrome and playback, not total device size.
        val scale = minOf(1f, 300f / layout.width, 150f / layout.height)
        assertTrue(cells.minOf { it.width } * scale >= 40f)
        assertTrue(15f * scale >= 12f)
        assertTrue(10f * scale >= 8f)
    }
    @Test fun geometryIsStableAndAdaptsToMeasuredText() {
        val normal = DequeSceneLayout.calculate(5)
        DequeScenario.entries.forEach { scenario ->
            assertTrue(DequeTrace.stepsFor(scenario).all { DequeSceneLayout.calculate(it.capacity) == normal })
        }
        val wide = DequeSceneLayout.calculate(5, valueWidth = 70f, valueHeight = 30f, labelWidth = 500f)
        assertTrue(wide.width >= 516f)
        assertTrue(wide.physicalHeading.right <= wide.width)
        assertTrue(wide.physical.getValue(0).width >= 86f)
        assertEquals(5, wide.logical.size)
    }
}
