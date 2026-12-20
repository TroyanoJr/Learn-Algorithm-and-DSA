package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun CircularLinkedListVisualizationCard() {
    var scenario by rememberSaveable { mutableStateOf("TRAVERSE") }
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    val steps = remember(scenario) { CircularLinkedListTrace.steps(scenario) }
    val scenes = remember(steps) { CircularLinkedListSceneBuilder.build(steps) }
    val slots = remember(scenario, steps) { CircularLinkedListSceneLayout.slots(scenario, steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = scenario)
    val viewport = rememberVisualizerCanvasState(key = scenario, autoFitMaxScale = 1.25f)
    val index = playback.safeStepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[index]
    if (!autoExpand) ArrayWindowButton(text = "Open circular linked list visualizer") { expanded = true }
    if (expanded) VisualizerModal(
        title = "Circular linked lists", statusText = if (playback.isCompleted) "COMPLETE" else "STEP ${index + 1} / ${steps.size}",
        allocationScenarioKey = scenario,
        statusSequence = remember(steps) { steps.mapIndexed { i, _ -> if (i == steps.lastIndex) "COMPLETE" else "STEP ${i + 1} / ${steps.size}" } },
        isCompleted = playback.isCompleted, stepIndex = index, stepCount = steps.size, isPlaying = playback.isPlaying,
        onReset = { playback.reset(); viewport.reset() }, onPrevious = { playback.previous() }, onNext = { playback.next() },
        onTogglePlayback = { playback.togglePlayback() }, onClose = { playback.reset(); viewport.reset(); expanded = false },
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, detailsScrollable = false,
        topContent = { VariantScenarioSelector(circularScenarioCategories, scenario) { scenario = it } },
        visualContent = { key(scenario) { CircularLinkedListSceneRenderer(scenes[index], slots, Modifier.fillMaxSize(), viewport, scenes, index) } },
        detailsContent = { VariantLinkedDetails(scenario, index, step.title, step.explanation, "• = reference · ∅ = null · blue NEXT · orange active · green visited", remember(steps) { steps.map { VisualizerTimelineEntry(it.title, it.explanation) } }) }
    )
}
