package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SearchSortCell = Color(0xFF13131C)
private val SearchSortBorder = Color(0xFF262634)
private val SearchSortOrange = Color(0xFFFA6E13)
private val SearchSortBlue = Color(0xFF38BDF8)
private val SearchSortGreen = Color(0xFF10B981)
private val SearchSortRed = Color(0xFFEF4444)
private val SearchSortPrimary = Color.White
private val SearchSortSecondary = Color(0xFF9CA3AF)
private val SearchSortEliminated = Color(0xFF4B5563)

@Composable
internal fun SearchSortSceneRenderer(
    frame: SearchSortSceneFrame,
    sequence: List<SearchSortSceneFrame>,
    modifier: Modifier = Modifier,
    viewportKey: Any? = Unit,
    transitionEpoch: Int = 0,
    viewportState: VisualizerCanvasState = rememberVisualizerCanvasState(key = viewportKey)
) {
    val layout = remember(sequence) { SearchSortSceneLayout.calculate(sequence) }
    val state = viewportState
    val measurer = rememberTextMeasurer()
    val maxValue = remember(sequence) { sequence.flatMap { it.values }.maxOrNull()?.coerceAtLeast(1) ?: 1 }
    val entities = frame.scene.subScenes.singleOrNull()?.entities.orEmpty().filter { it.slotKey.startsWith("array_slot:") }.associateBy {
        it.slotKey.substringAfterLast(':').toInt()
    }
    val motionSteps = remember(sequence) { sortingMotionSteps(sequence) }
    val lastIndex = remember(sequence, transitionEpoch) { intArrayOf(frame.scene.stepIndex) }
    val fromIndex = remember(sequence, transitionEpoch, frame.scene.stepIndex) {
        val old = lastIndex[0]
        lastIndex[0] = frame.scene.stepIndex
        old.takeIf {
            if (frame.visualMode == SearchSortVisualMode.CELLS) {
                searchingAdjacentMotionStep(sequence.getOrNull(it), frame)
            } else sortingAdjacentMotionStep(it, frame.scene.stepIndex, motionSteps)
        }
    }
    val previous = fromIndex?.let { sequence.getOrNull(it) }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val progress = remember(sequence, transitionEpoch, frame.scene.stepIndex) { Animatable(if (previous == null) 1f else 0f) }
    LaunchedEffect(progress, speed) {
        if (previous != null) progress.animateTo(1f, tween(durationMillis = playbackDelay(280L, speed).toInt(), easing = LinearEasing))
    }

    val density = androidx.compose.ui.platform.LocalDensity.current
    val bounds = if (sequence.isNotEmpty() && sequence.getOrNull(frame.scene.stepIndex) == frame) with(density) {
        androidx.compose.ui.unit.IntSize(layout.requiredSceneWidth.dp.roundToPx(), layout.requiredSceneHeight.dp.roundToPx())
    } else null
    VisualizerCanvasViewport(modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, state,
        sequenceBounds = bounds, sequenceIdentity = sequence, requiresSequenceBounds = true) {
        Canvas(Modifier.size(layout.requiredSceneWidth.dp, layout.requiredSceneHeight.dp)) {
            fun text(
                value: String,
                bounds: Rect2D,
                color: Color,
                fontSize: Int,
                bold: Boolean = false
            ) {
                if (bounds.width <= 0f || bounds.height <= 0f) return
                val measured = measurer.measure(
                    text = value,
                    style = TextStyle(color = color, fontSize = fontSize.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
                    maxLines = 1,
                    softWrap = false,
                    constraints = Constraints(
                        maxWidth = bounds.width.dp.roundToPx().coerceAtLeast(1),
                        maxHeight = bounds.height.dp.roundToPx().coerceAtLeast(1)
                    )
                )
                drawText(
                    measured,
                    topLeft = Offset(
                        bounds.left.dp.toPx() + (bounds.width.dp.toPx() - measured.size.width) / 2f,
                        bounds.top.dp.toPx() + (bounds.height.dp.toPx() - measured.size.height) / 2f
                    )
                )
            }

            fun colors(index: Int): Triple<Color, Color, Color> {
                val stateAtIndex = entities[index]?.visualState ?: EntityVisualState.DEFAULT
                return when (stateAtIndex) {
                    EntityVisualState.TARGET -> Triple(Color(0xFF092317), SearchSortGreen, SearchSortGreen)
                    EntityVisualState.ACTIVE -> Triple(Color(0xFF2A1C12), SearchSortOrange, SearchSortOrange)
                    EntityVisualState.VISITED -> Triple(Color(0xFF161F1A), SearchSortGreen, SearchSortPrimary)
                    EntityVisualState.VIOLATION -> Triple(Color(0xFF0F0F14), Color(0xFF1E1E26), SearchSortEliminated)
                    EntityVisualState.DEFAULT -> Triple(SearchSortCell, SearchSortBorder, SearchSortPrimary)
                }
            }

            if (frame.visualMode == SearchSortVisualMode.CELLS) {
                frame.values.indices.forEach { index ->
                    val bounds = layout.cellBounds.getValue(index)
                    val (fill, border) = colors(index)
                    drawRoundRect(fill, Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx()), Size(bounds.width.dp.toPx(), bounds.height.dp.toPx()), CornerRadius(9.dp.toPx()))
                    drawRoundRect(border, Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx()), Size(bounds.width.dp.toPx(), bounds.height.dp.toPx()), CornerRadius(9.dp.toPx()), style = Stroke(if (index in frame.meta.highlightedIndices || index == frame.meta.foundIndex) 1.5.dp.toPx() else 1.dp.toPx()))
                }
                val fraction = progress.value
                // Keep the true destination colors/Steps; the traveling outline is not a new comparison.
                // Paint the outline before the labels so its vertical sides cannot obscure digits.
                if (previous != null && fraction < 1f) {
                    searchingFocusBounds(previous, frame, layout, fraction)?.let { focus ->
                        drawRoundRect(SearchSortOrange.copy(alpha = 0.8f), Offset(focus.left.dp.toPx(), focus.top.dp.toPx()),
                            Size(focus.width.dp.toPx(), focus.height.dp.toPx()), CornerRadius(9.dp.toPx()),
                            style = Stroke(1.5.dp.toPx()))
                    }
                }
                frame.values.indices.forEach { index ->
                    val bounds = layout.cellBounds.getValue(index)
                    text(frame.values[index].toString(), bounds, colors(index).third, 15, true)
                    text(index.toString(), layout.indexBounds.getValue(index), if (index in frame.meta.highlightedIndices) SearchSortOrange else SearchSortSecondary, 10, index in frame.meta.highlightedIndices)
                }
                searchingPointerPoses(previous, frame, layout, fraction).forEach { pointer ->
                    text(pointer.label, pointer.bounds, if ("M" in pointer.label) SearchSortOrange else SearchSortBlue, 10, true)
                }
            } else {
                frame.values.indices.forEach { index ->
                    text(index.toString(), layout.indexBounds.getValue(index), SearchSortSecondary, 9)

                    val markers = buildList {
                        if (index == frame.meta.minimumIndex) add("MIN")
                        if (index == frame.meta.candidateIndex) add("C")
                        if (index == frame.meta.comparisonTargetIndex && frame.meta.algorithm == SearchSortAlgorithm.INSERTION_SORT) add("CMP")
                        if (frame.heldInsertionKeyAt(index) != null) add("H")
                    }
                    if (markers.isNotEmpty()) {
                        text(markers.distinct().joinToString(" / "), SearchSortSceneLayout.markerBounds(frame, layout).getValue(index), SearchSortBlue, 8, true)
                    }
                }
                val poses = if (previous == null) sortingElementPoses(frame, layout, maxValue)
                    else sortingTransitionPoses(previous, frame, layout, maxValue, progress.value)
                poses.forEach { pose ->
                    val active = pose.entity.visualState == EntityVisualState.ACTIVE
                    val slot = pose.entity.slotKey.takeIf { it.startsWith("array_slot:") }?.substringAfterLast(':')?.toIntOrNull()
                    val sorted = slot != null && slot in frame.meta.sortedIndices
                    val color = if (sorted) SearchSortGreen else if (active || pose.held) SearchSortOrange else Color(0xFF262638)
                    val body = pose.body
                    drawRoundRect(color, Offset(body.left.dp.toPx(), body.top.dp.toPx()), Size(body.width.dp.toPx(), body.height.dp.toPx()), CornerRadius(5.dp.toPx()))
                    if (sorted || active || pose.held) {
                        val border = if (sorted) SearchSortGreen else SearchSortOrange
                        drawRoundRect(border, Offset(body.left.dp.toPx(), body.top.dp.toPx()), Size(body.width.dp.toPx(), body.height.dp.toPx()), CornerRadius(5.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                    }
                    text(if (pose.held) "K ${pose.value}" else pose.value.toString(), pose.label,
                        if (sorted || active || pose.held) SearchSortPrimary else SearchSortSecondary, if (pose.held) 9 else 12, true)
                }
            }
        }
    }
}

internal data class ComparisonCanvasRow(val name: String, val strategy: String, val complexity: String, val positive: Boolean = false)
internal object ComparisonCanvasLayout {
    const val WIDTH_DP = 560f
    const val HEADER_HEIGHT_DP = 34f
    const val ROW_HEIGHT_DP = 94f
    fun rowBounds(index: Int) = Rect2D(8f, HEADER_HEIGHT_DP + index * ROW_HEIGHT_DP, WIDTH_DP - 16f, ROW_HEIGHT_DP - 8f)
    fun strategyBounds(index: Int) = Rect2D(20f, HEADER_HEIGHT_DP + index * ROW_HEIGHT_DP + 28f, WIDTH_DP - 40f, 24f)
    fun complexityBounds(index: Int) = Rect2D(20f, HEADER_HEIGHT_DP + index * ROW_HEIGHT_DP + 54f, WIDTH_DP - 40f, 22f)
    fun sceneHeight(rowCount: Int) = HEADER_HEIGHT_DP + rowCount * ROW_HEIGHT_DP + 12f
}

@Composable
internal fun ComparisonCanvas(
    title: String,
    rows: List<ComparisonCanvasRow>,
    modifier: Modifier = Modifier,
    badge: String? = null
) {
    val measurer = rememberTextMeasurer()
    val viewportState = rememberVisualizerCanvasState(key = title)
    val width = ComparisonCanvasLayout.WIDTH_DP
    val rowHeight = ComparisonCanvasLayout.ROW_HEIGHT_DP
    val headerHeight = ComparisonCanvasLayout.HEADER_HEIGHT_DP
    val height = ComparisonCanvasLayout.sceneHeight(rows.size)
    VisualizerCanvasViewport(modifier.fillMaxWidth().height(height.dp), VisualizerCanvasMode.HYBRID, viewportState) {
      Canvas(Modifier.size(width.dp, height.dp)) {
        fun drawLabel(value: String, x: Float, y: Float, maxWidth: Float, color: Color, size: Int, bold: Boolean = false) {
            val measured = measurer.measure(
                value,
                TextStyle(color = color, fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal),
            maxLines = Int.MAX_VALUE,
            softWrap = true,
                constraints = Constraints(maxWidth = maxWidth.dp.roundToPx().coerceAtLeast(1))
            )
            drawText(measured, topLeft = Offset(x.dp.toPx(), y.dp.toPx()))
        }
        drawLabel(title, 12f, 10f, 330f, SearchSortOrange, 10, true)
        badge?.let { drawLabel(it, 400f, 10f, 148f, SearchSortBlue, 10, true) }
        rows.forEachIndexed { index, row ->
            val rowBounds = ComparisonCanvasLayout.rowBounds(index)
            val top = rowBounds.top
            drawRoundRect(SearchSortCell, Offset(rowBounds.left.dp.toPx(), rowBounds.top.dp.toPx()), Size(rowBounds.width.dp.toPx(), rowBounds.height.dp.toPx()), CornerRadius(9.dp.toPx()))
            drawLabel(row.name, 20f, top + 8f, 190f, SearchSortPrimary, 13, true)
            drawLabel(row.strategy, 20f, top + 28f, 520f, SearchSortSecondary, 10)
            drawLabel(row.complexity, 20f, top + 54f, 520f, if (row.positive) SearchSortGreen else SearchSortOrange, 10, true)
        }
      }
    }
}
