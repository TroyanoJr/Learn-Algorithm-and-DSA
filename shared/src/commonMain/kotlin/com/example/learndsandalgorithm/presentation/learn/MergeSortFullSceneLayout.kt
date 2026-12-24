package com.example.learndsandalgorithm.presentation.learn

/** Sequence-wide envelope and horizontal slots. Only the active merge depth gets extra vertical room. */
internal data class MergeSortFullSceneLayoutResult(
    val nodeBounds: Map<String, Rect2D>,
    val nodeCells: Map<String, Map<Int, Rect2D>>,
    val bufferCells: Map<String, Map<Int, Rect2D>>,
    val nodeRanges: Map<String, MergeIndexRange>,
    val parentIds: Map<String, String?>,
    val connectionLines: Map<String, LineSegment2D>,
    val headerHeight: Float,
    val requiredSceneWidth: Float,
    val requiredSceneHeight: Float
)

internal object MergeSortFullSceneLayout {
    private const val MARGIN = 6f
    private const val CELL_GAP = 4f

    /** Text metrics are in dp and are measured by the renderer at the current density. */
    fun calculate(
        sequence: List<MergeSortFullSceneFrame>,
        measuredCellWidth: Float = 48f,
        measuredCellHeight: Float = 30f,
        measuredHeaderHeight: Float = 14f,
        expandedDepth: Int = 0,
        expandedDepthPosition: Float = expandedDepth.toFloat(),
        visibleDepthLimit: Int? = null,
        reserveBufferGap: Boolean = true
    ): MergeSortFullSceneLayoutResult {
        if (sequence.isEmpty()) return MergeSortFullSceneLayoutResult(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), 0f, 0f, 0f)
        val input = sequence.first().meta.traceStep.array
        require(sequence.all { it.meta.traceStep.array == input })
        val nodes = sequence.flatMap { it.meta.visibleNodes }
            .filter { visibleDepthLimit == null || it.callDepth <= visibleDepthLimit }.groupBy { it.nodeId }.mapValues { (_, versions) ->
            versions.maxBy { (if (it.leftChildId != null) 4 else 0) + (if (it.hasEntered) 2 else 0) + (if (it.isCompleted) 1 else 0) }
        }
        val cellWidth = measuredCellWidth.coerceAtLeast(48f)
        val cellHeight = measuredCellHeight.coerceAtLeast(30f)
        val header = measuredHeaderHeight.coerceAtLeast(14f)
        val bufferGap = header + 2f
        val stride = cellWidth + CELL_GAP
        val nodeHeight = header + cellHeight
        val maxDepth = nodes.values.maxOfOrNull { it.callDepth } ?: 0
        val activeDepth = expandedDepth.coerceIn(0, (maxDepth - 1).coerceAtLeast(0))
        val normalStride = nodeHeight + 8f
        // Only one buffer can be active. Reserve its caption, cells and transfer
        // lane once, while keeping the envelope identical at every depth.
        val extraGap = if (reserveBufferGap && maxDepth > 0) bufferGap + 2f * cellHeight + 8f - 8f else 0f
        val gapPosition = expandedDepthPosition.takeIf { it.isFinite() }
            ?.coerceIn(0f, (maxDepth - 1).coerceAtLeast(0).toFloat()) ?: activeDepth.toFloat()
        fun levelTop(depth: Int) = MARGIN + depth * normalStride +
            extraGap * (depth.toFloat() - gapPosition).coerceIn(0f, 1f)
        val cells = mutableMapOf<String, Map<Int, Rect2D>>()
        val bounds = mutableMapOf<String, Rect2D>()
        val buffers = mutableMapOf<String, Map<Int, Rect2D>>()
        nodes.values.forEach { node ->
            val left = MARGIN + node.rangeStart * stride
            val top = levelTop(node.callDepth)
            val count = node.range.size
            val width = if (count == 0) cellWidth else count * stride - CELL_GAP
            bounds[node.nodeId] = Rect2D(left, top, width, nodeHeight)
            cells[node.nodeId] = (node.rangeStart until node.rangeEndExclusive).associateWith { index ->
                Rect2D(MARGIN + index * stride, top + header, cellWidth, cellHeight)
            }
            buffers[node.nodeId] = if (!reserveBufferGap || node.isBaseCase || node.callDepth != activeDepth) emptyMap() else
                (node.rangeStart until node.rangeEndExclusive).associateWith { index ->
                    Rect2D(MARGIN + index * stride, top + nodeHeight + bufferGap, cellWidth, cellHeight)
                }
        }
        val edges = nodes.values.mapNotNull { child ->
            val parentId = child.parentNodeId ?: return@mapNotNull null
            val parent = bounds.getValue(parentId)
            val target = bounds.getValue(child.nodeId)
            MergeSortFullSceneBuilder.branchKey(parentId, child.nodeId) to
                LineSegment2D(Point2D(parent.center.x, parent.bottom), Point2D(target.center.x, target.top))
        }.toMap()
        return MergeSortFullSceneLayoutResult(
            nodeBounds = bounds,
            nodeCells = cells,
            bufferCells = buffers,
            nodeRanges = nodes.mapValues { it.value.range },
            parentIds = nodes.mapValues { it.value.parentNodeId },
            connectionLines = edges,
            headerHeight = header,
            requiredSceneWidth = MARGIN * 2 + maxOf(1, input.size) * stride - CELL_GAP,
            requiredSceneHeight = levelTop(maxDepth) + nodeHeight + MARGIN
        )
    }
}

