package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.ui.semantics.contentDescription

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val VisualizerDarkBgColor = Color(0xFF111115)
internal val VisualizerDarkCardBgColor = Color(0xFF181820)
internal val VisualizerCardBorderColor = Color(0xFF262634)
internal val VisualizerOrangeAccent = Color(0xFFFA6E13)
internal val VisualizerBlueAccent = Color(0xFF38BDF8)
internal val VisualizerGreenAccent = Color(0xFF10B981)
internal val VisualizerRedAccent = Color(0xFFEF4444)
internal val VisualizerTextPrimary = Color(0xFFFFFFFF)
internal val VisualizerTextSecondary = Color(0xFF9CA3AF)

internal val LocalAutoExpandVisualizer = compositionLocalOf { false }
internal val LocalVisualizerClose = compositionLocalOf<() -> Unit> { {} }

internal fun visualizerStepHeaderNeedsStack(widthPx: Int, labelPx: Int, counterPx: Int, gapPx: Int): Boolean =
    widthPx < 0 || labelPx < 0 || counterPx < 0 || gapPx < 0 ||
        labelPx.toLong() + counterPx.toLong() + gapPx.toLong() > widthPx.toLong()

internal enum class DetailsDensity { NORMAL, COMPACT, VERY_COMPACT }

internal data class StepsCardLayoutMetrics(
    val horizontalPadding: Dp, val verticalPadding: Dp, val sectionGap: Dp,
    val headerGap: Dp, val cornerRadius: Dp
)

internal fun stepsCardLayoutMetrics(density: DetailsDensity): StepsCardLayoutMetrics = when (density) {
    DetailsDensity.NORMAL -> StepsCardLayoutMetrics(12.dp, 12.dp, 4.dp, 8.dp, 12.dp)
    DetailsDensity.COMPACT -> StepsCardLayoutMetrics(8.dp, 6.dp, 2.dp, 8.dp, 8.dp)
    DetailsDensity.VERY_COMPACT -> StepsCardLayoutMetrics(6.dp, 4.dp, 2.dp, 6.dp, 8.dp)
}

internal fun structuredDetailsSpacing(density: DetailsDensity): Dp = when (density) {
    DetailsDensity.NORMAL -> 8.dp
    DetailsDensity.COMPACT -> 4.dp
    DetailsDensity.VERY_COMPACT -> 3.dp
}

internal data class VisualizerStepCardEntry(val displayedIndex: Int, val explanation: String, val footer: String? = null,
    val prefix: List<VisualizerEssentialText> = emptyList())

/** Report the same header branch, typography, padding and spacing used by StepsCard. */
@Composable
internal fun ReportStepsCardDetails(label: String, entries: List<VisualizerStepCardEntry>, index: Int, current: VisualizerStepCardEntry,
    prefixSpacingPx: Int = 0, cardDensity: DetailsDensity = DetailsDensity.NORMAL) {
    val base = LocalTextStyle.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measurer = rememberTextMeasurer()
    val labelStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val counterStyle = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
    val explanationStyle = base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
    val footerStyle = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
    fun texts(entry: VisualizerStepCardEntry) = entry.prefix + listOf(
        VisualizerEssentialText(label, labelStyle),
        VisualizerEssentialText("STEP ${entry.displayedIndex + 1} / ${entries.size}", counterStyle),
        VisualizerEssentialText(entry.explanation, explanationStyle)
    ) + listOfNotNull(entry.footer?.let { VisualizerEssentialText(it, footerStyle) })
    val sequence = remember(entries, label, labelStyle, counterStyle, explanationStyle, footerStyle) { entries.map(::texts) }
    val currentText = texts(current)
    val prefixCount = current.prefix.size
    val compatible = entries.all { it.prefix.size == prefixCount }
    val cardMetrics = stepsCardLayoutMetrics(cardDensity)
    val metrics = remember(sequence, labelStyle, counterStyle, density, measurer, prefixCount, prefixSpacingPx, cardMetrics) {
        val horizontalPadding = with(density) { 2 * cardMetrics.horizontalPadding.roundToPx() }
        val verticalPadding = with(density) { 2 * cardMetrics.verticalPadding.roundToPx() }
        VisualizerStepsCardMetrics(
            labelWidthPx = measurer.measure(label, labelStyle, softWrap = false).size.width,
            counterWidthsPx = if (compatible) sequence.associate { it[prefixCount + 1].text to measurer.measure(it[prefixCount + 1].text, counterStyle, softWrap = false).size.width } else emptyMap(),
            headerGapPx = with(density) { cardMetrics.headerGap.roundToPx() },
            sectionGapPx = with(density) { cardMetrics.sectionGap.roundToPx() },
            prefixCount = prefixCount,
            prefixSpacingPx = prefixSpacingPx,
            cardHorizontalPaddingPx = if (prefixCount > 0) horizontalPadding else 0,
            cardVerticalPaddingPx = if (prefixCount > 0) verticalPadding else 0
        )
    }
    val horizontalPadding = if (prefixCount > 0) 0 else with(density) { 2 * cardMetrics.horizontalPadding.roundToPx() }
    val verticalPadding = if (prefixCount > 0) 0 else with(density) { 2 * cardMetrics.verticalPadding.roundToPx() }
    ReportVisualizerDetails(VisualizerDetailsRequirements(currentText, horizontalPadding, verticalPadding,
        visualizerVerifiedDetailsSequence(sequence, currentText, index, entries.size), metrics))
}

