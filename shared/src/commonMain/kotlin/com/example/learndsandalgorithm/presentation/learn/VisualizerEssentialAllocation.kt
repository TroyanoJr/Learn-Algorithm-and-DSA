package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Text and its actual rendering style, retained so a parent can measure candidate pane widths. */
internal data class VisualizerEssentialText(val text: String, val style: TextStyle)

/** A stateless natural-height panel and its content-derived minimum widths. */
internal class VisualizerStructuredDetails(
    val identity: Any,
    val stepCount: Int,
    val currentStep: Int,
    val minimumWidthsPx: Map<DetailsDensity, Int>,
    val reusableTrial: Boolean = true,
    val sceneFits: ((Int, Int, VisualizerSceneRequirements, Float) -> Boolean)? = null,
    val fallbackDensity: DetailsDensity = DetailsDensity.NORMAL,
    val sceneIdentity: Any = identity,
    /** Test/diagnostic observer: must not write Compose snapshot state from measurement. */
    val observe: ((StructuredAllocationObservation) -> Unit)? = null,
    val graphStepsFallback: Boolean = false,
    val panel: @Composable (Int, DetailsDensity, Boolean) -> Unit
)

internal data class StructuredAllocationObservation(
    val bodyWidthPx: Int, val bodyHeightPx: Int, val gapPx: Int,
    val sceneWidthPx: Int, val detailsWidthPx: Int, val density: DetailsDensity?,
    val measuredCandidateWidthPx: Int?, val requiredHeightPx: Int?, val limitingStep: Int?, val reason: String,
    val sceneHeightPx: Int? = null, val detailsHeightPx: Int? = null
)

/** Deterministic alternatives; each must still pass actual panel and scene measurement. */
internal fun structuredCandidateWidths(available: Int, minimumScene: Int, preferred: Int, minimumDetails: Int): List<Int> {
    if (available <= 1 || minimumScene <= 0 || minimumScene >= available || minimumDetails <= 0 || preferred <= 0) return emptyList()
    val maximumDetails = available - minimumScene
    if (minimumDetails > maximumDetails) return emptyList()
    return listOf(preferred.coerceIn(minimumDetails, maximumDetails), minimumDetails,
        minimumDetails + (maximumDetails - minimumDetails) / 2, maximumDetails).distinct()
}

/** Match the existing StepsCard row/stack decision when budgeting its header. */
internal fun visualizerStepsHeaderHeight(
    width: Int, labelWidth: Int, counterWidth: Int, gap: Int, labelHeight: Int, counterHeight: Int
): Int = if (visualizerStepHeaderNeedsStack(width, labelWidth, counterWidth, gap))
    (labelHeight.toLong() + counterHeight).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
else maxOf(labelHeight, counterHeight)

/** A width-specific overflow is different from an invalid measurement. */
internal const val VISUALIZER_TEXT_WIDTH_OVERFLOW = Int.MIN_VALUE

private data class AllocationTextKey(val text: String, val style: TextStyle, val width: Int)

/** Owned by one scenario and measurement context; never shared between modals. */
internal class VisualizerMeasurementCache {
    private val texts = mutableMapOf<AllocationTextKey, TextLayoutResult>()
    private val sequences = mutableMapOf<VisualizerSequenceKey, VisualizerWidthMeasurement>()
    private var generation = 0

    fun invalidateStaleFonts() {
        if (texts.values.any { it.multiParagraph.intrinsics.hasStaleResolvedFonts }) {
            texts.clear()
            sequences.clear()
            generation++
        }
    }

    fun revision(): Int { invalidateStaleFonts(); return generation }

    fun textHeight(measurer: TextMeasurer, text: String, style: TextStyle, width: Int): Int {
        if (width <= 0 || width == Constraints.Infinity) return -1
        val key = AllocationTextKey(text, style, width)
        val result = texts[key] ?: measurer.measure(text, style, constraints = Constraints(maxWidth = width)).also {
            if (texts.size >= 2048) { texts.clear(); sequences.clear(); generation++ }
            texts[key] = it
        }
        return visualizerMeasuredTextHeight(result.size.height, result.didOverflowWidth, result.didOverflowHeight)
    }

    internal fun sequenceHeight(requirements: VisualizerDetailsRequirements, sequence: List<List<VisualizerEssentialText>>,
        width: Int, measure: (String, TextStyle, Int) -> Int): VisualizerWidthMeasurement {
        val key = VisualizerSequenceKey(requirements.copy(text = emptyList()), sequence, width)
        val currentGeneration = generation
        return sequences[key] ?: measureVisualizerSequenceAtWidth(requirements, sequence, width, measure).also {
            if (it is VisualizerWidthMeasurement.Valid && generation == currentGeneration) {
                if (sequences.size >= 256) sequences.clear()
                sequences[key] = it
            }
        }
    }
}

private data class VisualizerSequenceKey(val requirements: VisualizerDetailsRequirements,
    val sequence: List<List<VisualizerEssentialText>>, val width: Int)

/** Local to one synchronous allocation, so font and density changes cannot reuse stale results. */
internal fun allocationMeasurementCache(measure: (String, TextStyle, Int) -> Int): (String, TextStyle, Int) -> Int {
    val cache = mutableMapOf<AllocationTextKey, Int>()
    return { text, style, width ->
        val key = AllocationTextKey(text, style, width)
        cache[key] ?: measure(text, style, width).also { if (cache.size < 2048) cache[key] = it }
    }
}

