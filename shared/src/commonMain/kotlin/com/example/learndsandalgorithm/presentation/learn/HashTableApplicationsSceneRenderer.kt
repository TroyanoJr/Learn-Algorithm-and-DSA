package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val AppBorder = Color(0xFF262634)
private val AppOrange = Color(0xFFFA6E13)
private val AppBlue = Color(0xFF38BDF8)
private val AppGreen = Color(0xFF10B981)
private val AppRed = Color(0xFFEF4444)
private val AppText = Color.White
private val AppSecondary = Color(0xFF9CA3AF)
private val AppCard = Color(0xFF13131C)

@Composable
internal fun HashTableApplicationsSceneRenderer(
    scene: VisualizationScene,
    step: ApplicationsTraceStep,
    modifier: Modifier = Modifier,
    viewportState: VisualizerCanvasState = rememberVisualizerCanvasState()
) {
    val layout = HashTableApplicationsSceneLayout.calculate(step.scenario)
    if (step.scenario == ApplicationScenario.RANGE_QUERY_COMPARISON) {
        val density = LocalDensity.current
        val natural = HashTableApplicationsSceneLayout.canvasSize(step.scenario, density.fontScale)
        val bounds = with(density) { IntSize(natural.first.dp.roundToPx(), natural.second.dp.roundToPx()) }
        val steps = remember { HashTableApplicationsTrace.stepsForScenario(ApplicationScenario.RANGE_QUERY_COMPARISON) }
        val progress = rememberB2MotionProgress(steps, scene.stepIndex, step.bstPath.size > 1, 650L)
        val prior = steps.getOrNull(scene.stepIndex - 1)
        VisualizerCanvasViewport(modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewportState,
            sequenceBounds = bounds, sequenceIdentity = steps, requiresSequenceBounds = true) {
            ApplicationsCanvas(scene, step, layout, prior) { progress.value }
        }
    } else {
        VisualizerCanvasViewport(modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewportState) {
            ApplicationsCanvas(scene, step, layout)
        }
    }
}

