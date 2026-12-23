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
import androidx.compose.ui.unit.sp

/** Opt-in R1 panel: natural heights, a stable profile per scenario, identical measurement and rendering. */
@Composable
internal fun R1NaturalDetailsPanel(
    stepKey: Any, stepIndex: Int, totalSteps: Int,
    normalCurrent: List<VisualizerEssentialText>, compactCurrent: List<VisualizerEssentialText>,
    normalSequence: List<List<VisualizerEssentialText>>?, compactSequence: List<List<VisualizerEssentialText>>?,
    modifier: Modifier = Modifier,
    displayColor: (Int) -> Color? = { null }
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val gap = 2.dp
    val gapPx = with(density) { gap.roundToPx() }
    val normalFrames = visualizerVerifiedDetailsSequence(normalSequence, normalCurrent, stepIndex, totalSteps)
    val compactFrames = visualizerVerifiedDetailsSequence(compactSequence, compactCurrent, stepIndex, totalSteps)
    // The parent receives a stable readable minimum, not a different report each time the profile changes.
    val maxLines = maxOf(compactCurrent.size, compactFrames?.maxOfOrNull { it.size } ?: 0)
    ReportVisualizerDetails(VisualizerDetailsRequirements(
        compactCurrent, 0, (maxLines - 1).coerceAtLeast(0) * gapPx, compactFrames
    ))
    BoxWithConstraints(modifier.fillMaxSize()) {
        val width = with(density) { maxWidth.roundToPx() }
        val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
        fun required(lines: List<VisualizerEssentialText>): Long? =
            measureVisualizerEssentialText(width, lines) { text, style, available ->
                measurer.visualizerTextHeight(text, style, available)
            }?.toLong()?.plus((lines.size - 1).coerceAtLeast(0).toLong() * gapPx)
        val normalRequired = remember(normalFrames, width, gapPx, density, direction, resolver, measurer) {
            val frames = normalFrames ?: return@remember null
            var maximum = 0L
            for (frame in frames) maximum = maxOf(maximum, required(frame) ?: return@remember null)
            maximum
        }
        val compact = normalRequired == null || normalRequired > height.toLong()
        val lines = if (compact) compactCurrent else normalCurrent
        val needed = required(lines)
        val fits = needed != null && needed <= height.toLong()
        key(stepKey, stepIndex) {
            val scroll = rememberScrollState()
            Column(
                Modifier.fillMaxSize().testTag("r1-data-details").let {
                    if (fits) it else it.verticalScroll(scroll).semantics {
                        stateDescription = "Details viewport ${width}x${height}px; required height ${needed ?: "unmeasured"}px"
                    }
                },
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                lines.forEachIndexed { index, line ->
                    val style = displayColor(index)?.let { line.style.copy(color = it) } ?: line.style
                    Text(line.text, style = style)
                }
            }
        }
    }
}

/** Keeps every secondary value, including returned results. Only the compact profile reduces typography. */
internal fun r1DataStructureLines(
    base: TextStyle, index: Int, total: Int, step: R2EssentialStep, compact: Boolean
): List<VisualizerEssentialText> = listOf(
    compactTradeoffLine(base, "Steps · ${index + 1} / $total", Color(0xFFFA6E13), if (compact) 11 else 12, if (compact) 14 else 15, true),
    compactTradeoffLine(base, step.explanation, Color.White, if (compact) 11 else 13, if (compact) 14 else 16),
    compactTradeoffLine(base, "CURRENT OPERATION", Color(0xFF9CA3AF), 10, 12, true),
    compactTradeoffLine(base, step.operation, Color.White, if (compact) 11 else 14, if (compact) 14 else 17, true)
) + step.details.map { detail ->
    // A numeric result stays visually distinct; do not make a larger result into a tiny label.
    val result = detail.fontSize.value > 14f
    val style = if (compact) {
        base.merge(TextStyle(color = detail.color, fontSize = if (result) 13.sp else 10.sp,
            lineHeight = if (result) 16.sp else 13.sp, letterSpacing = 0.sp))
    } else {
        base.merge(TextStyle(color = detail.color, fontSize = detail.fontSize,
            lineHeight = detail.fontSize * (14f / 11f), letterSpacing = 0.sp))
    }
    VisualizerEssentialText(detail.text, style)
}

/** Call sites opt in explicitly; other R2 families retain their existing panel untouched. */
@Composable
internal fun R1DataStructureDetails(
    stepKey: Any, stepIndex: Int, totalSteps: Int, explanation: String, operation: String,
    secondary: List<R2SecondaryDetail>, operationColor: Color = Color.White,
    modifier: Modifier = Modifier, sequence: List<R2EssentialStep>? = null,
    enabled: Boolean = true
) {
    if (!enabled) {
        R2EducationalDetails(stepKey, stepIndex, totalSteps, explanation, operation, secondary,
            operationColor, modifier, sequence)
        return
    }
    val base = LocalTextStyle.current
    val step = R2EssentialStep(explanation, operation, secondary)
    val normal = remember(sequence, totalSteps, base) {
        sequence?.mapIndexed { i, item -> r1DataStructureLines(base, i, totalSteps, item, false) }
    }
    val compact = remember(sequence, totalSteps, base) {
        sequence?.mapIndexed { i, item -> r1DataStructureLines(base, i, totalSteps, item, true) }
    }
    R1NaturalDetailsPanel(stepKey, stepIndex, totalSteps,
        r1DataStructureLines(base, stepIndex, totalSteps, step, false),
        r1DataStructureLines(base, stepIndex, totalSteps, step, true), normal, compact, modifier,
        displayColor = { if (it == 3) operationColor else null })
}
