package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkedListSceneLayoutTest {

    @Test
    fun testEmptyLinkedListLayout() {
        val layout = LinkedListSceneLayout.calculateLayout(
            subScene = StructureSubScene(
                subPaneId = "pane",
                type = StructureType.LINKED_LIST,
                entities = listOf(
                    VisualEntity("linked_list:head_ptr", "head_ptr", "HEAD", "slot:head"),
                    VisualEntity("linked_list:null_ptr", "null_ptr", "null", "slot:null")
                ),
                connections = listOf(
                    VisualConnection("link:head_ptr->null_ptr", "linked_list:head_ptr", "linked_list:null_ptr")
                )
            ),
            availableWidthDp = 360f,
            availableHeightDp = 400f
        )

        assertTrue(layout.nodeBounds.containsKey("slot:head"))
        assertTrue(layout.nodeBounds.containsKey("slot:null"))
        assertEquals(1, layout.connectionLines.size)
        assertTrue(layout.requiredSceneWidth > 0f)
    }

    @Test
    fun testSingleNodeLinkedListLayout() {
        val scenes = LinkedListSceneBuilder.buildIntroductionScenes(listOf("42"))
        val layout = LinkedListSceneLayout.calculateLayout(
            subScene = scenes.first().subScenes.first(),
            availableWidthDp = 360f,
            availableHeightDp = 400f
        )

        assertTrue(layout.nodeBounds.containsKey("slot:head"))
        assertTrue(layout.nodeBounds.containsKey("slot:0"))
        assertTrue(layout.nodeBounds.containsKey("slot:null"))
        assertTrue(layout.connectionLines.size >= 2)
        layout.nodeBounds.values.forEach { rect ->
            assertTrue(rect.left >= 0f)
            assertTrue(rect.top >= 0f)
        }
    }

    @Test
    fun testMultipleNodesAndDetachedNodesLayout() {
        val steps = LinkedListTrace.insertionSteps("HEAD")
        val scenes = LinkedListSceneBuilder.buildInsertionScenes(steps)
        val layout = LinkedListSceneLayout.calculateLayout(
            subScene = scenes.first().subScenes.first(),
            availableWidthDp = 360f,
            availableHeightDp = 400f
        )

        assertTrue(layout.connectionLines.isNotEmpty())
        layout.nodeBounds.values.forEach { rect ->
            assertTrue(rect.left >= 0f)
            assertTrue(rect.top >= 0f)
        }
    }
    @Test
    fun sequenceBoundsCoverEveryInsertionAndRemovalFrame() {
        val sequences = listOf(
            LinkedListSceneBuilder.buildInsertionScenes(LinkedListTrace.insertionSteps("MIDDLE")),
            LinkedListSceneBuilder.buildRemovalScenes(LinkedListTrace.removalSteps("HEAD"))
        )
        sequences.forEach { scenes ->
            val bounds = LinkedListSceneLayout.sequenceBounds(scenes, 320f, 150f)
            scenes.forEach { scene ->
                val layout = LinkedListSceneLayout.calculateLayout(scene.subScenes.single(), 320f, 150f)
                assertTrue(bounds.first >= layout.requiredSceneWidth)
                assertTrue(bounds.second >= layout.requiredSceneHeight)
            }
        }
    }

    @Test
    fun middleRemovalBypassRouteDoesNotPassThroughRemovedNode() {
        val scene = LinkedListSceneBuilder.buildRemovalScenes(LinkedListTrace.removalSteps("MIDDLE"))[1]
        val pane = scene.subScenes.single()
        val source = pane.entities.single { it.dataValue == "7" }
        val removed = pane.entities.single { it.dataValue == "19" }
        val target = pane.entities.single { it.dataValue == "45" }
        val edge = pane.connections.single { it.fromVisualKey == source.visualKey && it.toVisualKey == target.visualKey }
        val layout = LinkedListSceneLayout.calculateLayout(pane)
        val route = layout.connectionRoutes.getValue(edge.connectionKey)
        val obstacle = layout.nodeBounds.getValue(removed.slotKey)
        assertTrue(route.size > 2)
        route.zipWithNext().forEach { (a, b) ->
            if (a.x == b.x) assertTrue(a.x <= obstacle.left || a.x >= obstacle.right || maxOf(a.y, b.y) <= obstacle.top || minOf(a.y, b.y) >= obstacle.bottom)
            else assertTrue(a.y <= obstacle.top || a.y >= obstacle.bottom || maxOf(a.x, b.x) <= obstacle.left || minOf(a.x, b.x) >= obstacle.right)
        }
        assertTrue(route.all { it.x in 0f..layout.requiredSceneWidth && it.y in 0f..layout.requiredSceneHeight })
    }

}
