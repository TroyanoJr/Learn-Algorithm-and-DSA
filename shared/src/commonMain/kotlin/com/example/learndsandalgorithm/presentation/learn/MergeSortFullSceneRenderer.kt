package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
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
    motionProgress: () -> Float = { 1f },
    motionActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val paneWidth = maxWidth.value
        val paneHeight = maxHeight.value
        // The scene repeatedly draws the same values, indices and headers.
        val textMeasurer = rememberTextMeasurer(cacheSize = 128)
        val density = LocalDensity.current
        val valueStyle = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold)
        val smallStyle = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)
        val metrics = remember(sequence, density, textMeasurer) {
            val inputs = sequence.firstOrNull()?.meta?.traceStep?.array.orEmpty()
            val strings = inputs.map(Int::toString) + inputs.indices.map { "k [$it]" } +
                listOf("EMPTY", "·", "i", "j")
            val maxWidth = strings.maxOf { text ->
                val style = if (text.firstOrNull()?.let { it == '-' || it.isDigit() } == true) valueStyle else smallStyle
                textMeasurer.measure(text, style, softWrap = false).size.width
            }
            val valueHeight = textMeasurer.measure("-0123456789", valueStyle, softWrap = false).size.height
            val smallHeight = textMeasurer.measure("k [0123456789]", smallStyle, softWrap = false).size.height
            val captionWidth = textMeasurer.measure("AUXILIARY BUFFER", smallStyle, softWrap = false).size.width
            val perCellHeaderWidth = sequence.flatMap { it.meta.visibleNodes }.distinctBy { it.nodeId }.maxOfOrNull { node ->
                val roles = if (node.parentNodeId == null) listOf("ARRAY ") else listOf("L ", "R ")
                roles.maxOf { role -> textMeasurer.measure("$role[${node.rangeStart}..${node.rangeEndExclusive})", smallStyle, softWrap = false).size.width }.toFloat() /
                    node.range.size.coerceAtLeast(1)
            } ?: 0f
            with(density) { Triple(maxOf(maxWidth.toDp().value + 6f, captionWidth.toDp().value / 2f + 4f,
                perCellHeaderWidth.toDp().value + 4f),
                maxOf(valueHeight.toDp().value / .58f, smallHeight.toDp().value / .42f) + 2f,
                smallHeight.toDp().value + 2f) }
        }
        val depth = mergeFullExpandedDepth(frame)
        val previousFrame = sequence.getOrNull(frame.scene.stepIndex - 1) ?: frame
        val previousDepth = mergeFullExpandedDepth(previousFrame)
        val merging = mergeFullHasBuffer(frame)
        val visibleDepth = mergeFullVisibleDepth(frame)
        val reserveGap = remember(sequence, visibleDepth, frame.meta.traceStep.isTerminal) { mergeFullReserveGap(sequence, frame) }
        val previousVisibleDepth = mergeFullVisibleDepth(previousFrame)
        val previousReserveGap = remember(sequence, previousFrame) { mergeFullReserveGap(sequence, previousFrame) }
        // Allocate against one sequence envelope, not each moving/expanding stage.
        // This reference NEVER drives the drawing fit: each visible stage is fitted independently below.
        val allocationIdentity = remember(sequence, metrics) { sequence to metrics }
        val allocationLayout = remember(sequence, metrics) {
            mergeFullAllocationEnvelope(sequence, metrics.first, metrics.second, metrics.third)
        }
        val baseLayout = remember(sequence, metrics, visibleDepth, reserveGap) {
            MergeSortFullSceneLayout.calculate(sequence, metrics.first, metrics.second, metrics.third,
                visibleDepthLimit = visibleDepth, reserveBufferGap = reserveGap)
        }
        val naturalCellWidth = metrics.first.coerceAtLeast(48f)
        val cellWidth = mergeFullResponsiveCellWidth(naturalCellWidth, frame.meta.traceStep.array.size,
            baseLayout.requiredSceneWidth, baseLayout.requiredSceneHeight, paneWidth, paneHeight)
        val previousBase = remember(sequence, metrics, previousVisibleDepth, previousReserveGap) {
            MergeSortFullSceneLayout.calculate(sequence, metrics.first, metrics.second, metrics.third,
                visibleDepthLimit = previousVisibleDepth, reserveBufferGap = previousReserveGap)
        }
        val previousCellWidth = mergeFullResponsiveCellWidth(naturalCellWidth, frame.meta.traceStep.array.size,
            previousBase.requiredSceneWidth, previousBase.requiredSceneHeight, paneWidth, paneHeight)
        // The active buffer requires the entire gap immediately. Gap relocation
        // follows the same paused, reversible progress as the operation itself.
        val targetLayout = remember(sequence, metrics, depth, visibleDepth, reserveGap, cellWidth) {
            MergeSortFullSceneLayout.calculate(sequence, cellWidth, metrics.second, metrics.third,
                depth, depth.toFloat(), visibleDepthLimit = visibleDepth, reserveBufferGap = reserveGap)
        }
        val previousLayout = remember(sequence, metrics, previousDepth, previousVisibleDepth, previousReserveGap, previousCellWidth) {
            MergeSortFullSceneLayout.calculate(sequence, previousCellWidth, metrics.second, metrics.third,
                previousDepth, previousDepth.toFloat(), visibleDepthLimit = previousVisibleDepth,
                reserveBufferGap = previousReserveGap)
        }
        val relocating = previousDepth != depth || previousVisibleDepth != visibleDepth ||
            previousReserveGap != reserveGap || previousCellWidth != cellWidth
        val exitingBuffer = motionActive && !merging && mergeFullHasBuffer(previousFrame)
        val openingBuffer = motionActive && merging && !mergeFullHasBuffer(previousFrame) && relocating
        val geometryProgress = if (!motionActive || !relocating) 1f else when {
            exitingBuffer -> mergeFullExitGeometryProgress(motionProgress())
            openingBuffer -> (2f * motionProgress()).coerceIn(0f, 1f)
            else -> motionProgress()
        }
        val startLayout = remember(previousLayout, targetLayout) { mergeFullInterpolateLayout(previousLayout, targetLayout, 0f) }
        val layout = if (geometryProgress == 1f) targetLayout else
            mergeFullInterpolateLayout(previousLayout, targetLayout, geometryProgress)
        val step = frame.meta.traceStep
        val activeNode = frame.meta.visibleNodes.firstOrNull { it.nodeId == step.activeNodeId }
        val activeBuffer = if (merging) activeNode?.nodeId else if (exitingBuffer) previousFrame.meta.traceStep.activeNodeId else null
        val targetMotions = remember(frame, targetLayout) { mergeFullMotions(frame, targetLayout) }
        val startMotions = remember(frame, startLayout) { mergeFullMotions(frame, startLayout) }
        val motions = if (!motionActive) emptyList() else if (geometryProgress == 1f) targetMotions else
            mergeFullInterpolateMotions(startMotions, targetMotions, geometryProgress)
        val previousStep = sequence.getOrNull(frame.scene.stepIndex - 1)?.meta?.traceStep

        MergeFullFittedCanvas(layout, allocationLayout, allocationIdentity, frame.scene.stepIndex) {
            val bufferAlpha = when {
                exitingBuffer -> mergeFullExitBufferAlpha(motionProgress())
                openingBuffer -> (2f * motionProgress() - 1f).coerceIn(0f, 1f)
                motionActive && merging && !mergeFullHasBuffer(previousFrame) -> motionProgress().coerceIn(0f, 1f)
                else -> 1f
            }
            fun rect(rect: Rect2D, color: Color, outline: Color) {
                val inset = 1.5.dp.toPx()
                val topLeft = Offset(rect.left.dp.toPx() + inset, rect.top.dp.toPx() + inset)
                val size = Size((rect.width.dp.toPx() - 2f * inset).coerceAtLeast(1f),
                    (rect.height.dp.toPx() - 2f * inset).coerceAtLeast(1f))
                val radius = CornerRadius(5.dp.toPx())
                drawRoundRect(color, topLeft, size, cornerRadius = radius)
                drawRoundRect(outline, topLeft, size, cornerRadius = radius, style = Stroke(1.dp.toPx()))
            }
            fun label(text: String, area: Rect2D, color: Color, style: TextStyle) {
                val measured = textMeasurer.measure(text, style.copy(color = color), softWrap = false)
                drawText(measured, topLeft = Offset(
                    area.left.dp.toPx() + (area.width.dp.toPx() - measured.size.width) / 2f,
                    area.top.dp.toPx() + (area.height.dp.toPx() - measured.size.height) / 2f
                ))
            }
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(
                Secondary.copy(alpha = .55f), Offset(x1.dp.toPx(), y1.dp.toPx()), Offset(x2.dp.toPx(), y2.dp.toPx()), 1.5.dp.toPx()
            )
            // Edges are painted before nodes and the buffer, so they cannot obscure text.
            frame.meta.visibleNodes.forEach { child ->
                val parentId = child.parentNodeId ?: return@forEach
                if (parentId == activeBuffer && bufferAlpha > 0f) return@forEach
                if (!mergeFullNodeHasClearParent(layout, child.nodeId)) return@forEach
                val edge = layout.connectionLines[MergeSortFullSceneBuilder.branchKey(parentId, child.nodeId)] ?: return@forEach
                line(edge.start.x, edge.start.y, edge.end.x, edge.end.y)
            }
            activeBuffer?.let { nodeId ->
                val alpha = bufferAlpha
                val slots = if (exitingBuffer) previousLayout.bufferCells[nodeId].orEmpty() else layout.bufferCells[nodeId].orEmpty()
                val bufferStep = if (exitingBuffer) previousFrame.meta.traceStep else step
                if (slots.isNotEmpty() && alpha > 0f && layout.nodeBounds.containsKey(nodeId)) {
                    // A normal opaque buffer needs no offscreen full-canvas compositing.
                    val fading = alpha < 1f
                    if (fading) drawContext.canvas.saveLayer(Rect(Offset.Zero, size), Paint().apply { this.alpha = alpha })
                    val parent = layout.nodeBounds.getValue(nodeId)
                    val first = slots.values.first()
                    val last = slots.values.last()
                    val caption = Rect2D(first.left, parent.bottom, last.right - first.left, first.top - parent.bottom)
                    label("AUXILIARY BUFFER", caption, Green, smallStyle)
                    slots.forEach { (index, cell) ->
                        val writing = motionActive && motions.any {
                            it.kind == FullMergeMotionKind.BUFFER_WRITE && it.destinationSlot == index
                        }
                        val element = if (writing) previousStep?.auxiliaryBuffer?.getOrNull(index) else bufferStep.auxiliaryBuffer[index]
                        val emphasized = index == bufferStep.newlyWrittenBufferSlot || index == bufferStep.copyBackIndex
                        rect(cell, if (emphasized) Green.copy(alpha = .24f) else Panel, if (emphasized) Green else Border)
                        val upper = Rect2D(cell.left, cell.top, cell.width, cell.height * .58f)
                        val lower = Rect2D(cell.left, upper.bottom, cell.width, cell.height - upper.height)
                        label(element?.value?.toString() ?: "·", upper, if (element == null) Secondary else Primary, valueStyle)
                        val pointerValue = if (motionActive && motions.any { it.kind == FullMergeMotionKind.BUFFER_WRITE })
                            bufferStep.pointersBeforeTransfer?.destination else bufferStep.destinationPointer
                        val pointer = if (index == pointerValue) "k " else ""
                        label("$pointer[$index]", lower, Green, smallStyle)
                    }
                    // Keep the connection outside the centered caption and below
                    // the buffer; lines never pass through a value or label.
                    line(first.left + 2f, parent.bottom, first.left + 2f, first.top)
                    frame.meta.visibleNodes.filter { it.parentNodeId == nodeId }.forEach { child ->
                        if (!mergeFullNodeHasClearParent(layout, child.nodeId)) return@forEach
                        val childBox = layout.nodeBounds.getValue(child.nodeId)
                        line(childBox.center.x, first.bottom, childBox.center.x, childBox.top)
                    }
                    if (fading) drawContext.canvas.restore()
                }
            }
            frame.meta.visibleNodes.forEach { node ->
                val box = layout.nodeBounds[node.nodeId] ?: return@forEach
                if (!mergeFullNodeHasClearParent(layout, node.nodeId)) return@forEach
                val isActive = node.nodeId == step.activeNodeId
                val childOfActive = merging && node.parentNodeId == activeNode?.nodeId
                val completed = if (motionActive && step.event == FullMergeEvent.COPY_BACK && isActive)
                    previousStep?.nodes?.firstOrNull { it.nodeId == node.nodeId }?.isCompleted == true else node.isCompleted
                val isLeft = childOfActive && node.nodeId == activeNode?.leftChildId
                val isRight = childOfActive && node.nodeId == activeNode?.rightChildId
                val accent = when {
                    isActive -> Orange
                    isLeft -> Blue
                    isRight -> Purple
                    completed -> Green
                    else -> Border
                }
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
                    val fill = when {
                        compared || chosen -> Orange.copy(alpha = .22f)
                        copied -> Green.copy(alpha = .22f)
                        isLeft -> Blue.copy(alpha = .10f)
                        isRight -> Purple.copy(alpha = .10f)
                        completed -> Green.copy(alpha = .09f)
                        else -> Panel
                    }
                    rect(cell, fill, if (compared || chosen) Orange else if (copied) Green else accent)
                    val before = if (motionActive && motions.any { it.kind == FullMergeMotionKind.BUFFER_WRITE }) step.pointersBeforeTransfer else null
                    val pointer = when {
                        isLeft && index == (before?.left ?: step.leftPointer) -> "i"
                        isRight && index == (before?.right ?: step.rightPointer) -> "j"
                        else -> ""
                    }
                    val valueArea = if (pointer.isEmpty()) cell else Rect2D(cell.left, cell.top, cell.width, cell.height * .58f)
                    label(element?.value?.toString() ?: "·", valueArea, Primary, valueStyle)
                    if (pointer.isNotEmpty() && element != null) {
                        val lower = Rect2D(cell.left, valueArea.bottom, cell.width, cell.height - valueArea.height)
                        label(pointer, lower, Orange, smallStyle)
                    }
                }
            }
            motions.forEach { motion ->
                val moving = mergeFullMotionPosition(motion, motionProgress())
                rect(moving, Panel, if (motion.kind == FullMergeMotionKind.RETURN) Blue else Green)
                label(motion.element.value.toString(), moving, Primary, valueStyle)
            }
        }
    }
}

