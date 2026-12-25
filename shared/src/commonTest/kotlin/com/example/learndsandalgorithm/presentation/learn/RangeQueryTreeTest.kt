package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RangeQueryTreeTest {
    @Test
    fun midpointTopologyAndRangeVisitsUseTheSameTree() {
        val root = midpointRangeTree(listOf(3, 7, 15, 18, 22, 42, 60, 91))!!
        assertEquals(18, root.key)
        assertEquals(7, root.left?.key)
        assertEquals(42, root.right?.key)
        assertEquals(3, root.left?.left?.key)
        assertEquals(15, root.left?.right?.key)
        assertEquals(22, root.right?.left?.key)
        assertEquals(60, root.right?.right?.key)
        assertEquals(91, root.right?.right?.right?.key)
        val visits = rangeQueryVisits(root, 10, 25)
        assertEquals(listOf(18, 7, 15, 42, 22), visits.map { it.key })
        assertEquals(listOf(setOf(18), setOf(18), setOf(18, 15), setOf(18, 15), setOf(18, 15, 22)), visits.map { it.matched })
        assertEquals(listOf(emptySet(), setOf(3), setOf(3), setOf(3, 60, 91), setOf(3, 60, 91)), visits.map { it.pruned })
        assertEquals(listOf(listOf(18), listOf(18, 7), listOf(7, 15), listOf(15, 7, 18, 42), listOf(42, 22)), visits.map { it.path })
        assertEquals(setOf(18, 7, 15, 42, 22), visits.last().visited)
    }

    @Test
    fun midpointTreeRejectsUnorderedKeysAndHandlesEmptyInput() {
        assertEquals(null, midpointRangeTree(emptyList()))
        assertTrue(rangeQueryVisits(null, 10, 25).isEmpty())
        assertFailsWith<IllegalArgumentException> { midpointRangeTree(listOf(2, 1)) }
        assertFailsWith<IllegalArgumentException> { midpointRangeTree(listOf(1, 1)) }
        assertFailsWith<IllegalArgumentException> { rangeQueryVisits(null, 25, 10) }
    }
}
