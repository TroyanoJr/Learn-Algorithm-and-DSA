package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Background = Color(0xFF11131A)
private val Panel = Color(0xFF171A23)
private val Border = Color(0xFF343A49)
private val Orange = Color(0xFFFB923C)
private val Blue = Color(0xFF38BDF8)
private val Purple = Color(0xFFA78BFA)
private val Green = Color(0xFF34D399)
private val Primary = Color(0xFFF4F6FA)
private val Secondary = Color(0xFFB7C0CE)

internal fun mergeFullNodeElements(node: MergeTreeNode, active: MergeTreeNode?, step: MergeSortFullTraceStep): List<FullMergeElement> {
    val merging = step.event in setOf(FullMergeEvent.MERGE_START, FullMergeEvent.COMPARE, FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING, FullMergeEvent.COPY_BACK)
    return when {
        merging && node.nodeId == active?.leftChildId -> step.leftRun
        merging && node.nodeId == active?.rightChildId -> step.rightRun
        else -> node.currentElements
    }
}

@Composable
internal fun MergeSortFullSceneRenderer(
    frame: MergeSortFullSceneFrame,
    sequence: List<MergeSortFullSceneFrame>,
    motionProgress: Float = 1f,
    motionActive: Boolean = false,
    reverseMotion: Boolean = false,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val valueStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold)
    val smallStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)
    val metrics = remember(sequence, density, textMeasurer) {
        val inputs = sequence.firstOrNull()?.meta?.traceStep?.array.orEmpty()
        val strings = inputs.map(Int::toString) + inputs.indices.map { "i≤ #$it" } +
            inputs.indices.map { "i> #$it" } + inputs.indices.flatMap { slot -> inputs.indices.map { origin -> "k [$slot] #$origin" } } +
            listOf("EMPTY", "·", "i", "j")
        val maxWidth = strings.maxOf { text ->
            val style = if (text.firstOrNull()?.let { it == '-' || it.isDigit() } == true) valueStyle else smallStyle
            textMeasurer.measure(text, style, softWrap = false).size.width
        }
        val valueHeight = textMeasurer.measure("-0123456789", valueStyle, softWrap = false).size.height
        val smallHeight = textMeasurer.measure("BUFFER #0123456789", smallStyle, softWrap = false).size.height
        val captionWidth = textMeasurer.measure("AUXILIARY BUFFER", smallStyle, softWrap = false).size.width
        val perCellHeaderWidth = sequence.flatMap { it.meta.visibleNodes }.distinctBy { it.nodeId }.maxOfOrNull { node ->
            val role = if (node.parentNodeId == null) "ARRAY " else "L "
            textMeasurer.measure("$role[${node.rangeStart}..${node.rangeEndExclusive})", smallStyle, softWrap = false).size.width.toFloat() /
                node.range.size.coerceAtLeast(1)
        } ?: 0f
        with(density) { Triple(maxOf(maxWidth.toDp().value + 6f, captionWidth.toDp().value / 2f + 4f,
            perCellHeaderWidth.toDp().value + 4f),
            maxOf(valueHeight.toDp().value / .58f, smallHeight.toDp().value / .42f) + 2f,
            smallHeight.toDp().value + 2f) }
    }
    val depth = mergeFullExpandedDepth(frame)
    val layout = remember(sequence, metrics, depth) { MergeSortFullSceneLayout.calculate(sequence, metrics.first, metrics.second, metrics.third, depth) }
    val viewport = rememberVisualizerCanvasState(key = "merge_sort_full")
    val bounds = visualizerSequenceCanvasBounds(sequence, frame.scene.stepIndex, frame, layout.requiredSceneWidth, layout.requiredSceneHeight)
    val step = frame.meta.traceStep
    val activeNode = frame.meta.visibleNodes.firstOrNull { it.nodeId == step.activeNodeId }
    val merging = step.event in setOf(FullMergeEvent.MERGE_START, FullMergeEvent.COMPARE, FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING, FullMergeEvent.COPY_BACK)
    val activeBuffer = if (merging) activeNode?.nodeId else null
    val motions = remember(frame, layout, motionActive) { if (motionActive) mergeFullMotions(frame, layout) else emptyList() }
    val previousStep = sequence.getOrNull(frame.scene.stepIndex - 1)?.meta?.traceStep

    VisualizerCanvasViewport(modifier.fillMaxSize(), VisualizerCanvasMode.HYBRID, viewport,
        sequenceBounds = bounds, sequenceIdentity = sequence, requiresSequenceBounds = true) {
        Canvas(Modifier.size(layout.requiredSceneWidth.dp, layout.requiredSceneHeight.dp)) {
            fun rect(rect: Rect2D, color: Color, outline: Color) {
                val topLeft = Offset(rect.left.dp.toPx(), rect.top.dp.toPx())
                val size = Size(rect.width.dp.toPx(), rect.height.dp.toPx())
                drawRect(color, topLeft, size)
                drawRect(outline, topLeft, size, style = Stroke(1.dp.toPx()))
            }
            fun label(text: String, area: Rect2D, color: Color, style: TextStyle) {
                val measured = textMeasurer.measure(text, style.copy(color = color), softWrap = false)
                drawText(measured, topLeft = Offset(
                    area.left.dp.toPx() + (area.width.dp.toPx() - measured.size.width) / 2f,
                    area.top.dp.toPx() + (area.height.dp.toPx() - measured.size.height) / 2f
                ))
            }
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
                Border, Offset(x1.dp.toPx(), y1.dp.toPx()), Offset(x2.dp.toPx(), y2.dp.toPx()), 1.5.dp.toPx()
            )
            drawRect(Background)
            // Edges are painted before nodes and the buffer, so they cannot obscure text.
            frame.meta.visibleNodes.forEach { child ->
                val parentId = child.parentNodeId ?: return@forEach
                val edge = layout.connectionLines[MergeSortFullSceneBuilder.branchKey(parentId, child.nodeId)] ?: return@forEach
                line(edge.start.x, edge.start.y, edge.end.x, edge.end.y)
            }
            activeBuffer?.let { nodeId ->
                val slots = layout.bufferCells[nodeId].orEmpty()
                if (slots.isNotEmpty()) {
                    val parent = layout.nodeBounds.getValue(nodeId)
                    val first = slots.values.first()
                    val last = slots.values.last()
                    val caption = Rect2D(first.left, parent.bottom, last.right - first.left, first.top - parent.bottom)
                    rect(caption, Background, Background)
                    label("AUXILIARY BUFFER", caption, Green, smallStyle)
                    slots.forEach { (index, cell) ->
                        val writing = motionActive && motions.any {
                            it.kind == FullMergeMotionKind.BUFFER_WRITE && it.destinationSlot == index
                        }
                        val element = if (writing) previousStep?.auxiliaryBuffer?.getOrNull(index) else step.auxiliaryBuffer[index]
                        val emphasized = index == step.newlyWrittenBufferSlot || index == step.copyBackIndex
                        rect(cell, if (emphasized) Green.copy(alpha = .24f) else Panel, if (emphasized) Green else Border)
                        val upper = Rect2D(cell.left, cell.top, cell.width, cell.height * .58f)
                        val lower = Rect2D(cell.left, upper.bottom, cell.width, cell.height - upper.height)
                        label(element?.value?.toString() ?: "·", upper, if (element == null) Secondary else Primary, valueStyle)
                        val pointerValue = if (motionActive && !reverseMotion && motions.any { it.kind == FullMergeMotionKind.BUFFER_WRITE })
                            step.pointersBeforeTransfer?.destination else step.destinationPointer
                        val pointer = if (index == pointerValue) "k " else ""
                        label("$pointer[$index]${element?.let { " #${it.originalIndex}" }.orEmpty()}", lower, Green, smallStyle)
                    }
                    // Keep the connection outside the centered caption and below
                    // the buffer; lines never pass through a value or label.
                    line(first.left + 2f, parent.bottom, first.left + 2f, first.top)
                    frame.meta.visibleNodes.filter { it.parentNodeId == nodeId }.forEach { child ->
                        val childBox = layout.nodeBounds.getValue(child.nodeId)
                        line(childBox.center.x, first.bottom, childBox.center.x, childBox.top)
                    }
                }
            }
            frame.meta.visibleNodes.forEach { node ->
                val box = layout.nodeBounds[node.nodeId] ?: return@forEach
                val isActive = node.nodeId == step.activeNodeId
                val childOfActive = merging && node.parentNodeId == activeNode?.nodeId
                val isLeft = childOfActive && node.nodeId == activeNode?.leftChildId
                val isRight = childOfActive && node.nodeId == activeNode?.rightChildId
                val accent = when {
                    isActive -> Orange
                    isLeft -> Blue
                    isRight -> Purple
                    node.isCompleted -> Green
                    else -> Border
                }
                rect(box, Panel, accent)
                val header = Rect2D(box.left, box.top, box.width, layout.headerHeight)
                val role = if (node.parentNodeId == null) "ARRAY " else if (isLeft) "L " else if (isRight) "R " else ""
                label("$role[${node.rangeStart}..${node.rangeEndExclusive})", header, if (accent == Border) Secondary else accent, smallStyle)
                val elements = mergeFullNodeElements(node, activeNode, step)
                if (node.range.size == 0) {
                    label("EMPTY", Rect2D(box.left, header.bottom, box.width, box.height - header.height), Secondary, smallStyle)
                }
                layout.nodeCells[node.nodeId].orEmpty().forEach { (index, cell) ->
                    val hiddenDivision = motionActive && motions.any {
                        it.kind == FullMergeMotionKind.DIVIDE && it.destinationNodeId == node.nodeId && it.destinationSlot == index
                    }
                    val copyBack = motionActive && motions.any {
                        it.kind == FullMergeMotionKind.COPY_BACK && (it.destinationNodeId == node.nodeId || node.parentNodeId == null) && it.destinationSlot == index
                    }
                    val element = when {
                        hiddenDivision -> null
                        copyBack -> previousStep?.workingElements?.getOrNull(index)
                        else -> elements.getOrNull(index - node.rangeStart)
                    }
                    val compared = step.event == FullMergeEvent.COMPARE && childOfActive &&
                        (index == step.currentComparison?.leftIndex || index == step.currentComparison?.rightIndex)
                    val chosen = childOfActive && (step.event == FullMergeEvent.WRITE_BUFFER || step.event == FullMergeEvent.FLUSH_REMAINING) &&
                        ((isLeft && step.selectedSource == FullMergeSource.LEFT && index == step.pointersBeforeTransfer?.left) ||
                            (isRight && step.selectedSource == FullMergeSource.RIGHT && index == step.pointersBeforeTransfer?.right))
                    val copied = isActive && step.event == FullMergeEvent.COPY_BACK && index == step.copyBackIndex
                    rect(cell, if (compared || chosen) Orange.copy(alpha = .22f) else if (copied) Green.copy(alpha = .22f) else Background,
                        if (compared || chosen) Orange else if (copied) Green else accent)
                    val upper = Rect2D(cell.left, cell.top, cell.width, cell.height * .58f)
                    val lower = Rect2D(cell.left, upper.bottom, cell.width, cell.height - upper.height)
                    label(element?.value?.toString() ?: "·", upper, Primary, valueStyle)
                    val before = if (motionActive && !reverseMotion && motions.any { it.kind == FullMergeMotionKind.BUFFER_WRITE }) step.pointersBeforeTransfer else null
                    val pointer = when {
                        isLeft && index == (before?.left ?: step.leftPointer) -> if (compared) {
                            if (step.currentComparison?.let { it.leftElement.value <= it.rightElement.value } == true) "i≤ " else "i> "
                        } else "i "
                        isRight && index == (before?.right ?: step.rightPointer) -> "j "
                        else -> ""
                    }
                    if (element != null) label("$pointer#${element.originalIndex}", lower, if (pointer.isEmpty()) Secondary else Orange, smallStyle)
                }
            }
            motions.forEach { motion ->
                val moving = mergeFullMotionPosition(motion, motionProgress)
                rect(moving, Panel, if (motion.kind == FullMergeMotionKind.RETURN) Blue else Green)
                val upper = Rect2D(moving.left, moving.top, moving.width, moving.height * .58f)
                val lower = Rect2D(moving.left, upper.bottom, moving.width, moving.height - upper.height)
                label(motion.element.value.toString(), upper, Primary, valueStyle)
                label("#${motion.element.originalIndex}", lower, Secondary, smallStyle)
            }
        }
    }
}
