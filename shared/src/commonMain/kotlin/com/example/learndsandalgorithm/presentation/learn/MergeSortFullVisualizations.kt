package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private val FullMergeOrange = Color(0xFFFA6E13)
private val FullMergeBlue = Color(0xFF38BDF8)
private val FullMergeGreen = Color(0xFF10B981)
private val FullMergePurple = Color(0xFFA78BFA)
private val FullMergeSecondary = Color(0xFF9CA3AF)

@Composable
internal fun MergeSortFullVisualizationCard(
    title: String = "Merge Sort Implementation and Complexity"
) {
    val completeTrace = remember { MergeSortFullTrace.stepsForFullSort() }
    val sceneFrames = remember(completeTrace) { MergeSortFullSceneBuilder.build(completeTrace) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }
    var playbackMode by rememberSaveable { mutableStateOf(FullMergePlaybackMode.STANDARD) }
    var controllerGeneration by rememberSaveable { mutableIntStateOf(0) }
    var modeAnchorTraceIndex by rememberSaveable { mutableIntStateOf(0) }
    val visibleSteps = remember(completeTrace, playbackMode) {
        MergeSortFullPlayback.stepsFor(completeTrace, playbackMode)
    }
    val initialVisibleStepIndex = MergeSortFullPlayback.nearestVisibleIndex(modeAnchorTraceIndex, visibleSteps)
    val playback = rememberMergeSortFullPlaybackController(
        stepCount = visibleSteps.size,
        initialVisibleStepIndex = initialVisibleStepIndex,
        controllerGeneration = controllerGeneration
    )
    val visibleStepIndex = playback.safeStepIndex
    val visibleStep = visibleSteps[visibleStepIndex]
    val originalTraceIndex = visibleStep.originalTraceIndex
    val step = visibleStep.traceStep
    val resetPlayback = {
        playback.reset()
        modeAnchorTraceIndex = 0
    }

    if (!autoExpand) {
        ArrayWindowButton(text = "Open full merge sort visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusColor = when (step.event) {
            FullMergeEvent.DIVIDE -> FullMergeOrange
            FullMergeEvent.COMPARE, FullMergeEvent.CALL_ENTER, FullMergeEvent.MERGE_START -> FullMergeBlue
            FullMergeEvent.COPY_BACK -> FullMergePurple
            FullMergeEvent.COMPLETE, FullMergeEvent.BASE_CASE, FullMergeEvent.RETURN,
            FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING -> FullMergeGreen
            FullMergeEvent.START -> FullMergeSecondary
        }
        VisualizerModal(
            title = title,
            allocationScenarioKey = playbackMode to sceneFrames,
            statusText = MergeSortFullSceneBuilder.statusText(step),
            statusSequence = remember(visibleSteps) { visibleSteps.map { MergeSortFullSceneBuilder.statusText(it.traceStep) } },
            isCompleted = playback.isCompleted,
            stepIndex = visibleStepIndex,
            stepCount = visibleSteps.size,
            isPlaying = playback.isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            statusColor = statusColor,
            detailsScrollable = false,
            onReset = resetPlayback,
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                resetPlayback()
                isExpanded = false
            },
            visualContent = {
                MergeSortFullSceneRenderer(
                    frame = sceneFrames[originalTraceIndex],
                    sequence = sceneFrames,
                    modifier = Modifier.fillMaxSize()
                )
            },
            detailsContent = {
                MergeSortFullDetailsAndStepsContent(
                    step = step,
                    sequence = visibleSteps.map { it.traceStep },
                    stepIndex = visibleStepIndex,
                    totalSteps = visibleSteps.size,
                    playbackMode = playbackMode,
                    onPlaybackModeChange = { requestedMode ->
                        if (requestedMode != playbackMode) {
                            modeAnchorTraceIndex = pauseMergeSortFullPlaybackAndCaptureAnchor(
                                playback = playback,
                                originalTraceIndex = originalTraceIndex
                            )
                            controllerGeneration++
                            playbackMode = requestedMode
                        }
                    }
                )
            }
        )
    }
}

