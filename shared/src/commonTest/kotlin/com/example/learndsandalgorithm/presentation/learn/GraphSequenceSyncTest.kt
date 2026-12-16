package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphSequenceSyncTest {
    @Test
    fun sceneMessagesAndIndexesFollowEveryRecordedStep() {
        val sequences = buildList<Pair<List<VisualizationScene>, List<String>>> {
            GraphConceptTopic.entries.forEach { topic ->
                val steps = GraphFundamentalsTrace.stepsForTopic(topic)
                add(GraphSceneBuilder.buildFundamentalsScenes(steps) to steps.map { it.explanation })
            }
            val bfs = GraphBfsTrace.stepsForBfs()
            add(GraphSceneBuilder.buildBfsScenes(bfs) to bfs.map { it.explanation })
            val dfs = GraphDfsTrace.stepsForDfs()
            add(GraphSceneBuilder.buildDfsScenes(dfs) to dfs.map { it.explanation })
            ComponentCycleTopic.entries.forEach { topic ->
                val steps = GraphComponentsCycleTrace.stepsForTopic(topic)
                add(GraphSceneBuilder.buildComponentsCycleScenes(steps) to steps.map { it.explanation })
            }
            val shortest = GraphUnweightedShortestPathTrace.stepsForShortestPath()
            add(GraphSceneBuilder.buildShortestPathScenes(shortest) to shortest.map { it.explanation })
            val dijkstra = DijkstraTrace.stepsForDijkstra()
            add(GraphSceneBuilder.buildDijkstraScenes(dijkstra) to dijkstra.map { it.explanation })
            val topo = TopologicalSortTrace.stepsForTopoSort()
            add(GraphSceneBuilder.buildTopologicalSortScenes(topo) to topo.map { it.explanation })
        }
        sequences.forEach { (scenes, explanations) ->
            assertEquals(explanations.size, scenes.size)
            scenes.forEachIndexed { index, scene ->
                assertEquals(index, scene.stepIndex)
                assertEquals(explanations[index], scene.globalMessage)
            }
        }
    }

    @Test
    fun everyRepresentationStepRetainsTheSameListMatrixAndExplanation() {
        RepresentationView.entries.forEach { view ->
            val steps = GraphRepresentationsTrace.stepsForView(view)
            assertTrue(steps.isNotEmpty())
            assertTrue(steps.last().isTerminal)
            steps.forEach { step ->
                assertEquals(view, step.view)
                assertTrue(step.explanation.isNotBlank())
                assertTrue(step.badgeText.isNotBlank())
                assertTrue(step.inspectedVertex == null || step.inspectedVertex in step.vertices)
                step.vertices.forEachIndexed { row, from ->
                    step.vertices.forEachIndexed { col, to ->
                        val expected = if (to in step.adjList.getValue(from)) 1 else 0
                        assertEquals(expected, step.adjMatrix[row][col])
                    }
                }
            }
        }
    }

    @Test
    fun dijkstraHighlightsAllRelaxationsInEachRecordedStep() {
        val steps = DijkstraTrace.stepsForDijkstra()
        val scenes = GraphSceneBuilder.buildDijkstraScenes(steps)
        val expected = listOf(
            setOf("edge:A->B", "edge:A->C"),
            setOf("edge:C->B", "edge:C->D"),
            setOf("edge:B->D")
        )
        val relaxing = steps.indices.filter { steps[it].event == DijkstraStepEvent.RELAX_EDGE }
        assertEquals(expected.size, relaxing.size)
        relaxing.forEachIndexed { position, index ->
            val highlighted = scenes[index].subScenes.first().connections.filter {
                it.visualState == ConnectionVisualState.RELAXING
            }
            assertEquals(expected[position], highlighted.map { it.connectionKey }.toSet())
            assertTrue(highlighted.all { it.directed })
            val representative = requireNotNull(steps[index].relaxedEdge)
            assertTrue("edge:${representative.from}->${representative.to}" in highlighted.map { it.connectionKey })
        }
    }
    @Test
    fun dijkstraStatusMatchesGroupedAndSingleRelaxations() {
        val steps = DijkstraTrace.stepsForDijkstra()
        val scenes = GraphSceneBuilder.buildDijkstraScenes(steps)
        assertEquals("RELAXING 2 EDGES FROM A", dijkstraRelaxationStatus(steps[1], scenes[1]))
        assertEquals("RELAXING 2 EDGES FROM C", dijkstraRelaxationStatus(steps[2], scenes[2]))
        assertEquals("RELAXING EDGE B → D (w=1)", dijkstraRelaxationStatus(steps[3], scenes[3]))
    }

    @Test
    fun isolatedRelaxationStillUsesItsExplicitEdge() {
        val step = DijkstraTrace.stepsForDijkstra().first { it.relaxedEdge != null }
        val edge = requireNotNull(step.relaxedEdge)
        val scene = GraphSceneBuilder.buildDijkstraScenes(listOf(step)).single()
        val relaxing = scene.subScenes.first().connections.filter { it.visualState == ConnectionVisualState.RELAXING }
        assertEquals(listOf("edge:${edge.from}->${edge.to}"), relaxing.map { it.connectionKey })
    }

}
