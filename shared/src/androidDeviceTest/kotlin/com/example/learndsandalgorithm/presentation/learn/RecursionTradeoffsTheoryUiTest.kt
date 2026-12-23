package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RecursionTradeoffsTheoryUiTest {
    @Test fun shorterPanelUsesCompleteInlineComparisonWithoutScrolling() = runComposeUiTest {
        var paneHeight by mutableStateOf(600.dp)
        var measuredDensity: Density = Density(1f)
        setContent {
            measuredDensity = LocalDensity.current
            val scroll = rememberScrollState()
            RecursionTradeoffsTheoryRegion(scroll, 1f,
                Modifier.width(360.dp).height(paneHeight).testTag("recursion-theory-panel"))
        }
        val panel = onNodeWithTag("recursion-theory-panel", useUnmergedTree = true).fetchSemanticsNode()
        val lastBody = onNodeWithText(recursionTheorySections.last().body, useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            val bottomPadding = with(measuredDensity) { 6.dp.roundToPx() }
            val required = lastBody.positionInRoot.y + lastBody.size.height - panel.positionInRoot.y + bottomPadding
            assertTrue(required > 2f)
            paneHeight = with(measuredDensity) { (required - 2f).toDp() }
        }
        val compactPanel = onNodeWithTag("recursion-theory-panel", useUnmergedTree = true).fetchSemanticsNode()
        recursionTheorySections.forEach { section ->
            val text = recursionInlineTheoryText(section).text
            val node = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle {
                val visible = compactPanel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                val layouts = mutableListOf<TextLayoutResult>()
                val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                assertTrue(visible.width >= node.size.width && visible.height >= node.size.height,
                    "clipped inline section: ${section.heading} visible=$visible size=${node.size}")
                assertTrue(obtained && layouts.size == 1 && layouts.single().lineCount > 0 &&
                    layouts.single().getLineEnd(layouts.single().lineCount - 1) >= text.length,
                    "incomplete inline section: ${section.heading}")
            }
        }
    }

    @Test fun comparisonRemainsVisibleWithoutScrollingInAFullHeightPanel() = runComposeUiTest {
        var state: ScrollState? = null
        setContent {
            val scroll = rememberScrollState()
            SideEffect { state = scroll }
            RecursionTradeoffsTheoryRegion(scroll, 1f, Modifier.width(320.dp).height(400.dp))
        }
        listOf("ITERATION · O(1) AUXILIARY SPACE", "RECURSION · O(N) AUXILIARY SPACE",
            "SAME RESULT, DIFFERENT MEMORY", "JVM RECURSION NOTE",
            "One accumulator and loop index are reused on every pass; auxiliary space remains O(1) regardless of N.",
            "Each active recursive call allocates a stack frame. Here stack depth grows with N; frames are released as calls return.",
            "Both compute the same sum using different amounts of auxiliary memory.",
            "The JVM does not generally perform automatic general-purpose tail-call optimization for standard recursive methods; active stack frames remain allocated until their calls return.").forEach {
            onNodeWithText(it, substring = true).assertIsDisplayed()
        }
        val inline = onAllNodesWithText(recursionInlineTheoryText(recursionTheorySections.first()).text,
            useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        if (!inline) runOnIdle { assertEquals(0, state?.maxValue) }
    }
}
