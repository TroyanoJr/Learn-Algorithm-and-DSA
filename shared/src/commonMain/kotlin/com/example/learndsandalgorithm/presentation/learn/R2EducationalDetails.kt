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
    availablePx < essentialPx + secondaryMinimumPx

internal data class R2SecondaryDetail(val text: String, val color: Color, val fontSize: TextUnit = 11.sp)

@Composable
internal fun R2EducationalDetails(
    stepKey: Any,
    stepIndex: Int,
    totalSteps: Int,
    explanation: String,
    operation: String,
    secondary: List<R2SecondaryDetail>,
    operationColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val baseStyle = LocalTextStyle.current
    val headingStyle = baseStyle.merge(TextStyle(color = Color(0xFFFA6E13), fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val operationHeadingStyle = baseStyle.merge(TextStyle(color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val explanationStyle = baseStyle.merge(TextStyle(color = Color.White, fontSize = 13.sp, lineHeight = 16.sp))
    val operationStyle = baseStyle.merge(TextStyle(color = operationColor, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold))
    val heading = "Steps · ${stepIndex + 1} / $totalSteps"
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    Surface(color = Color(0xFF161622), shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
            val widthPx = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
            val availablePx = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
            val constraints = Constraints(maxWidth = widthPx)
            val essentialPx = listOf(
                measurer.measure(heading, headingStyle, constraints = constraints).size.height,
                measurer.measure(explanation, explanationStyle, constraints = constraints).size.height,
                measurer.measure("CURRENT OPERATION", operationHeadingStyle, constraints = constraints).size.height,
                measurer.measure(operation, operationStyle, constraints = constraints).size.height
            ).sum()
            val secondaryLinePx = measurer.measure("Ag", baseStyle.merge(TextStyle(fontSize = 11.sp)), constraints = constraints).size.height
            val fallback = r2DetailsNeedFallback(availablePx, essentialPx, secondaryLinePx)
            key(stepKey) {
                Column(Modifier.fillMaxSize().let { if (fallback) it.verticalScroll(rememberScrollState()) else it }) {
                    Text(heading, style = headingStyle)
                    Text(explanation, style = explanationStyle)
                    Text("CURRENT OPERATION", style = operationHeadingStyle)
                    Text(operation, style = operationStyle)
                    Column(Modifier.fillMaxWidth().let { if (fallback) it else it.weight(1f).verticalScroll(rememberScrollState()) }) {
                        secondary.forEach { detail -> Text(detail.text, color = detail.color, fontSize = detail.fontSize) }
                    }
                }
            }
        }
    }
}
