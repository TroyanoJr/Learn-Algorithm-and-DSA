package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun CircularLinkedListSceneRenderer(scene: VisualizationScene, slots: List<String>, modifier: Modifier = Modifier, viewportState: VisualizerCanvasState = rememberVisualizerCanvasState(), sequence: List<VisualizationScene> = listOf(scene), index: Int = 0) {
    val measurer = rememberTextMeasurer()
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val sub = scene.subScenes.single()
    val layout = CircularLinkedListSceneLayout.calculate(scene, slots)
    val canvasSize = linkedVariantCanvasSize(layout.width, layout.height, textScale)
    val keys = remember(sequence, index, scene) { linkedReferenceMotionKeys(sequence.getOrNull(index - 1), scene, variant = true) }
    val rewires = remember(sequence, index, scene) { linkedRewireKeys(sequence.getOrNull(index - 1), scene, variant = true) }
    val motion = rememberB2MotionProgress(sequence, index, keys.any { it in layout.routes })
    val density = LocalDensity.current
    val bounds = if (sequence.isNotEmpty() && sequence.getOrNull(index) == scene) with(density) {
        androidx.compose.ui.unit.IntSize(canvasSize.first.dp.roundToPx(), canvasSize.second.dp.roundToPx())
    } else null
    VisualizerCanvasViewport(modifier = modifier.fillMaxSize(), mode = VisualizerCanvasMode.HYBRID, state = viewportState,
        sequenceBounds = bounds, sequenceIdentity = sequence, requiresSequenceBounds = true) {
        Canvas(Modifier.size(canvasSize.first.dp, canvasSize.second.dp)) {
          scale(textScale, textScale, pivot = Offset.Zero) {
            fun point(p: Point2D) = Offset(p.x.dp.toPx(), p.y.dp.toPx())
            fun text(value: String, x: Float, y: Float, size: Int, color: Color, bold: Boolean = false) {
                val measured = measurer.measure(value, style = TextStyle(color = color, fontSize = (size / textScale).sp,
                    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
                drawText(measured, topLeft = Offset(x.dp.toPx() - measured.size.width / 2f, y.dp.toPx()))
            }
            val orange = Color(0xFFFA6E13)
            val blue = Color(0xFF38BDF8)
            sub.connections.forEach { connection ->
                val fullRoute = layout.routes[connection.connectionKey] ?: return@forEach
                val growing = connection.connectionKey in rewires && motion.value < 1f
                val route = if (growing) b2RoutePrefix(fullRoute, motion.value) else fullRoute
                if (route.size < 2) return@forEach
                val color = if (connection.visualState == ConnectionVisualState.HIGHLIGHTED) orange else if (connection.label == "NEXT") blue else orange
                val stroke = if (connection.visualState == ConnectionVisualState.HIGHLIGHTED) 3.dp.toPx() else 1.8.dp.toPx()
                route.zipWithNext().forEach { (a, b) -> drawLine(color, point(a), point(b), stroke) }
                val end = point(route.last())
                val before = point(route[route.lastIndex - 1])
                val angle = atan2(end.y - before.y, end.x - before.x)
                val len = if (growing) minOf(8.dp.toPx(), (end - before).getDistance()) else 8.dp.toPx()
                val arrow = Path().apply {
                    moveTo(end.x, end.y)
                    lineTo(end.x - len * cos(angle - 0.5f), end.y - len * sin(angle - 0.5f))
                    lineTo(end.x - len * cos(angle + 0.5f), end.y - len * sin(angle + 0.5f))
                    close()
                }
                drawPath(arrow, color)
                if (connection.connectionKey in keys) drawB2ReferenceMarker(fullRoute, motion.value, orange)
            }
            sub.entities.filterNot { it.elementId.startsWith("null:") }.forEach { entity ->
                val rect = layout.bounds[entity.elementId] ?: return@forEach
                val pos = Offset(rect.left.dp.toPx(), rect.top.dp.toPx())
                val size = Size(rect.width.dp.toPx(), rect.height.dp.toPx())
                val pointerChanged = sub.connections.any { it.fromVisualKey == entity.visualKey && it.visualState == ConnectionVisualState.HIGHLIGHTED }
                val accent = when { entity.visualState == EntityVisualState.ACTIVE || entity.elementId == "head" || entity.elementId == "tail" -> orange; entity.visualState == EntityVisualState.VISITED -> Color(0xFF10B981); else -> Color(0xFF262634) }
                val fill = when { (entity.elementId == "head" || entity.elementId == "tail") && pointerChanged -> Color(0xFF5A2B0C); entity.visualState == EntityVisualState.ACTIVE -> Color(0xFF2A1C12); entity.visualState == EntityVisualState.VISITED -> Color(0xFF161F1A); else -> Color(0xFF181820) }
                drawRoundRect(fill, pos, size, CornerRadius(8.dp.toPx()))
                drawRoundRect(accent, pos, size, CornerRadius(8.dp.toPx()), style = Stroke(1.3.dp.toPx()))
                if (entity.elementId == "head" || entity.elementId == "tail") {
                    val nullReference = sub.connections.single { it.fromVisualKey == entity.visualKey }.toVisualKey.contains(":null:")
                    text(if (nullReference) "${entity.dataValue}: ∅" else entity.dataValue, rect.center.x, rect.top + 3f, 10, orange, true)
                } else {
                    drawLine(accent, Offset((rect.right - 28f).dp.toPx(), rect.top.dp.toPx()), Offset((rect.right - 28f).dp.toPx(), rect.bottom.dp.toPx()), 1.dp.toPx())
                    text("DATA", rect.left + 28f, rect.top + 2f, 8, Color.LightGray, true)
                    text("NEXT", rect.right - 14f, rect.top + 2f, 8, blue, true)
                    text(entity.dataValue, rect.left + 28f, rect.top + 16f, 13, Color.White, true)
                    val next = sub.connections.single { it.connectionKey == "pointer:${entity.elementId}:NEXT" }
                    text(if (next.toVisualKey.contains(":null:")) "∅" else "•", rect.right - 14f, rect.top + 17f, 11,
                        if (next.visualState == ConnectionVisualState.HIGHLIGHTED) orange else blue, true)
                    val badge = if (entity.badgeLabel == null) entity.elementId else "${entity.elementId} · ${entity.badgeLabel}"
                    val badgeRect = layout.badgeBounds.getValue(entity.elementId)
                    text(badge, badgeRect.center.x, badgeRect.top, 9, when (entity.badgeLabel) { null -> Color.LightGray; "Detached" -> Color(0xFFEF4444); else -> orange })
                }
            }
          }
        }
    }
}
