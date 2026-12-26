package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.Test
import kotlin.test.assertTrue

/** Actual lesson modal, real device font scale, original order and all current trace states. */
@OptIn(ExperimentalTestApi::class)
class GraphR2B5BModalUiTest {
    private data class Frame(val badge: String, val explanation: String, val data: List<String>)
    private data class Scenario(val label: String?, val frames: List<Frame>)
    private data class Fixture(val lesson: String, val open: String, val scenarios: List<Scenario>)

    private fun fixture(number: Int): Fixture {
        val scenarios = when (number) {
            1 -> graphFundamentalsOptions.map { (topic, label) -> Scenario(label,
                GraphFundamentalsTrace.stepsForTopic(topic).map { Frame(it.badgeText, it.explanation, listOf(
                    "CURRENT CONCEPT",
                    "G=(V,E) · |V|=5 · |E|=5 · V={A, B, C, D, E} · E={AB, AC, BD, CD, DE}")) }) }
            2 -> graphRepresentationOptions.map { (view, label) -> Scenario(label,
                GraphRepresentationsTrace.stepsForView(view).map { Frame(it.badgeText, it.explanation, listOf("CURRENT REPRESENTATION", "Graph G = (V, E)")) }) }
            3 -> listOf(Scenario(null, GraphBfsTrace.stepsForBfs().map { step ->
                Frame(step.badgeText, step.explanation, listOf("CURRENT BFS STEP", "Complexity: O(V + E) · O(V) space",
                    "QUEUE (FRONT → REAR):", "VISITED SET / DISCOVERY ORDER",
                    "Set: ${step.visited.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "Empty"}",
                    "Order: ${step.visited.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "Empty"}") + step.queue.ifEmpty { listOf("Empty") }) }))
            4 -> listOf(Scenario(null, GraphDfsTrace.stepsForDfs().map { step ->
                Frame(step.badgeText, step.explanation, listOf("CURRENT DFS STEP", "Stack Depth: ${step.callStack.size} · O(V+E)",
                    "CALL STACK (BOTTOM → TOP):", "VISITED SEQUENCE", step.visited.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "Empty") + step.callStack.ifEmpty { listOf("Empty") }) }))
            5 -> graphComponentOptions.map { (topic, label) -> Scenario(label,
                GraphComponentsCycleTrace.stepsForTopic(topic).map { step ->
                    val auxiliary = when {
                        step.topic == ComponentCycleTopic.CONNECTED_COMPONENTS -> listOf("Components Found: ${step.components.size}", "Vertex F is isolated.", "UNDIRECTED COMPONENTS ({AB, BC}, {DE}, {F})")
                        step.cycleDetected -> listOf("CYCLE DETECTED", "TRIANGLE GRAPH {A, B, C}") + listOfNotNull(step.cycleEdges?.let { "CYCLE DETECTED AT EDGE ${it.first}-${it.second}" })
                        else -> listOf("Checking cycle invariant...", "TRIANGLE GRAPH {A, B, C}")
                    }
                    Frame(step.badgeText, step.explanation, listOf("CURRENT CHECK", label.substringAfter(". "), "Outer Loop: O(V + E)") + auxiliary)
                }) }
            6 -> listOf(Scenario(null, GraphUnweightedShortestPathTrace.stepsForShortestPath().map { step ->
                val queue = if (step.queue.isEmpty()) listOf("Empty") else step.queue.mapIndexed { i, item -> if (i < step.queue.lastIndex) "$item →" else item }
                Frame(step.badgeText, step.explanation, listOf("CURRENT STEP · Fewest Edges: O(V + E)", "QUEUE (FRONT → REAR):", "DISTANCE & PREDECESSOR TABLE:") + queue +
                    step.distances.flatMap { (v, d) -> listOf("$v: ${d ?: "∞"}", "pred: ${step.predecessors[v] ?: "—"}") } +
                    listOfNotNull(step.reconstructionBackwards?.let { "BACKWARD CHAIN: ${it.joinToString(" → ")}" },
                        step.reconstructedPath?.let { "RECONSTRUCTED SHORTEST PATH: ${it.joinToString(" - ")}" })) }))
            7 -> listOf(Scenario(null, DijkstraTrace.stepsForDijkstra().map { step ->
                Frame(step.badgeText, step.explanation, listOf("CURRENT STEP", "Non-negative weights; indexed-heap model: O((V+E) log V)",
                    "TENTATIVE DISTANCE & PREDECESSOR TABLE:", "MIN PRIORITY QUEUE:") +
                    step.distances.flatMap { (v, d) -> listOf("$v: ${d ?: "∞"}", "pred: ${step.predecessors[v] ?: "—"}") } +
                    step.priorityQueue.map { "(${it.first}, ${it.second})" }.ifEmpty { listOf("Empty") }) }))
            else -> error("Unknown fixture")
        }
        val open = listOf("Open graph terminology visualizer", "Open graph representations visualizer", "Open BFS visualizer",
            "Open DFS visualizer", "Open components & cycle visualizer", "Open unweighted shortest path visualizer", "Open Dijkstra visualizer")[number - 1]
        return Fixture("lesson_graphs_$number", open, scenarios)
    }

