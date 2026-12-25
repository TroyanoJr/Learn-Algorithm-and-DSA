package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs

/** Motion is presentation-only; the current frame remains the sole teaching state. */
internal fun searchingFocusIndex(frame: SearchSortSceneFrame): Int? = when (frame.meta.algorithm) {
    SearchSortAlgorithm.LINEAR_SEARCH -> frame.meta.currentIndex
    SearchSortAlgorithm.BINARY_SEARCH -> frame.meta.midIndex
    else -> null
}?.takeIf { it in frame.values.indices }

internal fun searchingAdjacentMotionStep(previous: SearchSortSceneFrame?, current: SearchSortSceneFrame): Boolean {
    if (previous == null || previous.visualMode != SearchSortVisualMode.CELLS ||
        current.visualMode != SearchSortVisualMode.CELLS || previous.meta.algorithm != current.meta.algorithm ||
        previous.values != current.values || abs(previous.scene.stepIndex - current.scene.stepIndex) != 1) return false
    val from = searchingFocusIndex(previous) ?: return false
    val to = searchingFocusIndex(current) ?: return false
    return from != to || previous.meta.leftIndex != current.meta.leftIndex || previous.meta.rightIndex != current.meta.rightIndex
}

private fun searchLerp(a: Float, b: Float, fraction: Float): Float = a + (b - a) * fraction

internal fun searchingFocusBounds(previous: SearchSortSceneFrame, current: SearchSortSceneFrame,
    layout: SearchSortSceneLayoutResult, fraction: Float): Rect2D? {
    if (!searchingAdjacentMotionStep(previous, current)) return null
    val from = searchingFocusIndex(previous)?.let { layout.cellBounds[it] } ?: return null
    val to = searchingFocusIndex(current)?.let { layout.cellBounds[it] } ?: return null
    val t = fraction.coerceIn(0f, 1f)
    if (t == 0f) return from
    if (t == 1f) return to
    return Rect2D(searchLerp(from.left, to.left, t), from.top, from.width, from.height)
}

internal data class SearchingPointerPose(val label: String, val bounds: Rect2D)

/** Preserve the original combined L,M / M,R labels at exact frames. During transit,
 * nearby labels share a compact marker so that converging pointers remain readable. */
internal fun searchingPointerPoses(previous: SearchSortSceneFrame?, current: SearchSortSceneFrame,
    layout: SearchSortSceneLayoutResult, fraction: Float): List<SearchingPointerPose> {
    fun canonical(frame: SearchSortSceneFrame) = SearchSortSceneLayout.pointerBounds(frame, layout)
        .map { (label, bounds) -> SearchingPointerPose(label, bounds) }
    if (previous == null || !searchingAdjacentMotionStep(previous, current)) return canonical(current)
    val t = fraction.coerceIn(0f, 1f)
    if (t == 0f) return canonical(previous)
    if (t == 1f) return canonical(current)
    if (current.meta.algorithm != SearchSortAlgorithm.BINARY_SEARCH) return emptyList()
    val from = listOf(previous.meta.leftIndex, previous.meta.midIndex, previous.meta.rightIndex)
    val to = listOf(current.meta.leftIndex, current.meta.midIndex, current.meta.rightIndex)
    val labels = listOf("L", "M", "R")
    val positions = labels.indices.mapNotNull { i ->
        val a = from[i]?.let { layout.cellBounds[it] } ?: return@mapNotNull null
        val b = to[i]?.let { layout.cellBounds[it] } ?: return@mapNotNull null
        labels[i] to searchLerp(a.center.x, b.center.x, t)
    }.sortedBy { it.second }
    if (positions.size != labels.size) return canonical(current)
    val groups = mutableListOf<MutableList<Pair<String, Float>>>()
    for (point in positions) {
        val last = groups.lastOrNull()
        if (last != null && point.second - last.last().second < 20f) last.add(point)
        else groups.add(mutableListOf(point))
    }
    val cell = layout.cellBounds.values.first()
    return groups.map { group ->
        val center = group.map { it.second }.average().toFloat()
        // Single labels need less space than the original 40 dp cell-wide marker.
        val width = if (group.size == 1) 20f else cell.width
        SearchingPointerPose(group.sortedBy { labels.indexOf(it.first) }.joinToString(",") { it.first },
            Rect2D(center - width / 2f, cell.top - 24f, width, 20f))
    }
}
