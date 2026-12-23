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
import androidx.compose.runtime.mutableStateOf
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
    @Test fun decisionHeaderKeepsStepsPositionAcrossTheProductionSequence() = runComposeUiTest {
        val steps = FractionalKnapsackTrace.createTrace()
        var index by mutableIntStateOf(0)
        var mode by mutableStateOf(DetailsDensity.NORMAL)
        var width by mutableStateOf(360.dp)
        setContent {
            Column(Modifier.width(width).testTag("fractional-stable-header")) {
                FractionalKnapsackDetails(steps[index], GreedySceneTone.ACCENT, index, steps.size,
                    index == steps.lastIndex, mode, steps)
            }
        }
        for (paneWidth in listOf(160.dp, 360.dp)) for (density in DetailsDensity.entries) {
            runOnIdle { width = paneWidth; mode = density; index = 0 }
            var firstY: Float? = null
            for (stepIndex in steps.indices) {
                runOnIdle { index = stepIndex }
                val panel = onAllNodes(hasTestTag("fractional-stable-header"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val heading = onAllNodes(hasAnyAncestor(hasTestTag("fractional-stable-header")) and hasText("Steps"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val badge = onAllNodes(hasAnyAncestor(hasTestTag("fractional-stable-header")) and hasText(steps[stepIndex].badgeText), useUnmergedTree = true).fetchSemanticsNodes().first()
                runOnIdle {
                    val y = heading.positionInRoot.y - panel.positionInRoot.y
                    if (firstY == null) firstY = y else assertTrue(y == firstY, "width=$paneWidth mode=$density step=$stepIndex y=$y first=$firstY")
                    val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(badge.layoutInfo.coordinates, clipBounds = true)
                    assertTrue(visible.width >= badge.size.width && visible.height >= badge.size.height, "width=$paneWidth mode=$density step=$stepIndex")
                }
            }
        }
    }
    @Test
    fun decisionLabelAndBadgeShareRowWhenWidthAllows() = runComposeUiTest {
        val steps = FractionalKnapsackTrace.createTrace()
        val first = steps.first()
        setContent {
            Column(Modifier.width(360.dp).testTag("fractional-wide-details")) {
                FractionalKnapsackDetails(first, GreedySceneTone.ACCENT, 0, steps.size, false)
            }
        }
        val label = onAllNodes(hasAnyAncestor(hasTestTag("fractional-wide-details")) and hasText("GREEDY DECISION"),
            useUnmergedTree = true).fetchSemanticsNodes().single()
        val badge = onAllNodes(hasAnyAncestor(hasTestTag("fractional-wide-details")) and hasText(first.badgeText),
            useUnmergedTree = true).fetchSemanticsNodes().single()
        val complexity = onAllNodes(hasAnyAncestor(hasTestTag("fractional-wide-details")) and hasText("Complexity: O(N log N)"),
            useUnmergedTree = true).fetchSemanticsNodes().single()
        val panel = onAllNodes(hasTestTag("fractional-wide-details"), useUnmergedTree = true).fetchSemanticsNodes().single()
        runOnIdle {
            val labelBottom = label.positionInRoot.y + label.size.height
            val badgeBottom = badge.positionInRoot.y + badge.size.height
            assertTrue(label.positionInRoot.x + label.size.width <= badge.positionInRoot.x)
            assertTrue(label.positionInRoot.y < badgeBottom && badge.positionInRoot.y < labelBottom)
            for (node in listOf(label, badge, complexity)) {
                val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                val results = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) == true)
                val layout = results.single()
                assertTrue(visible.width >= node.size.width && visible.height >= node.size.height)
                assertTrue(layout.lineCount > 0 && layout.getLineEnd(layout.lineCount - 1) == layout.layoutInput.text.length)
            }
        }
    }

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
        var mode by mutableStateOf(DetailsDensity.NORMAL)
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.width(160.dp).testTag("fractional-details")) {
                    FractionalKnapsackDetails(terminal, GreedySceneTone.SELECTED, steps.lastIndex, steps.size, true, mode)
                }
            }
        }
        val failures = mutableListOf<String>()
        for (density in DetailsDensity.entries) {
          runOnIdle { mode = density }
          val panel = onAllNodes(hasTestTag("fractional-details"), useUnmergedTree = true).fetchSemanticsNodes().single()
          for (text in listOf("GREEDY DECISION", terminal.badgeText, terminal.explanation, "Complexity: O(N log N)")) {
            val nodes = onAllNodes(hasAnyAncestor(hasTestTag("fractional-details")) and hasText(text),
                useUnmergedTree = true).fetchSemanticsNodes()
            if (nodes.size != 1) { failures += "mode=$density Expected one node for $text; found ${nodes.size}"; continue }
            runOnIdle {
                val node = nodes.single()
                val results = mutableListOf<TextLayoutResult>()
                val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results) == true
                if (!obtained || results.size != 1) failures += "mode=$density Missing layout for $text"
                else {
                    val layout = results.single()
                    val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    if (visible.width < node.size.width || visible.height < node.size.height || layout.lineCount == 0 ||
                        layout.getLineEnd(layout.lineCount - 1) < text.length ||
                        layout.getLineEnd(0) - layout.getLineStart(0) <= 1) {
                        failures += "mode=$density Incomplete or narrow terminal text=$text size=${node.size} visible=$visible lines=${layout.lineCount}"
                    }
                }
            }
          }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
