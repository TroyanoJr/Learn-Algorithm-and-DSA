package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.sqrt

/** Transient rendering only: the source remains intact until all grouped copies arrive. */
internal data class ArrayGroupedCopy(
    val sourceFrame: ArraySceneFrame,
    val sources: List<ArrayValueTarget>,
    val destinations: List<ArrayValueTarget>
) {
    fun valuesAt(progress: Float): List<ArrayValueTarget> {
        val from = sources.associateBy { it.entity.elementId }
        val t = progress.coerceIn(0f, 1f)
        return destinations.map { target ->
            val source = from.getValue(target.entity.elementId).bounds
            target.copy(bounds = target.bounds.copy(
                left = source.left + (target.bounds.left - source.left) * t,
                top = source.top + (target.bounds.top - source.top) * t
            ))
        }
    }
}

/** Recognize the actual old-to-new storage transition, not a transfer by equal displayed value. */
internal fun arrayGroupedCopy(before: ArraySceneFrame?, after: ArraySceneFrame, layout: ArraySceneLayoutResult): ArrayGroupedCopy? {
    if (before == null || after.snapshotIndex != before.snapshotIndex + 1) return null
    if (before.regions.filter { it.visible }.map { it.key } != listOf("primary", "secondary") ||
        after.regions.filter { it.visible }.map { it.key } != listOf("secondary")) return null
    val sources = arrayValueTargets(before, layout)
    val destinations = arrayValueTargets(after, layout)
    if (sources.isEmpty() || sources.any { !it.entity.slotKey.startsWith("primary:") } ||
        destinations.any { !it.entity.slotKey.startsWith("secondary:") }) return null
    val ids = sources.associateBy { it.entity.elementId }
    if (ids.size != sources.size || destinations.size != sources.size ||
        destinations.map { it.entity.elementId }.toSet() != ids.keys) return null
    if (destinations.any { target ->
            val source = ids.getValue(target.entity.elementId).entity
            source.dataValue != target.entity.dataValue ||
                source.slotKey.substringAfterLast(':') != target.entity.slotKey.substringAfterLast(':')
        }) return null
    return ArrayGroupedCopy(before, sources, destinations)
}

/** The moving cursor is not an array element; the elements and their memory addresses stay fixed. */
internal fun arrayTraversalCursor(before: ArraySceneFrame?, after: ArraySceneFrame, layout: ArraySceneLayoutResult): List<Point2D> {
    if (before == null || after.snapshotIndex != before.snapshotIndex + 1 ||
        before.detailsLabel != "Traversal Status" || after.detailsLabel != "Traversal Status") return emptyList()
    val old = before.regions.singleOrNull()?.highlightedIndices?.singleOrNull() ?: return emptyList()
    val next = after.regions.singleOrNull()?.highlightedIndices?.singleOrNull() ?: return emptyList()
    if (next != old + 1) return emptyList()
    val cells = layout.regionLayouts["array"]?.cellBounds ?: return emptyList()
    val a = cells[old] ?: return emptyList()
    val b = cells[next] ?: return emptyList()
    // The production traversal uses a single row. Do not invent a cross-row route.
    if (a.top != b.top) return emptyList()
    return listOf(Point2D(a.center.x, a.top - 5f), Point2D(b.center.x, b.top - 5f))
}

/** Return only reference paths explicitly highlighted by the target trace snapshot.
 * Variant traces identify a single pointer operation; singly linked lists also retain
 * historical highlights, so only newly emphasized or changed links are animated there. */
internal fun linkedReferenceMotionKeys(before: VisualizationScene?, after: VisualizationScene, variant: Boolean): Set<String> {
    if (before == null || after.stepIndex != before.stepIndex + 1) return emptySet()
    val previous = before.subScenes.flatMap { it.connections }.associateBy { it.connectionKey }
    return after.subScenes.flatMap { it.connections }.filter { connection ->
        if (connection.visualState != ConnectionVisualState.HIGHLIGHTED || connection.toVisualKey.contains(":null:")) false
        else if (variant) connection.type == ConnectionType.POINTER_LINK
        else previous[connection.connectionKey]?.let {
            it.visualState != ConnectionVisualState.HIGHLIGHTED ||
                it.fromVisualKey != connection.fromVisualKey || it.toVisualKey != connection.toVisualKey
        } ?: true
    }.map { it.connectionKey }.toSet()
}

/** Identify rewiring (a new actual target) separately from traversal of an existing edge. */
internal fun linkedRewireKeys(before: VisualizationScene?, after: VisualizationScene, variant: Boolean): Set<String> {
    val eligible = linkedReferenceMotionKeys(before, after, variant)
    val previous = before?.subScenes.orEmpty().flatMap { it.connections }.associateBy { it.connectionKey }
    return after.subScenes.flatMap { it.connections }.filter { c ->
        c.connectionKey in eligible && previous[c.connectionKey]?.let {
            it.fromVisualKey == c.fromVisualKey && it.toVisualKey == c.toVisualKey
        } != true
    }.map { it.connectionKey }.toSet()
}

/** Arc-length prefix: newly assigned references grow along their real routed edge. */
internal fun b2RoutePrefix(route: List<Point2D>, progress: Float): List<Point2D> {
    if (route.size < 2 || progress >= 1f) return route
    if (progress <= 0f) return listOf(route.first())
    val lengths = route.zipWithNext().map { (a, b) ->
        val dx = b.x - a.x; val dy = b.y - a.y
        sqrt(dx * dx + dy * dy)
    }
    val total = lengths.sum()
    if (total <= 0f) return listOf(route.first())
    var distance = total * progress
    val prefix = mutableListOf(route.first())
    for (i in lengths.indices) {
        val length = lengths[i]
        if (length <= 0f) continue
        val a = route[i]; val b = route[i + 1]
        if (distance <= length) {
            val t = distance / length
            val end = Point2D(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            if (end != prefix.last()) prefix += end
            return prefix
        }
        prefix += b
        distance -= length
    }
    return route
}

internal fun b2PointAlongRoute(route: List<Point2D>, progress: Float): Point2D? =
    b2RoutePrefix(route, progress).lastOrNull()

/** One locator for the matrix coordinate and its actual contiguous-storage offset.
 * Read/write operate on the same logical cell; neither representation is a copy. */
internal data class MatrixAddressMotion(val cell: MatrixCell, val offset: Int, val write: Boolean,
    val coordinateRoute: List<Point2D>, val storageRoute: List<Point2D>)

internal fun matrixAddressMotion(before: MatrixStep?, after: MatrixStep, layout: MatrixLayout): MatrixAddressMotion? {
    val active = after.active ?: return null
    if (before == null || before.columnMajorStorage != after.columnMajorStorage) return null
    val offset = after.offset(active)
    val matrix = layout.matrix[active] ?: return null
    val storage = layout.storage[offset] ?: return null
    val prior = before.values.getOrNull(active.row)?.getOrNull(active.column) ?: return null
    val current = after.values.getOrNull(active.row)?.getOrNull(active.column) ?: return null
    val write = prior != current
    // Travel along the inside edge of the selected cell. This keeps the pointer
    // away from its number, index labels and the accepted context text.
    fun path(r: Rect2D): List<Point2D> {
        val y = if (write) r.bottom - 3f else r.top + 3f
        return listOf(Point2D(r.left + 5f, y), Point2D(r.right - 5f, y))
    }
    return MatrixAddressMotion(active, offset, write, path(matrix), path(storage))
}
