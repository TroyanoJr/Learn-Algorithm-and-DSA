package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GridDpMotionTest {
    @Test
    fun pathOnlyMovesOnRealAdjacentAppends() {
        val scene = GridPathfindingSceneBuilder.build(GridPathfindingTrace.createTrace())
        val edges = scene.frames.zipWithNext()
        val moves = edges.mapNotNull { (a, b) -> gridPathMotion(a, b) }
        assertEquals(4, moves.size)
        assertTrue(moves.all { it.forward })
        assertEquals(GridCell(0, 0), moves.first().from)
        assertEquals(GridCell(2, 2), moves.last().to)
        edges.filter { (_, b) -> b.rejection != null || b.step.action == GridPathAction.FINISHED || b.step.action == GridPathAction.TARGET_REACHED }
            .forEach { (a, b) -> assertNull(gridPathMotion(a, b)) }
    }

    @Test
    fun deadEndPopReturnsToParentWithoutCrossingWall() {
        val scene = GridPathfindingSceneBuilder.build(GridPathfindingTrace.createTrace(listOf(listOf(1, 1), listOf(0, 0)), GridCell(1, 1)))
        val moves = scene.frames.zipWithNext().mapNotNull { (a, b) -> gridPathMotion(a, b) }
        assertEquals(listOf(GridPathMotion(GridCell(0, 0), GridCell(0, 1), true), GridPathMotion(GridCell(0, 1), GridCell(0, 0), false)), moves)
        val layout = GridPathfindingSceneLayout.calculate(scene, 360f, 224f)
        moves.forEach { move ->
            val a = layout.cells.getValue(move.from); val b = layout.cells.getValue(move.to)
            assertEquals(a.centerY, b.centerY)
            assertTrue(scene.cells.filter { it.wall }.none { cell ->
                val r = layout.cells.getValue(cell.position)
                r.centerX in minOf(a.centerX, b.centerX)..maxOf(a.centerX, b.centerX) && r.centerY == a.centerY
            })
        }
        assertNull(gridPathMotion(scene.frames[0], scene.frames.last()))
    }

    @Test
    fun uniquePathsOnlyAnimatesNewComputedCellsWithBothDependencies() {
        val scene = UniquePathsDpSceneBuilder.build(UniquePathsDpTrace.createTrace())
        val accepted = scene.frames.zipWithNext().filter { (a, b) -> uniquePathsMotion(a, b) }
        assertEquals(4, accepted.size)
        accepted.forEach { (a, b) ->
            val r = b.step.currentR!!; val c = b.step.currentC!!
            assertEquals(listOf(PathCellId(r - 1, c), PathCellId(r, c - 1)), b.dependencies)
            assertFalse(PathCellId(r, c) in a.computed)
            assertEquals(b.step.dpGrid[r][c], b.step.dpGrid[r - 1][c] + b.step.dpGrid[r][c - 1])
            assertFalse(uniquePathsMotion(a, b.copy(dependencies = b.dependencies.take(1))))
        }
        assertEquals(6L, accepted.last().second.step.dpGrid[2][2])
        assertFalse(uniquePathsMotion(scene.frames.first(), scene.frames.last()))
    }

    @Test
    fun reconstructionAnimatesAllRealMovesAndOnlyAcceptedCharactersChangeSequence() {
        val scene = LcsDpSceneBuilder.build(LcsDpTrace.createTrace())
        val accepted = scene.frames.zipWithNext().filter { (a, b) -> lcsReconstructionMotion(a, b) }
        assertEquals(scene.frames.count { it.step.action == LcsAction.RECONSTRUCT }, accepted.size)
        assertEquals(5, accepted.size)
        assertEquals(3, accepted.count { it.second.step.acceptedCharacter != null })
        assertEquals(2, accepted.count { it.second.step.acceptedCharacter == null })
        accepted.forEach { (a, b) ->
            if (b.step.acceptedCharacter == null) assertEquals(a.step.lcsString, b.step.lcsString)
            else assertEquals(b.step.acceptedCharacter.toString() + a.step.lcsString, b.step.lcsString)
            assertFalse(lcsReconstructionMotion(a, b.copy(step = b.step.copy(nextI = b.step.currentI, nextJ = b.step.currentJ))))
        }
        assertEquals("ace", accepted.last().second.step.lcsString)
    }

    @Test
    fun reconstructionWithLeftAndUpDoesNotInventAcceptedCharacters() {
        val pairs = listOf("ab" to "acb", "acb" to "ab")
        val movements = pairs.flatMap { (a, b) ->
            LcsDpSceneBuilder.build(LcsDpTrace.createTrace(a, b)).frames.zipWithNext()
                .filter { (before, after) -> lcsReconstructionMotion(before, after) }
                .map { (before, after) ->
                    if (after.step.acceptedCharacter == null) assertEquals(before.step.lcsString, after.step.lcsString)
                    assertNotNull(after.step.movement)
                }
        }
        assertTrue(LcsMovement.LEFT in movements)
        assertTrue(LcsMovement.UP in movements)
    }

    @Test
    fun dependenciesFinishBeforeResultReveal() {
        assertEquals(0f, gridDpDependencyReveal(0f))
        assertEquals(1f, gridDpDependencyReveal(.65f))
        assertEquals(1f, gridDpDependencyReveal(1f))
        assertEquals(0f, gridDpResultReveal(.65f))
        assertEquals(1f, gridDpResultReveal(1f), .00001f)
        for (i in 0..100) {
            val p = i / 100f
            val a = gridDpDependencyReveal(p); val b = gridDpResultReveal(p)
            assertTrue(a in 0f..1f && b in 0f..1f)
            if (b > 0f) assertEquals(1f, a)
        }
    }
}
