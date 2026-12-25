package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun GraphRepresentationsVisualizationCard(
    title: String = "Graph Representations"
) {
    var selectedView by rememberSaveable { mutableStateOf(RepresentationView.ADJACENCY_LIST) }
    val steps = GraphRepresentationsTrace.stepsForView(selectedView)
    val stableGeometry = remember(steps) { graphRepresentationsStableGeometry(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0,
        key = selectedView
    )
    val viewportState = rememberVisualizerCanvasState(key = selectedView)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open graph representations visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = when (step.view) {
            RepresentationView.ADJACENCY_LIST -> "ADJACENCY LIST (Space: O(V + E))"
            RepresentationView.ADJACENCY_MATRIX -> "ADJACENCY MATRIX (Space: O(V²))"
            RepresentationView.COMPARISON -> "DATA STRUCTURE TRADE-OFF COMPARISON"
        }

        val statusColor = when (step.view) {
            RepresentationView.ADJACENCY_LIST -> GreenAccent
            RepresentationView.ADJACENCY_MATRIX -> BlueAccent
            RepresentationView.COMPARISON -> OrangeAccent
        }

        // The probe subcompositions may outlive a scenario switch until the next measure.
        // Keep their composable callbacks scoped to the original trace, not the next one.
        val structured = key(selectedView) {
            graphR2B5BStructuredDetails(steps, stepIndex, steps,
                badge = { it.badgeText }, explanation = { it.explanation }, badgeSize = 15,
                extraWidth = { item ->
                    row(naturalText("CURRENT REPRESENTATION", 9), text("Graph G = (V, E)", 10), gap = 8f)
                }) { i, _ ->
                GraphRepresentationsDetailsAndStepsContent(steps[i], i, steps.size, 1f)
            }
        }

        VisualizerModal(
            structuredDetails = structured,
            title = title,
            allocationScenarioKey = selectedView,
            statusText = statusText,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 0.85f,
            detailsScrollable = false,
            statusColor = statusColor,
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            },
            topContent = {
                RepresentationViewSelector(
                    selectedView = selectedView,
                    onViewSelected = { newView ->
                        if (newView != selectedView) {
                            playback.reset()
                            selectedView = newView
                        }
                    }
                )
            },
            visualContent = {
                VisualizerCanvasViewport(
                    modifier = Modifier.fillMaxSize(),
                    mode = VisualizerCanvasMode.HYBRID,
                    state = viewportState,
                    sequenceBounds = viewportState.contentSize.takeIf {
                        stableGeometry && steps.getOrNull(stepIndex) == step && it.width > 0 && it.height > 0
                    },
                    sequenceIdentity = steps,
                    requiresSequenceBounds = true
                ) {
                    Box(Modifier.width(280.dp)) {
                        GraphRepresentationsVisualizationContent(step = step, scale = 1f)
                    }
                }
            },
            detailsContent = {
                GraphRepresentationsDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    scale = 1f
                )
            }
        )
    }
}

/** Within a view, inspected-vertex highlighting changes colors but not the displayed data or layout. */
internal fun graphRepresentationsStableGeometry(steps: List<GraphRepresentationsTraceStep>): Boolean {
    val first = steps.firstOrNull() ?: return false
    return steps.all { it.view == first.view && it.vertices == first.vertices &&
        it.adjList == first.adjList && it.adjMatrix == first.adjMatrix }
}

internal val graphRepresentationOptions = listOf(
    RepresentationView.ADJACENCY_LIST to "1. Adjacency List",
    RepresentationView.ADJACENCY_MATRIX to "2. Adjacency Matrix",
    RepresentationView.COMPARISON to "3. Comparison",
)

@Composable
private fun RepresentationViewSelector(
    selectedView: RepresentationView,
    onViewSelected: (RepresentationView) -> Unit
) {
    LinkedListScenarioSelector(
        options = graphRepresentationOptions.map { it.first.name to it.second },
        selected = selectedView.name,
        onSelected = { name -> graphRepresentationOptions.firstOrNull { it.first.name == name }?.first?.let(onViewSelected) }
    )
}

