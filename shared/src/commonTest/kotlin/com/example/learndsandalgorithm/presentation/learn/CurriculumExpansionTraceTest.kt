package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CurriculumExpansionTraceTest {
    @Test fun avlMotionLanesKeepIdentityOrderAndEdgesMeetCircleBoundaries() {
        for ((width, height) in listOf(50f to 60f, 100f to 120f, 200f to 220f)) {
            val geometry = avlSceneGeometry(width, height)
            val lanes = avlMotionLanes(listOf(30, 10, 20), geometry)
            assertTrue(lanes.getValue(20) - lanes.getValue(10) >= width)
            assertTrue(lanes.getValue(30) - lanes.getValue(20) >= width)
            assertTrue(lanes.values.all { it - width / 2 >= 0f && it + width / 2 <= geometry.width })
            val a = avlMotionCircleBounds(lanes.getValue(10), 80f, height, width)
            val b = avlMotionCircleBounds(lanes.getValue(20), 180f, height, width)
            val line = TreeSceneLayout.calculateBoundaryConnectionLine(a, b)
            fun distance(x: Float, y: Float, cx: Float, cy: Float): Float = kotlin.math.sqrt((x-cx)*(x-cx)+(y-cy)*(y-cy))
            assertEquals(width / 2f, distance(line.start.x, line.start.y, a.center.x, a.center.y), 0.001f)
            assertEquals(width / 2f, distance(line.end.x, line.end.y, b.center.x, b.center.y), 0.001f)
        }
    }
    @Test fun curriculumSceneViewportFitsAndSupportsZoomPanAndReset() {
        for (viewport in listOf(IntSize(320, 240), IntSize(240, 320))) {
            val state = VisualizerCanvasState()
            state.updateViewportSize(viewport)
            state.updateContentSize(IntSize(300, 260))
            val fit = state.scale
            assertTrue(300 * fit <= viewport.width + 0.01f)
            assertTrue(260 * fit <= viewport.height + 0.01f)
            state.onTransform(2f, Offset.Zero, Offset(viewport.width / 2f, viewport.height / 2f))
            assertTrue(state.scale > fit)
            val before = state.translationX to state.translationY
            state.onTransform(1f, Offset(15f, 15f), Offset(viewport.width / 2f, viewport.height / 2f))
            assertTrue(before != (state.translationX to state.translationY))
            state.reset()
            assertEquals(fit, state.scale)
            assertEquals(0f, state.translationX)
            assertEquals(0f, state.translationY)
            assertTrue(!state.hasUserInteracted)
        }
    }
    @Test fun curriculumPlaybackStopsAtBoundsAndResetRestoresFirstFrame() {
        val frames = AvlTeachingTrace.scenario(listOf(30, 10, 20))
        val playback = VisualizerPlaybackState(initialStep = 0, stepCount = frames.size)
        playback.previous()
        assertEquals(0, playback.safeStepIndex)
        repeat(frames.size + 2) { playback.next() }
        assertEquals(frames.lastIndex, playback.safeStepIndex)
        assertTrue(playback.isCompleted)
        playback.previous()
        assertEquals(frames.lastIndex - 1, playback.safeStepIndex)
        playback.reset()
        assertEquals(0, playback.safeStepIndex)
        assertTrue(!playback.isPlaying)
    }
    @Test fun avlTeachingFramesRetainKeysAcrossEveryRotation() {
        for (keys in listOf(listOf(30, 20, 10), listOf(10, 20, 30), listOf(30, 10, 20), listOf(10, 30, 20))) {
            val frames = AvlTeachingTrace.scenario(keys)
            assertTrue(!avlIsRotationTransition(frames, 0, 1))
            assertTrue(avlIsRotationTransition(frames, 2, 3))
            assertTrue(avlIsRotationTransition(frames, 3, 2))
            assertTrue(!avlIsRotationTransition(frames, 0, frames.lastIndex))
            fun ordered(n: AvlLessonNode?): List<Int> = if (n == null) emptyList() else ordered(n.left) + n.key + ordered(n.right)
            frames.drop(2).forEach { assertEquals(listOf(10, 20, 30), ordered(it.root)) }
            frames.drop(2).zipWithNext().forEach { (before, after) ->
                for (p in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                    val points = avlInterpolatedPositions(before.root, after.root, p)
                    assertEquals(setOf(10, 20, 30), points.keys)
                    assertTrue(points.getValue(10).first < points.getValue(20).first)
                    assertTrue(points.getValue(20).first < points.getValue(30).first)
                    assertTrue(points.values.all { (x, y) -> x.value in 0f..300f && y.value in 0f..260f })
                }
            }
            frames.forEach { frame ->
                val nodes = avlPositions(frame.root)
                assertEquals(nodes.size, nodes.map { it.node.key }.toSet().size)
                assertTrue(nodes.all { it.x.value in 0f..300f && it.y.value in 0f..260f })
                assertTrue(nodes.all { it.parent == null || nodes.any { parent -> parent.node.key == it.parent } })
            }
            assertEquals(20, frames.last().root.key)
            assertEquals(2, frames.last().root.height)
        }
    }

    @Test fun avlRotationEdgesStayAttachedAndChangeContinuously() {
        for (keys in listOf(listOf(30, 20, 10), listOf(10, 20, 30), listOf(30, 10, 20), listOf(10, 30, 20))) {
            val frames = AvlTeachingTrace.scenario(keys)
            frames.drop(2).zipWithNext().forEach { (before, after) ->
                val oldEdges = avlTransitionEdges(before.root, before.root, 1f).associateBy { it.parent to it.child }
                val newEdges = avlTransitionEdges(after.root, after.root, 1f).associateBy { it.parent to it.child }
                assertEquals(oldEdges.keys, avlTransitionEdges(before.root, after.root, 0f).map { it.parent to it.child }.toSet())
                assertEquals(newEdges.keys, avlTransitionEdges(before.root, after.root, 1f).map { it.parent to it.child }.toSet())
                val midway = avlTransitionEdges(before.root, after.root, 0.5f)
                val positions = avlInterpolatedPositions(before.root, after.root, 0.5f)
                assertTrue(midway.all { it.parent in positions && it.child in positions })
                assertEquals(oldEdges.keys + newEdges.keys, midway.map { it.parent to it.child }.toSet())
                midway.forEach { edge ->
                    val pair = edge.parent to edge.child
                    assertEquals(if (pair in oldEdges && pair in newEdges) 1f else 0.5f, edge.opacity, 0.0001f)
                }
            }
        }
    }

    @Test fun avlSceneExpandsForMeasuredNodesWithoutOverlapOrClipping() {
        for ((width, height) in listOf(50f to 40f, 100f to 90f, 200f to 180f)) {
            val geometry = avlSceneGeometry(width, height)
            for (keys in listOf(listOf(30, 20, 10), listOf(10, 20, 30), listOf(30, 10, 20), listOf(10, 30, 20))) {
                for (frame in AvlTeachingTrace.scenario(keys)) {
                    val nodes = avlPositions(frame.root, geometry)
                    nodes.forEach { node ->
                        assertTrue(node.x.value - width / 2 >= 0f && node.x.value + width / 2 <= geometry.width)
                        assertTrue(node.y.value - height / 2 >= 0f && node.y.value + height / 2 <= geometry.height)
                    }
                    nodes.forEachIndexed { index, a -> nodes.drop(index + 1).forEach { b ->
                        assertTrue(kotlin.math.abs(a.x.value - b.x.value) >= width ||
                            kotlin.math.abs(a.y.value - b.y.value) >= height)
                    } }
                }
                val frames = AvlTeachingTrace.scenario(keys)
                frames.drop(2).zipWithNext().forEach { (first, second) ->
                    for ((from, to) in listOf(first.root to second.root, second.root to first.root)) {
                        for (sample in 0..60) {
                            val positions = avlInterpolatedPositions(from, to, sample / 60f, geometry).values.toList()
                            positions.forEach { (x, y) ->
                                assertTrue(x.value - width / 2 >= -0.01f && x.value + width / 2 <= geometry.width + 0.01f)
                                assertTrue(y.value - height / 2 >= -0.01f && y.value + height / 2 <= geometry.height + 0.01f)
                            }
                            positions.forEachIndexed { index, a -> positions.drop(index + 1).forEach { b ->
                                assertTrue(kotlin.math.abs(a.first.value - b.first.value) + 0.01f >= width ||
                                    kotlin.math.abs(a.second.value - b.second.value) + 0.01f >= height,
                                    "overlap for $keys at $sample/60 and node ${width}x$height")
                            } }
                        }
                    }
                }
            }
        }
    }
    @Test fun avlRotatesAllFourCasesAndPreservesOrderedKeys() {
        val cases = listOf(
            listOf(30, 20, 10) to listOf("right"),
            listOf(10, 20, 30) to listOf("left"),
            listOf(30, 10, 20) to listOf("left", "right"),
            listOf(10, 30, 20) to listOf("right", "left")
        )
        fun ordered(node: AvlLessonNode?): List<Int> = if (node == null) emptyList() else ordered(node.left) + node.key + ordered(node.right)
        for ((keys, expected) in cases) {
            var root: AvlLessonNode? = null
            var last: AvlInsertion? = null
            for (key in keys) { last = AvlCurriculumTrace.insert(root, key); root = last.root }
            assertEquals(expected, requireNotNull(last).rotations.map { it.direction })
            assertEquals(listOf(10, 20, 30), ordered(root))
            assertEquals(20, requireNotNull(root).key)
            assertEquals(2, root.height)
            assertEquals(0, root.balance)
        }
    }
    @Test fun growthValuesAndLimits() {
        assertEquals(listOf(1.0, 0.0, 1.0, 0.0, 1.0, 2.0), GrowthComparisonTrace.values(1))
        assertEquals(listOf(1.0, 2.0, 4.0, 8.0, 16.0, 16.0), GrowthComparisonTrace.values(4))
        assertFailsWith<IllegalArgumentException> { GrowthComparisonTrace.values(0) }
        assertFailsWith<IllegalArgumentException> { GrowthComparisonTrace.values(31) }
    }

    @Test fun boundariesHandleDuplicatesMissesAndEmptyInput() {
        val values = listOf(1, 2, 4, 4, 4, 7, 9)
        assertEquals(BoundaryResult(2, 5, 2, 4), BoundarySearchTrace.result(values, 4))
        assertEquals(BoundaryResult(5, 5, null, null), BoundarySearchTrace.result(values, 6))
        assertEquals(BoundaryResult(0, 0, null, null), BoundarySearchTrace.result(emptyList(), 4))
        assertEquals(2, BoundarySearchTrace.generate(values, 4, false).last().result)
        assertEquals(5, BoundarySearchTrace.generate(values, 4, true).last().result)
        assertEquals(5, BoundarySearchTrace.generate(values, 6, false).last().result)
        assertEquals(0, BoundarySearchTrace.generate(emptyList(), 4, false).last().result)
        assertEquals(1, BoundarySearchTrace.generate(listOf(4), 4, true).last().result)
        assertEquals(0, BoundarySearchTrace.generate(listOf(4), 4, false).last().result)
        assertEquals(1, BoundarySearchTrace.generate(listOf(4), 8, false).last().result)
        assertEquals(0, BoundarySearchTrace.generate(listOf(4), 1, true).last().result)
        assertTrue(BoundarySearchTrace.generate(values, 4, false).all { it.low in 0..values.size && it.high in it.low..values.size })
        assertFailsWith<IllegalArgumentException> { BoundarySearchTrace.generate(listOf(2, 1), 1, false) }
    }

    @Test fun boundarySceneKeepsSearchCellsStableAndIncludesEndInsertionPosition() {
        val values = listOf(1, 2, 4, 4, 4, 7, 9)
        val steps = BoundarySearchTrace.generate(values, 4, true)
        val scenes = boundarySearchScenes(values, 4, steps)
        val ids = scenes.first().scene.subScenes.single().entities.map { it.elementId }
        assertTrue(scenes.all { it.scene.subScenes.single().entities.map { entity -> entity.elementId } == ids })
        val layout = SearchSortSceneLayout.calculate(scenes)
        assertEquals(values.size, layout.cellBounds.size)
        layout.cellBounds.values.sortedBy { it.left }.zipWithNext().forEach { (a, b) -> assertTrue(a.right <= b.left) }
        assertTrue(layout.cellBounds.values.all { it.left >= 0f && it.top >= 0f &&
            it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
        assertEquals(0f, boundaryPointerCoordinate(0, values.size))
        assertTrue(boundaryPointerCoordinate(values.size, values.size) > boundaryPointerCoordinate(values.size - 1, values.size))
        assertEquals(0f, boundaryPointerCoordinate(0, 0))
        val emptySteps = BoundarySearchTrace.generate(emptyList(), 4, false)
        val emptyScene = boundarySearchScenes(emptyList(), 4, emptySteps)
        assertTrue(SearchSortSceneLayout.calculate(emptyScene).cellBounds.isEmpty())
        assertEquals(0, emptySteps.single().result)
        assertFailsWith<IllegalArgumentException> { boundaryPointerCoordinate(values.size + 1, values.size) }
        assertEquals(5, steps.last().result)
    }

    @Test fun primSelectsCutEdgesAndStopsAtDisconnectedComponent() {
        val edges = listOf(PrimEdge("A", "B", 2), PrimEdge("A", "D", 3), PrimEdge("B", "C", 1), PrimEdge("C", "D", 4), PrimEdge("A", "C", 5))
        val trace = PrimCurriculumTrace.generate(setOf("A", "B", "C", "D", "E"), edges, "A")
        assertEquals(listOf(edges[0], edges[2], edges[1]), trace.last().selected)
        assertEquals(6L, trace.last().total)
        assertEquals(setOf("A", "B", "C", "D"), trace.last().visited)
        assertTrue(trace.last().candidates.isEmpty())
        assertEquals(3, trace.last().selected.size)
        trace.zipWithNext().forEach { (before, after) ->
            assertEquals(before.visited.size + 1, after.visited.size)
            assertEquals(before.selected.size + 1, after.selected.size)
            assertTrue(after.selected.last() in before.candidates)
        }
    }

    @Test fun primBreaksWeightTiesByCanonicalEndpoints() {
        val ab = PrimEdge("B", "A", 1)
        val ac = PrimEdge("A", "C", 1)
        assertEquals(ab, PrimCurriculumTrace.generate(setOf("A", "B", "C"), listOf(ac, ab), "A")[1].selected.single())
        assertEquals(0L, PrimCurriculumTrace.generate(setOf("A"), emptyList(), "A").single().total)
        assertFailsWith<IllegalArgumentException> { PrimCurriculumTrace.generate(setOf("A"), listOf(PrimEdge("A", "B", 1)), "A") }
    }

    @Test fun primGraphScenesKeepTopologyAndAnimateOnlyAcceptedCutEdges() {
        val vertices = setOf("A", "B", "C", "D", "E")
        val edges = listOf(PrimEdge("A", "B", 2), PrimEdge("A", "D", 3), PrimEdge("B", "C", 1), PrimEdge("C", "D", 4), PrimEdge("A", "C", 5))
        val steps = PrimCurriculumTrace.generate(vertices, edges, "A")
        val scenes = primCurriculumScenes(vertices, edges, steps)
        assertTrue(graphSequenceHasStableGeometry(scenes))
        for ((width, height) in listOf(220f to 180f, 280f to 220f)) {
            val layouts = scenes.map { scene ->
                val graph = GraphSceneAdapter.adapt(scene.subScenes.single())
                GraphSceneLayout.calculateLayout(graph.vertices, graph.edges, width, height)
            }
            layouts.forEach { layout ->
                assertEquals(layouts.first().vertexBounds, layout.vertexBounds)
                val boxes = layout.vertexBounds.values.toList()
                boxes.forEachIndexed { index, a ->
                    assertTrue(a.left >= 0f && a.top >= 0f && a.right <= layout.requiredWidth && a.bottom <= layout.requiredHeight)
                    boxes.drop(index + 1).forEach { b ->
                        assertTrue(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top)
                    }
                }
            }
        }
        assertEquals(vertices, GraphSceneAdapter.adapt(scenes.last().subScenes.single()).vertices.map { it.key }.toSet())
        assertEquals(emptyList(), primAcceptedMotion(null, steps.first()))
        steps.zipWithNext().forEachIndexed { index, (previous, current) ->
            val motion = primAcceptedMotion(previous, current).single()
            val accepted = current.selected.last()
            assertTrue(motion.from in previous.visited && motion.to !in previous.visited)
            assertTrue(motion.matches(scenes[index + 1].subScenes.single().connections.single { it.fromVisualKey == "graph:vertex:${accepted.a}" && it.toVisualKey == "graph:vertex:${accepted.b}" }))
        }
        assertTrue(scenes.last().subScenes.single().connections.count { it.visualState == ConnectionVisualState.PATH } == 3)
    }

    @Test fun primGeometryContainsMeasuredVerticesAndWeightLabels() {
        val edges = listOf("A" to "B", "A" to "D", "B" to "C", "C" to "D", "A" to "C")
        for ((nodeW, nodeH, weightW, weightH) in listOf(
            listOf(30f, 30f, 12f, 20f), listOf(90f, 100f, 50f, 60f), listOf(180f, 200f, 90f, 100f))) {
            val geometry = primSceneGeometry(nodeW, nodeH, weightW, weightH)
            geometry.positions.values.forEach { (x, y) ->
                assertTrue(x - nodeW / 2 >= 0f && x + nodeW / 2 <= geometry.width)
                assertTrue(y - nodeH / 2 >= 0f && y + nodeH / 2 <= geometry.height)
            }
            val labels = edges.map { (a, b) ->
                val (ax, ay) = geometry.positions.getValue(a)
                val (bx, by) = geometry.positions.getValue(b)
                (ax + bx) / 2f to (ay + by) / 2f
            }
            labels.forEachIndexed { index, a -> labels.drop(index + 1).forEach { b ->
                assertTrue(kotlin.math.abs(a.first - b.first) >= weightW || kotlin.math.abs(a.second - b.second) >= weightH)
            } }
            labels.forEach { (x, y) -> geometry.positions.values.forEach { (vx, vy) ->
                assertTrue(kotlin.math.abs(x - vx) >= (nodeW + weightW) / 2f ||
                    kotlin.math.abs(y - vy) >= (nodeH + weightH) / 2f)
            } }
        }
    }
}
