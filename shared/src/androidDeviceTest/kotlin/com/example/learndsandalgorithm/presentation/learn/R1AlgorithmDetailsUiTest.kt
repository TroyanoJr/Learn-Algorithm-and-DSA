package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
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
class R1AlgorithmDetailsUiTest {
    @Test fun coinChangeAllSteps() = verify(listOf(GreedyCoinChangeTrace.createTrace()),
        { listOf(it.explanation, it.badgeText, "Sort: O(D log D)\nScan: O(D + K)") }, { it.explanation }, "GREEDY DECISION")
        { steps, index -> R1GreedyCoinDetails(steps, index) }

    @Test fun counterexamplesAllSteps() = verify(listOf(GreedyCounterexamplesTrace.createTrace()),
        { listOf(it.explanation, it.badgeText, "Proof by Counterexample") }, { it.explanation }, "GREEDY PROOF VERDICT")
        { steps, index -> R1GreedyCounterexampleDetails(steps, index) }

    @Test fun activitySelectionAllSteps() = verify(listOf(ActivitySelectionTrace.createTrace()),
        { listOf(it.explanation, it.badgeText, "Complexity: O(N log N)") }, { it.explanation }, "GREEDY DECISION")
        { steps, index -> R1ActivitySelectionDetails(steps, index, emptyList()) }

    @Test fun nestedIterationAllSteps() = verify(listOf(NestedIterationTrace.createTrace()),
        { listOf(it.explanation, it.badgeText, "Complexity: O(M × N) Time, O(1) Auxiliary Space") }, { it.explanation }, "NESTED LOOP DECISION")
        { steps, index -> R1NestedIterationDetails(steps, index) }

    @Test fun recursionAllSteps() = verify(listOf(RecursionFundamentalsTrace.createTrace()),
        { listOf(it.explanation, it.badgeText, "Complexity: O(N) Time, O(N) Stack Space") }, { it.explanation }, "RECURSION DECISION")
        { steps, index -> R1RecursionFundamentalsDetails(steps, index) }

    @Test fun naiveMatchingAllSteps() = verify(listOf(NaiveStringMatchingTrace.stepsForNaiveMatch()),
        { listOf(it.explanation, it.badgeText) + naiveStringMatchingComplexityLines(it.pattern) }, { it.explanation }, "CURRENT STEP")
        { steps, index -> R1NaiveMatchingDetails(steps, index) }

    private fun <T> verify(
        scenarios: List<List<T>>, expected: (T) -> List<String>, explanation: (T) -> String,
        heading: String, viewportHeight: Int = 224, expectedExplanationSize: TextUnit? = null,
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
                (listOf("Steps · ${i + 1} / ${steps.size}", heading) + expected(step)).distinct().forEach { text ->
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
