package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DoublyLinkedListTraceTest {
    @Test
    fun everyOperationStepHasTheExpectedStateChange() {
        val expected = mapOf(
            "FORWARD" to listOf("-", "-", "-", "-"),
            "BACKWARD" to listOf("-", "-", "-", "-"),
            "INSERT" to listOf("+x", "x.prev=a", "x.next=b", "b.prev=x", "a.next=x"),
            "PREPEND" to listOf("+x", "x.next=a", "a.prev=x", "head=x"),
            "APPEND" to listOf("+x", "x.prev=c", "c.next=x", "tail=x"),
            "DELETE" to listOf("a.next=c", "c.prev=a", "-b"),
            "HEAD" to listOf("head=b", "b.prev=null", "-a"),
            "TAIL" to listOf("tail=b", "b.next=null", "-c"),
            "EMPTY" to listOf("+x", "head=x", "tail=x"),
            "SINGLE" to listOf("head=null", "tail=null", "-a")
        )
        fun change(a: DoublyStep, b: DoublyStep): String {
            val old = a.nodes.associateBy { it.id }
            val new = b.nodes.associateBy { it.id }
            val changes = mutableListOf<String>()
            (new.keys - old.keys).forEach { id ->
                changes += "+$id"; assertNull(new.getValue(id).prev); assertNull(new.getValue(id).next)
            }
            (old.keys - new.keys).forEach { changes += "-$it" }
            if (a.head != b.head) changes += "head=${b.head}"
            if (a.tail != b.tail) changes += "tail=${b.tail}"
            old.keys.intersect(new.keys).forEach { id ->
                if (old.getValue(id).prev != new.getValue(id).prev) changes += "$id.prev=${new.getValue(id).prev}"
                if (old.getValue(id).next != new.getValue(id).next) changes += "$id.next=${new.getValue(id).next}"
            }
            return if (changes.isEmpty()) "-" else changes.single()
        }
        expected.forEach { (scenario, transitions) ->
            assertEquals(transitions, DoublyLinkedListTrace.steps(scenario).zipWithNext(::change), scenario)
        }
    }

    @Test
    fun traversalCompletionNamesTheCorrectPointer() {
        assertTrue(DoublyLinkedListTrace.steps("FORWARD").last().explanation.contains("NEXT"))
        assertTrue(DoublyLinkedListTrace.steps("BACKWARD").last().explanation.contains("PREV"))
    }

    @Test
    fun traversalUsesIdentityEvenWithDuplicateValues() {
        val forward = DoublyLinkedListTrace.steps("FORWARD").last()
        val backward = DoublyLinkedListTrace.steps("BACKWARD").last()
        assertEquals(listOf("a", "b", "c"), forward.visited)
        assertEquals(listOf("c", "b", "a"), backward.visited)
        assertEquals(forward.nodes.first().value, forward.nodes.last().value)
    }

    @Test
    fun insertionKeepsEachIntermediatePointerAssignment() {
        val steps = DoublyLinkedListTrace.steps("INSERT")
        assertEquals(listOf("Insert after a", "Allocate x", "x.prev = a", "x.next = b", "b.prev = x", "a.next = x"), steps.map { it.title })
        fun node(i: Int, id: String) = steps[i].nodes.single { it.id == id }
        assertFalse(steps[0].nodes.any { it.id == "x" })
        assertNull(node(1, "x").prev)
        assertNull(node(1, "x").next)
        assertEquals("a", node(2, "x").prev)
        assertNull(node(2, "x").next)
        assertEquals("b", node(3, "x").next)
        assertEquals("a", node(3, "b").prev)
        assertEquals("x", node(4, "b").prev)
        assertEquals("b", node(4, "a").next)
        assertEquals("x", node(5, "a").next)
    }

    @Test
    fun deletionRetainsDetachedReferencesUntilRelease() {
        val steps = DoublyLinkedListTrace.steps("DELETE")
        assertEquals("c", steps[1].nodes.single { it.id == "a" }.next)
        assertEquals("b", steps[1].nodes.single { it.id == "c" }.prev)
        assertEquals(DoublyNodeState("b", "7", "a", "c"), steps[2].nodes.single { it.id == "b" })
        assertFalse(steps.last().nodes.any { it.id == "b" })
    }

    @Test
    fun terminalStatesHaveCorrectReferencesAndReciprocalLinks() {
        DoublyLinkedListTrace.scenarios.forEach { scenario ->
            val state = DoublyLinkedListTrace.steps(scenario).last()
            assertTrue(state.completed, scenario)
            val byId = state.nodes.associateBy { it.id }
            if (state.head == null) {
                assertNull(state.tail, scenario)
                assertTrue(state.nodes.isEmpty(), scenario)
            } else {
                assertNull(byId.getValue(state.head).prev, scenario)
                assertNull(byId.getValue(state.tail!!).next, scenario)
                val seen = mutableSetOf<String>()
                var id: String? = state.head
                var previous: String? = null
                while (id != null) {
                    assertTrue(seen.add(id), "cycle in $scenario")
                    val node = byId.getValue(id)
                    assertEquals(previous, node.prev, scenario)
                    previous = id
                    id = node.next
                }
                assertEquals(state.tail, previous, scenario)
                assertEquals(byId.keys, seen, scenario)
            }
        }
    }

    @Test
    fun boundaryOperationsExposeHeadAndTailChangesSeparately() {
        val empty = DoublyLinkedListTrace.steps("EMPTY")
        assertNull(empty[0].head)
        assertEquals("x", empty[2].head)
        assertNull(empty[2].tail)
        assertEquals("x", empty.last().tail)
        val single = DoublyLinkedListTrace.steps("SINGLE")
        assertNull(single[1].head)
        assertEquals("a", single[1].tail)
        assertNull(single[2].tail)
        assertTrue(single[2].nodes.isNotEmpty())
        assertTrue(single.last().nodes.isEmpty())
    }
    @Test
    fun lifecycleTracksIncomingLinksEvenBeforeInsertionIsComplete() {
        val insert = DoublyLinkedListTrace.steps("INSERT")
        assertEquals(LinkedNodeLifecycle.ALLOCATED, insert[3].lifecycle["x"])
        // b.prev reaches x even though a.next still reaches b.
        assertEquals(LinkedNodeLifecycle.CONNECTED, insert[4].lifecycle["x"])
        assertEquals("b", insert[4].nodes.single { it.id == "a" }.next)
        assertEquals(LinkedNodeLifecycle.CONNECTED, DoublyLinkedListTrace.steps("PREPEND")[3].lifecycle["x"])
        assertEquals(LinkedNodeLifecycle.CONNECTED, DoublyLinkedListTrace.steps("APPEND")[3].lifecycle["x"])
        assertEquals(LinkedNodeLifecycle.DETACHED, DoublyLinkedListTrace.steps("DELETE")[2].lifecycle["b"])
    }
}
