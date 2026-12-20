package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.Constraints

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
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    MatrixScenario.entries.forEachIndexed { i, item ->
                        DropdownMenuItem(text = { Text(labels[i]) }, onClick = { scenario = item; menu = false })
                    }
                }
            }
        },
        visualContent = { MultidimensionalArraySceneRenderer(frame, viewport, frames, index) },
        detailsScrollable = false,
        detailsContent = {
            val base = LocalTextStyle.current
            val heading = base.merge(TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp))
            val explanation = base.merge(TextStyle(fontSize = 13.sp))
            val note = base.merge(TextStyle(fontSize = 10.sp))
            val operationHeading = base.merge(TextStyle(fontWeight = FontWeight.Bold, fontSize = 10.sp))
            val operation = base.merge(TextStyle(fontSize = 12.sp))
            fun texts(item: MatrixSceneFrame) = listOf(
                VisualizerEssentialText("Steps", heading),
                VisualizerEssentialText(item.step.explanation, explanation),
                VisualizerEssentialText("Orange: active · Green: visited · Neutral: unvisited", note),
                VisualizerEssentialText("${item.step.visited.size} / ${if (scenario == MatrixScenario.ACCESS || scenario == MatrixScenario.UPDATE) 1 else 6} visited", note),
                VisualizerEssentialText("CURRENT OPERATION", operationHeading),
                VisualizerEssentialText(item.step.operation, operation)
            )
            val allTexts = remember(frames, scenario, heading, explanation, note, operationHeading, operation) { frames.map(::texts) }
            val current = texts(frame)
            ReportVisualizerDetails(VisualizerDetailsRequirements(current, 0, 0,
                visualizerVerifiedDetailsSequence(allTexts, current, index, frames.size)))
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
            val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
            fun measured(items: List<VisualizerEssentialText>) = measureVisualizerEssentialText(width, items) { text, style, available ->
                measurer.measure(text, style, constraints = Constraints(maxWidth = available)).size.height
            } ?: Int.MAX_VALUE
            val fixed = measured(listOf(current[0], current[4]))
            val first = measured(current.subList(1, 4))
            val second = measured(listOf(current[5]))
            val weights = visualizerEssentialSplitWeights((height.toLong() - fixed).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), first, second)
            Column(Modifier.fillMaxSize()) {
                Text("Steps", color = Color(0xFFFA6E13), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                androidx.compose.runtime.key(scenario, index) { Column(Modifier.fillMaxWidth().weight(weights.first).verticalScroll(rememberScrollState())) {
                    Text(frame.step.explanation, color = Color.White, fontSize = 13.sp)
                    Text("Orange: active · Green: visited · Neutral: unvisited", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                    Text("${frame.step.visited.size} / ${if (scenario == MatrixScenario.ACCESS || scenario == MatrixScenario.UPDATE) 1 else 6} visited", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                } }
                Text("CURRENT OPERATION", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                androidx.compose.runtime.key(scenario, index) {
                    Column(Modifier.fillMaxWidth().weight(weights.second).verticalScroll(rememberScrollState())) {
                        Text(frame.step.operation, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
            }
        }
    )
}