/** The active parent owns the reserved buffer gap. Base cases and returns use their parent's depth. */
internal fun mergeFullExpandedDepth(frame: MergeSortFullSceneFrame): Int {
    val step = frame.meta.traceStep
    val active = frame.meta.visibleNodes.firstOrNull { it.nodeId == step.activeNodeId } ?: return 0
    return if (active.isBaseCase || step.event == FullMergeEvent.RETURN) (active.callDepth - 1).coerceAtLeast(0) else active.callDepth
}

/** The auto-fit envelope grows only when recursion reveals a deeper level. */
internal fun mergeFullVisibleDepth(frame: MergeSortFullSceneFrame): Int =
    frame.meta.visibleNodes.maxOfOrNull { it.callDepth } ?: 0

internal fun mergeFullHasBuffer(frame: MergeSortFullSceneFrame): Boolean =
    frame.meta.traceStep.event in setOf(FullMergeEvent.MERGE_START, FullMergeEvent.COMPARE,
        FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING, FullMergeEvent.COPY_BACK)

internal fun mergeFullReserveGap(sequence: List<MergeSortFullSceneFrame>, frame: MergeSortFullSceneFrame): Boolean {
    if (frame.meta.traceStep.event == FullMergeEvent.COMPLETE) return false
    val depth = mergeFullVisibleDepth(frame)
    return depth > 0 && sequence.any { mergeFullVisibleDepth(it) == depth && mergeFullHasBuffer(it) }
}

/** Widen slots using horizontal surplus only. This cannot lower the original automatic fit.
 * Leave room for the educational pane, and cap the horizontal expansion at 50 percent. */
internal fun mergeFullResponsiveCellWidth(naturalCellWidth: Float, count: Int, sceneWidth: Float,
    sceneHeight: Float, paneWidth: Float, paneHeight: Float, maxFit: Float = 1.25f): Float {
    if (count <= 0 || listOf(naturalCellWidth, sceneWidth, sceneHeight, paneWidth, paneHeight, maxFit)
            .any { !it.isFinite() || it <= 0f }) return naturalCellWidth
    val fit = minOf(paneWidth / sceneWidth, paneHeight / sceneHeight, maxFit)
    val targetWidth = minOf(sceneWidth + naturalCellWidth * count * .5f, paneWidth * .9f / fit)
    return naturalCellWidth + (targetWidth - sceneWidth).coerceAtLeast(0f) / count
}

/** Pixel-space fit calculated from the actual drawing surface, not a remembered layer scale. */
internal data class MergeFullCanvasFit(val scale: Float, val x: Float, val y: Float)

internal fun mergeFullCanvasFit(width: Float, height: Float, contentWidth: Float, contentHeight: Float,
    maxFit: Float = 1.25f): MergeFullCanvasFit? {
    if (listOf(width, height, contentWidth, contentHeight, maxFit).any { !it.isFinite() || it <= 0f }) return null
    val scale = minOf(width / contentWidth, height / contentHeight, maxFit)
    return MergeFullCanvasFit(scale, ((width - contentWidth * scale) / 2f).coerceAtLeast(0f),
        ((height - contentHeight * scale) / 2f).coerceAtLeast(0f))
}
