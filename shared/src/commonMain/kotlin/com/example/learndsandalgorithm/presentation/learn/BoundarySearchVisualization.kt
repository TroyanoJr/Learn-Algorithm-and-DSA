package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

private data class BoundaryScenario(val name: String, val values: List<Int>, val target: Int, val upper: Boolean)
private val boundaryScenarios = listOf(
    BoundaryScenario("Lower bound · duplicates", listOf(1, 2, 4, 4, 4, 7, 9), 4, false),
    BoundaryScenario("Upper bound · duplicates", listOf(1, 2, 4, 4, 4, 7, 9), 4, true),
    BoundaryScenario("Lower bound · missing", listOf(1, 2, 4, 4, 4, 7, 9), 6, false),
    BoundaryScenario("Upper bound · missing", listOf(1, 2, 4, 4, 4, 7, 9), 6, true),
    BoundaryScenario("Empty array", emptyList(), 4, false),
    BoundaryScenario("Singleton", listOf(4), 4, true)
)

@Composable
internal fun BoundarySearchVisualizationCard(title: String) {
    var scenarioIndex by rememberSaveable { mutableStateOf(0) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    if (!autoExpand) ArrayWindowButton("Open boundary search visualizer") { expanded = true }
    if (!expanded) return
    // Keep the dialog mounted; scenario-specific state and detail callbacks are keyed.
    val generation = scenarioIndex.coerceIn(boundaryScenarios.indices)
    BoundaryScenarioModal(title, generation, onScenario = { scenarioIndex = it }, onDismiss = { expanded = false })
}

@Composable
private fun BoundaryScenarioModal(title: String, generation: Int, onScenario: (Int) -> Unit, onDismiss: () -> Unit) {
    val scenario = boundaryScenarios[generation]
    val steps = remember(scenario) { BoundarySearchTrace.generate(scenario.values, scenario.target, scenario.upper) }
    val scenes = remember(scenario, steps) { boundarySearchScenes(scenario.values, scenario.target, steps) }
    val sceneIdentity = remember(generation, scenes) { generation to scenes }
    var resetEpoch by remember(generation) { mutableIntStateOf(0) }
    val playback = rememberVisualizerPlaybackState(steps.size, key = generation)
    val viewport = rememberVisualizerCanvasState(key = generation)
    val index = playback.safeStepIndex.coerceIn(steps.indices)
    val result = remember(scenario) { BoundarySearchTrace.result(scenario.values, scenario.target) }
    val explanations = remember(scenario, steps) { steps.map { step ->
        val mid = step.midpoint
        if (mid == null) {
            "Boundary ${step.result}. Lower ${result.lower}, upper ${result.upper}. " +
                if (result.first != null) "First ${result.first}, last ${result.last}." else "Target absent; insertion position ${result.lower}."
        } else {
            val moveRight = scenario.values[mid] < scenario.target || (scenario.upper && scenario.values[mid] == scenario.target)
            "[${step.low}, ${step.high}): index $mid has ${scenario.values[mid]}; " +
                if (moveRight) "move low to ${mid + 1}." else "move high to $mid."
        }
    } }
    val detailFrames = remember(steps, explanations) { steps.mapIndexed { i, step ->
        CurriculumDetailFrame(
            if (step.midpoint == null) "Boundary = ${step.result}" else "Compare at index ${step.midpoint}",
            if (step.midpoint == null) "The search interval is empty; return the boundary." else explanations[i],
            listOf("Target ${scenario.target} · [${step.low}, ${step.high})") +
                if (step.midpoint == null) listOf("Lower ${result.lower}, upper ${result.upper}",
                    if (result.first != null) "First ${result.first}, last ${result.last}."
                    else "Target absent; insertion position ${result.lower}.") else emptyList()
        )
    } }
    val details = curriculumStructuredDetails(detailFrames, index, sceneIdentity)
    VisualizerModal(
        title = title, statusText = if (scenario.upper) "UPPER BOUND" else "LOWER BOUND",
        isCompleted = playback.isCompleted, stepIndex = index, stepCount = steps.size,
        isPlaying = playback.isPlaying, layoutMode = VisualizerLayoutMode.FULL_WIDTH,
        allocationScenarioKey = sceneIdentity, structuredDetails = details, detailsScrollable = false, compactGraphChrome = true, fullWidthVisualWeight = 1.2f,
        landscapeBody = curriculumLargeTextLandscapeBody(details),
        portraitBody = curriculumLargeTextPortraitBody(details),
        onReset = { resetEpoch++; playback.reset(); viewport.reset() }, onPrevious = { playback.previous() },
        onNext = { playback.next() }, onTogglePlayback = { playback.togglePlayback() },
        onClose = { resetEpoch++; playback.reset(); viewport.reset(); onDismiss() },
        topContent = {
            LinkedListScenarioSelector(boundaryScenarios.mapIndexed { i, item -> i.toString() to item.name }, generation.toString()) {
                playback.reset(); onScenario(it.toInt())
            }
        },
        visualContent = {
            BoundaryCurriculumScene(scenario.values, scenes, sceneIdentity, steps, index, generation, resetEpoch,
                playback.isPlaying, playback.isCompleted, viewport)
        },
        detailsContent = { StepsCard("Boundary search", explanations[index], index, steps.size, playback.isCompleted) }
    )
}
