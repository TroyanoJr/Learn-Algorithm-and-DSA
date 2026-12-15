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

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)

private val ComponentCycleTopic.displayName: String
    get() = when (this) {
        ComponentCycleTopic.CONNECTED_COMPONENTS -> "Connected Components"
        ComponentCycleTopic.UNDIRECTED_CYCLE -> "Undirected Cycle"
        ComponentCycleTopic.DIRECTED_CYCLE -> "Directed Cycle"
    }
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun GraphComponentsCycleVisualizationCard(
    title: String = "Connected Components and Cycle Detection"
) {
    var selectedTopic by rememberSaveable { mutableStateOf(ComponentCycleTopic.CONNECTED_COMPONENTS) }
    val steps = remember(selectedTopic) { GraphComponentsCycleTrace.stepsForTopic(selectedTopic) }
    val scenes = remember(steps) { GraphSceneBuilder.buildComponentsCycleScenes(steps) }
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
        ArrayWindowButton(text = "Open components & cycle visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = when (step.topic) {
            ComponentCycleTopic.CONNECTED_COMPONENTS -> "CONNECTED COMPONENTS DISCOVERY"
            ComponentCycleTopic.UNDIRECTED_CYCLE -> if (step.cycleDetected) "UNDIRECTED CYCLE DETECTED!" else "UNDIRECTED CYCLE CHECK"
            ComponentCycleTopic.DIRECTED_CYCLE -> if (step.cycleDetected) "DIRECTED BACK-EDGE CYCLE DETECTED!" else "DIRECTED CYCLE CHECK"
        }

        val statusColor = when {
            step.cycleDetected -> RedAccent
            step.topic == ComponentCycleTopic.CONNECTED_COMPONENTS -> GreenAccent
            else -> BlueAccent
        }

        VisualizerModal(
            title = title,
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
                ComponentTopicSelector(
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
                GraphSceneRenderer(scene = scene, modifier = Modifier.fillMaxSize(), viewportKey = selectedTopic, viewportState = viewportState)
            },
            detailsContent = {
                GraphComponentsCycleDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    allExplanations = steps.map { it.explanation },
                    scale = 1f
                )
            }
        )
    }
}

@Composable
private fun ComponentTopicSelector(
    selectedTopic: ComponentCycleTopic,
    onTopicSelected: (ComponentCycleTopic) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = 6.dp)
    ) {
        listOf(
            ComponentCycleTopic.CONNECTED_COMPONENTS to "1. Connected Components",
            ComponentCycleTopic.UNDIRECTED_CYCLE to "2. Undirected Cycle",
            ComponentCycleTopic.DIRECTED_CYCLE to "3. Directed Cycle"
        ).forEach { (topic, label) ->
            val isSelected = selectedTopic == topic
            Surface(
                color = if (isSelected) Color(0xFF2A1C12) else Color(0xFF22222E),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, if (isSelected) OrangeAccent else CardBorderColor),
                modifier = Modifier
                    .heightIn(min = 36.dp)
                    .clickable { onTopicSelected(topic) }
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) OrangeAccent else TextSecondary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun GraphComponentsCycleDetailsAndStepsContent(
    step: ComponentCycleTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    allExplanations: List<String>,
    scale: Float
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(
            if (step.topic == ComponentCycleTopic.CONNECTED_COMPONENTS) 0.dp else 3.dp * scale
        )
    ) {
                Column(verticalArrangement = Arrangement.spacedBy(
                    if (step.topic == ComponentCycleTopic.CONNECTED_COMPONENTS) 0.dp else 2.dp
                )) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("CURRENT CHECK", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(step.topic.displayName, color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(step.badgeText, color = if (step.cycleDetected) RedAccent else GreenAccent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text("Outer Loop: O(V + E)", color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }

                GraphStepsCard(
                    label = "Steps",
                    explanation = step.explanation,
                    allExplanations = allExplanations,
                    stepIndex = stepIndex,
                    totalSteps = totalSteps,
                    isCompleted = stepIndex == totalSteps - 1
                )

                if (step.topic == ComponentCycleTopic.CONNECTED_COMPONENTS) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("Components Found: ${step.components.size}", color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("Vertex F is isolated.", color = TextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    }
                    Text("UNDIRECTED COMPONENTS ({AB, BC}, {DE}, {F})", color = TextSecondary, fontSize = 10.sp)
                } else if (step.cycleDetected) {
                    Surface(
                        color = Color(0xFF211519),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.fillMaxWidth().padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("CYCLE DETECTED", color = RedAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            step.cycleEdges?.let { edge ->
                                Text("CYCLE DETECTED AT EDGE ${edge.first}-${edge.second}", color = RedAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Text("TRIANGLE GRAPH {A, B, C}", color = TextSecondary, fontSize = 10.sp)
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                        Text("Checking cycle invariant...", color = BlueAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("TRIANGLE GRAPH {A, B, C}", color = TextSecondary, fontSize = 10.sp, modifier = Modifier.weight(1f))
                    }
                }
    }
}
