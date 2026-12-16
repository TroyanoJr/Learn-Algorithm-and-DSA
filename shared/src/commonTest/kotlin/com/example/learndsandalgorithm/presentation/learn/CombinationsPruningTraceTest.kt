package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class CombinationsPruningTraceTest {

    @Test
    fun createTraceFindsCombinationSumSolutionAndPrunesInvalidSums() {
        val steps = CombinationsPruningTrace.createTrace(candidates = listOf(2, 3), target = 5)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(CombinationAction.FINISHED, lastStep.action)
        assertEquals(listOf(listOf(2, 3)), lastStep.validCombinations)

        // Verify that pruning actions occurred when sum > target
        val pruneSteps = steps.filter { it.action == CombinationAction.PRUNE }
        assertTrue(pruneSteps.isNotEmpty())
    }
    @Test
    fun positiveReuseAndWideSumsPreserveSolutionsAndPruneSafely() {
        val trace = CombinationsPruningTrace.createTrace(listOf(Int.MAX_VALUE - 1, Int.MAX_VALUE), Int.MAX_VALUE)
        assertEquals(listOf(listOf(Int.MAX_VALUE)), trace.last().validCombinations)
        assertTrue(trace.any { it.action == CombinationAction.PRUNE && it.currentSum == 2L * (Int.MAX_VALUE - 1) })
        val scene = CombinationsPruningSceneBuilder.build(trace)
        scene.frames.forEach { frame ->
            assertEquals(frame.stack.sumOf { it.value.toLong() }, frame.step.currentSum)
            assertEquals(frame.step.target.toLong() - frame.step.currentSum, frame.difference)
        }
        assertEquals(listOf(emptyList<Int>()), CombinationsPruningTrace.createTrace(emptyList(), 0).last().validCombinations)
        assertEquals(emptyList(), CombinationsPruningTrace.createTrace(emptyList(), 1).last().validCombinations)
        assertEquals(3, CombinationsPruningTrace.createTrace(listOf(2, 2), 4).last().validCombinations.size)
        assertEquals(listOf(listOf(3, 2)), CombinationsPruningTrace.createTrace(listOf(3, 2), 5).last().validCombinations)
        assertFailsWith<IllegalArgumentException> { CombinationsPruningTrace.createTrace(listOf(0), 1) }
        assertFailsWith<IllegalArgumentException> { CombinationsPruningTrace.createTrace(listOf(-1), 1) }
        assertFailsWith<IllegalArgumentException> { CombinationsPruningTrace.createTrace(listOf(2), -1) }
        assertFailsWith<IllegalArgumentException> { CombinationsPruningTrace.createTrace(listOf(1), 65) }
        assertFailsWith<IllegalArgumentException> { CombinationsPruningTrace.createTrace(List(10) { 1 }, 20) }
    }

}
