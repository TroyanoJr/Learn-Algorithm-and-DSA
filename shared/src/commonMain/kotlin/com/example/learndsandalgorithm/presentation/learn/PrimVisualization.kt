package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag

private data class PrimScenario(val name: String, val vertices: Set<String>, val edges: List<PrimEdge>)
private val primDefaultEdges = listOf(PrimEdge("A", "B", 2), PrimEdge("A", "D", 3), PrimEdge("B", "C", 1), PrimEdge("C", "D", 4), PrimEdge("A", "C", 5))
private val primScenarios = listOf(
    PrimScenario("Default graph", setOf("A", "B", "C", "D"), primDefaultEdges),
    PrimScenario("Disconnected vertex", setOf("A", "B", "C", "D", "E"), primDefaultEdges),
    PrimScenario("Equal-weight ties", setOf("A", "B", "C", "D"), primDefaultEdges.map { it.copy(weight = 1) })
)
internal data class PrimSceneGeometry(val width: Float, val height: Float, val positions: Map<String, Pair<Float, Float>>)
internal fun primSceneGeometry(nodeWidth: Float, nodeHeight: Float, weightWidth: Float, weightHeight: Float): PrimSceneGeometry {
    require(listOf(nodeWidth, nodeHeight, weightWidth, weightHeight).all { it.isFinite() && it > 0f })
    val marginX = maxOf(40f, nodeWidth / 2f + 12f)
    val marginY = maxOf(40f, nodeHeight / 2f + 12f)
    val horizontal = maxOf(180f, nodeWidth + 2f * weightWidth + 24f)
    val vertical = maxOf(130f, nodeHeight + 2f * weightHeight + 24f)
    val extra = maxOf(50f, nodeHeight + 12f)
    val bottom = maxOf(20f, nodeHeight / 2f + 8f)
    val positions = mapOf("A" to (marginX to marginY), "B" to (marginX + horizontal to marginY),
        "C" to (marginX + horizontal to marginY + vertical), "D" to (marginX to marginY + vertical),
        "E" to (marginX + horizontal / 2f to marginY + vertical + extra))
    return PrimSceneGeometry(maxOf(260f, 2f * marginX + horizontal), maxOf(240f, marginY + vertical + extra + bottom), positions)
}
private fun edgeName(edge: PrimEdge) = "${edge.a}–${edge.b}(${edge.weight})"

@Composable
internal fun PrimVisualizationCard(title: String) {
    var scenarioIndex by rememberSaveable { mutableStateOf(0) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    if (!autoExpand) ArrayWindowButton("Open Prim visualizer") { expanded = true }
    if (!expanded) return
    val generation = scenarioIndex.coerceIn(primScenarios.indices)
    PrimScenarioModal(title, generation, onScenario = { scenarioIndex = it }, onDismiss = { expanded = false })
}

@Composable
private fun PrimScenarioModal(title: String, scenarioIndex: Int, onScenario: (Int) -> Unit, onDismiss: () -> Unit) {
    val scenario = primScenarios[scenarioIndex]
    val steps = remember(scenario) { PrimCurriculumTrace.generate(scenario.vertices, scenario.edges, "A") }
    val scenes = remember(scenario, steps) { primCurriculumScenes(scenario.vertices, scenario.edges, steps) }
    var transitionEpoch by remember(scenarioIndex) { androidx.compose.runtime.mutableIntStateOf(0) }
    val playback = rememberVisualizerPlaybackState(steps.size, key = scenarioIndex)
    val viewport = rememberVisualizerCanvasState(key = scenarioIndex)
    val descriptions = remember(steps, scenario) { steps.map { step ->
        val next = step.candidates.firstOrNull()
        if (next != null) "Choose ${edgeName(next)}, the lightest edge crossing the visited cut."
        else if (step.visited.size == scenario.vertices.size) "All vertices visited; the minimum spanning tree is complete."
        else "No cut edge remains; the graph is disconnected."
    } }
    val detailFrames = remember(steps, descriptions) { steps.mapIndexed { i, step ->
        CurriculumDetailFrame(
            step.candidates.firstOrNull()?.let { "Choose ${edgeName(it)}" }
                ?: if (step.visited.size == scenario.vertices.size) "MST complete" else "Disconnected graph",
            descriptions[i],
            listOf("Total cost: ${step.total} · Visited: ${step.visited.sorted().joinToString()}",
                "Candidates: ${step.candidates.joinToString { edgeName(it) }.ifEmpty { "none" }}",
                "Selected: ${step.selected.joinToString { edgeName(it) }.ifEmpty { "none" }}")
        )
    } }
    val index = playback.safeStepIndex.coerceIn(steps.indices)
    val details = curriculumStructuredDetails(detailFrames, index, scenes)
    val step = steps[index]
    VisualizerModal(title = title, statusText = "PRIM · START A", isCompleted = playback.isCompleted,
        stepIndex = index, stepCount = steps.size, isPlaying = playback.isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, structuredDetails = details, allocationScenarioKey = scenes,
        detailsScrollable = false, compactGraphChrome = true, fullWidthVisualWeight = 1.2f,
        landscapeBody = curriculumLargeTextLandscapeBody(details),
        portraitBody = curriculumLargeTextPortraitBody(details),
        onReset = { transitionEpoch++; playback.reset(); viewport.reset() }, onPrevious = { playback.previous() }, onNext = { playback.next() },
        onTogglePlayback = { playback.togglePlayback() }, onClose = { transitionEpoch++; playback.reset(); viewport.reset(); onDismiss() },
        topContent = { LinkedListScenarioSelector(primScenarios.mapIndexed { i, s -> i.toString() to s.name }, scenarioIndex.toString()) { playback.reset(); onScenario(it.toInt()) } },
        visualContent = {
            GraphSceneRenderer(scene = scenes[index], modifier = Modifier.fillMaxSize().testTag("curriculum-scene"),
                viewportKey = scenarioIndex, viewportState = viewport, sequence = scenes,
                r2b5Frame = GraphTransitionFrame(index, transitionEpoch),
                r2b5Motions = primAcceptedMotion(steps.getOrNull(index - 1), step))
        },
        detailsContent = { StepsCard("Prim", descriptions[index], index, steps.size, playback.isCompleted) }
    )
}