@Composable
private fun GraphRepresentationsVisualizationContent(step: GraphRepresentationsTraceStep, scale: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp * scale),
        modifier = Modifier.padding(horizontal = 8.dp)
    ) {
        when (step.view) {
            RepresentationView.ADJACENCY_LIST -> {
                Surface(
                    color = Color(0xFF13131C),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp * scale),
                        verticalArrangement = Arrangement.spacedBy(6.dp * scale)
                    ) {
                        Text("ADJACENCY LIST (NEIGHBORS):", color = GreenAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        step.adjList.forEach { (vertex, neighbors) ->
                            val isInspected = vertex == step.inspectedVertex
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp * scale)
                            ) {
                                Surface(
                                    color = if (isInspected) Color(0xFF2A1C12) else Color(0xFF1F1F2C),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, if (isInspected) OrangeAccent else CardBorderColor)
                                ) {
                                    Text(
                                        text = "$vertex:",
                                        color = if (isInspected) OrangeAccent else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp * scale, vertical = 4.dp * scale)
                                    )
                                }
                                Text("→ [${neighbors.joinToString(", ")}]", color = BlueAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            RepresentationView.ADJACENCY_MATRIX -> {
                Surface(
                    color = Color(0xFF13131C),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp * scale),
                        verticalArrangement = Arrangement.spacedBy(4.dp * scale)
                    ) {
                        Text("ADJACENCY MATRIX (5x5 GRID):", color = BlueAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)

                        // Column headers
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Text(" ", fontSize = 12.sp, modifier = Modifier.weight(1f))
                            step.vertices.forEach { v ->
                                Text(v, color = OrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                            }
                        }

                        // Matrix rows
                        step.adjMatrix.forEachIndexed { rowIdx, row ->
                            val vLabel = step.vertices[rowIdx]
                            val isInspected = vLabel == step.inspectedVertex
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                                Text(vLabel, color = OrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                                row.forEach { valCell ->
                                    Surface(
                                        color = if (isInspected && valCell == 1) Color(0xFF2A1C12) else if (valCell == 1) Color(0xFF122838) else Color(0xFF181824),
                                        shape = RoundedCornerShape(4.dp),
                                        border = BorderStroke(1.dp, if (isInspected && valCell == 1) OrangeAccent else CardBorderColor),
                                        modifier = Modifier.weight(1f).padding(1.dp * scale)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 4.dp * scale)) {
                                            Text("$valCell", color = if (valCell == 1) BlueAccent else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            RepresentationView.COMPARISON -> {
                Surface(
                    color = Color(0xFF13131C),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp * scale),
                        verticalArrangement = Arrangement.spacedBy(6.dp * scale)
                    ) {
                        Text("DATA STRUCTURE COMPARISON MATRIX:", color = OrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Property", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("Adjacency List", color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.2f))
                            Text("Adjacency Matrix", color = BlueAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.2f))
                        }
                        ComparisonRow("Space", "O(V + E) Optimal", "O(V²) Dense")
                        ComparisonRow("Edge Lookup (u,v)", "O(degree(u))", "O(1) Constant")
                        ComparisonRow("List Neighbors", "O(degree(u))", "O(V) Row Scan")
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonRow(property: String, listVal: String, matrixVal: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(property, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text(listVal, color = GreenAccent, fontSize = 11.sp, modifier = Modifier.weight(1.2f))
        Text(matrixVal, color = BlueAccent, fontSize = 11.sp, modifier = Modifier.weight(1.2f))
    }
}

@Composable
private fun GraphRepresentationsDetailsAndStepsContent(
    step: GraphRepresentationsTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    scale: Float
) {
    GraphR2B5BDetailsColumn(5.dp * scale) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("CURRENT REPRESENTATION", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("Graph G = (V, E)", color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    step.badgeText,
                    color = when (step.view) {
                        RepresentationView.ADJACENCY_LIST -> GreenAccent
                        RepresentationView.ADJACENCY_MATRIX -> BlueAccent
                        RepresentationView.COMPARISON -> OrangeAccent
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        GraphR2B5BStepsCard(
            label = "Steps",
            explanation = step.explanation,
            stepIndex = stepIndex,
            totalSteps = totalSteps,
            isCompleted = stepIndex == totalSteps - 1,
            compact = true
        )
    }
}
