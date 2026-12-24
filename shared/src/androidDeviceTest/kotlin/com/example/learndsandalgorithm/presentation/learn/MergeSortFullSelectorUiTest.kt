package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MergeSortFullSelectorUiTest {
    @Test fun allStepsKeepNaturalEducationalContentVisibleAtNormalAndEnlargedFonts() = runComposeUiTest {
        val sequence = MergeSortFullTrace.stepsForFullSort()
        var index by mutableIntStateOf(0)
        var fontScale by mutableStateOf(1f)
        var pixelDensity = 1f
        lateinit var measurer: TextMeasurer
        setContent {
            val density = LocalDensity.current
            pixelDensity = density.density
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                val currentMeasurer = rememberTextMeasurer()
                SideEffect { measurer = currentMeasurer }
                Box(Modifier.width(280.dp).height(224.dp).testTag("merge-details")) {
                    MergeSortFullDetailsAndStepsContent(sequence[index], sequence, index, sequence.size)
                }
            }
        }
        listOf(1f, 1.5f).forEach { scale ->
            runOnIdle { fontScale = scale }
            sequence.indices.forEach { next ->
                runOnIdle { index = next }
                onNodeWithText("Steps · ${next + 1} / ${sequence.size}").assertIsDisplayed()
                onNodeWithText(mergeFullEducationalExplanation(sequence[next])).assertIsDisplayed()
                onNodeWithText("CURRENT OPERATION").assertIsDisplayed()
                onNodeWithText(sequence[next].badgeText).assertIsDisplayed()
                onNodeWithText("TIME: O(N log N)").assertIsDisplayed()
                onNodeWithText("AUXILIARY SPACE: O(N) · N slots").assertIsDisplayed()
                onNodeWithText("Stable: equal keys choose left first.").assertIsDisplayed()
                val explanation = onNodeWithText(mergeFullEducationalExplanation(sequence[next]), useUnmergedTree = true).fetchSemanticsNode()
                val operation = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
                val panel = onNodeWithTag("merge-details", useUnmergedTree = true).fetchSemanticsNode()
                val naturalPanel = onNodeWithTag("r1-data-details", useUnmergedTree = true).fetchSemanticsNode()
                val essential = listOf(
                    "Steps · ${next + 1} / ${sequence.size}", mergeFullEducationalExplanation(sequence[next]), "CURRENT OPERATION", sequence[next].badgeText,
                    "TIME: O(N log N)", "AUXILIARY SPACE: O(N) · N slots",
                    "Stable: equal keys choose left first."
                ).map { it to onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode() }
                runOnIdle {
                    val gap = operation.positionInRoot.y - (explanation.positionInRoot.y + explanation.size.height)
                    assertTrue(gap >= 0f && gap <= 8f * pixelDensity, "step=$next scale=$scale gap=$gap")
                    assertTrue(!naturalPanel.config.contains(SemanticsActions.ScrollBy), "step=$next scale=$scale")
                    assertTrue(panel.size.height > 0)
                    essential.forEach { (expected, node) ->
                        val layouts = mutableListOf<TextLayoutResult>()
                        assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
                        val text = layouts.single()
                        assertR1CompleteText(text, measurer, node, panel, expected,
                            "merge full step=$next scale=$scale", expectedFontScale = scale)
                    }
                }
            }
        }
        onNodeWithText("Standard").assertDoesNotExist()
        onNodeWithText("Detailed").assertDoesNotExist()
    }

    @Test fun productionCanvasReportsFitForRevealedDepthsAndCopyBack() = runComposeUiTest {
        val sequence = MergeSortFullSceneBuilder.build(MergeSortFullTrace.stepsForFullSort())
        val owner = VisualizerRequirementsOwner(hasStableScenario = true)
        var index by mutableIntStateOf(0)
        var fontScale by mutableStateOf(1f)
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalVisualizerSceneRequirements provides owner
            ) {
                Box(Modifier.width(280.dp).height(170.dp).testTag("merge-scene-fit")) {
                    MergeSortFullSceneRenderer(sequence[index], sequence)
                }
            }
        }
        for (scale in listOf(1f, 1.5f)) {
            for (step in listOf(0, 12, 36, sequence.lastIndex, 0)) {
                runOnIdle { fontScale = scale; index = step }
                val node = onNodeWithTag("merge-scene-fit").assertIsDisplayed().fetchSemanticsNode()
                runOnIdle {
                    val measured = owner.viewportMeasurements.values.single()
                    val scene = owner.scenes.values.single()
                    assertTrue(measured.viewport == node.size, "step=$step fontScale=$scale")
                    assertTrue(!measured.hasUserInteracted)
                    assertTrue(scene.widthPx == measured.content.width && scene.heightPx == measured.content.height)
                    val fit = mergeFullCanvasFit(measured.viewport.width.toFloat(), measured.viewport.height.toFloat(),
                        measured.content.width.toFloat(), measured.content.height.toFloat())!!
                    assertTrue(kotlin.math.abs(fit.scale - measured.automaticFitScale) < .0001f)
                    assertTrue(fit.x + fit.scale * measured.content.width <= measured.viewport.width + .001f)
                    assertTrue(fit.y + fit.scale * measured.content.height <= measured.viewport.height + .001f)
                    assertTrue(owner.invalidSceneEnvelopes.isEmpty())
                }
            }
        }
    }
}