    @Test fun fundamentalsNormal() = verify(1, 1f)
    @Test fun representationsNormal() = verify(2, 1f)
    @Test fun bfsNormal() = verify(3, 1f)
    @Test fun dfsNormal() = verify(4, 1f)
    @Test fun componentsNormal() = verify(5, 1f)
    @Test fun shortestPathNormal() = verify(6, 1f)
    @Test fun dijkstraNormal() = verify(7, 1f)
    @Test fun fundamentalsEnlarged() = verify(1, 1.5f)
    @Test fun representationsEnlarged() = verify(2, 1.5f)
    @Test fun bfsEnlarged() = verify(3, 1.5f)
    @Test fun dfsEnlarged() = verify(4, 1.5f)
    @Test fun componentsEnlarged() = verify(5, 1.5f)
    @Test fun shortestPathEnlarged() = verify(6, 1.5f)
    @Test fun dijkstraEnlarged() = verify(7, 1.5f)
    @Test fun constrainedNormal() = verifyConstrained(1f)
    @Test fun constrainedEnlarged() = verifyConstrained(1.5f)

    @Test fun fundamentalsSelectorNormal() = verifySelectorSwitches(1, 1f)
    @Test fun representationsSelectorNormal() = verifySelectorSwitches(2, 1f)
    @Test fun componentsSelectorNormal() = verifySelectorSwitches(5, 1f)
    @Test fun fundamentalsSelectorEnlarged() = verifySelectorSwitches(1, 1.5f)
    @Test fun representationsSelectorEnlarged() = verifySelectorSwitches(2, 1.5f)
    @Test fun componentsSelectorEnlarged() = verifySelectorSwitches(5, 1.5f)

    /** Touch the actual menu, including a long-to-short trace switch without resetting first. */
    private fun verifySelectorSwitches(number: Int, expectedScale: Float) = runComposeUiTest {
        val fixture = fixture(number)
        var hostScale = 0f
        setContent {
            val density = LocalDensity.current
            SideEffect { hostScale = density.fontScale }
            RenderVisualizerCardForLesson(fixture.lesson, fixture.lesson)
        }
        runOnIdle { assertTrue(hostScale == expectedScale, "Set real emulator font_scale=$expectedScale; host=$hostScale") }
        onNodeWithText(fixture.open, substring = true).assertIsDisplayed().performTouchInput { click() }
        var current = fixture.scenarios.first()
        val panelMatcher = hasAnyAncestor(hasTestTag("r2b5b-details"))
        fun assertFrame(scenario: Scenario, index: Int) {
            val context = "${fixture.lesson} ${scenario.label} step=$index scale=$expectedScale"
            for (text in listOf(scenario.frames[index].badge, "STEP ${index + 1} / ${scenario.frames.size}")) {
                val nodes = onAllNodes(hasText(text) and panelMatcher, useUnmergedTree = true)
                    .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
                assertTrue(nodes.isNotEmpty(), "$context missing $text")
            }
        }
        val longest = fixture.scenarios.maxBy { it.frames.size }
        val shortest = fixture.scenarios.minBy { it.frames.size }
        assertTrue(longest.frames.size > shortest.frames.size, "Expected different trace lengths")
        assertFrame(current, 0)
        // Opening and selecting the current item must be harmless too.
        onNodeWithText("${current.label} ▾").assertIsDisplayed().performTouchInput { click() }
        onNodeWithText(checkNotNull(current.label)).assertIsDisplayed().performTouchInput { click() }
        assertFrame(current, 0)
        val targets = fixture.scenarios.sortedByDescending { it.frames.size } + listOf(longest, shortest, longest)
        for (target in targets) {
            if (target == current) continue
            // Leave the previous trace at its last step; do not mask the transition with Reset.
            for (index in 1 until current.frames.size) onNodeWithContentDescription("Next step").performClick()
            assertFrame(current, current.frames.lastIndex)
            onNodeWithText("${current.label} ▾").assertIsDisplayed().performTouchInput { click() }
            onNodeWithText(checkNotNull(target.label)).assertIsDisplayed().performTouchInput { click() }
            onNodeWithText("${target.label} ▾").assertIsDisplayed()
            assertFrame(target, 0)
            current = target
        }
        // The destination still accepts playback actions after repeated switches.
        if (current.frames.size > 1) {
            onNodeWithContentDescription("Next step").performClick()
            assertFrame(current, 1)
        }
        onNodeWithContentDescription("Reset playback").performClick()
        assertFrame(current, 0)
    }

