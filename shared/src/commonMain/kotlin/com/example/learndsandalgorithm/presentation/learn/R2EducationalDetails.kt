package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
    sequence: List<R2EssentialStep>? = null
) {
    val baseStyle = LocalTextStyle.current
    val headingStyle = baseStyle.merge(TextStyle(color = Color(0xFFFA6E13), fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val operationHeadingStyle = baseStyle.merge(TextStyle(color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val explanationStyle = baseStyle.merge(TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 16.sp))
    val operationStyle = baseStyle.merge(TextStyle(color = operationColor, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold))
    val heading = "Steps · ${stepIndex + 1} / $totalSteps"
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    fun textForStep(index: Int, explanation: String, operation: String, details: List<R2SecondaryDetail>) =
        listOf(
            VisualizerEssentialText("Steps · ${index + 1} / $totalSteps", headingStyle),
            VisualizerEssentialText(explanation, explanationStyle),
            VisualizerEssentialText("CURRENT OPERATION", operationHeadingStyle),
            // The color changes with some operations but does not affect text geometry.
            VisualizerEssentialText(operation, operationStyle.copy(color = Color.Unspecified))
        ) + details.map { detail ->
            VisualizerEssentialText(detail.text, baseStyle.merge(TextStyle(fontSize = detail.fontSize)))
        }
    val sequenceRequirements = remember(sequence, totalSteps, headingStyle, explanationStyle,
        operationHeadingStyle, operationStyle.copy(color = Color.Unspecified), baseStyle) {
        sequence?.mapIndexed { index, step ->
            textForStep(index, step.explanation, step.operation, step.details)
        }
    }
    val currentText = textForStep(stepIndex, explanation, operation, secondary)
    val requirements = VisualizerDetailsRequirements(
        text = currentText,
        horizontalPaddingPx = with(density) { 2 * 4.dp.roundToPx() },
        verticalPaddingPx = with(density) { 2 * 4.dp.roundToPx() },
        sequence = visualizerVerifiedDetailsSequence(sequenceRequirements, currentText, stepIndex, totalSteps)
    )
    ReportVisualizerDetails(requirements)
    Surface(color = Color(0xFF161622), shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
            val widthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
            val availablePx = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
            val constraints = Constraints(maxWidth = widthPx)
            val essentialText = requirements.text.take(4)
            fun measuredHeight(content: List<VisualizerEssentialText>): Int =
                measureVisualizerEssentialText(widthPx, content) { text, style, width ->
                    measurer.measure(text, style, constraints = Constraints(maxWidth = width)).size.height
                } ?: Int.MAX_VALUE
            val essentialPx = measuredHeight(essentialText)
            val secondaryLinePx = measurer.measure("Ag", baseStyle.merge(TextStyle(fontSize = 11.sp)), constraints = constraints).size.height
            // Some "secondary" entries contain current values or formulas. Treat every one as
            // essential until a caller explicitly establishes that it is optional.
            val outerWidth = widthPx.toLong() + requirements.horizontalPaddingPx
            val outerHeight = availablePx.toLong() + requirements.verticalPaddingPx
            val measuredDetails = if (outerWidth <= Int.MAX_VALUE) {
                measureVisualizerDetails(requirements, outerWidth.toInt()) { text, style, width ->
                    measurer.measure(text, style, constraints = Constraints(maxWidth = width)).size.height
                }
            } else null
            val allFit = measuredDetails != null && outerHeight <= Int.MAX_VALUE &&
                visualizerEssentialSpace(outerHeight.toFloat(), measuredDetails.toFloat())?.fits == true
            val fallback = !allFit && r2DetailsNeedFallback(availablePx, essentialPx, secondaryLinePx)
            key(stepKey) {
                Column(Modifier.fillMaxSize().let { if (fallback) it.verticalScroll(rememberScrollState()) else it }) {
                    Text(heading, style = headingStyle)
                    Text(explanation, style = explanationStyle)
                    Text("CURRENT OPERATION", style = operationHeadingStyle)
                    Text(operation, style = operationStyle)
                    Column(Modifier.fillMaxWidth().let {
                        if (fallback) it else if (allFit) it.weight(1f) else it.weight(1f).verticalScroll(rememberScrollState())
                    }) {
                        secondary.forEach { detail -> Text(detail.text, color = detail.color, fontSize = detail.fontSize) }
                    }
                }
            }
        }
    }
}
