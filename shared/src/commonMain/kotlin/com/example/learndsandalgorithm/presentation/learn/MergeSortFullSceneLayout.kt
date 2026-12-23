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
        expandedDepth: Int = 0
    ): MergeSortFullSceneLayoutResult {
        if (sequence.isEmpty()) return MergeSortFullSceneLayoutResult(emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptyMap(), 0f, 0f, 0f)
        val input = sequence.first().meta.traceStep.array
        require(sequence.all { it.meta.traceStep.array == input })
        val nodes = sequence.flatMap { it.meta.visibleNodes }.groupBy { it.nodeId }.mapValues { (_, versions) ->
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
        val normalStride = nodeHeight + 5f
        // Only one buffer can be active. Reserve its caption, cells and transfer
        // lane once, while keeping the envelope identical at every depth.
        val extraGap = bufferGap + 2f * cellHeight + 8f - 5f
        fun levelTop(depth: Int) = MARGIN + depth * normalStride + if (depth > activeDepth) extraGap else 0f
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
            buffers[node.nodeId] = if (node.isBaseCase || node.callDepth != activeDepth) emptyMap() else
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
