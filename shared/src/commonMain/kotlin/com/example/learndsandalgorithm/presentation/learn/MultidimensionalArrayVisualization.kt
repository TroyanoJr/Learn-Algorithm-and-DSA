package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag

/** Reserve the tallest explanation group for the scenario, only when every group can fit. */
internal fun matrixStableExplanationHeight(available: Int, first: List<Int>, second: List<Int>): Int? {
    if (available < 0 || first.isEmpty() || first.size != second.size ||
        first.any { it < 0 || it == Int.MAX_VALUE } || second.any { it < 0 || it == Int.MAX_VALUE }) return null
    val firstMax = first.maxOrNull() ?: return null
    val secondMax = second.maxOrNull() ?: return null
    return firstMax.takeIf { firstMax.toLong() + secondMax <= available.toLong() }
}

internal data class MatrixDetailsEnvelope(val stepsHeading: Int, val explanation: Int, val operationGap: Int, val operationHeading: Int, val operation: Int,
    val explanationStep: Int, val operationStep: Int) {
    val total: Long get() = stepsHeading.toLong() + explanation + operationGap + operationHeading + operation
}

internal fun matrixDetailsTexts(frame: MatrixSceneFrame, scenario: MatrixScenario, base: TextStyle): List<VisualizerEssentialText> = listOf(
    VisualizerEssentialText("Steps", base.merge(TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 15.sp))),
    VisualizerEssentialText(frame.step.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 17.sp))),
    VisualizerEssentialText("Orange: active · Green: visited · Neutral: unvisited", base.merge(TextStyle(fontSize = 10.sp, lineHeight = 13.sp))),
    VisualizerEssentialText("${frame.step.visited.size} / ${if (scenario == MatrixScenario.ACCESS || scenario == MatrixScenario.UPDATE) 1 else 6} visited", base.merge(TextStyle(fontSize = 10.sp, lineHeight = 13.sp))),
    VisualizerEssentialText("CURRENT OPERATION", base.merge(TextStyle(fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 13.sp))),
    VisualizerEssentialText(frame.step.operation, base.merge(TextStyle(fontSize = 12.sp, lineHeight = 16.sp)))
)

internal fun matrixMeasureDetailsEnvelope(
    sequence: List<List<VisualizerEssentialText>>, width: Int, operationGap: Int, measure: (String, TextStyle, Int) -> Int
): MatrixDetailsEnvelope? {
    if (width <= 0 || operationGap < 0 || sequence.isEmpty() || sequence.any { it.size != 6 }) return null
    val groups = listOf(0..0, 1..3, 4..4, 5..5).map { group ->
        sequence.mapIndexed { index, frame -> index to (measureVisualizerEssentialText(width, frame.slice(group), measure) ?: return null) }
            .maxByOrNull { it.second } ?: return null
    }
    val result = MatrixDetailsEnvelope(groups[0].second, groups[1].second, operationGap, groups[2].second, groups[3].second,
        groups[1].first, groups[3].first)
    return result.takeIf { it.total <= Int.MAX_VALUE }
}

