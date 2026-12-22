package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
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
class FractionalKnapsackDetailsUiTest {
    @Test
    fun productionStructuredRowKeepsSceneAndDetailsInsideBody() = runComposeUiTest {
        val steps = FractionalKnapsackTrace.createTrace()
        val presentation = DedicatedFractionalKnapsackSceneBuilder.build(steps)
        var index by mutableIntStateOf(0)
        var observation: StructuredAllocationObservation? = null
        setContent {
            val base = fractionalKnapsackStructuredDetails(steps, presentation, index)
            val details = VisualizerStructuredDetails(base.identity, base.stepCount, base.currentStep,
                base.minimumWidthsPx, base.reusableTrial, base.sceneFits, observe = { observation = it }) { step, mode, trial ->
                Column(Modifier.fillMaxWidth().testTag("fractional-pane")) { base.panel(step, mode, trial) }
            }
            Box(Modifier.fillMaxWidth().height(240.dp).testTag("fractional-body")) {
                StructuredVisualizerRow(Modifier.fillMaxSize(), 1.6f, 12.dp, details, {
                    Box(Modifier.fillMaxSize().testTag("fractional-scene")) {
                        FractionalKnapsackSceneRenderer(presentation, presentation.frames[index])
                    }
                })
            }
        }
        val failures = mutableListOf<String>()
        for (step in steps.indices) {
            runOnIdle { index = step }
            runOnIdle {
                if (observation?.reason != "valid") failures += "step=$step allocation=$observation"
            }
            val body = onAllNodes(hasTestTag("fractional-body"), useUnmergedTree = true).fetchSemanticsNodes().single()
            val scene = onAllNodes(hasTestTag("fractional-scene"), useUnmergedTree = true).fetchSemanticsNodes().single()
            val panels = onAllNodes(hasTestTag("fractional-pane"), useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.layoutInfo.isPlaced }
            if (panels.size != 1) { failures += "step=$step expected one placed panel, found ${panels.size}"; continue }
            runOnIdle {
                val panel = panels.single()
                val bodyRight = body.positionInRoot.x + body.size.width
                if (scene.size.width <= 0 || panel.size.width <= 0 ||
                    scene.positionInRoot.x + scene.size.width > panel.positionInRoot.x ||
                    panel.positionInRoot.x + panel.size.width > bodyRight) {
                    failures += "step=$step body=${body.size} scene=${scene.size} panel=${panel.size}"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test
    fun terminalDetailsKeepBadgeComplexityAndExplanationInsidePanel() = runComposeUiTest {
        val steps = FractionalKnapsackTrace.createTrace()
        val terminal = steps.last()
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.width(160.dp).testTag("fractional-details")) {
                    FractionalKnapsackDetails(terminal, GreedySceneTone.SELECTED, steps.lastIndex, steps.size, true)
                }
            }
        }
        val panel = onAllNodes(hasTestTag("fractional-details"), useUnmergedTree = true).fetchSemanticsNodes().single()
        val failures = mutableListOf<String>()
        for (text in listOf(terminal.badgeText, terminal.explanation, "Complexity: O(N log N)")) {
            val nodes = onAllNodes(hasAnyAncestor(hasTestTag("fractional-details")) and hasText(text),
                useUnmergedTree = true).fetchSemanticsNodes()
            if (nodes.size != 1) { failures += "Expected one node for $text; found ${nodes.size}"; continue }
            runOnIdle {
                val node = nodes.single()
                val results = mutableListOf<TextLayoutResult>()
                val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) == true
                if (!obtained || results.size != 1) failures += "Missing layout for $text"
                else {
                    val layout = results.single()
                    val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    if (visible.width < node.size.width || visible.height < node.size.height || layout.lineCount == 0 ||
                        layout.getLineEnd(layout.lineCount - 1) < text.length ||
                        layout.getLineEnd(0) - layout.getLineStart(0) <= 1) {
                        failures += "Incomplete or narrow terminal text=$text size=${node.size} visible=$visible lines=${layout.lineCount}"
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