@Composable
private fun rememberMergeSortFullPlaybackController(
    stepCount: Int,
    initialVisibleStepIndex: Int,
    controllerGeneration: Int
): VisualizerPlaybackState {
    // A fresh saveable identity per transition lets this controller start at the
    // mapped visible cursor while keeping its true navigation minimum at zero.
    val playback = key(controllerGeneration) {
        rememberSaveable(
            stepCount,
            saver = VisualizerPlaybackState.saver(initialStep = 0, stepCount = stepCount)
        ) {
            createMergeSortFullPlaybackController(stepCount, initialVisibleStepIndex)
        }
    }

    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    LaunchedEffect(playback.isPlaying, playback.safeStepIndex, playback.stepCount, controllerGeneration, speed) {
        if (playback.isPlaying && !playback.isCompleted) {
            advancePlaybackAfterDelay(playback, playbackDelay(1000L, speed))
        } else if (playback.isCompleted) {
            playback.isPlaying = false
        }
    }
    return playback
}

internal fun createMergeSortFullPlaybackController(
    stepCount: Int,
    initialVisibleStepIndex: Int
): VisualizerPlaybackState = VisualizerPlaybackState(
    initialStep = 0,
    stepCount = stepCount,
    savedStepIndex = initialVisibleStepIndex
)

/** Pauses the current controller and captures the frame that is actually on screen. */
internal fun pauseMergeSortFullPlaybackAndCaptureAnchor(
    playback: VisualizerPlaybackState,
    originalTraceIndex: Int
): Int {
    playback.isPlaying = false
    return originalTraceIndex
}