internal fun visualizerMeasuredTextHeight(height: Int, overflowWidth: Boolean, overflowHeight: Boolean): Int = when {
    height < 0 || overflowHeight -> -1
    overflowWidth -> VISUALIZER_TEXT_WIDTH_OVERFLOW
    else -> height
}

/** Use the same overflow-aware text measurement in allocation and local fit decisions. */
internal fun TextMeasurer.visualizerTextHeight(text: String, style: TextStyle, width: Int): Int {
    if (width <= 0 || width == Constraints.Infinity) return -1
    val layout = measure(text, style, constraints = Constraints(maxWidth = width))
    return visualizerMeasuredTextHeight(layout.size.height, layout.didOverflowWidth, layout.didOverflowHeight)
}

internal fun <T> visualizerSequenceFrameIsCurrent(sequence: List<T>, index: Int, current: T): Boolean =
    sequence.isNotEmpty() && sequence.getOrNull(index) == current

/** Report a sequence-sized canvas only for the actual frame at the reported index. */
@Composable
internal fun <T> visualizerSequenceCanvasBounds(sequence: List<T>, index: Int, current: T,
    widthDp: Float, heightDp: Float): IntSize? {
    if (!visualizerSequenceFrameIsCurrent(sequence, index, current) ||
        !widthDp.isFinite() || !heightDp.isFinite() || widthDp <= 0f || heightDp <= 0f) return null
    val density = androidx.compose.ui.platform.LocalDensity.current
    return with(density) { IntSize(widthDp.dp.roundToPx(), heightDp.dp.roundToPx()) }
}

/** Preserve equal panes when they fit; otherwise share surplus after reserving both contents. */
internal fun visualizerEssentialSplitWeights(available: Int, first: Int, second: Int): Pair<Float, Float> {
    if (available <= 0 || first < 0 || second < 0 || first.toLong() + second > available) return 1f to 1f
    val half = available / 2f
    if (first <= half && second <= half) return 1f to 1f
    val spare = (available - first - second) / 2f
    return (first + spare).coerceAtLeast(1f) to (second + spare).coerceAtLeast(1f)
}

/** Width-independent description of essential text and the panel's horizontal/vertical padding. */
internal data class VisualizerDetailsRequirements(
    val text: List<VisualizerEssentialText>,
    val horizontalPaddingPx: Int,
    val verticalPaddingPx: Int,
    /** All steps in the current scenario, or null when a stable envelope is unavailable. */
    val sequence: List<List<VisualizerEssentialText>>? = null,
    val stepsCard: VisualizerStepsCardMetrics? = null,
    /** Optional independent sequence-wide groups, in rendered order. */
    val sequenceGroups: List<IntRange>? = null
)

/** Geometry needed for the existing StepsCard header row/stack decision. */
internal data class VisualizerStepsCardMetrics(
    val labelWidthPx: Int,
    val counterWidthsPx: Map<String, Int>,
    val headerGapPx: Int,
    val sectionGapPx: Int,
    val prefixCount: Int = 0,
    val prefixSpacingPx: Int = 0,
    val cardHorizontalPaddingPx: Int = 0,
    val cardVerticalPaddingPx: Int = 0
)

/** Smallest outer width that leaves at least one pixel for the measured card content. */
internal fun visualizerMinimumDetailsWidth(requirements: VisualizerDetailsRequirements): Int? {
    val outerPadding = requirements.horizontalPaddingPx
    val cardPadding = requirements.stepsCard?.cardHorizontalPaddingPx ?: 0
    if (outerPadding < 0 || cardPadding < 0) return null
    val width = outerPadding.toLong() + cardPadding.toLong() + 1L
    return width.takeIf { it <= Int.MAX_VALUE }?.toInt()
}

/** A missing report may be transient; an explicitly invalid report is never replaced. */
internal fun visualizerRetainedDetails(
    current: VisualizerDetailsRequirements?, previous: VisualizerDetailsRequirements?, hasStableScenario: Boolean
): VisualizerDetailsRequirements? = current ?: previous?.takeIf { hasStableScenario && it.sequence != null }

/** All geometry and presentation inputs that can invalidate a retained measurement owner. */
internal data class VisualizerAllocationScope(
    val scenario: Any?, val width: Int, val height: Int, val gap: Int,
    val visualWeight: Float, val detailsSpacing: Float, val detailsScrollable: Boolean,
    val density: Float, val fontScale: Float
)

/** A scenario report is usable only if it contains the actual displayed step. */
internal fun visualizerVerifiedDetailsSequence(
    sequence: List<List<VisualizerEssentialText>>?,
    current: List<VisualizerEssentialText>,
    stepIndex: Int,
    totalSteps: Int
): List<List<VisualizerEssentialText>>? =
    sequence?.takeIf { totalSteps > 0 && it.size == totalSteps && it.getOrNull(stepIndex) == current }

