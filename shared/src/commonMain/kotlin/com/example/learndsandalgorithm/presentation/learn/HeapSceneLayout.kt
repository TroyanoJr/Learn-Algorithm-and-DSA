package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure 2D point coordinate in DP space.
 */
internal data class Point2D(val x: Float, val y: Float)

/**
 * Pure 2D line segment connecting two points.
 */
internal data class LineSegment2D(val start: Point2D, val end: Point2D)

/**
 * Pure 2D rectangle bounds for nodes or array cells.
 */
internal data class Rect2D(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
    val center: Point2D get() = Point2D(left + width / 2f, top + height / 2f)
}

/**
 * Pure layout result containing calculated geometry for a Heap scene in one unified coordinate space.
 */
internal data class HeapSceneLayoutResult(
    val treeRegionBounds: Rect2D,
    val arrayRegionBounds: Rect2D,
    val treeNodeBounds: Map<String, Rect2D>,               // slotKey -> Rect2D (tree_slot:0 -> Rect)
    val treeConnectionLines: Map<String, LineSegment2D>,       // connectionKey -> LineSegment (boundary to boundary)
    val arrayCellBounds: Map<String, Rect2D>,              // slotKey -> Rect2D (array_slot:0 -> Rect)
    val arrayIndexLabelBounds: Map<String, Rect2D>,        // slotKey -> Rect2D (array_slot:0 -> Index Label Rect)
    val requiredSceneWidth: Float,
    val requiredSceneHeight: Float
)

/**
 * Pure Kotlin Multiplatform layout calculator for Heap scenes.
 * Contains no Compose or Android UI dependencies.
 */
internal fun heapSequenceCounts(scenes: List<VisualizationScene>): Pair<Int, Int> =
    (scenes.maxOfOrNull { scene -> scene.subScenes.firstOrNull { it.subPaneId == "heap_tree" }?.entities?.size ?: 0 } ?: 0) to
        (scenes.maxOfOrNull { scene -> scene.subScenes.firstOrNull { it.subPaneId == "heap_array" }?.entities?.size ?: 0 } ?: 0)

/** The largest measured text of each kind across the complete scenario, in dp. */
internal data class HeapSequenceTextMetrics(
    val node: Point2D = Point2D(0f, 0f),
    val badge: Point2D = Point2D(0f, 0f),
    val arrayValue: Point2D = Point2D(0f, 0f),
    val arrayIndex: Point2D = Point2D(0f, 0f)
)

/** Natural geometry for the maximum tree, array and text sizes across a scenario. */
internal fun heapSequenceNaturalLayout(
    counts: Pair<Int, Int>,
    text: HeapSequenceTextMetrics = HeapSequenceTextMetrics()
): HeapSceneLayoutResult {
    val nodeSize = maxOf(HeapSceneLayout.MIN_NODE_SIZE_DP, sqrt(text.node.x * text.node.x + text.node.y * text.node.y) + 8f)
    val cellWidth = maxOf(HeapSceneLayout.MIN_ARRAY_CELL_WIDTH_DP, text.arrayValue.x + 8f, text.arrayIndex.x + 8f)
    return HeapSceneLayout.calculateLayout(
        counts.first, counts.second, 0f, 0f,
        nodeSizeDp = nodeSize,
        levelGapDp = maxOf(HeapSceneLayout.MIN_LEVEL_GAP_DP, nodeSize + 8f, text.badge.y + 8f),
        arrayCellWidthDp = cellWidth,
        arrayCellHeightDp = maxOf(HeapSceneLayout.ARRAY_CELL_HEIGHT_DP, text.arrayValue.y + 8f),
        arrayIndexHeightDp = maxOf(HeapSceneLayout.ARRAY_INDEX_LABEL_HEIGHT_DP, text.arrayIndex.y + 4f)
    )
}

/** Extra canvas space for measured labels and the existing swap arcs, in dp. */
internal data class HeapSceneInsets(val left: Float, val top: Float, val right: Float, val bottom: Float)

