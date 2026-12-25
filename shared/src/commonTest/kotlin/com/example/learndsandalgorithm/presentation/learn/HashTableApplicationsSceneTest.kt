package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.compose.ui.unit.IntSize

class HashTableApplicationsSceneTest {
    @Test
    fun enlargedFontReservesProportionalSceneSpaceForEveryScenario() {
        ApplicationScenario.entries.forEach { scenario ->
            val layout = HashTableApplicationsSceneLayout.calculate(scenario)
            assertEquals(layout.requiredSceneWidth * 1.5f to layout.requiredSceneHeight * 1.5f,
                HashTableApplicationsSceneLayout.canvasSize(scenario, 1.5f))
        }
    }
    @Test
    fun adaptiveFitEnlargesOnlyWhenTheEntireApplicationSceneFits() {
        ApplicationScenario.entries.forEach { scenario ->
            val layout = HashTableApplicationsSceneLayout.calculate(scenario)
            val state = VisualizerCanvasState(autoFitMaxScale = 1.25f)
            state.updateViewportSize(IntSize(520, 260))
            state.updateContentSize(IntSize(layout.requiredSceneWidth.toInt(), layout.requiredSceneHeight.toInt()))
            assertEquals(minOf(1.25f, 520f / layout.requiredSceneWidth, 260f / layout.requiredSceneHeight), state.scale)
            assertTrue(layout.requiredSceneWidth * state.scale <= 520f)
            assertTrue(layout.requiredSceneHeight * state.scale <= 260f)
            state.updateViewportSize(IntSize(320, 180))
            assertTrue(state.scale < 1f)
        }
    }
    @Test
    fun scenarioScenesHaveStableGeometryAndNoPhantomEntities() {
        ApplicationScenario.entries.forEach { scenario ->
            val steps = HashTableApplicationsTrace.stepsForScenario(scenario)
            val scenes = HashTableApplicationsSceneBuilder.buildScenes(steps)
            val layout = HashTableApplicationsSceneLayout.calculate(scenario)
            assertEquals(steps.size, scenes.size)
            assertEquals(HashTableApplicationsSceneLayout.sceneWidth(scenario), layout.requiredSceneWidth)
            assertEquals(HashTableApplicationsSceneLayout.sceneHeight(scenario), layout.requiredSceneHeight)
            scenes.forEachIndexed { index, scene ->
                assertEquals(index, scene.stepIndex)
                if (scenario == ApplicationScenario.FREQUENCY_COUNTER) {
                    assertEquals(5 + steps[index].freqMap.size, scene.subScenes.first().entities.size)
                    assertEquals((0..4).map { "frequency:input:$it" }, scene.subScenes.first().entities.take(5).map { it.elementId })
                }
                if (scenario == ApplicationScenario.RANGE_QUERY_COMPARISON) {
                    assertEquals(16, scene.subScenes.first().entities.size)
                    assertEquals((0..7).map { "range:hash:$it" }, scene.subScenes.first().entities.take(8).map { it.elementId })
                }
                if (scenario == ApplicationScenario.MUTABLE_KEY_PITFALL) {
                    val entries = scene.subScenes.first().entities
                    if (index == 0) {
                        assertTrue(entries.isEmpty())
                        assertTrue(!steps[index].keyInserted)
                    } else {
                        assertEquals(1, entries.size)
                        assertEquals("mutable:user", entries.single().elementId)
                        assertEquals("mutable:slot:5", entries.single().slotKey)
                        assertTrue(steps[index].keyInserted)
                    }
                }
            }
        }
    }

    @Test
    fun allApplicationGeometryIsContainedAndNonOverlapping() {
        ApplicationScenario.entries.forEach { scenario ->
            val layout = HashTableApplicationsSceneLayout.calculate(scenario)
            val bounds = layout.annotationBounds.values + layout.inputBounds.values + layout.mapBounds.values + layout.hashBounds.values + layout.bstBounds.values + layout.mutableSlotBounds.values
            assertTrue(bounds.all { it.left >= 0f && it.top >= 0f && it.right <= layout.requiredSceneWidth && it.bottom <= layout.requiredSceneHeight })
            listOf(layout.inputBounds.values, layout.mapBounds.values, layout.hashBounds.values, layout.mutableSlotBounds.values).forEach { row ->
                row.sortedBy { it.left }.zipWithNext().forEach { (a, b) -> assertTrue(a.right <= b.left) }
            }
            if (scenario == ApplicationScenario.RANGE_QUERY_COMPARISON) {
                val tree = layout.bstBounds.values.toList()
                tree.forEachIndexed { index, a -> tree.drop(index + 1).forEach { b ->
                    assertTrue(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top)
                } }
                assertTrue(tree.all { it.top >= layout.annotationBounds.getValue("bst_title").bottom })
                assertTrue(layout.annotationBounds.getValue("hash_title").right <= layout.annotationBounds.getValue("hash_complexity").left)
                assertTrue(layout.annotationBounds.getValue("bst_title").right <= layout.annotationBounds.getValue("bst_complexity").left)
            }
        }
    }

