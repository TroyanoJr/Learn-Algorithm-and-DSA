package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class BruteForceFundamentalsTraceTest {
    @Test fun snapshotsKeepExactImmutableCandidatePrefixes() {
        val steps = BruteForceFundamentalsTrace.stepsForSquareSearch(-2..2, target = -1)
        val expected = (-2..2).map { CandidateEvaluation(it, it.toLong() * it.toLong(), false) }
        assertEquals(emptyList(), steps.first().evaluatedCandidates)
        for (index in 1..5) assertEquals(expected.take(index), steps[index].evaluatedCandidates)
        assertEquals(expected, steps.last().evaluatedCandidates)
        assertEquals(listOf(-2), steps[1].evaluatedCandidates.map { it.candidate })
        assertFailsWith<IndexOutOfBoundsException> { steps[1].evaluatedCandidates[1] }
    }

    @Test fun largerAndBoundaryRangesPreserveStepsAndHistory() {
        val steps = BruteForceFundamentalsTrace.stepsForSquareSearch(1..1024, target = -1)
        assertEquals(1026, steps.size)
        assertEquals(512, steps[512].evaluatedCandidates.size)
        assertEquals(512, steps[512].evaluatedCandidates.last().candidate)
        assertEquals(1024, steps.last().evaluatedCandidates.size)
        assertEquals(emptyList(), BruteForceFundamentalsTrace.stepsForSquareSearch(IntRange.EMPTY, -1).last().evaluatedCandidates)
        assertEquals(Int.MAX_VALUE, BruteForceFundamentalsTrace.stepsForSquareSearch(Int.MAX_VALUE..Int.MAX_VALUE, -1).last().evaluatedCandidates.single().candidate)
    }
    @Test fun squareArithmeticIsWidenedBeforeMultiplication() {
        val step = BruteForceFundamentalsTrace.stepsForSquareSearch(65536..65536, 0).last()
        assertEquals(FundamentalsSearchEvent.SEARCH_COMPLETE, step.event)
        assertEquals(4294967296L, step.evaluatedCandidates.single().squareValue)
        assertTrue(step.explanation.contains("within this range"))
        val min = BruteForceFundamentalsTrace.stepsForSquareSearch(Int.MIN_VALUE..Int.MIN_VALUE, 0).last()
        assertEquals(4611686018427387904L, min.evaluatedCandidates.single().squareValue)
    }

    @Test
    fun stepsForSquareSearchEvaluatesCandidatesAndFindsMatch() {
        val steps = BruteForceFundamentalsTrace.stepsForSquareSearch(1..5, target = 16)
        assertTrue(steps.isNotEmpty())
        assertEquals(listOf(0, 1, 2, 3, 4), steps.map { it.evaluatedCandidates.size })
        assertEquals(listOf(1, 2, 3, 4), steps.last().evaluatedCandidates.map { it.candidate })
        assertEquals(listOf(FundamentalsSearchEvent.START, FundamentalsSearchEvent.EVALUATE_CANDIDATE,
            FundamentalsSearchEvent.EVALUATE_CANDIDATE, FundamentalsSearchEvent.EVALUATE_CANDIDATE,
            FundamentalsSearchEvent.SOLUTION_FOUND), steps.map { it.event })

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(FundamentalsSearchEvent.SOLUTION_FOUND, lastStep.event)
        assertEquals(4, lastStep.foundSolution)
        assertEquals(4, lastStep.evaluatedCandidates.size)
    }

    @Test
    fun noMatchEvaluatesEntireRangeAndTerminatesCleanly() {
        val steps = BruteForceFundamentalsTrace.stepsForSquareSearch(1..3, target = 20)
        assertEquals(listOf(1, 2, 3), steps.last().evaluatedCandidates.map { it.candidate })
        assertEquals(FundamentalsSearchEvent.SEARCH_COMPLETE, steps.last().event)
        assertEquals(null, steps.last().foundSolution)
        assertTrue(steps.last().isTerminal)
    }
}
