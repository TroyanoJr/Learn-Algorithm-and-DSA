package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun FractionalKnapsackVisualizationCard(title: String = "Fractional Knapsack") {
    val steps = remember { FractionalKnapsackTrace.createTrace() }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0)
    val presentation = remember(steps) { DedicatedFractionalKnapsackSceneBuilder.build(steps) }
    val stepIndex = playback.safeStepIndex
    val frame = presentation.frames[stepIndex]
    val step = frame.step
    val tone = when (step.status) {
        FractionalKnapsackStatus.TAKE_FULL, FractionalKnapsackStatus.TAKE_FRACTION, FractionalKnapsackStatus.FINISHED -> GreedySceneTone.SELECTED
        FractionalKnapsackStatus.EVALUATING, FractionalKnapsackStatus.SORTED -> GreedySceneTone.ACTIVE
        else -> GreedySceneTone.ACCENT
    }
    val statusText = fractionalKnapsackStatusText(step)
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    if (!autoExpand) ArrayWindowButton(text = "Open fractional knapsack visualizer") { expanded = true }
    if (expanded) {
        val structured = fractionalKnapsackStructuredDetails(steps, presentation, stepIndex)
        VisualizerModal(
            title = title,
            allocationScenarioKey = presentation,
            structuredDetails = structured,
            statusText = statusText,
            statusSequence = remember(steps) { steps.map(::fractionalKnapsackStatusText) },
            isCompleted = playback.isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = playback.isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            statusColor = when (tone) {
                GreedySceneTone.SELECTED -> Color(0xFF10B981)
                GreedySceneTone.REJECTED -> Color(0xFFEF4444)
                GreedySceneTone.ACCENT -> Color(0xFF38BDF8)
                else -> Color(0xFFFA6E13)
            },
            onReset = { playback.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = { playback.reset(); expanded = false },
            visualContent = { FractionalKnapsackSceneRenderer(presentation, frame) },
            detailsContent = {
                FractionalKnapsackDetails(step, tone, stepIndex, steps.size, playback.isCompleted)
            }
        )
    }
}

@Composable
internal fun fractionalKnapsackStructuredDetails(
    steps: List<FractionalKnapsackStep>, presentation: FractionalKnapsackScenePresentation, stepIndex: Int
): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val frames = remember(steps, base) {
        steps.mapIndexed { index, step ->
            StructuredWidthFrame(
                header = listOf(
                    VisualizerEssentialText("GREEDY DECISION", base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.badgeText, base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("Complexity: O(N log N)", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)))
                ),
                card = listOf(
                    VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${index + 1} / ${steps.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
                )
            )
        }
    }
    val compatible = remember(steps, presentation) {
        steps.size == presentation.frames.size && steps.indices.all { presentation.frames[it].step == steps[it] }
    }
    val measuredWidths = rememberStructuredMinimumWidths(frames)
    val minimumWidths = if (compatible) measuredWidths else emptyMap()
    val sceneFitCache = remember(presentation, density, measurer) { mutableMapOf<Pair<Int, Int>, Float>() }
    val sceneFits: (Int, Int, VisualizerSceneRequirements, Float) -> Boolean = { width, height, reference, scale ->
        if (width <= 0 || height <= 0 || !scale.isFinite() || scale <= 0f) false else {
            val fit = sceneFitCache.getOrPut(width to height) {
                val layout = fractionalKnapsackMeasuredLayout(presentation, width / scale, height / scale, measurer, density)
                val contentWidth = layout.width * scale
                val contentHeight = layout.height * scale
                if (!contentWidth.isFinite() || !contentHeight.isFinite() || contentWidth <= 0f || contentHeight <= 0f ||
                    contentWidth >= Int.MAX_VALUE.toFloat() || contentHeight >= Int.MAX_VALUE.toFloat()) -1f
                else minOf(1f, width.toFloat() / contentWidth.roundToInt().coerceAtLeast(1),
                    height.toFloat() / contentHeight.roundToInt().coerceAtLeast(1))
            }
            fit >= reference.automaticFitScale
        }
    }
    return VisualizerStructuredDetails(presentation, steps.size, stepIndex, minimumWidths, sceneFits = sceneFits) { index, mode, _ ->
        val step = steps[index]
        val tone = when (step.status) {
            FractionalKnapsackStatus.TAKE_FULL, FractionalKnapsackStatus.TAKE_FRACTION, FractionalKnapsackStatus.FINISHED -> GreedySceneTone.SELECTED
            FractionalKnapsackStatus.EVALUATING, FractionalKnapsackStatus.SORTED -> GreedySceneTone.ACTIVE
            else -> GreedySceneTone.ACCENT
        }
        FractionalKnapsackDetails(step, tone, index, steps.size, index == steps.lastIndex, mode)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FractionalKnapsackDetails(
    step: FractionalKnapsackStep, tone: GreedySceneTone, stepIndex: Int, totalSteps: Int, isCompleted: Boolean,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL
) {
    val decisionGap = when (cardDensity) {
        DetailsDensity.NORMAL -> 3.dp
        DetailsDensity.COMPACT -> 2.dp
        DetailsDensity.VERY_COMPACT -> 1.dp
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(structuredDetailsSpacing(cardDensity))) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(decisionGap),
            verticalArrangement = Arrangement.spacedBy(decisionGap), itemVerticalAlignment = Alignment.CenterVertically) {
            Text("GREEDY DECISION", color = Color(0xFF9CA3AF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(step.badgeText, color = if (tone == GreedySceneTone.SELECTED) Color(0xFF10B981) else Color(0xFFFA6E13),
                fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("Complexity: O(N log N)", color = Color(0xFF10B981), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        StepsCard("Steps", step.explanation, stepIndex, totalSteps, isCompleted = isCompleted, cardDensity = cardDensity)
    }
}

internal fun fractionalKnapsackStatusText(step: FractionalKnapsackStep): String =
    when (step.status) {
        FractionalKnapsackStatus.INIT -> "FRACTIONAL KNAPSACK: CAPACITY " + formatGreedyDecimal(step.capacity)
        FractionalKnapsackStatus.SORTED -> "SORTED ITEMS BY VALUE/WEIGHT RATIO"
        FractionalKnapsackStatus.EVALUATING -> "EVALUATING ITEM " + step.currentItem?.name
        FractionalKnapsackStatus.TAKE_FULL -> "TAKEN 100% OF " + step.currentItem?.name
        FractionalKnapsackStatus.TAKE_FRACTION -> "TAKEN FRACTION OF " + step.currentItem?.name
        FractionalKnapsackStatus.FINISHED -> if (step.remainingCapacity <= 0.0) {
            "KNAPSACK FILLED · TOTAL VALUE " + formatGreedyDecimal(step.totalValue)
        } else {
            "SELECTION COMPLETE · TOTAL VALUE " + formatGreedyDecimal(step.totalValue)
        }
    }
