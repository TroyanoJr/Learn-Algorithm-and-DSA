package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp

internal data class LinkedScenarioCategory(val label: String, val options: List<Pair<String, String>>)
internal val doublyScenarioCategories = listOf(
    LinkedScenarioCategory("Traversal", listOf("FORWARD" to "Forward", "BACKWARD" to "Backward")),
    LinkedScenarioCategory("Insertion", listOf("PREPEND" to "At head", "INSERT" to "After known node", "APPEND" to "At tail")),
    LinkedScenarioCategory("Removal", listOf("HEAD" to "Head", "DELETE" to "Interior node", "TAIL" to "Tail")),
    LinkedScenarioCategory("Edge cases", listOf("EMPTY" to "Insert into empty list", "SINGLE" to "Remove single node"))
)
internal val circularScenarioCategories = listOf(
    LinkedScenarioCategory("Traversal", listOf("TRAVERSE" to "Full cycle")),
    LinkedScenarioCategory("Insertion", listOf("PREPEND" to "At head", "INSERT" to "After known node", "APPEND" to "At tail")),
    LinkedScenarioCategory("Removal", listOf("HEAD" to "Head", "DELETE" to "Interior node", "TAIL" to "Tail")),
    LinkedScenarioCategory("Edge cases", listOf("EMPTY" to "Insert into empty list", "SINGLE" to "Remove single node"))
)

@Composable
internal fun VariantScenarioSelector(categories: List<LinkedScenarioCategory>, scenario: String, onSelected: (String) -> Unit) {
    LinkedListScenarioSelector(linkedVariantOptions(categories), scenario, onSelected)
}

internal fun linkedVariantOptions(categories: List<LinkedScenarioCategory>): List<Pair<String, String>> =
    categories.flatMap { group -> group.options.map { (id, label) -> id to "${group.label}: $label" } }

internal fun linkedVariantCanvasSize(width: Float, height: Float, fontScale: Float): Pair<Float, Float> {
    val factor = fontScale.coerceAtLeast(1f)
    return width * factor to height * factor
}

@Composable
internal fun VariantLinkedDetails(scenario: String, stepIndex: Int, title: String, explanation: String, legend: String,
    sequence: List<VisualizerTimelineEntry>) {
    val base = LocalTextStyle.current
    val heading = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val explanationStyle = base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
    val legendStyle = base.merge(TextStyle(fontSize = 10.sp))
    val operationHeading = base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val operation = base.merge(TextStyle(fontSize = 12.sp))
    fun texts(entry: VisualizerTimelineEntry) = listOf(
        VisualizerEssentialText("Steps", heading), VisualizerEssentialText(entry.explanation, explanationStyle),
        VisualizerEssentialText(legend, legendStyle), VisualizerEssentialText("CURRENT OPERATION", operationHeading),
        VisualizerEssentialText(entry.operation, operation)
    )
    val allTexts = remember(sequence, legend, heading, explanationStyle, legendStyle, operationHeading, operation) { sequence.map(::texts) }
    val current = texts(VisualizerTimelineEntry(title, explanation))
    ReportVisualizerDetails(VisualizerDetailsRequirements(current, 0, 0,
        visualizerVerifiedDetailsSequence(allTexts, current, stepIndex, sequence.size)))
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val width = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
    val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
    fun measured(items: List<VisualizerEssentialText>) = measureVisualizerEssentialText(width, items) { text, style, available ->
        measurer.measure(text, style, constraints = Constraints(maxWidth = available)).size.height
    } ?: Int.MAX_VALUE
    val fixed = measured(listOf(current[0], current[3]))
    val weights = visualizerEssentialSplitWeights((height.toLong() - fixed).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(),
        measured(current.subList(1, 3)), measured(listOf(current[4])))
    Column(Modifier.fillMaxSize()) {
        Text("Steps", color = Color(0xFFFA6E13), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        key(scenario, stepIndex) {
            Column(Modifier.weight(weights.first).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(explanation, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp)
                Text(legend, color = Color(0xFF9CA3AF), fontSize = 10.sp)
            }
        }
        Text("CURRENT OPERATION", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        key(scenario, stepIndex) {
            Column(Modifier.weight(weights.second).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(title, color = Color.White, fontSize = 12.sp)
            }
        }
    }
    }
}