internal fun heapSceneInsets(
    layout: HeapSceneLayoutResult,
    nodeText: Point2D,
    badgeText: Point2D,
    arrayText: Point2D,
    indexText: Point2D,
    animateSwaps: Boolean
): HeapSceneInsets {
    var left = 0f
    var top = 0f
    var right = layout.requiredSceneWidth
    var bottom = layout.requiredSceneHeight
    fun include(x: Float, y: Float, width: Float, height: Float, arc: Float = 0f) {
        left = minOf(left, x - arc)
        top = minOf(top, y - arc)
        right = maxOf(right, x + width + arc)
        bottom = maxOf(bottom, y + height + arc)
    }
    val treeArc = if (animateSwaps) 22f else 0f
    val arrayArc = if (animateSwaps) 8f else 0f
    layout.treeNodeBounds.forEach { (slot, node) ->
        include(node.left, node.top, node.width, node.height, treeArc + 1f)
        include(node.center.x - nodeText.x / 2, node.center.y - nodeText.y / 2, nodeText.x, nodeText.y, treeArc)
        if (badgeText.x > 0f && badgeText.y > 0f) {
            val index = slot.substringAfterLast(':').toIntOrNull() ?: 0
            val x = when {
                index == 0 -> node.center.x - badgeText.x / 2
                index % 2 != 0 -> node.left - badgeText.x - 3f
                else -> node.right + 3f
            }
            val y = if (index == 0) node.top - badgeText.y - 4f else node.center.y - badgeText.y / 2
            include(x, y, badgeText.x, badgeText.y, treeArc)
            if (animateSwaps) {
                // The target slot determines badge placement while the node moves.
                include(node.left - badgeText.x - 3f, node.center.y - badgeText.y / 2, badgeText.x, badgeText.y, treeArc)
                include(node.right + 3f, node.center.y - badgeText.y / 2, badgeText.x, badgeText.y, treeArc)
                include(node.center.x - badgeText.x / 2, node.top - badgeText.y - 4f, badgeText.x, badgeText.y, treeArc)
            }
        }
    }
    layout.arrayCellBounds.forEach { (slot, cell) ->
        include(cell.left, cell.top, cell.width, cell.height, 1f)
        include(cell.center.x - arrayText.x / 2, cell.center.y - arrayText.y / 2, arrayText.x, arrayText.y, arrayArc)
        layout.arrayIndexLabelBounds[slot]?.let { label ->
            include(cell.center.x - indexText.x / 2, label.top, indexText.x, indexText.y)
        }
    }
    return HeapSceneInsets(-left, -top, right - layout.requiredSceneWidth, bottom - layout.requiredSceneHeight)
}

internal object HeapSceneLayout {

    const val MIN_NODE_SIZE_DP = 40f
    const val MIN_LEVEL_GAP_DP = 48f
    const val MIN_ARRAY_CELL_WIDTH_DP = 36f
    const val ARRAY_CELL_HEIGHT_DP = 38f
    const val ARRAY_INDEX_LABEL_HEIGHT_DP = 16f
    const val MIN_HORIZONTAL_MARGIN_DP = 16f
    const val MIN_VERTICAL_MARGIN_DP = 20f
    const val BOTTOM_MARGIN_DP = 20f
    const val GAP_BETWEEN_REGIONS_DP = 20f