/** Iteration/recursion panels place a three-line decision column above an ordinary StepsCard. */
@Composable
internal fun ReportSimpleDecisionSteps(heading: String, complexity: String, badges: List<String>, explanations: List<String>,
    index: Int, currentBadge: String, currentExplanation: String, compactSpacing: Boolean = false) {
    val base = LocalTextStyle.current
    val headingStyle = base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))
    val badgeStyle = base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))
    val complexityStyle = base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    fun prefix(badge: String) = listOf(VisualizerEssentialText(heading, headingStyle),
        VisualizerEssentialText(badge, badgeStyle), VisualizerEssentialText(complexity, complexityStyle))
    val entries = remember(badges, explanations, heading, complexity, headingStyle, badgeStyle, complexityStyle) {
        if (badges.size != explanations.size) emptyList() else badges.indices.map { i ->
            VisualizerStepCardEntry(i, explanations[i], prefix = prefix(badges[i]))
        }
    }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val spacing = with(density) {
        2.dp.roundToPx() + (if (compactSpacing) 2.dp else 4.dp).roundToPx() +
            (if (compactSpacing) 4.dp else 8.dp).roundToPx()
    }
    ReportStepsCardDetails("Steps", entries, index,
        VisualizerStepCardEntry(index, currentExplanation, prefix = prefix(currentBadge)), spacing,
        cardDensity = if (compactSpacing) DetailsDensity.COMPACT else DetailsDensity.NORMAL)
}

/** Reports the common operation/metadata plus StepsCard layout without dropping any lines. */
@Composable
internal fun ReportOperationStepsDetails(
    heading: String,
    metadata: List<String>,
    sequence: List<VisualizerTimelineEntry>,
    stepIndex: Int,
    compactSpacing: Boolean = false
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val base = LocalTextStyle.current
    fun textFor(index: Int, entry: VisualizerTimelineEntry): List<VisualizerEssentialText> =
        listOf(
            VisualizerEssentialText(heading, base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText(entry.operation, base.merge(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)))
        ) + metadata.map { VisualizerEssentialText(it, base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))) } + listOf(
            VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText("STEP ${index + 1} / ${sequence.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText(entry.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
        )
    val current = sequence.getOrNull(stepIndex) ?: return
    if (compactSpacing) {
        val entries = sequence.mapIndexed { index, entry ->
            VisualizerStepCardEntry(index, entry.explanation, prefix = textFor(index, entry).dropLast(3))
        }
        val spacing = with(density) { 4.dp.roundToPx() + (metadata.size + 1) * 2.dp.roundToPx() }
        ReportStepsCardDetails("Steps", entries, stepIndex, entries[stepIndex], spacing, DetailsDensity.COMPACT)
        return
    }
    ReportVisualizerDetails(VisualizerDetailsRequirements(
        text = textFor(stepIndex, current),
        horizontalPaddingPx = with(density) { 2 * 12.dp.roundToPx() },
        verticalPaddingPx = with(density) {
            8.dp.roundToPx() + 2 * 12.dp.roundToPx() + 4.dp.roundToPx() +
                (metadata.size + 1) * 2.dp.roundToPx()
        },
        sequence = sequence.mapIndexed(::textFor)
    ))
}

private enum class PlaybackGlyph { Replay, SkipPrevious, PlayArrow, Pause, SkipNext }

