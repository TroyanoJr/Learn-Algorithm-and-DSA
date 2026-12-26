package com.example.learndsandalgorithm.presentation.learn

internal fun tabulationCommitMotion(before: TabulationSceneFrame, after: TabulationSceneFrame): Boolean {
    val s = after.step
    val i = s.currentIndex ?: return false
    if (s.action != TabulationAction.FILL_TABLE || i < 3 || before.step.currentIndex != i - 1) return false
    val old = before.step.dpTable
    val next = s.dpTable
    return after.dependencies == listOf(TabulationDependency(i - 2, i), TabulationDependency(i - 1, i)) &&
        i in old.indices && old.size == next.size && old[i] != next[i] &&
        next[i] == old[i - 1] + old[i - 2] && next.indices.all { it == i || old[it] == next[it] }
}

internal fun coinCommitMotion(before: CoinChangeFrame, after: CoinChangeFrame): Boolean {
    val src = after.source ?: return false; val dst = after.destination ?: return false
    val old = before.step.dpTable; val next = after.step.dpTable
    if (before.step.action != CoinChangeDpAction.CHECK_COIN || after.step.action != CoinChangeDpAction.UPDATE_DP ||
        before.source != src || before.destination != dst || before.step.currentCoinIndex != after.step.currentCoinIndex ||
        src !in old.indices || dst !in old.indices || old.size != next.size || old[src] == CoinChangeDpTrace.INF) return false
    return after.improves == true && after.candidate == old[src] + 1 && next[dst] == after.candidate &&
        next[dst] < old[dst] && next.indices.all { it == dst || old[it] == next[it] }
}

internal fun knapsackCommitMotion(before: KnapsackDpFrame, after: KnapsackDpFrame): Boolean {
    val src = after.source ?: return false; val dst = after.destination ?: return false
    val item = after.step.currentItemIndex?.let { after.step.items.getOrNull(it) } ?: return false
    val old = before.step.dpTable; val next = after.step.dpTable
    if (before.step.action != Knapsack01Action.EVALUATE_ITEM_CAP || after.step.action != Knapsack01Action.UPDATE_DP ||
        before.source != src || before.destination != dst || before.step.currentItemIndex != after.step.currentItemIndex ||
        src !in old.indices || dst !in old.indices || old.size != next.size || src != dst - item.weight) return false
    return before.decision == KnapsackDecision.INCLUDE_WINS && after.decision == KnapsackDecision.UPDATED &&
        after.sourceValueBeforeUpdate == old[src] && next[dst] == old[src] + item.value && next[dst] > old[dst] &&
        next.indices.all { it == dst || old[it] == next[it] }
}

internal fun dpArrowReveal(progress: Float): Float = (progress / .72f).coerceIn(0f, 1f)
internal fun dpCommitReveal(progress: Float): Float = ((progress - .72f) / .28f).coerceIn(0f, 1f)

internal data class DpArrowPoint(val x: Float, val y: Float)
internal data class DpArrowSegment(val from: DpArrowPoint, val to: DpArrowPoint, val index: Int)

/** Length-based reveal of the three orthogonal segments. The center anchors are layout-owned. */
internal fun dpArrowSegments(startX: Float, endX: Float, laneY: Float, sourceY: Float, destinationY: Float, fraction: Float): List<DpArrowSegment> {
    if (fraction <= 0f || startX == endX) return emptyList()
    val points = listOf(DpArrowPoint(startX, sourceY), DpArrowPoint(startX, laneY),
        DpArrowPoint(endX, laneY), DpArrowPoint(endX, destinationY))
    val lengths = points.zipWithNext { a, b -> kotlin.math.abs(b.x - a.x) + kotlin.math.abs(b.y - a.y) }
    var remaining = lengths.sum() * fraction.coerceIn(0f, 1f)
    val result = mutableListOf<DpArrowSegment>()
    lengths.forEachIndexed { index, length ->
        if (remaining > 0f && length > 0f) {
            val a = points[index]; val b = points[index + 1]
            val f = (remaining / length).coerceIn(0f, 1f)
            result.add(DpArrowSegment(a, if (f >= 1f) b else DpArrowPoint(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f), index))
            remaining -= length
        }
    }
    return result
}