@Composable
internal fun MergeSortFullDetailsAndStepsContent(
    step: MergeSortFullTraceStep,
    sequence: List<MergeSortFullTraceStep>,
    stepIndex: Int,
    totalSteps: Int,
    playbackMode: FullMergePlaybackMode,
    onPlaybackModeChange: (FullMergePlaybackMode) -> Unit
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val baseTextStyle = LocalTextStyle.current
        val textMeasurer = rememberTextMeasurer()
        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
        val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
        val stepsTextWidthPx = with(density) {
            (maxWidth - 24.dp).coerceAtLeast(1.dp).toPx().roundToInt()
        }
        val operationTextWidthPx = with(density) {
            maxWidth.coerceAtLeast(1.dp).toPx().roundToInt()
        }
        val actualWidthPx = with(density) { maxWidth.roundToPx() }
        val stepsExplanationStyle = baseTextStyle.copy(fontSize = 13.sp, lineHeight = 18.sp)
        val stepsHeaderStyle = baseTextStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold)
        val stepCounterStyle = baseTextStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold)
        val operationHeaderStyle = baseTextStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold)
        val operationValueStyle = baseTextStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold)
        val metadataLineStyle = baseTextStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
        val measuredContentHeights = remember(
            step.explanation,
            step.badgeText,
            stepIndex,
            totalSteps,
            stepsTextWidthPx,
            operationTextWidthPx,
            textMeasurer,
            baseTextStyle,
            density.density,
            density.fontScale
        ) {
            val explanationHeightPx = textMeasurer.measure(
                text = AnnotatedString(step.explanation),
                style = stepsExplanationStyle,
                constraints = Constraints(maxWidth = stepsTextWidthPx)
            ).size.height
            val firstExplanationLineHeightPx = textMeasurer.measure(
                text = AnnotatedString(step.explanation),
                style = stepsExplanationStyle,
                maxLines = 1,
                constraints = Constraints(maxWidth = stepsTextWidthPx)
            ).size.height
            val label = AnnotatedString("Steps")
            val counter = AnnotatedString("STEP ${stepIndex + 1} / $totalSteps")
            val labelWidth = textMeasurer.measure(label, stepsHeaderStyle, softWrap = false).size.width
            val counterWidth = textMeasurer.measure(counter, stepCounterStyle, softWrap = false).size.width
            val labelHeight = textMeasurer.measure(label, stepsHeaderStyle, constraints = Constraints(maxWidth = stepsTextWidthPx)).size.height
            val counterHeight = textMeasurer.measure(counter, stepCounterStyle, constraints = Constraints(maxWidth = stepsTextWidthPx)).size.height
            val stepsHeaderHeightPx = visualizerStepsHeaderHeight(stepsTextWidthPx, labelWidth, counterWidth,
                with(density) { 8.dp.roundToPx() }, labelHeight, counterHeight)
            val operationHeaderHeightPx = textMeasurer.measure(
                text = AnnotatedString("CURRENT OPERATION"),
                style = operationHeaderStyle,
                constraints = Constraints(maxWidth = operationTextWidthPx)
            ).size.height
            val operationValueHeightPx = textMeasurer.measure(
                text = AnnotatedString(step.badgeText),
                style = operationValueStyle,
                constraints = Constraints(maxWidth = operationTextWidthPx)
            ).size.height
            val metadataHeightPx = listOf(
                "TIME COMPLEXITY: O(N log N)" to metadataLineStyle,
                "SPACE COMPLEXITY: O(N)" to metadataLineStyle,
                "Auxiliary merge buffer stores up to N occurrences." to baseTextStyle.copy(fontSize = 9.sp)
            ).sumOf { (text, style) ->
                textMeasurer.measure(AnnotatedString(text), style,
                    constraints = Constraints(maxWidth = operationTextWidthPx)).size.height
            } + with(density) { 2 * 4.dp.roundToPx() }
            with(density) {
                MergeSortFullMeasuredContentHeights(
                    stepsPreferredHeightDp = ((explanationHeightPx + stepsHeaderHeightPx).toDp() + 28.dp).value,
                    minimumStepsHeightDp = ((firstExplanationLineHeightPx + stepsHeaderHeightPx).toDp() + 28.dp).value,
                    currentOperationHeightDp = ((operationHeaderHeightPx + operationValueHeightPx).toDp() + 4.dp).value,
                    minimumMetadataHeightDp = metadataHeightPx.toDp().value
                )
            }
        }
        val selectorFitsInline = remember(operationTextWidthPx, baseTextStyle, density, textMeasurer, direction, resolver) {
            val labelWidth = textMeasurer.measure("PLAYBACK DETAIL", baseTextStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold), softWrap = false).size.width
            val buttonStyle = baseTextStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold)
            val buttonWidth = maxOf(textMeasurer.measure("Standard", buttonStyle, softWrap = false).size.width,
                textMeasurer.measure("Detailed", buttonStyle, softWrap = false).size.width)
            val gap = with(density) { 6.dp.roundToPx() }
            val buttonPadding = with(density) { 2 * 4.dp.roundToPx() }
            fullMergePlaybackSelectorFitsInline(operationTextWidthPx, labelWidth, buttonWidth, buttonPadding, gap)
        }
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (selectorFitsInline) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("PLAYBACK DETAIL", color = FullMergeSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    FullMergePlaybackButtons(playbackMode, onPlaybackModeChange, Modifier.weight(1f))
                }
            } else {
                Text("PLAYBACK DETAIL", color = FullMergeSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                FullMergePlaybackButtons(playbackMode, onPlaybackModeChange, Modifier.fillMaxWidth())
            }
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val fallbackScrollState = key(stepIndex, playbackMode, "fallback-scroll") {
                    rememberScrollState()
                }
                val measuredGapDp = with(density) { 6.dp.roundToPx().toDp().value }
                val stableLayout = remember(sequence, totalSteps, actualWidthPx, maxHeight, measuredGapDp,
                    baseTextStyle, density, textMeasurer, direction, resolver) {
                    if (sequence.isEmpty() || sequence.size != totalSteps || actualWidthPx <= 0 ||
                        actualWidthPx == Constraints.Infinity) return@remember null
                    fun height(text: String, style: androidx.compose.ui.text.TextStyle, width: Int): Int? =
                        textMeasurer.visualizerTextHeight(text, style, width).takeIf { it >= 0 }
                    val labelWidth = textMeasurer.measure("Steps", stepsHeaderStyle, softWrap = false).size.width
                    val operationHeader = height("CURRENT OPERATION", operationHeaderStyle, actualWidthPx) ?: return@remember null
                    val metadataTexts = listOf(
                        "TIME COMPLEXITY: O(N log N)" to metadataLineStyle,
                        "SPACE COMPLEXITY: O(N)" to metadataLineStyle,
                        "Auxiliary merge buffer stores up to N occurrences." to baseTextStyle.copy(fontSize = 9.sp)
                    )
                    val metadataHeights = metadataTexts.map { (text, style) ->
                        height(text, style, actualWidthPx) ?: return@remember null
                    }
                    val metadataGap = with(density) { 4.dp.roundToPx() }
                    val metadataPx = metadataHeights.sumOf { it.toLong() } + 2L * metadataGap
                    if (metadataPx > Int.MAX_VALUE) return@remember null
                    val timeWidth = textMeasurer.measure(metadataTexts[0].first, metadataTexts[0].second, softWrap = false).size.width
                    val spaceWidth = textMeasurer.measure(metadataTexts[1].first, metadataTexts[1].second, softWrap = false).size.width
                    val metadataInline = visualizerTwoLabelsFitRow(actualWidthPx, timeWidth, spaceWidth,
                        with(density) { 6.dp.roundToPx() })
                    val inlineMetadataPx = maxOf(metadataHeights[0], metadataHeights[1]).toLong() +
                        metadataHeights[2] + metadataGap
                    var maxOperation = 0
                    sequence.forEach { candidate ->
                        val badge = height(candidate.badgeText, operationValueStyle, actualWidthPx) ?: return@remember null
                        val combined = operationHeader.toLong() + badge
                        if (combined > Int.MAX_VALUE) return@remember null
                        maxOperation = maxOf(maxOperation, combined.toInt())
                    }
                    fun candidates(mode: DetailsDensity): List<MergeSortFullStableLayout>? {
                        val metrics = stepsCardLayoutMetrics(mode)
                        val cardWidth = actualWidthPx - with(density) { 2 * metrics.horizontalPadding.roundToPx() }
                        if (cardWidth <= 0) return null
                        val labelHeight = height("Steps", stepsHeaderStyle, cardWidth) ?: return null
                        val headerGap = with(density) { metrics.headerGap.roundToPx() }
                        var maxSteps = 0
                        sequence.forEachIndexed { index, item ->
                            val counter = "STEP ${index + 1} / $totalSteps"
                            val counterWidth = textMeasurer.measure(counter, stepCounterStyle, softWrap = false).size.width
                            val counterHeight = height(counter, stepCounterStyle, cardWidth) ?: return null
                            val header = visualizerStepsHeaderHeight(cardWidth, labelWidth, counterWidth,
                                headerGap, labelHeight, counterHeight)
                            val explanation = height(item.explanation, stepsExplanationStyle, cardWidth) ?: return null
                            val combined = header.toLong() + explanation
                            if (combined > Int.MAX_VALUE) return null
                            maxSteps = maxOf(maxSteps, combined.toInt())
                        }
                        val cardHeight = maxSteps.toLong() + with(density) {
                            2L * metrics.verticalPadding.roundToPx() + metrics.sectionGap.roundToPx()
                        }
                        val operationHeight = maxOperation.toLong() + with(density) { 4.dp.roundToPx() }
                        if (cardHeight > Int.MAX_VALUE || operationHeight > Int.MAX_VALUE) return null
                        fun layout(metadata: Long, inline: Boolean): MergeSortFullStableLayout = with(density) {
                            MergeSortFullStableLayout(mode, MergeSortFullStableHeights(
                                steps = cardHeight.toInt().toDp().value,
                                operation = operationHeight.toInt().toDp().value
                            ), metadata.toInt().toDp().value, inline)
                        }
                        return listOfNotNull(layout(metadataPx, false),
                            if (metadataInline) layout(inlineMetadataPx, true) else null)
                    }
                    mergeSortFullFirstFitting(DetailsDensity.entries.asSequence().mapNotNull(::candidates)
                        .flatMap { it.asSequence() }, maxHeight.value, measuredGapDp)
                }?.takeIf { sequence.getOrNull(stepIndex) == step }
                val stable = stableLayout?.heights
                val allocation = mergeSortFullDetailsAllocation(
                    availableHeightDp = maxHeight.value,
                    preferredStepsHeightDp = stable?.steps ?: measuredContentHeights.stepsPreferredHeightDp,
                    minimumStepsHeightDp = stable?.steps ?: measuredContentHeights.minimumStepsHeightDp,
                    currentOperationHeightDp = stable?.operation ?: measuredContentHeights.currentOperationHeightDp,
                    minimumMetadataHeightDp = stableLayout?.metadata ?: measuredContentHeights.minimumMetadataHeightDp,
                    sectionSpacingDp = if (stable != null) measuredGapDp else 6f
                )
                Column(
                    modifier = if (allocation.useLocalScrollFallback) {
                        Modifier.fillMaxWidth().verticalScroll(fallbackScrollState)
                    } else {
                        Modifier.fillMaxSize()
                    },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    key(stepIndex, playbackMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(allocation.stepsHeightDp.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            StepsCard(
                                label = "Steps",
                                explanation = step.explanation,
                                stepIndex = stepIndex,
                                totalSteps = totalSteps,
                                isCompleted = stepIndex == totalSteps - 1,
                                cardDensity = stableLayout?.cardDensity ?: DetailsDensity.NORMAL
                            )
                        }
                    }
                    key(stepIndex, playbackMode) {
                        Column(
                            modifier = Modifier.fillMaxWidth().let { if (stable != null) it.height(stable.operation.dp) else it },
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "CURRENT OPERATION",
                                color = FullMergeSecondary,
                                style = operationHeaderStyle
                            )
                            Text(
                                step.badgeText,
                                modifier = Modifier.fillMaxWidth(),
                                style = operationValueStyle,
                                color = when (step.event) {
                                    FullMergeEvent.DIVIDE -> FullMergeOrange
                                    FullMergeEvent.COPY_BACK -> FullMergePurple
                                    FullMergeEvent.COMPLETE, FullMergeEvent.BASE_CASE, FullMergeEvent.RETURN,
                                    FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING -> FullMergeGreen
                                    else -> FullMergeBlue
                                },
                            )
                        }
                    }
                    key(stepIndex, playbackMode, "metadata") {
                        Column(
                            modifier = if (allocation.useLocalScrollFallback) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                            },
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (stableLayout?.inlineMetadata == true) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Text("TIME COMPLEXITY: O(N log N)", color = FullMergeGreen, style = metadataLineStyle)
                                    Text("SPACE COMPLEXITY: O(N)", color = FullMergeBlue, style = metadataLineStyle)
                                }
                            } else {
                                Text("TIME COMPLEXITY: O(N log N)", color = FullMergeGreen, style = metadataLineStyle)
                                Text("SPACE COMPLEXITY: O(N)", color = FullMergeBlue, style = metadataLineStyle)
                            }
                            Text("Auxiliary merge buffer stores up to N occurrences.", color = FullMergeSecondary, fontSize = 9.sp)
                        }
                    }
                }
            }
        }
    }
}

