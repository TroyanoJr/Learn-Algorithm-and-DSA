package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import kotlin.test.assertTrue

/** Same independent text inspection used by Graph and Tree parity. Semantic overflow alone
 * is not a glyph-clipping measurement; retain measured overflow, exact text, line and panel checks. */
internal fun assertR1CompleteText(layout: TextLayoutResult, measurer: TextMeasurer,
    node: SemanticsNode, panel: SemanticsNode, expected: String, context: String,
    expectedFontScale: Float? = null) {
    val inspection = inspectGraphText(layout, measurer, node, panel)
    val info = "$context text=[$expected] semanticSize=${layout.size} nodeSize=${node.size} " +
        "semanticOverflow=${layout.didOverflowWidth}/${layout.didOverflowHeight} " +
        "lines=${layout.lineCount} density=${layout.layoutInput.density} inspection=$inspection"
    assertTrue(layout.layoutInput.text.toString() == expected, "different text: $info")
    assertTrue(layout.lineCount > 0 && layout.getLineEnd(layout.lineCount - 1) == expected.length,
        "incomplete text: $info")
    assertTrue(inspection.completeAndVisible, "measured overflow or clipping: $info")
    if (expectedFontScale != null) assertTrue(layout.layoutInput.density.fontScale == expectedFontScale,
        "requested scale=$expectedFontScale actual=${layout.layoutInput.density.fontScale}: $info")
}
