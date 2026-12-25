package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.min

internal data class HashTableLoadFactorPresentation(
    val currentSize: Int,
    val currentCapacity: Int,
    val currentLoadFactor: Double,
    val triggerSize: Int? = null,
    val triggerCapacity: Int? = null,
    val triggerLoadFactor: Double? = null
)

internal object HashTableLessonDetailsLayout {
    const val OPERATIONS_VISUAL_WEIGHT = 1.3f
    const val APPLICATIONS_VISUAL_WEIGHT = 1.2f
    const val SECTION_GAP_DP = 3f

    fun resolveMeasuredAllocation(
        availableHeightPx: Int,
        headerHeightPx: Int,
        fullStepsHeightPx: Int,
        stepsHeaderHeightPx: Int,
        gapPx: Int,
        stepsExplanationSpacingPx: Int,
        minimumExplanationViewportPx: Int = 1
    ): HashTableDetailsAllocation {
        val safeAvailable = availableHeightPx.coerceAtLeast(0)
        val safeHeader = headerHeightPx.coerceAtLeast(0)
        val safeFullSteps = fullStepsHeightPx.coerceAtLeast(0)
        val safeStepsHeader = stepsHeaderHeightPx.coerceAtLeast(0)
        val safeGap = gapPx.coerceAtLeast(0)
        val safeStepsSpacing = stepsExplanationSpacingPx.coerceAtLeast(0)
        val safeMinimumExplanation = minimumExplanationViewportPx.coerceAtLeast(1)
        if (safeHeader + safeGap + safeFullSteps <= safeAvailable) {
            return HashTableDetailsAllocation(
                mode = HashTableDetailsAllocationMode.FULL_CONTENT,
                headerViewportHeightPx = safeHeader,
                stepsViewportHeightPx = safeFullSteps,
                gapPx = safeGap
            )
        }

        val minimumScrollableStepsHeight = safeStepsHeader + safeStepsSpacing + safeMinimumExplanation
        val remainingForSteps = (safeAvailable - safeHeader - safeGap).coerceAtLeast(0)
        if (remainingForSteps >= minimumScrollableStepsHeight) {
            return HashTableDetailsAllocation(
                mode = HashTableDetailsAllocationMode.SCROLLING_EXPLANATION,
                headerViewportHeightPx = safeHeader,
                stepsViewportHeightPx = remainingForSteps,
                gapPx = safeGap
            )
        }

        val usableGap = if (safeAvailable >= 3) minOf(safeGap, safeAvailable - 2) else 0
        val contentHeight = (safeAvailable - usableGap).coerceAtLeast(0)
        if (contentHeight >= minimumScrollableStepsHeight + 1) {
            return HashTableDetailsAllocation(
                mode = HashTableDetailsAllocationMode.SCROLLING_SECTIONS,
                headerViewportHeightPx = contentHeight - minimumScrollableStepsHeight,
                stepsViewportHeightPx = minimumScrollableStepsHeight,
                gapPx = usableGap
            )
        }

        val headerViewport = when {
            contentHeight >= 2 -> contentHeight / 2
            contentHeight == 1 -> 1
            else -> 0
        }
        return HashTableDetailsAllocation(
            mode = HashTableDetailsAllocationMode.CONSTRAINED_SECTIONS,
            headerViewportHeightPx = headerViewport,
            stepsViewportHeightPx = contentHeight - headerViewport,
            gapPx = usableGap
        )
    }
}

internal enum class HashTableDetailsAllocationMode {
    FULL_CONTENT,
    SCROLLING_EXPLANATION,
    SCROLLING_SECTIONS,
    CONSTRAINED_SECTIONS
}

internal data class HashTableDetailsAllocation(
    val mode: HashTableDetailsAllocationMode,
    val headerViewportHeightPx: Int,
    val stepsViewportHeightPx: Int,
    val gapPx: Int
)

internal data class HashTableOperationsLayoutResult(
    val loadCardBounds: Rect2D,
    val oldHeadingBounds: Rect2D,
    val oldSlotBounds: Map<Int, Rect2D>,
    val currentHeadingBounds: Rect2D,
    val currentSlotBounds: Map<Int, Rect2D>,
    val currentIndexBounds: Map<Int, Rect2D>,
    val rehashArrow: LineSegment2D?,
    val rehashRouteY: Float?,
    val requiredSceneWidth: Float,
    val requiredSceneHeight: Float,
    val transferHeight: Float = 34f
)

