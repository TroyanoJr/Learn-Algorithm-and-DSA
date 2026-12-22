package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer

/** Test-only inspection of occupied text and clipping inside the panel, excluding the scrolling test host. */
internal data class GraphTextInspection(
    val horizontalOverflow: Boolean,
    val verticalOverflow: Boolean,
    val incomplete: Boolean,
    val clippedByPanel: Boolean,
    val lineDifferences: List<String>
) {
    val equivalentLines: Boolean get() = lineDifferences.isEmpty()
    val completeAndVisible: Boolean
        get() = !horizontalOverflow && !verticalOverflow && !incomplete && !clippedByPanel && equivalentLines
}

internal fun inspectGraphText(
    semantics: TextLayoutResult, measurer: TextMeasurer, node: SemanticsNode, panel: SemanticsNode,
    actualLayout: TextLayoutResult? = null
): GraphTextInspection {
    val input = (actualLayout ?: semantics).layoutInput
    val measured = actualLayout ?: measurer.measure(
        text = input.text, style = input.style, overflow = input.overflow, softWrap = input.softWrap,
        maxLines = input.maxLines, placeholders = input.placeholders, constraints = input.constraints,
        layoutDirection = input.layoutDirection, density = input.density,
        fontFamilyResolver = input.fontFamilyResolver, skipCache = true
    )
    val count = measured.lineCount
    val differences = mutableListOf<String>()
    if (actualLayout == null && count != semantics.lineCount) differences += "lineCount semantics=${semantics.lineCount} measured=$count"
    for (line in 0 until if (actualLayout == null) minOf(count, semantics.lineCount) else 0) {
        fun compare(name: String, expected: Any, actual: Any) {
            if (expected != actual) differences += "line=$line $name semantics=$expected measured=$actual"
        }
        compare("start", semantics.getLineStart(line), measured.getLineStart(line))
        compare("end", semantics.getLineEnd(line), measured.getLineEnd(line))
        compare("left", semantics.getLineLeft(line), measured.getLineLeft(line))
        compare("right", semantics.getLineRight(line), measured.getLineRight(line))
        compare("top", semantics.getLineTop(line), measured.getLineTop(line))
        compare("bottom", semantics.getLineBottom(line), measured.getLineBottom(line))
    }
    if (differences.isNotEmpty()) differences.add(0, "constraints=${input.constraints} " +
        "density=${input.density} semanticsSize=${semantics.size} measuredSize=${measured.size} " +
        "semanticsParagraph=${semantics.multiParagraph.width} measuredParagraph=${measured.multiParagraph.width}")
    val occupiedSize = actualLayout?.size ?: semantics.size
    // The reconstructed/measured fallback still checks its overflow flag. For a live
    // onTextLayout result, occupied line bounds distinguish spare paragraph width.
    val horizontal = (actualLayout == null && measured.didOverflowWidth) || (0 until count).any { line ->
        measured.getLineLeft(line) < 0f || measured.getLineRight(line) > occupiedSize.width
    }
    val vertical = measured.didOverflowHeight || (0 until count).any { line ->
        measured.getLineTop(line) < 0f || measured.getLineBottom(line) > occupiedSize.height
    }
    val incomplete = measured.multiParagraph.didExceedMaxLines || (actualLayout == null && semantics.multiParagraph.didExceedMaxLines) ||
        (0 until count).any { measured.isLineEllipsized(it) } ||
        (actualLayout == null && (0 until semantics.lineCount).any { semantics.isLineEllipsized(it) }) ||
        (input.text.isNotEmpty() && (count == 0 || measured.getLineEnd(count - 1) < input.text.length ||
            (actualLayout == null && (semantics.lineCount == 0 || semantics.getLineEnd(semantics.lineCount - 1) < input.text.length))))

    val panelCoordinates = panel.layoutInfo.coordinates
    val nodeCoordinates = node.layoutInfo.coordinates
    val unclipped = panelCoordinates.localBoundingBoxOf(nodeCoordinates, clipBounds = false)
    val clipped = panelCoordinates.localBoundingBoxOf(nodeCoordinates, clipBounds = true)
    val panelSize = panelCoordinates.size
    val clippedByPanel = clipped != unclipped || unclipped.left < 0f || unclipped.top < 0f ||
        unclipped.right > panelSize.width || unclipped.bottom > panelSize.height
    return GraphTextInspection(horizontal, vertical, incomplete, clippedByPanel, differences)
}
