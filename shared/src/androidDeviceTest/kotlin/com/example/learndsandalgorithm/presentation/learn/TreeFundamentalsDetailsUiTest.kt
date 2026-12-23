package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class TreeFundamentalsDetailsUiTest {
    @Test fun allNodeMeasurementsAndExplanationsRemainInsideThePanel() = runComposeUiTest {
        val steps = TreeFundamentalsTrace.stepsForFundamentals()
        var index by mutableIntStateOf(0)
        setContent {
            Box(Modifier.width(360.dp).height(600.dp).testTag("tree-details")) {
                TreeFundamentalsDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f)
            }
        }
        steps.indices.forEach { stepIndex ->
            runOnIdle { index = stepIndex }
            val panel = onNodeWithTag("tree-details", useUnmergedTree = true).fetchSemanticsNode()
            val required = listOf(steps[stepIndex].explanation, steps[stepIndex].badgeText,
                treeFundamentalsNodeSummary(steps[stepIndex]))
            required.forEach { text ->
                val node = onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
                runOnIdle {
                    val bounds = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    val layouts = mutableListOf<TextLayoutResult>()
                    val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                    assertTrue(bounds.width >= node.size.width && bounds.height >= node.size.height,
                        "step=$stepIndex text=$text bounds=$bounds size=${node.size}")
                    assertTrue(obtained && layouts.size == 1 && layouts.single().lineCount > 0 &&
                        layouts.single().getLineEnd(layouts.single().lineCount - 1) >= text.length,
                        "step=$stepIndex incomplete text=$text")
                }
            }
        }
    }
}
