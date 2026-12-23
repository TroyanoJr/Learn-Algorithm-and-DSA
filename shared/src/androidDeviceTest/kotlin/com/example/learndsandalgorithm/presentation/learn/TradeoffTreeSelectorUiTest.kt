package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TradeoffTreeSelectorUiTest {
    @Test
    fun singleSelectorSwitchesBothWays() = runComposeUiTest {
        val frames = DivideConquerTradeoffsSceneBuilder.build(partitionSplitVisualizerSteps())
        var selection by mutableStateOf(TradeoffTreeSelection.BALANCED)
        setContent {
            val phases = tradeoffPlaybackPhases(frames, selection)
            val phase = phases.first()
            Box(Modifier.size(420.dp)) {
                TradeoffRecursionTree(frames[phase.semanticStepIndex], phase, selection, { selection = it })
            }
        }
        onNodeWithText("Balanced Tree ▾").assertIsDisplayed()
        onNodeWithText("Unbalanced Tree").assertDoesNotExist()
        onNodeWithText("Balanced Tree ▾").performClick()
        onNodeWithText("Unbalanced Tree").performClick()
        runOnIdle { assertEquals(TradeoffTreeSelection.UNBALANCED, selection) }
        onNodeWithText("Unbalanced Tree ▾").performClick()
        onNodeWithText("Balanced Tree").performClick()
        runOnIdle { assertEquals(TradeoffTreeSelection.BALANCED, selection) }
        onNodeWithText("Balanced Tree ▾").assertIsDisplayed()
    }
}
