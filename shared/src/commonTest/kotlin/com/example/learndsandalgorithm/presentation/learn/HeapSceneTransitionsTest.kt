package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeapSceneTransitionsTest {
    private fun sub(scene: VisualizationScene, name: String) = scene.subScenes.first { it.subPaneId == name }.entities

    @Test
    fun traceSwapMovesMatchingIdentitiesInBothViewsAtSameProgress() {
        val steps = HeapInsertSiftUpTrace.stepsForInsert(listOf(2, 2, 3), 1)
        val scenes = HeapSceneBuilder.buildInsertScenes(steps)
        val i = steps.indexOfFirst { it.swappedIndices != null }
        val (treeCount, arrayCount) = heapSequenceCounts(scenes)
        val layout = HeapSceneLayout.calculateLayout(treeCount, arrayCount, 320f, 180f)
        val oldTree = sub(scenes[i - 1], "heap_tree")
        val newTree = sub(scenes[i], "heap_tree")
        val oldArray = sub(scenes[i - 1], "heap_array")
        val newArray = sub(scenes[i], "heap_array")
        val tree = heapTransitionEntities(oldTree, newTree, layout.treeNodeBounds, 0.5f).associateBy { it.entity.elementId }
        val array = heapTransitionEntities(oldArray, newArray, layout.arrayCellBounds, 0.5f, arcDistance = 8f).associateBy { it.entity.elementId }
        assertEquals(tree.keys, array.keys)
        assertEquals(steps[i].heap.size, tree.size)
        val movedIds = oldArray.filter { old -> newArray.first { it.elementId == old.elementId }.slotKey != old.slotKey }.map { it.elementId }
        assertEquals(2, movedIds.size)
        movedIds.forEach { id ->
            val old = oldArray.first { it.elementId == id }
            val new = newArray.first { it.elementId == id }
            val start = layout.arrayCellBounds.getValue(old.slotKey)
            val end = layout.arrayCellBounds.getValue(new.slotKey)
            assertTrue(kotlin.math.abs((start.left + end.left) / 2f - array.getValue(id).bounds.left) < 0.001f)
            val oldNode = oldTree.first { it.elementId == id }
            val newNode = newTree.first { it.elementId == id }
            val treeStart = layout.treeNodeBounds.getValue(oldNode.slotKey)
            val treeEnd = layout.treeNodeBounds.getValue(newNode.slotKey)
            val middle = tree.getValue(id).bounds
            val deviation = kotlin.math.sqrt(
                (middle.left - (treeStart.left + treeEnd.left) / 2f) * (middle.left - (treeStart.left + treeEnd.left) / 2f) +
                    (middle.top - (treeStart.top + treeEnd.top) / 2f) * (middle.top - (treeStart.top + treeEnd.top) / 2f))
            assertTrue(kotlin.math.abs(deviation - 22f) < 0.001f)
            assertEquals(1f, tree.getValue(id).alpha)
            assertEquals(1f, array.getValue(id).alpha)
        }
        val first = array.getValue(movedIds[0]).bounds
        val second = array.getValue(movedIds[1]).bounds
        assertTrue(kotlin.math.abs(first.center.y - second.center.y) >= 15.9f)
        val reverse = heapTransitionEntities(newArray, oldArray, layout.arrayCellBounds, 0.5f, arcDistance = 8f).associateBy { it.entity.elementId }
        movedIds.forEach {
            assertTrue(kotlin.math.abs(array.getValue(it).bounds.left - reverse.getValue(it).bounds.left) < 0.001f)
            assertTrue(kotlin.math.abs(array.getValue(it).bounds.top - reverse.getValue(it).bounds.top) < 0.001f)
        }
        assertTrue(heapAdjacentMotionStep(i - 1, i, setOf(i)))
        assertTrue(heapAdjacentMotionStep(i, i - 1, setOf(i)))
        assertFalse(heapAdjacentMotionStep(i, i + 2, setOf(i + 2)))
        assertFalse(heapAdjacentMotionStep(i - 1, i, emptySet()))
    }

    @Test
    fun extractionAndInsertionFadePresenceAndPreserveSlots() {
        val insert = HeapSceneBuilder.buildInsertScenes(HeapInsertSiftUpTrace.stepsForInsert())
        val extract = HeapSceneBuilder.buildExtractScenes(HeapExtractSiftDownTrace.stepsForExtract())
        for (scenes in listOf(insert, extract)) {
            val change = (1 until scenes.size).first { sub(scenes[it - 1], "heap_array").size != sub(scenes[it], "heap_array").size }
            val (treeCount, arrayCount) = heapSequenceCounts(scenes)
            val layout = HeapSceneLayout.calculateLayout(treeCount, arrayCount, 320f, 180f)
            val old = sub(scenes[change - 1], "heap_array")
            val next = sub(scenes[change], "heap_array")
            val half = heapTransitionEntities(old, next, layout.arrayCellBounds, 0.5f)
            val changed = (old.map { it.elementId }.toSet() subtract next.map { it.elementId }.toSet()) +
                (next.map { it.elementId }.toSet() subtract old.map { it.elementId }.toSet())
            changed.forEach { id -> assertEquals(0.5f, half.first { it.entity.elementId == id }.alpha) }
            assertEquals(layout.arrayCellBounds, HeapSceneLayout.calculateLayout(treeCount, arrayCount, 320f, 180f).arrayCellBounds)
        }
    }

    @Test
    fun heapSortBuildAndSwapsRetainDuplicateIdentityAtEndpoints() {
        val steps = HeapSortTrace.stepsForHeapSort(listOf(1, 5, 5, 5))
        val scenes = HeapSceneBuilder.buildSortScenes(steps)
        val (trees, arrays) = heapSequenceCounts(scenes)
        val layout = HeapSceneLayout.calculateLayout(trees, arrays, 360f, 220f)
        steps.indices.drop(1).filter { steps[it].swappedIndices != null || steps[it].buildSwaps.isNotEmpty() }.forEach { i ->
            val old = sub(scenes[i - 1], "heap_array")
            val next = sub(scenes[i], "heap_array")
            val start = heapTransitionEntities(old, next, layout.arrayCellBounds, 0f).associateBy { it.entity.elementId }
            val end = heapTransitionEntities(old, next, layout.arrayCellBounds, 1f).associateBy { it.entity.elementId }
            assertEquals(old.map { it.elementId }.toSet(), next.map { it.elementId }.toSet())
            old.forEach { assertEquals(layout.arrayCellBounds[it.slotKey], start.getValue(it.elementId).bounds) }
            next.forEach { assertEquals(layout.arrayCellBounds[it.slotKey], end.getValue(it.elementId).bounds) }
        }
    }
    @Test
    fun motionEligibilityComesFromTraceEventsAndSwapMetadata() {
        val insert = HeapInsertSiftUpTrace.stepsForInsert(listOf(2, 2, 3), 1)
        val extract = HeapExtractSiftDownTrace.stepsForExtract()
        val build = HeapBuildTrace.stepsForBuild()
        val sort = HeapSortTrace.stepsForHeapSort(listOf(1, 5, 5, 5))
        insert.forEachIndexed { i, step -> assertEquals(step.swappedIndices != null || step.event == InsertSiftUpEvent.APPEND_VALUE, i in heapInsertMotionSteps(insert)) }
        extract.forEachIndexed { i, step -> assertEquals(step.swappedIndices != null || step.event == ExtractSiftDownEvent.SAVE_ROOT_MOVE_LAST || (step.event == ExtractSiftDownEvent.EXTRACT_COMPLETE && step.heap.isEmpty()), i in heapExtractMotionSteps(extract)) }
        build.forEachIndexed { i, step -> assertEquals(step.swappedIndices != null, i in heapBuildMotionSteps(build)) }
        sort.forEachIndexed { i, step -> assertEquals(step.swappedIndices != null || step.buildSwaps.isNotEmpty(), i in heapSortMotionSteps(sort)) }
    }

    @Test
    fun heapSortBuildReplaysRecordedSwapsAndReverseInOrder() {
        val steps = HeapSortTrace.stepsForHeapSort(listOf(1, 5, 5, 5))
        val scenes = HeapSceneBuilder.buildSortScenes(steps)
        val i = steps.indexOfFirst { it.buildSwaps.size == 2 }
        val swaps = steps[i].buildSwaps
        val before = sub(scenes[i - 1], "heap_array")
        val after = sub(scenes[i], "heap_array")
        val (trees, arrays) = heapSequenceCounts(scenes)
        val bounds = HeapSceneLayout.calculateLayout(trees, arrays, 360f, 220f).arrayCellBounds
        val halfway = heapBuildTransitionEntities(before, after, bounds, 0.5f, swaps, false, arcDistance = 8f).associateBy { it.entity.elementId }
        val (first, second) = swaps.first()
        before.forEach { item ->
            val originalIndex = item.slotKey.substringAfterLast(':').toInt()
            val expectedIndex = when (originalIndex) { first -> second; second -> first; else -> originalIndex }
            assertEquals(bounds["array_slot:$expectedIndex"], halfway.getValue(item.elementId).bounds)
        }
        val reverse = heapBuildTransitionEntities(after, before, bounds, 0.5f, swaps, true, arcDistance = 8f).associateBy { it.entity.elementId }
        before.forEach { item -> assertEquals(halfway.getValue(item.elementId).bounds, reverse.getValue(item.elementId).bounds) }
    }

}