/** Per-modal exchange. A missing report means that the existing consumer is not yet integrated. */
internal class VisualizerRequirementsOwner(val hasStableScenario: Boolean = false) {
    var details by mutableStateOf<VisualizerDetailsRequirements?>(null)
    val scenes = mutableStateMapOf<Any, VisualizerSceneRequirements>()
    val expectedSceneIdentities = mutableStateMapOf<Any, VisualizerExpectedSceneIdentity>()
    val invalidSceneEnvelopes = mutableStateMapOf<Any, Boolean>()
    val responsiveHeaps = mutableStateMapOf<Any, ResponsiveHeapRequirements>()
    val viewportMeasurements = mutableStateMapOf<Any, VisualizerViewportMeasurement>()
}

internal data class VisualizerViewportMeasurement(
    val viewport: IntSize, val content: IntSize, val sequenceIdentity: Any?,
    val automaticFitScale: Float, val hasUserInteracted: Boolean
)

internal sealed class VisualizerAllocationOutcome<out T> {
    data class Valid<T>(val allocation: T) : VisualizerAllocationOutcome<T>()
    object MissingOrInvalidMeasurement : VisualizerAllocationOutcome<Nothing>()
    object StaleOrIncompatibleReport : VisualizerAllocationOutcome<Nothing>()
    object NoValidCandidate : VisualizerAllocationOutcome<Nothing>()
    data class InsufficientSpace(
        val detailsWidthPx: Int, val availableHeightPx: Int, val requiredHeightPx: Int,
        val limitingStep: Int, val content: List<VisualizerEssentialText>
    ) : VisualizerAllocationOutcome<Nothing>()
}

/** A deficit is established only if essential text alone exceeds the entire available height. */
internal fun <T> resolveVisualizerAllocation(
    requirements: VisualizerDetailsRequirements?, sceneAvailable: Boolean, stale: Boolean,
    maximumDetailsWidthPx: Int, availableDetailsHeightPx: Int,
    measureHeight: (String, TextStyle, Int) -> Int,
    allocate: ((String, TextStyle, Int) -> Int) -> T?
): VisualizerAllocationOutcome<T> {
    if (stale) return VisualizerAllocationOutcome.StaleOrIncompatibleReport
    val sequence = requirements?.sequence ?: return VisualizerAllocationOutcome.MissingOrInvalidMeasurement
    if (sequence.isEmpty() || !sceneAvailable || maximumDetailsWidthPx <= 0 || availableDetailsHeightPx < 0)
        return VisualizerAllocationOutcome.MissingOrInvalidMeasurement
    var invalid = false
    var widthOverflow = false
    val cachedHeight = allocationMeasurementCache(measureHeight)
    val measure: (String, TextStyle, Int) -> Int = { text, style, width ->
        cachedHeight(text, style, width).also {
            if (it == VISUALIZER_TEXT_WIDTH_OVERFLOW) widthOverflow = true
            else if (it < 0) invalid = true
        }
    }
    val result = allocate(measure)
    if (invalid) return VisualizerAllocationOutcome.MissingOrInvalidMeasurement
    if (result != null) return VisualizerAllocationOutcome.Valid(result)
    if (requirements.sequenceGroups != null) {
        return when (val grouped = measureVisualizerSequenceAtWidth(requirements, sequence, maximumDetailsWidthPx, measure)) {
            is VisualizerWidthMeasurement.Valid -> if (grouped.heightPx > availableDetailsHeightPx)
                VisualizerAllocationOutcome.InsufficientSpace(maximumDetailsWidthPx, availableDetailsHeightPx,
                    grouped.heightPx, -1, emptyList()) else VisualizerAllocationOutcome.NoValidCandidate
            VisualizerWidthMeasurement.TooNarrow -> VisualizerAllocationOutcome.NoValidCandidate
            VisualizerWidthMeasurement.Invalid -> VisualizerAllocationOutcome.MissingOrInvalidMeasurement
        }
    }
    var required = 0
    var limiting = 0
    for ((index, step) in sequence.withIndex()) {
        widthOverflow = false
        val height = measureVisualizerDetails(requirements.copy(text = step), maximumDetailsWidthPx, measure)
            ?: return if (widthOverflow && !invalid) VisualizerAllocationOutcome.NoValidCandidate
                else VisualizerAllocationOutcome.MissingOrInvalidMeasurement
        if (height > required) { required = height; limiting = index }
    }
    if (invalid) return VisualizerAllocationOutcome.MissingOrInvalidMeasurement
    return if (required > availableDetailsHeightPx)
        VisualizerAllocationOutcome.InsufficientSpace(maximumDetailsWidthPx, availableDetailsHeightPx,
            required, limiting, sequence[limiting])
    else VisualizerAllocationOutcome.NoValidCandidate
}

internal fun visualizerCurrentViewportMeasurement(
    measuredViewport: IntSize, measuredContent: IntSize, stateViewport: IntSize, stateContent: IntSize,
    sequenceIdentity: Any?, automaticFitScale: Float, hasUserInteracted: Boolean
): VisualizerViewportMeasurement? {
    if (measuredViewport.width <= 0 || measuredViewport.height <= 0 || measuredContent.width <= 0 ||
        measuredContent.height <= 0 || measuredViewport != stateViewport || measuredContent != stateContent ||
        !automaticFitScale.isFinite() || automaticFitScale <= 0f) return null
    return VisualizerViewportMeasurement(measuredViewport, measuredContent, sequenceIdentity, automaticFitScale, hasUserInteracted)
}

