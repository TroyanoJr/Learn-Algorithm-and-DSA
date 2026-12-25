package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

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
    var motionWasAutomatic by remember { mutableStateOf(false) }
    var reverseMotion by remember { mutableStateOf(false) }
    var transitionStart by remember { mutableIntStateOf(targetIndex) }
    val motionProgress = remember { Animatable(1f) }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    LaunchedEffect(playback.isPlaying, targetIndex, playback.stepCount, playback.playbackGeneration, speed) {
        if (playback.isPlaying && !playback.isCompleted) {
            val generation = playback.playbackGeneration
            delay(playbackDelay(1000L, speed))
            snapshotFlow { !motionActive }.first { it }
            if (playback.playbackGeneration == generation && playback.isPlaying && !playback.isCompleted)
                playback.stepIndex++
        } else if (playback.isCompleted) playback.isPlaying = false
    }
    LaunchedEffect(targetIndex, resetGeneration, speed, playback.isPlaying) {
        val from = previousTarget
        val interrupted = motionActive
        val reset = seenResetGeneration != resetGeneration
        if (mergeFullCanReverseInFlight(reset, interrupted, targetIndex, transitionStart, from)) {
            transitionStart = from
            previousTarget = targetIndex
            reverseMotion = !reverseMotion
            motionWasAutomatic = playback.isPlaying
            val destination = if (reverseMotion) 0f else 1f
            val remaining = kotlin.math.abs(destination - motionProgress.value)
            motionProgress.animateTo(destination, tween(
                durationMillis = (playbackDelay(600L, speed) * remaining).toInt().coerceAtLeast(1),
                easing = FastOutSlowInEasing
            ))
            motionActive = false
            visibleStepIndex = targetIndex
            return@LaunchedEffect
        }
        if (!reset && from == targetIndex && interrupted) {
            // A pause leaves the operation and its explanatory text on screen.
            // Resume (or a speed change while playing) continues from this position.
            if (mergeFullShouldContinueMotion(playback.isPlaying, playback.isCompleted, motionWasAutomatic)) {
                if (playback.isPlaying) motionWasAutomatic = true
                val destination = if (reverseMotion) 0f else 1f
                val remaining = kotlin.math.abs(destination - motionProgress.value)
                motionProgress.animateTo(destination, tween(
                    durationMillis = (playbackDelay(600L, speed) * remaining).toInt().coerceAtLeast(1),
                    easing = FastOutSlowInEasing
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
            transitionStart = from
            reverseMotion = transition == FullMergeTransition.REVERSE
            motionWasAutomatic = playback.isPlaying
            visibleStepIndex = mergeFullTransitionDisplayedIndex(from, targetIndex, transition)
            motionProgress.snapTo(if (reverseMotion) 1f else 0f)
            motionActive = true
            motionProgress.animateTo(if (reverseMotion) 0f else 1f,
                tween(durationMillis = playbackDelay(600L, speed).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), easing = FastOutSlowInEasing))
            motionActive = false
        }
        visibleStepIndex = targetIndex
    }
    val step = completeTrace[visibleStepIndex]
    val resetPlayback = {
        resetGeneration++
        playback.reset()
        // Do not display a stale operation between reset/close and effect cancellation.
        motionActive = false
        visibleStepIndex = playback.safeStepIndex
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
                    motionProgress = { motionProgress.value },
                    motionActive = motionActive,
                    modifier = Modifier.fillMaxSize().testTag("merge-full-scene")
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
    val secondary = remember {
        listOf(
            R2SecondaryDetail("TIME: O(N log N)", FullMergeGreen, 10.sp),
            R2SecondaryDetail("AUXILIARY SPACE: O(N) · N slots", FullMergeBlue, 10.sp),
            R2SecondaryDetail("Stable: equal keys choose left first.", FullMergeSecondary, 10.sp)
        )
    }
    val detailsSequence = remember(sequence, secondary) {
        sequence.map { R2EssentialStep(mergeFullEducationalExplanation(it), it.badgeText, secondary) }
    }
    val operationColor = when (step.event) {
        FullMergeEvent.DIVIDE -> FullMergeOrange
        FullMergeEvent.COPY_BACK -> FullMergePurple
        FullMergeEvent.COMPLETE, FullMergeEvent.BASE_CASE, FullMergeEvent.RETURN,
        FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING -> FullMergeGreen
        else -> FullMergeBlue
    }
    val base = LocalTextStyle.current
    val current = R2EssentialStep(mergeFullEducationalExplanation(step), step.badgeText, secondary)
    val normal = remember(detailsSequence, totalSteps, base) {
        detailsSequence.mapIndexed { index, item -> r1DataStructureLines(base, index, totalSteps, item, compact = false) }
    }
    val compact = remember(detailsSequence, totalSteps, base) {
        detailsSequence.mapIndexed { index, item -> r1DataStructureLines(base, index, totalSteps, item, compact = true) }
    }
    R1NaturalDetailsPanel(
        stepKey = "merge-full", stepIndex = stepIndex, totalSteps = totalSteps,
        normalCurrent = r1DataStructureLines(base, stepIndex, totalSteps, current, compact = false),
        compactCurrent = r1DataStructureLines(base, stepIndex, totalSteps, current, compact = true),
        normalSequence = normal, compactSequence = compact,
        displayColor = { if (it == 3) operationColor else null }
    )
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
