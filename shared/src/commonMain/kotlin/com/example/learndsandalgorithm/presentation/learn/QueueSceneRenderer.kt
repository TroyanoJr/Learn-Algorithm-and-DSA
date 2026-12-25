package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.IntSize
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val QueueCanvasBg = Color(0xFF13131C)
private val QueueCanvasBorder = Color(0xFF262634)
private val QueueCanvasOrange = Color(0xFFFA6E13)
private val QueueCanvasBlue = Color(0xFF38BDF8)
private val QueueCanvasGreen = Color(0xFF10B981)
private val QueueCanvasRed = Color(0xFFEF4444)
private val QueueCanvasText = Color.White
private val QueueCanvasSecondary = Color(0xFF9CA3AF)

private data class QueueSceneMeasurement(
    val layout: QueueSceneLayoutResult,
    val linkedValueHeight: Float,
    val linkedNextHeight: Float
)

@Composable
internal fun QueueSceneRenderer(
    scene: VisualizationScene,
    step: QueueTraceStep,
    sequence: List<QueueTraceStep>,
    modifier: Modifier = Modifier,
    viewportState: VisualizerCanvasState = rememberVisualizerCanvasState(key = step.representation),
    animateCircularReferences: Boolean = false
) {
    val measurer = rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val values = remember(sequence) { sequence.flatMap { it.values }.distinct() }
    val showLinked = step.representation == QueueRepresentation.ARRAY_AND_LINKED
    // Text and geometry depend on the scenario and font configuration, not the
    // playback frame. Avoid measuring every value and heading on each step.
    val measurement = remember(sequence, values, step.capacity, step.size.takeIf { sequence.isEmpty() },
        showLinked, density.density, density.fontScale, measurer) {
    val maxValueWidth = with(density) {
        maxOf(
            values.maxOfOrNull { value -> measurer.measure(value, TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)).size.width.toDp().value } ?: 28f,
            listOf("CURSOR/NEXT", "FRONT/NEXT", "NEXT REAR", "FRONT").maxOf {
                measurer.measure(it, TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold)).size.width.toDp().value
            }
        )
    }
    val frontLabelWidth = with(density) {
        measurer.measure("FRONT / REAR = null", TextStyle(fontSize = 10.sp)).size.width.toDp().value + 8f
    }
    val terminalLabelWidth = with(density) {
        measurer.measure("null (after REAR)", TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold)).size.width.toDp().value + 8f
    }
    val frontTextHeight = with(density) {
        measurer.measure("FRONT / REAR = null", TextStyle(fontSize = 10.sp)).size.height.toDp().value
    }
    val pointerTextHeight = with(density) {
        measurer.measure("CURSOR/NEXT", TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold)).size.height.toDp().value
    }
    val valueTextHeight = with(density) {
        values.maxOfOrNull { measurer.measure(it, TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold)).size.height.toDp().value } ?: 24f
    }
    val indexTextHeight = with(density) {
        measurer.measure("99", TextStyle(fontSize = 9.sp)).size.height.toDp().value
    }
    val linkedValueHeight = with(density) {
        values.maxOfOrNull { measurer.measure(it, TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold)).size.height.toDp().value } ?: 14f
    }
    val linkedNextHeight = with(density) {
        measurer.measure("NEXT •", TextStyle(fontSize = 7.sp, fontWeight = FontWeight.Bold)).size.height.toDp().value
    }
    val maxItems = sequence.maxOfOrNull { it.values.size } ?: step.size
    val layoutArgs = QueueSceneLayoutArgs(
        capacity = step.capacity,
        maxItems = maxItems,
        showLinked = showLinked,
        maxValueWidthDp = maxValueWidth,
        frontLabelWidthDp = frontLabelWidth,
        frontTextHeightDp = frontTextHeight,
        terminalLabelWidthDp = terminalLabelWidth,
        pointerTextHeightDp = pointerTextHeight,
        valueTextHeightDp = valueTextHeight,
        indexTextHeightDp = indexTextHeight,
        linkedValueHeightDp = linkedValueHeight,
        linkedNextHeightDp = linkedNextHeight
    )
    val preliminaryLayout = QueueSceneLayout.calculate(layoutArgs)
    val headingMaxWidthPx = with(density) { (preliminaryLayout.requiredSceneWidth - 24f).dp.roundToPx().coerceAtLeast(1) }
    val linkedHeadingHeight = with(density) {
        sequence.maxOfOrNull { candidate ->
            val title = "LINKED NODES · FRONT = ${candidate.values.firstOrNull() ?: "null"} · REAR = ${candidate.values.lastOrNull() ?: "null"}"
            measurer.measure(
                title,
                TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                constraints = Constraints(maxWidth = headingMaxWidthPx)
            ).size.height.toDp().value
        } ?: 14f
    }
    QueueSceneMeasurement(
        QueueSceneLayout.calculate(layoutArgs.copy(linkedHeadingHeightDp = linkedHeadingHeight)),
        linkedValueHeight, linkedNextHeight
    )
    }
    val layout = remember(measurement, animateCircularReferences) {
        if (animateCircularReferences && !showLinked) queueCircularReferenceLayout(measurement.layout) else measurement.layout
    }
    val linkedValueHeight = measurement.linkedValueHeight
    val linkedNextHeight = measurement.linkedNextHeight
    val previousIndex = remember(sequence) { intArrayOf(scene.stepIndex) }
    val fromIndex = remember(sequence, scene.stepIndex) {
        val old = previousIndex[0]
        previousIndex[0] = scene.stepIndex
        old.takeIf { kotlin.math.abs(scene.stepIndex - it) == 1 }
    }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val progress = remember(sequence, scene.stepIndex) { Animatable(if (fromIndex == null) 1f else 0f) }
    LaunchedEffect(progress, speed) {
        if (fromIndex != null) progress.animateTo(1f, tween(durationMillis = playbackDelay(280L, speed).toInt(), easing = LinearEasing))
    }
    val previousStep = fromIndex?.let { sequence.getOrNull(it) }
    val referenceProgress = if (animateCircularReferences) rememberB2MotionProgress(sequence, scene.stepIndex, true, 500L) else null
    val animatedLinkedBounds = queueLinkedTargets(scene, layout).map { (id, target) ->
        key(id) {
            val spec = if (fromIndex != null) tween<Float>(durationMillis = playbackDelay(280L, speed).toInt()) else snap()
            val left by animateFloatAsState(target.left, spec)
            id to target.copy(left = left)
        }
    }.toMap()
    val stableGeometry = remember(sequence) {
        sequence.isNotEmpty() && sequence.all { it.capacity == sequence.first().capacity && it.representation == sequence.first().representation }
    }
    val sequenceBounds = if (stableGeometry && sequence.getOrNull(scene.stepIndex) == step) with(density) {
        IntSize(layout.requiredSceneWidth.dp.roundToPx(), layout.requiredSceneHeight.dp.roundToPx())
    } else null
    VisualizerCanvasViewport(modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewportState, sequenceBounds, sequence,
        requiresSequenceBounds = true) {
        Canvas(Modifier.size(layout.requiredSceneWidth.dp, layout.requiredSceneHeight.dp)) {
            fun drawTextIn(text: String, bounds: Rect2D, color: Color, fontSize: Int, bold: Boolean = false, alpha: Float = 1f) {
                val result = measurer.measure(
                    text,
                    TextStyle(color = color.copy(alpha = color.alpha * alpha), fontSize = fontSize.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
                    constraints = Constraints(maxWidth = bounds.width.dp.roundToPx().coerceAtLeast(1))
                )
                drawText(textLayoutResult = result, topLeft = Offset(
                    bounds.left.dp.toPx() + (bounds.width.dp.toPx() - result.size.width) / 2f,
                    bounds.top.dp.toPx() + (bounds.height.dp.toPx() - result.size.height) / 2f
                ))
            }
            fun arrow(from: Offset, to: Offset, color: Color = QueueCanvasBlue) {
                drawLine(color, from, to, 1.7.dp.toPx(), cap = StrokeCap.Round)
                val angle = atan2(to.y - from.y, to.x - from.x)
                val length = 7.dp.toPx()
                val spread = 0.48f
                val p1 = Offset(to.x - length * cos(angle - spread), to.y - length * sin(angle - spread))
                val p2 = Offset(to.x - length * cos(angle + spread), to.y - length * sin(angle + spread))
                drawPath(Path().apply { moveTo(to.x, to.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close() }, color)
            }
            fun cell(bounds: Rect2D, fill: Color, border: Color, radius: Float = 8f) {
                drawRoundRect(fill, Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx()), Size(bounds.width.dp.toPx(), bounds.height.dp.toPx()), CornerRadius(radius.dp.toPx()))
                drawRoundRect(border, Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx()), Size(bounds.width.dp.toPx(), bounds.height.dp.toPx()), CornerRadius(radius.dp.toPx()), style = Stroke(1.2.dp.toPx()))
            }

            val arrayPane = scene.subScenes.firstOrNull { it.subPaneId == "queue_array" }
            val occupiedBySlot = arrayPane?.entities.orEmpty().associateBy { it.slotKey.substringAfterLast(':').toIntOrNull() }
            for (index in 0 until step.capacity) {
                val bounds = layout.arraySlotBounds.getValue(index)
                val value = step.slots.getOrNull(index)
                val isHighlighted = step.highlightedSlot == index
                val isOccupied = value != null
                cell(bounds,
                    when { isHighlighted -> Color(0xFF2A1C12); isOccupied -> Color(0xFF13233A); else -> QueueCanvasBg },
                    if (isHighlighted) QueueCanvasOrange else QueueCanvasBorder,
                    9f)
                val marker = queueSlotMarker(step, index)
                if (layout.circularReferenceHeight == 0f && marker.isNotEmpty()) drawTextIn(marker, layout.frontRearLabelBounds.getValue(index), if (step.frontIndex == index) QueueCanvasOrange else QueueCanvasBlue, 8, true)
                val valueBounds = layout.arrayValueBounds.getValue(index)
                val oldValue = previousStep?.slots?.getOrNull(index) ?: if (previousStep == null) value else null
                val valueColor = if (isHighlighted) QueueCanvasOrange else QueueCanvasText
                queueSlotGlyphs(oldValue, value, progress.value).forEach { glyph ->
                    drawTextIn(glyph.text, valueBounds.copy(top = valueBounds.top + glyph.verticalOffset), valueColor, 16, true, glyph.alpha)
                }
                drawTextIn(index.toString(), layout.arrayIndexBounds.getValue(index), QueueCanvasSecondary, 9)
                val item = occupiedBySlot[index]
                if (item != null && item.dataValue != value) error("Queue scene item does not match slot $index")
            }

            if (layout.circularReferenceHeight > 0f) {
                fun reference(rear: Boolean, label: String, color: Color) {
                    val target = if (rear) step.nextRearIndex else step.frontIndex
                    val from = previousStep?.let { if (rear) it.nextRearIndex else it.frontIndex } ?: target
                    val fraction = referenceProgress?.value ?: 1f
                    val pose = queueReferencePose(layout, from, target, rear, fraction) ?: return
                    if (from != target && kotlin.math.abs(from - target) == step.capacity - 1 && fraction < 1f) {
                        val path = Path()
                        (0..20).forEach { i ->
                            val p = queueReferencePose(layout, from, target, rear, i / 20f) ?: return@forEach
                            val x = p.center.x.dp.toPx(); val y = (p.top - 1f).dp.toPx()
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, color.copy(alpha = .55f), style = Stroke(1.dp.toPx()))
                    }
                    drawTextIn(label, pose, color, 8, true)
                    drawCircle(color, 2.dp.toPx(), Offset(pose.center.x.dp.toPx(), (pose.top - 1f).dp.toPx()))
                }
                reference(false, if (step.size == 0) "CURSOR" else "FRONT", QueueCanvasOrange)
                reference(true, "NEXT REAR", QueueCanvasBlue)
            }
            if (showLinked) {
                val logical = scene.subScenes.firstOrNull { it.subPaneId == "queue_linked" }
                val entities = logical?.entities.orEmpty().sortedBy { it.slotKey.substringAfterLast(':').toIntOrNull() ?: 0 }
                drawTextIn("LINKED NODES · FRONT = ${step.values.firstOrNull() ?: "null"} · REAR = ${step.values.lastOrNull() ?: "null"}", layout.linkedHeadingBounds, QueueCanvasBlue, 9, true)
                if (entities.isEmpty()) {
                    drawTextIn("FRONT / REAR = null", layout.linkedFrontBounds, QueueCanvasSecondary, 10)
                } else {
                    drawTextIn("FRONT →", layout.linkedFrontBounds, QueueCanvasOrange, 9, true)
                    entities.forEachIndexed { index, entity ->
                        val bounds = animatedLinkedBounds[entity.elementId] ?: return@forEachIndexed
                        val active = entity.visualState == EntityVisualState.ACTIVE
                        cell(bounds, if (active) Color(0xFF2A1C12) else Color(0xFF13233A), if (active) QueueCanvasOrange else QueueCanvasBorder, 7f)
                        drawTextIn(entity.dataValue, Rect2D(bounds.left + 2f, bounds.top + 2f, bounds.width - 4f, linkedValueHeight + 2f), QueueCanvasText, 9, true)
                        drawTextIn("NEXT •", Rect2D(bounds.left + 2f, bounds.top + linkedValueHeight + 4f, bounds.width - 4f, linkedNextHeight + 2f), QueueCanvasBlue, 7, true)
                        val nextEntity = entities.getOrNull(index + 1)
                        val next = nextEntity?.let { animatedLinkedBounds[it.elementId] }
                        val endpoint = next?.left?.dp?.toPx() ?: layout.linkedNullBounds.left.dp.toPx()
                        val connection = logical?.connections?.firstOrNull { it.fromVisualKey == entity.visualKey && it.toVisualKey == nextEntity?.visualKey }
                        val color = if (connection?.visualState == ConnectionVisualState.HIGHLIGHTED) QueueCanvasOrange else QueueCanvasBlue
                        arrow(Offset(bounds.right.dp.toPx(), bounds.center.y.dp.toPx()), Offset(endpoint, bounds.center.y.dp.toPx()), color)
                    }
                    drawTextIn("null (after REAR)", layout.linkedNullBounds, QueueCanvasBlue, 8, true)
                }
            }
        }
    }
}
