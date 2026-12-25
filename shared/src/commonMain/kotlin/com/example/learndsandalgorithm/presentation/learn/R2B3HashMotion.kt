package com.example.learndsandalgorithm.presentation.learn

internal data class HashEntryFlight(val entity: VisualEntity, val target: Rect2D, val route: List<Point2D>, val tileHeight: Float) {
    fun boundsAt(progress: Float): Rect2D {
        val point = b2PointAlongRoute(route, progress) ?: target.center
        return target.copy(left = point.x - target.width / 2, top = point.y - tileHeight / 2, height = tileHeight)
    }
}

internal fun hashAddedEntry(before: VisualizationScene?, after: VisualizationScene): VisualEntity? {
    if (before == null || after.stepIndex != before.stepIndex + 1) return null
    val meta = after.hashTableMeta ?: return null
    if (meta.event != HashTableEvent.INSERT_ENTRY && meta.collisionEvent !in setOf(CollisionTraceEvent.INSERT_ENTRY, CollisionTraceEvent.CHAIN_NODE)) return null
    val oldIds = before.subScenes.flatMap { it.entities }.filter { it.entryKey != null }.map { it.elementId }.toSet()
    return after.subScenes.flatMap { it.entities }.filter { it.entryKey == meta.activeKey && it.entryKey != null && it.elementId !in oldIds }.singleOrNull()
}

internal fun hashEntryFlight(before: VisualizationScene?, after: VisualizationScene, layout: HashTableSceneLayoutResult, laneHeight: Float): HashEntryFlight? {
    val entity = hashAddedEntry(before, after) ?: return null
    if (laneHeight <= 0 || entity.slotKey.startsWith("chain_slot:")) return null
    val target = layout.entryBounds[entity.slotKey] ?: layout.bucketBounds[entity.slotKey] ?: return null
    val label = layout.targetArrowBounds.values.firstOrNull() ?: return null
    val y = label.top - laneHeight / 2f
    val x = if (after.hashTableMeta?.strategy == CollisionStrategy.LINEAR_PROBING) target.center.x
        else (layout.keyBadgeBounds?.center?.x ?: target.center.x).coerceIn(target.width / 2f + 2f, layout.requiredSceneWidth - target.width / 2f - 2f)
    return HashEntryFlight(entity, target, listOf(Point2D(x, y), Point2D(target.center.x, y), target.center), minOf(target.height, laneHeight - 8f))
}

internal fun hashProbeRoute(before: VisualizationScene?, after: VisualizationScene, layout: HashTableSceneLayoutResult, laneHeight: Float): List<Point2D> {
    if (before == null || after.stepIndex != before.stepIndex + 1 || laneHeight <= 0f) return emptyList()
    val meta = after.hashTableMeta ?: return emptyList()
    if (meta.strategy != CollisionStrategy.LINEAR_PROBING || meta.collisionEvent != CollisionTraceEvent.PROBE_NEXT_SLOT) return emptyList()
    val from = before.hashTableMeta?.currentProbeIndex ?: return emptyList()
    val to = meta.currentProbeIndex ?: return emptyList()
    if (from == to || to != (from + 1) % meta.capacity) return emptyList()
    val a = layout.probeLabelBounds["linear_slot:$from"] ?: return emptyList()
    val b = layout.probeLabelBounds["linear_slot:$to"] ?: return emptyList()
    val y = a.top - laneHeight / 2f
    val wrap = to == 0
    return List(21) { i ->
        val t = i / 20f
        Point2D(a.center.x + (b.center.x - a.center.x) * t, y - if (wrap) 8f * kotlin.math.sin(kotlin.math.PI.toFloat() * t) else 0f)
    }
}

internal fun hashChainNodePose(target: Rect2D, progress: Float): Rect2D =
    target.copy(top = target.top + 4f * (1f - progress.coerceIn(0f, 1f)))
