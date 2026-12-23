package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class R1MildSpacingUiTest {
    @Test fun stackAllDemonstrationsKeepNaturalGapAndFont() = verify(
        StackDemonstration.entries.map { StackTrace.stepsFor(it) },
        { step -> "Bottom → top: ${step.values.joinToString(prefix = "[", postfix = "]")}" },
        { step -> step.explanation }
    ) { steps, index -> StackDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f) }

    @Test fun insertionAllScenariosKeepNaturalGapAndFont() = verify(
        linkedOperationOptions.map { LinkedListTrace.insertionSteps(it.first) },
        { step -> step.title }, { step -> step.explanation }
    ) { steps, index ->
        val step = steps[index]
        LinkedListStepsCard(step.title, step.explanation, index, steps.size, index == steps.lastIndex,
            sequence = steps.map { LinkedDetailsEntry(it.title, it.explanation) })
    }

    private fun <T> verify(
        sequences: List<List<T>>, previous: (T) -> String, explanation: (T) -> String,
        content: @Composable (List<T>, Int) -> Unit
    ) = runComposeUiTest {
        var scenario by mutableStateOf(0)
        var index by mutableStateOf(0)
        var expectedGap = 0f
        lateinit var measurer: TextMeasurer
        setContent {
            val gap = with(LocalDensity.current) { 2.dp.roundToPx().toFloat() }
            val currentMeasurer = rememberTextMeasurer()
            SideEffect { expectedGap = gap; measurer = currentMeasurer }
            Box(Modifier.width(300.dp).height(300.dp).testTag("r1-spacing-viewport")) { content(sequences[scenario], index) }
        }
        sequences.forEachIndexed { s, steps ->
            steps.forEachIndexed { i, step ->
                runOnIdle { scenario = s; index = i }
                val panel = onNodeWithTag("r1-spacing-viewport", useUnmergedTree = true).fetchSemanticsNode()
                val before = onNodeWithText(previous(step), useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                val operation = onNodeWithText("CURRENT OPERATION", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                val body = onNodeWithText(explanation(step), useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                runOnIdle {
                    val gap = operation.boundsInRoot.top - before.boundsInRoot.bottom
                    assertTrue(gap >= -1f && gap <= expectedGap + 1f, "scenario=$s step=$i gap=$gap expected=$expectedGap")
                    val layouts = mutableListOf<TextLayoutResult>()
                    assertTrue(body.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
                    val layout = layouts.single()
                    assertEquals(13.sp, layout.layoutInput.style.fontSize)
                    assertR1CompleteText(layout, measurer, body, panel, explanation(step), "scenario=$s step=$i")
                }
            }
        }
    }
}
