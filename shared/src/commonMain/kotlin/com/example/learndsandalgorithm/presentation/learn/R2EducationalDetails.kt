package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.TextUnit

/** Reserve space for the complete essential text before assigning space to secondary details. */
internal fun r2DetailsNeedFallback(availablePx: Int, essentialPx: Int, secondaryMinimumPx: Int): Boolean =
    availablePx.toLong() < essentialPx.toLong() + secondaryMinimumPx.toLong()

internal data class R2SecondaryDetail(val text: String, val color: Color, val fontSize: TextUnit = 11.sp)
internal data class R2EssentialStep(
    val explanation: String,
    val operation: String,
    val details: List<R2SecondaryDetail>
)

/** At 150% and above, the compact profile still displays larger text than the normal profile at 100%. */
internal fun r2TreeUseCompactDetails(fontScale: Float): Boolean = fontScale >= 1.5f

internal fun r2TreeSecondaryLineHeight(fontSize: TextUnit): TextUnit = fontSize * (14f / 11f)

internal fun r2TreeExtraSpacingPx(gapPx: Int, hasSecondary: Boolean): Int =
    gapPx * if (hasSecondary) 2 else 1

internal fun r2TreeTextForStep(base: TextStyle, index: Int, total: Int, step: R2EssentialStep): List<VisualizerEssentialText> =
    listOf(
        VisualizerEssentialText("Steps · ${index + 1} / $total", base.merge(TextStyle(color = Color(0xFFFA6E13), fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold))),
        VisualizerEssentialText(step.explanation, base.merge(TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 16.sp))),
        VisualizerEssentialText("CURRENT OPERATION", base.merge(TextStyle(color = Color(0xFF9CA3AF), fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold))),
        VisualizerEssentialText(step.operation, base.merge(TextStyle(fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold)).copy(color = Color.Unspecified))
    ) + step.details.map { detail ->
        VisualizerEssentialText(detail.text, base.merge(TextStyle(fontSize = detail.fontSize, lineHeight = r2TreeSecondaryLineHeight(detail.fontSize))))
    }

/** Independent maxima keep the operation and secondary groups stationary during playback. */
internal data class R2TreeEnvelope(
    val stepsHeight: Int,
    val operationHeight: Int,
    val secondaryHeight: Int,
    val limitingSteps: Int,
    val limitingOperation: Int,
    val limitingSecondary: Int,
    val naturalContentHeight: Long? = null
) {
    val contentHeight: Long get() = naturalContentHeight ?: (stepsHeight.toLong() + operationHeight + secondaryHeight)
}

internal fun measureR2TreeEnvelope(
    sequence: List<List<VisualizerEssentialText>>,
    widthPx: Int,
    naturalGapPx: Int? = null,
    measure: (String, TextStyle, Int) -> Int
): R2TreeEnvelope? {
    if (sequence.isEmpty() || widthPx <= 0 || sequence.any { it.size < 4 }) return null
    if (naturalGapPx != null && naturalGapPx < 0) return null
    var naturalMaximum = 0L
    val maxima = IntArray(3)
    val limiting = IntArray(3)
    sequence.forEachIndexed { index, text ->
        val groups = listOf(text.take(2), text.subList(2, 4), text.drop(4))
        var total = 0L
        groups.forEachIndexed { groupIndex, group ->
            val height = measureVisualizerEssentialText(widthPx, group, measure) ?: return null
            total += height.toLong()
            if (height > maxima[groupIndex]) {
                maxima[groupIndex] = height
                limiting[groupIndex] = index
            }
        }
        if (naturalGapPx != null) {
            naturalMaximum = maxOf(naturalMaximum, total + (text.size - 1).toLong() * naturalGapPx)
        }
    }
    return R2TreeEnvelope(maxima[0], maxima[1], maxima[2], limiting[0], limiting[1], limiting[2],
        naturalMaximum.takeIf { naturalGapPx != null })
}

