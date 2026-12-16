package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class GridPathfindingTraceTest {

    @Test
    fun createTraceFindsValidGridPathToTarget() {
        val steps = GridPathfindingTrace.createTrace()
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(GridPathAction.FINISHED, lastStep.action)

        // Verify that target (2, 2) was reached in path
        val path = lastStep.currentPath
        assertTrue(path.isNotEmpty())
        assertEquals(GridCell(0, 0), path.first())
        assertEquals(GridCell(2, 2), path.last())
    }
    @Test
    fun invalidGridsAndBlockedEndpointsDoNotInventPaths() {
        assertFailsWith<IllegalArgumentException> { GridPathfindingTrace.createTrace(emptyList()) }
        assertFailsWith<IllegalArgumentException> { GridPathfindingTrace.createTrace(listOf(emptyList())) }
        assertFailsWith<IllegalArgumentException> { GridPathfindingTrace.createTrace(listOf(listOf(1), listOf(1, 1)), GridCell(1, 0)) }
        assertFailsWith<IllegalArgumentException> { GridPathfindingTrace.createTrace(listOf(listOf(2)), GridCell(0, 0)) }
        assertFailsWith<IllegalArgumentException> { GridPathfindingTrace.createTrace(listOf(listOf(1)), GridCell(1, 0)) }
        for (grid in listOf(listOf(listOf(0, 1)), listOf(listOf(1, 0)))) {
            val final = GridPathfindingTrace.createTrace(grid, GridCell(0, 1)).last()
            assertTrue(final.currentPath.isEmpty() && final.visitedCells.isEmpty())
            assertTrue(final.badgeText.contains("NO PATH"))
        }
        val grid = listOf(listOf(1, 1, 1), listOf(0, 1, 1))
        val trace = GridPathfindingTrace.createTrace(grid, GridCell(1, 2))
        trace.forEach { step ->
            assertEquals(step.currentPath.toSet(), step.visitedCells.toSet())
            assertEquals(step.currentPath.size, step.currentPath.toSet().size)
            assertTrue(step.currentPath.all { grid[it.r][it.c] == 1 })
            assertTrue(step.currentPath.zipWithNext().all { (a, b) -> kotlin.math.abs(a.r - b.r) + kotlin.math.abs(a.c - b.c) == 1 })
        }
        assertEquals(GridCell(1, 2), trace.last().currentPath.last())
    }

}
