package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

internal data class RecursionTheorySection(val heading: String, val body: String, val headingColor: Color, val bodyColor: Color)

internal val recursionTheorySections = listOf(
    RecursionTheorySection("ITERATION · O(1)",
        "Reuses the accumulator and loop index.", GreenAccent, TextPrimary),
    RecursionTheorySection("RECURSION · O(N)",
        "Active calls allocate stack frames, released on return.", OrangeAccent, TextPrimary),
    RecursionTheorySection("RESULT",
        "Same sum, different memory.", GreenAccent, TextPrimary),
    RecursionTheorySection("JVM NOTE",
        "No general tail-call optimization; frames remain until return.", BlueAccent, TextSecondary)
)

internal fun recursionInlineTheoryText(section: RecursionTheorySection): AnnotatedString = buildAnnotatedString {
    pushStyle(SpanStyle(color = section.headingColor, fontWeight = FontWeight.Bold))
    append(section.heading)
    pop()
    append("  ")
    pushStyle(SpanStyle(color = section.bodyColor))
    append(section.body)
    pop()
}

internal fun recursionUseInlineTheory(available: Int, normal: Int?, inline: Int?): Boolean =
    available >= 0 && normal != null && inline != null && normal >= 0 && inline >= 0 && normal > available && inline <= available

internal data class RecursionTradeoffsDetailsAllocation(
    val stepsHeightDp: Float,
    val theoryHeightDp: Float,
    val gapDp: Float,
    val completeStepsFit: Boolean,
    val hasUsableTheoryHeader: Boolean
)

/**
 * Reserves the full measured Steps height first. If the bounded details viewport cannot contain
 * Steps plus the theory heading, Theory yields its space; the Steps surface marks the physical
 * constraint and recommends expanding or rotating the visualizer. Supporting a complete Steps
 * card when it exceeds the viewport would require more height from the owning modal.
 */
internal fun recursionTradeoffsDetailsAllocation(
    availableHeightDp: Float,
    requiredStepsHeightDp: Float,
    preferredGapDp: Float = 8f,
    minimumTheoryHeaderHeightDp: Float = 40f
): RecursionTradeoffsDetailsAllocation {
    val available = availableHeightDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val steps = requiredStepsHeightDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val preferredGap = preferredGapDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val minimumTheory = minimumTheoryHeaderHeightDp.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    val gap = if (available - steps >= minimumTheory + preferredGap) preferredGap else 0f
    val theoryHeight = (available - steps - gap).coerceAtLeast(0f)
    return RecursionTradeoffsDetailsAllocation(
        stepsHeightDp = steps,
        theoryHeightDp = theoryHeight,
        gapDp = gap,
        completeStepsFit = steps <= available,
        hasUsableTheoryHeader = theoryHeight >= minimumTheory
    )
}

internal fun stableRecursionTradeoffsStepsHeightPx(
    headerHeightPx: Int,
    wrappedBodyHeightsPx: List<Int>,
    verticalPaddingPx: Int,
    headerBodyGapPx: Int
): Int = (
    verticalPaddingPx.coerceAtLeast(0) * 2 +
        headerHeightPx.coerceAtLeast(0) +
        headerBodyGapPx.coerceAtLeast(0) +
        (wrappedBodyHeightsPx.maxOrNull() ?: 0).coerceAtLeast(0)
    ).coerceAtLeast(0)

