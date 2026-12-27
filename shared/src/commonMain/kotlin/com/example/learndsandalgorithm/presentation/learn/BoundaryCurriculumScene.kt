package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal fun boundarySearchScenes(values: List<Int>, target: Int, steps: List<BoundaryStep>): List<SearchSortSceneFrame> =
    steps.mapIndexed { i, step ->
        val meta = SearchSortStepMeta(algorithm = SearchSortAlgorithm.BINARY_SEARCH, target = target,
            midIndex = step.midpoint, highlightedIndices = step.midpoint?.let(::setOf).orEmpty(),
            eliminatedIndices = values.indices.filterNot { it >= step.low && it < step.high }.toSet(),
            explanation = "[${step.low}, ${step.high})", statusText = "BOUNDARY", isTerminal = step.result != null)
        val cells = values.mapIndexed { index, value ->
            val id = "boundary:item:$index"
            VisualEntity(id, id, value.toString(), "array_slot:$index", visualState = when {
                index == step.midpoint -> EntityVisualState.ACTIVE
                index in meta.eliminatedIndices -> EntityVisualState.VIOLATION
                else -> EntityVisualState.DEFAULT
            })
        }
        SearchSortSceneFrame(VisualizationScene(i, "boundary_step_$i", listOf(StructureSubScene("array", StructureType.ARRAY,
            minRequiredWidthDp = 120f, minRequiredHeightDp = 100f, entities = cells))), values, SearchSortVisualMode.CELLS, meta)
    }

/** Boundary coordinates are slots between cells, including the final position n. */
internal fun boundaryPointerCoordinate(index: Int, count: Int, cellWidth: Float = 40f, gap: Float = 3f): Float {
    require(index in 0..count && count >= 0)
    return index * (cellWidth + gap) - if (index == count && count > 0) gap else 0f
}

