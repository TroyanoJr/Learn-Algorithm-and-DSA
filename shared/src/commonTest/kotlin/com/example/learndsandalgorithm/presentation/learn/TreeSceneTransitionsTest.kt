package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TreeSceneTransitionsTest {
    private fun bounds(sub: StructureSubScene): Map<String, Rect2D> =
        sub.entities.mapIndexed { i, node -> node.slotKey to Rect2D(i * 60f, i * 10f, 40f, 40f) }.toMap()

    @Test
    fun insertAndReverseFadeOnlyTheNewIdentityAndKeepBranchesAttached() {
        val scenes = BstSceneBuilder.buildBstOperationsScenes(BstOperationsTrace.stepsForOperation(BstOpType.INSERT))
        val change = (1 until scenes.size).first { i ->
            scenes[i].subScenes.first().entities.count { it.presenceState == EntityPresenceState.PRESENT } >
                scenes[i - 1].subScenes.first().entities.count { it.presenceState == EntityPresenceState.PRESENT }
        }
        val before = scenes[change - 1].subScenes.first()
        val after = scenes[change].subScenes.first()
        val slots = bounds(after)
        val half = treeTransitionFrame(before, after, slots, slots, 0.5f)
        val inserted = half.nodes.first { it.entity.elementId == "node:N6_new" }
        assertEquals(0.5f, inserted.alpha)
        assertTrue(half.nodes.filter { it.entity.elementId != "node:N6_new" }.all { it.alpha == 1f })
        half.branches.forEach { edge ->
            assertEquals(half.nodes.first { it.entity.visualKey == edge.connection.fromVisualKey }.bounds, edge.from)
            assertEquals(half.nodes.first { it.entity.visualKey == edge.connection.toVisualKey }.bounds, edge.to)
        }
        val reverse = treeTransitionFrame(after, before, slots, slots, 0.5f)
        assertEquals(inserted.alpha, reverse.nodes.first { it.entity.elementId == "node:N6_new" }.alpha)
        assertEquals(0f, treeTransitionFrame(before, after, slots, slots, 0f).nodes.first { it.entity.elementId == "node:N6_new" }.alpha)
        assertEquals(1f, treeTransitionFrame(before, after, slots, slots, 1f).nodes.first { it.entity.elementId == "node:N6_new" }.alpha)
    }

    @Test
    fun successorCopyKeepsBothNodeIdentitiesAtTheirSlots() {
        val scenes = BstSceneBuilder.buildBstOperationsScenes(BstOperationsTrace.stepsForOperation(BstOpType.DELETE_CASE_3_TWO_CHILDREN))
        val before = scenes[1].subScenes.first()
        val after = scenes[2].subScenes.first()
        val slots = bounds(after)
        val frame = treeTransitionFrame(before, after, slots, slots, 0.5f)
        assertEquals("12", frame.nodes.first { it.entity.elementId == "node:N10" }.entity.dataValue)
        listOf("node:N10", "node:N12").forEach { id ->
            val node = frame.nodes.first { it.entity.elementId == id }
            assertEquals(slots[node.entity.slotKey], node.bounds)
            assertEquals(1f, node.alpha)
        }
    }

    @Test
    fun survivorMovementAndConnectionUseInterpolatedEndpoints() {
        val scene = BstSceneBuilder.buildBstOperationsScenes(BstOperationsTrace.stepsForOperation(BstOpType.SEARCH)).first().subScenes.first()
        val start = bounds(scene)
        val end = start.mapValues { (_, rect) -> rect.copy(left = rect.left + 20f) }
        val half = treeTransitionFrame(scene, scene, start, end, 0.5f)
        half.nodes.forEach { node -> assertEquals(start.getValue(node.entity.slotKey).left + 10f, node.bounds.left) }
        half.branches.forEach { edge -> assertEquals(half.nodes.first { it.entity.visualKey == edge.connection.toVisualKey }.bounds, edge.to) }
    }
    @Test
    fun deletingSuccessorFadesTheOriginalNodeAndItsEdge() {
        val scenes = BstSceneBuilder.buildBstOperationsScenes(BstOperationsTrace.stepsForOperation(BstOpType.DELETE_CASE_3_TWO_CHILDREN))
        val before = scenes[scenes.lastIndex - 1].subScenes.first()
        val after = scenes.last().subScenes.first()
        val slots = bounds(after)
        val half = treeTransitionFrame(before, after, slots, slots, 0.5f)
        assertEquals(0.5f, half.nodes.first { it.entity.elementId == "node:N12" }.alpha)
        assertEquals(0.5f, half.branches.first { it.connection.connectionKey == "branch:tree_slot:N15->tree_slot:N12" }.alpha)
        assertEquals(1f, half.nodes.first { it.entity.elementId == "node:N10" }.alpha)
        val final = treeTransitionFrame(before, after, slots, slots, 1f)
        assertEquals(0f, final.nodes.first { it.entity.elementId == "node:N12" }.alpha)
        val snap = treeTransitionFrame(null, after, slots, slots, 1f)
        assertTrue(snap.nodes.all { it.alpha == 1f })
        assertTrue(snap.nodes.none { it.entity.elementId == "node:N12" })
    }

}
