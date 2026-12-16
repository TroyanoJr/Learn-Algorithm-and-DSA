package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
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
        visualContent = { MultidimensionalArraySceneRenderer(frame, viewport) },
        detailsScrollable = false,
        detailsContent = {
            Column(Modifier.fillMaxSize()) {
                Text("Steps", color = Color(0xFFFA6E13), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                androidx.compose.runtime.key(scenario, index) { Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                    Text(frame.step.explanation, color = Color.White, fontSize = 13.sp)
                    Text("Orange: active · Green: visited · Neutral: unvisited", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                    Text("${frame.step.visited.size} / ${if (scenario == MatrixScenario.ACCESS || scenario == MatrixScenario.UPDATE) 1 else 6} visited", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                } }
                Text("CURRENT OPERATION", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                androidx.compose.runtime.key(scenario, index) {
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                        Text(frame.step.operation, color = Color.White, fontSize = 12.sp)
                    }
                }
            }
        }
    )
}
