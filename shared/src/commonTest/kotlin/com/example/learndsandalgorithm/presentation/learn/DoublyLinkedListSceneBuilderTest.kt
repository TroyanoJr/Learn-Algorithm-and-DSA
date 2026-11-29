package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DoublyLinkedListSceneBuilderTest {
    @Test
    fun scenesUseExplicitStablePointerIdentitiesAndTargets() {
        val steps = DoublyLinkedListTrace.steps("INSERT")
        val scenes = DoublyLinkedListSceneBuilder.build(steps)
        assertEquals(scenes, DoublyLinkedListSceneBuilder.build(steps))
        scenes.zip(steps).forEach { (scene, step) ->
            val sub = scene.subScenes.single()
            assertEquals(step.nodes.map { it.id }.toSet(), sub.entities.filter { it.elementId in step.nodes.map { n -> n.id } }.map { it.elementId }.toSet())
            assertTrue(sub.connections.all { it.type == ConnectionType.POINTER_LINK && it.directed })
            fun target(id: String, role: String) = sub.connections.single { it.connectionKey == "pointer:$id:$role" }.toVisualKey
            assertEquals("doubly:${step.head ?: "null:head:HEAD"}", target("head", "HEAD"))
            assertEquals("doubly:${step.tail ?: "null:tail:TAIL"}", target("tail", "TAIL"))
            step.nodes.forEach { node ->
                assertEquals("doubly:${node.prev ?: "null:${node.id}:PREV"}", target(node.id, "PREV"))
                assertEquals("doubly:${node.next ?: "null:${node.id}:NEXT"}", target(node.id, "NEXT"))
            }
        }
        assertFalse(scenes.first().subScenes.single().entities.any { it.elementId == "x" })
        assertEquals("doubly:b", scenes[4].subScenes.single().connections.single { it.connectionKey == "pointer:a:NEXT" }.toVisualKey)
        assertEquals("doubly:x", scenes[5].subScenes.single().connections.single { it.connectionKey == "pointer:a:NEXT" }.toVisualKey)
    }

    @Test
    fun detachedNodeReferencesRemainVisibleUntilRelease() {
        val scenes = DoublyLinkedListSceneBuilder.build(DoublyLinkedListTrace.steps("DELETE"))
        val detached = scenes[2].subScenes.single()
        assertTrue(detached.entities.any { it.elementId == "b" })
        assertEquals("doubly:a", detached.connections.single { it.connectionKey == "pointer:b:PREV" }.toVisualKey)
        assertEquals("doubly:c", detached.connections.single { it.connectionKey == "pointer:b:NEXT" }.toVisualKey)
        assertFalse(scenes.last().subScenes.single().entities.any { it.elementId == "b" })
    }
    @Test
    fun semanticHighlightAndLifecycleDoNotDependOnTitle() {
        DoublyLinkedListTrace.scenarios.forEach { scenario ->
            val steps = DoublyLinkedListTrace.steps(scenario)
            val original = DoublyLinkedListSceneBuilder.build(steps)
            val renamed = DoublyLinkedListSceneBuilder.build(steps.map { it.copy(title = "Different wording") })
            assertEquals(original, renamed)
            steps.zip(original).forEach { (step, scene) ->
                val sub = scene.subScenes.single()
                step.pointer?.let { operation ->
                    assertEquals(ConnectionVisualState.HIGHLIGHTED, sub.connections.single { it.connectionKey == "pointer:${operation.source}:${operation.role}" }.visualState)
                }
                step.nodes.forEach { node ->
                    val entity = sub.entities.single { it.elementId == node.id }
                    val expected = when { node.id == step.active -> EntityVisualState.ACTIVE; node.id in step.visited -> EntityVisualState.VISITED; else -> EntityVisualState.DEFAULT }
                    assertEquals(expected, entity.visualState)
                }
            }
        }
        val insert = DoublyLinkedListSceneBuilder.build(DoublyLinkedListTrace.steps("INSERT"))
        assertEquals("Allocated", insert[1].subScenes.single().entities.single { it.elementId == "x" }.badgeLabel)
        val delete = DoublyLinkedListSceneBuilder.build(DoublyLinkedListTrace.steps("DELETE"))
        assertEquals("Detached", delete[2].subScenes.single().entities.single { it.elementId == "b" }.badgeLabel)
    }
}
