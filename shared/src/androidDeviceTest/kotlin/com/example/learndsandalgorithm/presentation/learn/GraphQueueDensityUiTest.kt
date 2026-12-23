package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun assertQueueItemInside(container: SemanticsNode, item: SemanticsNode, text: String) {
    val visible = container.layoutInfo.coordinates.localBoundingBoxOf(item.layoutInfo.coordinates, clipBounds = true)
    val layouts = mutableListOf<TextLayoutResult>()
    val obtained = item.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
    assertTrue(item.size.width > 0 && item.size.height > 0 &&
        visible.width >= item.size.width && visible.height >= item.size.height,
        "clipped queue item=$text size=${item.size} visible=$visible")
    assertTrue(obtained && layouts.size == 1 && layouts.single().lineCount > 0 &&
        layouts.single().getLineEnd(layouts.single().lineCount - 1) >= text.length,
        "incomplete queue item=$text")
}

private fun assertQueueOrder(items: List<SemanticsNode>) {
    items.zipWithNext().forEach { (first, next) ->
        val firstY = first.positionInRoot.y
        val nextY = next.positionInRoot.y
        assertTrue(nextY >= firstY - 1f && (abs(nextY - firstY) > 1f || next.positionInRoot.x > first.positionInRoot.x),
            "queue items not in visual reading order: $firstY -> $nextY")
    }
}

