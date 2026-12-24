package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MultidimensionalArraySceneRenderer(frame: MatrixSceneFrame, viewportState: VisualizerCanvasState,
    sequence: List<MatrixSceneFrame> = listOf(frame), index: Int = 0) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val layout = rememberMultidimensionalArraySceneLayout()
    val addressMotion = remember(sequence, index, frame, layout) {
        matrixAddressMotion(sequence.getOrNull(index - 1)?.step, frame.step, layout)
    }
    val motion = rememberB2MotionProgress(sequence, index, addressMotion != null)
    val bounds = if (sequence.isNotEmpty() && sequence.getOrNull(index) == frame) with(density) {
        androidx.compose.ui.unit.IntSize(layout.width.dp.roundToPx(), layout.height.dp.roundToPx())
    } else null
    VisualizerCanvasViewport(Modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewportState,
        bounds, sequence, requiresSequenceBounds = true) {
            MultidimensionalArrayCanvas(layout, frame, measurer, addressMotion, motion)
    }
}

@Composable
internal fun rememberMultidimensionalArraySceneLayout(): MatrixLayout {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measured = measurer.measure("65", TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)).size
    val labelWidth = measurer.measure("COLUMN-MAJOR STORAGE", TextStyle(fontSize = 11.sp)).size.width
    val indexSize = measurer.measure("5", TextStyle(fontSize = 11.sp)).size
    val contextSizes = listOf("Select a cell", "A[1][2] = 65", "2 × 2 + 1 = 5", "60 → 65").map { measurer.measure(it, TextStyle(fontSize = 10.sp)).size }
    return with(density) { MultidimensionalArraySceneLayout.calculate(measured.width.toDp().value, measured.height.toDp().value, labelWidth.toDp().value, indexSize.width.toDp().value, indexSize.height.toDp().value, contextSizes.maxOf { it.width }.toDp().value, contextSizes.maxOf { it.height }.toDp().value) }
}

@Composable
private fun MultidimensionalArrayCanvas(layout: MatrixLayout, frame: MatrixSceneFrame,
    measurer: androidx.compose.ui.text.TextMeasurer, addressMotion: MatrixAddressMotion?,
    motion: androidx.compose.animation.core.Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
        Canvas(Modifier.size(layout.width.dp, layout.height.dp)) {
            fun label(text: String, x: Float, y: Float, color: Color = Color(0xFF9CA3AF), size: Int = 11) {
                drawText(measurer, text, topLeft = Offset(x.dp.toPx(), y.dp.toPx()), style = TextStyle(color = color, fontSize = size.sp))
            }
            fun centered(text: String, bounds: Rect2D, color: Color = Color(0xFF9CA3AF)) {
                val measuredText = measurer.measure(text, TextStyle(color = color, fontSize = 11.sp))
                drawText(measuredText, topLeft = Offset(bounds.left.dp.toPx() + (bounds.width.dp.toPx() - measuredText.size.width) / 2, bounds.top.dp.toPx() + (bounds.height.dp.toPx() - measuredText.size.height) / 2))
            }
            fun cell(bounds: Rect2D, entity: VisualEntity) {
                val active = entity.visualState == EntityVisualState.ACTIVE
                val visited = entity.visualState == EntityVisualState.VISITED
                val accent = if (active) Color(0xFFFA6E13) else if (visited) Color(0xFF10B981) else Color(0xFF262634)
                val origin = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx())
                val dimensions = Size(bounds.width.dp.toPx(), bounds.height.dp.toPx())
                drawRoundRect(if (active) Color(0xFF2A1C12) else Color(0xFF13131C), origin, dimensions, CornerRadius(8.dp.toPx()))
                drawRoundRect(accent, origin, dimensions, CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                val text = measurer.measure(entity.dataValue, TextStyle(color = if (active) accent else Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                drawText(text, topLeft = Offset(origin.x + (dimensions.width - text.size.width) / 2, origin.y + (dimensions.height - text.size.height) / 2))
            }
            val matrixEntities = frame.scene.subScenes.first { it.subPaneId == "matrix" }.entities
            layout.matrix.forEach { (position, bounds) ->
                val entity = matrixEntities.first { it.slotKey == "matrix:${position.row}:${position.column}" }
                cell(bounds, entity)
                if (position.row == 0) centered(position.column.toString(), layout.columns.getValue(position.column), Color(0xFF38BDF8))
                if (position.column == 0) centered(position.row.toString(), layout.rows.getValue(position.row))
            }
            val current = frame.step.active ?: frame.step.visited.lastOrNull()
            val context = layout.contextLines
            if (current != null) {
                val offset = frame.step.offset(current)
                label("A[${current.row}][${current.column}] = ${frame.step.values[current.row][current.column]}", context[0].left, context[0].top, Color.White, 10)
                val formula = if (frame.step.columnMajorStorage) "${current.column} × ${frame.step.rows} + ${current.row}" else "${current.row} × ${frame.step.columns} + ${current.column}"
                label("$formula = $offset", context[1].left, context[1].top, Color(0xFF38BDF8), 10)
                if (frame.step.completed && frame.step.values[1][2] == 65) label("60 → 65", context[2].left, context[2].top, Color(0xFF10B981), 10)
            } else label("Select a cell", context[0].left, context[0].top, size = 10)
            val storageEntities = frame.scene.subScenes.first { it.subPaneId == "storage" }.entities
            label(if (frame.step.columnMajorStorage) "COLUMN-MAJOR STORAGE" else "ROW-MAJOR STORAGE", layout.storageHeading.left, layout.storageHeading.top)
            layout.storage.forEach { (index, bounds) ->
                cell(bounds, storageEntities.first { it.slotKey == "storage:$index" })
                centered(index.toString(), layout.offsets.getValue(index))
            }
            // Synchronized address cursors: these are two views of one cell,
            // not two values being copied between memory blocks.
            addressMotion?.let { address ->
                val color = if (address.write) Color(0xFF10B981) else Color(0xFFFA6E13)
                drawB2ReferenceMarker(address.coordinateRoute, motion.value, color, 1.8f)
                drawB2ReferenceMarker(address.storageRoute, motion.value, color, 1.8f)
            }
        }
}