@Composable
private fun ApplicationsCanvas(scene: VisualizationScene, step: ApplicationsTraceStep, layout: HashTableApplicationsLayoutResult,
    previous: ApplicationsTraceStep? = null, progress: () -> Float = { 1f }) {
    val measurer = rememberTextMeasurer()
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val canvasSize = HashTableApplicationsSceneLayout.canvasSize(step.scenario, fontScale)
    Canvas(Modifier.size(canvasSize.first.dp, canvasSize.second.dp)) {
      scale(fontScale, fontScale, pivot = Offset.Zero) {
        fun card(bounds: Rect2D, border: Color = AppBorder) {
            val top = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx())
            val size = Size(bounds.width.dp.toPx(), bounds.height.dp.toPx())
            drawRoundRect(AppCard, top, size, CornerRadius(9.dp.toPx()))
            drawRoundRect(border, top, size, CornerRadius(9.dp.toPx()), style = Stroke(1.dp.toPx()))
        }
        fun centered(text: String, bounds: Rect2D, color: Color, font: Int, bold: Boolean = false) {
            val result = measurer.measure(text, TextStyle(color = color, fontSize = (font / fontScale).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
            drawText(
                textLayoutResult = result,
                topLeft = Offset(
                    bounds.left.dp.toPx() + (bounds.width.dp.toPx() - result.size.width) / 2f,
                    bounds.top.dp.toPx() + (bounds.height.dp.toPx() - result.size.height) / 2f
                )
            )
        }
        fun label(text: String, bounds: Rect2D, color: Color, font: Int, bold: Boolean = false) {
            val result = measurer.measure(
                text = text,
                style = TextStyle(color = color, fontSize = (font / fontScale).sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
            )
            drawText(textLayoutResult = result, topLeft = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx()))
        }
        fun cell(bounds: Rect2D, text: String, fill: Color, border: Color, textColor: Color, font: Int = 9) {
            val top = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx())
            val size = Size(bounds.width.dp.toPx(), bounds.height.dp.toPx())
            drawRoundRect(fill, top, size, CornerRadius(6.dp.toPx()))
            drawRoundRect(border, top, size, CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
            centered(text, bounds, textColor, font, true)
        }
        fun frequencyCell(bounds: Rect2D, char: Char, count: Int, active: Boolean) {
            val top = Offset(bounds.left.dp.toPx(), bounds.top.dp.toPx())
            val size = Size(bounds.width.dp.toPx(), bounds.height.dp.toPx())
            drawRoundRect(if (active) Color(0xFF1A2B3C) else Color(0xFF181824), top, size, CornerRadius(6.dp.toPx()))
            drawRoundRect(if (active) AppBlue else AppBorder, top, size, CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
            centered("'$char'", Rect2D(bounds.left, bounds.top + 1f, bounds.width, 18f), AppText, 12, true)
            centered("count: $count", Rect2D(bounds.left, bounds.top + 19f, bounds.width, 18f), AppGreen, 11, true)
        }
        when (step.scenario) {
            ApplicationScenario.FREQUENCY_COUNTER -> {
                card(layout.primaryCard); card(layout.secondaryCard!!)
                label("INPUT TEXT: \"${step.inputText}\"", layout.annotationBounds.getValue("input_title"), AppOrange, 11, true)
                step.inputText.orEmpty().forEachIndexed { index, char ->
                    val active = index == step.currentCharIndex
                    cell(layout.inputBounds.getValue(index), "'$char'", if (active) Color(0xFF2A1C12) else Color(0xFF1F1F2C), if (active) AppOrange else AppBorder, if (active) AppOrange else AppText, 12)
                }
                label("FREQUENCY HASH MAP (O(1) Avg Update):", layout.annotationBounds.getValue("frequency_title"), AppBlue, 10, true)
                if (step.freqMap.isEmpty()) centered("Map empty", Rect2D(22f, 116f, 90f, 38f), AppSecondary, 11)
                step.freqMap.forEach { pair ->
                    val active = pair.char == step.currentChar
                    val bounds = layout.mapBounds.getValue(pair.char)
                    frequencyCell(bounds, pair.char, pair.count, active)
                }
            }
            ApplicationScenario.RANGE_QUERY_COMPARISON -> {
                card(layout.primaryCard); card(layout.secondaryCard!!)
                label("HASH TABLE (UNORDERED):", layout.annotationBounds.getValue("hash_title"), AppOrange, 10, true)
                label("Full scan O(capacity + N)", layout.annotationBounds.getValue("hash_complexity"), AppSecondary, 9)
                step.hashBucketKeys.orEmpty().forEachIndexed { index, value ->
                    val visited = index in step.hashVisitedBuckets
                    val inRange = value != null && value in (step.rangeMin ?: 0)..(step.rangeMax ?: 0)
                    cell(layout.hashBounds.getValue(index), value?.toString() ?: "·", when { visited && inRange -> Color(0xFF123820); visited -> Color(0xFF2A1C12); else -> Color(0xFF181824) }, when { visited && inRange -> AppGreen; visited -> AppOrange; else -> AppBorder }, if (visited && inRange) AppGreen else AppText)
                }
                label("BALANCED BST:", layout.annotationBounds.getValue("bst_title"), AppBlue, 10, true)
                label("Range [10..25] · O(log N + k)", layout.annotationBounds.getValue("bst_complexity"), AppSecondary, 10)
                val keys = step.bstKeys.orEmpty()
                val fraction = progress().coerceIn(0f, 1f)
                val moving = fraction < 1f && previous != null && step.bstPath.size > 1
                // Do not announce a match or prune a subtree until the cursor arrives.
                val shown = if (moving) previous!! else step
                fun bounds(key: Int) = layout.bstBounds.getValue(keys.indexOf(key))
                scene.subScenes.first().connections.forEach { edge ->
                    val parent = edge.fromVisualKey.substringAfterLast(':').toInt()
                    val child = edge.toVisualKey.substringAfterLast(':').toInt()
                    val a = bounds(parent).center; val b = bounds(child).center
                    drawLine(if (child in shown.bstPrunedKeys) AppBorder else if (child in shown.bstVisitedKeys) AppBlue else AppSecondary.copy(alpha = .55f),
                        Offset(a.x.dp.toPx(), a.y.dp.toPx()), Offset(b.x.dp.toPx(), b.y.dp.toPx()), 1.5.dp.toPx())
                }
                // Draw the marker under the nodes, so it cannot hide their values.
                if (moving) drawB2ReferenceMarker(rangeVisitRoute(step, layout), fraction, AppOrange, 3f)
                keys.forEach { value ->
                    val matched = value in shown.bstMatchedKeys
                    val visited = value in shown.bstVisitedKeys
                    val pruned = value in shown.bstPrunedKeys
                    val r = bounds(value)
                    val center = Offset(r.center.x.dp.toPx(), r.center.y.dp.toPx())
                    val fill = when { matched -> Color(0xFF123820); visited -> Color(0xFF2A1C12); else -> Color(0xFF181824) }
                    val border = when { matched -> AppGreen; visited -> AppOrange; pruned -> AppBorder; else -> AppSecondary.copy(alpha = .6f) }
                    drawCircle(fill, 13.dp.toPx(), center)
                    drawCircle(border, 13.dp.toPx(), center, style = Stroke(1.dp.toPx()))
                    centered(value.toString(), r, if (pruned) AppSecondary.copy(alpha = .45f) else AppText, 12, true)
                    if (!moving && value == step.bstCurrentKey) drawCircle(AppOrange, 15.dp.toPx(), center, style = Stroke(1.5.dp.toPx()))
                }
            }
            ApplicationScenario.MUTABLE_KEY_PITFALL -> {
                card(layout.primaryCard, if (step.keyMutated) AppRed else AppBorder)
                label("MUTABLE KEY PITFALL", layout.annotationBounds.getValue("mutable_title"), if (step.keyMutated) AppRed else AppOrange, 11, true)
                if (step.keyMutated) label("KEY MUTATED IN-PLACE", layout.annotationBounds.getValue("mutation_badge"), AppRed, 9, true)
                val storedText = if (step.keyInserted) "Entry stored at bucket [${step.storedSlotIndex}] (hash(${step.originalKeyId}) % 8)"
                    else "Next: insert User(id=${step.originalKeyId}) into bucket [${step.storedSlotIndex}]"
                label(storedText, layout.annotationBounds.getValue("stored_annotation"), AppBlue, 10)
                step.searchedSlotIndex?.let { label("➔ Lookup checked bucket [$it] (hash(${step.mutatedKeyId}) % 8)", layout.annotationBounds.getValue("lookup_annotation"), AppRed, 9, true) }
                (0..7).forEach { index ->
                    val stored = scene.subScenes.first().entities.any { it.slotKey == "mutable:slot:$index" }
                    val searched = index == step.searchedSlotIndex
                    val text = if (stored) "id:${if (step.keyMutated) step.mutatedKeyId else step.originalKeyId}\n[$index]" else "·\n[$index]"
                    cell(layout.mutableSlotBounds.getValue(index), text, when { searched -> Color(0xFF381212); stored -> Color(0xFF13233A); else -> Color(0xFF181824) }, when { searched -> AppRed; stored -> AppBlue; else -> AppBorder }, if (searched) AppRed else AppText)
                }
            }
        }
      }
    }
}