    @Test
    fun initialFitCalculationsUseCompleteScenarioBounds() {
        val smallestVisualWidth = 329.45456f
        assertEquals(0.8669857f, HashTableApplicationsSceneLayout.initialFitScale(ApplicationScenario.FREQUENCY_COUNTER, smallestVisualWidth, 194f))
        assertEquals(194f / 240f, HashTableApplicationsSceneLayout.initialFitScale(ApplicationScenario.RANGE_QUERY_COMPARISON, smallestVisualWidth, 194f))
        assertEquals(0.8236364f, HashTableApplicationsSceneLayout.initialFitScale(ApplicationScenario.MUTABLE_KEY_PITFALL, smallestVisualWidth, 194f))
        assertEquals(1f, HashTableApplicationsSceneLayout.initialFitScale(ApplicationScenario.FREQUENCY_COUNTER, 381.81818f, 220f))
        assertEquals(220f / 240f, HashTableApplicationsSceneLayout.initialFitScale(ApplicationScenario.RANGE_QUERY_COMPARISON, 381.81818f, 220f))
        assertEquals(0.95454544f, HashTableApplicationsSceneLayout.initialFitScale(ApplicationScenario.MUTABLE_KEY_PITFALL, 381.81818f, 220f))
        ApplicationScenario.entries.forEach { scenario ->
            assertEquals(1f, HashTableApplicationsSceneLayout.initialFitScale(scenario, 436.36365f, 253f))
        }
    }

    @Test
    fun longestScenarioBadgesAndExplanationsRemainComplete() {
        ApplicationScenario.entries.forEach { scenario ->
            val steps = HashTableApplicationsTrace.stepsForScenario(scenario)
            val longestBadge = steps.maxBy { it.badgeText.length }.badgeText
            val longestExplanation = steps.maxBy { it.explanation.length }.explanation
            assertTrue(longestBadge.isNotBlank())
            assertTrue(longestExplanation.isNotBlank())
            assertTrue(steps.any { it.badgeText == longestBadge })
            assertTrue(steps.any { it.explanation == longestExplanation })
        }
        val range = HashTableApplicationsTrace.stepsForScenario(ApplicationScenario.RANGE_QUERY_COMPARISON)
        val terminalExplanation = range.last().explanation
        listOf("[10..25]", "balanced midpoint BST", "Boundaries 7, 42",
            "matches {15, 18, 22}", "O(log N + k)", "Ordered keys support range queries", "8 buckets", "5 nodes")
            .forEach { assertTrue(terminalExplanation.contains(it), it) }
        val mutable = HashTableApplicationsTrace.stepsForScenario(ApplicationScenario.MUTABLE_KEY_PITFALL)
        assertEquals("ENTRY UNFINDABLE! (TRAPPED AT [5])", mutable.last().badgeText)
        assertTrue(mutable.last().explanation.endsWith("Lesson: Keep hash- and equality-relevant key fields stable while stored."))
    }
    @Test
    fun rangeSceneDistinguishesVisitedBoundariesFromMatches() {
        val step = HashTableApplicationsTrace.stepsForScenario(ApplicationScenario.RANGE_QUERY_COMPARISON).last()
        val entities = HashTableApplicationsSceneBuilder.buildScenes(listOf(step)).single().subScenes.single().entities
        fun state(key: Int) = entities.single { it.elementId == "range:value:$key" }.visualState
        assertEquals(EntityVisualState.ACTIVE, state(7))
        assertEquals(EntityVisualState.ACTIVE, state(42))
        assertEquals(EntityVisualState.TARGET, state(18))
        assertEquals(EntityVisualState.TARGET, state(22))
        assertEquals(EntityVisualState.DEFAULT, state(91))
    }

    @Test
    fun rangeTreeEdgesAndAllAnimatedRouteSamplesAreContained() {
        val steps = HashTableApplicationsTrace.stepsForScenario(ApplicationScenario.RANGE_QUERY_COMPARISON)
        val layout = HashTableApplicationsSceneLayout.calculate(ApplicationScenario.RANGE_QUERY_COMPARISON)
        val edges = rangeQueryEdges(midpointRangeTree(rangeQueryComparisonKeys)).toSet()
        assertEquals(7, edges.size)
        HashTableApplicationsSceneBuilder.buildScenes(steps).forEach { scene ->
            assertEquals(edges, scene.subScenes.single().connections.map {
                it.fromVisualKey.substringAfterLast(':').toInt() to it.toVisualKey.substringAfterLast(':').toInt()
            }.toSet())
        }
        steps.forEach { step ->
            step.bstPath.zipWithNext().forEach { (a,b) -> assertTrue(a to b in edges || b to a in edges) }
            val route = rangeVisitRoute(step, layout)
            if (route.isNotEmpty()) {
                assertEquals(route.first(), b2PointAlongRoute(route, 0f))
                assertEquals(route.last(), b2PointAlongRoute(route, 1f))
                for (i in 0..100) {
                    val p = b2PointAlongRoute(route, i / 100f)!!
                    assertTrue(p.x - 4f >= 0f && p.x + 4f <= layout.requiredSceneWidth)
                    assertTrue(p.y - 4f >= 0f && p.y + 4f <= layout.requiredSceneHeight)
                }
            }
        }
    }
}
