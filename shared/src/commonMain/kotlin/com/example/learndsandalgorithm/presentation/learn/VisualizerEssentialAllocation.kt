package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Text and its actual rendering style, retained so a parent can measure candidate pane widths. */
internal data class VisualizerEssentialText(val text: String, val style: TextStyle)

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
    val stepsCard: VisualizerStepsCardMetrics? = null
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
    val measure: (String, TextStyle, Int) -> Int = { text, style, width ->
        measureHeight(text, style, width).also { if (it < 0) invalid = true }
    }
    val result = allocate(measure)
    if (invalid) return VisualizerAllocationOutcome.MissingOrInvalidMeasurement
    if (result != null) return VisualizerAllocationOutcome.Valid(result)
    var required = 0
    var limiting = 0
    for ((index, step) in sequence.withIndex()) {
        val height = measureVisualizerDetails(requirements.copy(text = step), maximumDetailsWidthPx, measure)
            ?: return VisualizerAllocationOutcome.MissingOrInvalidMeasurement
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
): VisualizerHorizontalAllocation? {
    if (widthPx <= 0 || heightPx <= 0 || gapPx < 0 || gapPx >= widthPx || preferredDetailsPx <= 0 ||
        requirements.horizontalPaddingPx < 0 || !heap.referenceScale.isFinite() || heap.referenceScale <= 0f) return null
    val sequence = requirements.sequence?.takeIf { it.isNotEmpty() } ?: return null
    val available = widthPx - gapPx
    val first = maxOf(1, requirements.horizontalPaddingPx + 1)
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
    fun heightAt(width: Int): Int? {
        var maximum = 0
        for (step in sequence) {
            val height = measureVisualizerDetails(requirements.copy(text = step), width, measureHeight) ?: return null
            maximum = maxOf(maximum, height)
        }
        return maximum
    }
    if ((heightAt(maxDetails) ?: return null) > heightPx) return null
    low = preferredDetailsPx.coerceIn(first, maxDetails)
    high = maxDetails
    while (low < high) {
        val middle = low + (high - low) / 2
        if ((heightAt(middle) ?: return null) <= heightPx) high = middle else low = middle + 1
    }
    val height = heightAt(low) ?: return null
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
    val sequenceIdentity: Any? = null
)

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
    var requiredDetails = 0
    for (step in sequence) {
        val measured = measureVisualizerDetails(requirements.copy(text = step), widthPx, measureHeight) ?: return null
        requiredDetails = maxOf(requiredDetails, measured)
    }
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
    if (requirements.horizontalPaddingPx < 0 || requirements.horizontalPaddingPx >= maxDetails) return null
    val minDetails = maxOf(preferredDetailsPx.coerceAtMost(maxDetails), requirements.horizontalPaddingPx + 1)
    fun heightAt(width: Int): Int? {
        var maximum = 0
        for (step in sequence) {
            val height = measureVisualizerDetails(requirements.copy(text = step), width, measureHeight) ?: return null
            maximum = maxOf(maximum, height)
        }
        return maximum
    }
    val maxHeight = heightAt(maxDetails) ?: return null
    if (maxHeight > heightPx) return null
    var low = minDetails
    var high = maxDetails
    while (low < high) {
        val middle = low + (high - low) / 2
        val measured = heightAt(middle) ?: return null
        if (measured <= heightPx) high = middle else low = middle + 1
    }
    val height = heightAt(low) ?: return null
    if (height > heightPx) return null
    return VisualizerHorizontalAllocation(availableWidth - low, low, height)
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
