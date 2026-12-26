package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs

/** A single adjacent trace edge, expressed in the forward trace direction. */
internal data class BacktrackingMotionEdge(val lower: Int, val upper: Int, val progress: Float)
internal fun backtrackingMotionEdge(target: Int, position: Float, count: Int): BacktrackingMotionEdge? {
    if (!position.isFinite() || target !in 0 until count || position == target.toFloat() || abs(position - target) > 1f) return null
    val lower = if (position < target) target - 1 else target
    val upper = lower + 1
    if (lower < 0 || upper >= count) return null
    return BacktrackingMotionEdge(lower, upper, (position - lower).coerceIn(0f, 1f))
}
internal fun backtrackingMotionDuration(speed: Float, remaining: Float = 1f): Int =
    (420f * remaining.coerceIn(0f, 1f) / (if (speed.isFinite() && speed > 0f) speed else 1f)).toInt().coerceAtLeast(1)
internal fun backtrackingMix(a: Float, b: Float, progress: Float): Float = a + (b - a) * progress.coerceIn(0f, 1f)

internal fun permutationMotionPair(before: PermutationsSceneFrame, after: PermutationsSceneFrame): Pair<Int, Int>? {
    val pair = after.swap ?: return null
    val (a, b) = pair
    if (a == b || a !in before.working.indices || b !in before.working.indices || before.working.size != after.working.size) return null
    if (before.working[a].id != after.working[b].id || before.working[b].id != after.working[a].id) return null
    if (before.working.indices.any { it != a && it != b && before.working[it].id != after.working[it].id }) return null
    return minOf(a, b) to maxOf(a, b)
}

/** Reserve distinct vertical lanes without changing canonical cell geometry. */
internal data class PermutationMotionPose(val centerX: Float, val centerY: Float, val textScale: Float)
internal fun permutationMotionPose(from: PermutationRect, to: PermutationRect, progress: Float, valueHeight: Float, hasMiddle: Boolean): PermutationMotionPose {
    val p = progress.coerceIn(0f, 1f)
    val h = valueHeight.coerceAtLeast(1f)
    val height = minOf(from.height, to.height)
    val laneCount = if (hasMiddle) 3f else 2f
    val compact = ((height - 4f) / (laneCount * h)).coerceIn(.05f, 1f)
    // Reach the compact lane size before crossing the neighbouring cell center.
    val blend = minOf(1f, p * 8f, (1f - p) * 8f)
    val scale = backtrackingMix(1f, compact, blend)
    val direction = if (to.centerX > from.centerX) -1f else 1f
    val excursion = if (hasMiddle) (height - h * compact) / 2f - 1f else (h * compact + 2f) / 2f
    val lane = (excursion.coerceAtLeast(0f) * blend).coerceAtMost(((height - h * scale) / 2f).coerceAtLeast(0f))
    return PermutationMotionPose(backtrackingMix(from.centerX, to.centerX, p), from.y + from.height / 2f + direction * lane, scale)
}
internal fun permutationMiddleScale(cell: PermutationRect, valueHeight: Float, progress: Float): Float {
    val compact = ((cell.height - 4f) / (3f * valueHeight.coerceAtLeast(1f))).coerceIn(.05f, 1f)
    val p = progress.coerceIn(0f, 1f)
    return backtrackingMix(1f, compact, minOf(1f, p * 8f, (1f - p) * 8f))
}

internal data class CombinationMotionItem(val occurrence: CombinationStackOccurrence, val slot: Int, val pushing: Boolean)
internal fun combinationMotionItem(before: CombinationSceneFrame, after: CombinationSceneFrame): CombinationMotionItem? {
    val pushed = after.pushed
    if (pushed != null && after.stack.size == before.stack.size + 1 && after.stack.lastOrNull() == pushed && after.stack.dropLast(1) == before.stack)
        return CombinationMotionItem(pushed, before.stack.size, true)
    val popped = after.popped
    if (popped != null && before.stack.size == after.stack.size + 1 && before.stack.lastOrNull() == popped && before.stack.dropLast(1) == after.stack)
        return CombinationMotionItem(popped, after.stack.size, false)
    return null
}
internal fun combinationMotionBounds(candidate: CombinationRect, slot: CombinationRect, visibility: Float,
                                     operation: CombinationRect, operationTextWidth: Float, region: CombinationRect,
                                     firstStackRow: Boolean): CombinationRect {
    val p = visibility.coerceIn(0f, 1f)
    val scale = backtrackingMix(.55f, 1f, p)
    val w = slot.width * scale; val h = slot.height * scale
    val sx = candidate.x + candidate.width / 2f; val sy = candidate.y + candidate.height / 2f
    val tx = slot.x + slot.width / 2f; val ty = slot.y + slot.height / 2f
    val corridor = maxOf(sx, tx, operation.x + operationTextWidth + slot.width / 2f + 2f)
    if (!firstStackRow || corridor + slot.width / 2f > region.right - 1f || sy >= operation.y || ty <= operation.bottom) {
        return CombinationRect(tx - w / 2f, ty - h / 2f, w, h)
    }
    val top = minOf(sy, operation.y - slot.height / 2f)
    val bottom = maxOf(ty, operation.bottom + slot.height / 2f)
    val x: Float; val y: Float
    when {
        p < .25f -> { x = backtrackingMix(sx, corridor, p / .25f); y = backtrackingMix(sy, top, p / .25f) }
        p < .75f -> { x = corridor; y = backtrackingMix(top, bottom, (p - .25f) / .5f) }
        else -> { x = backtrackingMix(corridor, tx, (p - .75f) / .25f); y = backtrackingMix(bottom, ty, (p - .75f) / .25f) }
    }
    return CombinationRect(x - w / 2f, y - h / 2f, w, h)
}
internal fun queenCheckMotion(before: NQueensSceneFrame, after: NQueensSceneFrame): Boolean =
    after.step.action == NQueensAction.TRY_POSITION && after.testing != null && after.conflicts.isNotEmpty() && before.placed == after.placed
