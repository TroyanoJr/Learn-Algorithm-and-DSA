package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.math.abs

@OptIn(ExperimentalTestApi::class)
class MergeSortFullSelectorUiTest {
    @Test fun shorterPaneTriesInlineMetadataThenACompactCardAndKeepsBufferVisible() = runComposeUiTest {
        val trace = MergeSortFullTrace.stepsForFullSort()
        val sequence = trace
        var paneHeight by mutableStateOf(600.dp)
        var measuredDensity: Density = Density(1f)
        setContent {
            measuredDensity = LocalDensity.current
            Box(Modifier.width(360.dp).height(paneHeight).testTag("full-merge-density-panel")) {
                MergeSortFullDetailsAndStepsContent(sequence.first(), sequence, 0, sequence.size)
            }
        }
        val bufferText = "Auxiliary merge buffer stores up to N occurrences."
        val initialPanel = onNodeWithTag("full-merge-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val initialHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val initialMetadata = onNodeWithText(bufferText, useUnmergedTree = true).fetchSemanticsNode()
        val initialDescendants = onAllNodes(hasAnyAncestor(hasTestTag("full-merge-density-panel")), useUnmergedTree = true).fetchSemanticsNodes()
        var initialInset = 0f
        runOnIdle {
            initialInset = initialHeading.positionInRoot.x - initialPanel.positionInRoot.x
            assertTrue(initialDescendants.none { it.config.contains(SemanticsActions.ScrollBy) }, "fitting panel must expose all essential content directly")
            val normalInset = with(measuredDensity) { 12.dp.toPx() }
            assertTrue(abs(initialInset - normalInset) <= 1f, "initial inset=$initialInset normal=$normalInset")
            val requiredPx = initialMetadata.positionInRoot.y + initialMetadata.size.height - initialPanel.positionInRoot.y
            assertTrue(requiredPx > 2f)
            paneHeight = with(measuredDensity) { (requiredPx - 2f).toDp() }
        }
        val inlinePanel = onNodeWithTag("full-merge-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val inlineHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val time = onNodeWithText("TIME COMPLEXITY: O(N log N)", useUnmergedTree = true).fetchSemanticsNode()
        val space = onNodeWithText("SPACE COMPLEXITY: O(N)", useUnmergedTree = true).fetchSemanticsNode()
        val inlineBuffer = onNodeWithText(bufferText, useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            assertTrue(abs(inlineHeading.positionInRoot.x - inlinePanel.positionInRoot.x - initialInset) <= 1f)
            assertTrue(time.positionInRoot.x + time.size.width <= space.positionInRoot.x)
            assertTrue(time.positionInRoot.y < space.positionInRoot.y + space.size.height &&
                space.positionInRoot.y < time.positionInRoot.y + time.size.height)
            for (node in listOf(time, space, inlineBuffer)) {
                val visible = inlinePanel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
                assertTrue(visible.width >= node.size.width && visible.height >= node.size.height &&
                    layouts.single().getLineEnd(layouts.single().lineCount - 1) == layouts.single().layoutInput.text.length)
            }
            val bottom = inlineBuffer.positionInRoot.y + inlineBuffer.size.height
            paneHeight = with(measuredDensity) { (bottom - inlinePanel.positionInRoot.y - 2f).toDp() }
        }
        val compactPanel = onNodeWithTag("full-merge-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val compactHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val compactMetadata = onNodeWithText(bufferText, useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            assertTrue(compactHeading.positionInRoot.x - compactPanel.positionInRoot.x < initialInset)
            val visible = compactPanel.layoutInfo.coordinates.localBoundingBoxOf(compactMetadata.layoutInfo.coordinates, clipBounds = true)
            assertTrue(visible.width >= compactMetadata.size.width && visible.height >= compactMetadata.size.height)
        }
    }

    @Test fun fullTraceShowsTheCurrentExplanationAndOperation() = runComposeUiTest {
        val sequence = MergeSortFullTrace.stepsForFullSort()
        var index by mutableIntStateOf(0)
        setContent {
            Box(Modifier.width(360.dp).height(600.dp)) {
                MergeSortFullDetailsAndStepsContent(sequence[index], sequence, index, sequence.size)
            }
        }
        listOf(0, sequence.size / 2, sequence.lastIndex, 0).forEach { next ->
            runOnIdle { index = next }
            onNodeWithText(sequence[next].explanation).assertIsDisplayed()
            onNodeWithText(sequence[next].badgeText).assertIsDisplayed()
        }
        onNodeWithText("Standard").assertDoesNotExist()
        onNodeWithText("Detailed").assertDoesNotExist()
    }
}
