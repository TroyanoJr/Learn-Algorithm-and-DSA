package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private sealed interface MatrixWidthMeasurement {
    data class Valid(val envelope: MatrixDetailsEnvelope) : MatrixWidthMeasurement
    data object TooNarrow : MatrixWidthMeasurement
    data object Invalid : MatrixWidthMeasurement
}

internal data class MatrixLandscapeObservation(
    val scenario: MatrixScenario, val bodyWidth: Int, val bodyHeight: Int,
    val selectorWidth: Int, val selectorHeight: Int, val selectorGap: Int,
    val sceneWidth: Int, val sceneHeight: Int, val naturalSceneWidth: Int, val naturalSceneHeight: Int,
    val detailsWidth: Int, val requiredAtDetailsWidth: MatrixDetailsEnvelope?,
    val widestDetailsWidth: Int, val requiredAtWidestWidth: MatrixDetailsEnvelope?,
    val heightDeficitAtWidestWidth: Long?, val fitted: Boolean, val reason: String
)

/** Observers are diagnostic only and must not mutate Compose snapshot state during measurement. */
internal val LocalMatrixLandscapeObserver = staticCompositionLocalOf<((MatrixLandscapeObservation) -> Unit)?> { null }

/** Matrix-only row: measure the real selector once, then budget its remaining scene height. */
@Composable
internal fun MatrixLandscapeBody(
    modifier: Modifier, selectorGap: Dp, visualWeight: Float, scenario: MatrixScenario, sequence: List<List<VisualizerEssentialText>>,
    selector: @Composable () -> Unit, scene: @Composable () -> Unit, details: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val observe = LocalMatrixLandscapeObserver.current
    val sceneLayout = rememberMultidimensionalArraySceneLayout()
    val sceneWidth = with(density) { sceneLayout.width.dp.roundToPx() }
    val sceneHeight = with(density) { sceneLayout.height.dp.roundToPx() }
    val rowGap = with(density) { 12.dp.roundToPx() }
    val topGap = with(density) { selectorGap.roundToPx() }
    val operationGap = with(density) { 4.dp.roundToPx() }
    val cache = remember(sequence, density, direction, resolver, measurer) { mutableMapOf<Int, MatrixWidthMeasurement>() }
    fun measureAt(width: Int): MatrixWidthMeasurement = cache.getOrPut(width) {
        var invalid = false
        var overflow = false
        val envelope = matrixMeasureDetailsEnvelope(sequence, width, operationGap) { text, style, textWidth ->
            measurer.visualizerTextHeight(text, style, textWidth).also {
                if (it == VISUALIZER_TEXT_WIDTH_OVERFLOW) overflow = true else if (it < 0) invalid = true
            }
        }
        when {
            invalid -> MatrixWidthMeasurement.Invalid
            overflow -> MatrixWidthMeasurement.TooNarrow
            envelope == null -> MatrixWidthMeasurement.Invalid
            else -> MatrixWidthMeasurement.Valid(envelope)
        }
    }
    Layout(
        modifier = modifier.testTag("matrix-landscape-body"),
        content = {
            Box(Modifier.testTag("matrix-scene-selector")) { selector() }
            Box(Modifier.fillMaxSize().testTag("matrix-scene-pane")) { scene() }
            Box(Modifier.fillMaxSize().testTag("matrix-details-pane")) { details() }
        }
    ) { children, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val available = (width - rowGap).coerceAtLeast(0)
        val preferredDetailsWidth = if (visualWeight.isFinite() && visualWeight > 0f)
            (available / (visualWeight + 1f)).toInt().coerceIn(0, available) else available / 2
        val preferredScene = available - preferredDetailsWidth
        val selectorPlaceable = children[0].measure(Constraints(maxWidth = preferredScene, maxHeight = Constraints.Infinity))
        val sceneAvailableHeight = (height - selectorPlaceable.height - topGap).coerceAtLeast(0)
        val minimumScene = selectorPlaceable.width.coerceAtLeast(1)
        val maxDetails = (available - minimumScene).coerceAtLeast(0)
        var chosenDetails: Int? = null
        if (width > rowGap && height > 0 && sceneWidth > 0 && sceneHeight > 0 && sceneAvailableHeight > 0 && maxDetails > 0) {
            val maxResult = measureAt(maxDetails)
            if (maxResult is MatrixWidthMeasurement.Valid && maxResult.envelope.total <= height.toLong()) {
                var low = 1
                var high = maxDetails
                var invalid = false
                while (low < high && !invalid) {
                    val middle = low + (high - low) / 2
                    when (val result = measureAt(middle)) {
                        is MatrixWidthMeasurement.Valid -> if (result.envelope.total <= height.toLong()) high = middle else low = middle + 1
                        MatrixWidthMeasurement.TooNarrow -> low = middle + 1
                        MatrixWidthMeasurement.Invalid -> invalid = true
                    }
                }
                if (!invalid && (measureAt(low) as? MatrixWidthMeasurement.Valid)?.envelope?.total?.let { it <= height.toLong() } == true) {
                    val bestFitScale = minOf(1.25f, sceneAvailableHeight.toFloat() / sceneHeight)
                    val sceneForHeightFit = ceil(sceneWidth.toDouble() * bestFitScale).toInt().coerceAtLeast(minimumScene)
                    val maxDetailsAtBestSceneFit = available - sceneForHeightFit
                    chosenDetails = if (maxDetailsAtBestSceneFit >= low)
                        preferredDetailsWidth.coerceIn(low, maxDetailsAtBestSceneFit) else low
                }
            }
        }
        // The established weighted split remains a recoverable fallback when no complete fit is known.
        val detailsWidth = (chosenDetails ?: (available - preferredScene)).coerceIn(0, available)
        val visualWidth = available - detailsWidth
        val actualRequirements = if (detailsWidth > 0) (measureAt(detailsWidth) as? MatrixWidthMeasurement.Valid)?.envelope else null
        val widestResult = if (maxDetails > 0) measureAt(maxDetails) else null
        val widestRequirements = (widestResult as? MatrixWidthMeasurement.Valid)?.envelope
        val reason = when {
            chosenDetails != null -> "fit"
            sceneAvailableHeight <= 0 -> "selector leaves no scene height"
            maxDetails <= 0 -> "selector leaves no details width"
            widestResult == MatrixWidthMeasurement.TooNarrow -> "widest details width overflows text"
            widestResult == MatrixWidthMeasurement.Invalid -> "invalid text measurement"
            widestRequirements != null && widestRequirements.total > height -> "details height deficit"
            else -> "no valid allocation"
        }
        observe?.invoke(MatrixLandscapeObservation(scenario, width, height, selectorPlaceable.width, selectorPlaceable.height,
            topGap, visualWidth, sceneAvailableHeight, sceneWidth, sceneHeight, detailsWidth, actualRequirements,
            maxDetails, widestRequirements, widestRequirements?.let { (it.total - height).coerceAtLeast(0L) }, chosenDetails != null, reason))
        val scenePlaceable = children[1].measure(Constraints.fixed(visualWidth, sceneAvailableHeight))
        val detailsPlaceable = children[2].measure(Constraints.fixed(detailsWidth, height))
        layout(width, height) {
            selectorPlaceable.placeRelative(0, 0)
            scenePlaceable.placeRelative(0, selectorPlaceable.height + topGap)
            detailsPlaceable.placeRelative(visualWidth + rowGap, 0)
        }
    }
}