internal data class MergeSortFullStableHeights(val steps: Float, val operation: Float)

internal data class MergeSortFullStableLayout(
    val cardDensity: DetailsDensity, val heights: MergeSortFullStableHeights, val metadata: Float,
    val inlineMetadata: Boolean = false
)

internal fun mergeSortFullFirstFitting(candidates: Sequence<MergeSortFullStableLayout>, available: Float, gap: Float): MergeSortFullStableLayout? =
    candidates.firstOrNull { mergeSortFullStableDetailsFit(available, it.heights, it.metadata, gap) }

internal fun mergeSortFullStableDetailsFit(available: Float, heights: MergeSortFullStableHeights, metadata: Float, gap: Float = 6f): Boolean =
    available.isFinite() && available >= 0f && heights.steps.isFinite() && heights.steps > 0f &&
        heights.operation.isFinite() && heights.operation > 0f && metadata.isFinite() && metadata > 0f &&
        gap.isFinite() && gap >= 0f && heights.steps + heights.operation + metadata + 2f * gap <= available

internal fun fullMergePlaybackSelectorFitsInline(available: Int, label: Int, buttonText: Int, padding: Int, gap: Int): Boolean =
    available > 0 && label > 0 && buttonText > 0 && padding >= 0 && gap >= 0 &&
        label.toLong() + 2L * (buttonText.toLong() + padding) + 2L * gap <= available.toLong()

