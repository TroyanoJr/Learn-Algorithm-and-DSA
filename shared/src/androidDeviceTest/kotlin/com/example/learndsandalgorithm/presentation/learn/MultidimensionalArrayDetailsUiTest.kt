package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MultidimensionalArrayDetailsUiTest {
    @Test fun landscapeProductionModalFitsAllScenariosAndKeepsOperationStable() = checkLandscapeProductionModal(null)

    @Test fun landscapeProductionModalKeepsEssentialGlyphsCompleteAtEnlargedFontScale() = checkLandscapeProductionModal(1.5f)

    private fun checkLandscapeProductionModal(fontScale: Float?) = runComposeUiTest {
        var observation: MatrixLandscapeObservation? = null
        lateinit var measurer: TextMeasurer
        var actualHostScale = 0f
        val expectedScale = fontScale ?: 1f
        setContent {
            val actualDensity = LocalDensity.current
            val currentMeasurer = rememberTextMeasurer()
            SideEffect { actualHostScale = actualDensity.fontScale; measurer = currentMeasurer }
            CompositionLocalProvider(LocalMatrixLandscapeObserver provides { observation = it }) {
                RenderVisualizerCardForLesson("lesson_arrays_6", "Multidimensional Arrays")
            }
        }
        runOnIdle { assertTrue(actualHostScale == expectedScale, "Set real emulator font_scale=$expectedScale; host=$actualHostScale") }
        onNodeWithText("Open multidimensional array visualizer", substring = true).assertIsDisplayed().performClick()
        val labels = listOf("Element Access", "Row Traversal", "Column Traversal", "Element Update",
            "Row-major Memory Layout", "Column-major Memory Layout")
        var selectedLabel = labels.first()
        fun assertComplete(panel: SemanticsNode, text: String) {
            val node = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle {
                val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true, text)
                val layout = layouts.single()
                assertTrue(visible.width >= node.size.width && visible.height >= node.size.height, "clipped: $text")
                assertR1CompleteText(layout, measurer, node, panel, text, "matrix production dialog", expectedScale)
            }
        }
        MatrixScenario.entries.forEachIndexed { scenarioIndex, scenario ->
            val label = labels[scenarioIndex]
            if (label != selectedLabel) {
                onNodeWithText("$selectedLabel ▾").performClick()
                onNodeWithText(label).performClick()
                selectedLabel = label
            }
            onNodeWithText("$label ▾").assertIsDisplayed()
            val steps = MultidimensionalArrayTrace.steps(scenario)
            var firstY: Float? = null
            val visits = steps.indices.toList() + (steps.lastIndex - 1 downTo 0).toList()
            visits.forEachIndexed { visit, index ->
                if (visit > 0) onNodeWithContentDescription(if (visit < steps.size) "Next step" else "Previous step").performClick()
                val body = onNodeWithTag("matrix-landscape-body", useUnmergedTree = true).fetchSemanticsNode()
                val selector = onNodeWithTag("matrix-scene-selector", useUnmergedTree = true).fetchSemanticsNode()
                val scene = onNodeWithTag("matrix-scene-pane", useUnmergedTree = true).fetchSemanticsNode()
                val panel = onNodeWithTag("matrix-details-pane", useUnmergedTree = true).fetchSemanticsNode()
                val explanationGroup = onNodeWithTag("matrix-explanation", useUnmergedTree = true).fetchSemanticsNode()
                val operationGroup = onNodeWithTag("matrix-operation", useUnmergedTree = true).fetchSemanticsNode()
                val heading = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
                val stepsHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle {
                    val actual = observation
                    assertTrue(actual != null && actual.scenario == scenario && actual.fitted, "scenario=$scenario step=$index allocation=$actual")
                    val allocation = actual!!
                    val required = allocation.requiredAtDetailsWidth!!
                    assertTrue(panel.size.height == body.size.height && panel.size.width == allocation.detailsWidth, "$allocation")
                    assertTrue(scene.size.width == allocation.sceneWidth && scene.positionInRoot.x + scene.size.width <= panel.positionInRoot.x, "$allocation")
                    assertTrue(scene.size.height == body.size.height - selector.size.height - allocation.selectorGap, "$allocation")
                    assertTrue(selector.positionInRoot.y + selector.size.height <= scene.positionInRoot.y, "$allocation")
                    assertTrue(selector.positionInRoot.x + selector.size.width <= scene.positionInRoot.x + scene.size.width, "$allocation")
                    assertTrue(abs(panel.positionInRoot.y - body.positionInRoot.y) <= 1f && panel.positionInRoot.y < scene.positionInRoot.y, "$allocation")
                    assertTrue(required.total <= panel.size.height && explanationGroup.size.height == required.explanation, "$allocation")
                    assertTrue(stepsHeading.size.height == required.stepsHeading && heading.size.height == required.operationHeading, "$allocation")
                    assertTrue(abs(heading.positionInRoot.y - (explanationGroup.positionInRoot.y + explanationGroup.size.height) - required.operationGap) <= 1f, "$allocation")
                    assertTrue(!explanationGroup.config.contains(SemanticsActions.ScrollBy) && !operationGroup.config.contains(SemanticsActions.ScrollBy), "$allocation")
                    val y = heading.positionInRoot.y
                    if (firstY == null) firstY = y else assertTrue(abs(y - firstY!!) <= 1f, "scenario=$scenario step=$index allocation=$allocation")
                }
                val scrollNodes = onAllNodes(hasAnyAncestor(hasTestTag("matrix-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
                runOnIdle { assertTrue(scrollNodes.none { it.config.contains(SemanticsActions.ScrollBy) }, "scenario=$scenario step=$index") }
                val step = steps[index]
                listOf("Steps", step.explanation, "Orange: active · Green: visited · Neutral: unvisited",
                    "${step.visited.size} / ${if (scenario == MatrixScenario.ACCESS || scenario == MatrixScenario.UPDATE) 1 else 6} visited",
                    "CURRENT OPERATION", step.operation).forEach { assertComplete(panel, it) }
            }
            onNodeWithContentDescription("Reset playback").assertIsDisplayed().performClick()
            onNodeWithText(steps.first().explanation, useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test fun accessPlaybackKeepsOperationHeadingAtTheSamePosition() = runComposeUiTest {
        val steps = MultidimensionalArrayTrace.steps(MatrixScenario.ACCESS)
        setContent { RenderVisualizerCardForLesson("lesson_arrays_6", "Multidimensional Arrays") }
        onNodeWithText("Open multidimensional array visualizer", substring = true).assertIsDisplayed().performClick()
        onNodeWithText("Element Access ▾").assertIsDisplayed()
        var firstY: Float? = null
        steps.forEachIndexed { index, step ->
            onNodeWithText(step.explanation, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithText(step.operation, useUnmergedTree = true).assertIsDisplayed()
            val heading = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle {
                val y = heading.positionInRoot.y
                if (firstY == null) firstY = y else assertTrue(abs(y - firstY!!) <= 1f, "step=$index y=$y first=$firstY")
            }
            if (index < steps.lastIndex) onNodeWithContentDescription("Next step").performClick()
        }
        for (index in steps.lastIndex - 1 downTo 0) {
            onNodeWithContentDescription("Previous step").performClick()
            onNodeWithText(steps[index].explanation, useUnmergedTree = true).assertIsDisplayed()
            val heading = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle { assertTrue(abs(heading.positionInRoot.y - firstY!!) <= 1f, "reverse step=$index") }
        }
    }
}
