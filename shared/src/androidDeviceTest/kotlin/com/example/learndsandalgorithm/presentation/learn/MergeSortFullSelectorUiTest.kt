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
        val sequence = MergeSortFullPlayback.stepsFor(trace, FullMergePlaybackMode.STANDARD).map { it.traceStep }
        var paneHeight by mutableStateOf(600.dp)
        var measuredDensity: Density = Density(1f)
        setContent {
            measuredDensity = LocalDensity.current
            Box(Modifier.width(360.dp).height(paneHeight).testTag("full-merge-density-panel")) {
                MergeSortFullDetailsAndStepsContent(sequence.first(), sequence, 0, sequence.size,
                    FullMergePlaybackMode.STANDARD, {})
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

    @Test fun operationPositionRemainsStableAcrossBothPlaybackModesWhenTheSequenceFits() = runComposeUiTest {
        val trace = MergeSortFullTrace.stepsForFullSort()
        val sequences = FullMergePlaybackMode.entries.associateWith { selected ->
            MergeSortFullPlayback.stepsFor(trace, selected).map { it.traceStep }
        }
        var mode by mutableStateOf(FullMergePlaybackMode.STANDARD)
        var index by mutableIntStateOf(0)
        setContent {
            val sequence = sequences.getValue(mode)
            Box(Modifier.width(360.dp).height(600.dp)) {
                MergeSortFullDetailsAndStepsContent(sequence[index], sequence, index, sequence.size, mode, { mode = it })
            }
        }
        FullMergePlaybackMode.entries.forEach { selected ->
            val sequence = sequences.getValue(selected)
            runOnIdle { index = 0; mode = selected }
            var firstY: Float? = null
            val positions = listOf(0, sequence.size / 2, sequence.lastIndex).distinct()
            (positions + positions.asReversed().drop(1)).forEach { stepIndex ->
                runOnIdle { index = stepIndex }
                onNodeWithText(sequence[stepIndex].explanation).assertIsDisplayed()
                val heading = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle {
                    val y = heading.positionInRoot.y
                    if (firstY == null) firstY = y else assertTrue(abs(y - firstY!!) <= 1f, "mode=$selected step=$stepIndex y=$y first=$firstY")
                }
            }
        }
    }

    @Test fun inlineSelectorRetainsBothModesAndDoesNotOverlapItsHeading() = runComposeUiTest {
        val step = MergeSortFullTrace.stepsForFullSort().first()
        var mode by mutableStateOf(FullMergePlaybackMode.STANDARD)
        setContent {
            Box(Modifier.width(320.dp).height(400.dp)) {
                MergeSortFullDetailsAndStepsContent(step, listOf(step), 0, 1, mode, { mode = it })
            }
        }
        onNodeWithText("Standard").assertIsDisplayed()
        onNodeWithText("Detailed").assertIsDisplayed()
        val heading = onNodeWithText("PLAYBACK DETAIL", useUnmergedTree = true).fetchSemanticsNode()
        val standard = onNodeWithText("Standard", useUnmergedTree = true).fetchSemanticsNode()
        val detailed = onNodeWithText("Detailed", useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            assertTrue(heading.positionInRoot.x + heading.size.width <= standard.positionInRoot.x)
            assertTrue(standard.positionInRoot.x + standard.size.width <= detailed.positionInRoot.x)
            assertTrue(heading.positionInRoot.y < standard.positionInRoot.y + standard.size.height &&
                standard.positionInRoot.y < heading.positionInRoot.y + heading.size.height)
        }
        onNodeWithText("Detailed").performClick()
        runOnIdle { assertEquals(FullMergePlaybackMode.DETAILED, mode) }
        onNodeWithText("Standard").performClick()
        runOnIdle { assertEquals(FullMergePlaybackMode.STANDARD, mode) }
    }
}
