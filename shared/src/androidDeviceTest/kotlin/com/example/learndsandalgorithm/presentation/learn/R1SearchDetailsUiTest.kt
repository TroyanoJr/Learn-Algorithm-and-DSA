package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class R1SearchDetailsUiTest {
    @Test
    fun backtrackingFundamentalsAllSteps() {
        val trace = BacktrackingFundamentalsTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("BACKTRACKING DECISION", "Tree: O(2ᴺ) · Output: O(N·2ᴺ)", trace, false)
    }

    @Test
    fun permutationsAllSteps() {
        val trace = PermutationsTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("PERMUTATION DECISION", "Output: O(N·N!)", trace, false)
    }

    @Test
    fun combinationsPruningAllSteps() {
        val trace = CombinationsPruningTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("PRUNING DECISION", "Pruning Optimization", trace, false)
    }

    @Test
    fun nQueensAllSteps() {
        val trace = NQueensTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("N-QUEENS DECISION", "Checks: O(N·N!)", trace, false)
    }

    @Test
    fun gridPathfindingAllSteps() {
        val trace = GridPathfindingTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("GRID PATH DECISION", "Upper Bound: O(4⁽ᴿˣᶜ⁾)", trace, false)
    }

    @Test
    fun backtrackingComplexityAllSteps() {
        val trace = BacktrackingComplexityTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("COMPLEXITY & PRUNING VERDICT", "Pruning Efficiency", trace, false)
    }

    @Test
    fun branchBoundFundamentalsAllSteps() {
        val trace = BranchBoundFundamentalsTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("BRANCH & BOUND DECISION", "Lower Bound Pruning", trace, true)
    }

    @Test
    fun boundsPruningAllSteps() {
        val trace = BoundsPruningTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("PRUNING RULE VERDICT", "Optimistic Bounds", trace, true)
    }

    @Test
    fun bestFirstSearchAllSteps() {
        val trace = BestFirstSearchTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("PRIORITY QUEUE DECISION", "Min-bound first", trace, true)
    }

    @Test
    fun knapsackBranchBoundAllSteps() {
        val trace = KnapsackBranchBoundTrace.createTrace().map { VisualizerTimelineEntry(it.badgeText, it.explanation) }
        verifyPanel("KNAPSACK B&B DECISION", "Fractional Relaxation Bound", trace, true)
    }

    private fun verifyPanel(heading: String, metadata: String,
        trace: List<VisualizerTimelineEntry>, branchBound: Boolean) = runComposeUiTest {
        var index by mutableStateOf(0)
        lateinit var measurer: TextMeasurer
        setContent {
            val currentMeasurer = rememberTextMeasurer()
            SideEffect { measurer = currentMeasurer }
            val step = trace[index]
            Box(Modifier.width(220.dp).height(224.dp).testTag("search-details-viewport")) {
                if (branchBound) BranchBoundResponsiveDetails(heading, step.operation, metadata,
                    step.explanation, index, trace.size, index == trace.lastIndex, Color.Green, trace)
                else BacktrackingDetailsPanel(heading, step.operation, Color.Green, metadata,
                    step.explanation, index, trace.size, index == trace.lastIndex, trace)
            }
        }
        var explanationSize: TextUnit? = null
        trace.forEachIndexed { i, step ->
            runOnIdle { index = i }
            val viewport = onNodeWithTag("search-details-viewport", useUnmergedTree = true).fetchSemanticsNode()
            val panel = onNodeWithTag("r1-search-details", useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle { assertTrue(!panel.config.contains(SemanticsActions.ScrollBy), "$heading/$i requires scroll") }
            listOf("CURRENT OPERATION · $heading", step.operation, metadata,
                "Steps · ${i + 1} / ${trace.size}", step.explanation).distinct().forEach { text ->
                val node = onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                runOnIdle {
                    val visible = viewport.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    val layouts = mutableListOf<TextLayoutResult>()
                    val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                    assertTrue(visible.width + 1f >= node.size.width && visible.height + 1f >= node.size.height,
                        "$heading/$i clipped: $text")
                    assertTrue(obtained && layouts.size == 1, "$heading/$i missing layout: $text")
                    assertR1CompleteText(layouts.single(), measurer, node, panel, text, "$heading/$i")
                    if (text == step.explanation) {
                        val size = layouts.single().layoutInput.style.fontSize
                        explanationSize?.let { assertEquals(it, size, "$heading/$i changed typography during playback") }
                        explanationSize = size
                    }
                }
            }
        }
    }
}
