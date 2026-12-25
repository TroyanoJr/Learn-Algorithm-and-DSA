package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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

private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun GraphUnweightedShortestPathVisualizationCard(
    title: String = "Shortest Paths in Unweighted Graphs"
) {
    val steps = remember { GraphUnweightedShortestPathTrace.stepsForShortestPath() }
    val scenes = remember(steps) { GraphSceneBuilder.buildShortestPathScenes(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0
    )
    val viewportState = rememberVisualizerCanvasState()
    var transitionEpoch by remember { mutableStateOf(0) }
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]
    val scene = scenes[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open unweighted shortest path visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusSequence = remember(steps) { steps.map { item ->
            when (item.event) {
                ShortestPathEvent.START -> "BFS SHORTEST PATH · SOURCE ${item.source} TO ${item.target}"
                ShortestPathEvent.DEQUEUE_AND_UPDATE_DIST -> "PROCESSED VERTEX ${item.currentVertex}"
                ShortestPathEvent.RECONSTRUCT_PATH -> "RECONSTRUCTING PATH VIA PREDECESSORS"
                ShortestPathEvent.PATH_COMPLETE -> "SHORTEST PATH COMPLETE"
            }
        } }
        val statusText = statusSequence[stepIndex]

        val statusColor = when (step.event) {
            ShortestPathEvent.PATH_COMPLETE -> GreenAccent
            ShortestPathEvent.RECONSTRUCT_PATH -> OrangeAccent
            else -> BlueAccent
        }

        val structured = graphR2B5BStructuredDetails(steps, stepIndex, scenes,
            badge = { it.badgeText }, explanation = { it.explanation }, badgeSize = 12,
            sceneFits = rememberGraphCandidateSceneFit(scenes, GraphSceneLayout.MIN_CLEARANCE_DP),
            extraWidth = { item ->
                val cells = item.distances.map { (v, d) -> inset(inset(maxOf(text("$v: ${d ?: "∞"}", 11), text("pred: ${item.predecessors[v] ?: "—"}", 10, false)), 1.5f), 1f) }
                maxOf(text("CURRENT STEP · Fewest Edges: O(V + E)", 10), text("QUEUE (FRONT → REAR):", 11),
                    text("DISTANCE & PREDECESSOR TABLE:", 10), equal(*cells.toIntArray()),
                    text(item.reconstructionBackwards?.let { "BACKWARD CHAIN: ${it.joinToString(" → ")}" } ?: "Empty", 11),
                    text(item.reconstructedPath?.let { "RECONSTRUCTED SHORTEST PATH: ${it.joinToString(" - ")}" } ?: "Empty", 11))
            }) { i, trial ->
            GraphUnweightedShortestPathDetailsAndStepsContent(steps[i], i, steps.size, GraphTransitionFrame(i, if (trial) 0 else transitionEpoch), animateChanges = !trial)
        }

        VisualizerModal(
            structuredDetails = structured,
            compactGraphChrome = true,
            title = title,
            allocationScenarioKey = Unit,
            statusText = statusText,
            statusSequence = statusSequence,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 0.55f,
            statusColor = statusColor,
            onReset = { transitionEpoch++; playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                transitionEpoch++
                playback.reset()
                viewportState.reset()
                isExpanded = false
            },
            visualContent = {
                GraphSceneRenderer(scene = scene, modifier = Modifier.fillMaxSize(), viewportState = viewportState, sequence = scenes,
                    r2b5Motions = graphR2B5ShortestMotion(steps.getOrNull(stepIndex - 1), step),
                    r2b5Frame = GraphTransitionFrame(stepIndex, transitionEpoch))
            },
            detailsScrollable = false,
            detailsContent = {
                GraphUnweightedShortestPathDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    frame = GraphTransitionFrame(stepIndex, transitionEpoch)
                )
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GraphUnweightedShortestPathDetailsAndStepsContent(
    step: UnweightedShortestPathTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    frame: GraphTransitionFrame,
    cardDensity: DetailsDensity = DetailsDensity.COMPACT,
    animateChanges: Boolean = true
) {
    GraphR2B5BDetailsColumn(2.dp) {
        Text("CURRENT STEP · Fewest Edges: O(V + E)", color = TextSecondary, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            step.badgeText,
            color = when (step.event) {
                ShortestPathEvent.PATH_COMPLETE -> GreenAccent
                ShortestPathEvent.RECONSTRUCT_PATH -> OrangeAccent
                else -> BlueAccent
            },
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold
        )
        GraphR2B5BStepsCard(
            label = "Steps", explanation = step.explanation, stepIndex = stepIndex,
            totalSteps = totalSteps, isCompleted = stepIndex == totalSteps - 1, compact = true, cardDensity = cardDensity
        )
        val queueMotion = if (animateChanges) rememberGraphSequenceMotion(step.queue, frame) else emptySet<Int>() to 1f
        FlowRow(
            modifier = Modifier.fillMaxWidth().let { if (animateChanges) it.graphChangeHighlight(step.queue, frame) else it },
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("QUEUE (FRONT → REAR):", color = BlueAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
            if (step.queue.isEmpty()) {
                Text("Empty", color = BlueAccent, fontSize = 11.sp, lineHeight = 14.sp)
            } else {
                step.queue.forEachIndexed { index, item ->
                    Text(if (index < step.queue.lastIndex) "$item →" else item,
                        color = BlueAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = if (animateChanges) Modifier.graphInsertedItem(index, queueMotion) else Modifier)
                }
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("DISTANCE & PREDECESSOR TABLE:", color = BlueAccent, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    step.distances.forEach { (vertex, distance) ->
                        val predecessor = step.predecessors[vertex] ?: "—"
                        val isCurrent = vertex == step.currentVertex
                        Surface(
                            color = if (isCurrent) Color(0xFF2A1C12) else Color(0xFF181824),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (isCurrent) OrangeAccent else Color(0xFF262634)),
                            modifier = Modifier.weight(1f).padding(horizontal = 1.dp).let {
                                if (animateChanges) it.graphChangeHighlight(distance to predecessor, frame) else it
                            }
                        ) {
                            Column(Modifier.padding(horizontal = 1.5.dp, vertical = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("$vertex: ${distance ?: "∞"}", color = GreenAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                                Text("pred: $predecessor", color = BlueAccent, fontSize = 10.sp, lineHeight = 13.sp)
                            }
                        }
                    }
                }
        }
        step.reconstructionBackwards?.let { chain ->
            Text("BACKWARD CHAIN: ${chain.joinToString(" → ")}", color = OrangeAccent,
                fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                modifier = if (animateChanges) Modifier.graphChangeHighlight(chain, frame) else Modifier)
        }
        step.reconstructedPath?.let { path ->
            Text("RECONSTRUCTED SHORTEST PATH: ${path.joinToString(" - ")}", color = GreenAccent,
                fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                modifier = if (animateChanges) Modifier.graphChangeHighlight(path, frame) else Modifier)
        }
    }
}
