package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CircularLinkedListTest {
    @Test
    fun everyOperationStepHasTheExpectedStateChange() {
        val expected = mapOf(
            "TRAVERSE" to listOf("-", "-", "-", "-"),
            "INSERT" to listOf("+x", "x.next=b", "a.next=x"),
            "APPEND" to listOf("+x", "x.next=a", "c.next=x", "tail=x"),
            "PREPEND" to listOf("+x", "x.next=a", "c.next=x", "head=x"),
            "DELETE" to listOf("a.next=c", "-b"),
            "HEAD" to listOf("c.next=b", "head=b", "-a"),
            "TAIL" to listOf("-", "-", "b.next=a", "tail=b", "-c"),
            "EMPTY" to listOf("+x", "x.next=x", "head=x", "tail=x"),
            "SINGLE" to listOf("head=null", "tail=null", "-a")
        )
        fun change(a: CircularStep, b: CircularStep): String {
            val old = a.nodes.associateBy { it.id }
            val new = b.nodes.associateBy { it.id }
            val changes = mutableListOf<String>()
            (new.keys - old.keys).forEach { changes += "+$it"; assertNull(new.getValue(it).next) }
            (old.keys - new.keys).forEach { changes += "-$it" }
            if (a.head != b.head) changes += "head=${b.head}"
            if (a.tail != b.tail) changes += "tail=${b.tail}"
            old.keys.intersect(new.keys).forEach { id ->
                if (old.getValue(id).next != new.getValue(id).next) changes += "$id.next=${new.getValue(id).next}"
            }
            return if (changes.isEmpty()) "-" else changes.single()
        }
        expected.forEach { (scenario, transitions) ->
            assertEquals(transitions, CircularLinkedListTrace.steps(scenario).zipWithNext(::change), scenario)
        }
    }

    @Test
    fun traversalStopsAtStartingIdentityDespiteDuplicateValues() {
        val steps = CircularLinkedListTrace.steps("TRAVERSE")
        assertEquals(listOf("a", "b", "c"), steps.last().visited)
        assertEquals(steps.last().nodes.first().value, steps.last().nodes.last().value)
        assertEquals(5, steps.size)
    }

    @Test
    fun eachTransitionMakesAtMostOneReferenceAssignment() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            steps.zipWithNext().forEach { (before, after) ->
                val a = before.nodes.associateBy { it.id }
                val b = after.nodes.associateBy { it.id }
                val changes = (if (before.head != after.head) 1 else 0) + (if (before.tail != after.tail) 1 else 0) +
                    a.keys.intersect(b.keys).count { a.getValue(it).next != b.getValue(it).next }
                assertTrue(changes <= 1, "$scenario: ${after.title}")
                assertTrue((a.keys - b.keys).size + (b.keys - a.keys).size <= 1)
            }
        }
        val append = CircularLinkedListTrace.steps("APPEND")
        assertEquals(listOf("Append", "Allocate x", "x.next = head", "c.next = x", "tail = x"), append.map { it.title })
        assertEquals("a", append[2].nodes.single { it.id == "x" }.next)
        assertEquals("a", append[2].nodes.single { it.id == "c" }.next)
        assertEquals("x", append[3].nodes.single { it.id == "c" }.next)
        assertEquals("c", append[3].tail)
        val removal = CircularLinkedListTrace.steps("HEAD")
        assertEquals("b", removal[1].nodes.single { it.id == "c" }.next)
        assertEquals("a", removal[1].head)
        assertEquals("b", removal[2].nodes.single { it.id == "a" }.next)
        assertFalse(removal.last().nodes.any { it.id == "a" })
    }

    @Test
    fun terminalStatesFormExactlyOneCycleOrAreEmpty() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val state = CircularLinkedListTrace.steps(scenario).last()
            assertTrue(state.completed)
            val nodes = state.nodes.associateBy { it.id }
            if (state.head == null) {
                assertNull(state.tail); assertTrue(nodes.isEmpty())
            } else {
                assertEquals(state.head, nodes.getValue(state.tail!!).next)
                var current = state.head
                val seen = mutableSetOf<String>()
                do {
                    assertTrue(seen.add(current!!), scenario)
                    current = nodes.getValue(current).next
                    assertNotNull(current)
                } while (current != state.head)
                assertEquals(nodes.keys, seen, scenario)
            }
        }
        val empty = CircularLinkedListTrace.steps("EMPTY")
        assertNull(empty[1].nodes.single().next)
        assertEquals("x", empty[2].nodes.single().next)
        val single = CircularLinkedListTrace.steps("SINGLE")
        assertEquals("a", single[2].nodes.single().next)
        assertNull(single[2].head); assertNull(single[2].tail)
    }

    @Test
    fun scenesContainOnlyActualDirectedPointersAndExplicitNulls() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            val scenes = CircularLinkedListSceneBuilder.build(steps)
            assertEquals(scenes, CircularLinkedListSceneBuilder.build(steps))
            scenes.zip(steps).forEach { (scene, step) ->
                val sub = scene.subScenes.single()
                assertTrue(sub.connections.all { it.type == ConnectionType.POINTER_LINK && it.directed })
                assertEquals("circular:${step.head ?: "null:head:HEAD"}", sub.connections.single { it.connectionKey == "pointer:head:HEAD" }.toVisualKey)
                assertEquals("circular:${step.tail ?: "null:tail:TAIL"}", sub.connections.single { it.connectionKey == "pointer:tail:TAIL" }.toVisualKey)
                assertEquals(step.nodes.map { it.id }.toSet(), sub.entities.filter { e -> step.nodes.any { it.id == e.elementId } }.map { it.elementId }.toSet())
                step.nodes.forEach { node ->
                    val edge = sub.connections.single { it.connectionKey == "pointer:${node.id}:NEXT" }
                    assertEquals("circular:${node.next ?: "null:${node.id}:NEXT"}", edge.toVisualKey)
                }
            }
        }
        val insert = CircularLinkedListSceneBuilder.build(CircularLinkedListTrace.steps("INSERT"))
        assertFalse(insert.first().subScenes.single().entities.any { it.elementId == "x" })
        val single = CircularLinkedListSceneBuilder.build(CircularLinkedListTrace.steps("SINGLE"))
        assertEquals("circular:a", single.first().subScenes.single().connections.single { it.connectionKey == "pointer:a:NEXT" }.toVisualKey)
    }

    @Test
    fun geometryContainsRoutesAndAvoidsNodeInteriors() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            val slots = CircularLinkedListSceneLayout.slots(scenario, steps)
            val layouts = CircularLinkedListSceneBuilder.build(steps).map { CircularLinkedListSceneLayout.calculate(it, slots) }
            assertEquals(1, layouts.map { it.width to it.height }.distinct().size)
            slots.forEach { id -> assertTrue(layouts.mapNotNull { it.bounds[id] }.distinct().size <= 1) }
            layouts.forEach { layout ->
                val nodes = layout.bounds.filterKeys { it != "head" && it != "tail" }.values
                layout.routes.values.forEach { route ->
                    route.forEach { p -> assertTrue(p.x in 0f..layout.width && p.y in 0f..layout.height) }
                    route.zipWithNext().forEach { (a, b) -> nodes.forEach { r ->
                        if (a.x == b.x) assertTrue(a.x <= r.left || a.x >= r.right || maxOf(a.y, b.y) <= r.top || minOf(a.y, b.y) >= r.bottom)
                        else assertTrue(a.y <= r.top || a.y >= r.bottom || maxOf(a.x, b.x) <= r.left || minOf(a.x, b.x) >= r.right)
                    } }
                }
                listOf(320f to 150f, 400f to 180f, 700f to 300f).forEach { (w, h) ->
                    val scale = minOf(1f, w / layout.width, h / layout.height)
                    assertTrue(layout.width * scale <= w && layout.height * scale <= h)
                }
            }
        }
        val steps = CircularLinkedListTrace.steps("SINGLE")
        val layout = CircularLinkedListSceneLayout.calculate(CircularLinkedListSceneBuilder.build(steps).first(), CircularLinkedListSceneLayout.slots("SINGLE", steps))
        assertTrue(layout.routes.getValue("pointer:a:NEXT").any { it.y > 118f })
        val append = CircularLinkedListTrace.steps("APPEND")
        val intermediate = CircularLinkedListSceneLayout.calculate(CircularLinkedListSceneBuilder.build(append)[2], CircularLinkedListSceneLayout.slots("APPEND", append))
        assertTrue(intermediate.routes.getValue("pointer:c:NEXT").last() != intermediate.routes.getValue("pointer:x:NEXT").last())
    }
    @Test
    fun searchAndReturnExposeActualPointersWithoutChangingTheList() {
        val steps = CircularLinkedListTrace.steps("TAIL")
        assertEquals(steps[0].nodes, steps[1].nodes)
        assertEquals(steps[0].nodes, steps[2].nodes)
        assertEquals(LinkedPointerOperation("a", LinkedPointerRole.NEXT, "b"), steps[1].pointer)
        assertEquals(LinkedPointerOperation("b", LinkedPointerRole.NEXT, "c"), steps[2].pointer)
        assertEquals("b", steps[2].active)
        val traversal = CircularLinkedListTrace.steps("TRAVERSE").last()
        assertEquals("a", traversal.active)
        assertEquals(listOf("a", "b", "c"), traversal.visited)
        assertEquals(LinkedPointerOperation("c", LinkedPointerRole.NEXT, "a"), traversal.pointer)
    }

    @Test
    fun highlightingAndLifecycleAreIndependentOfTitles() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            val scenes = CircularLinkedListSceneBuilder.build(steps)
            assertEquals(scenes, CircularLinkedListSceneBuilder.build(steps.map { it.copy(title = "Different wording") }))
            steps.zip(scenes).forEach { (step, scene) ->
                val sub = scene.subScenes.single()
                step.pointer?.let { operation ->
                    assertEquals(ConnectionVisualState.HIGHLIGHTED, sub.connections.single { it.connectionKey == "pointer:${operation.source}:${operation.role}" }.visualState)
                }
                step.nodes.forEach { node ->
                    val expected = when { node.id == step.active -> EntityVisualState.ACTIVE; node.id in step.visited -> EntityVisualState.VISITED; else -> EntityVisualState.DEFAULT }
                    assertEquals(expected, sub.entities.single { it.elementId == node.id }.visualState)
                }
            }
        }
        val insert = CircularLinkedListSceneBuilder.build(CircularLinkedListTrace.steps("INSERT"))
        assertEquals("Allocated", insert[1].subScenes.single().entities.single { it.elementId == "x" }.badgeLabel)
        val delete = CircularLinkedListSceneBuilder.build(CircularLinkedListTrace.steps("DELETE"))
        assertEquals("Detached", delete[1].subScenes.single().entities.single { it.elementId == "b" }.badgeLabel)
    }

    @Test
    fun selectorMappingsCoverEachScenarioOnce() {
        assertEquals(DoublyLinkedListTrace.scenarios.toSet(), doublyScenarioCategories.flatMap { it.options }.map { it.first }.toSet())
        assertEquals(DoublyLinkedListTrace.scenarios.size, doublyScenarioCategories.sumOf { it.options.size })
        assertEquals(CircularLinkedListTrace.scenarios.toSet(), circularScenarioCategories.flatMap { it.options }.map { it.first }.toSet())
        assertEquals(CircularLinkedListTrace.scenarios.size, circularScenarioCategories.sumOf { it.options.size })
    }
    @Test
    fun lifecycleChangesWhenAnIncomingLinkConnectsTheNewNode() {
        listOf("APPEND", "PREPEND").forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            assertEquals(LinkedNodeLifecycle.ALLOCATED, steps[2].lifecycle["x"])
            assertEquals(LinkedNodeLifecycle.CONNECTED, steps[3].lifecycle["x"])
            assertEquals("c", steps[3].tail)
            assertEquals("a", steps[3].head)
        }
    }
}
