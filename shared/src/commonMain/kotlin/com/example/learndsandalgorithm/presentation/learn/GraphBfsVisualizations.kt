package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
internal fun GraphBfsVisualizationCard(
    title: String = "Breadth-First Search (BFS)"
) {
    val steps = remember { GraphBfsTrace.stepsForBfs() }
    val scenes = remember(steps) { GraphSceneBuilder.buildBfsScenes(steps) }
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
        ArrayWindowButton(text = "Open BFS visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusSequence = remember(steps) { steps.map { item ->
            when (item.event) {
                BfsStepEvent.START -> "BFS START · ENQUEUED A"
                BfsStepEvent.DEQUEUE_VERTEX -> "DEQUEUED VERTEX ${item.currentVertex}"
                BfsStepEvent.ENQUEUE_NEIGHBORS -> "ENQUEUED UNVISITED NEIGHBORS"
                BfsStepEvent.BFS_COMPLETE -> "BFS TRAVERSAL COMPLETE"
            }
        } }
        val statusText = statusSequence[stepIndex]

        val statusColor = when (step.event) {
            BfsStepEvent.BFS_COMPLETE -> GreenAccent
            BfsStepEvent.DEQUEUE_VERTEX -> OrangeAccent
            else -> BlueAccent
        }

        val structured = graphR2B5BStructuredDetails(steps, stepIndex, scenes,
            badge = { it.badgeText }, explanation = { it.explanation }, badgeSize = 15,
            sceneFits = rememberGraphCandidateSceneFit(scenes, GraphSceneLayout.MIN_CLEARANCE_DP),
            extraWidth = { item ->
                val set = item.visited.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "Empty"
                val order = item.visited.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "Empty"
                maxOf(row(naturalText("CURRENT BFS STEP", 10), text("Complexity: O(V + E) · O(V) space", 10)),
                    equal(queue("QUEUE (FRONT → REAR):", item.queue),
                        inset(maxOf(text("VISITED SET / DISCOVERY ORDER", 10), text("Set: $set", 11, false), text("Order: $order", 11, false)), 3f), gap = 4f))
            }) { i, trial ->
            GraphBfsDetailsAndStepsContent(steps[i], i, steps.size, GraphTransitionFrame(i, if (trial) 0 else transitionEpoch), 1f, animateChanges = !trial)
        }

        VisualizerModal(
            structuredDetails = structured,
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
            detailsScrollable = false,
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
                    r2b5Motions = graphR2B5BfsMotion(steps.getOrNull(stepIndex - 1), step),
                    r2b5Frame = GraphTransitionFrame(stepIndex, transitionEpoch))
            },
            detailsContent = {
                GraphBfsDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    frame = GraphTransitionFrame(stepIndex, transitionEpoch),
                    scale = 1f
                )
            }
        )
    }
}

@Composable
internal fun GraphBfsDetailsAndStepsContent(
    step: GraphBfsTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    frame: GraphTransitionFrame,
    scale: Float,
    animateChanges: Boolean = true
) {
    GraphR2B5BDetailsColumn(2.dp * scale) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("CURRENT BFS STEP", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Complexity: O(V + E) · O(V) space", color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            Text(step.badgeText, color = when (step.event) {
                BfsStepEvent.BFS_COMPLETE -> GreenAccent
                BfsStepEvent.DEQUEUE_VERTEX -> OrangeAccent
                else -> BlueAccent
            }, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        GraphR2B5BStepsCard(
            label = "Steps", explanation = step.explanation, stepIndex = stepIndex,
            totalSteps = totalSteps, isCompleted = stepIndex == totalSteps - 1, compact = true
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) { GraphQueueRow(items = step.queue, title = "QUEUE (FRONT → REAR):", frame = frame, animateChanges = animateChanges, compactInsets = true) }
            GraphBfsVisitedPanel(step.visited, frame, Modifier.weight(1f), animateChanges)
        }
    }
}

@Composable
private fun GraphBfsVisitedPanel(visited: List<String>, frame: GraphTransitionFrame, modifier: Modifier = Modifier, animateChanges: Boolean = true) {
    val set = visited.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "Empty"
    val order = visited.takeIf { it.isNotEmpty() }?.joinToString(" → ") ?: "Empty"
    val surfaceModifier = if (animateChanges) modifier.fillMaxWidth().graphChangeHighlight(visited, frame) else modifier.fillMaxWidth()
    Surface(color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp), modifier = surfaceModifier) {
        Column(Modifier.fillMaxWidth().padding(3.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("VISITED SET / DISCOVERY ORDER", color = BlueAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("Set: $set", color = Color.White, fontSize = 11.sp)
            Text("Order: $order", color = Color.White, fontSize = 11.sp)
        }
    }
}
