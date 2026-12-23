package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/** A whole scenario keeps one readable typography profile; never resize on individual steps. */
internal fun r1SearchDetailsUseCompact(availableHeightPx: Int, normalRequiredHeightPx: Int?): Boolean =
    normalRequiredHeightPx == null || normalRequiredHeightPx < 0 || availableHeightPx < normalRequiredHeightPx

/** Natural-height search details, using the accepted Trade-offs typography when space is limited. */
internal fun r1SearchDetailsLines(
    base: TextStyle, heading: String, metadata: String, entry: VisualizerTimelineEntry,
    index: Int, totalSteps: Int, compact: Boolean
): List<VisualizerEssentialText> = listOf(
    compactTradeoffLine(base, "CURRENT OPERATION · $heading", Color(0xFF9CA3AF), 10, 12, true),
    compactTradeoffLine(base, entry.operation, Color(0xFFFA6E13), if (compact) 11 else 13, if (compact) 14 else 17, true),
    compactTradeoffLine(base, metadata, Color(0xFF10B981), 10, 12, true),
    compactTradeoffLine(base, "Steps · ${index + 1} / $totalSteps", Color(0xFFFA6E13), if (compact) 11 else 12, if (compact) 14 else 15, true),
    compactTradeoffLine(base, entry.explanation, Color.White, if (compact) 11 else 13, if (compact) 14 else 18)
)

@Composable
internal fun R1SearchDetailsPanel(
    heading: String, operation: String, operationColor: Color, metadata: String,
    explanation: String, stepIndex: Int, totalSteps: Int, isCompleted: Boolean,
    sequence: List<VisualizerTimelineEntry>?
) {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val measurer = rememberTextMeasurer()
    val gap = 2.dp
    val gapPx = with(density) { gap.roundToPx() }
    val entry = VisualizerTimelineEntry(operation, explanation)
    val compactCurrent = r1SearchDetailsLines(base, heading, metadata, entry, stepIndex, totalSteps, true)
    val normalCurrent = r1SearchDetailsLines(base, heading, metadata, entry, stepIndex, totalSteps, false)
    val compactAll = remember(sequence, base, heading, metadata, totalSteps) {
        sequence?.mapIndexed { i, item -> r1SearchDetailsLines(base, heading, metadata, item, i, totalSteps, true) }
    }
    val normalAll = remember(sequence, base, heading, metadata, totalSteps) {
        sequence?.mapIndexed { i, item -> r1SearchDetailsLines(base, heading, metadata, item, i, totalSteps, false) }
    }
    val verifiedCompact = visualizerVerifiedDetailsSequence(compactAll, compactCurrent, stepIndex, totalSteps)
    val verifiedNormal = visualizerVerifiedDetailsSequence(normalAll, normalCurrent, stepIndex, totalSteps)
    // Report the minimum readable envelope, independent of the current accent and chosen profile.
    // Normal is used only if its entire sequence fits inside the actual allocation. This prevents
    // the parent and child from oscillating between competing size reports during playback.
    ReportVisualizerDetails(VisualizerDetailsRequirements(
        compactCurrent, 0, (compactCurrent.size - 1) * gapPx, verifiedCompact
    ))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val width = with(density) { maxWidth.roundToPx() }
        val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
        val normalRequired = remember(verifiedNormal, width, gapPx, density, direction, resolver, measurer) {
            val frames = verifiedNormal ?: return@remember null
            var maximum = 0L
            for (frame in frames) {
                val measured = measureVisualizerEssentialText(width, frame) { text, style, available ->
                    measurer.visualizerTextHeight(text, style, available)
                } ?: return@remember null
                val full = measured.toLong() + (frame.size - 1).toLong() * gapPx
                if (full > Int.MAX_VALUE) return@remember null
                maximum = maxOf(maximum, full)
            }
            maximum.toInt()
        }
        val compact = r1SearchDetailsUseCompact(height, normalRequired)
        val current = if (compact) compactCurrent else normalCurrent
        val textHeight = measureVisualizerEssentialText(width, current) { text, style, available ->
            measurer.visualizerTextHeight(text, style, available)
        }
        val required = textHeight?.toLong()?.plus((current.size - 1).toLong() * gapPx)
        val fits = required != null && required <= height.toLong()
        key(stepIndex) {
            val scroll = rememberScrollState()
            Column(
                Modifier.fillMaxSize().testTag("r1-search-details").let { modifier ->
                    if (fits) modifier else modifier.verticalScroll(scroll).semantics {
                        stateDescription = "Details viewport ${width}x${height}px; required height ${required ?: "unmeasured"}px"
                    }
                },
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                current.forEachIndexed { index, line ->
                    val style = when (index) {
                        1 -> line.style.copy(color = operationColor)
                        3 -> if (isCompleted) line.style.copy(color = Color(0xFF10B981)) else line.style
                        else -> line.style
                    }
                    Text(line.text, style = style)
                }
            }
        }
    }
}

@Composable
internal fun BacktrackingDetailsPanel(
    heading: String, operation: String, operationColor: Color, metadata: String,
    explanation: String, stepIndex: Int, totalSteps: Int, isCompleted: Boolean,
    sequence: List<VisualizerTimelineEntry>? = null
) = R1SearchDetailsPanel(heading, operation, operationColor, metadata, explanation,
    stepIndex, totalSteps, isCompleted, sequence)