@Composable
internal fun MultidimensionalArrayVisualizationCard() {
    var scenario by remember { mutableStateOf(MatrixScenario.ACCESS) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by remember { mutableStateOf(autoExpand) }
    val steps = remember(scenario) { MultidimensionalArrayTrace.steps(scenario) }
    val frames = remember(steps) { MultidimensionalArraySceneBuilder.build(steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = scenario)
    val viewport = rememberVisualizerCanvasState(key = scenario, verticalAlignment = VisualizerCanvasVerticalAlignment.TOP, autoFitMaxScale = 1.25f)
    val index = playback.safeStepIndex.coerceIn(0, frames.lastIndex)
    val frame = frames[index]
    val labels = listOf("Element Access", "Row Traversal", "Column Traversal", "Element Update", "Row-major Memory Layout", "Column-major Memory Layout")
    if (!autoExpand) ArrayWindowButton("Open multidimensional array visualizer") { expanded = true }
    if (expanded) VisualizerModal(
        title = "MULTIDIMENSIONAL ARRAYS", statusText = if (frame.step.completed) "COMPLETED" else "STEP ${index + 1}",
        allocationScenarioKey = scenario,
        trimStackedSceneSurplus = true,
        landscapeBody = { modifier, selectorGap, visualWeight, selector, scene, details ->
            val base = LocalTextStyle.current
            val allTexts = remember(frames, scenario, base) { frames.map { matrixDetailsTexts(it, scenario, base) } }
            MatrixLandscapeBody(modifier, selectorGap, visualWeight, scenario, allTexts, selector, scene, details)
        },
        statusSequence = remember(frames) { frames.mapIndexed { i, item -> if (item.step.completed) "COMPLETED" else "STEP ${i + 1}" } },
        isCompleted = frame.step.completed, stepIndex = index, stepCount = frames.size,
        isPlaying = playback.isPlaying, layoutMode = VisualizerLayoutMode.FULL_WIDTH,
        fitMaxScale = 1f,
        onReset = { playback.reset(); viewport.reset() }, onPrevious = { playback.previous() },
        onTogglePlayback = { playback.togglePlayback() }, onNext = { playback.next() },
        onClose = { playback.reset(); viewport.reset(); expanded = false },
        topContent = {
            var menu by remember { mutableStateOf(false) }
            Box {
                Text(labels[scenario.ordinal] + " ▾", color = Color(0xFFFA6E13), modifier = Modifier.clickable { menu = true }.padding(6.dp))
                AppOverlayMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MatrixScenario.entries.forEachIndexed { i, item ->
                        AppOverlayMenuItem(isSelected = item == scenario, text = { Text(labels[i]) }, onClick = { scenario = item; menu = false })
                    }
                }
            }
        },
        visualContent = { MultidimensionalArraySceneRenderer(frame, viewport, frames, index) },
        detailsScrollable = false,
        detailsContent = {
            val base = LocalTextStyle.current
            val allTexts = remember(frames, scenario, base) { frames.map { matrixDetailsTexts(it, scenario, base) } }
            val current = matrixDetailsTexts(frame, scenario, base)
            val density = LocalDensity.current
            val operationGapPx = with(density) { 4.dp.roundToPx() }
            ReportVisualizerDetails(VisualizerDetailsRequirements(current, 0, operationGapPx,
                visualizerVerifiedDetailsSequence(allTexts, current, index, frames.size),
                sequenceGroups = listOf(0..0, 1..3, 4..4, 5..5)))
            val measurer = rememberTextMeasurer()
            val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
            val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
            BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = with(density) { maxWidth.roundToPx() }
            val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
            fun measured(items: List<VisualizerEssentialText>) = measureVisualizerEssentialText(width, items) { text, style, available ->
                measurer.visualizerTextHeight(text, style, available)
            } ?: Int.MAX_VALUE
            val fixed = measured(listOf(current[0], current[4])).toLong() + operationGapPx
            val first = measured(current.subList(1, 4))
            val second = measured(listOf(current[5]))
            val available = (height.toLong() - fixed).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
            // Text-only measurement is cached per scenario and width, not per playback frame.
            val envelope = remember(allTexts, width, density, measurer, direction, resolver) {
                matrixMeasureDetailsEnvelope(allTexts, width, operationGapPx) { text, style, textWidth -> measurer.visualizerTextHeight(text, style, textWidth) }
            }
            val stableFirst = envelope?.takeIf { it.total <= height.toLong() }?.explanation
            val weights = visualizerEssentialSplitWeights(available, first, second)
            Column(Modifier.fillMaxSize()) {
                Text(current[0].text, color = Color(0xFFFA6E13), style = current[0].style)
                androidx.compose.runtime.key(scenario, index) { Column(Modifier.fillMaxWidth().testTag("matrix-explanation").let {
                    if (stableFirst != null) it.height(with(density) { stableFirst.toDp() }) else it.weight(weights.first).verticalScroll(rememberScrollState())
                }) {
                    Text(current[1].text, color = Color.White, style = current[1].style)
                    Text(current[2].text, color = Color(0xFF9CA3AF), style = current[2].style)
                    Text(current[3].text, color = Color(0xFF9CA3AF), style = current[3].style)
                } }
                Spacer(Modifier.height(4.dp))
                Text(current[4].text, color = Color(0xFF9CA3AF), style = current[4].style)
                androidx.compose.runtime.key(scenario, index) {
                    Column(Modifier.fillMaxWidth().testTag("matrix-operation").weight(if (stableFirst != null) 1f else weights.second, fill = stableFirst == null).let {
                        if (stableFirst != null) it else it.verticalScroll(rememberScrollState())
                    }) {
                        Text(current[5].text, color = Color.White, style = current[5].style)
                    }
                }
            }
            }
        }
    )
}
