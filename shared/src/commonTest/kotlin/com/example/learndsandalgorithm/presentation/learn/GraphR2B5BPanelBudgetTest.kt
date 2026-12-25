package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class GraphR2B5BPanelBudgetTest {
    @Test fun exactFitAndAdjacentPixelsPreserveEssentialSpace() {
        assertEquals(60, graphR2B5BStepsBudget(180, 112, 8))
        assertEquals(59, graphR2B5BStepsBudget(179, 112, 8))
        assertEquals(61, graphR2B5BStepsBudget(181, 112, 8))
    }
    @Test fun physicallyInsufficientPanelNeverAllocatesNegativeStepsHeight() {
        assertEquals(0, graphR2B5BStepsBudget(119, 112, 8))
        assertEquals(0, graphR2B5BStepsBudget(0, Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(0, graphR2B5BStepsBudget(120, 112, 8))
    }
    @Test fun budgetIsMonotonicAndReservesAllSiblingsWhenPossible() {
        for (height in 0..800) for (essential in 0..400 step 17) for (gaps in 0..20 step 4) {
            val remaining = graphR2B5BStepsBudget(height, essential, gaps)
            assertTrue(remaining >= 0)
            if (essential + gaps <= height) assertEquals(height, essential + gaps + remaining)
            assertTrue(graphR2B5BStepsBudget(height + 1, essential, gaps) >= remaining)
        }
    }
    @Test fun invalidInputsFailBeforeArithmetic() {
        assertFailsWith<IllegalArgumentException> { graphR2B5BStepsBudget(-1, 0, 0) }
        assertFailsWith<IllegalArgumentException> { graphR2B5BStepsBudget(0, -1, 0) }
        assertFailsWith<IllegalArgumentException> { graphR2B5BStepsBudget(0, 0, -1) }
        assertEquals(Int.MAX_VALUE, graphR2B5BStepsBudget(Int.MAX_VALUE, 0, 0))
    }
}
