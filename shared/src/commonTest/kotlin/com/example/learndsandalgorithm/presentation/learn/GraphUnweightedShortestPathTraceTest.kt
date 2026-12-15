package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.assertFailsWith
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphUnweightedShortestPathTraceTest {

    @Test
    fun stepsForShortestPathReconstructsShortestRoute() {
        val steps = GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "E")
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(listOf("A", "B", "D", "E"), lastStep.reconstructedPath)
        assertEquals(3, lastStep.distances["E"])
    }
    @Test
    fun disconnectedTargetHasNoPathOrDistance() {
        val graph = mapOf("A" to listOf("B"), "B" to listOf("A"), "C" to emptyList<String>())
        val steps = GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "C", graph)
        val terminal = steps.last()
        assertTrue(terminal.isTerminal)
        assertEquals(null, terminal.distances["C"])
        assertEquals(null, terminal.reconstructedPath)
        assertTrue(terminal.explanation.contains("unreachable"))
        val scene = GraphSceneBuilder.buildShortestPathScenes(steps, graph).last()
        assertTrue(scene.subScenes.single().connections.none { it.visualState == ConnectionVisualState.PATH })
        assertEquals(listOf("A", "B"), GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "B", graph).last().reconstructedPath)
        assertEquals(listOf("A"), GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "A", graph).last().reconstructedPath)
        assertFailsWith<IllegalArgumentException> { GraphUnweightedShortestPathTrace.stepsForShortestPath("X", "C", graph) }
        assertFailsWith<IllegalArgumentException> { GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "A", mapOf("A" to listOf("A"))) }
        assertFailsWith<IllegalArgumentException> { GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "B", mapOf("A" to listOf("B"), "B" to emptyList())) }
    }


}