@Composable
private fun FullMergePlaybackButtons(
    selectedMode: FullMergePlaybackMode,
    onChange: (FullMergePlaybackMode) -> Unit,
    modifier: Modifier
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FullMergePlaybackMode.entries.forEach { mode ->
            val selected = mode == selectedMode
            Surface(
                modifier = Modifier.weight(1f).clickable { onChange(mode) },
                color = if (selected) FullMergeBlue.copy(alpha = 0.18f) else Color.Transparent,
                shape = RoundedCornerShape(6.dp),
                border = BorderStroke(1.dp, if (selected) FullMergeBlue else FullMergeSecondary.copy(alpha = 0.45f))
            ) {
                Text(
                    text = if (mode == FullMergePlaybackMode.STANDARD) "Standard" else "Detailed",
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 4.dp),
                    color = if (selected) FullMergeBlue else FullMergeSecondary,
                    fontSize = 10.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                )
            }
        }
    }
}

internal data class MergeSortFullMeasuredContentHeights(
    val stepsPreferredHeightDp: Float,
    val minimumStepsHeightDp: Float,
    val currentOperationHeightDp: Float,
    val minimumMetadataHeightDp: Float
)

internal data class MergeSortFullDetailsAllocation(
    val stepsHeightDp: Float,
    val currentOperationHeightDp: Float,
    val minimumMetadataHeightDp: Float,
    val useLocalScrollFallback: Boolean
)