    private fun verifyConstrained(scale: Float) = runComposeUiTest {
        var hostScale = 0f
        val explanation = List(25) { "Follow the predecessor and inspect the distance." }.joinToString(" ")
        setContent {
            val density = LocalDensity.current
            SideEffect { hostScale = density.fontScale }
            Box(Modifier.width(280.dp).height(155.dp)) {
                GraphR2B5BDetailsColumn(2.dp) {
                    Text("CURRENT STEP")
                    GraphR2B5BStepsCard("Steps", explanation, 0, 2, false)
                    Text("Essential data after Steps")
                }
            }
        }
        runOnIdle { assertTrue(hostScale == scale, "Set real emulator font_scale=$scale; host=$hostScale") }
        val panel = onAllNodes(hasTestTag("r2b5b-details"), useUnmergedTree = true).fetchSemanticsNodes().single()
        val steps = onAllNodes(hasTestTag("r2b5b-steps-card"), useUnmergedTree = true).fetchSemanticsNodes().single()
        val header = onAllNodes(hasText("CURRENT STEP"), useUnmergedTree = true).fetchSemanticsNodes().single()
        val auxiliary = onAllNodes(hasText("Essential data after Steps"), useUnmergedTree = true).fetchSemanticsNodes().single()
        val scroll = onAllNodes(hasTestTag("r2b5b-steps-scroll"), useUnmergedTree = true).fetchSemanticsNodes().single()
        runOnIdle {
            assertTrue(header.positionInRoot.y + header.size.height <= steps.positionInRoot.y + 1f)
            assertTrue(auxiliary.positionInRoot.y >= steps.positionInRoot.y + steps.size.height - 1f)
            listOf(header, auxiliary, scroll).forEach { node ->
                val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                assertTrue(visible.width >= node.size.width - 1f && visible.height >= node.size.height - 1f)
            }
            assertTrue(scroll.config[SemanticsProperties.VerticalScrollAxisRange].maxValue() > 0f)
            assertTrue(scroll.config[SemanticsActions.ScrollBy].action?.invoke(0f, 100000f) == true)
        }
        runOnIdle {
            val range = scroll.config[SemanticsProperties.VerticalScrollAxisRange]
            assertTrue(range.value() >= range.maxValue() - 1f)
        }
    }

