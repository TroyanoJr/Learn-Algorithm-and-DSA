package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle

private val MergeBlueAccent = Color(0xFF38BDF8)
private val MergeOrangeAccent = Color(0xFFFA6E13)
private val MergeGreenAccent = Color(0xFF10B981)
private val MergeTextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun MergeSortFundamentalsVisualizationCard(
    title: String = "Merge Sort Fundamentals"
) {
    val steps = remember { MergeSortFundamentalsTrace.stepsForMerge() }
    val sceneFrames = remember(steps) { MergeSortFundamentalsSceneBuilder.build(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0)
    var transitionEpoch by remember { mutableStateOf(0) }
    val stepIndex = playback.safeStepIndex
    val step = steps[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open merge step visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val structured = mergeFundamentalsStructuredDetails(steps, sceneFrames, stepIndex)
        val statusSequence = remember(steps) { steps.map { item ->
            when (item.event) {
                MergeStepEvent.START -> "READY · MERGING TWO SORTED HALVES"
                MergeStepEvent.COMPARE -> "COMPARING Left[${item.i}] vs Right[${item.j}]"
                MergeStepEvent.TAKE_LEFT -> "TAKING LEFT: ${item.takenVal}"
                MergeStepEvent.TAKE_RIGHT -> "TAKING RIGHT: ${item.takenVal}"
                MergeStepEvent.FLUSH_REMAINING -> "FLUSHING REMAINING: ${item.takenVal}"
                MergeStepEvent.COMPLETE -> "MERGE COMPLETE"
            }
        } }
        val statusColor = when (step.event) {
            MergeStepEvent.COMPLETE -> MergeGreenAccent
            MergeStepEvent.TAKE_LEFT, MergeStepEvent.TAKE_RIGHT -> MergeOrangeAccent
            else -> MergeBlueAccent
        }
        VisualizerModal(
            title = title,
            allocationScenarioKey = sceneFrames,
            structuredDetails = structured,
            statusText = statusSequence[stepIndex],
            statusSequence = statusSequence,
            isCompleted = playback.isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = playback.isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            statusColor = statusColor,
            onReset = { transitionEpoch++; playback.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                transitionEpoch++
                playback.reset()
                isExpanded = false
            },
            visualContent = {
                MergeSortFundamentalsSceneRenderer(
                    frame = sceneFrames[stepIndex],
                    sequence = sceneFrames,
                    modifier = Modifier.fillMaxSize(),
                    transitionEpoch = transitionEpoch
                )
            },
            detailsContent = {
                MergeSortFundamentalsDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size
                )
            }
        )
    }
}

@Composable
internal fun mergeFundamentalsStructuredDetails(
    steps: List<MergeFundamentalsTraceStep>, sceneFrames: List<MergeSortFundamentalsSceneFrame>, stepIndex: Int
): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val widthFrames = remember(steps, base) {
        steps.mapIndexed { index, item ->
            StructuredWidthFrame(
                header = listOf(
                    VisualizerEssentialText("CURRENT OPERATION", base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(item.badgeText, base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("Merge Step: O(N) Linear Time", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)))
                ),
                card = listOf(
                    VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${index + 1} / ${steps.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(item.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
                )
            )
        }
    }
    val compatible = remember(steps, sceneFrames) {
        steps.size == sceneFrames.size && steps.indices.all { sceneFrames[it].step == steps[it] }
    }
    val measuredWidths = rememberStructuredMinimumWidths(widthFrames)
    val minimumWidths = if (compatible) measuredWidths else emptyMap()
    return VisualizerStructuredDetails(sceneFrames, steps.size, stepIndex, minimumWidths) { index, mode, _ ->
        MergeSortFundamentalsDetailsAndStepsContent(steps[index], index, steps.size, mode)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MergeSortFundamentalsDetailsAndStepsContent(
    step: MergeFundamentalsTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(structuredDetailsSpacing(cardDensity))) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(2.dp)) {
                Text("CURRENT OPERATION", color = MergeTextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(
                    step.badgeText,
                    color = when (step.event) {
                        MergeStepEvent.COMPLETE -> MergeGreenAccent
                        MergeStepEvent.TAKE_LEFT, MergeStepEvent.TAKE_RIGHT -> MergeOrangeAccent
                        else -> MergeBlueAccent
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Text("Merge Step: O(N) Linear Time", color = MergeGreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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
