package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DoublyLinkedListSceneLayoutTest {
    @Test
    fun geometryIsStableAndAllRoutesStayWithinScene() {
        DoublyLinkedListTrace.scenarios.forEach { scenario ->
            val steps = DoublyLinkedListTrace.steps(scenario)
            val slots = DoublyLinkedListSceneLayout.slots(steps)
            val scenes = DoublyLinkedListSceneBuilder.build(steps)
            val layouts = scenes.map { DoublyLinkedListSceneLayout.calculate(it, slots) }
            assertEquals(1, layouts.map { it.width to it.height }.distinct().size, scenario)
            slots.forEach { id ->
                assertTrue(layouts.mapNotNull { it.bounds[id] }.distinct().size <= 1, "$scenario $id moves")
            }
            layouts.forEach { layout ->
                layout.bounds.values.forEach { r ->
                    assertTrue(r.left >= 0 && r.top >= 0 && r.right <= layout.width && r.bottom <= layout.height)
                }
                layout.routes.values.flatten().forEach { p ->
                    assertTrue(p.x in 0f..layout.width && p.y in 0f..layout.height)
                }
                val nodeRects = layout.bounds.filterKeys { it != "head" && it != "tail" }.values
                layout.routes.values.forEach { route ->
                    route.zipWithNext().forEach { (a, b) ->
                        nodeRects.forEach { rect ->
                            if (a.x == b.x) {
                                assertTrue(a.x <= rect.left || a.x >= rect.right || maxOf(a.y, b.y) <= rect.top || minOf(a.y, b.y) >= rect.bottom)
                            } else {
                                assertTrue(a.y <= rect.top || a.y >= rect.bottom || maxOf(a.x, b.x) <= rect.left || minOf(a.x, b.x) >= rect.right)
                            }
                        }
                    }
                }
                listOf(320f to 150f, 400f to 180f, 700f to 300f).forEach { (w, h) ->
                    val scale = minOf(1f, w / layout.width, h / layout.height)
                    assertTrue(layout.width * scale <= w && layout.height * scale <= h)
                }
            }
        }
    }

    @Test
    fun insertionSlotsMatchScenarioOrder() {
        assertEquals(listOf("x", "a", "b", "c"), DoublyLinkedListSceneLayout.slots(DoublyLinkedListTrace.steps("PREPEND")))
        assertEquals(listOf("a", "x", "b", "c"), DoublyLinkedListSceneLayout.slots(DoublyLinkedListTrace.steps("INSERT")))
        assertEquals(listOf("a", "b", "c", "x"), DoublyLinkedListSceneLayout.slots(DoublyLinkedListTrace.steps("APPEND")))
        assertEquals(listOf("a", "b", "c"), DoublyLinkedListSceneLayout.slots(DoublyLinkedListTrace.steps("DELETE")))
    }

    @Test
    fun nextAndPreviousUseSeparateLanes() {
        val steps = DoublyLinkedListTrace.steps("FORWARD")
        val layout = DoublyLinkedListSceneLayout.calculate(DoublyLinkedListSceneBuilder.build(steps).first(), DoublyLinkedListSceneLayout.slots(steps))
        val next = layout.routes.getValue("pointer:a:NEXT")
        val prev = layout.routes.getValue("pointer:b:PREV")
        assertNotEquals(next[1].y, prev[1].y)
        assertTrue(next[1].y < DoublyLinkedListSceneLayout.NODE_TOP)
        assertTrue(prev[1].y > DoublyLinkedListSceneLayout.NODE_TOP + DoublyLinkedListSceneLayout.NODE_HEIGHT)
    }

    @Test
    fun convergingPointersUseDifferentTargetAnchors() {
        val steps = DoublyLinkedListTrace.steps("INSERT")
        val layout = DoublyLinkedListSceneLayout.calculate(DoublyLinkedListSceneBuilder.build(steps)[3], DoublyLinkedListSceneLayout.slots(steps))
        assertNotEquals(layout.routes.getValue("pointer:a:NEXT").last(), layout.routes.getValue("pointer:x:NEXT").last())
        assertNotEquals(layout.routes.getValue("pointer:b:PREV").last(), layout.routes.getValue("pointer:x:PREV").last())
    }
}