    private fun verify(number: Int, expectedScale: Float) = runComposeUiTest {
        val fixture = fixture(number)
        var hostScale = 0f
        setContent {
            val density = LocalDensity.current
            SideEffect { hostScale = density.fontScale }
            RenderVisualizerCardForLesson(fixture.lesson, fixture.lesson)
        }
        runOnIdle { assertTrue(hostScale == expectedScale, "Set real emulator font_scale=$expectedScale; host=$hostScale") }
        onNodeWithText(fixture.open, substring = true).assertIsDisplayed().performClick()
        var previousLabel = fixture.scenarios.first().label
        var exercisedScroll = false
        for (scenario in fixture.scenarios) {
            if (scenario.label != previousLabel && scenario.label != null) {
                onNodeWithText("$previousLabel ▾").performClick()
                onNodeWithText(scenario.label).performClick()
                previousLabel = scenario.label
            }
            for ((index, frame) in scenario.frames.withIndex()) {
                if (index > 0) onNodeWithContentDescription("Next step").performClick()
                val context = "${fixture.lesson} ${scenario.label} step=$index scale=$expectedScale"
                val panel = onAllNodes(hasTestTag("r2b5b-details"), useUnmergedTree = true)
                    .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.single()
                val descendants = onAllNodes(hasAnyAncestor(hasTestTag("r2b5b-details")), useUnmergedTree = true)
                    .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
                val stepCard = onAllNodes(hasTestTag("r2b5b-steps-card"), useUnmergedTree = true)
                    .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.single()
                val scrollNodes = descendants.filter { it.config.contains(SemanticsActions.ScrollBy) }
                assertTrue(scrollNodes.size <= 1, "$context more than one scroll container")
                for (scrollNode in scrollNodes) assertTrue(scrollNode.config[SemanticsProperties.TestTag] == "r2b5b-steps-scroll", "$context scrolling outside Steps")
                val required = (listOf(frame.badge, frame.explanation, "Steps", "STEP ${index + 1} / ${scenario.frames.size}") + frame.data)
                    .groupingBy { it }.eachCount()
                for ((text, expectedCount) in required) {
                    val nodes = onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("r2b5b-details")), useUnmergedTree = true)
                        .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }
                    assertTrue(nodes.size >= expectedCount, "$context missing text=$text expected=$expectedCount actual=${nodes.size}")
                    runOnIdle {
                        for (node in nodes) {
                            val layouts = mutableListOf<TextLayoutResult>()
                            assertTrue(node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true, "$context missing layout for $text")
                            val result = layouts.single()
                            val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                            val scroll = text == frame.explanation && scrollNodes.isNotEmpty()
                            assertTrue(result.layoutInput.density.fontScale == expectedScale, "$context wrong text scale")
                            assertTrue(result.lineCount > 0 && result.getLineEnd(result.lineCount - 1) >= text.length &&
                                !result.didOverflowHeight && !result.multiParagraph.didExceedMaxLines &&
                                (0 until result.lineCount).none { result.isLineEllipsized(it) ||
                                    result.getLineLeft(it) < -1f || result.getLineRight(it) > result.size.width + 1f }, "$context truncated text=$text")
                            assertTrue(visible.width >= node.size.width - 1f, "$context horizontally clipped text=$text")
                            if (scroll) {
                                assertTrue(visible.height >= result.getLineBottom(0) - 1f, "$context less than one explanation line")
                            } else {
                                assertTrue(visible.height >= node.size.height - 1f && node.size.height >= result.size.height - 1, "$context vertically clipped text=$text")
                            }
                            if (text == frame.badge) assertTrue(node.positionInRoot.y + node.size.height <= stepCard.positionInRoot.y + 1f,
                                "$context operation moved below Steps")
                            val headerCount = when (number) { 1, 6 -> 1; 5 -> 3; else -> 2 }
                            if (text in frame.data.drop(headerCount)) assertTrue(node.positionInRoot.y >= stepCard.positionInRoot.y + stepCard.size.height - 1f,
                                "$context auxiliary moved above Steps: $text")
                        }
                    }
                }
                if (scrollNodes.isNotEmpty()) runOnIdle {
                    val range = scrollNodes.single().config[SemanticsProperties.VerticalScrollAxisRange]
                    assertTrue(range.value() <= 1f && range.maxValue() > 0f, "$context stale or unnecessary scroll")
                }
                val directedLastStep = number == 1 && scenario.label == "2. Directed vs Undirected" && index == 1
                if (scrollNodes.isNotEmpty() && (!exercisedScroll || directedLastStep)) {
                    runOnIdle { assertTrue(scrollNodes.single().config[SemanticsActions.ScrollBy].action?.invoke(0f, 100000f) == true, "$context scroll action failed") }
                    runOnIdle {
                        val axis = scrollNodes.single().config[SemanticsProperties.VerticalScrollAxisRange]
                        assertTrue(axis.maxValue() > 0f && axis.value() >= axis.maxValue() - 1f, "$context cannot reach explanation end")
                    }
                    exercisedScroll = true
                }
                if (directedLastStep) {
                    val explanationNode = onAllNodes(hasText(frame.explanation) and hasAnyAncestor(hasTestTag("r2b5b-details")), useUnmergedTree = true)
                        .fetchSemanticsNodes().filter { it.layoutInfo.isPlaced }.single()
                    runOnIdle {
                        val layouts = mutableListOf<TextLayoutResult>()
                        assertTrue(explanationNode.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true, "$context missing final explanation layout")
                        val result = layouts.single()
                        val coordinates = explanationNode.layoutInfo.coordinates
                        val raw = panel.layoutInfo.coordinates.localBoundingBoxOf(coordinates, clipBounds = false)
                        val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(coordinates, clipBounds = true)
                        val last = result.lineCount - 1
                        assertTrue(last >= 0 && result.getLineEnd(last) >= frame.explanation.length, "$context missing final text")
                        assertTrue(visible.top <= raw.top + result.getLineTop(last) + 1f &&
                            visible.bottom >= raw.top + result.getLineBottom(last) - 1f,
                            "$context final explanation line not fully visible after scrolling")
                    }
                }
            }
            if (scenario.frames.size > 1) onNodeWithContentDescription("Previous step").performClick()
            onNodeWithContentDescription("Reset playback").performClick()
            assertTrue(onAllNodes(hasText(scenario.frames.first().badge) and hasAnyAncestor(hasTestTag("r2b5b-details")), useUnmergedTree = true).fetchSemanticsNodes().any { it.layoutInfo.isPlaced }, "Reset did not restore the first operation")
        }
    }
}
