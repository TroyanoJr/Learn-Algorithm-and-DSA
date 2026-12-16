package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class NQueensTraceTest {

    @Test
    fun createTraceSolves4QueensAndFindsExactly2Solutions() {
        val steps = NQueensTrace.createTrace(n = 4)
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(NQueensAction.FINISHED, lastStep.action)
        assertEquals(2, lastStep.solutions.size)

        // Verify the two solutions for 4-Queens: [1, 3, 0, 2] and [2, 0, 3, 1]
        val expected = listOf(
            listOf(1, 3, 0, 2),
            listOf(2, 0, 3, 1)
        )
        assertEquals(expected, lastStep.solutions)
    }
    @Test
    fun candidateChecksAndRestorationMatchTheActualSearch() {
        for ((n, expected) in listOf(1 to 1, 2 to 0, 3 to 0, 4 to 2, 5 to 10)) {
            val trace = NQueensTrace.createTrace(n)
            val last = trace.last()
            assertEquals(expected, last.solutions.size)
            assertEquals(trace.count { it.action == NQueensAction.TRY_POSITION },
                trace.count { it.action == NQueensAction.PLACE_QUEEN || it.action == NQueensAction.CONFLICT_PRUNE })
            assertEquals(trace.count { it.action == NQueensAction.PLACE_QUEEN }, trace.count { it.action == NQueensAction.BACKTRACK })
            assertTrue(last.queenColumns.all { it == null })
            assertTrue((last.colsOccupied + last.diag1Occupied + last.diag2Occupied).none { it })
            last.solutions.forEach { solution ->
                assertEquals(n, solution.toSet().size)
                for (i in solution.indices) for (j in i + 1 until n) {
                    assertTrue(kotlin.math.abs(solution[i] - solution[j]) != j - i)
                }
            }
        }
        assertFailsWith<IllegalArgumentException> { NQueensTrace.createTrace(0) }
        assertFailsWith<IllegalArgumentException> { NQueensTrace.createTrace(8) }
    }

}
