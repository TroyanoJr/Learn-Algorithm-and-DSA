package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class PermutationsTraceTest {

    @Test
    fun createTraceGeneratesAll6PermutationsOf3Elements() {
        val steps = PermutationsTrace.createTrace(listOf(1, 2, 3))
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(PermutationAction.FINISHED, lastStep.action)
        assertEquals(6, lastStep.completedPermutations.size)

        // Check that all 6 generated permutations are distinct
        assertEquals(6, lastStep.completedPermutations.distinct().size)
    }
    @Test
    fun emptyAndDuplicateInputsFollowPositionalPermutationContract() {
        val empty = PermutationsTrace.createTrace(emptyList())
        assertEquals(listOf(emptyList<Int>()), empty.last().completedPermutations)
        assertEquals(1, empty.count { it.action == PermutationAction.SOLUTION_FOUND })
        assertEquals(listOf(listOf(7)), PermutationsTrace.createTrace(listOf(7)).last().completedPermutations)
        val repeated = PermutationsTrace.createTrace(listOf(1, 1, 2)).last()
        assertEquals(6, repeated.completedPermutations.size)
        assertEquals(3, repeated.completedPermutations.distinct().size)
        assertEquals(listOf(1, 1, 2), repeated.currentPermutation)
        assertFailsWith<IllegalArgumentException> { PermutationsTrace.createTrace((1..6).toList()) }
    }

}