@Composable
internal fun RecursionTradeoffsVisualizationCard(
    title: String = "Recursion Patterns and Trade-offs"
) {
    val steps = remember { RecursionTradeoffsTrace.createTrace() }
    val sceneFrames = remember(steps) { IterationRecursionSceneBuilder.tradeoffs(steps) }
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
        ArrayWindowButton(text = "Open tradeoffs visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusSequence = remember(steps) { steps.map { item ->
            when (item.action) {
                TradeoffAction.INIT -> "RECURSION TRADE-OFFS: ITERATION VS RECURSION"
                TradeoffAction.ITERATIVE_LOOP -> "ITERATION PASS i = ${item.iterI} · TOTAL = ${item.iterTotal}"
                TradeoffAction.RECURSIVE_DESCENT -> "RECURSIVE DESCENT: CALL sumTo(${item.recurCallStack.lastOrNull()})"
                TradeoffAction.RECURSIVE_BASE -> "RECURSIVE BASE CASE: sumTo(0) = 0"
                TradeoffAction.RECURSIVE_ASCENT -> "RECURSIVE ASCENT: RETURN ${item.recurReturnVal}"
                TradeoffAction.FINISHED -> "TRADE-OFFS COMPLETE · BOTH SUM = ${item.iterTotal}"
            }
        } }
        val statusText = statusSequence[stepIndex]

        val statusColor = when (step.action) {
            TradeoffAction.RECURSIVE_BASE, TradeoffAction.RECURSIVE_ASCENT, TradeoffAction.FINISHED -> GreenAccent
            TradeoffAction.ITERATIVE_LOOP, TradeoffAction.RECURSIVE_DESCENT -> OrangeAccent
            else -> BlueAccent
        }

        VisualizerModal(
            title = title,
            allocationScenarioKey = Unit,
            statusText = statusText,
            statusSequence = statusSequence,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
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
                IterationRecursionSceneRenderer(
                    frame = sceneFrames[stepIndex],
                    sequence = sceneFrames,
                    viewportKey = "recursion_tradeoffs",
                    modifier = Modifier.fillMaxSize()
                )
            },
            detailsContent = {
                RecursionTradeoffsDetailsAndStepsContent(
                    steps = steps,
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    scale = 1f
                )
            }
        )
    }
}

/** The operation describes the active frame, while Steps explains why it happens. */
internal fun recursionCompactOperation(step: RecursionTradeoffsStep): String = when (step.action) {
    TradeoffAction.INIT -> "Compare sumTo(${step.inputN})"
    TradeoffAction.ITERATIVE_LOOP -> "Add ${step.iterI} → total ${step.iterTotal}"
    TradeoffAction.RECURSIVE_DESCENT -> "Enter sumTo(${step.recurCallStack.last()})"
    TradeoffAction.RECURSIVE_BASE -> "Return 0 from sumTo(0)"
    TradeoffAction.RECURSIVE_ASCENT -> "Return ${step.recurReturnVal} from sumTo(${step.recurCallStack.last()})"
    TradeoffAction.FINISHED -> "Both methods return ${step.iterTotal}"
}

private fun recursionCompactTheoryLines(base: TextStyle): List<VisualizerEssentialText> = buildList {
    add(compactTradeoffLine(base, "AUXILIARY-SPACE COMPARISON", GreenAccent, bold = true))
    recursionTheorySections.forEach { section ->
        add(compactTradeoffLine(base, recursionInlineTheoryText(section).text, section.bodyColor, 10, 13))
    }
}

@Composable
internal fun RecursionTradeoffsDetailsAndStepsContent(
    steps: List<RecursionTradeoffsStep>,
    step: RecursionTradeoffsStep,
    stepIndex: Int,
    totalSteps: Int,
    scale: Float,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState()
) {
    val base = LocalTextStyle.current
    fun lines(item: RecursionTradeoffsStep, index: Int): List<VisualizerEssentialText> {
        val accent = when (item.action) {
            TradeoffAction.RECURSIVE_BASE, TradeoffAction.RECURSIVE_ASCENT, TradeoffAction.FINISHED -> GreenAccent
            TradeoffAction.ITERATIVE_LOOP, TradeoffAction.RECURSIVE_DESCENT -> OrangeAccent
            else -> BlueAccent
        }
        return listOf(
            compactTradeoffLine(base, "Steps · ${index + 1} / $totalSteps", OrangeAccent, bold = true),
            compactTradeoffLine(base, item.explanation, TextPrimary),
            compactTradeoffLine(base, "CURRENT OPERATION", TextSecondary, 10, 12, true),
            compactTradeoffLine(base, recursionCompactOperation(item), accent, bold = true)
        ) + recursionCompactTheoryLines(base)
    }
    val current = lines(step, stepIndex)
    val all = steps.mapIndexed { index, item -> lines(item, index) }
    CompactTradeoffDetailsPanel(current,
        visualizerVerifiedDetailsSequence(all, current, stepIndex, totalSteps),
        scrollState, gap = 2.dp * scale)
}

/** Standalone comparison uses exactly the same content and renderer as the live panel. */
@Composable
internal fun RecursionTradeoffsTheoryRegion(
    scrollState: androidx.compose.foundation.ScrollState,
    scale: Float,
    modifier: Modifier
) {
    val lines = recursionCompactTheoryLines(LocalTextStyle.current)
    androidx.compose.foundation.layout.Box(modifier) {
        CompactTradeoffDetailsPanel(lines, null, scrollState, gap = 2.dp * scale, report = false)
    }
}