@OptIn(ExperimentalTestApi::class)
class GraphQueueDensityUiTest {
    @Test fun dijkstraQueueItemsStayCompleteAndOrderedInEachCardDensity() = runComposeUiTest {
        val steps = DijkstraTrace.stepsForDijkstra()
        val queueIndex = steps.indices.maxBy { steps[it].priorityQueue.size }
        assertTrue(steps[queueIndex].priorityQueue.isNotEmpty())
        var index by mutableIntStateOf(queueIndex)
        var mode by mutableStateOf(DetailsDensity.NORMAL)
        var paneWidth by mutableStateOf(220.dp)
        var measuredDensity: Density = Density(1f)
        var minimumWidths: Map<DetailsDensity, Int> = emptyMap()
        val scenes = GraphSceneBuilder.buildDijkstraScenes(steps)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val density = LocalDensity.current
                val details = dijkstraStructuredDetails(steps, scenes, index, 0)
                SideEffect { measuredDensity = density; minimumWidths = details.minimumWidthsPx }
                Column(Modifier.height(600.dp).verticalScroll(rememberScrollState())) {
                    Column(Modifier.width(paneWidth)) { details.panel(index, mode, true) }
                }
            }
        }
        runOnIdle {
            assertTrue(minimumWidths.getValue(DetailsDensity.NORMAL) >= minimumWidths.getValue(DetailsDensity.COMPACT))
            assertTrue(minimumWidths.getValue(DetailsDensity.COMPACT) >= minimumWidths.getValue(DetailsDensity.VERY_COMPACT))
        }
        DetailsDensity.entries.forEach { density ->
            listOf(queueIndex, steps.lastIndex).distinct().forEach { stepIndex ->
                runOnIdle {
                    val width = minimumWidths[density]
                    assertTrue(width != null && width > 0, "missing Dijkstra width for $density")
                    mode = density; index = stepIndex
                    paneWidth = with(measuredDensity) { width!!.toDp() }
                }
                val items = steps[stepIndex].priorityQueue.map { "(${it.first}, ${it.second})" }
                val expected = items.ifEmpty { listOf("Empty") }
                assertEquals(expected.size, expected.distinct().size)
                val queue = onAllNodes(hasTestTag("dijkstra-priority-queue"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val table = onAllNodes(hasTestTag("dijkstra-distance-table"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val nodes = expected.map { text ->
                    onAllNodes(hasAnyAncestor(hasTestTag("dijkstra-priority-queue")) and hasText(text),
                        useUnmergedTree = true).fetchSemanticsNodes().single()
                }
                val cells = steps[stepIndex].distances.map { (vertex, value) ->
                    val cellTag = "dijkstra-cell-$vertex"
                    val cell = onAllNodes(hasTestTag(cellTag), useUnmergedTree = true).fetchSemanticsNodes().single()
                    val labels = listOf("$vertex: ${value ?: "∞"}", "pred: ${steps[stepIndex].predecessors[vertex] ?: "—"}")
                    val texts = labels.map { text -> onAllNodes(hasAnyAncestor(hasTestTag(cellTag)) and hasText(text),
                        useUnmergedTree = true).fetchSemanticsNodes().single() }
                    Triple(cell, labels, texts)
                }
                runOnIdle {
                    nodes.zip(expected).forEach { (node, text) -> assertQueueItemInside(queue, node, text) }
                    assertQueueOrder(nodes)
                    val expectedGap = with(measuredDensity) {
                        (when (density) {
                            DetailsDensity.NORMAL -> 4.dp
                            DetailsDensity.COMPACT -> 3.dp
                            DetailsDensity.VERY_COMPACT -> 2.dp
                        }).roundToPx()
                    }
                    assertTrue(abs(queue.positionInRoot.y - (table.positionInRoot.y + table.size.height) - expectedGap) <= 1f)
                    cells.forEach { (cell, labels, texts) ->
                        val visible = table.layoutInfo.coordinates.localBoundingBoxOf(cell.layoutInfo.coordinates, clipBounds = true)
                        assertTrue(visible.width >= cell.size.width && visible.height >= cell.size.height)
                        texts.zip(labels).forEach { (node, text) -> assertQueueItemInside(cell, node, text) }
                        assertTrue(texts[0].positionInRoot.y + texts[0].size.height <= texts[1].positionInRoot.y + 1f)
                    }
                }
            }
        }
    }

    @Test fun topologicalQueueAndOutputStayCompleteAndOrderedInEachCardDensity() = runComposeUiTest {
        val steps = TopologicalSortTrace.stepsForTopoSort()
        val scenes = GraphSceneBuilder.buildTopologicalSortScenes(steps)
        val queueIndex = steps.indices.maxBy { steps[it].queue.size }
        val orderIndex = steps.indices.maxBy { steps[it].topoOrder.size }
        val emptyQueueIndex = steps.indexOfFirst { it.queue.isEmpty() }
        assertTrue(steps[queueIndex].queue.isNotEmpty())
        assertTrue(steps[orderIndex].topoOrder.isNotEmpty())
        var index by mutableIntStateOf(queueIndex)
        var mode by mutableStateOf(DetailsDensity.NORMAL)
        var paneWidth by mutableStateOf(220.dp)
        var measuredDensity: Density = Density(1f)
        var minimumWidths: Map<DetailsDensity, Int> = emptyMap()
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                val density = LocalDensity.current
                val details = topologicalStructuredDetails(steps, scenes, index, 0)
                SideEffect { measuredDensity = density; minimumWidths = details.minimumWidthsPx }
                Column(Modifier.height(600.dp).verticalScroll(rememberScrollState())) {
                    Column(Modifier.width(paneWidth).testTag("topological-density-panel")) { details.panel(index, mode, true) }
                }
            }
        }
        runOnIdle {
            assertTrue(minimumWidths.getValue(DetailsDensity.NORMAL) >= minimumWidths.getValue(DetailsDensity.COMPACT))
            assertTrue(minimumWidths.getValue(DetailsDensity.COMPACT) >= minimumWidths.getValue(DetailsDensity.VERY_COMPACT))
        }
        DetailsDensity.entries.forEach { density ->
            val cases = listOf(queueIndex to "topological-ready-queue", orderIndex to "topological-output-order") +
                listOfNotNull(emptyQueueIndex.takeIf { it >= 0 }?.let { it to "topological-ready-queue" })
            cases.distinct().forEach { (stepIndex, tag) ->
                runOnIdle {
                    val width = minimumWidths[density]
                    assertTrue(width != null && width > 0, "missing Topological width for $density")
                    mode = density; index = stepIndex
                    paneWidth = with(measuredDensity) { width!!.toDp() }
                }
                val items = if (tag == "topological-ready-queue") steps[stepIndex].queue else steps[stepIndex].topoOrder
                val expected = items.ifEmpty { listOf(if (tag == "topological-ready-queue") "Empty" else "No vertices scheduled yet") }
                assertEquals(expected.size, expected.distinct().size)
                val container = onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().single()
                val ready = onAllNodes(hasTestTag("topological-ready-queue"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val order = onAllNodes(hasTestTag("topological-output-order"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val table = onAllNodes(hasTestTag("topological-indegree-table"), useUnmergedTree = true).fetchSemanticsNodes().single()
                val nodes = expected.map { text ->
                    onAllNodes(hasAnyAncestor(hasTestTag(tag)) and hasText(text), useUnmergedTree = true).fetchSemanticsNodes().single()
                }
                val cells = steps[stepIndex].inDegrees.map { (vertex, value) ->
                    val cellTag = "topological-cell-$vertex"
                    val cell = onAllNodes(hasTestTag(cellTag), useUnmergedTree = true).fetchSemanticsNodes().single()
                    val text = "$vertex: $value"
                    val label = onAllNodes(hasAnyAncestor(hasTestTag(cellTag)) and hasText(text),
                        useUnmergedTree = true).fetchSemanticsNodes().single()
                    Triple(cell, text, label)
                }
                runOnIdle {
                    nodes.zip(expected).forEach { (node, text) -> assertQueueItemInside(container, node, text) }
                    assertQueueOrder(nodes)
                    val expectedGap = with(measuredDensity) {
                        (when (density) {
                            DetailsDensity.NORMAL -> 3.dp
                            DetailsDensity.COMPACT -> 2.dp
                            DetailsDensity.VERY_COMPACT -> 1.dp
                        }).roundToPx()
                    }
                    val cardsBottom = maxOf(ready.positionInRoot.y + ready.size.height,
                        order.positionInRoot.y + order.size.height)
                    assertTrue(abs(table.positionInRoot.y - cardsBottom - expectedGap) <= 1f)
                    cells.forEach { (cell, text, label) ->
                        val visible = table.layoutInfo.coordinates.localBoundingBoxOf(cell.layoutInfo.coordinates, clipBounds = true)
                        assertTrue(visible.width >= cell.size.width && visible.height >= cell.size.height)
                        assertQueueItemInside(cell, label, text)
                    }
                }
            }
        }
    }
}
