package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RecursionTradeoffsTheoryUiTest {
    @Test
    fun allPlaybackStepsShowCompleteOperationAndComparisonWithoutScrolling() = runComposeUiTest {
        val steps = RecursionTradeoffsTrace.createTrace()
        var index by mutableStateOf(0)
        setContent {
            val scroll = rememberScrollState()
            Box(Modifier.width(240.dp).height(240.dp).testTag("recursion-viewport")) {
                RecursionTradeoffsDetailsAndStepsContent(steps, steps[index], index, steps.size, 1f, scroll)
            }
        }
        steps.forEachIndexed { i, step ->
            runOnIdle { index = i }
            val expected = listOf("Steps · ${i + 1} / ${steps.size}", step.explanation,
                "CURRENT OPERATION", recursionCompactOperation(step), "AUXILIARY-SPACE COMPARISON") +
                recursionTheorySections.map { recursionInlineTheoryText(it).text }
            expected.distinct().forEach { text ->
                val node = onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                val viewport = onNodeWithTag("recursion-viewport", useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle {
                    val visible = viewport.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    val layouts = mutableListOf<TextLayoutResult>()
                    val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                    assertTrue(visible.width + 1f >= node.size.width && visible.height + 1f >= node.size.height, "clipped: $i $text")
                    assertTrue(obtained && layouts.size == 1 && layouts.single().lineCount > 0 &&
                        layouts.single().getLineEnd(layouts.single().lineCount - 1) >= text.length, "incomplete: $text")
                }
            }
            val panel = onNodeWithTag("compact-tradeoff-details", useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle { assertTrue(!panel.config.contains(SemanticsActions.ScrollBy), "step $i scroll") }
        }
    }

    @Test
    fun standaloneComparisonRetainsEveryEducationalFact() = runComposeUiTest {
        setContent {
            RecursionTradeoffsTheoryRegion(rememberScrollState(), 1f,
                Modifier.width(320.dp).height(160.dp))
        }
        listOf("ITERATION · O(1)", "RECURSION · O(N)", "RESULT", "JVM NOTE",
            "Reuses the accumulator and loop index.",
            "Active calls allocate stack frames, released on return.",
            "Same sum, different memory.",
            "No general tail-call optimization; frames remain until return.").forEach {
            onNodeWithText(it, substring = true).assertIsDisplayed()
        }
        val panel = onNodeWithTag("compact-tradeoff-details", useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle { assertTrue(!panel.config.contains(SemanticsActions.ScrollBy)) }
    }
}
