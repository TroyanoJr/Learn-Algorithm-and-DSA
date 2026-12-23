package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private val OrangeAccent = Color(0xFFFBBF24)
private val GreenAccent = Color(0xFF4ADE80)
private val TextSecondary = Color(0xFFB8C3D1)
internal const val TRADEOFF_PLAYBACK_DELAY_MILLIS = 3000L

@Composable
internal fun DivideConquerTradeoffsVisualizationCard(
    title: String = "Partition Split Balance"
) {
    var selectedTree by rememberSaveable { mutableStateOf(TradeoffTreeSelection.BALANCED) }
    val steps = remember { partitionSplitVisualizerSteps() }
    val sceneFrames = remember(steps) { DivideConquerTradeoffsSceneBuilder.build(steps) }
    val balancedPhases = remember(sceneFrames) { tradeoffPlaybackPhases(sceneFrames, TradeoffTreeSelection.BALANCED) }
    val unbalancedPhases = remember(sceneFrames) { tradeoffPlaybackPhases(sceneFrames, TradeoffTreeSelection.UNBALANCED) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }
    val balancedPlayback = rememberVisualizerPlaybackState(
        stepCount = balancedPhases.size,
        initialStep = 0,
        stepDelayMillis = TRADEOFF_PLAYBACK_DELAY_MILLIS,
        key = "partition_split_balanced"
    )
    val unbalancedPlayback = rememberVisualizerPlaybackState(
        stepCount = unbalancedPhases.size,
        initialStep = 0,
        stepDelayMillis = TRADEOFF_PLAYBACK_DELAY_MILLIS,
        key = "partition_split_unbalanced"
    )
    val phases = if (selectedTree == TradeoffTreeSelection.BALANCED) balancedPhases else unbalancedPhases
    val playback = if (selectedTree == TradeoffTreeSelection.BALANCED) balancedPlayback else unbalancedPlayback
    val phaseIndex = playback.safeStepIndex
    val phase = phases[phaseIndex]
    val step = steps[phase.semanticStepIndex]
    val frame = sceneFrames[phase.semanticStepIndex]
    val detailsScrollState = rememberScrollState()
    val detailsScope = rememberCoroutineScope()
    val returnDetailsToStart = { detailsScope.launch { detailsScrollState.animateScrollTo(0) } }

    if (!autoExpand) {
        ArrayWindowButton(text = "Open Partition Split Balance visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        VisualizerModal(
            title = title,
            allocationScenarioKey = selectedTree,
            statusText = "${phase.label.uppercase()} · N = ${step.inputN}",
            statusSequence = remember(phases, steps) {
                phases.map { item -> "${item.label.uppercase()} · N = ${steps[item.semanticStepIndex].inputN}" }
            },
            isCompleted = playback.isCompleted,
            stepIndex = phaseIndex,
            stepCount = phases.size,
            isPlaying = playback.isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 1.5f,
            statusColor = OrangeAccent,
            detailsScrollable = false,
            onReset = {
                playback.reset()
                returnDetailsToStart()
            },
            onPrevious = { playback.previous(); returnDetailsToStart() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next(); returnDetailsToStart() },
            onClose = {
                balancedPlayback.reset()
                unbalancedPlayback.reset()
                isExpanded = false
            },
            visualContent = {
                TradeoffRecursionTree(
                    frame = frame,
                    phase = phase,
                    selection = selectedTree,
                    onSelectionChanged = { selection ->
                        selectedTree = selectTradeoffTree(
                            current = selectedTree,
                            next = selection,
                            balancedPlayback = balancedPlayback,
                            unbalancedPlayback = unbalancedPlayback
                        )
                        returnDetailsToStart()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            },
            detailsContent = {
                DivideConquerTradeoffsDetailsAndStepsContent(
                    step = step,
                    sequence = steps,
                    phase = phase,
                    phases = phases,
                    phaseIndex = phaseIndex,
                    totalPhases = phases.size,
                    detailsScrollState = detailsScrollState
                )
            }
        )
    }
}

@Composable
internal fun DivideConquerTradeoffsDetailsAndStepsContent(
    step: TradeoffsTraceStep,
    sequence: List<TradeoffsTraceStep>,
    phase: TradeoffPlaybackPhase,
    phases: List<TradeoffPlaybackPhase>,
    phaseIndex: Int,
    totalPhases: Int,
    detailsScrollState: androidx.compose.foundation.ScrollState
) {
    val base = LocalTextStyle.current
    fun lines(item: TradeoffsTraceStep, itemPhase: TradeoffPlaybackPhase, index: Int) = buildList {
        add(compactTradeoffLine(base, "Steps · ${index + 1} / $totalPhases", OrangeAccent, bold = true))
        add(compactTradeoffLine(base, itemPhase.explanation, Color.White))
        add(compactTradeoffLine(base, "CURRENT OPERATION", TextSecondary, 10, 12, true))
        add(compactTradeoffLine(base, tradeoffOperationText(itemPhase, item), OrangeAccent, bold = true))
        // The generic complexity title and duplicated terminal badge add no new information.
        val analysis = tradeoffPhaseAnalysisText(itemPhase, item)
        if (itemPhase.kind != TradeoffPlaybackPhaseKind.COMPLETE || analysis != null) {
            add(compactTradeoffLine(base, tradeoffMetadataLines(item).first(), TextSecondary, 10, 12, true))
            if (itemPhase.kind != TradeoffPlaybackPhaseKind.COMPLETE) {
                add(compactTradeoffLine(base, item.badgeText, OrangeAccent, 10, 13, true))
            }
            analysis?.let { add(compactTradeoffLine(base, it, GreenAccent, 10, 13)) }
        }
    }
    val current = lines(step, phase, phaseIndex)
    val all = phases.takeIf { it.size == totalPhases && it.all { p -> p.semanticStepIndex in sequence.indices } }
        ?.mapIndexed { index, p -> lines(sequence[p.semanticStepIndex], p, index) }
    CompactTradeoffDetailsPanel(
        current = current,
        sequence = visualizerVerifiedDetailsSequence(all, current, phaseIndex, totalPhases),
        scrollState = detailsScrollState
    )
}

/** Local typography for these two rejected trade-off panels only. */
internal fun compactTradeoffLine(
    base: TextStyle, text: String, color: Color, size: Int = 11, height: Int = 14, bold: Boolean = false
): VisualizerEssentialText = VisualizerEssentialText(
    text, base.merge(TextStyle(color = color, fontSize = size.sp, lineHeight = height.sp,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, letterSpacing = 0.sp))
)

/** Measure and render the same natural-height text; no fixed card or weighted section. */
@Composable
internal fun CompactTradeoffDetailsPanel(
    current: List<VisualizerEssentialText>,
    sequence: List<List<VisualizerEssentialText>>?,
    scrollState: androidx.compose.foundation.ScrollState,
    gap: androidx.compose.ui.unit.Dp = 2.dp,
    report: Boolean = true
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val gapPx = with(density) { gap.roundToPx() }
    if (report) {
        val maxCount = maxOf(current.size, sequence?.maxOfOrNull { it.size } ?: 0)
        ReportVisualizerDetails(VisualizerDetailsRequirements(
            current, 0, (maxCount - 1).coerceAtLeast(0) * gapPx, sequence
        ))
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = with(density) { maxWidth.roundToPx() }
        val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
        val textHeight = measureVisualizerEssentialText(width, current) { text, style, available ->
            measurer.visualizerTextHeight(text, style, available)
        }
        val required = textHeight?.toLong()?.plus((current.size - 1).coerceAtLeast(0).toLong() * gapPx)
        val fits = required != null && required <= height.toLong()
        Column(
            Modifier.fillMaxSize().testTag("compact-tradeoff-details").let { modifier ->
                if (fits) modifier else modifier.verticalScroll(scrollState).semantics {
                    stateDescription = "Details viewport ${width}x${height}px; required height ${required ?: "unmeasured"}px"
                }
            },
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            current.forEach { line -> Text(line.text, style = line.style) }
        }
    }
}

internal data class TradeoffDirectEnvelope(val steps: Float, val operation: Float, val analysis: Float, val gaps: Float)

internal fun tradeoffSectionGap(mode: DetailsDensity) = when (mode) {
    DetailsDensity.NORMAL -> 6.dp
    DetailsDensity.COMPACT -> 4.dp
    DetailsDensity.VERY_COMPACT -> 2.dp
}

internal fun tradeoffAnalysisGap(mode: DetailsDensity) = when (mode) {
    DetailsDensity.NORMAL -> 8.dp
    DetailsDensity.COMPACT -> 4.dp
    DetailsDensity.VERY_COMPACT -> 2.dp
}

internal data class TradeoffDirectLayout(val cardDensity: DetailsDensity, val envelope: TradeoffDirectEnvelope,
    val phaseEnvelopes: List<TradeoffDirectEnvelope> = emptyList())

internal fun tradeoffFirstFitting(candidates: Sequence<TradeoffDirectLayout>, available: Float): TradeoffDirectLayout? =
    candidates.firstOrNull { tradeoffDirectFits(available, it.envelope) }

internal fun tradeoffDirectFits(available: Float, envelope: TradeoffDirectEnvelope): Boolean =
    available.isFinite() && available >= 0f &&
        listOf(envelope.steps, envelope.operation, envelope.analysis).all { it.isFinite() && it > 0f } &&
        envelope.gaps.isFinite() && envelope.gaps >= 0f &&
        envelope.steps + envelope.operation + envelope.analysis + envelope.gaps <= available

internal fun tradeoffMetadataLines(step: TradeoffsTraceStep): List<String> =
    listOf("ANALYSIS SCENARIO", step.badgeText, "Divide & Conquer Complexity")

internal fun partitionSplitVisualizerSteps(): List<TradeoffsTraceStep> =
    DivideConquerTradeoffsTrace.stepsForScenario(TradeoffScenario.BALANCED_VS_UNBALANCED_SPLIT)

internal fun tradeoffOperationText(phase: TradeoffPlaybackPhase, step: TradeoffsTraceStep): String =
    if (phase.kind == TradeoffPlaybackPhaseKind.COMPLETE) "${phase.label}\n${step.badgeText}" else phase.operation

/** Keep the scenario explanation available without repeating the full trace at each division. */
internal fun tradeoffPhaseAnalysisText(phase: TradeoffPlaybackPhase, step: TradeoffsTraceStep): String? {
    if (phase.explanation == step.explanation) return null
    return if (phase.selection == TradeoffTreeSelection.BALANCED) {
        val depth = step.goodTreeDepth
        val prefix = if (depth != null) "$depth edges (${depth + 1} levels); " else "Logarithmic depth; "
        "${prefix}O(N log N) with linear work per level."
    } else {
        val levels = step.badTreeDepth
        val prefix = if (levels != null) "$levels levels; " else "Linear depth; "
        "${prefix}O(N²) with linear partition work."
    }
}
