package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.unit.IntSize

private fun dequePhysicalHeading(step: DequeStep): String =
    step.rejection?.name?.replace('_', ' ') ?: "PHYSICAL SLOTS · F = FRONT, R = REAR"

private fun dequeLogicalHeading(step: DequeStep): String =
    "LOGICAL FRONT → REAR · SIZE ${step.size}/${step.capacity}"

private fun dequeNextRearLabel(step: DequeStep): String =
    if (step.size == 0) "Empty cursor: ${step.frontIndex} · next rear: ${step.nextRearIndex}"
    else "Next rear: ${step.nextRearIndex}" + if (step.size == step.capacity) " (full, unavailable)" else ""

@Composable
internal fun DequeSceneRenderer(scene: VisualizationScene, step: DequeStep, viewport: VisualizerCanvasState, sequence: List<VisualizationScene>, steps: List<DequeStep>) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val values = remember(steps) { steps.flatMap { it.slots.mapNotNull { item -> item?.value } }.distinct() }
    val valueSizes = remember(values, density.density, density.fontScale, measurer) {
        (values + "W").map { measurer.measure(it, TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)).size }
    }
    val layout = remember(steps, step.capacity, step.takeIf { steps.isEmpty() }, valueSizes, density.density, density.fontScale, measurer) {
        val candidates = steps.ifEmpty { listOf(step) }
        // Preserve every historical sizing sample. Actual scenario strings only
        // enlarge its bounds if the font measures them wider or taller.
        val historicalLabels = listOf(
            "PHYSICAL SLOTS · F = FRONT, R = REAR",
            "LOGICAL FRONT → REAR · SIZE ${step.capacity}/${step.capacity}",
            "Next rear: ${step.capacity - 1} (full, unavailable)",
            "Empty cursor: ${step.capacity - 1} · next rear: ${step.capacity - 1}",
            "OVERFLOW", "UNDERFLOW", "EMPTY ACCESS", "${step.capacity - 1}"
        )
        val labels = (historicalLabels + candidates.flatMap { listOf(dequePhysicalHeading(it), dequeLogicalHeading(it), dequeNextRearLabel(it)) } +
            (0 until step.capacity).map { it.toString() }).distinct()
            .map { measurer.measure(it, TextStyle(fontSize = 10.sp)).size }
        val markers = listOf("F/R", "F", "R").map { measurer.measure(it, TextStyle(fontSize = 9.sp)).size }
        with(density) { DequeSceneLayout.calculate(step.capacity, maxOf(valueSizes.maxOf { it.width }, markers.maxOf { it.width }).toDp().value, valueSizes.maxOf { it.height }.toDp().value, labels.maxOf { it.width }.toDp().value, labels.maxOf { it.height }.toDp().value, markers.maxOf { it.height }.toDp().value) }
    }
    val stableGeometry = remember(steps, sequence) {
        steps.isNotEmpty() && steps.size == sequence.size && steps.all { it.capacity == steps.first().capacity }
    }
    val sequenceBounds = if (stableGeometry && steps.getOrNull(scene.stepIndex) == step &&
        sequence.getOrNull(scene.stepIndex) == scene) with(density) {
        IntSize(layout.width.dp.roundToPx(), layout.height.dp.roundToPx())
    } else null
    val previousIndex = remember(sequence) { intArrayOf(scene.stepIndex) }
    val fromIndex = remember(sequence, scene.stepIndex) {
        val old = previousIndex[0]
        previousIndex[0] = scene.stepIndex
        old.takeIf { kotlin.math.abs(scene.stepIndex - it) == 1 }
    }
    val previous = fromIndex?.let { sequence.getOrNull(it) }
    val oldEntities = previous?.subScenes?.firstOrNull { it.subPaneId == "logical" }?.entities.orEmpty()
    val entities = scene.subScenes.first { it.subPaneId == "logical" }.entities
    val oldIds = oldEntities.map { it.elementId }.toSet()
    val newIds = entities.map { it.elementId }.toSet()
    val added = if (fromIndex == null) emptySet() else newIds - oldIds
    val removed = if (fromIndex == null) emptyList() else oldEntities.filter { it.elementId !in newIds }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val duration = playbackDelay(280L, speed).toInt()
    val delay = if (removed.isNotEmpty()) duration * 2 / 7 else 0
    val motionDuration = (duration * 5 / 7).coerceAtLeast(1)
    val progress = remember(sequence, scene.stepIndex) { Animatable(if (fromIndex == null) 1f else 0f) }
    LaunchedEffect(progress, speed) { if (fromIndex != null) progress.animateTo(1f, tween(durationMillis = duration, easing = LinearEasing)) }
    val animated = dequeLogicalTargets(scene, layout).map { (id, target) ->
        key(id) {
            val spec = if (fromIndex != null) tween<Float>(durationMillis = motionDuration, delayMillis = delay) else snap()
            val left by animateFloatAsState(target.left, spec)
            id to target.copy(left = left)
        }
    }.toMap()
    VisualizerCanvasViewport(Modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewport, sequenceBounds, sequence,
        requiresSequenceBounds = true) {
        Canvas(Modifier.size(layout.width.dp, layout.height.dp)) {
            fun text(s: String, x: Float, y: Float, color: Color = Color(0xFF9CA3AF), font: Int = 10) {
                drawText(measurer, s, topLeft = Offset(x.dp.toPx(), y.dp.toPx()), style = TextStyle(color = color, fontSize = font.sp))
            }
            fun centered(s: String, bounds: Rect2D, color: Color = Color(0xFF9CA3AF), font: Int = 10) {
                val measured = measurer.measure(s, TextStyle(color = color, fontSize = font.sp))
                drawText(measured, topLeft = Offset(bounds.left.dp.toPx() + (bounds.width.dp.toPx() - measured.size.width) / 2, bounds.top.dp.toPx() + (bounds.height.dp.toPx() - measured.size.height) / 2))
            }
            fun drawCell(bounds: Rect2D, entity: VisualEntity?, active: Boolean, showValue: Boolean = true) {
                val p = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx())
                val sz = Size(bounds.width.dp.toPx(), bounds.height.dp.toPx())
                val accent = if (step.rejected) Color(0xFFEF4444) else if (active) Color(0xFFFA6E13) else Color(0xFF262634)
                drawRoundRect(if (active) Color(0xFF2A1C12) else if (entity == null) Color(0xFF13131C) else Color(0xFF13233A), p, sz, CornerRadius(8.dp.toPx()))
                drawRoundRect(accent, p, sz, CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                entity?.takeIf { showValue }?.let {
                    val measured = measurer.measure(it.dataValue, TextStyle(color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                    drawText(measured, topLeft = Offset(p.x + (sz.width - measured.size.width) / 2, p.y + (sz.height - measured.size.height) / 2))
                }
            }
            text(dequePhysicalHeading(step), layout.physicalHeading.left, layout.physicalHeading.top, if (step.rejected) Color(0xFFEF4444) else Color(0xFF9CA3AF))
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
            text(dequeLogicalHeading(step), layout.logicalHeading.left, layout.logicalHeading.top)
            layout.logical.forEach { (i, bounds) -> drawCell(bounds, logical[i], logical[i]?.visualState == EntityVisualState.ACTIVE, showValue = false) }
            fun movingValue(entity: VisualEntity, bounds: Rect2D, alpha: Float) {
                val measured = measurer.measure(entity.dataValue, TextStyle(color = Color.White.copy(alpha = alpha), fontSize = 15.sp, fontWeight = FontWeight.Bold))
                drawText(measured, topLeft = Offset(bounds.left.dp.toPx() + (bounds.width.dp.toPx() - measured.size.width) / 2f, bounds.top.dp.toPx() + (bounds.height.dp.toPx() - measured.size.height) / 2f))
            }
            entities.forEach { entity ->
                val bounds = animated[entity.elementId] ?: return@forEach
                val alpha = if (entity.elementId in added) ((progress.value - 5f / 7f) * 3.5f).coerceIn(0f, 1f) else 1f
                movingValue(entity, bounds, alpha)
            }
            if (removed.isNotEmpty()) {
                val oldTargets = previous?.let { dequeLogicalTargets(it, layout) }.orEmpty()
                val alpha = (1f - progress.value * 3.5f).coerceIn(0f, 1f)
                removed.forEach { entity -> oldTargets[entity.elementId]?.let { movingValue(entity, it, alpha) } }
            }
            text(dequeNextRearLabel(step), layout.nextRearLabel.left, layout.nextRearLabel.top)
        }
    }
}
