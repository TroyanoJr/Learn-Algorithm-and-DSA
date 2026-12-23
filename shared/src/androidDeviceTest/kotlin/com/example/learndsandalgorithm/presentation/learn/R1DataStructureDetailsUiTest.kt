package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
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