    fun calculateLayout(
        treeElementCount: Int,
        arrayElementCount: Int,
        availableWidthDp: Float,
        availableHeightDp: Float,
        nodeSizeDp: Float = MIN_NODE_SIZE_DP,
        levelGapDp: Float = MIN_LEVEL_GAP_DP,
        arrayCellWidthDp: Float = MIN_ARRAY_CELL_WIDTH_DP,
        arrayCellHeightDp: Float = ARRAY_CELL_HEIGHT_DP,
        arrayIndexHeightDp: Float = ARRAY_INDEX_LABEL_HEIGHT_DP
    ): HeapSceneLayoutResult {
        if (treeElementCount <= 0 && arrayElementCount <= 0) {
            return HeapSceneLayoutResult(
                treeRegionBounds = Rect2D(0f, 0f, 0f, 0f),
                arrayRegionBounds = Rect2D(0f, 0f, 0f, 0f),
                treeNodeBounds = emptyMap(),
                treeConnectionLines = emptyMap(),
                arrayCellBounds = emptyMap(),
                arrayIndexLabelBounds = emptyMap(),
                requiredSceneWidth = 0f,
                requiredSceneHeight = 0f
            )
        }

        val treeMaxLevel = if (treeElementCount > 0) log2(treeElementCount.toDouble()).toInt() else 0
        val treeLevelsCount = treeMaxLevel + 1

        val requiredTreeWidth = max(availableWidthDp, MIN_HORIZONTAL_MARGIN_DP * 2 + max(1, treeElementCount) * nodeSizeDp)
        val requiredTreeHeight = if (treeElementCount > 0) MIN_VERTICAL_MARGIN_DP * 2 + treeLevelsCount * levelGapDp else 0f

        val arrayElCount = max(1, arrayElementCount)
        val cellWidth = max(arrayCellWidthDp, (availableWidthDp - MIN_HORIZONTAL_MARGIN_DP * 2) / arrayElCount)
        val requiredArrayWidth = cellWidth * arrayElCount + MIN_HORIZONTAL_MARGIN_DP * 2
        val requiredArrayHeight = arrayCellHeightDp + arrayIndexHeightDp + BOTTOM_MARGIN_DP

        val requiredSceneWidth = max(requiredTreeWidth, requiredArrayWidth)
        val requiredSceneHeight = (if (treeElementCount > 0) requiredTreeHeight + GAP_BETWEEN_REGIONS_DP else 0f) + requiredArrayHeight

        val treeRegionBounds = Rect2D(0f, 0f, requiredSceneWidth, requiredTreeHeight)
        val arrayRegionBounds = Rect2D(0f, if (treeElementCount > 0) requiredTreeHeight + GAP_BETWEEN_REGIONS_DP else 0f, requiredSceneWidth, requiredArrayHeight)

        // 1. Calculate Tree Node Bounds
        val nodeBounds = mutableMapOf<String, Rect2D>()
        for (i in 0 until treeElementCount) {
            val slotKey = "tree_slot:$i"
            val level = log2((i + 1).toDouble()).toInt()
            val levelStartIdx = (2.0.pow(level) - 1).toInt()
            val posInLevel = i - levelStartIdx
            val itemsInLevel = 2.0.pow(level).toInt()

            val levelY = treeRegionBounds.top + MIN_VERTICAL_MARGIN_DP + level * levelGapDp
            val colSpacing = requiredSceneWidth / (itemsInLevel + 1)
            val levelX = colSpacing * (posInLevel + 1) - nodeSizeDp / 2f

            nodeBounds[slotKey] = Rect2D(
                left = max(0f, levelX),
                top = max(0f, levelY),
                width = nodeSizeDp,
                height = nodeSizeDp
            )
        }

        // 2. Calculate Tree Connection Lines (Parent Boundary -> Child Boundary)
        val connectionLines = mutableMapOf<String, LineSegment2D>()
        for (i in 0 until treeElementCount) {
            val parentSlotKey = "tree_slot:$i"
            val parentRect = nodeBounds[parentSlotKey] ?: continue
            val parentCenter = parentRect.center
            val radius = parentRect.width / 2f

            val leftChildIdx = 2 * i + 1
            if (leftChildIdx < treeElementCount) {
                val leftSlotKey = "tree_slot:$leftChildIdx"
                val leftRect = nodeBounds[leftSlotKey]
                if (leftRect != null) {
                    val childCenter = leftRect.center
                    val dX = childCenter.x - parentCenter.x
                    val dY = childCenter.y - parentCenter.y
                    val dist = max(0.001f, sqrt(dX * dX + dY * dY))

                    val startPoint = Point2D(
                        x = parentCenter.x + (dX / dist) * radius,
                        y = parentCenter.y + (dY / dist) * radius
                    )
                    val endPoint = Point2D(
                        x = childCenter.x - (dX / dist) * radius,
                        y = childCenter.y - (dY / dist) * radius
                    )

                    connectionLines["branch:$parentSlotKey->$leftSlotKey"] = LineSegment2D(
                        start = startPoint,
                        end = endPoint
                    )
                }
            }

            val rightChildIdx = 2 * i + 2
            if (rightChildIdx < treeElementCount) {
                val rightSlotKey = "tree_slot:$rightChildIdx"
                val rightRect = nodeBounds[rightSlotKey]
                if (rightRect != null) {
                    val childCenter = rightRect.center
                    val dX = childCenter.x - parentCenter.x
                    val dY = childCenter.y - parentCenter.y
                    val dist = max(0.001f, sqrt(dX * dX + dY * dY))

                    val startPoint = Point2D(
                        x = parentCenter.x + (dX / dist) * radius,
                        y = parentCenter.y + (dY / dist) * radius
                    )
                    val endPoint = Point2D(
                        x = childCenter.x - (dX / dist) * radius,
                        y = childCenter.y - (dY / dist) * radius
                    )

                    connectionLines["branch:$parentSlotKey->$rightSlotKey"] = LineSegment2D(
                        start = startPoint,
                        end = endPoint
                    )
                }
            }
        }

        // 3. Calculate Array Cell Bounds and Index Label Bounds
        val arrayBounds = mutableMapOf<String, Rect2D>()
        val arrayIndexLabelBounds = mutableMapOf<String, Rect2D>()

        for (i in 0 until arrayElementCount) {
            val slotKey = "array_slot:$i"
            val cellX = MIN_HORIZONTAL_MARGIN_DP + i * cellWidth
            val cellY = arrayRegionBounds.top + 4f

            val cellRect = Rect2D(
                left = max(0f, cellX),
                top = max(0f, cellY),
                width = cellWidth - 4f, // Leave 4dp gap between array cells
                height = arrayCellHeightDp
            )
            arrayBounds[slotKey] = cellRect

            arrayIndexLabelBounds[slotKey] = Rect2D(
                left = cellRect.left,
                top = cellRect.bottom + 2f,
                width = cellRect.width,
                height = arrayIndexHeightDp
            )
        }

        return HeapSceneLayoutResult(
            treeRegionBounds = treeRegionBounds,
            arrayRegionBounds = arrayRegionBounds,
            treeNodeBounds = nodeBounds,
            treeConnectionLines = connectionLines,
            arrayCellBounds = arrayBounds,
            arrayIndexLabelBounds = arrayIndexLabelBounds,
            requiredSceneWidth = requiredSceneWidth,
            requiredSceneHeight = requiredSceneHeight
        )
    }

    fun calculateLayout(
        totalElements: Int,
        availableWidthDp: Float,
        availableHeightDp: Float
    ): HeapSceneLayoutResult {
        return calculateLayout(
            treeElementCount = totalElements,
            arrayElementCount = totalElements,
            availableWidthDp = availableWidthDp,
            availableHeightDp = availableHeightDp
        )
    }
}