/** Follow the same three-segment route as the displayed rehash arrow. */
internal fun rehashMarkerPosition(line: LineSegment2D, routeY: Float, progress: Float): Point2D {
    val points = listOf(line.start, Point2D(line.start.x, routeY), Point2D(line.end.x, routeY), line.end)
    val lengths = points.zipWithNext().map { (a, b) -> kotlin.math.abs(b.x - a.x) + kotlin.math.abs(b.y - a.y) }
    val total = lengths.sum()
    if (total <= 0f) return line.start
    var distance = total * progress.coerceIn(0f, 1f)
    lengths.forEachIndexed { index, length ->
        if (length > 0f && distance <= length) {
            val fraction = distance / length
            val a = points[index]
            val b = points[index + 1]
            return Point2D(a.x + (b.x - a.x) * fraction, a.y + (b.y - a.y) * fraction)
        }
        distance -= length
    }
    return line.end
}

internal data class HashOperationsMetrics(
    val slotWidth: Float = 43f,
    val transferHeight: Float = 34f,
    val currentHeight: Float = 50f,
    val oldHeadingHeight: Float = 15f,
    val currentHeadingHeight: Float = 17f,
    val indexHeight: Float = 14f,
    val currentHeadingWidth: Float = 188f
) {
    val sceneWidth: Float get() = maxOf(400f, 24f + 8 * slotWidth + 7 * 4f,
        24f + 4 * slotWidth + 4 * 4f + currentHeadingWidth)
}

internal data class RehashFlight(val source: Rect2D, val target: Rect2D, val entry: HashOpEntry, val routeY: Float, val height: Float) {
    fun boundsAt(progress: Float): Rect2D {
        val p = rehashMarkerPosition(LineSegment2D(source.center, target.center), routeY, progress)
        return Rect2D(p.x - source.width / 2f, p.y - height / 2f, source.width, height)
    }
}

internal fun rehashFlight(step: OperationsTraceStep, layout: HashTableOperationsLayoutResult): RehashFlight? {
    if (step.activeOp != HashOpType.RESIZE_REHASH || layout.rehashArrow == null) return null
    val key = step.activeKey ?: return null
    val sourceIndex = step.oldBuckets?.indexOfFirst { it?.key == key } ?: -1
    if (sourceIndex < 0) return null
    val destination = step.targetIndex ?: return null
    val entry = step.buckets.getOrNull(destination) ?: return null
    if (entry.key != key || step.oldBuckets?.getOrNull(sourceIndex) != entry) return null
    return RehashFlight(layout.oldSlotBounds.getValue(sourceIndex), layout.currentSlotBounds.getValue(destination), entry,
        layout.rehashRouteY ?: return null, layout.transferHeight)
}

internal object HashTableOperationsSceneLayout {
    const val SCENE_WIDTH_DP = 400f
    const val MARGIN_DP = 12f
    const val SLOT_WIDTH_DP = 43f
    const val SLOT_GAP_DP = 4f
    const val LOAD_CARD_TOP_DP = 8f
    const val CARD_TO_OLD_HEADING_GAP_DP = 6f
    const val HEADING_TO_ROW_GAP_DP = 4f
    const val ROW_TO_CURRENT_HEADING_GAP_DP = 6f
    const val CURRENT_MARKER_HEIGHT_DP = 16f
    const val INDEX_GAP_DP = 2f
    const val SCENE_BOTTOM_PADDING_DP = 7f

    fun loadFactorPresentation(step: OperationsTraceStep): HashTableLoadFactorPresentation {
        val triggerCapacity = if (step.isThresholdExceeded) step.oldCapacity ?: step.capacity else null
        val triggerSize = if (step.isThresholdExceeded) step.size + 1 else null
        return HashTableLoadFactorPresentation(
            currentSize = step.size,
            currentCapacity = step.capacity,
            currentLoadFactor = step.loadFactor,
            triggerSize = triggerSize,
            triggerCapacity = triggerCapacity,
            triggerLoadFactor = if (triggerSize != null && triggerCapacity != null) {
                triggerSize.toDouble() / triggerCapacity
            } else null
        )
    }

