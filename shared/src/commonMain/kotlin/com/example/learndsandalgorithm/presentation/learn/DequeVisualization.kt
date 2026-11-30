package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun DequeVisualizationCard() {
    var scenario by remember { mutableStateOf(DequeScenario.INSERT_FRONT) }
    val groups = listOf(
        "Insertion" to listOf(DequeScenario.INSERT_FRONT, DequeScenario.INSERT_REAR),
        "Removal" to listOf(DequeScenario.REMOVE_FRONT, DequeScenario.REMOVE_REAR),
        "Access" to listOf(DequeScenario.PEEK_FRONT, DequeScenario.PEEK_REAR),
        "Circular behavior" to listOf(DequeScenario.FRONT_WRAP, DequeScenario.REAR_WRAP),
        "Edge cases" to listOf(DequeScenario.EMPTY, DequeScenario.FULL, DequeScenario.SINGLE)
    )
    val names = listOf("Insert Front", "Insert Rear", "Remove Front", "Remove Rear", "Peek Front", "Peek Rear", "Front wrap-around", "Rear wrap-around", "Empty operations", "Full operations", "Single-element transitions")
    val group = groups.first { scenario in it.second }
    val auto = LocalAutoExpandVisualizer.current
    var expanded by remember { mutableStateOf(auto) }
    val steps = remember(scenario) { DequeTrace.stepsFor(scenario) }
    val scenes = remember(steps) { DequeSceneBuilder.build(steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = scenario)
    val viewport = rememberVisualizerCanvasState(key = scenario, verticalAlignment = VisualizerCanvasVerticalAlignment.TOP)
    val index = playback.safeStepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[index]
    if (!auto) ArrayWindowButton("Open deque visualizer") { expanded = true }
    if (expanded) VisualizerModal(
        title = "DOUBLE-ENDED QUEUE", statusText = if (step.rejected) "REJECTED" else if (step.completed) "COMPLETED" else "STEP ${index + 1}",
        statusColor = if (step.rejected) Color(0xFFEF4444) else if (step.completed) Color(0xFF10B981) else Color(0xFF38BDF8),
        isCompleted = step.completed, stepIndex = index, stepCount = steps.size, isPlaying = playback.isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, detailsScrollable = false,
        onReset = { playback.reset(); viewport.reset() }, onPrevious = { playback.previous() },
        onTogglePlayback = { playback.togglePlayback() }, onNext = { playback.next() },
        onClose = { playback.reset(); viewport.reset(); expanded = false },
        topContent = {
            var groupOpen by remember { mutableStateOf(false) }; var optionOpen by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f)) {
                    Text(group.first + " ▾", color = Color(0xFFFA6E13), modifier = Modifier.clickable { groupOpen = true }.padding(4.dp), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    DropdownMenu(groupOpen, { groupOpen = false }) { groups.forEach { g -> DropdownMenuItem(text = { Text(g.first) }, onClick = { scenario = g.second.first(); groupOpen = false }) } }
                }
                Box(Modifier.weight(1.5f)) {
                    Text(names[scenario.ordinal] + " ▾", color = Color(0xFFFA6E13), modifier = Modifier.clickable { optionOpen = true }.padding(4.dp), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    DropdownMenu(optionOpen, { optionOpen = false }) { group.second.forEach { s -> DropdownMenuItem(text = { Text(names[s.ordinal]) }, onClick = { scenario = s; optionOpen = false }) } }
                }
            }
        },
        visualContent = { DequeSceneRenderer(scenes[index], step, viewport) },
        detailsContent = {
            BoxWithConstraints(Modifier.fillMaxSize()) { val detailsHeight = maxHeight; Column(Modifier.fillMaxSize()) {
                Text("Steps", color = Color(0xFFFA6E13), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                key(scenario, index) { Column(Modifier.height((detailsHeight * 0.48f).coerceAtLeast(36.dp)).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Text(step.explanation, color = Color.White, fontSize = 13.sp)
                    Text("Front: ${if (step.size == 0) "none" else step.frontIndex}; rear: ${step.rearIndex ?: "none"}; next rear: ${step.nextRearIndex}", color = Color(0xFF9CA3AF), fontSize = 10.sp)
                    Text("Result: ${step.result ?: if (step.rejected) "rejected" else "—"}", color = if (step.rejected) Color(0xFFEF4444) else Color(0xFF10B981), fontSize = 11.sp)
                } }
                Text("CURRENT OPERATION", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(step.operation, color = Color.White, fontSize = 12.sp)
            } }
        }
    )
}
