package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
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
internal fun DequeSceneRenderer(scene: VisualizationScene, step: DequeStep, viewport: VisualizerCanvasState) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val value = measurer.measure("W", TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)).size
    val labels = listOf("PHYSICAL SLOTS · F = FRONT, R = REAR", "LOGICAL FRONT → REAR · SIZE ${step.capacity}/${step.capacity}", "Next rear: ${step.capacity - 1} (full, unavailable)", "Empty cursor: ${step.capacity - 1} · next rear: ${step.capacity - 1}", "OVERFLOW", "UNDERFLOW", "EMPTY ACCESS", "${step.capacity - 1}").map { measurer.measure(it, TextStyle(fontSize = 10.sp)).size }
    val marker = measurer.measure("F/R", TextStyle(fontSize = 9.sp)).size
    val layout = with(density) { DequeSceneLayout.calculate(step.capacity, maxOf(value.width, marker.width).toDp().value, value.height.toDp().value, labels.maxOf { it.width }.toDp().value, labels.maxOf { it.height }.toDp().value, marker.height.toDp().value) }
    VisualizerCanvasViewport(Modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewport) {
        Canvas(Modifier.size(layout.width.dp, layout.height.dp)) {
            fun text(s: String, x: Float, y: Float, color: Color = Color(0xFF9CA3AF), font: Int = 10) {
                drawText(measurer, s, topLeft = Offset(x.dp.toPx(), y.dp.toPx()), style = TextStyle(color = color, fontSize = font.sp))
            }
            fun centered(s: String, bounds: Rect2D, color: Color = Color(0xFF9CA3AF), font: Int = 10) {
                val measured = measurer.measure(s, TextStyle(color = color, fontSize = font.sp))
                drawText(measured, topLeft = Offset(bounds.left.dp.toPx() + (bounds.width.dp.toPx() - measured.size.width) / 2, bounds.top.dp.toPx() + (bounds.height.dp.toPx() - measured.size.height) / 2))
            }
            fun drawCell(bounds: Rect2D, entity: VisualEntity?, active: Boolean) {
                val p = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx())
                val sz = Size(bounds.width.dp.toPx(), bounds.height.dp.toPx())
                val accent = if (step.rejected) Color(0xFFEF4444) else if (active) Color(0xFFFA6E13) else Color(0xFF262634)
                drawRoundRect(if (active) Color(0xFF2A1C12) else if (entity == null) Color(0xFF13131C) else Color(0xFF13233A), p, sz, CornerRadius(8.dp.toPx()))
                drawRoundRect(accent, p, sz, CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                entity?.let {
                    val measured = measurer.measure(it.dataValue, TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                    drawText(measured, topLeft = Offset(p.x + (sz.width - measured.size.width) / 2, p.y + (sz.height - measured.size.height) / 2))
                }
            }
            text(step.rejection?.name?.replace('_', ' ') ?: "PHYSICAL SLOTS · F = FRONT, R = REAR", layout.physicalHeading.left, layout.physicalHeading.top, if (step.rejected) Color(0xFFEF4444) else Color(0xFF9CA3AF))
            val physical = scene.subScenes.first { it.subPaneId == "physical" }.entities.associateBy { it.slotKey.substringAfterLast(':').toInt() }
            layout.physical.forEach { (i, bounds) ->
                drawCell(bounds, physical[i], i == step.target)
                centered(i.toString(), layout.indices.getValue(i))
                val marker = when {
                    step.size > 0 && step.frontIndex == i && step.rearIndex == i -> "F/R"
                    step.size > 0 && step.frontIndex == i -> "F"
                    step.rearIndex == i -> "R"
                    else -> ""
                }
                if (marker.isNotEmpty()) centered(marker, layout.markers.getValue(i), if (marker.contains('F')) Color(0xFFFA6E13) else Color(0xFF38BDF8), 9)
            }
            val logical = scene.subScenes.first { it.subPaneId == "logical" }.entities.associateBy { it.slotKey.substringAfterLast(':').toInt() }
            text("LOGICAL FRONT → REAR · SIZE ${step.size}/${step.capacity}", layout.logicalHeading.left, layout.logicalHeading.top)
            layout.logical.forEach { (i, bounds) -> drawCell(bounds, logical[i], logical[i]?.visualState == EntityVisualState.ACTIVE) }
            text(if (step.size == 0) "Empty cursor: ${step.frontIndex} · next rear: ${step.nextRearIndex}" else "Next rear: ${step.nextRearIndex}" + if (step.size == step.capacity) " (full, unavailable)" else "", layout.nextRearLabel.left, layout.nextRearLabel.top)
        }
    }
}
