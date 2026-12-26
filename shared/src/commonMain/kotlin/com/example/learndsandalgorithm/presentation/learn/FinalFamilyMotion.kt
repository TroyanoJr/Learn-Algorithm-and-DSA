package com.example.learndsandalgorithm.presentation.learn

internal data class FundamentalsTravel(val from: String, val to: String, val returning: Boolean)
internal fun fundamentalsTravel(before: FundamentalsTreeFrame, after: FundamentalsTreeFrame): FundamentalsTravel? {
    val a = before.step.currentString
    val b = after.step.currentString
    return when {
        after.step.action in listOf(BacktrackingFundamentalsAction.CHOOSE_0, BacktrackingFundamentalsAction.CHOOSE_1) &&
            b.length == a.length + 1 && b.dropLast(1) == a -> FundamentalsTravel(a, b, false)
        after.step.action == BacktrackingFundamentalsAction.BACKTRACK &&
            a.length == b.length + 1 && a.dropLast(1) == b -> FundamentalsTravel(a, b, true)
        else -> null
    }
}
internal data class MemoMotionChange(val prefix: Int, val removed: Int, val added: Int, val stored: Int?)
internal fun memoMotionChange(before: MemoSceneFrame, after: MemoSceneFrame): MemoMotionChange? {
    val prefix = before.calls.zip(after.calls).takeWhile { (a,b) -> a.id == b.id }.size
    if (before.step.memoArray.size != after.step.memoArray.size) return null
    val differences = before.step.memoArray.indices.filter { before.step.memoArray[it] != after.step.memoArray[it] }
    val stored = differences.singleOrNull()?.takeIf {
        after.step.action == MemoAction.COMPUTE_AND_STORE && it == after.step.currentN &&
            before.step.memoArray[it] == null && after.step.memoArray[it] != null
    }
    if (differences.isNotEmpty() && stored == null) return null
    val removed = before.calls.size - prefix
    val added = after.calls.size - prefix
    if (after.step.action !in listOf(MemoAction.CALL_SUBPROBLEM, MemoAction.CACHE_HIT, MemoAction.COMPUTE_AND_STORE)) return null
    if (removed == 0 && added == 0 && stored == null) return null
    return MemoMotionChange(prefix, removed, added, stored)
}
internal fun memoRemovedAlpha(progress: Float): Float = 1f - (progress / .45f).coerceIn(0f,1f)
internal fun memoAddedAlpha(progress: Float, hasRemoval: Boolean): Float =
    if (hasRemoval) ((progress - .45f) / .55f).coerceIn(0f,1f) else progress.coerceIn(0f,1f)
internal fun memoStoreAlpha(progress: Float): Float = ((progress - .55f) / .45f).coerceIn(0f,1f)
internal enum class CounterMotionKind { TAKE, REVEAL }
internal fun counterMotionKind(before: GreedyCounterexamplesSceneFrame, after: GreedyCounterexamplesSceneFrame): CounterMotionKind? = when {
    !before.optimalRevealed && !after.optimalRevealed && after.greedyCoins.size == before.greedyCoins.size + 1 &&
        after.greedyCoins.dropLast(1) == before.greedyCoins && after.step.greedyRemaining == before.step.greedyRemaining - after.greedyCoins.last().value -> CounterMotionKind.TAKE
    !before.optimalRevealed && after.optimalRevealed && after.step.optimalExists && after.optimalCoins.isNotEmpty() &&
        before.greedyCoins == after.greedyCoins -> CounterMotionKind.REVEAL
    else -> null
}
internal fun counterMotionX(from: Float, to: Float, p: Float): Float = from + (to - from) * p.coerceIn(0f,1f)
internal fun counterRevealAlpha(index: Int, count: Int, progress: Float): Float {
    val delay = .45f * index / (count - 1).coerceAtLeast(1)
    return ((progress - delay) / (1f - delay)).coerceIn(0f,1f)
}
internal fun counterShiftProgress(progress: Float): Float = (progress / .45f).coerceIn(0f,1f)
internal fun counterNewAlpha(progress: Float): Float = ((progress - .45f) / .49f).coerceIn(0f,1f)
