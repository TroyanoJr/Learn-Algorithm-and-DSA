package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.SubcomposeMeasureScope
import androidx.compose.ui.unit.Constraints

/** Probe result only: it is not an allocation authorization or a clipping verdict. */
internal data class GraphStructuredProbeResult(val widthPx: Int, val stepHeightsPx: List<Int>) {
    val maximumHeightPx: Int get() = stepHeightsPx.maxOrNull() ?: 0
}

/** Height comparison for prototype diagnostics only; it does not certify child clipping or authorize allocation. */
internal fun graphProbeHeightFits(result: GraphStructuredProbeResult?, expectedWidth: Int, expectedSteps: Int, availableHeight: Int): Boolean? {
    if (result == null || expectedWidth <= 0 || expectedSteps <= 0 || availableHeight < 0 ||
        result.widthPx != expectedWidth || result.stepHeightsPx.size != expectedSteps || result.stepHeightsPx.any { it < 0 }) return null
    return result.maximumHeightPx <= availableHeight
}

private data class GraphProbeBatch(val layoutIdentity: Any, val scenario: Any, val steps: Int, val widthPx: Int)
private data class GraphProbeSlot(val batch: GraphProbeBatch, val step: Int)

/**
 * One instance belongs to one SubcomposeLayout measurement pass. Its cached probe slots
 * are never measured twice in that pass and must not be retained across configuration changes.
 */
internal class GraphStructuredProbeSession(private val scope: SubcomposeMeasureScope) {
    private val cache = mutableMapOf<GraphProbeBatch, GraphStructuredProbeResult?>()

    private fun measure(layoutIdentity: Any, scenario: Any, steps: Int, widthPx: Int, panel: @Composable (Int) -> Unit): GraphStructuredProbeResult? {
        if (steps <= 0 || widthPx <= 0 || widthPx == Constraints.Infinity) return null
        val key = GraphProbeBatch(layoutIdentity, scenario, steps, widthPx)
        if (cache.containsKey(key)) return cache[key]
        val constraints = Constraints(minWidth = widthPx, maxWidth = widthPx, minHeight = 0, maxHeight = Constraints.Infinity)
        val heights = ArrayList<Int>(steps)
        for (index in 0 until steps) {
            val measurable = scope.subcompose(GraphProbeSlot(key, index)) { panel(index) }.singleOrNull()
            if (measurable == null) {
                cache[key] = null
                return null
            }
            val placeable = measurable.measure(constraints)
            if (placeable.width != widthPx || placeable.height < 0) {
                cache[key] = null
                return null
            }
            heights.add(placeable.height)
        }
        return GraphStructuredProbeResult(widthPx, heights).also { cache[key] = it }
    }

    fun measureBfs(steps: List<GraphBfsTraceStep>, currentIndex: Int, current: GraphBfsTraceStep, widthPx: Int): GraphStructuredProbeResult? {
        if (!graphProbeSequenceMatches(steps, currentIndex, current)) return null
        return measure("bfs", steps, steps.size, widthPx) { GraphBfsProbePanel(steps, it) }
    }

    fun measureDijkstra(steps: List<DijkstraTraceStep>, currentIndex: Int, current: DijkstraTraceStep, widthPx: Int): GraphStructuredProbeResult? {
        if (!graphProbeSequenceMatches(steps, currentIndex, current)) return null
        return measure("dijkstra", steps, steps.size, widthPx) { DijkstraProbePanel(steps, it) }
    }
}

internal fun <T> graphProbeSequenceMatches(steps: List<T>, index: Int, current: T): Boolean =
    steps.isNotEmpty() && steps.getOrNull(index) == current

/** These probe entry points reuse the live panels with transition effects disabled. */
@Composable
internal fun GraphBfsProbePanel(steps: List<GraphBfsTraceStep>, index: Int) {
    GraphBfsDetailsAndStepsContent(steps[index], index, steps.size, GraphTransitionFrame(index, 0), 1f, animateChanges = false)
}

@Composable
internal fun DijkstraProbePanel(steps: List<DijkstraTraceStep>, index: Int) {
    DijkstraDetailsAndStepsContent(steps[index], index, steps.size, GraphTransitionFrame(index, 0), 1f, animateChanges = false)
}
