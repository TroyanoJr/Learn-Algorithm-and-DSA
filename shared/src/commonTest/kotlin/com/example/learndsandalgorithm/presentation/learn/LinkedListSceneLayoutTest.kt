package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkedListSceneLayoutTest {

    @Test
    fun operationSequencesReserveIdentityColumnsAndKeepMovingRoutesAttached() {
        val sequences = listOf("HEAD", "MIDDLE", "TAIL").flatMap { scenario ->
            listOf(
                LinkedListSceneBuilder.buildInsertionScenes(LinkedListTrace.insertionSteps(scenario)),
                LinkedListSceneBuilder.buildRemovalScenes(LinkedListTrace.removalSteps(scenario))
            )
        }
        sequences.forEach { scenes ->
            val reserved = LinkedListSceneLayout.reservedSlots(scenes)
            val positions = mutableMapOf<String, Float>()
            val bounds = LinkedListSceneLayout.sequenceBounds(scenes, 320f, 150f, reservedSlots = reserved)
            scenes.forEach { scene ->
                val pane = scene.subScenes.single()
                val layout = LinkedListSceneLayout.calculateLayout(pane, 320f, 150f, reservedSlots = reserved)
                pane.entities.filter { it.elementId in reserved }.forEach { entity ->
                    val rect = layout.nodeBounds.getValue(entity.slotKey)
                    val prior = positions[entity.elementId]
                    positions[entity.elementId] = rect.left
                    if (prior != null) assertEquals(prior, rect.left)
                }
                val moving = pane.entities.firstOrNull { it.slotKey.startsWith("slot:detached") }
                if (moving != null) {
                    val top = layout.nodeBounds.getValue(moving.slotKey).top - 40f
                    val middle = LinkedListSceneLayout.calculateLayout(pane, 320f, 150f,
                        reservedSlots = reserved, animatedTops = mapOf(moving.elementId to top))
                    assertEquals(top, middle.nodeBounds.getValue(moving.slotKey).top)
                    val boxes = middle.nodeBounds.values.toList()
                    boxes.forEachIndexed { i, a -> boxes.drop(i + 1).forEach { b ->
                        assertTrue(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top)
                    } }
                    middle.connectionRoutes.forEach { (id, route) ->
                        assertEquals(middle.connectionLines.getValue(id).start, route.first())
                        assertEquals(middle.connectionLines.getValue(id).end, route.last())
                        assertTrue(route.all { it.x in 0f..bounds.first && it.y in 0f..bounds.second })
                    }
                }
            }
            scenes.zipWithNext().forEach { (before, after) ->
                val oldPane = before.subScenes.single()
                val newPane = after.subScenes.single()
                val oldLayout = LinkedListSceneLayout.calculateLayout(oldPane, 320f, 150f, reservedSlots = reserved)
                val newLayout = LinkedListSceneLayout.calculateLayout(newPane, 320f, 150f, reservedSlots = reserved)
                newPane.entities.filter { it.elementId in reserved }.forEach { entity ->
                    val oldEntity = oldPane.entities.firstOrNull { it.elementId == entity.elementId } ?: return@forEach
                    val oldRect = oldLayout.nodeBounds.getValue(oldEntity.slotKey)
                    val newRect = newLayout.nodeBounds.getValue(entity.slotKey)
                    if (oldRect.top != newRect.top) {
                        val halfway = LinkedListSceneLayout.calculateLayout(newPane, 320f, 150f, reservedSlots = reserved,
                            animatedTops = mapOf(entity.elementId to (oldRect.top + newRect.top) / 2f))
                        assertEquals((oldRect.top + newRect.top) / 2f, halfway.nodeBounds.getValue(entity.slotKey).top)
                        halfway.connectionRoutes.forEach { (id, route) ->
                            assertEquals(halfway.connectionLines.getValue(id).start, route.first())
                            assertEquals(halfway.connectionLines.getValue(id).end, route.last())
                            assertTrue(route.all { it.x in 0f..bounds.first && it.y in 0f..bounds.second })
                        }
                    }
                }
            }
        }
    }

    @Test
    fun compactGapAndLargerFontPreserveRoutesAndSequenceBounds() {
        val scenes = LinkedListSceneBuilder.buildRemovalScenes(LinkedListTrace.removalSteps("MIDDLE"))
        val normal = LinkedListSceneLayout.calculateLayout(scenes[1].subScenes.single(), 320f, 150f)
        val enlarged = LinkedListSceneLayout.calculateLayout(scenes[1].subScenes.single(), 320f, 150f, fontScale = 1.5f)
        assertEquals(24f, LinkedListSceneLayout.SCENE_GAP_DP)
        assertEquals(normal.nodeBounds.getValue("slot:0").width * 1.5f, enlarged.nodeBounds.getValue("slot:0").width)
        val bounds = LinkedListSceneLayout.sequenceBounds(scenes, 320f, 150f, fontScale = 1.5f)
        assertTrue(bounds.first >= enlarged.requiredSceneWidth && bounds.second >= enlarged.requiredSceneHeight)
        enlarged.connectionRoutes.values.flatten().forEach { point ->
            assertTrue(point.x in 0f..enlarged.requiredSceneWidth && point.y in 0f..enlarged.requiredSceneHeight)
        }
    }

    @Test
    fun variantCanvasReservesSpaceForIncreasedTextScale() {
        assertEquals(400f to 184f, linkedVariantCanvasSize(400f, 184f, 1f))
        assertEquals(600f to 276f, linkedVariantCanvasSize(400f, 184f, 1.5f))
    }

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