    fun calculate(step: OperationsTraceStep, measuredLoadCardHeightDp: Float, metrics: HashOperationsMetrics = HashOperationsMetrics()): HashTableOperationsLayoutResult {
        val cardHeight = measuredLoadCardHeightDp.coerceAtLeast(0f)
        val cardBottom = LOAD_CARD_TOP_DP + cardHeight
        val oldHeadingTop = cardBottom + CARD_TO_OLD_HEADING_GAP_DP
        val oldHeadingHeight = metrics.oldHeadingHeight
        val oldSlotTop = oldHeadingTop + oldHeadingHeight + HEADING_TO_ROW_GAP_DP
        val oldSlotHeight = metrics.transferHeight
        val currentHeadingTop = oldSlotTop + oldSlotHeight + ROW_TO_CURRENT_HEADING_GAP_DP
        val currentHeadingHeight = metrics.currentHeadingHeight
        val corridorHeight = maxOf(CURRENT_MARKER_HEIGHT_DP, metrics.transferHeight + 4f)
        val currentSlotTop = currentHeadingTop + currentHeadingHeight + corridorHeight
        val currentSlotHeight = metrics.currentHeight
        val indexTop = currentSlotTop + currentSlotHeight + INDEX_GAP_DP
        val indexHeight = metrics.indexHeight
        val requiredSceneHeight = indexTop + indexHeight + SCENE_BOTTOM_PADDING_DP

        fun slots(capacity: Int, top: Float, height: Float): Map<Int, Rect2D> =
            (0 until capacity).associateWith { index ->
                Rect2D(MARGIN_DP + index * (metrics.slotWidth + SLOT_GAP_DP), top, metrics.slotWidth, height)
            }
        val old = slots(step.oldCapacity ?: 4, oldSlotTop, oldSlotHeight)
        val current = slots(step.capacity, currentSlotTop, currentSlotHeight)
        val indices = current.mapValues { (_, bounds) -> Rect2D(bounds.left, indexTop, bounds.width, indexHeight) }
        val oldIndex = step.oldBuckets?.indexOfFirst { it?.key == step.activeKey } ?: -1
        val target = step.targetIndex
        val arrow = if (step.activeOp == HashOpType.RESIZE_REHASH && oldIndex >= 0 && target != null && step.buckets.getOrNull(target)?.key == step.activeKey) {
            LineSegment2D(old.getValue(oldIndex).center.copy(y = old.getValue(oldIndex).bottom), current.getValue(target).center.copy(y = current.getValue(target).top))
        } else null
        val oldWidth = old.values.maxOf { it.right } - MARGIN_DP
        val currentHeadingLeft = old.values.maxOf { it.right } + SLOT_GAP_DP
        return HashTableOperationsLayoutResult(
            loadCardBounds = Rect2D(MARGIN_DP, LOAD_CARD_TOP_DP, metrics.sceneWidth - MARGIN_DP * 2f, cardHeight),
            oldHeadingBounds = Rect2D(MARGIN_DP, oldHeadingTop, oldWidth, oldHeadingHeight),
            oldSlotBounds = old,
            currentHeadingBounds = Rect2D(currentHeadingLeft, currentHeadingTop, metrics.sceneWidth - MARGIN_DP - currentHeadingLeft, currentHeadingHeight),
            currentSlotBounds = current,
            currentIndexBounds = indices,
            rehashArrow = arrow,
            rehashRouteY = arrow?.let { currentSlotTop - metrics.transferHeight / 2f - 2f },
            requiredSceneWidth = metrics.sceneWidth,
            requiredSceneHeight = requiredSceneHeight,
            transferHeight = metrics.transferHeight
        )
    }

    fun initialFitScale(viewportWidth: Float, viewportHeight: Float, sceneHeightDp: Float): Float =
        min(1f, min(viewportWidth / SCENE_WIDTH_DP, viewportHeight / sceneHeightDp))
}
