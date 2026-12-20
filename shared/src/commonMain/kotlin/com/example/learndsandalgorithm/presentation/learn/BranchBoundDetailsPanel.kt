package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Branch-and-Bound details: independently wrapped essential operation, metadata and steps. */
@Composable
internal fun BranchBoundResponsiveDetails(
    operationTitle: String,
    badge: String,
    metadata: String,
    explanation: String,
    stepIndex: Int,
    totalSteps: Int,
    completed: Boolean,
    accent: Color,
    sequence: List<VisualizerTimelineEntry>? = null
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val density = LocalDensity.current
        val base = LocalTextStyle.current
        fun textFor(index: Int, entry: VisualizerTimelineEntry) = listOf(
            VisualizerEssentialText(operationTitle, base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText(entry.operation, base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText(metadata, base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))),
            // The header is a row; separate-line measurement conservatively bounds its height.
            VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText("STEP ${index + 1} / $totalSteps", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
            VisualizerEssentialText(entry.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
        )
        ReportVisualizerDetails(VisualizerDetailsRequirements(
            text = textFor(stepIndex, VisualizerTimelineEntry(badge, explanation)),
            horizontalPaddingPx = with(density) { 2 * 12.dp.roundToPx() },
            verticalPaddingPx = with(density) { 2 * 3.dp.roundToPx() + 8.dp.roundToPx() + 2 * 12.dp.roundToPx() + 4.dp.roundToPx() },
            sequence = sequence?.mapIndexed(::textFor)
        ))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(operationTitle, color = Color(0xFF9CA3AF), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(badge, color = accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(metadata, color = Color(0xFF10B981), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
            StepsCard("Steps", explanation, stepIndex, totalSteps, isCompleted = completed)
        }
    }
}
