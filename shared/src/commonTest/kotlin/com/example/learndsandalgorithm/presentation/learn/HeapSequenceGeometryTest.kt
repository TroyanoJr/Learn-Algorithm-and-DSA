package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HeapSequenceGeometryTest {
    @Test
    fun sequenceReservesLargestInsertionAndExtractionFrames() {
        val insertion = HeapSceneBuilder.buildInsertScenes(HeapInsertSiftUpTrace.stepsForInsert())
        val extraction = HeapSceneBuilder.buildExtractScenes(HeapExtractSiftDownTrace.stepsForExtract())
        for (scenes in listOf(insertion, extraction)) {
            val (treeCount, arrayCount) = heapSequenceCounts(scenes)
            assertTrue(scenes.map { it.subScenes.first { sub -> sub.subPaneId == "heap_tree" }.entities.size }.distinct().size > 1)
            assertEquals(scenes.maxOf { it.subScenes.first { sub -> sub.subPaneId == "heap_tree" }.entities.size }, treeCount)
            assertEquals(scenes.maxOf { it.subScenes.first { sub -> sub.subPaneId == "heap_array" }.entities.size }, arrayCount)
            val reference = HeapSceneLayout.calculateLayout(treeCount, arrayCount, 320f, 180f)
            val naturalSequence = heapSequenceNaturalLayout(treeCount to arrayCount)
            scenes.forEach { scene ->
                val layout = HeapSceneLayout.calculateLayout(treeCount, arrayCount, 320f, 180f)
                assertEquals(reference.treeNodeBounds, layout.treeNodeBounds)
                assertEquals(reference.arrayCellBounds, layout.arrayCellBounds)
                val singleFrame = heapSequenceNaturalLayout(heapSequenceCounts(listOf(scene)))
                assertTrue(naturalSequence.requiredSceneWidth >= singleFrame.requiredSceneWidth)
                assertTrue(naturalSequence.requiredSceneHeight >= singleFrame.requiredSceneHeight)
            }
        }
        assertEquals(0 to 0, heapSequenceCounts(emptyList()))
    }

    @Test
    fun propertyDropdownKeepsAllTopicsOnce() {
        assertEquals(HeapPropertyTopic.entries.toSet(), heapTopicOptions.map { it.first }.toSet())
        assertEquals(HeapPropertyTopic.entries.size, heapTopicOptions.size)
        assertTrue(heapTopicOptions.all { it.second.isNotBlank() })
    }
}