@Composable
private fun PlaybackIcon(glyph: PlaybackGlyph, description: String, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.semantics { contentDescription = description }) {
        val sx = size.width / 24f
        val sy = size.height / 24f
        fun point(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(x * sx, y * sy)
        fun filled(vararg points: Pair<Float, Float>) {
            val path = Path().apply {
                moveTo(point(points.first().first, points.first().second).x, point(points.first().first, points.first().second).y)
                points.drop(1).forEach { (x, y) -> lineTo(point(x, y).x, point(x, y).y) }
                close()
            }
            drawPath(path, tint)
        }
        when (glyph) {
            PlaybackGlyph.Replay -> {
                val arcInset = size.minDimension * (3.5f / 24f)
                val arcDiameter = size.minDimension * (17f / 24f)
                drawArc(
                    color = tint,
                    startAngle = 45f,
                    sweepAngle = 285f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(arcInset, arcInset),
                    size = androidx.compose.ui.geometry.Size(arcDiameter, arcDiameter),
                    style = Stroke(
                        width = size.minDimension * 0.1f,
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                )
                filled(21f to 10.5f, 16.7f to 8.2f, 20.1f to 5.3f)
            }
            PlaybackGlyph.SkipPrevious -> {
                filled(6f to 5f, 6f to 19f, 2f to 19f, 2f to 5f)
                filled(20f to 5f, 20f to 19f, 8f to 12f)
            }
            PlaybackGlyph.PlayArrow -> filled(6f to 3f, 21f to 12f, 6f to 21f)
            PlaybackGlyph.Pause -> {
                filled(5f to 4f, 10f to 4f, 10f to 20f, 5f to 20f)
                filled(14f to 4f, 19f to 4f, 19f to 20f, 14f to 20f)
            }
            PlaybackGlyph.SkipNext -> {
                filled(4f to 5f, 16f to 12f, 4f to 19f)
                filled(18f to 5f, 22f to 5f, 22f to 19f, 18f to 19f)
            }
        }
    }
}

@Composable
internal fun ArrayWindowButton(
    text: String,
    icon: String = "⛶",
    onClick: () -> Unit
) {
    Surface(
        color = Color(0xFF22222E),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, VisualizerCardBorderColor),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = "$icon $text",
            color = VisualizerTextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

@Composable
internal fun VisualizerPlaybackBar(
    isPlaying: Boolean,
    isCompleted: Boolean,
    canGoPrevious: Boolean,
    onReset: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    controlSize: Dp = 40.dp,
    spacing: Dp = 7.dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    val speed = LocalVisualizerSpeed.current
    var speedMenuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            color = VisualizerDarkCardBgColor,
            shape = RoundedCornerShape(cornerRadius),
            border = BorderStroke(1.dp, VisualizerCardBorderColor),
            modifier = Modifier.size(controlSize).clickable(onClick = onReset)
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlaybackIcon(PlaybackGlyph.Replay, "Reset playback", VisualizerTextPrimary, Modifier.size(18.dp))
            }
        }
        Surface(
            color = VisualizerDarkCardBgColor,
            shape = RoundedCornerShape(cornerRadius),
            border = BorderStroke(1.dp, VisualizerCardBorderColor),
            modifier = Modifier.size(controlSize).clickable(enabled = canGoPrevious, onClick = onPrevious)
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlaybackIcon(PlaybackGlyph.SkipPrevious, "Previous step", if (canGoPrevious) VisualizerTextPrimary else VisualizerTextSecondary.copy(alpha = 0.3f), Modifier.size(18.dp))
            }
        }
        Surface(
            color = if (isCompleted) Color(0xFF22222E) else VisualizerOrangeAccent,
            shape = RoundedCornerShape(cornerRadius),
            modifier = Modifier.weight(1f).height(controlSize).clickable(
                enabled = !isCompleted,
                onClick = onPlayPause
            )
        ) {
            Box(contentAlignment = Alignment.Center) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PlaybackIcon(if (isPlaying) PlaybackGlyph.Pause else PlaybackGlyph.PlayArrow, if (isPlaying) "Pause playback" else "Start playback", if (isCompleted) VisualizerTextSecondary else Color(0xFF111115), Modifier.size(18.dp))
                    Text(
                        if (isPlaying) "Pause" else "Play",
                        color = if (isCompleted) VisualizerTextSecondary else Color(0xFF111115),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }
        Surface(
            color = VisualizerDarkCardBgColor,
            shape = RoundedCornerShape(cornerRadius),
            border = BorderStroke(1.dp, VisualizerCardBorderColor),
            modifier = Modifier.size(controlSize).clickable(enabled = !isCompleted, onClick = onNext)
        ) {
            Box(contentAlignment = Alignment.Center) {
                PlaybackIcon(PlaybackGlyph.SkipNext, "Next step", if (!isCompleted) VisualizerTextPrimary else VisualizerTextSecondary.copy(alpha = 0.3f), Modifier.size(18.dp))
            }
        }
        if (speed != null) Box(Modifier.width(58.dp)) {
            Surface(color = VisualizerDarkCardBgColor, shape = RoundedCornerShape(cornerRadius),
                border = BorderStroke(1.dp, VisualizerCardBorderColor),
                modifier = Modifier.fillMaxWidth().height(controlSize).clickable { speedMenuOpen = true }) {
                Box(contentAlignment = Alignment.Center) { Text(if (speed.multiplier % 1f == 0f) "${speed.multiplier.toInt()}x" else "${speed.multiplier}x", color = VisualizerTextPrimary, fontSize = 11.sp) }
            }
            AppOverlayMenu(expanded = speedMenuOpen, onDismissRequest = { speedMenuOpen = false }) {
                listOf(0.5f to "Slow", 1f to "Normal", 1.5f to "Fast", 2f to "Faster").forEach { (value, label) ->
                    AppOverlayMenuItem(isSelected = value == speed.multiplier, text = { Text("${if (value % 1f == 0f) value.toInt().toString() else value.toString()}x · $label") }, onClick = { speed.multiplier = value; speedMenuOpen = false })
                }
            }
        }
    }
}

