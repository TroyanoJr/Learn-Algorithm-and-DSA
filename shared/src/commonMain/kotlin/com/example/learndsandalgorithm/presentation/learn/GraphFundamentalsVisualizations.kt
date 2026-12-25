package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun GraphFundamentalsVisualizationCard(
    title: String = "Graph Fundamentals and Terminology"
) {
    var selectedTopic by rememberSaveable { mutableStateOf(GraphConceptTopic.VERTICES_AND_EDGES) }
    val steps = remember(selectedTopic) { GraphFundamentalsTrace.stepsForTopic(selectedTopic) }
    val scenes = remember(steps) { GraphSceneBuilder.buildFundamentalsScenes(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0,
        key = selectedTopic
    )
    val viewportState = rememberVisualizerCanvasState(key = selectedTopic)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]
    val scene = scenes[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open graph terminology visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = when (step.topic) {
            GraphConceptTopic.VERTICES_AND_EDGES -> "VERTICES (V) & EDGES (E)"
            GraphConceptTopic.DIRECTED_VS_UNDIRECTED -> "DIRECTED VS UNDIRECTED"
            GraphConceptTopic.VERTEX_DEGREE -> "VERTEX DEGREE"
            GraphConceptTopic.PATHS_AND_CYCLES -> "PATHS & CYCLES"
            GraphConceptTopic.CONNECTEDNESS -> "GRAPH CONNECTEDNESS"
        }

        val statusColor = when (step.topic) {
            GraphConceptTopic.VERTICES_AND_EDGES, GraphConceptTopic.CONNECTEDNESS -> GreenAccent
            GraphConceptTopic.PATHS_AND_CYCLES -> OrangeAccent
            else -> BlueAccent
        }

        // The probe subcompositions may outlive a scenario switch until the next measure.
        // Keep their composable callbacks scoped to the original trace, not the next one.
        val structured = key(selectedTopic) {
            graphR2B5BStructuredDetails(steps, stepIndex, scenes,
                badge = { it.badgeText }, explanation = { it.explanation }, badgeSize = 15,
                sceneFits = rememberGraphCandidateSceneFit(scenes, GraphSceneLayout.MIN_CLEARANCE_DP),
                extraWidth = { item ->
                    maxOf(row(naturalText("CURRENT CONCEPT", 9), text("Graph Topology G=(V,E)", 10), gap = 8f),
                        inset(text("GRAPH TOPOLOGY: V = {A, B, C, D, E}; E = {AB, AC, BD, CD, DE}; Vertices = 5, Edges = 5", 11), 3f))
                }) { i, _ ->
                GraphFundamentalsDetailsAndStepsContent(steps[i], i, steps.size, 1f)
            }
        }

        VisualizerModal(
            structuredDetails = structured,
            title = title,
            allocationScenarioKey = selectedTopic,
            statusText = statusText,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 0.65f,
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
                GraphTopicSelector(
                    selectedTopic = selectedTopic,
                    onTopicSelected = { newTopic ->
                        if (newTopic != selectedTopic) {
                            playback.reset()
                            selectedTopic = newTopic
                        }
                    }
                )
            },
            visualContent = {
                GraphSceneRenderer(scene = scene, modifier = Modifier.fillMaxSize(), viewportKey = selectedTopic, viewportState = viewportState, sequence = scenes)
            },
            detailsContent = {
                GraphFundamentalsDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    scale = 1f
                )
            }
        )
    }
}

internal val graphFundamentalsOptions = listOf(
    GraphConceptTopic.VERTICES_AND_EDGES to "1. Vertices & Edges",
    GraphConceptTopic.DIRECTED_VS_UNDIRECTED to "2. Directed vs Undirected",
    GraphConceptTopic.VERTEX_DEGREE to "3. Degree",
    GraphConceptTopic.PATHS_AND_CYCLES to "4. Paths & Cycles",
    GraphConceptTopic.CONNECTEDNESS to "5. Connectedness",
)

@Composable
private fun GraphTopicSelector(
    selectedTopic: GraphConceptTopic,
    onTopicSelected: (GraphConceptTopic) -> Unit
) {
    LinkedListScenarioSelector(
        options = graphFundamentalsOptions.map { it.first.name to it.second },
        selected = selectedTopic.name,
        onSelected = { name -> graphFundamentalsOptions.firstOrNull { it.first.name == name }?.first?.let(onTopicSelected) }
    )
}

@Composable
private fun GraphFundamentalsDetailsAndStepsContent(
    step: GraphFundamentalsTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    scale: Float
) {
    GraphR2B5BDetailsColumn(2.dp * scale) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("CURRENT CONCEPT", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text("Graph Topology G=(V,E)", color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    step.badgeText,
                    color = when (step.topic) {
                        GraphConceptTopic.VERTICES_AND_EDGES, GraphConceptTopic.CONNECTEDNESS -> GreenAccent
                        GraphConceptTopic.PATHS_AND_CYCLES -> OrangeAccent
                        else -> BlueAccent
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            GraphR2B5BStepsCard(
                label = "Steps",
                explanation = step.explanation,
                stepIndex = stepIndex,
                totalSteps = totalSteps,
                isCompleted = stepIndex == totalSteps - 1,
                compact = true
            )

            GraphFundamentalsInfo(
                "GRAPH TOPOLOGY: V = {A, B, C, D, E}; E = {AB, AC, BD, CD, DE}; Vertices = 5, Edges = 5"
            )
    }
}

@Composable
private fun GraphFundamentalsInfo(text: String, modifier: Modifier = Modifier) {
    Surface(color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp), modifier = modifier.fillMaxWidth()) {
        Text(text, color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().padding(3.dp))
    }
}