/** Full Merge changes its geometry during playback. Draw directly into the measured pane,
 * so a stale graphics-layer scale cannot crop an automatically displayed step.
 * Manual zoom/pan is local to the current step; navigation restores automatic fit.
 * Report a stable allocation-only envelope and the actual changing viewport separately. */
@Composable
private fun MergeFullFittedCanvas(layout: MergeSortFullSceneLayoutResult, reportLayout: MergeSortFullSceneLayoutResult, stage: Any, stepIndex: Int,
    drawScene: DrawScope.() -> Unit) {
    val density = LocalDensity.current
    val content = with(density) {
        IntSize(ceil(layout.requiredSceneWidth.dp.toPx()).toInt(), ceil(layout.requiredSceneHeight.dp.toPx()).toInt())
    }
    val reportContent = with(density) {
        IntSize(ceil(reportLayout.requiredSceneWidth.dp.toPx()).toInt(), ceil(reportLayout.requiredSceneHeight.dp.toPx()).toInt())
    }
    var pane by remember { mutableStateOf(IntSize.Zero) }
    val state = rememberVisualizerCanvasState(key = Triple(stepIndex, reportContent, pane), autoFitMaxScale = 1.25f)
    val owner = LocalVisualizerSceneRequirements.current
    val reportId = remember { Any() }
    val fit = mergeFullCanvasFit(pane.width.toFloat(), pane.height.toFloat(), content.width.toFloat(), content.height.toFloat())
    val reportFit = mergeFullCanvasFit(pane.width.toFloat(), pane.height.toFloat(), reportContent.width.toFloat(), reportContent.height.toFloat())
    val interacted = state.hasUserInteracted
    DisposableEffect(owner, reportId) {
        onDispose {
            owner?.scenes?.remove(reportId)
            owner?.expectedSceneIdentities?.remove(reportId)
            owner?.invalidSceneEnvelopes?.remove(reportId)
            owner?.viewportMeasurements?.remove(reportId)
        }
    }
    SideEffect {
        state.updateViewportSize(pane)
        state.updateContentSize(content)
        if (owner != null) {
            owner.expectedSceneIdentities[reportId] = VisualizerExpectedSceneIdentity(stage)
            if (fit != null && reportFit != null) {
                owner.viewportMeasurements[reportId] = VisualizerViewportMeasurement(pane, content, stage, fit.scale, interacted)
                owner.scenes[reportId] = VisualizerSceneRequirements(reportContent.width, reportContent.height, reportFit.scale, interacted, stage,
                    stableAllocationIdentity = true)
                owner.invalidSceneEnvelopes.remove(reportId)
            } else {
                owner.viewportMeasurements.remove(reportId)
                owner.scenes.remove(reportId)
                owner.invalidSceneEnvelopes[reportId] = true
            }
        }
    }
    Canvas(Modifier.fillMaxSize().clipToBounds().onSizeChanged { pane = it }
        .pointerInput(state) { detectTapGestures(onDoubleTap = { state.reset() }) }
        .pointerInput(state) {
            detectTransformGestures(panZoomLock = true) { centroid, pan, zoom, _ ->
                state.onTransform(zoomFactor = zoom, panChange = pan, centroid = centroid)
            }
        }) {
        drawRect(Background)
        val actual = mergeFullCanvasFit(size.width, size.height, content.width.toFloat(), content.height.toFloat()) ?: return@Canvas
        val manual = state.hasUserInteracted && state.viewportSize == pane && state.contentSize == content &&
            pane.width.toFloat() == size.width && pane.height.toFloat() == size.height
        val sceneScale = if (manual) state.scale else actual.scale
        val x = if (manual) ((size.width - content.width * sceneScale) / 2f).coerceAtLeast(0f) + state.translationX else actual.x
        val y = if (manual) ((size.height - content.height * sceneScale) / 2f).coerceAtLeast(0f) + state.translationY else actual.y
        // Translate in viewport pixels and scale about the scene origin. No additional layer scaling.
        withTransform({ translate(x, y); scale(scaleX = sceneScale, scaleY = sceneScale, pivot = Offset.Zero) }) {
            drawScene()
        }
    }
}