/** A responsive renderer's actual initial fit, not a synthetic scene footprint. */
internal data class ResponsiveHeapRequirements(
    val counts: Pair<Int, Int>,
    val referenceScale: Float,
    val sequenceIdentity: Any?
)

internal fun heapCandidateContentSize(counts: Pair<Int, Int>, widthPx: Int, heightPx: Int, density: Float): IntSize? {
    if (widthPx <= 0 || heightPx <= 0 || !density.isFinite() || density <= 0f) return null
    val widthDp = widthPx / density
    val heightDp = heightPx / density
    val layout = HeapSceneLayout.calculateLayout(counts.first, counts.second, widthDp, heightDp)
    val canvasWidth = (maxOf(widthDp, layout.requiredSceneWidth) * density).roundToInt().coerceAtLeast(1)
    val canvasHeight = (maxOf(heightDp, layout.requiredSceneHeight) * density).roundToInt().coerceAtLeast(1)
    return IntSize(canvasWidth, canvasHeight)
}

internal fun heapCandidateFit(counts: Pair<Int, Int>, widthPx: Int, heightPx: Int, density: Float): Float? {
    val content = heapCandidateContentSize(counts, widthPx, heightPx, density) ?: return null
    return minOf(1f, widthPx.toFloat() / content.width, heightPx.toFloat() / content.height)
}

internal fun allocateResponsiveHeapColumn(
    widthPx: Int, heightPx: Int, gapPx: Int, preferredDetailsPx: Int,
    heap: ResponsiveHeapRequirements, density: Float, requirements: VisualizerDetailsRequirements,
    measureHeight: (String, TextStyle, Int) -> Int
): VisualizerVerticalAllocation? {
    if (widthPx <= 0 || heightPx <= 0 || gapPx < 0 || gapPx >= heightPx || preferredDetailsPx <= 0 ||
        !heap.referenceScale.isFinite() || heap.referenceScale <= 0f) return null
    val sequence = requirements.sequence?.takeIf { it.isNotEmpty() } ?: return null
    var required = 0
    for (step in sequence) {
        required = maxOf(required, measureVisualizerDetails(requirements.copy(text = step), widthPx, measureHeight) ?: return null)
    }
    val available = heightPx - gapPx
    val first = maxOf(1, required)
    if (first >= available) return null
    fun sceneFits(details: Int): Boolean {
        val fit = heapCandidateFit(heap.counts, widthPx, available - details, density) ?: return false
        return fit >= heap.referenceScale
    }
    if (!sceneFits(first)) return null
    var low = first
    var high = available - 1
    while (low < high) {
        val middle = low + (high - low + 1) / 2
        if (sceneFits(middle)) low = middle else high = middle - 1
    }
    val details = preferredDetailsPx.coerceIn(first, low)
    return VisualizerVerticalAllocation(available - details, details, required)
}

/** Search candidate widths, retaining the actual initial fit and the entire text sequence. */
internal fun allocateResponsiveHeapRow(
    widthPx: Int, heightPx: Int, gapPx: Int, preferredDetailsPx: Int,
    heap: ResponsiveHeapRequirements, density: Float, requirements: VisualizerDetailsRequirements,
    measureHeight: (String, TextStyle, Int) -> Int
): VisualizerHorizontalAllocation? = allocateResponsiveHeapRow(widthPx, heightPx, gapPx, preferredDetailsPx,
    heap, density, requirements, null, measureHeight)

internal fun allocateResponsiveHeapRow(
    widthPx: Int, heightPx: Int, gapPx: Int, preferredDetailsPx: Int,
    heap: ResponsiveHeapRequirements, density: Float, requirements: VisualizerDetailsRequirements,
    cache: VisualizerMeasurementCache?, measureHeight: (String, TextStyle, Int) -> Int
): VisualizerHorizontalAllocation? {
    if (widthPx <= 0 || heightPx <= 0 || gapPx < 0 || gapPx >= widthPx || preferredDetailsPx <= 0 ||
        requirements.horizontalPaddingPx < 0 || !heap.referenceScale.isFinite() || heap.referenceScale <= 0f) return null
    val sequence = requirements.sequence?.takeIf { it.isNotEmpty() } ?: return null
    val available = widthPx - gapPx
    val first = visualizerMinimumDetailsWidth(requirements) ?: return null
    if (first >= available) return null
    fun sceneFits(details: Int): Boolean {
        val fit = heapCandidateFit(heap.counts, available - details, heightPx, density) ?: return false
        return fit >= heap.referenceScale
    }
    if (!sceneFits(first)) return null
    var low = first
    var high = available - 1
    while (low < high) {
        val middle = low + (high - low + 1) / 2
        if (sceneFits(middle)) low = middle else high = middle - 1
    }
    val maxDetails = low
    val heights = mutableMapOf<Int, VisualizerWidthMeasurement>()
    fun heightAt(width: Int) = heights.getOrPut(width) { cache?.sequenceHeight(requirements, sequence, width, measureHeight)
        ?: measureVisualizerSequenceAtWidth(requirements, sequence, width, measureHeight) }
    val maxHeight = heightAt(maxDetails) as? VisualizerWidthMeasurement.Valid ?: return null
    if (maxHeight.heightPx > heightPx) return null
    low = preferredDetailsPx.coerceIn(first, maxDetails)
    high = maxDetails
    while (low < high) {
        val middle = low + (high - low) / 2
        when (val measured = heightAt(middle)) {
            is VisualizerWidthMeasurement.Valid -> if (measured.heightPx <= heightPx) high = middle else low = middle + 1
            VisualizerWidthMeasurement.TooNarrow -> low = middle + 1
            VisualizerWidthMeasurement.Invalid -> return null
        }
    }
    val height = (heightAt(low) as? VisualizerWidthMeasurement.Valid)?.heightPx ?: return null
    return if (height <= heightPx) VisualizerHorizontalAllocation(available - low, low, height) else null
}

