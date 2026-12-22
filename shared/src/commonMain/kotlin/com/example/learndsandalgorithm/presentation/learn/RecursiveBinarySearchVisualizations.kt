package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun RecursiveBinarySearchVisualizationCard(
    title: String = "Recursive Binary Search"
) {
    val steps = RecursiveBinarySearchTrace.stepsForSearch()
    val sceneFrames = remember(steps) { RecursiveBinarySearchSceneBuilder.build(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0
    )
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open binary search visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val structured = recursiveBinarySearchStructuredDetails(steps, sceneFrames, stepIndex)
        val statusSequence = remember(steps) { steps.map { item ->
            when (item.event) {
                BinarySearchEvent.START -> "READY · TARGET = ${item.target}"
                BinarySearchEvent.CALL_ENTER -> "CALL DEPTH ${item.callDepth} · [${item.left}..${item.right}]"
                BinarySearchEvent.CALCULATE_MID -> "MID = INDEX ${item.mid}"
                BinarySearchEvent.COMPARE_TARGET -> "COMPARE arr[${item.mid}] WITH TARGET"
                BinarySearchEvent.RECURSE_LEFT -> "RECURSE LEFT"
                BinarySearchEvent.RECURSE_RIGHT -> "RECURSE RIGHT"
                BinarySearchEvent.TARGET_FOUND -> "MATCH FOUND AT INDEX ${item.resultIndex}"
                BinarySearchEvent.TARGET_NOT_FOUND -> "EMPTY RANGE · TARGET ABSENT"
                BinarySearchEvent.RETURN -> if (item.isTerminal) "RESULT RETURNED TO INITIAL CALLER" else "RETURN FROM CALL #${item.returnedCall?.callId}"
            }
        } }
        val statusText = statusSequence[stepIndex]

        val statusColor = when (step.event) {
            BinarySearchEvent.TARGET_FOUND -> GreenAccent
            BinarySearchEvent.TARGET_NOT_FOUND -> RedAccent
            BinarySearchEvent.RETURN -> if (step.returnValue == -1) RedAccent else GreenAccent
            BinarySearchEvent.CALCULATE_MID -> OrangeAccent
            BinarySearchEvent.COMPARE_TARGET -> OrangeAccent
            else -> BlueAccent
        }

        VisualizerModal(
            title = title,
            allocationScenarioKey = sceneFrames,
            structuredDetails = structured,
            statusText = statusText,
            statusSequence = statusSequence,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            statusColor = statusColor,
            onReset = { playback.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                isExpanded = false
            },
            visualContent = {
                RecursiveBinarySearchSceneRenderer(
                    frame = sceneFrames[stepIndex],
                    sequence = sceneFrames,
                    modifier = Modifier.fillMaxSize()
                )
            },
            detailsContent = {
                RecursiveBinarySearchDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    scale = 1f
                )
            }
        )
    }
}

@Composable
internal fun recursiveBinarySearchStructuredDetails(
    steps: List<BinarySearchTraceStep>, scenes: List<RecursiveBinarySearchSceneFrame>, stepIndex: Int
): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val frames = remember(steps, base) {
        steps.mapIndexed { index, step ->
            StructuredWidthFrame(
                header = listOf(
                    VisualizerEssentialText("CURRENT OPERATION", base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.badgeText, base.merge(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("Time: O(log N)", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("Recursive space: O(log N)", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)))
                ),
                card = listOf(
                    VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${index + 1} / ${steps.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
                )
            )
        }
    }
    val compatible = remember(steps, scenes) { RecursiveBinarySearchSceneBuilder.build(steps) == scenes }
    val measuredWidths = rememberStructuredMinimumWidths(frames)
    val minimumWidths = if (compatible) measuredWidths else emptyMap()
    return VisualizerStructuredDetails(scenes, steps.size, stepIndex, minimumWidths) { index, mode, _ ->
        RecursiveBinarySearchDetailsAndStepsContent(steps[index], index, steps.size, 1f, mode)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecursiveBinarySearchDetailsAndStepsContent(
    step: BinarySearchTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    scale: Float,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(structuredDetailsSpacing(cardDensity) * scale)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("CURRENT OPERATION", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    step.badgeText,
                    color = when (step.event) {
                        BinarySearchEvent.TARGET_FOUND -> GreenAccent
                        BinarySearchEvent.TARGET_NOT_FOUND -> RedAccent
                        BinarySearchEvent.RETURN -> if (step.returnValue == -1) RedAccent else GreenAccent
                        BinarySearchEvent.CALCULATE_MID -> OrangeAccent
                        BinarySearchEvent.COMPARE_TARGET -> OrangeAccent
                        else -> BlueAccent
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Time: O(log N)", color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text("Recursive space: O(log N)", color = BlueAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        StepsCard(
            label = "Steps",
            explanation = step.explanation,
            stepIndex = stepIndex,
            totalSteps = totalSteps,
            isCompleted = stepIndex == totalSteps - 1,
            cardDensity = cardDensity
        )
    }
}
