package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class R1DataStructureDetailsUiTest {
    @Test fun linkedIntroduction() = verify(listOf((0 until 3).toList()),
        { step -> listOf(linkedListIntroductionExplanation(step)) }, { step -> linkedListIntroductionExplanation(step) }
    ) { steps, index -> LinkedListIntroductionDetails(index, steps.size, index == steps.lastIndex) }

    @Test fun linkedTraversalAllScenarios() = verify(
        linkedTraversalOptions.map { LinkedListTrace.traversalSteps(it.first) },
        { step -> listOf(step.title, step.explanation, step.result) }, { step -> step.explanation }
    ) { steps, index ->
        val step = steps[index]
        LinkedListTraversalDetails(step.title, step.explanation, step.result, index, steps.size,
            index == steps.lastIndex, steps.map { LinkedDetailsEntry(it.title, it.explanation, it.result) })
    }

    @Test fun linkedRemovalAllScenarios() = verify(
        linkedOperationOptions.map { LinkedListTrace.removalSteps(it.first) },
        { step -> listOf(step.title, step.explanation) }, { step -> step.explanation }
    ) { steps, index ->
        val step = steps[index]
        LinkedListStepsCard(step.title, step.explanation, index, steps.size, index == steps.lastIndex,
            sequence = steps.map { LinkedDetailsEntry(it.title, it.explanation) }, naturalDetails = true)
    }

    @Test fun queueAffectedDemonstrations() = verify(
        listOf(QueueDemonstration.FUNDAMENTALS, QueueDemonstration.IMPLEMENTATIONS, QueueDemonstration.CIRCULAR_BUFFER)
            .map { QueueTrace.stepsFor(it) },
        { step -> listOf(step.explanation, queueOperation(step), "OPERATION RESULT", step.returnedValue ?: "—",
            "Logical front → rear: ${step.values.joinToString(prefix = "[", postfix = "]")}", "size ${step.size} / ${step.capacity}") },
        { step -> step.explanation }
    ) { steps, index ->
        QueueDetailsAndStepsContent(steps[index], steps, index, steps.size, queueOperation(steps[index]), naturalDetails = true)
    }

    @Test fun hashFundamentals() = verify(listOf(HashTableTrace.stepsForFundamentals()),
        { step -> listOf(step.explanation, step.badgeText, "Occupied: ${step.buckets.count { it != null }} / ${step.capacity} buckets", "Capacity: ${step.capacity}") },
        { step -> step.explanation }
    ) { steps, index -> HashTableDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f) }

    @Test fun hashCollisionsBothStrategies() = verify(CollisionStrategy.entries.map { HashTableCollisionTrace.stepsForStrategy(it) },
        { step -> val chaining = step.strategy == CollisionStrategy.SEPARATE_CHAINING
            val occupied = if (chaining) step.chainingBuckets.count { it.isNotEmpty() } else step.linearSlots.count { it != null }
            listOf(step.explanation, step.badgeText, "Occupied buckets: $occupied / ${step.capacity}",
                if (chaining) "Tradeoff: Extra memory for linked nodes" else "Tradeoff: Primary clustering risk") },
        { step -> step.explanation }
    ) { steps, index -> HashTableCollisionDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f, compact = true) }

    @Test fun collisionLandscapeCardNormalFont() = verifyCollisionLandscapeCard(1f)
    @Test fun collisionLandscapeCardEnlargedFont() = verifyCollisionLandscapeCard(1.5f)

    private fun verifyCollisionLandscapeCard(expectedFontScale: Float) = runComposeUiTest {
        val scenarios = CollisionStrategy.entries.map { HashTableCollisionTrace.stepsForStrategy(it) }
        var scenario by mutableStateOf(0)
        var index by mutableStateOf(0)
        var widthDp by mutableStateOf(216)
        var heightDp by mutableStateOf(196)
        lateinit var measurer: TextMeasurer
        var fontScale = 0f
        setContent {
            val currentMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            SideEffect { measurer = currentMeasurer; fontScale = density.fontScale }
            val steps = scenarios[scenario]
            Box(Modifier.width(widthDp.dp).height(heightDp.dp).background(VisualizerDarkCardBgColor)) {
                CollisionLandscapeDetailsPanel(steps[index], steps, index, Modifier.fillMaxSize())
            }
        }
        runOnIdle { assertEquals(expectedFontScale, fontScale, "Use actual emulator font scale") }
        val viewports = listOf(216 to 196, 236 to 224, 260 to 224)
        var exercisedScroll = false
        viewports.forEach { (w, h) ->
            scenarios.forEachIndexed { scenarioIndex, steps ->
                steps.forEachIndexed frame@ { i, step ->
                    if (w != 216 && i != 0 && i != steps.lastIndex) return@frame
                    runOnIdle { widthDp = w; heightDp = h; scenario = scenarioIndex; index = i }
                    val panelNode = onNodeWithTag("collision-details-panel", useUnmergedTree = true).assertIsDisplayed()
                    val panel = panelNode.fetchSemanticsNode()
                    val content = onNodeWithTag("collision-details-content", useUnmergedTree = true).fetchSemanticsNode()
                    val heading = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                    val stepsHeader = onNodeWithText("Steps · ${i + 1} / ${steps.size}", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                    val chaining = step.strategy == CollisionStrategy.SEPARATE_CHAINING
                    val occupied = if (chaining) step.chainingBuckets.count { it.isNotEmpty() } else step.linearSlots.count { it != null }
                    val tradeoff = if (chaining) "Tradeoff: Extra memory for linked nodes" else "Tradeoff: Primary clustering risk"
                    val expected = listOf("CURRENT OPERATION", step.badgeText, "Occupied buckets: $occupied / ${step.capacity}", tradeoff)
                    val context = "${w}x$h scale=$fontScale strategy=${step.strategy} step=$i"
                    runOnIdle {
                        val c = panel.boundsInRoot; val inner = content.boundsInRoot
                        assertTrue(!content.config.contains(SemanticsActions.ScrollBy), "Operation should remain visible: $context")
                        assertTrue(kotlin.math.abs(inner.left - c.left) <= 1f && kotlin.math.abs(c.right - inner.right) <= 1f &&
                            kotlin.math.abs(inner.top - c.top) <= 1f && kotlin.math.abs(c.bottom - inner.bottom) <= 1f,
                            "Open panel must not introduce card insets: $context")
                        assertTrue(stepsHeader.boundsInRoot.bottom <= heading.boundsInRoot.top, "Sections overlap: $context")
                    }
                    if (i == 0) {
                        val pixels = panelNode.captureToImage().toPixelMap()
                        // The heading is short and starts at the left. At the top-right,
                        // an open panel must reveal the same background as its parent.
                        val right = pixels.width - 1
                        val y = (stepsHeader.boundsInRoot.height / 2f).toInt().coerceIn(0, pixels.height - 1)
                        for (x in listOf(right, (right - pixels.width / 16).coerceAtLeast(0), (right - pixels.width / 8).coerceAtLeast(0))) {
                            val color = pixels[x, y]
                            assertTrue(kotlin.math.abs(color.red - VisualizerDarkCardBgColor.red) < 0.008f &&
                                kotlin.math.abs(color.green - VisualizerDarkCardBgColor.green) < 0.008f &&
                                kotlin.math.abs(color.blue - VisualizerDarkCardBgColor.blue) < 0.008f,
                                "Panel must inherit the visualizer background, not paint a card: $context pixel=$color")
                        }
                    }
                    expected.forEach { text ->
                        val node = onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                        runOnIdle {
                            val layouts = mutableListOf<TextLayoutResult>()
                            assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true && layouts.size == 1)
                            assertR1CompleteText(layouts.single(), measurer, node, content, text, context, expectedFontScale)
                        }
                    }
                    val explanation = onNodeWithText(step.explanation, useUnmergedTree = true).fetchSemanticsNode()
                    val scroll = onAllNodesWithTag("collision-steps-scroll", useUnmergedTree = true).fetchSemanticsNodes()
                    var hasOverflow = false
                    runOnIdle {
                        assertTrue(explanation.boundsInRoot.bottom <= heading.boundsInRoot.top + 1f,
                            "Explanation overlaps Current Operation: $context")
                        val layouts = mutableListOf<TextLayoutResult>()
                        assertTrue(explanation.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true && layouts.size == 1)
                        val layout = layouts.single()
                        assertEquals(step.explanation, layout.layoutInput.text.toString())
                        val last = layout.lineCount - 1
                        val details = "$context text=[${step.explanation}] size=${layout.size} " +
                            "constraints=${layout.layoutInput.constraints} lines=${layout.lineCount} " +
                            "widthOverflow=${layout.didOverflowWidth} heightOverflow=${layout.didOverflowHeight} " +
                            "lineEnd=${if (last >= 0) layout.getLineEnd(last) else -1} expected=${step.explanation.length}"
                        assertTrue(last >= 0 && !layout.didOverflowHeight && !layout.didOverflowWidth &&
                            layout.getLineEnd(last) == step.explanation.length, "Explanation layout incomplete: $details")
                        assertTrue((0..last).all { line ->
                            !layout.isLineEllipsized(line) && layout.getLineLeft(line) >= -1f &&
                                layout.getLineRight(line) <= layout.size.width + 1f &&
                                layout.getLineTop(line) >= -1f && layout.getLineBottom(line) <= layout.size.height + 1f
                        }, "Explanation glyph bounds incomplete: $details")
                        val viewport = scroll.single()
                        val range = viewport.config[SemanticsProperties.VerticalScrollAxisRange]
                        assertTrue(range.value() <= 1f, "Scroll did not reset: $details")
                        hasOverflow = range.maxValue() > 0f
                        if (!hasOverflow) {
                            assertR1CompleteText(layout, measurer, explanation, content, step.explanation, context, expectedFontScale)
                        } else {
                            val coordinates = explanation.layoutInfo.coordinates
                            val raw = viewport.layoutInfo.coordinates.localBoundingBoxOf(coordinates, clipBounds = false)
                            val visible = viewport.layoutInfo.coordinates.localBoundingBoxOf(coordinates, clipBounds = true)
                            assertTrue(visible.top <= raw.top + layout.getLineTop(0) + 1f &&
                                visible.bottom >= raw.top + layout.getLineBottom(0) - 1f,
                                "First explanation line not visible: $details")
                            assertTrue(raw.top + layout.getLineBottom(last) - range.maxValue() <= viewport.size.height + 1f,
                                "Explanation end outside scroll range: $details")
                        }
                    }
                    if (hasOverflow && !exercisedScroll) {
                        val viewport = scroll.single()
                        runOnIdle { assertTrue(viewport.config[SemanticsActions.ScrollBy].action?.invoke(0f, 100000f) == true) }
                        runOnIdle {
                            val range = viewport.config[SemanticsProperties.VerticalScrollAxisRange]
                            assertTrue(range.value() >= range.maxValue() - 1f, "Cannot reach explanation end: $context")
                            val layouts = mutableListOf<TextLayoutResult>()
                            assertTrue(explanation.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true && layouts.size == 1)
                            val result = layouts.single()
                            val raw = viewport.layoutInfo.coordinates.localBoundingBoxOf(explanation.layoutInfo.coordinates, clipBounds = false)
                            val visible = viewport.layoutInfo.coordinates.localBoundingBoxOf(explanation.layoutInfo.coordinates, clipBounds = true)
                            val last = result.lineCount - 1
                            assertTrue(visible.top <= raw.top + result.getLineTop(last) + 1f &&
                                visible.bottom >= raw.top + result.getLineBottom(last) - 1f,
                                "Final explanation line clipped at scroll end: $context")
                        }
                        exercisedScroll = true
                    }
                }
            }
        }
    }

    @Test fun hashApplicationsAllScenarios() = verify(
        ApplicationScenario.entries.map { HashTableApplicationsTrace.stepsForScenario(it) },
        { step -> listOf(step.explanation, step.badgeText, "SCENARIO RESULT", when (step.scenario) {
            ApplicationScenario.FREQUENCY_COUNTER -> "Expected O(1) per update; O(n) total"
            ApplicationScenario.RANGE_QUERY_COMPARISON -> "Rule: Use BST for range queries & order"
            ApplicationScenario.MUTABLE_KEY_PITFALL -> "Keep hash/equality fields stable"
        }) },
        { step -> step.explanation }, viewportHeight = 180, expectedExplanationSize = 11.sp
    ) { steps, index -> HashTableApplicationsDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f) }

    @Test fun hashApplicationsSelectorOnlyConsumesSceneHeight() = runComposeUiTest {
        setContent {
            HashApplicationLandscapeBody(Modifier.width(340.dp).height(240.dp), 4.dp, 1.2f,
                selector = { ApplicationScenarioSelector(ApplicationScenario.RANGE_QUERY_COMPARISON) {} },
                scene = { Box(Modifier.fillMaxSize()) }, details = { Box(Modifier.fillMaxSize()) })
        }
        val selector = onNodeWithTag("hash-app-selector", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val scene = onNodeWithTag("hash-app-scene", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        val details = onNodeWithTag("hash-app-details", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        runOnIdle {
            val a = selector.boundsInRoot
            val b = scene.boundsInRoot
            val c = details.boundsInRoot
            assertTrue(a.height > 0f && b.height > 0f && c.height > b.height)
            assertTrue(kotlin.math.abs(a.top - c.top) <= 1f, "Details must start at selector top")
            assertTrue(b.top >= a.bottom && b.right <= c.left, "Selector, scene and details must not overlap")
            assertTrue(kotlin.math.abs(b.bottom - c.bottom) <= 1f, "Details must use full body height")
        }
    }

    private fun <T> verify(
        scenarios: List<List<T>>, expected: (T) -> List<String>, explanation: (T) -> String,
        viewportHeight: Int = 224, expectedExplanationSize: TextUnit? = null,
        content: @Composable (List<T>, Int) -> Unit
    ) = runComposeUiTest {
        var scenario by mutableStateOf(0)
        var index by mutableStateOf(0)
        lateinit var measurer: TextMeasurer
        setContent {
            val currentMeasurer = rememberTextMeasurer()
            SideEffect { measurer = currentMeasurer }
            Box(Modifier.width(216.dp).height(viewportHeight.dp).testTag("r1-data-viewport")) {
                content(scenarios[scenario], index)
            }
        }
        scenarios.forEachIndexed { scenarioIndex, steps ->
            var explanationSize: TextUnit? = null
            steps.forEachIndexed { i, step ->
                runOnIdle { scenario = scenarioIndex; index = i }
                val viewport = onNodeWithTag("r1-data-viewport", useUnmergedTree = true).fetchSemanticsNode()
                val panel = onNodeWithTag("r1-data-details", useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle { assertTrue(!panel.config.contains(SemanticsActions.ScrollBy), "scenario=$scenarioIndex step=$i requires scroll") }
                (listOf("Steps · ${i + 1} / ${steps.size}", "CURRENT OPERATION") + expected(step)).distinct().forEach { text ->
                    val node = onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                    runOnIdle {
                        val visible = viewport.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                        val layouts = mutableListOf<TextLayoutResult>()
                        val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                        assertTrue(visible.width + 1f >= node.size.width && visible.height + 1f >= node.size.height,
                            "scenario=$scenarioIndex step=$i clipped: $text")
                        assertTrue(obtained && layouts.size == 1, "scenario=$scenarioIndex step=$i missing layout: $text")
                        assertR1CompleteText(layouts.single(), measurer, node, panel, text, "scenario=$scenarioIndex step=$i")
                        if (text == explanation(step)) {
                            val size = layouts.single().layoutInput.style.fontSize
                            expectedExplanationSize?.let { assertEquals(it, size, "unexpected explanation size") }
                            explanationSize?.let { assertEquals(it, size, "typography changed within scenario=$scenarioIndex") }
                            explanationSize = size
                        }
                    }
                }
            }
        }
    }
}
