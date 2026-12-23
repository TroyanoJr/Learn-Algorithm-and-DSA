package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class QuickPartitionDetailsUiTest {
    @Test fun shorterPaneTriesInlineMetadataThenACompactCardWithoutHidingMetadata() = runComposeUiTest {
        val steps = QuickSortPartitionTrace.stepsForPartition()
        var paneHeight by mutableStateOf(600.dp)
        var index by mutableIntStateOf(0)
        var measuredDensity: Density = Density(1f)
        setContent {
            measuredDensity = LocalDensity.current
            Box(Modifier.width(360.dp).height(paneHeight).testTag("quick-density-panel")) {
                QuickSortPartitionDetailsAndStepsContent(steps[index], steps, index, steps.size)
            }
        }
        onNodeWithText("Details").assertDoesNotExist()
        val initialPanel = onNodeWithTag("quick-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val initialHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val lastMetadata = onNodeWithText(quickPartitionMetadataLines().last(), useUnmergedTree = true).fetchSemanticsNode()
        var initialInset = 0f
        runOnIdle {
            initialInset = initialHeading.positionInRoot.x - initialPanel.positionInRoot.x
            val normalInset = with(measuredDensity) { 12.dp.toPx() }
            assertTrue(abs(initialInset - normalInset) <= 1f, "initial inset=$initialInset normal=$normalInset")
            val requiredPx = lastMetadata.positionInRoot.y + lastMetadata.size.height - initialPanel.positionInRoot.y
            assertTrue(requiredPx > 2f)
            paneHeight = with(measuredDensity) { (requiredPx - 2f).toDp() }
        }
        onNodeWithText("Details").assertDoesNotExist()
        val inlinePanel = onNodeWithTag("quick-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val inlineHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val inlineFirst = onNodeWithText(quickPartitionMetadataLines().first(), useUnmergedTree = true).fetchSemanticsNode()
        val inlineLast = onNodeWithText(quickPartitionMetadataLines().last(), useUnmergedTree = true).fetchSemanticsNode()
        var shorterInlineHeight = 0.dp
        runOnIdle {
            assertTrue(abs(inlineHeading.positionInRoot.x - inlinePanel.positionInRoot.x - initialInset) <= 1f)
            assertTrue(inlineFirst.positionInRoot.x + inlineFirst.size.width <= inlineLast.positionInRoot.x)
            assertTrue(inlineFirst.positionInRoot.y < inlineLast.positionInRoot.y + inlineLast.size.height &&
                inlineLast.positionInRoot.y < inlineFirst.positionInRoot.y + inlineFirst.size.height)
            for (node in listOf(inlineFirst, inlineLast)) {
                val visible = inlinePanel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
                assertTrue(visible.width >= node.size.width && visible.height >= node.size.height &&
                    layouts.single().getLineEnd(layouts.single().lineCount - 1) == layouts.single().layoutInput.text.length)
            }
            val bottom = maxOf(inlineFirst.positionInRoot.y + inlineFirst.size.height,
                inlineLast.positionInRoot.y + inlineLast.size.height)
            shorterInlineHeight = with(measuredDensity) { (bottom - inlinePanel.positionInRoot.y - 2f).toDp() }
        }
        var operationY: Float? = null
        for (frame in steps.indices) {
            runOnIdle { index = frame }
            onNodeWithText("Details").assertDoesNotExist()
            onNodeWithText(steps[frame].explanation).assertIsDisplayed()
            quickPartitionMetadataLines().forEach { onNodeWithText(it).assertIsDisplayed() }
            val operation = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle {
                if (operationY == null) operationY = operation.positionInRoot.y
                else assertTrue(abs(operation.positionInRoot.y - operationY!!) <= 1f)
            }
        }
        runOnIdle { index = 0; paneHeight = shorterInlineHeight }
        onNodeWithText("Details").assertDoesNotExist()
        val compactPanel = onNodeWithTag("quick-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val compactHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val compactMetadata = onNodeWithText(quickPartitionMetadataLines().last(), useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            assertTrue(compactHeading.positionInRoot.x - compactPanel.positionInRoot.x < initialInset)
            val visible = compactPanel.layoutInfo.coordinates.localBoundingBoxOf(compactMetadata.layoutInfo.coordinates, clipBounds = true)
            assertTrue(visible.width >= compactMetadata.size.width && visible.height >= compactMetadata.size.height)
        }
    }

    @Test fun insufficientHeightRetainsTheExistingFallback() = runComposeUiTest {
        val steps = QuickSortPartitionTrace.stepsForPartition()
        setContent {
            Box(Modifier.width(360.dp).height(100.dp)) {
                QuickSortPartitionDetailsAndStepsContent(steps.first(), steps, 0, steps.size)
            }
        }
        onNodeWithText("Details").assertExists()
    }

    @Test fun directMetadataAndOperationRemainVisibleAndStableAcrossTrace() = runComposeUiTest {
        val steps = QuickSortPartitionTrace.stepsForPartition()
        var index by mutableIntStateOf(0)
        setContent {
            Box(Modifier.width(360.dp).height(600.dp).testTag("quick-details")) {
                QuickSortPartitionDetailsAndStepsContent(steps[index], steps, index, steps.size)
            }
        }
        var firstY: Float? = null
        (steps.indices.toList() + steps.indices.reversed().drop(1)).forEach { stepIndex ->
            runOnIdle { index = stepIndex }
            onNodeWithText(steps[stepIndex].explanation).assertIsDisplayed()
            onNodeWithText(steps[stepIndex].badgeText).assertIsDisplayed()
            quickPartitionMetadataLines().forEach { onNodeWithText(it).assertIsDisplayed() }
            onNodeWithText("Details").assertDoesNotExist()
            val panel = onNodeWithTag("quick-details", useUnmergedTree = true).fetchSemanticsNode()
            val required = listOf(steps[stepIndex].explanation, steps[stepIndex].badgeText) + quickPartitionMetadataLines()
            required.forEach { text ->
                val node = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle {
                    val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    val layouts = mutableListOf<TextLayoutResult>()
                    val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                    assertTrue(visible.width >= node.size.width && visible.height >= node.size.height,
                        "step=$stepIndex text=$text visible=$visible size=${node.size}")
                    assertTrue(obtained && layouts.size == 1 && layouts.single().lineCount > 0 &&
                        layouts.single().getLineEnd(layouts.single().lineCount - 1) >= text.length,
                        "step=$stepIndex incomplete text=$text")
                }
            }
            val heading = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).fetchSemanticsNode()
            runOnIdle {
                val y = heading.positionInRoot.y
                if (firstY == null) firstY = y else assertTrue(abs(y - firstY!!) <= 1f, "step=$stepIndex y=$y first=$firstY")
            }
        }
    }
}