internal val LocalVisualizerRequirements = staticCompositionLocalOf<VisualizerRequirementsOwner?> { null }
internal val LocalVisualizerSceneRequirements = staticCompositionLocalOf<VisualizerRequirementsOwner?> { null }

internal data class VisualizerTimelineEntry(val operation: String, val explanation: String)

@Composable
internal fun ReportVisualizerDetails(requirements: VisualizerDetailsRequirements) {
    val owner = LocalVisualizerRequirements.current
    DisposableEffect(owner) { onDispose { owner?.details = null } }
    SideEffect { owner?.details = requirements }
}

/** Measured canvas bounds and fit; a later allocation must not interpret a missing report as empty. */
internal data class VisualizerSceneRequirements(
    val widthPx: Int,
    val heightPx: Int,
    val automaticFitScale: Float,
    val hasUserInteracted: Boolean,
    val sequenceIdentity: Any? = null,
    /** Identity includes the natural envelope; viewport-dependent fit reports may vary. */
    val stableAllocationIdentity: Boolean = false
)

internal fun visualizerSceneAllocationKey(scene: VisualizerSceneRequirements?): Any? =
    if (scene?.stableAllocationIdentity == true) scene.sequenceIdentity else scene

/** Identity known before the current child measurement is available. */
internal data class VisualizerExpectedSceneIdentity(val sequenceIdentity: Any?, val requiresEnvelope: Boolean = true)

internal fun visualizerExpectedSceneIdentity(
    requiresEnvelope: Boolean, envelope: IntSize?, sequenceIdentity: Any?
): VisualizerExpectedSceneIdentity? {
    if (requiresEnvelope && (envelope == null || envelope.width <= 0 || envelope.height <= 0)) return null
    if (!requiresEnvelope && sequenceIdentity == null) return null
    return VisualizerExpectedSceneIdentity(sequenceIdentity, requiresEnvelope)
}

internal fun visualizerSceneIdentityIncompatible(
    expected: VisualizerExpectedSceneIdentity?, reference: VisualizerSceneRequirements?
): Boolean = expected != null && reference != null && expected.sequenceIdentity != reference.sequenceIdentity

internal fun visualizerHeapIdentityIncompatible(
    expected: VisualizerExpectedSceneIdentity?, reference: ResponsiveHeapRequirements?
): Boolean = expected != null && reference != null && expected.sequenceIdentity != reference.sequenceIdentity

internal fun visualizerPendingIdentityIncompatible(
    expected: VisualizerExpectedSceneIdentity?, scene: VisualizerSceneRequirements?,
    heap: ResponsiveHeapRequirements?, useHeap: Boolean, hasCurrentScene: Boolean
): Boolean {
    if (expected != null && expected.requiresEnvelope && useHeap) return true
    if (expected != null && !expected.requiresEnvelope && !useHeap && !hasCurrentScene) return true
    return if (useHeap) visualizerHeapIdentityIncompatible(expected, heap)
        else visualizerSceneIdentityIncompatible(expected, scene)
}

/** A retained single-scene reference cannot represent multiple independent viewport sources. */
internal fun visualizerAmbiguousSceneSources(scenes: Int, identities: Int, heaps: Int, viewports: Int): Boolean =
    scenes > 1 || identities > 1 || heaps > 1 || viewports > 1 || (scenes > 0 && heaps > 0)

internal fun visualizerSceneExceedsEnvelope(envelope: IntSize?, content: IntSize): Boolean =
    envelope != null && envelope.width > 0 && envelope.height > 0 &&
        content.width > 0 && content.height > 0 &&
        (content.width > envelope.width || content.height > envelope.height)

/** An expected but absent envelope is an unverified scene, even when a prior report exists. */
internal fun visualizerInvalidSceneEnvelope(
    requiresEnvelope: Boolean, envelope: IntSize?, measuredContent: IntSize?
): Boolean {
    if (requiresEnvelope && (envelope == null || envelope.width <= 0 || envelope.height <= 0)) return true
    return envelope != null && envelope.width > 0 && envelope.height > 0 &&
        measuredContent != null && measuredContent.width > 0 && measuredContent.height > 0 && envelope != measuredContent
}

