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
class DivideConquerTradeoffsDetailsUiTest {
    @Test
    fun allBalancedAndUnbalancedPhasesFitCompactPanel() = runComposeUiTest {
        val steps = partitionSplitVisualizerSteps()
        val frames = DivideConquerTradeoffsSceneBuilder.build(steps)
        var selection by mutableStateOf(TradeoffTreeSelection.BALANCED)
        var index by mutableStateOf(0)
        setContent {
            val scroll = rememberScrollState()
            val phases = tradeoffPlaybackPhases(frames, selection)
            val phase = phases[index]
            Box(Modifier.width(240.dp).height(240.dp).testTag("tradeoff-viewport")) {
                DivideConquerTradeoffsDetailsAndStepsContent(steps[phase.semanticStepIndex], steps,
                    phase, phases, index, phases.size, scroll)
            }
        }
        TradeoffTreeSelection.entries.forEach { candidate ->
            val phases = tradeoffPlaybackPhases(frames, candidate)
            phases.forEachIndexed { i, phase ->
                runOnIdle { index = i; selection = candidate }
                val step = steps[phase.semanticStepIndex]
                val expected = buildList {
                    add("Steps · ${i + 1} / ${phases.size}")
                    add(phase.explanation)
                    add("CURRENT OPERATION")
                    add(tradeoffOperationText(phase, step))
                    val analysis = tradeoffPhaseAnalysisText(phase, step)
                    if (phase.kind != TradeoffPlaybackPhaseKind.COMPLETE || analysis != null) {
                        add(tradeoffMetadataLines(step).first())
                        if (phase.kind != TradeoffPlaybackPhaseKind.COMPLETE) add(step.badgeText)
                        analysis?.let { add(it) }
                    }
                }
                expected.distinct().forEach { text ->
                    val node = onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                    val viewport = onNodeWithTag("tradeoff-viewport", useUnmergedTree = true).fetchSemanticsNode()
                    runOnIdle {
                        val visible = viewport.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                        val layouts = mutableListOf<TextLayoutResult>()
                        val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                        assertTrue(visible.width + 1f >= node.size.width && visible.height + 1f >= node.size.height, "clipped: $candidate/$i $text")
                        assertTrue(obtained && layouts.size == 1 && layouts.single().lineCount > 0 &&
                            layouts.single().getLineEnd(layouts.single().lineCount - 1) >= text.length, "incomplete: $text")
                    }
                }
                onNodeWithText("Details").assertDoesNotExist()
                val panel = onNodeWithTag("compact-tradeoff-details", useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle { assertTrue(!panel.config.contains(SemanticsActions.ScrollBy), "$candidate/$i scroll") }
            }
        }
    }

    @Test
    fun fallbackKeepsAnalysisInPanelAndEndsWithoutTrailingBlankSpace() = runComposeUiTest {
        val steps = partitionSplitVisualizerSteps()
        val frames = DivideConquerTradeoffsSceneBuilder.build(steps)
        val phases = tradeoffPlaybackPhases(frames, TradeoffTreeSelection.BALANCED)
        val phase = phases[3]
        val step = steps[phase.semanticStepIndex]
        setContent {
            val scroll = rememberScrollState()
            LaunchedEffect(scroll.maxValue) {
                if (scroll.maxValue in 1 until Int.MAX_VALUE) scroll.scrollTo(scroll.maxValue)
            }
            Box(Modifier.width(240.dp).height(80.dp).testTag("tradeoff-viewport")) {
                DivideConquerTradeoffsDetailsAndStepsContent(step, steps, phase, phases, 3, phases.size, scroll)
            }
        }
        waitForIdle()
        onNodeWithText("Details").assertDoesNotExist()
        val finalText = requireNotNull(tradeoffPhaseAnalysisText(phase, step))
        val viewport = onNodeWithTag("tradeoff-viewport", useUnmergedTree = true).fetchSemanticsNode()
        val finalNode = onNodeWithText(finalText, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
        runOnIdle {
            val blank = viewport.positionInRoot.y + viewport.size.height - (finalNode.positionInRoot.y + finalNode.size.height)
            assertTrue(abs(blank) <= 1f, "unexpected trailing blank space: $blank px")
        }
    }
}
