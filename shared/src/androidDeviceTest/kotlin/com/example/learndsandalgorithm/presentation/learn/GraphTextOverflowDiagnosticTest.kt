package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Regression coverage for the test-only text inspection used by Graph parity. */
@OptIn(ExperimentalTestApi::class)
class GraphTextOverflowDiagnosticTest {
    @Test
    fun occupiedTextAndClippingAreDistinguished() = runComposeUiTest {
        val short = "Steps"
        val wrapped = "Words wrap across several lines"
        val horizontal = "HORIZONTAL CLIPPING"
        val vertical = "VERTICAL CLIPPING"
        val truncated = "This explanation must not be truncated"
        val ancestorClip = "Ancestor clipping"
        lateinit var measurer: TextMeasurer
        var density = 0f
        var fontScale = 0f
        val actualLayouts = mutableMapOf<String, TextLayoutResult>()
        setContent {
            val current = rememberTextMeasurer()
            val currentDensity = LocalDensity.current
            SideEffect { measurer = current; density = currentDensity.density; fontScale = currentDensity.fontScale }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.width(240.dp).testTag("inspection-root")) {
                    Box(Modifier.width(200.dp)) { Text(short, onTextLayout = { actualLayouts[short] = it }) }
                    Text(wrapped, Modifier.width(80.dp), onTextLayout = { actualLayouts[wrapped] = it })
                    Text(horizontal, Modifier.width(30.dp), softWrap = false, maxLines = 1, onTextLayout = { actualLayouts[horizontal] = it })
                    Text(vertical, Modifier.width(160.dp).height(4.dp), onTextLayout = { actualLayouts[vertical] = it })
                    Text(truncated, Modifier.width(60.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { actualLayouts[truncated] = it })
                    Box(Modifier.width(40.dp).clipToBounds()) {
                        Text(ancestorClip, Modifier.requiredWidth(200.dp), softWrap = false, onTextLayout = { actualLayouts[ancestorClip] = it })
                    }
                }
            }
        }

        val panel = onAllNodes(hasTestTag("inspection-root"), useUnmergedTree = true)
            .fetchSemanticsNodes().single()
        fun inspect(text: String): Pair<GraphTextInspection, TextLayoutResult> {
            val node = onAllNodes(hasAnyAncestor(hasTestTag("inspection-root")) and hasText(text),
                useUnmergedTree = true).fetchSemanticsNodes().single()
            lateinit var result: TextLayoutResult
            lateinit var inspection: GraphTextInspection
            runOnIdle {
                val layouts = mutableListOf<TextLayoutResult>()
                assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true)
                val semantics = layouts.single()
                result = actualLayouts[text] ?: throw AssertionError("Missing live onTextLayout result for $text")
                assertEquals(text, result.layoutInput.text.text)
                inspection = inspectGraphText(semantics, measurer, node, panel, actualLayout = result)
            }
            return inspection to result
        }

        val failures = mutableListOf<String>()
        fun verify(case: String, action: () -> Unit) {
            try { action() } catch (error: AssertionError) { failures += "$case density=$density fontScale=$fontScale: ${error.message}" }
        }
        verify("short text parentWidthDp=200") {
            val (inspection, layout) = inspect(short)
            assertTrue(inspection.completeAndVisible, "expected complete and visible; actual=$inspection")
            assertEquals(1, layout.lineCount)
        }
        verify("wrapped multiline widthDp=80") {
            val (inspection, layout) = inspect(wrapped)
            assertTrue(layout.lineCount > 1, "expected multiline; actual=${layout.lineCount}")
            assertTrue(inspection.completeAndVisible, "expected complete and visible; actual=$inspection")
        }
        verify("horizontal clipping widthDp=30") {
            val inspection = inspect(horizontal).first
            assertTrue(inspection.horizontalOverflow, "expected horizontal overflow; actual=$inspection")
        }
        verify("vertical clipping widthDp=160 heightDp=4") {
            val inspection = inspect(vertical).first
            assertTrue(inspection.verticalOverflow, "expected vertical overflow; actual=$inspection")
        }
        verify("truncation widthDp=60") {
            val inspection = inspect(truncated).first
            assertTrue(inspection.incomplete, "expected incomplete text; actual=$inspection")
            assertFalse(inspection.completeAndVisible, "expected text not complete; actual=$inspection")
        }
        verify("ancestor clipping parentWidthDp=40 textWidthDp=200") {
            val inspection = inspect(ancestorClip).first
            assertTrue(inspection.clippedByPanel, "expected ancestor clipping; actual=$inspection")
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