@Composable
internal fun VisualizerPlaybackBar(
    playback: VisualizerPlaybackState,
    controlSize: Dp = 40.dp,
    spacing: Dp = 7.dp,
    cornerRadius: Dp = 10.dp,
    modifier: Modifier = Modifier
) {
    VisualizerPlaybackBar(
        isPlaying = playback.isPlaying,
        isCompleted = playback.isCompleted,
        canGoPrevious = playback.canGoPrevious,
        onReset = { playback.reset() },
        onPrevious = { playback.previous() },
        onPlayPause = { playback.togglePlayback() },
        onNext = { playback.next() },
        controlSize = controlSize,
        spacing = spacing,
        cornerRadius = cornerRadius,
        modifier = modifier
    )
}

@Composable
internal fun StepsCard(
    label: String,
    explanation: String,
    stepIndex: Int,
    totalSteps: Int,
    isCompleted: Boolean,
    footer: String? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    cardDensity: DetailsDensity = if (compact) DetailsDensity.COMPACT else DetailsDensity.NORMAL,
    scrollExplanation: Boolean = false
) {
    val cardMetrics = stepsCardLayoutMetrics(cardDensity)
    Surface(
        color = Color(0xFF161622),
        shape = RoundedCornerShape(cardMetrics.cornerRadius),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = cardMetrics.horizontalPadding, vertical = cardMetrics.verticalPadding),
            verticalArrangement = Arrangement.spacedBy(cardMetrics.sectionGap)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val density = androidx.compose.ui.platform.LocalDensity.current
                val textMeasurer = rememberTextMeasurer()
                val base = LocalTextStyle.current
                val counter = "STEP ${stepIndex + 1} / $totalSteps"
                val labelStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
                val counterStyle = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
                val labelWidth = textMeasurer.measure(label, labelStyle, softWrap = false).size.width
                val counterWidth = textMeasurer.measure(counter, counterStyle, softWrap = false).size.width
                val stack = visualizerStepHeaderNeedsStack(
                    with(density) { maxWidth.roundToPx() }, labelWidth, counterWidth,
                    with(density) { cardMetrics.headerGap.roundToPx() }
                )
                if (stack) {
                    Column(Modifier.fillMaxWidth()) {
                        Text(label, color = VisualizerOrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(counter, color = if (isCompleted) VisualizerGreenAccent else VisualizerTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = VisualizerOrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(counter, color = if (isCompleted) VisualizerGreenAccent else VisualizerTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (scrollExplanation) {
                val minimumProbe = LocalGraphR2B5BMinimumProbe.current
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val density = androidx.compose.ui.platform.LocalDensity.current
                    val measurer = rememberTextMeasurer()
                    val style = LocalTextStyle.current.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
                    val measured = measurer.measure(explanation, style, constraints = Constraints(maxWidth = constraints.maxWidth))
                    val probeHeight = if (measured.lineCount <= 1) measured.size.height else
                        kotlin.math.ceil(measured.getLineBottom(0).toDouble()).toInt() + 1
                    val available = if (minimumProbe) minOf(constraints.maxHeight, probeHeight) else constraints.maxHeight
                    val needsScroll = available < measured.size.height
                    key(stepIndex, explanation) {
                        val scroll = rememberScrollState()
                        val viewport = if (minimumProbe) Modifier.heightIn(max = with(density) { available.toDp() }) else Modifier
                        Text(explanation, color = VisualizerTextPrimary, fontSize = 13.sp, lineHeight = 18.sp,
                            modifier = if (needsScroll) viewport.testTag("r2b5b-steps-scroll").verticalScroll(scroll)
                                else viewport.testTag("r2b5b-steps-text"))
                    }
                }
            } else {
                Text(explanation, color = VisualizerTextPrimary, fontSize = 13.sp, lineHeight = 18.sp)
            }
            if (footer != null) {
                Text(footer, color = VisualizerGreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
internal fun GraphStepsCard(
    label: String,
    explanation: String,
    allExplanations: List<String>,
    stepIndex: Int,
    totalSteps: Int,
    isCompleted: Boolean,
    reservedEnvelopeHeightPx: Int? = null
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val textMeasurer = rememberTextMeasurer()
        val density = androidx.compose.ui.platform.LocalDensity.current
        val base = LocalTextStyle.current
        val card = stepsCardLayoutMetrics(DetailsDensity.COMPACT)
        val widthPx = with(density) { maxWidth.roundToPx() }
        val measuredCardHeight = remember(allExplanations, explanation, label, stepIndex, totalSteps, widthPx, density, base, textMeasurer) {
            if (widthPx <= 0 || widthPx == Constraints.Infinity || totalSteps <= 0 ||
                allExplanations.size != totalSteps || allExplanations.getOrNull(stepIndex) != explanation) return@remember null
            val labelStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
            val counterStyle = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
            val bodyStyle = base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
            val labelWidth = textMeasurer.measure(label, labelStyle, softWrap = false).size.width
            val counters = allExplanations.indices.map { "STEP ${it + 1} / $totalSteps" }
            val counterWidths = counters.associateWith { textMeasurer.measure(it, counterStyle, softWrap = false).size.width }
            val cardMetrics = VisualizerStepsCardMetrics(labelWidth, counterWidths,
                with(density) { card.headerGap.roundToPx() }, with(density) { card.sectionGap.roundToPx() })
            val horizontal = with(density) { 2 * card.horizontalPadding.roundToPx() }
            val vertical = with(density) { 2 * card.verticalPadding.roundToPx() }
            val heights = allExplanations.mapIndexed { index, text ->
                val items = listOf(VisualizerEssentialText(label, labelStyle),
                    VisualizerEssentialText(counters[index], counterStyle), VisualizerEssentialText(text, bodyStyle))
                measureVisualizerDetails(VisualizerDetailsRequirements(items, horizontal, vertical, stepsCard = cardMetrics), widthPx) { value, style, width ->
                    textMeasurer.visualizerTextHeight(value, style, width)
                }
            }
            if (heights.any { it == null }) null else heights.filterNotNull().maxOrNull()
        }
        val availableHeightPx = if (maxHeight == Dp.Infinity) null else with(density) { maxHeight.roundToPx() }
        // The parent must reserve room for its other essential siblings before an envelope is imposed.
        val useHeight = measuredCardHeight?.takeIf {
            reservedEnvelopeHeightPx != null && reservedEnvelopeHeightPx >= 0 && it <= reservedEnvelopeHeightPx &&
                (availableHeightPx == null || it <= availableHeightPx)
        }
        StepsCard(
            label = label,
            explanation = explanation,
            stepIndex = stepIndex,
            totalSteps = totalSteps,
            isCompleted = isCompleted,
            compact = true,
            modifier = if (useHeight != null) Modifier.heightIn(min = with(density) { useHeight.toDp() }) else Modifier
        )
    }
}

@Composable
internal fun LinkedListStepExplanation(title: String, explanation: String, stepIndex: Int, stepCount: Int) {
    StepsCard(
        label = title,
        explanation = explanation,
        stepIndex = stepIndex,
        totalSteps = stepCount,
        isCompleted = stepIndex == stepCount - 1
    )
}
