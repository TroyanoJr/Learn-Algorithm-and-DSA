package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Constraints
import kotlin.test.assertNotNull

internal data class GraphProbeLiveMeasurement(
    val lesson: String, val step: Int, val widthPx: Int, val density: Float, val fontScale: Float,
    val constraints: Constraints, val liveWidth: Int, val liveHeight: Int, val probeHeight: Int
)

/** Compose-hosted fixture: a platform UI test runner must mount this; it is not a standalone test. */
@Composable
internal fun BfsProbeLiveParityFixture(widthPx: Int, index: Int, onMeasured: (GraphProbeLiveMeasurement) -> Unit) {
    val steps = remember { GraphBfsTrace.stepsForBfs() }
    SubcomposeLayout { _ ->
        val probe = assertNotNull(GraphStructuredProbeSession(this).measureBfs(steps, index, steps[index], widthPx))
        val panelConstraints = Constraints(minWidth = widthPx, maxWidth = widthPx, minHeight = 0, maxHeight = Constraints.Infinity)
        val live = subcompose("live") {
            GraphBfsDetailsAndStepsContent(steps[index], index, steps.size, GraphTransitionFrame(index, 0), 1f)
        }.single().measure(panelConstraints)
        onMeasured(GraphProbeLiveMeasurement("BFS", index, widthPx, density, fontScale, panelConstraints,
            live.width, live.height, probe.stepHeightsPx[index]))
        layout(widthPx, live.height) { live.place(0, 0) }
    }
}

/** Compose-hosted fixture: exercise boundary widths and font scales in the owner UI runner. */
@Composable
internal fun DijkstraProbeLiveParityFixture(widthPx: Int, index: Int, onMeasured: (GraphProbeLiveMeasurement) -> Unit) {
    val steps = remember { DijkstraTrace.stepsForDijkstra() }
    SubcomposeLayout { _ ->
        val probe = assertNotNull(GraphStructuredProbeSession(this).measureDijkstra(steps, index, steps[index], widthPx))
        val panelConstraints = Constraints(minWidth = widthPx, maxWidth = widthPx, minHeight = 0, maxHeight = Constraints.Infinity)
        val live = subcompose("live") {
            DijkstraDetailsAndStepsContent(steps[index], index, steps.size, GraphTransitionFrame(index, 0), 1f)
        }.single().measure(panelConstraints)
        onMeasured(GraphProbeLiveMeasurement("Dijkstra", index, widthPx, density, fontScale, panelConstraints,
            live.width, live.height, probe.stepHeightsPx[index]))
        layout(widthPx, live.height) { live.place(0, 0) }
    }
}
