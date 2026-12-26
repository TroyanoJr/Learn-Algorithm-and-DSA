package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs

/** Only a real adjacent path append or pop can move the position marker. */
internal data class GridPathMotion(val from: GridCell, val to: GridCell, val forward: Boolean)
internal fun gridPathMotion(before: GridSceneFrame, after: GridSceneFrame): GridPathMotion? {
    val a = before.path.lastOrNull() ?: return null
    val b = after.path.lastOrNull() ?: return null
    if (abs(a.r - b.r) + abs(a.c - b.c) != 1) return null
    val grid = after.step.grid
    if (grid.getOrNull(a.r)?.getOrNull(a.c) != 1 || grid.getOrNull(b.r)?.getOrNull(b.c) != 1) return null
    return when {
        after.step.action == GridPathAction.MOVE && after.path.dropLast(1) == before.path -> GridPathMotion(a, b, true)
        after.step.action == GridPathAction.BACKTRACK && before.path.dropLast(1) == after.path && after.removedCell == a && after.restoredCell == b -> GridPathMotion(a, b, false)
        else -> null
    }
}

internal fun uniquePathsMotion(before: UniquePathsFrame, after: UniquePathsFrame): Boolean {
    val s = after.step
    val r = s.currentR ?: return false; val c = s.currentC ?: return false
    if (s.action != UniquePathsDpAction.COMPUTE_CELL || r <= 0 || c <= 0) return false
    val deps = listOf(PathCellId(r - 1, c), PathCellId(r, c - 1))
    return after.dependencies == deps && deps.all { it in before.computed } && PathCellId(r, c) !in before.computed &&
        s.dpGrid[r][c] == s.dpGrid[r - 1][c] + s.dpGrid[r][c - 1]
}

internal fun lcsReconstructionMotion(before: LcsSceneFrame, after: LcsSceneFrame): Boolean {
    val s = after.step
    if (s.action != LcsAction.RECONSTRUCT) return false
    val i = s.currentI ?: return false; val j = s.currentJ ?: return false
    val ni = s.nextI ?: return false; val nj = s.nextJ ?: return false
    val prior = before.step
    if (prior.action == LcsAction.RECONSTRUCT && (prior.nextI != i || prior.nextJ != j)) return false
    if (prior.action != LcsAction.RECONSTRUCT && (prior.action != LcsAction.COMPUTE_CELL || prior.currentI != i || prior.currentJ != j)) return false
    return when (s.movement) {
        LcsMovement.DIAGONAL -> ni == i - 1 && nj == j - 1 && s.acceptedCharacter != null && s.lcsString == s.acceptedCharacter.toString() + prior.lcsString
        LcsMovement.UP -> ni == i - 1 && nj == j && s.acceptedCharacter == null && s.lcsString == prior.lcsString
        LcsMovement.LEFT -> ni == i && nj == j - 1 && s.acceptedCharacter == null && s.lcsString == prior.lcsString
        null -> false
    }
}

internal fun gridDpDependencyReveal(progress: Float): Float = (progress / .65f).coerceIn(0f, 1f)
internal fun gridDpResultReveal(progress: Float): Float = ((progress - .65f) / .35f).coerceIn(0f, 1f)
