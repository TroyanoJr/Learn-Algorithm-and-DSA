package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

class MultidimensionalArraySceneLayoutTest {
    @Test fun contextAndIndicesHaveClearMeasuredBounds() {
        val layout = MultidimensionalArraySceneLayout.calculate(indexWidth = 9f, indexHeight = 14f, contextWidth = 98f, contextHeight = 13f)
        val matrixRight = layout.matrix.values.maxOf { it.right }
        assertTrue(layout.contextLines.all { it.left > matrixRight && it.right <= layout.width && it.bottom < layout.storageHeading.top })
        assertTrue(layout.contextLines.zipWithNext().all { (a, b) -> a.bottom <= b.top })
        layout.columns.forEach { (column, label) -> assertEquals(layout.matrix.getValue(MatrixCell(0, column)).left + layout.matrix.getValue(MatrixCell(0, column)).width / 2, label.left + label.width / 2) }
        layout.offsets.forEach { (index, label) -> assertEquals(layout.storage.getValue(index).left + layout.storage.getValue(index).width / 2, label.left + label.width / 2) }
        val large = MultidimensionalArraySceneLayout.calculate(indexWidth = 20f, indexHeight = 24f, contextWidth = 145f, contextHeight = 24f)
        assertTrue(large.contextLines.all { it.right <= large.width && it.bottom <= large.storageHeading.top })
    }
    @Test fun cellsFitAndRemainReadable() {
        val layout = MultidimensionalArraySceneLayout.calculate()
        val cells = layout.matrix.values + layout.storage.values
        assertTrue(cells.all { it.left >= 0 && it.top >= 0 && it.left + it.width <= layout.width && it.top + it.height <= layout.height })
        val matrix = layout.matrix.values.toList()
        val storage = layout.storage.values.toList()
        assertTrue(matrix.maxOf { it.bottom } < storage.minOf { it.top } - 19f)
        assertTrue(storage.zipWithNext().all { (a, b) -> a.right < b.left })
        assertTrue(layout.offsets.values.all { it.bottom <= layout.height })
        assertTrue(layout.columns.values.all { it.bottom <= layout.matrix.values.minOf { cell -> cell.top } })
        // Viewport sizes, not device sizes: header, selector and playback have already consumed height.
        for (viewport in listOf(300f to 150f, 380f to 180f)) {
            val scale = minOf(1f, viewport.first / layout.width, viewport.second / layout.height)
            assertTrue(cells.minOf { it.width } * scale >= 34f)
            assertTrue(15f * scale >= 12f)
            assertTrue(11f * scale >= 9f)
        }
    }
    @Test fun geometryIsStableAndAdaptsToMeasuredText() {
        val normal = MultidimensionalArraySceneLayout.calculate()
        MatrixScenario.entries.forEach { scenario ->
            assertTrue(MultidimensionalArrayTrace.steps(scenario).all { MultidimensionalArraySceneLayout.calculate() == normal })
        }
        val wide = MultidimensionalArraySceneLayout.calculate(valueWidth = 70f, valueHeight = 30f, labelWidth = 600f)
        assertTrue(wide.width >= 616f)
        assertTrue(wide.storageHeading.right <= wide.width)
        assertTrue(wide.matrix.getValue(MatrixCell(0, 0)).width >= 86f)
        assertEquals(6, wide.storage.size)
    }
}