@Composable
internal fun R2EducationalDetails(
    stepKey: Any,
    stepIndex: Int,
    totalSteps: Int,
    explanation: String,
    operation: String,
    secondary: List<R2SecondaryDetail>,
    operationColor: Color = Color.White,
    modifier: Modifier = Modifier,
    sequence: List<R2EssentialStep>? = null,
    treeTypography: Boolean = false
) {
    val baseStyle = LocalTextStyle.current
    val density = LocalDensity.current
    if (treeTypography && r2TreeUseCompactDetails(density.fontScale)) {
        val current = r1DataStructureLines(baseStyle, stepIndex, totalSteps,
            R2EssentialStep(explanation, operation, secondary), true)
        val compactSequence = remember(sequence, totalSteps, baseStyle) {
            sequence?.mapIndexed { index, step -> r1DataStructureLines(baseStyle, index, totalSteps, step, true) }
        }
        // Use the very same natural-height panel and styles that were accepted in R1.
        // Both profiles are identical here; Android's real font scale remains in effect.
        R1NaturalDetailsPanel(stepKey, stepIndex, totalSteps, current, current,
            compactSequence, compactSequence, modifier,
            displayColor = { if (it == 3) operationColor else null })
        return
    }
    val headingStyle = baseStyle.merge(TextStyle(color = Color(0xFFFA6E13), fontSize = 12.sp, lineHeight = if (treeTypography) 15.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold))
    val operationHeadingStyle = baseStyle.merge(TextStyle(color = Color(0xFF9CA3AF), fontSize = 10.sp, lineHeight = if (treeTypography) 13.sp else TextUnit.Unspecified, fontWeight = FontWeight.Bold))
    val explanationStyle = baseStyle.merge(TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 16.sp))
    val operationStyle = baseStyle.merge(TextStyle(color = operationColor, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold))
    val heading = "Steps · ${stepIndex + 1} / $totalSteps"
    val measurer = rememberTextMeasurer()
    fun textForStep(index: Int, explanation: String, operation: String, details: List<R2SecondaryDetail>) =
        if (treeTypography) r2TreeTextForStep(baseStyle, index, totalSteps, R2EssentialStep(explanation, operation, details)) else listOf(
            VisualizerEssentialText("Steps · ${index + 1} / $totalSteps", headingStyle),
            VisualizerEssentialText(explanation, explanationStyle),
            VisualizerEssentialText("CURRENT OPERATION", operationHeadingStyle),
            // The color changes with some operations but does not affect text geometry.
            VisualizerEssentialText(operation, operationStyle.copy(color = Color.Unspecified))
        ) + details.map { detail ->
            VisualizerEssentialText(detail.text, baseStyle.merge(TextStyle(fontSize = detail.fontSize,
                lineHeight = if (treeTypography) r2TreeSecondaryLineHeight(detail.fontSize) else TextUnit.Unspecified)))
        }
    val sequenceRequirements = remember(sequence, totalSteps, headingStyle, explanationStyle,
        operationHeadingStyle, operationStyle.copy(color = Color.Unspecified), baseStyle, treeTypography) {
        sequence?.mapIndexed { index, step ->
            textForStep(index, step.explanation, step.operation, step.details)
        }
    }
    val currentText = textForStep(stepIndex, explanation, operation, secondary)
    val direction = LocalLayoutDirection.current
    val resolver = LocalFontFamilyResolver.current
    val envelopeCache = remember(sequenceRequirements, density, direction, resolver, measurer) { mutableMapOf<Int, R2TreeEnvelope?>() }
    val requirements = VisualizerDetailsRequirements(
        text = currentText,
        horizontalPaddingPx = with(density) { 2 * 4.dp.roundToPx() },
        verticalPaddingPx = with(density) { (2 * 4.dp.roundToPx()) + if (treeTypography) r2TreeExtraSpacingPx(4.dp.roundToPx(), secondary.isNotEmpty()) else 0 },
        sequence = visualizerVerifiedDetailsSequence(sequenceRequirements, currentText, stepIndex, totalSteps)
    )
    ReportVisualizerDetails(requirements)
    Surface(color = Color(0xFF161622), shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
            val widthPx = with(density) { maxWidth.roundToPx() }
            val availablePx = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
            val constraints = Constraints(maxWidth = widthPx)
            val essentialText = requirements.text.take(4)
            fun measuredHeight(content: List<VisualizerEssentialText>): Int =
                measureVisualizerEssentialText(widthPx, content) { text, style, width ->
                    measurer.visualizerTextHeight(text, style, width)
                } ?: Int.MAX_VALUE
            val essentialPx = measuredHeight(essentialText).let { if (treeTypography && it != Int.MAX_VALUE) it + with(density) { 4.dp.roundToPx() } else it }
            val secondaryLinePx = if (widthPx > 0) {
                measurer.measure("Ag", baseStyle.merge(TextStyle(fontSize = 11.sp)), constraints = constraints).size.height
            } else Int.MAX_VALUE
            // Some "secondary" entries contain current values or formulas. Treat every one as
            // essential until a caller explicitly establishes that it is optional.
            val outerWidth = widthPx.toLong() + requirements.horizontalPaddingPx
            val outerHeight = availablePx.toLong() + with(density) { 2 * 4.dp.roundToPx() }
            val measuredDetails = if (outerWidth <= Int.MAX_VALUE) {
                measureVisualizerDetails(requirements, outerWidth.toInt()) { text, style, width ->
                    measurer.visualizerTextHeight(text, style, width)
                }
            } else null
            val treeEnvelope = if (treeTypography && requirements.sequence != null) {
                envelopeCache.getOrPut(widthPx) {
                    measureR2TreeEnvelope(requirements.sequence, widthPx) { text, style, width ->
                        measurer.visualizerTextHeight(text, style, width)
                    }
                }
            } else null
            val treeRequired = treeEnvelope?.contentHeight?.plus(requirements.verticalPaddingPx)
            val allFit = if (treeTypography) treeRequired != null && treeRequired <= outerHeight else
                measuredDetails != null && outerHeight <= Int.MAX_VALUE &&
                    visualizerEssentialSpace(outerHeight.toFloat(), measuredDetails.toFloat())?.fits == true
            val fallback = !allFit && r2DetailsNeedFallback(availablePx, essentialPx, secondaryLinePx)
            key(stepKey) {
                Column(Modifier.fillMaxSize().let { if (fallback) it.verticalScroll(rememberScrollState()) else it }) {
                    if (treeTypography && allFit && treeEnvelope != null) Column(Modifier.height(with(density) { treeEnvelope.stepsHeight.toDp() })) {
                        Text(heading, style = headingStyle)
                        Text(explanation, style = explanationStyle)
                    } else {
                        Text(heading, style = headingStyle)
                        Text(explanation, style = explanationStyle)
                    }
                    if (treeTypography) Spacer(Modifier.height(4.dp))
                    if (treeTypography && allFit && treeEnvelope != null) Column(Modifier.height(with(density) { treeEnvelope.operationHeight.toDp() })) {
                        Text("CURRENT OPERATION", style = operationHeadingStyle)
                        Text(operation, style = operationStyle)
                    } else {
                        Text("CURRENT OPERATION", style = operationHeadingStyle)
                        Text(operation, style = operationStyle)
                    }
                    if (treeTypography && secondary.isNotEmpty()) Spacer(Modifier.height(4.dp))
                    Column(Modifier.fillMaxWidth().let {
                        if (fallback) it else if (allFit) it.weight(1f) else it.weight(1f).verticalScroll(rememberScrollState())
                    }) {
                        secondary.forEach { detail ->
                            if (treeTypography) {
                                Text(detail.text, style = baseStyle.merge(TextStyle(color = detail.color, fontSize = detail.fontSize,
                                    lineHeight = r2TreeSecondaryLineHeight(detail.fontSize))))
                            } else {
                                Text(detail.text, color = detail.color, fontSize = detail.fontSize)
                            }
                        }
                    }
                }
            }
        }
    }
}