@Composable
internal fun BoundaryCurriculumScene(values: List<Int>, scenes: List<SearchSortSceneFrame>, sceneIdentity: Any, steps: List<BoundaryStep>, index: Int,
    generation: Int, resetEpoch: Int, playing: Boolean, completed: Boolean, viewport: VisualizerCanvasState) {
    val layout = remember(scenes) { SearchSortSceneLayout.calculate(scenes) }
    val step = steps[index]
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val low = remember(generation) { Animatable(step.low.toFloat()) }
    val high = remember(generation) { Animatable(step.high.toFloat()) }
    val mid = remember(generation) { Animatable((step.midpoint ?: step.low).toFloat()) }
    val midAlpha = remember(generation) { Animatable(if (step.midpoint == null) 0f else 1f) }
    var lastIndex by remember(generation) { mutableIntStateOf(index) }
    var lastReset by remember(generation) { mutableIntStateOf(resetEpoch) }
    var automatic by remember(generation) { mutableStateOf(false) }
    LaunchedEffect(generation, index, resetEpoch, playing, speed) {
        if (lastReset != resetEpoch) {
            lastReset = resetEpoch; lastIndex = index; automatic = false
            low.snapTo(step.low.toFloat()); high.snapTo(step.high.toFloat())
            mid.snapTo((step.midpoint ?: step.low).toFloat()); midAlpha.snapTo(if (step.midpoint == null) 0f else 1f)
        } else {
            if (lastIndex != index) { lastIndex = index; automatic = playing }
            if (!automatic || playing || completed) coroutineScope {
                val duration = playbackDelay(380L, speed).toInt().coerceAtLeast(1)
                launch { low.animateTo(step.low.toFloat(), tween(duration)) }
                launch { high.animateTo(step.high.toFloat(), tween(duration)) }
                launch { mid.animateTo((step.midpoint ?: step.low).toFloat(), tween(duration)) }
                launch { midAlpha.animateTo(if (step.midpoint == null) 0f else 1f, tween(duration)) }
            }
        }
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val textStyle = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)
    val markerStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)
    val number = measurer.measure("9", textStyle).size
    val factor = maxOf(1f, with(density) { number.width.toDp().value } / 28f, with(density) { number.height.toDp().value } / 30f)
    val rowHeight = maxOf(20f, with(density) { measurer.measure("High 7", markerStyle).size.height.toDp().value } + 4f)
    val left = 40f * factor
    val top = 3f * rowHeight + 6f
    val width = maxOf(150f, layout.requiredSceneWidth * factor + 80f * factor)
    val height = top + layout.requiredSceneHeight * factor + 8f
    val bounds = with(density) { IntSize(width.dp.roundToPx(), height.dp.roundToPx()) }
    VisualizerCanvasViewport(Modifier.fillMaxSize().testTag("curriculum-scene"), VisualizerCanvasMode.HYBRID,
        viewport, sequenceBounds = bounds, sequenceIdentity = sceneIdentity, requiresSequenceBounds = true) {
        Canvas(Modifier.size(width.dp, height.dp)) {
            fun label(text: String, x: Float, y: Float, style: TextStyle) {
                val measured = measurer.measure(text, style)
                drawText(measured, topLeft = Offset(x.dp.toPx() - measured.size.width / 2f, y.dp.toPx()))
            }
            fun boundary(value: Float): Float {
                val v = value.coerceIn(0f, values.size.toFloat())
                val a = v.toInt(); val b = (a + 1).coerceAtMost(values.size)
                val start = boundaryPointerCoordinate(a, values.size)
                val end = boundaryPointerCoordinate(b, values.size)
                return left + (8f + start + (end - start) * (v - a)) * factor
            }
            val lowX = boundary(low.value)
            val highX = boundary(high.value)
            val midX = left + (8f + mid.value.coerceIn(0f, (values.size - 1).coerceAtLeast(0).toFloat()) * 43f + 20f) * factor
            label("Low ${step.low}", lowX, 0f, markerStyle.copy(color = Color(0xFF38BDF8)))
            label("High ${step.high}", highX, rowHeight, markerStyle.copy(color = Color(0xFF10B981)))
            if (midAlpha.value > 0f && values.isNotEmpty()) label("Mid ${step.midpoint ?: ""}", midX, 2 * rowHeight,
                markerStyle.copy(color = Color(0xFFFA6E13).copy(alpha = midAlpha.value)))
            if (midAlpha.value > 0f && values.isNotEmpty()) {
                drawLine(Color(0xFFFA6E13).copy(alpha = midAlpha.value), Offset(midX.dp.toPx(), (top + 8f * factor).dp.toPx()),
                    Offset(midX.dp.toPx(), (top + 30f * factor).dp.toPx()), 2.dp.toPx())
            }
            if (values.isNotEmpty()) {
                for ((pointer, color) in listOf(lowX to Color(0xFF38BDF8), highX to Color(0xFF10B981))) {
                    drawLine(color, Offset(pointer.dp.toPx(), (top + 20f * factor).dp.toPx()),
                        Offset(pointer.dp.toPx(), (top + 70f * factor).dp.toPx()), 2.dp.toPx())
                }
            }
            values.forEachIndexed { cellIndex, value ->
                val cell = layout.cellBounds.getValue(cellIndex)
                val x = left + cell.left * factor; val y = top + cell.top * factor
                val active = cellIndex == step.midpoint
                val inside = cellIndex >= step.low && cellIndex < step.high
                val fill = if (active) Color(0xFF2A1C12) else Color(0xFF13131C)
                val border = if (active) Color(0xFFFA6E13) else Color(0xFF262634)
                val origin = Offset(x.dp.toPx(), y.dp.toPx())
                val cellSize = Size((cell.width * factor).dp.toPx(), (cell.height * factor).dp.toPx())
                drawRoundRect(fill, origin, cellSize, CornerRadius(9.dp.toPx()))
                drawRoundRect(border, origin, cellSize, CornerRadius(9.dp.toPx()), style = Stroke(1.5.dp.toPx()))
                val color = when { active -> Color(0xFFFA6E13); !inside -> Color(0xFF4B5563); else -> Color.White }
                val measured = measurer.measure(value.toString(), textStyle.copy(color = color))
                drawText(measured, topLeft = Offset((x + cell.width * factor / 2).dp.toPx() - measured.size.width / 2f,
                    (y + cell.height * factor / 2).dp.toPx() - measured.size.height / 2f))
                label(cellIndex.toString(), x + cell.width * factor / 2, y + cell.height * factor + 4f, markerStyle.copy(color = Color(0xFF9CA3AF)))
            }
            if (values.isEmpty()) label("Empty array · insertion 0", width / 2f, top + 20f, textStyle.copy(color = Color.White))
        }
    }
}
