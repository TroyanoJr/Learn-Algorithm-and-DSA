package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class DivideConquerTradeoffsDetailsUiTest {
    @Test
    fun shorterDirectPanelUsesCompactCardWithoutHidingAnalysis() = runComposeUiTest {
        val steps = partitionSplitVisualizerSteps()
        val frames = DivideConquerTradeoffsSceneBuilder.build(steps)
        val phase = tradeoffPlaybackPhases(frames, TradeoffTreeSelection.BALANCED).first()
        val step = steps[phase.semanticStepIndex]
        var paneHeight by mutableStateOf(600.dp)
        var measuredDensity: Density = Density(1f)
        setContent {
            measuredDensity = LocalDensity.current
            val scroll = rememberScrollState()
            Box(Modifier.width(360.dp).height(paneHeight).testTag("tradeoff-density-panel")) {
                DivideConquerTradeoffsDetailsAndStepsContent(step, steps, phase, listOf(phase), 0, 1, scroll)
            }
        }
        onNodeWithText("Details").assertDoesNotExist()
        val initialPanel = onNodeWithTag("tradeoff-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val initialHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val initialMetadata = onNodeWithText("Divide & Conquer Complexity", useUnmergedTree = true).fetchSemanticsNode()
        var initialInset = 0f
        runOnIdle {
            initialInset = initialHeading.positionInRoot.x - initialPanel.positionInRoot.x
            val normalInset = with(measuredDensity) { 12.dp.toPx() }
            assertTrue(abs(initialInset - normalInset) <= 1f, "initial inset=$initialInset normal=$normalInset")
            val requiredPx = initialMetadata.positionInRoot.y + initialMetadata.size.height - initialPanel.positionInRoot.y
            assertTrue(requiredPx > 2f)
            paneHeight = with(measuredDensity) { (requiredPx - 2f).toDp() }
        }
        onNodeWithText("Details").assertDoesNotExist()
        val compactPanel = onNodeWithTag("tradeoff-density-panel", useUnmergedTree = true).fetchSemanticsNode()
        val compactHeading = onNodeWithText("Steps", useUnmergedTree = true).fetchSemanticsNode()
        val compactMetadata = onNodeWithText("Divide & Conquer Complexity", useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            assertTrue(compactHeading.positionInRoot.x - compactPanel.positionInRoot.x < initialInset)
            val visible = compactPanel.layoutInfo.coordinates.localBoundingBoxOf(compactMetadata.layoutInfo.coordinates, clipBounds = true)
            assertTrue(visible.width >= compactMetadata.size.width && visible.height >= compactMetadata.size.height)
        }
    }

    @Test
    fun directAnalysisShowsTheOriginalMetadataWithoutTheDialogControl() = runComposeUiTest {
        val steps = partitionSplitVisualizerSteps()
        val frames = DivideConquerTradeoffsSceneBuilder.build(steps)
        val phase = tradeoffPlaybackPhases(frames, TradeoffTreeSelection.BALANCED).first()
        val step = steps[phase.semanticStepIndex]
        setContent {
            val scroll = rememberScrollState()
            Box(Modifier.width(360.dp).height(600.dp)) {
                DivideConquerTradeoffsDetailsAndStepsContent(step, steps, phase, listOf(phase), 0, 1, scroll)
            }
        }
        onNodeWithText(phase.explanation).assertIsDisplayed()
        onNodeWithText(tradeoffOperationText(phase, step)).assertIsDisplayed()
        onNodeWithText(step.badgeText).assertIsDisplayed()
        onNodeWithText("Divide & Conquer Complexity").assertIsDisplayed()
        onNodeWithText("Details").assertDoesNotExist()
    }

    @Test
    fun scrollingEndsAtCurrentOperationRatherThanTrailingBlankSpace() = runComposeUiTest {
        val steps = partitionSplitVisualizerSteps()
        val frames = DivideConquerTradeoffsSceneBuilder.build(steps)
        val phases = tradeoffPlaybackPhases(frames, TradeoffTreeSelection.BALANCED)
        val phase = phases.first()
        val step = steps[phase.semanticStepIndex]
        setContent {
            val scroll = rememberScrollState()
            androidx.compose.runtime.LaunchedEffect(scroll.maxValue) {
                if (scroll.maxValue > 0) scroll.scrollTo(scroll.maxValue)
            }
            Box(Modifier.width(240.dp).height(80.dp).testTag("tradeoff-viewport")) {
                DivideConquerTradeoffsDetailsAndStepsContent(step, steps, phase, phases, 0, phases.size, scroll)
            }
        }
        waitForIdle()
        val viewport = onNodeWithTag("tradeoff-viewport", useUnmergedTree = true).fetchSemanticsNode()
        val operation = onNodeWithText(tradeoffOperationText(phase, step), useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            val blank = viewport.positionInRoot.y + viewport.size.height -
                (operation.positionInRoot.y + operation.size.height)
            assertTrue(abs(blank) <= 1f, "unexpected trailing blank space: $blank px")
        }
    }
}
