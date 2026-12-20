package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@Composable
internal fun DoublyLinkedListVisualizationCard() {
    var scenario by rememberSaveable { mutableStateOf("FORWARD") }
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    val steps = remember(scenario) { DoublyLinkedListTrace.steps(scenario) }
    val scenes = remember(steps) { DoublyLinkedListSceneBuilder.build(steps) }
    val slots = remember(steps) { DoublyLinkedListSceneLayout.slots(steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = scenario)
    val viewport = rememberVisualizerCanvasState(key = scenario, autoFitMaxScale = 1.25f)
    val index = playback.safeStepIndex.coerceIn(0, steps.lastIndex)
    val step = steps[index]
    if (!autoExpand) ArrayWindowButton(text = "Open doubly linked list visualizer") { expanded = true }
    if (expanded) VisualizerModal(
        title = "Doubly linked lists", statusText = if (playback.isCompleted) "COMPLETE" else "STEP ${index + 1} / ${steps.size}",
        allocationScenarioKey = scenario,
        statusSequence = remember(steps) { steps.mapIndexed { i, _ -> if (i == steps.lastIndex) "COMPLETE" else "STEP ${i + 1} / ${steps.size}" } },
        isCompleted = playback.isCompleted, stepIndex = index, stepCount = steps.size, isPlaying = playback.isPlaying,
        onReset = { playback.reset(); viewport.reset() }, onPrevious = { playback.previous() }, onNext = { playback.next() },
        onTogglePlayback = { playback.togglePlayback() }, onClose = { playback.reset(); viewport.reset(); expanded = false },
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, detailsScrollable = false,
        topContent = { VariantScenarioSelector(doublyScenarioCategories, scenario) { scenario = it } },
        visualContent = { key(scenario) { DoublyLinkedListSceneRenderer(scenes[index], slots, Modifier.fillMaxSize(), viewport, scenes, index) } },
        detailsContent = { VariantLinkedDetails(scenario, index, step.title, step.explanation, "• = reference · ∅ = null · blue NEXT · purple PREV · orange active · green visited", remember(steps) { steps.map { VisualizerTimelineEntry(it.title, it.explanation) } }) }
    )
}
