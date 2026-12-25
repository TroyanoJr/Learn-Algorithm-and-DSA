package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.test.Test

/** Smoke-test the actual Canvas across every approved state, not the Steps layout. */
@OptIn(ExperimentalTestApi::class)
class GraphR2B5RendererUiTest {
    private data class Fixture(val scenes: List<VisualizationScene>, val motions: List<List<GraphR2B5EdgeMotion>>)

    private fun <T> fixture(steps: List<T>, scenes: List<VisualizationScene>, motion: (T?, T) -> List<GraphR2B5EdgeMotion>) =
        Fixture(scenes, steps.mapIndexed { i, step -> motion(steps.getOrNull(i - 1), step) })

    @Test fun bfsRenderer() {
        val steps = GraphBfsTrace.stepsForBfs()
        verify(listOf(fixture(steps, GraphSceneBuilder.buildBfsScenes(steps), ::graphR2B5BfsMotion)))
    }

    @Test fun dfsRenderer() {
        val steps = GraphDfsTrace.stepsForDfs()
        verify(listOf(fixture(steps, GraphSceneBuilder.buildDfsScenes(steps), ::graphR2B5DfsMotion)))
    }

    @Test fun componentCycleRenderer() {
        verify(ComponentCycleTopic.entries.map { topic ->
            val steps = GraphComponentsCycleTrace.stepsForTopic(topic)
            fixture(steps, GraphSceneBuilder.buildComponentsCycleScenes(steps)) { _, current -> graphR2B5ComponentMotion(current) }
        })
    }

    @Test fun shortestPathRenderer() {
        val steps = GraphUnweightedShortestPathTrace.stepsForShortestPath()
        verify(listOf(fixture(steps, GraphSceneBuilder.buildShortestPathScenes(steps), ::graphR2B5ShortestMotion)))
    }

    private fun verify(fixtures: List<Fixture>) = runComposeUiTest {
        var scenario by mutableIntStateOf(0)
        var index by mutableIntStateOf(0)
        var epoch by mutableIntStateOf(0)
        setContent {
            val fixture = fixtures[scenario]
            Box(Modifier.size(280.dp, 220.dp).testTag("r2b5-graph-canvas")) {
                GraphSceneRenderer(scene = fixture.scenes[index], modifier = Modifier.fillMaxSize(),
                    viewportKey = scenario, sequence = fixture.scenes,
                    r2b5Motions = fixture.motions[index], r2b5Frame = GraphTransitionFrame(index, epoch))
            }
        }
        fixtures.forEachIndexed { scenarioIndex, fixture ->
            runOnIdle { scenario = scenarioIndex; index = 0; epoch++ }
            fixture.scenes.indices.forEach { i ->
                runOnIdle { index = i }
                onNodeWithTag("r2b5-graph-canvas").assertIsDisplayed()
            }
            // A previous step restores a snapshot. A reset also changes the epoch.
            runOnIdle { index = fixture.scenes.lastIndex - 1 }
            onNodeWithTag("r2b5-graph-canvas").assertIsDisplayed()
            runOnIdle { index = 0; epoch++ }
            onNodeWithTag("r2b5-graph-canvas").assertIsDisplayed()
        }
    }
}
