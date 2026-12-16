package com.example.learndsandalgorithm.presentation.learn

internal data class HeapTransitionEntity(val entity: VisualEntity, val bounds: Rect2D, val alpha: Float)

/** Identities come from the trace-backed scene builder, including equal-valued elements. */
internal fun heapTransitionEntities(
    old: List<VisualEntity>, current: List<VisualEntity>, bounds: Map<String, Rect2D>, fraction: Float,
    arcDistance: Float = 22f
): List<HeapTransitionEntity> {
    val t = fraction.coerceIn(0f, 1f)
    val before = old.associateBy { it.elementId }
    val after = current.associateBy { it.elementId }
    return (before.keys + after.keys).mapNotNull { id ->
        val a = before[id]
        val b = after[id]
        val from = a?.let { bounds[it.slotKey] }
        val to = b?.let { bounds[it.slotKey] }
        val start = from ?: to ?: return@mapNotNull null
        val end = to ?: from ?: return@mapNotNull null
        // Opposite lanes prevent the two identities of a swap from occupying the same
        // position halfway through. Canonical slot direction makes reverse playback retrace it.
        val partner = if (a != null && b != null && a.slotKey != b.slotKey) before.values.firstOrNull { other ->
            other.elementId != id && other.slotKey == b.slotKey && after[other.elementId]?.slotKey == a.slotKey
        } else null
        val fromIndex = a?.slotKey?.substringAfterLast(':')?.toIntOrNull()
        val toIndex = b?.slotKey?.substringAfterLast(':')?.toIntOrNull()
        val dx = end.left - start.left
        val dy = end.top - start.top
        val distance = kotlin.math.sqrt(dx * dx + dy * dy)
        val direction = if (fromIndex != null && toIndex != null && fromIndex > toIndex) -1f else 1f
        val lane = if (partner != null && id < partner.elementId) -1f else 1f
        val arc = if (partner != null && distance > 0f && t > 0f && t < 1f) arcDistance * kotlin.math.sin(kotlin.math.PI.toFloat() * t) * lane * direction else 0f
        val left = start.left + dx * t - (if (distance > 0f) dy / distance * arc else 0f)
        val top = start.top + dy * t + (if (distance > 0f) dx / distance * arc else 0f)
        val rect = when (t) {
            0f -> start
            1f -> end
            else -> Rect2D(left, top,
                start.width + (end.width - start.width) * t, start.height + (end.height - start.height) * t)
        }
        HeapTransitionEntity(b ?: a!!, rect,
            when { a == null -> t; b == null -> 1f - t; else -> 1f })
    }
}

internal fun heapAdjacentMotionStep(from: Int, to: Int, motionSteps: Set<Int>): Boolean =
    kotlin.math.abs(to - from) == 1 && maxOf(from, to) in motionSteps

internal fun heapInsertMotionSteps(steps: List<InsertSiftUpTraceStep>): Set<Int> =
    steps.mapIndexedNotNull { i, step -> i.takeIf { step.swappedIndices != null || step.event == InsertSiftUpEvent.APPEND_VALUE } }.toSet()

internal fun heapExtractMotionSteps(steps: List<ExtractSiftDownTraceStep>): Set<Int> =
    steps.mapIndexedNotNull { i, step -> i.takeIf {
        step.swappedIndices != null || step.event == ExtractSiftDownEvent.SAVE_ROOT_MOVE_LAST ||
            (step.event == ExtractSiftDownEvent.EXTRACT_COMPLETE && step.heap.isEmpty())
    } }.toSet()

internal fun heapBuildMotionSteps(steps: List<BuildHeapTraceStep>): Set<Int> =
    steps.mapIndexedNotNull { i, step -> i.takeIf { step.swappedIndices != null } }.toSet()

internal fun heapSortMotionSteps(steps: List<HeapSortTraceStep>): Set<Int> =
    steps.mapIndexedNotNull { i, step -> i.takeIf { step.swappedIndices != null || step.buildSwaps.isNotEmpty() } }.toSet()

/** Replay each recorded build swap inside one existing educational snapshot. */
internal fun heapBuildTransitionEntities(
    old: List<VisualEntity>, current: List<VisualEntity>, bounds: Map<String, Rect2D>,
    fraction: Float, buildSwaps: List<Pair<Int, Int>>, reverse: Boolean, arcDistance: Float = 22f
): List<HeapTransitionEntity> {
    if (buildSwaps.isEmpty()) return heapTransitionEntities(old, current, bounds, fraction, arcDistance)
    val swaps = if (reverse) buildSwaps.asReversed() else buildSwaps
    val progress = fraction.coerceIn(0f, 1f) * swaps.size
    val segment = kotlin.math.floor(progress).toInt().coerceAtMost(swaps.lastIndex)
    val local = if (fraction >= 1f) 1f else progress - segment
    val currentById = current.associateBy { it.elementId }
    var before = old
    for (i in 0 until segment) before = heapSwapSlots(before, swaps[i])
    val after = if (segment == swaps.lastIndex) current else heapSwapSlots(before, swaps[segment]).map {
        currentById[it.elementId]?.copy(slotKey = it.slotKey) ?: it
    }
    return heapTransitionEntities(before, after, bounds, local, arcDistance)
}

private fun heapSwapSlots(entities: List<VisualEntity>, swap: Pair<Int, Int>): List<VisualEntity> = entities.map { entity ->
    val index = entity.slotKey.substringAfterLast(':').toIntOrNull()
    val newIndex = when (index) { swap.first -> swap.second; swap.second -> swap.first; else -> index }
    if (newIndex == null || newIndex == index) entity
    else entity.copy(slotKey = entity.slotKey.substringBeforeLast(':') + ":" + newIndex)
}
