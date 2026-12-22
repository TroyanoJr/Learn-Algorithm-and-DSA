package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class ShortestPathProductionRouteUiTest {
    @Test
    fun lessonRouteTraversesTracePlaysAndReopens() = runComposeUiTest {
        val steps = GraphUnweightedShortestPathTrace.stepsForShortestPath()
        assertEquals(8, steps.size)
        setContent { RenderVisualizerCardForLesson("lesson_graphs_6", "Shortest Paths in Unweighted Graphs") }

        fun open() = onNodeWithText("Open unweighted shortest path visualizer", substring = true).performClick()
        fun checkStep(index: Int) {
            val step = steps[index]
            onNodeWithText(step.explanation).assertIsDisplayed()
            onNodeWithText(step.badgeText).assertIsDisplayed()
            onNodeWithText("QUEUE (FRONT → REAR):").assertIsDisplayed()
            onNodeWithText("DISTANCE & PREDECESSOR TABLE:").assertIsDisplayed()
            step.distances.forEach { (vertex, value) ->
                onNodeWithText("$vertex: ${value ?: "∞"}").assertIsDisplayed()
            }
            // Predecessors can repeat; verify each value is present without requiring uniqueness.
            step.distances.keys.map { "pred: ${step.predecessors[it] ?: "—"}" }.groupingBy { it }.eachCount().forEach { (value, count) ->
                val nodes = onAllNodesWithText(value, useUnmergedTree = true)
                assertTrue(nodes.fetchSemanticsNodes().size >= count)
                nodes.assertAll(isDisplayed())
            }
            if (step.queue.isEmpty()) onNodeWithText("Empty").assertIsDisplayed()
            else step.queue.forEachIndexed { i, item ->
                onNodeWithText(if (i < step.queue.lastIndex) "$item →" else item).assertIsDisplayed()
            }
            step.reconstructedPath?.let { path ->
                onNodeWithText("RECONSTRUCTED SHORTEST PATH: ${path.joinToString(" - ")}").assertIsDisplayed()
            }
        }

        open()
        steps.indices.forEach { index ->
            checkStep(index)
            if (index < steps.lastIndex) onNodeWithContentDescription("Next step").performClick()
        }
        onNodeWithContentDescription("Reset playback").performClick()
        mainClock.autoAdvance = false
        onNodeWithContentDescription("Start playback").performClick()
        mainClock.advanceTimeBy(1100)
        onNodeWithText(steps[1].explanation).assertIsDisplayed()
        onNodeWithContentDescription("Pause playback").performClick()
        mainClock.autoAdvance = true
        onNodeWithText("Close", substring = true).performClick()
        open()
        checkStep(0)
        onNodeWithText("Close", substring = true).performClick()
    }

    @Test
    fun fullscreenAutoExpandRouteClosesAndReopensAtFirstStep() = runComposeUiTest {
        var open by mutableStateOf(false)
        setContent {
            if (open) {
                CompositionLocalProvider(LocalAutoExpandVisualizer provides true, LocalVisualizerClose provides { open = false }) {
                    RenderVisualizerCardForLesson("lesson_graphs_6", "Shortest Paths in Unweighted Graphs")
                }
            } else {
                Text("Launch lesson visualizer", Modifier.clickable { open = true })
            }
        }
        val steps = GraphUnweightedShortestPathTrace.stepsForShortestPath()
        onNodeWithText("Launch lesson visualizer").performClick()
        onNodeWithText(steps[0].explanation).assertIsDisplayed()
        onNodeWithContentDescription("Next step").performClick()
        onNodeWithText(steps[1].explanation).assertIsDisplayed()
        onNodeWithText("Close", substring = true).performClick()
        onNodeWithText("Launch lesson visualizer").performClick()
        onNodeWithText(steps[0].explanation).assertIsDisplayed()
    }
}
