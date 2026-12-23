package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer

@Composable
internal fun ActivitySelectionVisualizationCard(title: String = "Activity Selection") {
    val steps = remember { ActivitySelectionTrace.createTrace() }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val intervals = remember(steps) { steps.first().allActivities.filter { it.finish > it.start }.map { "${it.start}–${it.finish}" }.distinct() }
    val intervalMetrics = remember(intervals, density, measurer) {
        intervals.associateWith { text ->
            val item = GreedySceneItem("activity-interval-metric", GreedyRect(0f, 0f, 1f, 1f), text, fontSize = 9, bold = false)
            val layout = measurer.measure(text, greedySceneTextStyle(item, Color.White), softWrap = false)
            with(density) { GreedyTextMeasurement(layout.size.width.toDp().value, layout.size.height.toDp().value) }
        }
    }
    val presentation = greedyPresentationSnapshot(playback, steps,
        { step, width, height -> ActivitySelectionSceneBuilder.buildMeasured(step, width, height, intervalMetrics) },
        ActivitySelectionStep::explanation, ActivitySelectionStep::badgeText)
    val step = presentation.snapshot
    val tone = when (step.status) {
        ActivitySelectionStatus.SELECTED, ActivitySelectionStatus.FINISHED -> GreedySceneTone.SELECTED
        ActivitySelectionStatus.REJECTED -> GreedySceneTone.REJECTED
        ActivitySelectionStatus.CHECKING, ActivitySelectionStatus.SORTED -> GreedySceneTone.ACTIVE
        else -> GreedySceneTone.ACCENT
    }
    val status = activitySelectionStatusText(step)
    GreedyVisualizationModal(
        title = title,
        statusText = status,
        statusSequence = remember(steps) { steps.map(::activitySelectionStatusText) },
        statusTone = tone,
        sceneForViewport = presentation.sceneForViewport,
        playback = playback,
        explanation = presentation.explanation,
        badge = presentation.badge,
        complexity = "Complexity: O(N log N)",
        viewportKey = "greedy-activity-selection",
        openButtonText = "Open activity selection visualizer",
        singleProgressIndicatorInDetails = true,
        overflowHeading = "Activity timeline detail",
        initialScaleMode = VisualizerCanvasInitialScale.AUTO_FIT,
        resetViewportWithPlayback = true,
        naturalDetails = { index, overflow -> R1ActivitySelectionDetails(steps, index, overflow) }
    )
}

internal fun activitySelectionStatusText(step: ActivitySelectionStep): String =
    when (step.status) {
        ActivitySelectionStatus.INIT -> "EARLIEST-FINISH-TIME STRATEGY"
        ActivitySelectionStatus.SORTED -> "SORTED ACTIVITIES BY FINISH TIME"
        ActivitySelectionStatus.CHECKING -> "CHECKING ACTIVITY " + step.currentActivity?.name
        ActivitySelectionStatus.SELECTED -> "SELECTED ACTIVITY " + step.currentActivity?.name
        ActivitySelectionStatus.REJECTED -> "REJECTED OVERLAPPING ACTIVITY " + step.currentActivity?.name
        ActivitySelectionStatus.FINISHED -> "SELECTION COMPLETE · " + step.selectedActivities.size + " ACTIVITIES"
    }