internal fun mergeSortFullDetailsAllocation(
    availableHeightDp: Float,
    preferredStepsHeightDp: Float,
    minimumStepsHeightDp: Float,
    currentOperationHeightDp: Float,
    minimumMetadataHeightDp: Float,
    sectionSpacingDp: Float = 6f
): MergeSortFullDetailsAllocation {
    val available = when {
        availableHeightDp.isNaN() || availableHeightDp <= 0f -> 0f
        availableHeightDp == Float.POSITIVE_INFINITY -> Float.MAX_VALUE
        else -> availableHeightDp
    }
    fun measuredHeight(value: Float): Float =
        if (value.isFinite()) value.coerceAtLeast(0f) else 0f

    val stepsMinimum = measuredHeight(minimumStepsHeightDp).coerceAtLeast(1f)
    val stepsPreferred = measuredHeight(preferredStepsHeightDp).coerceAtLeast(stepsMinimum)
    val operationHeight = measuredHeight(currentOperationHeightDp).coerceAtLeast(1f)
    val metadataMinimum = measuredHeight(minimumMetadataHeightDp).coerceAtLeast(1f)
    val gap = measuredHeight(sectionSpacingDp)
    val allSectionsMinimum = stepsMinimum + operationHeight + metadataMinimum + (gap * 2f)

    if (available >= allSectionsMinimum) {
        val stepCapacity = available - operationHeight - metadataMinimum - (gap * 2f)
        return MergeSortFullDetailsAllocation(
            stepsHeightDp = stepsPreferred.coerceAtMost(stepCapacity).coerceAtLeast(stepsMinimum),
            currentOperationHeightDp = operationHeight,
            minimumMetadataHeightDp = metadataMinimum,
            useLocalScrollFallback = false
        )
    }

    // In fallback mode the content column scrolls locally. Keep the Steps and
    // operation regions together whenever their minimums fit; otherwise retain
    // each measured minimum and make the unavoidable overflow explicitly scrollable.
    val stepCapacityBeforeOperation = available - operationHeight - gap
    val stepsHeight = if (stepCapacityBeforeOperation >= stepsMinimum) {
        stepsPreferred.coerceAtMost(stepCapacityBeforeOperation).coerceAtLeast(stepsMinimum)
    } else {
        stepsMinimum
    }
    return MergeSortFullDetailsAllocation(
        stepsHeightDp = stepsHeight,
        currentOperationHeightDp = operationHeight,
        minimumMetadataHeightDp = metadataMinimum,
        useLocalScrollFallback = true
    )
}
