package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val dequeScenarioGroups = listOf(
        "Insertion" to listOf(DequeScenario.INSERT_FRONT, DequeScenario.INSERT_REAR),
        "Removal" to listOf(DequeScenario.REMOVE_FRONT, DequeScenario.REMOVE_REAR),
        "Access" to listOf(DequeScenario.PEEK_FRONT, DequeScenario.PEEK_REAR),
        "Circular behavior" to listOf(DequeScenario.FRONT_WRAP, DequeScenario.REAR_WRAP),
        "Edge cases" to listOf(DequeScenario.EMPTY, DequeScenario.FULL, DequeScenario.SINGLE)
)
internal val dequeScenarioNames = listOf("Insert Front", "Insert Rear", "Remove Front", "Remove Rear", "Peek Front", "Peek Rear", "Front wrap-around", "Rear wrap-around", "Empty operations", "Full operations", "Single-element transitions")

private fun dequeStatus(step: DequeStep, index: Int): String =
    if (step.rejected) "REJECTED" else if (step.completed) "COMPLETED" else "STEP ${index + 1}"

@Composable
internal fun DequeVisualizationCard() {
    var scenario by remember { mutableStateOf(DequeScenario.INSERT_FRONT) }
    val auto = LocalAutoExpandVisualizer.current
    var expanded by remember { mutableStateOf(auto) }
    val steps = remember(scenario) { DequeTrace.stepsFor(scenario) }
    val scenes = remember(steps) { DequeSceneBuilder.build(steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = scenario)
    val viewport = rememberVisualizerCanvasState(key = scenario, verticalAlignment = VisualizerCanvasVerticalAlignment.TOP, autoFitMaxScale = 1.25f)
    val index = playback.safeStepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[index]
    if (!auto) ArrayWindowButton("Open deque visualizer") { expanded = true }
    if (expanded) VisualizerModal(
        allocationScenarioKey = scenario,
        title = "DOUBLE-ENDED QUEUE", statusText = dequeStatus(step, index),
        statusSequence = remember(steps) { steps.mapIndexed { i, item -> dequeStatus(item, i) } },
        statusColor = if (step.rejected) Color(0xFFEF4444) else if (step.completed) Color(0xFF10B981) else Color(0xFF38BDF8),
        isCompleted = step.completed, stepIndex = index, stepCount = steps.size, isPlaying = playback.isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, detailsScrollable = false,
        onReset = { playback.reset(); viewport.reset() }, onPrevious = { playback.previous() },
        onTogglePlayback = { playback.togglePlayback() }, onNext = { playback.next() },
        onClose = { playback.reset(); viewport.reset(); expanded = false },
        topContent = {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                Text(dequeScenarioNames[scenario.ordinal] + " ▾", color = Color(0xFFFA6E13), modifier = Modifier.clickable { menuOpen = true }.padding(6.dp))
                AppOverlayMenu(menuOpen, { menuOpen = false }) {
                    dequeScenarioGroups.forEach { (groupName, options) -> options.forEach { option ->
                        AppOverlayMenuItem(isSelected = option == scenario, text = { Text("$groupName: ${dequeScenarioNames[option.ordinal]}") }, onClick = { scenario = option; menuOpen = false })
                    } }
                }
            }
        },
        visualContent = { DequeSceneRenderer(scenes[index], step, viewport, scenes, steps) },
        detailsContent = {
            fun details(item: DequeStep) = listOf(
                R2SecondaryDetail("Front: ${if (item.size == 0) "none" else item.frontIndex}; rear: ${item.rearIndex ?: "none"}; next rear: ${item.nextRearIndex}", Color(0xFF9CA3AF)),
                R2SecondaryDetail("Result: ${item.result ?: if (item.rejected) "rejected" else "—"}", if (item.rejected) Color(0xFFEF4444) else Color(0xFF10B981))
            )
            R2EducationalDetails(
                stepKey = scenario to index, stepIndex = index, totalSteps = steps.size,
                explanation = step.explanation, operation = step.operation,
                secondary = details(step),
                sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.operation, details(it)) } }
            )
        }
    )
}
