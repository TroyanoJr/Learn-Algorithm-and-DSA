package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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
    val playback = rememberMergeSortFullPlaybackController(completeTrace.size)
    val targetIndex = playback.safeStepIndex
    var visibleStepIndex by remember { mutableIntStateOf(targetIndex) }
    var previousTarget by remember { mutableIntStateOf(targetIndex) }
    var resetGeneration by remember { mutableIntStateOf(0) }
    var seenResetGeneration by remember { mutableIntStateOf(0) }
    var motionActive by remember { mutableStateOf(false) }
    var reverseMotion by remember { mutableStateOf(false) }
    val motionProgress = remember { Animatable(1f) }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    LaunchedEffect(targetIndex, resetGeneration, speed, playback.isPlaying) {
        val from = previousTarget
        val interrupted = motionActive
        val reset = seenResetGeneration != resetGeneration
        if (!reset && from == targetIndex && interrupted) {
            // A pause leaves the operation and its explanatory text on screen.
            // Resume (or a speed change while playing) continues from this position.
            if (playback.isPlaying || playback.isCompleted) {
                val destination = if (reverseMotion) 0f else 1f
                val remaining = kotlin.math.abs(destination - motionProgress.value)
                motionProgress.animateTo(destination, tween(
                    durationMillis = (playbackDelay(400L, speed) * remaining).toInt().coerceAtLeast(1),
                    easing = LinearEasing
                ))
                motionActive = false
                visibleStepIndex = targetIndex
            }
            return@LaunchedEffect
        }
        previousTarget = targetIndex
        seenResetGeneration = resetGeneration
        motionActive = false
        val transition = mergeFullTransition(from, targetIndex, reset, interrupted)
        if (transition != FullMergeTransition.SNAP) {
            reverseMotion = transition == FullMergeTransition.REVERSE
            visibleStepIndex = mergeFullTransitionDisplayedIndex(from, targetIndex, transition)
            motionProgress.snapTo(if (reverseMotion) 1f else 0f)
            motionActive = true
            motionProgress.animateTo(if (reverseMotion) 0f else 1f,
                tween(durationMillis = playbackDelay(400L, speed).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), easing = LinearEasing))
            motionActive = false
        }
        visibleStepIndex = targetIndex
    }
    val step = completeTrace[visibleStepIndex]
    val resetPlayback = { resetGeneration++; playback.reset() }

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
            allocationScenarioKey = sceneFrames,
            statusText = MergeSortFullSceneBuilder.statusText(step),
            statusSequence = remember(completeTrace) { completeTrace.map { MergeSortFullSceneBuilder.statusText(it) } },
            isCompleted = step.isTerminal,
            stepIndex = visibleStepIndex,
            stepCount = completeTrace.size,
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
                    frame = sceneFrames[visibleStepIndex],
                    sequence = sceneFrames,
                    motionProgress = motionProgress.value,
                    motionActive = motionActive,
                    reverseMotion = reverseMotion,
                    modifier = Modifier.fillMaxSize()
                )
            },
            detailsContent = {
                MergeSortFullDetailsAndStepsContent(
                    step = step,
                    sequence = completeTrace,
                    stepIndex = visibleStepIndex,
                    totalSteps = completeTrace.size
                )
            }
        )
    }
}

@Composable
private fun rememberMergeSortFullPlaybackController(stepCount: Int): VisualizerPlaybackState {
    val playback = rememberSaveable(stepCount, saver = VisualizerPlaybackState.saver(initialStep = 0, stepCount = stepCount)) {
        createMergeSortFullPlaybackController(stepCount, 0)
    }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    LaunchedEffect(playback.isPlaying, playback.safeStepIndex, playback.stepCount, speed) {
        if (playback.isPlaying && !playback.isCompleted) {
            advancePlaybackAfterDelay(playback, playbackDelay(1000L, speed))
        } else if (playback.isCompleted) playback.isPlaying = false
    }
    return playback
}

internal fun createMergeSortFullPlaybackController(stepCount: Int, initialVisibleStepIndex: Int): VisualizerPlaybackState =
    VisualizerPlaybackState(initialStep = 0, stepCount = stepCount, savedStepIndex = initialVisibleStepIndex)

@Composable
internal fun MergeSortFullDetailsAndStepsContent(
    step: MergeSortFullTraceStep,
    sequence: List<MergeSortFullTraceStep>,
    stepIndex: Int,
    totalSteps: Int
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
        val operationHeaderStyle = baseTextStyle.copy(fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
        val operationValueStyle = baseTextStyle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
        val metadataLineStyle = baseTextStyle.copy(fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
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
                "Auxiliary merge buffer stores up to N occurrences." to baseTextStyle.copy(fontSize = 9.sp, lineHeight = 12.sp)
            ).sumOf { (text, style) ->
                textMeasurer.measure(AnnotatedString(text), style,
                    constraints = Constraints(maxWidth = operationTextWidthPx)).size.height
            } + with(density) { 2 * 4.dp.roundToPx() }
            with(density) {
                MergeSortFullMeasuredContentHeights(
                    stepsPreferredHeightDp = ((explanationHeightPx + stepsHeaderHeightPx).toDp() + 28.dp).value,
                    minimumStepsHeightDp = ((explanationHeightPx + stepsHeaderHeightPx).toDp() + 28.dp).value,
                    currentOperationHeightDp = ((operationHeaderHeightPx + operationValueHeightPx).toDp() + 4.dp).value,
                    minimumMetadataHeightDp = metadataHeightPx.toDp().value
                )
            }
        }
        Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val fallbackScrollState = key(stepIndex, "fallback-scroll") {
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
                        "Auxiliary merge buffer stores up to N occurrences." to baseTextStyle.copy(fontSize = 9.sp, lineHeight = 12.sp)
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
                    key(stepIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(allocation.stepsHeightDp.dp)
                                .let { if (stable == null) it.verticalScroll(rememberScrollState()) else it }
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
                    key(stepIndex) {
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
                    key(stepIndex, "metadata") {
                        Column(
                            modifier = if (allocation.useLocalScrollFallback) {
                                Modifier.fillMaxWidth()
                            } else {
                                Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .let { if (stable == null) it.verticalScroll(rememberScrollState()) else it }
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
                            Text("Auxiliary merge buffer stores up to N occurrences.", color = FullMergeSecondary, fontSize = 9.sp, lineHeight = 12.sp)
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
