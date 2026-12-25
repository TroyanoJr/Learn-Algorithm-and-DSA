package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

internal fun queueOperation(step: QueueTraceStep): String = when (step.event) {
    QueueTraceEvent.START -> "READY · CAPACITY ${step.capacity}"
    QueueTraceEvent.ENQUEUE -> "ENQUEUED ${step.operationValue}"
    QueueTraceEvent.DEQUEUE -> "DEQUEUED ${step.returnedValue}"
    QueueTraceEvent.PEEK -> "FRONT ${step.returnedValue}"
    QueueTraceEvent.UNDERFLOW, QueueTraceEvent.EMPTY_ACCESS -> "EMPTY ACCESS"
    QueueTraceEvent.OVERFLOW -> "FULL"
    QueueTraceEvent.COMPLETE -> "COMPLETE"
}

@Composable
internal fun QueueVisualizationCard(
    demonstration: QueueDemonstration,
    title: String = "Queue Visualizer"
) {
    val steps = remember(demonstration) { QueueTrace.stepsFor(demonstration) }
    val scenes = remember(steps) { QueueSceneBuilder.buildScenes(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable(demonstration) { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = demonstration)
    val viewportState = rememberVisualizerCanvasState(
        key = demonstration,
        autoFitMaxScale = if (demonstration == QueueDemonstration.IMPLEMENTATIONS) 1f else 1.25f
    )
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open queue visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = queueOperation(step)

        val statusColor = when (step.event) {
            QueueTraceEvent.COMPLETE -> GreenAccent
            QueueTraceEvent.UNDERFLOW, QueueTraceEvent.EMPTY_ACCESS, QueueTraceEvent.OVERFLOW -> RedAccent
            else -> BlueAccent
        }

        VisualizerModal(
            allocationScenarioKey = demonstration,
            title = title,
            statusText = statusText,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            statusSequence = remember(steps) { steps.map(::queueOperation) },
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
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
            visualContent = {
                QueueSceneRenderer(
                    scene = scenes[stepIndex],
                    step = step,
                    sequence = steps,
                    modifier = Modifier.fillMaxSize(),
                    viewportState = viewportState,
                    animateCircularReferences = demonstration == QueueDemonstration.CIRCULAR_BUFFER
                )
            },
            detailsContent = {
                QueueDetailsAndStepsContent(step = step, steps = steps, stepIndex = stepIndex, totalSteps = steps.size, operation = statusText, naturalDetails = demonstration != QueueDemonstration.OPERATIONS)
            }
        )
    }
}

@Composable
private fun QueueVisualizationContent(step: QueueTraceStep, scale: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp * scale)
    ) {
        // Circular Array Slots Row (compact, nicely proportioned cells, fully visible simultaneously without scrolling)
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            step.slots.forEachIndexed { index, value ->
                val isFront = index == step.frontIndex
                val isRear = index == step.nextRearIndex
                val highlighted = index == step.highlightedSlot
                Column(
                    modifier = Modifier.width(56.dp * scale).padding(horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp * scale)
                ) {
                    Text(
                        when {
                            isFront && isRear -> "FRONT/REAR"
                            isFront -> "FRONT"
                            isRear -> "REAR"
                            else -> " "
                        },
                        color = if (isFront) OrangeAccent else BlueAccent,
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                    Surface(
                        color = when {
                            highlighted -> Color(0xFF2A1C12)
                            value != null -> Color(0xFF13233A)
                            else -> Color(0xFF13131C)
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (highlighted) OrangeAccent else CardBorderColor),
                        modifier = Modifier.width(52.dp * scale).height(44.dp * scale)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(value ?: "·", color = if (highlighted) OrangeAccent else TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text("$index", color = TextSecondary, fontSize = 9.sp)
                }
            }
        }

        // Linked Representation (if applicable)
        if (step.representation == QueueRepresentation.ARRAY_AND_LINKED) {
            Text(
                "LINKED NODES · FRONT = ${step.values.firstOrNull() ?: "null"} · REAR = ${step.values.lastOrNull() ?: "null"}",
                color = BlueAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step.values.isEmpty()) {
                    Text("FRONT / REAR = null", color = TextSecondary, fontSize = 10.sp)
                } else {
                    Text("FRONT →", color = OrangeAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    step.values.forEachIndexed { index, value ->
                        Surface(
                            color = if (step.event == QueueTraceEvent.ENQUEUE && index == step.values.lastIndex) Color(0xFF2A1C12) else Color(0xFF13233A),
                            shape = RoundedCornerShape(7.dp), border = BorderStroke(1.dp, CardBorderColor),
                            modifier = Modifier.width(54.dp * scale).height(28.dp * scale)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("$value | next", color = TextPrimary, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(if (index == step.values.lastIndex) "→ null · REAR" else "→", color = BlueAccent, fontSize = 8.sp)
                    }
                }
            }
        }
    }
}

@Composable
internal fun QueueDetailsAndStepsContent(step: QueueTraceStep, steps: List<QueueTraceStep>, stepIndex: Int, totalSteps: Int, operation: String, naturalDetails: Boolean = false) {
    fun details(item: QueueTraceStep) = listOf(
        R2SecondaryDetail("OPERATION RESULT", TextSecondary),
        R2SecondaryDetail(item.returnedValue ?: "—", if (item.returnedValue != null) GreenAccent else TextPrimary, 18.sp),
        R2SecondaryDetail("Logical front → rear: ${item.values.joinToString(prefix = "[", postfix = "]")}", TextPrimary),
        R2SecondaryDetail("size ${item.size} / ${item.capacity}", TextSecondary)
    )
    R1DataStructureDetails(
        enabled = naturalDetails,
        stepKey = stepIndex, stepIndex = stepIndex, totalSteps = totalSteps,
        explanation = step.explanation, operation = operation,
        secondary = details(step),
        sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, queueOperation(it), details(it)) } }
    )
}
