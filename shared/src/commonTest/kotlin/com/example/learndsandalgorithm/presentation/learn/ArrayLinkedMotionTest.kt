package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ArrayLinkedMotionTest {
    @Test fun groupedCopyKeepsOldStorageAndCopiesEveryOccurrenceToTheSameIndex() {
        for (input in listOf(listOf("10", "20", "30", "40"), listOf("50", "50", "60"), emptyList())) {
            val frames = ArraySceneBuilder.buildResizeFrames(ArrayTrace.resizeSteps(input))
            val layout = ArraySceneLayout.calculate(frames)
            val copy = assertNotNull(arrayGroupedCopy(frames[2], frames[3], layout))
            assertEquals(frames[2], copy.sourceFrame)
            assertEquals(input.size + 1, copy.sources.size)
            assertEquals(copy.sources.map { it.entity.elementId }.toSet().size, copy.sources.size)
            assertEquals(copy.sources.map { it.bounds }, copy.valuesAt(0f).map { it.bounds })
            assertEquals(copy.destinations, copy.valuesAt(1f))
            for (p in 0..20) {
                copy.valuesAt(p / 20f).forEachIndexed { index, value ->
                    val start = copy.sources[index]; val end = copy.destinations[index]
                    assertEquals(start.entity.elementId, value.entity.elementId)
                    assertEquals(start.entity.dataValue, value.entity.dataValue)
                    assertEquals(start.bounds.left, value.bounds.left)
                    assertTrue(value.bounds.top in start.bounds.top..end.bounds.top)
                    assertTrue(value.bounds.bottom <= layout.requiredSceneHeight)
                }
                assertEquals(arrayValueTargets(frames[2], layout), copy.sources)
            }
            assertNull(arrayGroupedCopy(frames[3], frames[2], layout))
            assertNull(arrayGroupedCopy(frames[1], frames[3], layout))
            assertNull(arrayGroupedCopy(frames[3], frames[4], layout))
        }
    }

    @Test fun traversalCursorFollowsAdjacentIndicesWithoutMovingValues() {
        val frames = ArraySceneBuilder.buildTraversalFrames(ArrayTrace.traversalSteps())
        val layout = ArraySceneLayout.calculate(frames)
        val positions = arrayValueTargets(frames[0], layout).map { it.bounds }
        frames.forEach { assertEquals(positions, arrayValueTargets(it, layout).map { value -> value.bounds }) }
        for (i in 2 until frames.lastIndex) {
            val route = arrayTraversalCursor(frames[i - 1], frames[i], layout)
            assertEquals(2, route.size)
            assertTrue(route.first().x < route.last().x)
            assertEquals(route.first().y, route.last().y)
            assertTrue(route.first().y >= 3f)
        }
        assertTrue(arrayTraversalCursor(frames[2], frames[1], layout).isEmpty())
        assertTrue(arrayTraversalCursor(frames[1], frames[3], layout).isEmpty())
        assertTrue(arrayTraversalCursor(frames[frames.lastIndex - 1], frames.last(), layout).isEmpty())
    }

    private fun assertRoutedMotion(scenes: List<VisualizationScene>, variant: Boolean,
        routes: (VisualizationScene) -> Map<String, List<Point2D>>) {
        scenes.zipWithNext().forEach { (before, after) ->
            val keys = linkedReferenceMotionKeys(before, after, variant)
            val rewires = linkedRewireKeys(before, after, variant)
            assertTrue(rewires.all { it in keys })
            assertTrue(linkedReferenceMotionKeys(after, before, variant).isEmpty())
            keys.forEach { key ->
                val link = after.subScenes.flatMap { it.connections }.single { it.connectionKey == key }
                assertEquals(ConnectionVisualState.HIGHLIGHTED, link.visualState)
                assertTrue(!link.toVisualKey.contains(":null:"))
                val path = assertNotNull(routes(after)[key], "Missing actual route $key")
                assertEquals(path.first(), b2PointAlongRoute(path, 0f))
                assertEquals(path.last(), b2PointAlongRoute(path, 1f))
                assertEquals(path, b2RoutePrefix(path, 1f))
                for (p in 0..20) {
                    val point = assertNotNull(b2PointAlongRoute(path, p / 20f))
                    assertTrue(path.zipWithNext().any { (a, b) ->
                        val cross = (point.x - a.x) * (b.y - a.y) - (point.y - a.y) * (b.x - a.x)
                        abs(cross) < .02f && point.x >= minOf(a.x,b.x)-.001f && point.x <= maxOf(a.x,b.x)+.001f &&
                            point.y >= minOf(a.y,b.y)-.001f && point.y <= maxOf(a.y,b.y)+.001f
                    }, "Motion left route $key at $p: $point")
                }
            }
        }
    }

    @Test fun allDoublyAndCircularScenariosUseOnlyRealPointerRoutes() {
        DoublyLinkedListTrace.scenarios.forEach { scenario ->
            val steps = DoublyLinkedListTrace.steps(scenario)
            val scenes = DoublyLinkedListSceneBuilder.build(steps)
            val slots = DoublyLinkedListSceneLayout.slots(steps)
            assertRoutedMotion(scenes, true) { DoublyLinkedListSceneLayout.calculate(it, slots).routes }
            scenes.zip(steps).forEach { (scene, step) ->
                val previous = scenes.getOrNull(scene.stepIndex - 1)
                val keys = linkedReferenceMotionKeys(previous, scene, true)
                val expected = step.pointer?.takeIf { it.target != null }?.let { setOf("pointer:${it.source}:${it.role}") }.orEmpty()
                assertEquals(expected, keys)
            }
        }
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            val scenes = CircularLinkedListSceneBuilder.build(steps)
            val slots = CircularLinkedListSceneLayout.slots(scenario, steps)
            assertRoutedMotion(scenes, true) { CircularLinkedListSceneLayout.calculate(it, slots).routes }
            scenes.zip(steps).forEach { (scene, step) ->
                val keys = linkedReferenceMotionKeys(scenes.getOrNull(scene.stepIndex - 1), scene, true)
                val expected = step.pointer?.takeIf { it.target != null }?.let { setOf("pointer:${it.source}:${it.role}") }.orEmpty()
                assertEquals(expected, keys)
            }
        }
    }

    @Test fun singlyLinkedListsRetainActualTopologyAndAnimateOnlyNewHighlights() {
        val sequences = listOf(LinkedListSceneBuilder.buildIntroductionScenes(listOf("12", "7", "19"))) +
            listOf("TRAVERSE", "ACCESS", "FOUND", "MISSING").map { LinkedListSceneBuilder.buildTraversalScenes(LinkedListTrace.traversalSteps(it), LinkedListTrace.initialTraversalNodeValues) } +
            listOf("HEAD", "TAIL", "MIDDLE").map { LinkedListSceneBuilder.buildInsertionScenes(LinkedListTrace.insertionSteps(it)) } +
            listOf("HEAD", "TAIL", "MIDDLE").map { LinkedListSceneBuilder.buildRemovalScenes(LinkedListTrace.removalSteps(it)) }
        sequences.forEach { scenes ->
            val reserved = LinkedListSceneLayout.reservedSlots(scenes)
            assertRoutedMotion(scenes, false) { LinkedListSceneLayout.calculateLayout(it.subScenes.single(), reservedSlots = reserved).connectionRoutes }
        }
    }

    @Test fun matrixAddressMotionKeepsBothRepresentationsOfTheSameCellSynchronized() {
        for (scenario in MatrixScenario.entries) {
            val steps = MultidimensionalArrayTrace.steps(scenario)
            for (metrics in listOf(Triple(24f,18f,100f),Triple(48f,32f,200f))) {
                val layout = MultidimensionalArraySceneLayout.calculate(metrics.first, metrics.second, contextWidth = metrics.third)
                steps.zipWithNext().forEach { (before, after) ->
                    val motion = matrixAddressMotion(before, after, layout)
                    if (after.active == null) assertNull(motion) else {
                        val m = assertNotNull(motion)
                        assertEquals(after.active, m.cell)
                        assertEquals(after.offset(m.cell), m.offset)
                        assertEquals(scenario == MatrixScenario.UPDATE && after.completed, m.write)
                        assertEquals(after.values[m.cell.row][m.cell.column], after.storage[m.offset])
                        listOf(layout.matrix.getValue(m.cell) to m.coordinateRoute, layout.storage.getValue(m.offset) to m.storageRoute).forEach { (bounds,path) ->
                            for (i in 0..20) {
                                val p = assertNotNull(b2PointAlongRoute(path, i/20f))
                                assertTrue(p.x >= bounds.left + 2.5f && p.x <= bounds.right-2.5f)
                                assertTrue(p.y >= bounds.top+2.5f && p.y <= bounds.bottom-2.5f)
                            }
                        }
                    }
                }
            }
        }
    }

    @Test fun routePrefixPreservesCornersAndHandlesRepeatedPoints() {
        val path = listOf(Point2D(0f,0f), Point2D(0f,0f), Point2D(0f,20f), Point2D(10f,20f))
        assertEquals(listOf(path.first()), b2RoutePrefix(path,0f))
        assertEquals(listOf(Point2D(0f,0f),Point2D(0f,20f),Point2D(2.5f,20f)), b2RoutePrefix(path,.75f))
        assertEquals(path, b2RoutePrefix(path,1f))
        assertNull(b2PointAlongRoute(emptyList(),.5f))
    }
}