/** Keep a scenario's first automatic-fit reference through playback and gestures. */
internal fun visualizerSceneReference(
    previous: VisualizerSceneRequirements?,
    report: VisualizerSceneRequirements?,
    hasDetailsSequence: Boolean
): VisualizerSceneRequirements? {
    if (!hasDetailsSequence) return null
    if (report == null) return previous
    if (previous != null && previous.sequenceIdentity == report.sequenceIdentity) return previous
    return report.takeUnless { it.hasUserInteracted }
}

/** Only a caller-supplied sequence envelope may authorize a modal allocation. */
internal fun visualizerSequenceSceneReport(
    envelope: IntSize?,
    currentContent: IntSize,
    viewport: IntSize,
    automaticFitScale: Float,
    hasUserInteracted: Boolean,
    sequenceIdentity: Any? = null
): VisualizerSceneRequirements? {
    if (envelope == null || envelope.width <= 0 || envelope.height <= 0 ||
        viewport.width <= 0 || viewport.height <= 0 || currentContent.width <= 0 || currentContent.height <= 0 ||
        envelope.width < currentContent.width || envelope.height < currentContent.height ||
        !automaticFitScale.isFinite() || automaticFitScale <= 0f
    ) return null
    return VisualizerSceneRequirements(envelope.width, envelope.height, automaticFitScale, hasUserInteracted, sequenceIdentity)
}

/** The child's actual fit is authoritative for an envelope only at identical dimensions. */
internal fun visualizerActualChildSceneReport(
    envelope: IntSize?,
    currentContent: IntSize,
    viewport: IntSize,
    automaticFitScale: Float,
    hasUserInteracted: Boolean,
    sequenceIdentity: Any? = null
): VisualizerSceneRequirements? =
    if (envelope != currentContent) null else visualizerSequenceSceneReport(
        envelope, currentContent, viewport, automaticFitScale, hasUserInteracted, sequenceIdentity
    )

internal data class VisualizerHorizontalAllocation(
    val visualWidthPx: Int,
    val detailsWidthPx: Int,
    val requiredDetailsHeightPx: Int
)

internal data class VisualizerVerticalAllocation(
    val visualHeightPx: Int,
    val detailsHeightPx: Int,
    val requiredDetailsHeightPx: Int
)

/** Recover only space beyond the already fitted scene footprint, never the footprint itself. */
internal fun preferredDetailsWithoutSceneSurplus(available: Int, preferred: Int, scene: VisualizerSceneRequirements): Int {
    if (available <= 0 || preferred <= 0 || scene.heightPx <= 0 ||
        !scene.automaticFitScale.isFinite() || scene.automaticFitScale <= 0f || scene.hasUserInteracted) return preferred
    val footprint = ceil(scene.heightPx.toDouble() * scene.automaticFitScale.toDouble())
    if (!footprint.isFinite() || footprint <= 0.0 || footprint >= available.toDouble()) return preferred
    return maxOf(preferred, available - footprint.toInt())
}

/** Allocate a whole scenario in a stacked layout while retaining the fitted scene footprint. */
internal fun allocateVisualizerVerticalPanes(
    widthPx: Int,
    heightPx: Int,
    gapPx: Int,
    preferredDetailsPx: Int,
    scene: VisualizerSceneRequirements,
    requirements: VisualizerDetailsRequirements,
    measureHeight: (String, TextStyle, Int) -> Int
): VisualizerVerticalAllocation? {
    if (widthPx <= 0 || heightPx <= 0 || gapPx < 0 || gapPx >= heightPx ||
        preferredDetailsPx <= 0 || scene.widthPx <= 0 || scene.heightPx <= 0 ||
        !scene.automaticFitScale.isFinite() || scene.automaticFitScale <= 0f || scene.hasUserInteracted
    ) return null
    val sequence = requirements.sequence?.takeIf { it.isNotEmpty() } ?: return null
    val sceneWidth = ceil(scene.widthPx.toDouble() * scene.automaticFitScale).toLong()
    val sceneHeight = ceil(scene.heightPx.toDouble() * scene.automaticFitScale).toLong()
    val availableHeight = heightPx - gapPx
    if (sceneWidth <= 0L || sceneWidth > widthPx || sceneHeight <= 0L || sceneHeight >= availableHeight) return null
    val requiredDetails = (measureVisualizerSequenceAtWidth(requirements, sequence, widthPx, measureHeight)
        as? VisualizerWidthMeasurement.Valid)?.heightPx ?: return null
    val maxDetails = availableHeight - sceneHeight.toInt()
    if (requiredDetails > maxDetails) return null
    val detailsHeight = maxOf(requiredDetails, preferredDetailsPx.coerceAtMost(maxDetails))
    return VisualizerVerticalAllocation(availableHeight - detailsHeight, detailsHeight, requiredDetails)
}

/**
 * Choose the smallest details pane that fits every provided step without reducing the
 * previously measured fitted scene. Null means missing/invalid/infeasible requirements.
 */
internal fun allocateVisualizerHorizontalPanes(
    widthPx: Int,
    heightPx: Int,
    gapPx: Int,
    preferredDetailsPx: Int,
    scene: VisualizerSceneRequirements,
    requirements: VisualizerDetailsRequirements,
    measureHeight: (String, TextStyle, Int) -> Int
): VisualizerHorizontalAllocation? = allocateVisualizerHorizontalPanes(widthPx, heightPx, gapPx,
    preferredDetailsPx, scene, requirements, null, measureHeight)

