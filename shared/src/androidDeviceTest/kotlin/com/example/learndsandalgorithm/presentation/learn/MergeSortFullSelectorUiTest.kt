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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class MergeSortFullSelectorUiTest {
    @Test fun cachedTextMeasurementMatchesRealFontsAcrossScaleChanges() = runComposeUiTest {
        var fontScale by mutableStateOf(1f)
        var cachedHeight = -1
        var directHeight = -1
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                val measurer = rememberTextMeasurer()
                val cache = androidx.compose.runtime.remember(fontScale, measurer) { VisualizerMeasurementCache() }
                val cached = cache.textHeight(measurer, "Complete current-step explanation", TextStyle(fontSize = 14.sp), 180)
                val direct = measurer.visualizerTextHeight("Complete current-step explanation", TextStyle(fontSize = 14.sp), 180)
                SideEffect { cachedHeight = cached; directHeight = direct }
            }
        }
        for (scale in listOf(1f, 1.5f, 1f)) {
            runOnIdle { fontScale = scale }
            runOnIdle { assertTrue(cachedHeight > 0 && cachedHeight == directHeight, "fontScale=$scale") }
        }
    }

    @Test fun productionPlaybackRunsAnimatedTraceAndHandlesControlsAtBothFontScales() = runComposeUiTest {
        var fontScale by mutableStateOf(1f)
        val speed = VisualizerSpeedState(1f)
        mainClock.autoAdvance = false
        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale),
                LocalAutoExpandVisualizer provides false,
                LocalVisualizerSpeed provides speed
            ) { MergeSortFullVisualizationCard() }
        }
        val count = MergeSortFullTrace.stepsForFullSort().size
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open full merge sort visualizer", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        for (scale in listOf(1f, 1.5f)) {
            runOnIdle { fontScale = scale; speed.multiplier = 1f }
            mainClock.advanceTimeBy(100)
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(100)
            val divideIndex = MergeSortFullTrace.stepsForFullSort().indexOfFirst { it.event == FullMergeEvent.DIVIDE }
            repeat(divideIndex - 1) {
                onNodeWithContentDescription("Next step").performClick()
                mainClock.advanceTimeBy(700)
            }
            onNodeWithContentDescription("Next step").performClick()
            mainClock.advanceTimeBy(120)
            val early = onNodeWithTag("merge-full-scene").captureToImage().toPixelMap()
            mainClock.advanceTimeBy(250)
            val later = onNodeWithTag("merge-full-scene").captureToImage().toPixelMap()
            assertTrue(early.width == later.width && early.height == later.height)
            assertTrue((0 until early.height).any { y -> (0 until early.width).any { x -> early[x, y] != later[x, y] } },
                "divide animation must change the rendered scene at scale=$scale")
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithContentDescription("Start playback").performClick()
            mainClock.advanceTimeBy(1250)
            onNodeWithText("Steps · 2 / $count").assertIsDisplayed()
            onNodeWithContentDescription("Pause playback").performClick()
            mainClock.advanceTimeBy(300)
            onNodeWithText("Steps · 2 / $count").assertIsDisplayed()
            onNodeWithContentDescription("Start playback").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithContentDescription("Pause playback").performClick()
            mainClock.advanceTimeBy(50)
            onNodeWithContentDescription("Previous step").performClick()
            mainClock.advanceTimeBy(150)
            onNodeWithContentDescription("Next step").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithContentDescription("Previous step").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithContentDescription("Next step").performClick()
            for ((current, next) in listOf("1x" to "0.5x · Slow", "0.5x" to "1x · Normal",
                "1x" to "1.5x · Fast", "1.5x" to "2x · Faster")) {
                onNodeWithText(current).performClick()
                mainClock.advanceTimeBy(50)
                onNodeWithText(next).performClick()
                mainClock.advanceTimeBy(50)
            }
            mainClock.advanceTimeBy(800)
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithText("2x").performClick()
            mainClock.advanceTimeBy(50)
            onNodeWithText("1x · Normal").performClick()
            mainClock.advanceTimeBy(50)
            onNodeWithContentDescription("Start playback").performClick()
            // Virtual time exercises the production animation; it is not a real FPS benchmark.
            for (step in 2..count) {
                var reached = false
                repeat(20) {
                    if (!reached) {
                        mainClock.advanceTimeBy(160)
                        reached = onAllNodesWithText("Steps · $step / $count").fetchSemanticsNodes().isNotEmpty()
                    }
                }
                assertTrue(reached, "Playback must visit step=$step scale=$scale")
                onNodeWithText("Steps · $step / $count").assertIsDisplayed()
            }
            mainClock.advanceTimeBy(750)
            onNodeWithText("Steps · $count / $count").assertIsDisplayed()
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithText("Steps · 1 / $count").assertIsDisplayed()
        }
        onNodeWithContentDescription("Next step").performClick()
        mainClock.advanceTimeBy(100)
        onNodeWithText("Close", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open full merge sort visualizer", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        onNodeWithText("Steps · 1 / $count").assertIsDisplayed()
    }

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
            var envelope: Pair<Int, Int>? = null
            var identity: Any? = null
            for (step in listOf(0, 12, 36, sequence.lastIndex, 0)) {
                runOnIdle { fontScale = scale; index = step }
                val node = onNodeWithTag("merge-scene-fit").assertIsDisplayed().fetchSemanticsNode()
                runOnIdle {
                    val measured = owner.viewportMeasurements.values.single()
                    val scene = owner.scenes.values.single()
                    assertTrue(measured.viewport == node.size, "step=$step fontScale=$scale")
                    assertTrue(!measured.hasUserInteracted)
                    assertTrue(scene.stableAllocationIdentity)
                    val size = scene.widthPx to scene.heightPx
                    if (envelope == null) { envelope = size; identity = scene.sequenceIdentity }
                    assertTrue(envelope == size && identity == scene.sequenceIdentity,
                        "allocation envelope must not change with step=$step fontScale=$scale")
                    assertTrue(scene.sequenceIdentity == measured.sequenceIdentity)
                    if (step == 0) assertTrue(measured.content.height < scene.heightPx,
                        "actual early stage must not use the full allocation envelope for drawing")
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
