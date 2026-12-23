package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DijkstraStructuredUiTest {
    @Test
    fun allDistancesPredecessorsQueueAndExplanationsRemainWithinPanel() = runComposeUiTest {
        val steps = DijkstraTrace.stepsForDijkstra()
        val scenes = GraphSceneBuilder.buildDijkstraScenes(steps)
        var index by mutableIntStateOf(0)
        var observation: StructuredAllocationObservation? = null
        setContent {
            val viewport = rememberVisualizerCanvasState()
            val base = dijkstraStructuredDetails(steps, scenes, index, 0)
            val details = VisualizerStructuredDetails(base.identity, base.stepCount, base.currentStep,
                base.minimumWidthsPx, base.reusableTrial, base.sceneFits, fallbackDensity = base.fallbackDensity,
                sceneIdentity = base.sceneIdentity,
                observe = { observation = it }) { step, mode, trial ->
                Column(Modifier.fillMaxWidth().testTag("dijkstra-panel")) { base.panel(step, mode, trial) }
            }
            Box(Modifier.fillMaxWidth().height(240.dp).testTag("dijkstra-body")) {
                StructuredVisualizerRow(Modifier.fillMaxSize(), 0.55f, 12.dp, details, {
                    GraphSceneRenderer(scenes[index], nodeClearanceDp = 36f, modifier = Modifier.fillMaxSize(),
                        viewportState = viewport, sequence = scenes)
                }, detailsScrollable = false)
            }
        }
        val failures = mutableListOf<String>()
        for (stepIndex in steps.indices) {
            runOnIdle { index = stepIndex }
            runOnIdle {
                if (observation?.reason != "valid") failures += "step=$stepIndex allocation=$observation"
            }
            val body = onAllNodes(hasTestTag("dijkstra-body"), useUnmergedTree = true).fetchSemanticsNodes().single()
            val panels = onAllNodes(hasTestTag("dijkstra-panel"), useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.layoutInfo.isPlaced }
            if (panels.size != 1) { failures += "step=$stepIndex body=${body.size} panels=${panels.size}"; continue }
            val panel = panels.single()
            val step = steps[stepIndex]
            val required = (listOf(step.explanation, step.badgeText, "TENTATIVE DISTANCE & PREDECESSOR TABLE:", "MIN PRIORITY QUEUE:") +
                step.distances.flatMap { (vertex, value) -> listOf("$vertex: ${value ?: "∞"}", "pred: ${step.predecessors[vertex] ?: "—"}") } +
                step.priorityQueue.map { "(${it.first}, ${it.second})" }).groupingBy { it }.eachCount()
            for ((text, expectedCount) in required) {
                val nodes = onAllNodes(hasAnyAncestor(hasTestTag("dijkstra-panel")) and hasText(text), useUnmergedTree = true)
                    .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
                if (nodes.size < expectedCount) { failures += "step=$stepIndex body=${body.size} panel=${panel.size} text=$text expected=$expectedCount nodes=${nodes.size}"; continue }
                runOnIdle {
                    for (node in nodes) {
                        val layouts = mutableListOf<TextLayoutResult>()
                        val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                        val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                        if (!obtained || layouts.size != 1 || node.size.height <= 0 || node.size.width <= 0 ||
                            visible.width < node.size.width || visible.height < node.size.height ||
                            layouts.single().lineCount == 0 || layouts.single().getLineEnd(layouts.single().lineCount - 1) < text.length) {
                            failures += "step=$stepIndex body=${body.size} panel=${panel.size} text=$text size=${node.size} visible=$visible"
                        }
                    }
                }
            }
            // Repeated predecessor labels must still appear under their own vertex,
            // not merely somewhere in the panel.
            for ((vertex, value) in step.distances) {
                val distanceText = "$vertex: ${value ?: "∞"}"
                val predecessorText = "pred: ${step.predecessors[vertex] ?: "—"}"
                val distanceNodes = onAllNodes(hasAnyAncestor(hasTestTag("dijkstra-panel")) and hasText(distanceText),
                    useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
                val predecessorNodes = onAllNodes(hasAnyAncestor(hasTestTag("dijkstra-panel")) and hasText(predecessorText),
                    useUnmergedTree = true).fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
                if (distanceNodes.size != 1) continue
                runOnIdle {
                    val distance = distanceNodes.single()
                    val center = distance.positionInRoot.x + distance.size.width / 2f
                    val associated = predecessorNodes.any { predecessor ->
                        kotlin.math.abs(predecessor.positionInRoot.x + predecessor.size.width / 2f - center) <= 2f &&
                            predecessor.positionInRoot.y >= distance.positionInRoot.y + distance.size.height
                    }
                    if (!associated) failures += "step=$stepIndex vertex=$vertex predecessor=$predecessorText has no aligned cell"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