internal fun allocateVisualizerHorizontalPanes(
    widthPx: Int, heightPx: Int, gapPx: Int, preferredDetailsPx: Int,
    scene: VisualizerSceneRequirements, requirements: VisualizerDetailsRequirements,
    cache: VisualizerMeasurementCache?, measureHeight: (String, TextStyle, Int) -> Int
): VisualizerHorizontalAllocation? {
    if (widthPx <= 0 || heightPx <= 0 || gapPx < 0 || gapPx >= widthPx ||
        preferredDetailsPx <= 0 || scene.widthPx <= 0 || scene.heightPx <= 0 ||
        !scene.automaticFitScale.isFinite() || scene.automaticFitScale <= 0f || scene.hasUserInteracted
    ) return null
    val sequence = requirements.sequence?.takeIf { it.isNotEmpty() } ?: return null
    val sceneWidth = ceil(scene.widthPx.toDouble() * scene.automaticFitScale).toLong()
    val sceneHeight = ceil(scene.heightPx.toDouble() * scene.automaticFitScale).toLong()
    val availableWidth = widthPx - gapPx
    if (sceneWidth <= 0L || sceneWidth >= availableWidth || sceneHeight > heightPx) return null
    val maxDetails = availableWidth - sceneWidth.toInt()
    val minimumDetails = visualizerMinimumDetailsWidth(requirements) ?: return null
    if (minimumDetails > maxDetails) return null
    val minDetails = maxOf(preferredDetailsPx.coerceAtMost(maxDetails), minimumDetails)
    val heights = mutableMapOf<Int, VisualizerWidthMeasurement>()
    fun heightAt(width: Int) = heights.getOrPut(width) { cache?.sequenceHeight(requirements, sequence, width, measureHeight)
        ?: measureVisualizerSequenceAtWidth(requirements, sequence, width, measureHeight) }
    val maxHeight = heightAt(maxDetails) as? VisualizerWidthMeasurement.Valid ?: return null
    if (maxHeight.heightPx > heightPx) return null
    var low = minDetails
    var high = maxDetails
    while (low < high) {
        val middle = low + (high - low) / 2
        when (val measured = heightAt(middle)) {
            is VisualizerWidthMeasurement.Valid -> if (measured.heightPx <= heightPx) high = middle else low = middle + 1
            VisualizerWidthMeasurement.TooNarrow -> low = middle + 1
            VisualizerWidthMeasurement.Invalid -> return null
        }
    }
    val height = (heightAt(low) as? VisualizerWidthMeasurement.Valid)?.heightPx ?: return null
    if (height > heightPx) return null
    return VisualizerHorizontalAllocation(availableWidth - low, low, height)
}

internal sealed class VisualizerWidthMeasurement {
    data class Valid(val heightPx: Int) : VisualizerWidthMeasurement()
    object TooNarrow : VisualizerWidthMeasurement()
    object Invalid : VisualizerWidthMeasurement()
}

/** Distinguish an unrepresentable glyph at this width from malformed requirements. */
private fun measureVisualizerSequenceAtWidth(
    requirements: VisualizerDetailsRequirements,
    sequence: List<List<VisualizerEssentialText>>,
    width: Int,
    measureHeight: (String, TextStyle, Int) -> Int
): VisualizerWidthMeasurement {
    val groups = requirements.sequenceGroups
    if (groups != null) {
        if (sequence.isEmpty() || requirements.stepsCard != null || requirements.horizontalPaddingPx < 0 ||
            requirements.verticalPaddingPx < 0 || width <= requirements.horizontalPaddingPx || groups.isEmpty()) return VisualizerWidthMeasurement.Invalid
        val count = sequence.first().size
        if (sequence.any { it.size != count } || groups.flatMap { it.toList() } != (0 until count).toList())
            return VisualizerWidthMeasurement.Invalid
        val textWidth = width - requirements.horizontalPaddingPx
        var total = requirements.verticalPaddingPx.toLong()
        for (group in groups) {
            var groupMax = 0
            for (step in sequence) {
                var invalid = false
                var overflow = false
                val height = measureVisualizerEssentialText(textWidth, step.slice(group)) { text, style, available ->
                    measureHeight(text, style, available).also {
                        if (it == VISUALIZER_TEXT_WIDTH_OVERFLOW) overflow = true else if (it < 0) invalid = true
                    }
                }
                if (invalid) return VisualizerWidthMeasurement.Invalid
                if (overflow) return VisualizerWidthMeasurement.TooNarrow
                if (height == null) return VisualizerWidthMeasurement.Invalid
                groupMax = maxOf(groupMax, height)
            }
            total += groupMax
            if (total > Int.MAX_VALUE) return VisualizerWidthMeasurement.Invalid
        }
        return VisualizerWidthMeasurement.Valid(total.toInt())
    }
    var maximum = 0
    for (step in sequence) {
        var tooNarrow = false
        var invalid = false
        val height = measureVisualizerDetails(requirements.copy(text = step), width) { text, style, available ->
            measureHeight(text, style, available).also {
                if (it == VISUALIZER_TEXT_WIDTH_OVERFLOW) tooNarrow = true
                else if (it < 0) invalid = true
            }
        }
        if (invalid) return VisualizerWidthMeasurement.Invalid
        if (tooNarrow) return VisualizerWidthMeasurement.TooNarrow
        if (height == null) return VisualizerWidthMeasurement.Invalid
        maximum = maxOf(maximum, height)
    }
    return VisualizerWidthMeasurement.Valid(maximum)
}

