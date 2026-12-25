package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs
import kotlin.math.sqrt

/** Keep zero stagger delays zero; all positive durations follow the playback multiplier. */
internal fun divideConquerMotionMillis(base: Int, speed: Float): Int {
    require(base >= 0 && speed.isFinite() && speed > 0f)
    return if (base == 0) 0 else (base / speed).toInt().coerceAtLeast(1)
}

/** A single adjacent, identity-preserving merge write (or its reversal). */
internal data class MergeFundamentalsTransfer(
    val before: MergeSortFundamentalsSceneFrame,
    val after: MergeSortFundamentalsSceneFrame,
    val origin: MergeElementOrigin,
    val destinationIndex: Int,
    val value: Int,
    val reverse: Boolean,
    val route: List<Point2D>,
    val travel: List<Point2D>
) {
    fun indicatorStep(target: MergeFundamentalsTraceStep): MergeFundamentalsTraceStep =
        if (reverse) target else target.copy(
            i = before.step.i, j = before.step.j,
            mergedResult = before.step.mergedResult, outputOrigins = before.step.outputOrigins,
            leftExhausted = before.step.leftExhausted, rightExhausted = before.step.rightExhausted
        )

    private val lengths = travel.zipWithNext { a, b ->
        val dx = b.x - a.x
        val dy = b.y - a.y
        sqrt(dx * dx + dy * dy)
    }
    private val totalLength = lengths.sum()

    /** Traverse at constant distance per fraction, reversing the same polyline on Previous. */
    fun carrierBounds(fraction: Float): Rect2D {
        val p = if (reverse) 1f - fraction.coerceIn(0f, 1f) else fraction.coerceIn(0f, 1f)
        var remaining = totalLength * p
        var center = travel.last()
        for (index in lengths.indices) {
            val length = lengths[index]
            if (remaining <= length && length > 0f) {
                val a = travel[index]
                val b = travel[index + 1]
                val t = (remaining / length).coerceIn(0f, 1f)
                center = Point2D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
                break
            }
            remaining -= length
        }
        // Preserve the approved compact carrier on the long leg. Narrow it only in
        // the existing 11 dp gap above the output row, then restore its height.
        val height = when {
            center.y <= 182f -> 14f
            center.y < 196f -> 14f - 4f * (center.y - 182f) / 14f
            center.y <= 207f -> 10f
            center.y < 217f -> 10f + 4f * (center.y - 207f) / 10f
            else -> 14f
        }
        return Rect2D(center.x - 8f, center.y - height / 2f, 16f, height)
    }
}

internal fun mergeFundamentalsTransfer(
    previous: MergeSortFundamentalsSceneFrame?,
    current: MergeSortFundamentalsSceneFrame,
    layout: MergeSortFundamentalsSceneLayoutResult
): MergeFundamentalsTransfer? {
    if (previous == null || abs(previous.snapshotIndex - current.snapshotIndex) != 1) return null
    val reverse = previous.snapshotIndex > current.snapshotIndex
    val before = if (reverse) current else previous
    val after = if (reverse) previous else current
    val a = before.step
    val b = after.step
    if (a.leftArr != b.leftArr || a.rightArr != b.rightArr || b.k != a.k + 1 ||
        b.mergedResult.dropLast(1) != a.mergedResult || b.outputOrigins.dropLast(1) != a.outputOrigins) return null
    if (b.event !in setOf(MergeStepEvent.TAKE_LEFT, MergeStepEvent.TAKE_RIGHT, MergeStepEvent.FLUSH_REMAINING)) return null
    val origin = b.selectedOrigin ?: return null
    val dest = b.destinationIndex ?: return null
    val value = b.takenVal ?: return null
    if (dest != a.k || b.outputOrigins.lastOrNull() != origin || b.mergedResult.lastOrNull() != value) return null
    val sourceBounds = when (origin.source) {
        MergeSource.LEFT -> layout.leftCellBounds[origin.index]
        MergeSource.RIGHT -> layout.rightCellBounds[origin.index]
    } ?: return null
    val outputBounds = layout.outputCellBounds[dest] ?: return null
    val original = layout.transferRoutes[after.snapshotIndex] ?: return null
    if (original.size != 6) return null
    // Follow the existing orthogonal transfer corridor, inset the right segment and
    // center the lower segment between the output pointer row and the output cells.
    val routeX = layout.requiredSceneWidth - 9f
    val lowerY = (layout.outputMarkerBounds.values.maxOf { it.bottom } + outputBounds.top) / 2f
    val upperY = original[1].y - 2f
    val route = listOf(original.first(), Point2D(original[1].x, upperY), Point2D(routeX, upperY),
        Point2D(routeX, lowerY), Point2D(outputBounds.center.x, lowerY), original.last())
    return MergeFundamentalsTransfer(before, after, origin, dest, value, reverse, route,
        listOf(sourceBounds.center) + route + outputBounds.center)
}
