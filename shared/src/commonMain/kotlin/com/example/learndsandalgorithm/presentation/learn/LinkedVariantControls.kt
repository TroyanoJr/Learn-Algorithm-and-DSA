package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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
internal fun VariantLinkedDetails(scenario: String, stepIndex: Int, title: String, explanation: String, legend: String) {
    Column(Modifier.fillMaxSize()) {
        Text("Steps", color = Color(0xFFFA6E13), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        key(scenario, stepIndex) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(explanation, color = Color.White, fontSize = 13.sp, lineHeight = 18.sp)
                Text(legend, color = Color(0xFF9CA3AF), fontSize = 10.sp)
            }
        }
        Text("CURRENT OPERATION", color = Color(0xFF9CA3AF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
        key(scenario, stepIndex) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Text(title, color = Color.White, fontSize = 12.sp)
            }
        }
    }
}
