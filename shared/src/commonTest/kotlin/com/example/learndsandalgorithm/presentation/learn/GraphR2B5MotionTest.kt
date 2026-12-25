package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GraphR2B5MotionTest {
    private fun edges(scene: VisualizationScene) = scene.subScenes.single().connections
    private fun highlighted(scene: VisualizationScene) = edges(scene).filter { it.visualState == ConnectionVisualState.HIGHLIGHTED }.map { it.connectionKey }.toSet()
    private fun path(scene: VisualizationScene) = edges(scene).filter { it.visualState == ConnectionVisualState.PATH }.map { it.connectionKey }.toSet()
    private fun labels(motions: List<GraphR2B5EdgeMotion>) = motions.map { it.from + it.to }

    @Test
    fun bfsUsesOnlyNewDiscoveriesAndKeepsTenSteps() {
        val steps = GraphBfsTrace.stepsForBfs()
        val scenes = GraphSceneBuilder.buildBfsScenes(steps)
        assertEquals(10, steps.size)
        val expected = mapOf(2 to listOf("AB", "AC"), 4 to listOf("BD"), 7 to listOf("DE"))
        steps.forEachIndexed { i, step ->
            val motions = graphR2B5BfsMotion(steps.getOrNull(i - 1), step)
            assertEquals(expected[i].orEmpty(), labels(motions))
            assertEquals(motions.flatMap { m -> edges(scenes[i]).filter { m.matches(it) }.map { it.connectionKey } }.toSet(), highlighted(scenes[i]))
        }
        assertEquals(listOf("A", "B", "C", "D", "E"), steps.last().visited)
    }

    @Test
    fun dfsPushesAndPopsExactlyOneCallAndReturnsAlongRealEdges() {
        val steps = GraphDfsTrace.stepsForDfs()
        val scenes = GraphSceneBuilder.buildDfsScenes(steps)
        assertEquals(12, steps.size)
        val traversed = mutableListOf<String>()
        val returned = mutableListOf<String>()
        steps.zipWithNext().forEachIndexed { index, (old, step) ->
            val motion = graphR2B5DfsMotion(old, step)
            when (step.event) {
                DfsStepEvent.EXPLORE_VERTEX -> assertEquals(old.callStack + step.currentVertex!!, step.callStack)
                DfsStepEvent.BACKTRACK, DfsStepEvent.RETURN_ROOT -> assertEquals(old.callStack.dropLast(1), step.callStack)
                else -> assertEquals(old.callStack, step.callStack)
            }
            motion.forEach { m ->
                assertTrue(m.to in GraphDfsTrace.graph.getValue(m.from))
                assertEquals(1, edges(scenes[index + 1]).count { m.matches(it) })
                if (m.role == GraphR2B5EdgeRole.RETURN) returned.add(m.from + m.to) else traversed.add(m.from + m.to)
            }
        }
        assertEquals(listOf("AB", "BD", "DC", "DE"), traversed)
        assertEquals(listOf("CD", "ED", "DB", "BA"), returned)
        assertEquals(DfsStepEvent.RETURN_ROOT, steps[steps.lastIndex - 1].event)
        assertTrue(steps.last().callStack.isEmpty())
        assertEquals(listOf("A", "B", "D", "C", "E"), steps.last().visited)
    }

    @Test
    fun componentsDiscoverSingleVerticesWithIndependentSnapshots() {
        val steps = GraphComponentsCycleTrace.stepsForTopic(ComponentCycleTopic.CONNECTED_COMPONENTS)
        assertEquals(9, steps.size)
        assertEquals(listOf("AB", "BC", "DE"), steps.flatMap { labels(graphR2B5ComponentMotion(it)) })
        steps.zipWithNext().forEach { (old, new) ->
            assertTrue(new.visited.size - old.visited.size in 0..1)
            assertEquals(new.visited.toSet(), new.components.flatten().toSet())
            assertEquals(new.visited.size, new.components.flatten().size)
        }
        assertEquals(listOf(listOf("A")), steps[1].components)
        assertEquals(listOf(listOf("A", "B")), steps[2].components)
        assertEquals(listOf(listOf("A", "B", "C"), listOf("D", "E"), listOf("F")), steps.last().components)
        assertTrue(steps.last().isTerminal)
    }

    @Test
    fun parentEdgeIsNotCycleAndDirectedBackEdgeTargetsActiveAncestor() {
        val undirected = GraphComponentsCycleTrace.stepsForTopic(ComponentCycleTopic.UNDIRECTED_CYCLE)
        val skip = undirected.single { it.skippedParentEdge != null }
        assertFalse(skip.cycleDetected)
        assertNull(skip.cycleEdges)
        assertEquals(GraphR2B5EdgeMotion("C", "B", GraphR2B5EdgeRole.SKIP_PARENT), graphR2B5ComponentMotion(skip).single())
        assertEquals(GraphR2B5EdgeMotion("C", "A", GraphR2B5EdgeRole.CYCLE), graphR2B5ComponentMotion(undirected.last()).single())
        val directed = GraphComponentsCycleTrace.stepsForTopic(ComponentCycleTopic.DIRECTED_CYCLE)
        assertTrue(directed.none { it.skippedParentEdge != null })
        assertEquals(1, directed.last().activeStates["A"])
        assertEquals(listOf("AB", "BC", "CA"), directed.flatMap { labels(graphR2B5ComponentMotion(it)) })
        val terminalEdge = edges(GraphSceneBuilder.buildComponentsCycleScenes(directed).last()).single { it.connectionKey == "edge:C->A" }
        assertTrue(graphR2B5ComponentMotion(directed.last()).single().matches(terminalEdge))
        assertFalse(GraphR2B5EdgeMotion("A", "C", GraphR2B5EdgeRole.CYCLE).matches(terminalEdge))
    }

    @Test
    fun shortestPathAddsExactlyOnePredecessorEdgeAtATimeWithoutChangingDistances() {
        val steps = GraphUnweightedShortestPathTrace.stepsForShortestPath()
        val scenes = GraphSceneBuilder.buildShortestPathScenes(steps)
        assertEquals(11, steps.size)
        val reconstruct = steps.filter { it.event == ShortestPathEvent.RECONSTRUCT_PATH }
        assertEquals(listOf(listOf("E"), listOf("E", "D"), listOf("E", "D", "B"), listOf("E", "D", "B", "A")), reconstruct.map { it.reconstructionBackwards })
        assertTrue(reconstruct.all { it.reconstructedPath == null && it.distances == steps.last().distances && it.predecessors == steps.last().predecessors && it.queue.isEmpty() })
        val motion = steps.zipWithNext().flatMap { (a,b) -> graphR2B5ShortestMotion(a,b) }
        assertEquals(listOf("AB", "AC", "BD", "DE"), labels(motion.filter { it.role == GraphR2B5EdgeRole.TRAVERSE }))
        assertEquals(listOf("ED", "DB", "BA"), labels(motion.filter { it.role == GraphR2B5EdgeRole.RECONSTRUCT }))
        assertEquals(listOf(0, 1, 2, 3), reconstruct.map { path(scenes[steps.indexOf(it)]).size })
        assertEquals(setOf("edge:A<->B", "edge:B<->D", "edge:D<->E"), path(scenes.last()))
        assertEquals(listOf("A", "B", "D", "E"), steps.last().reconstructedPath)
    }

    @Test
    fun alternateShortestPathHandlesUnreachableAndSourceEqualsTarget() {
        val graph = mapOf("A" to listOf("B"), "B" to listOf("A"), "C" to emptyList())
        val reachable = GraphUnweightedShortestPathTrace.stepsForShortestPath("B", "A", graph)
        assertEquals(listOf(listOf("A"), listOf("A", "B")), reachable.mapNotNull { it.reconstructionBackwards })
        assertEquals(listOf("B", "A"), reachable.last().reconstructedPath)
        val self = GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "A", graph)
        assertEquals(listOf(listOf("A")), self.mapNotNull { it.reconstructionBackwards })
        assertEquals(listOf("A"), self.last().reconstructedPath)
        val unreachable = GraphUnweightedShortestPathTrace.stepsForShortestPath("A", "C", graph)
        assertTrue(unreachable.none { it.event == ShortestPathEvent.RECONSTRUCT_PATH })
        assertNull(unreachable.last().reconstructedPath)
    }

    @Test
    fun motionsMatchActualLayoutEdgesInBothDirectionsAndAvoidUnrelatedNodes() {
        fun <T> verify(steps: List<T>, scenes: List<VisualizationScene>, motion: (T?, T) -> List<GraphR2B5EdgeMotion>) {
            for ((width,height) in listOf(220f to 180f, 280f to 220f, 500f to 300f)) {
                var previousLayout: GraphLayoutResult? = null
                steps.forEachIndexed { i, step ->
                    val graph = GraphSceneAdapter.adapt(scenes[i].subScenes.single())
                    val layout = GraphSceneLayout.calculateLayout(graph.vertices, graph.edges, width, height)
                    previousLayout?.let { assertEquals(it.vertexBounds, layout.vertexBounds) }
                    previousLayout = layout
                    motion(steps.getOrNull(i - 1), step).forEach { m ->
                        val connection = graph.edgeConnectionMap.values.single { m.matches(it) }
                        val travel = m.travelSegment(connection, layout.edgeLines.getValue(connection.connectionKey))!!
                        val from = layout.vertexBounds.getValue(m.from)
                        val to = layout.vertexBounds.getValue(m.to)
                        assertEquals(from.width / 2f, hypot(travel.start.x - from.center.x, travel.start.y - from.center.y), 0.01f)
                        assertEquals(to.width / 2f, hypot(travel.end.x - to.center.x, travel.end.y - to.center.y), 0.01f)
                        for (k in 0..100) {
                            val x = travel.start.x + (travel.end.x - travel.start.x) * k / 100f
                            val y = travel.start.y + (travel.end.y - travel.start.y) * k / 100f
                            layout.vertexBounds.filterKeys { it != m.from && it != m.to }.values.forEach { other ->
                                assertTrue(hypot(x - other.center.x, y - other.center.y) >= other.width / 2f + 4f - 0.01f)
                            }
                        }
                    }
                }
            }
        }
        val bfs = GraphBfsTrace.stepsForBfs()
        verify(bfs, GraphSceneBuilder.buildBfsScenes(bfs), ::graphR2B5BfsMotion)
        val dfs = GraphDfsTrace.stepsForDfs()
        verify(dfs, GraphSceneBuilder.buildDfsScenes(dfs), ::graphR2B5DfsMotion)
        ComponentCycleTopic.entries.forEach { topic ->
            val steps = GraphComponentsCycleTrace.stepsForTopic(topic)
            verify(steps, GraphSceneBuilder.buildComponentsCycleScenes(steps)) { _, current -> graphR2B5ComponentMotion(current) }
        }
        val shortest = GraphUnweightedShortestPathTrace.stepsForShortestPath()
        verify(shortest, GraphSceneBuilder.buildShortestPathScenes(shortest), ::graphR2B5ShortestMotion)
    }

    @Test
    fun motionOnlyStartsOnForwardAdjacentStepsAndFitsPlaybackInterval() {
        assertFalse(graphR2B5ShouldAnimate(null, 0))
        assertFalse(graphR2B5ShouldAnimate(3, 0))
        assertFalse(graphR2B5ShouldAnimate(3, 2))
        assertFalse(graphR2B5ShouldAnimate(3, 3))
        assertFalse(graphR2B5ShouldAnimate(3, 5))
        assertTrue(graphR2B5ShouldAnimate(3, 4))
        listOf(0.5f, 1f, 1.5f, 2f).forEach { speed ->
            assertTrue(graphR2B5MotionDuration(speed) < (1000f / speed).toInt())
        }
    }
}
