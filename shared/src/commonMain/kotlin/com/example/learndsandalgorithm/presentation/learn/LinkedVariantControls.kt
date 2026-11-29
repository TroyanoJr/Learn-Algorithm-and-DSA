package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    val category = categories.first { group -> group.options.any { it.first == scenario } }
    val selectedLabel = category.options.first { it.first == scenario }.second
    var categoryOpen by remember { mutableStateOf(false) }
    var optionOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.weight(1f)) {
            VariantSelectorButton(category.label) { categoryOpen = true }
            DropdownMenu(expanded = categoryOpen, onDismissRequest = { categoryOpen = false }) {
                categories.forEach { group -> DropdownMenuItem(text = { Text(group.label) }, onClick = {
                    categoryOpen = false
                    if (group != category) onSelected(group.options.first().first)
                }) }
            }
        }
        Box(Modifier.weight(1.5f)) {
            VariantSelectorButton(selectedLabel) { optionOpen = true }
            DropdownMenu(expanded = optionOpen, onDismissRequest = { optionOpen = false }) {
                category.options.forEach { (id, label) -> DropdownMenuItem(text = { Text(label) }, onClick = {
                    optionOpen = false
                    if (id != scenario) onSelected(id)
                }) }
            }
        }
    }
}

@Composable
private fun VariantSelectorButton(label: String, onClick: () -> Unit) {
    Surface(color = Color(0xFF2A1C12), shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, Color(0xFFFA6E13)), modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Text("$label ▾", Modifier.padding(horizontal = 8.dp, vertical = 6.dp), color = Color(0xFFFA6E13), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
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
        Text(title, color = Color.White, fontSize = 12.sp)
    }
}