/** Measures a complete group at one actual candidate width; null denotes invalid measurements. */
internal fun measureVisualizerEssentialText(
    widthPx: Int,
    content: List<VisualizerEssentialText>,
    measureHeight: (String, TextStyle, Int) -> Int
): Int? {
    if (widthPx <= 0) return null
    var total = 0L
    for (item in content) {
        val height = measureHeight(item.text, item.style, widthPx)
        if (height < 0) return null
        total += height.toLong()
        if (total > Int.MAX_VALUE) return null
    }
    return total.toInt()
}

/** Maximum natural height of the actual status variants at one header width. */
internal fun measureVisualizerStatusEnvelope(
    widthPx: Int,
    variants: List<VisualizerEssentialText>,
    measureHeight: (String, TextStyle, Int) -> Int
): Int? {
    if (widthPx <= 0 || variants.isEmpty()) return null
    var maximum = 0
    for (variant in variants) {
        val height = measureHeight(variant.text, variant.style, widthPx)
        if (height < 0) return null
        maximum = maxOf(maximum, height)
    }
    return maximum
}

/** Required panel height at the supplied outer width, using the same text measurement as its UI. */
internal fun measureVisualizerDetails(
    requirements: VisualizerDetailsRequirements,
    outerWidthPx: Int,
    measureHeight: (String, TextStyle, Int) -> Int
): Int? {
    if (requirements.horizontalPaddingPx < 0 || requirements.verticalPaddingPx < 0 ||
        outerWidthPx <= requirements.horizontalPaddingPx
    ) return null
    val contentWidth = outerWidthPx - requirements.horizontalPaddingPx
    val card = requirements.stepsCard
    val content = if (card == null) {
        measureVisualizerEssentialText(contentWidth, requirements.text, measureHeight) ?: return null
    } else {
        val all = requirements.text
        if (card.prefixCount < 0 || card.prefixCount > all.size || card.prefixSpacingPx < 0 ||
            card.cardHorizontalPaddingPx < 0 || card.cardVerticalPaddingPx < 0 ||
            contentWidth <= card.cardHorizontalPaddingPx) return null
        val prefix = all.take(card.prefixCount)
        val items = all.drop(card.prefixCount)
        if (items.size !in 3..4 || card.labelWidthPx < 0 || card.headerGapPx < 0 || card.sectionGapPx < 0) return null
        val cardWidth = contentWidth - card.cardHorizontalPaddingPx
        val counterWidth = card.counterWidthsPx[items[1].text] ?: return null
        if (counterWidth < 0) return null
        val labelHeight = measureHeight(items[0].text, items[0].style, cardWidth)
        val counterHeight = measureHeight(items[1].text, items[1].style, cardWidth)
        if (labelHeight < 0 || counterHeight < 0) return null
        val stack = visualizerStepHeaderNeedsStack(cardWidth, card.labelWidthPx, counterWidth, card.headerGapPx)
        val header = if (stack) labelHeight.toLong() + counterHeight else maxOf(labelHeight, counterHeight).toLong()
        val body = measureVisualizerEssentialText(cardWidth, items.drop(2), measureHeight) ?: return null
        val prefixHeight = measureVisualizerEssentialText(contentWidth, prefix, measureHeight) ?: return null
        val total = header + body + card.sectionGapPx.toLong() * (items.size - 2) + prefixHeight +
            card.prefixSpacingPx.toLong() + card.cardVerticalPaddingPx
        if (total > Int.MAX_VALUE) return null
        total.toInt()
    }
    val total = content.toLong() + requirements.verticalPaddingPx.toLong()
    return if (total <= Int.MAX_VALUE) total.toInt() else null
}

/** True only when every measured essential region fits in the available space. */
internal fun visualizerEssentialsFit(available: Float, vararg required: Float): Boolean =
    available.isFinite() && available >= 0f &&
        required.all { it.isFinite() && it >= 0f } &&
        required.sum() <= available

/** Both unwrapped labels and their intervening gap must fit at the measured width. */
internal fun visualizerTwoLabelsFitRow(width: Int, first: Int, second: Int, gap: Int): Boolean =
    width > 0 && first > 0 && second > 0 && gap >= 0 &&
        first.toLong() + second.toLong() + gap <= width.toLong()

/** Complete measured requirements, including gaps and padding, in the same units as available. */
internal data class VisualizerEssentialSpace(
    val available: Float,
    val required: Float,
    val fits: Boolean,
    val deficit: Float
)

internal fun visualizerEssentialSpace(available: Float, vararg regions: Float): VisualizerEssentialSpace? {
    if (!available.isFinite() || available < 0f || regions.any { !it.isFinite() || it < 0f }) return null
    val required = regions.sum()
    if (!required.isFinite()) return null
    return VisualizerEssentialSpace(available, required, required <= available, (required - available).coerceAtLeast(0f))
}
