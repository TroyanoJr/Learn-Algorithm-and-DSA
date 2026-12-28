package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)
internal val hashApplicationOptions = listOf(
    ApplicationScenario.FREQUENCY_COUNTER to "Frequency Counter",
    ApplicationScenario.RANGE_QUERY_COMPARISON to "Range Queries (BST vs Hash)",
    ApplicationScenario.MUTABLE_KEY_PITFALL to "Mutable Key Pitfall"
)

@Composable
internal fun HashTableApplicationsVisualizationCard(
    title: String = "Applications, Trade-offs, and Practical Design"
) {
    var selectedScenario by rememberSaveable { mutableStateOf(ApplicationScenario.FREQUENCY_COUNTER) }
    val steps = remember(selectedScenario) { HashTableApplicationsTrace.stepsForScenario(selectedScenario) }
    val scenes = remember(steps) { HashTableApplicationsSceneBuilder.buildScenes(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0,
        key = selectedScenario
    )
    val viewportState = rememberVisualizerCanvasState(key = selectedScenario, autoFitMaxScale = 1.25f)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open applications visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = hashApplicationStatus(step)

        val statusColor = when (step.scenario) {
            ApplicationScenario.MUTABLE_KEY_PITFALL -> if (step.keyMutated) RedAccent else OrangeAccent
            ApplicationScenario.RANGE_QUERY_COMPARISON -> BlueAccent
            ApplicationScenario.FREQUENCY_COUNTER -> GreenAccent
        }

        VisualizerModal(
            title = title,
            statusText = statusText,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = HashTableLessonDetailsLayout.APPLICATIONS_VISUAL_WEIGHT,
            allocationScenarioKey = selectedScenario,
            landscapeBody = { modifier, selectorGap, visualWeight, selector, scene, details ->
                HashApplicationLandscapeBody(modifier, selectorGap, visualWeight, selector, scene, details)
            },
            detailsScrollable = false,
            statusColor = statusColor,
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            },
            topContent = {
                ApplicationScenarioSelector(
                    selectedScenario = selectedScenario,
                    onScenarioSelected = { newScenario ->
                        if (newScenario != selectedScenario) {
                            playback.reset()
                            selectedScenario = newScenario
                        }
                    }
                )
            },
            visualContent = {
                key(selectedScenario) {
                    HashTableApplicationsSceneRenderer(
                        scene = scenes[stepIndex],
                        step = step,
                        modifier = Modifier.fillMaxSize(),
                        viewportState = viewportState
                    )
                }
            },
            detailsContent = {
                HashTableApplicationsDetailsAndStepsContent(
                    step = step,
                    steps = steps,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    scale = 1f
                )
            }
        )
    }
}

/** Like the accepted matrix screen, the selector consumes only scene height.
 *  Details begin at the top of the right pane; the original horizontal weight is retained.
 */
@Composable
internal fun HashApplicationLandscapeBody(
    modifier: Modifier, selectorGap: Dp, visualWeight: Float,
    selector: @Composable () -> Unit, scene: @Composable () -> Unit,
    details: @Composable () -> Unit
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(visualWeight).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(selectorGap)) {
            Box(Modifier.fillMaxWidth().testTag("hash-app-selector")) { selector() }
            Box(Modifier.weight(1f).fillMaxWidth().testTag("hash-app-scene")) { scene() }
        }
        Box(Modifier.weight(1f).fillMaxHeight().testTag("hash-app-details")) { details() }
    }
}

@Composable
internal fun ApplicationScenarioSelector(
    selectedScenario: ApplicationScenario,
    onScenarioSelected: (ApplicationScenario) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(Modifier.padding(bottom = 6.dp)) {
        Text(hashApplicationOptions.first { it.first == selectedScenario }.second + " ▾", color = OrangeAccent,
            modifier = Modifier.clickable { menuOpen = true }.padding(6.dp))
        AppOverlayMenu(menuOpen, { menuOpen = false }) {
            hashApplicationOptions.forEach { (scenario, label) ->
                AppOverlayMenuItem(isSelected = scenario == selectedScenario, text = { Text(label) }, onClick = { menuOpen = false; onScenarioSelected(scenario) })
            }
        }
    }
}

@Composable
private fun HashTableApplicationsVisualizationContent(step: ApplicationsTraceStep, scale: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp * scale),
        modifier = Modifier.padding(horizontal = 8.dp)
    ) {
        when (step.scenario) {
            ApplicationScenario.FREQUENCY_COUNTER -> {
                // Input String breakdown header
                Surface(
                    color = Color(0xFF13131C),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp * scale),
                        verticalArrangement = Arrangement.spacedBy(6.dp * scale)
                    ) {
                        Text(
                            "INPUT TEXT: \"${step.inputText}\"",
                            color = OrangeAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp * scale),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            step.inputText?.forEachIndexed { idx, char ->
                                val isActive = idx == step.currentCharIndex
                                Surface(
                                    color = if (isActive) Color(0xFF2A1C12) else Color(0xFF1F1F2C),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, if (isActive) OrangeAccent else CardBorderColor)
                                ) {
                                    Text(
                                        text = "'$char'",
                                        color = if (isActive) OrangeAccent else TextPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 10.dp * scale, vertical = 4.dp * scale)
                                    )
                                }
                            }
                        }
                    }
                }

                // Live Frequency Map Result
                Surface(
                    color = Color(0xFF13131C),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp * scale),
                        verticalArrangement = Arrangement.spacedBy(4.dp * scale)
                    ) {
                        Text(
                            "FREQUENCY HASH MAP (O(1) Avg Update):",
                            color = BlueAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (step.freqMap.isEmpty()) {
                            Text("Map empty", color = TextSecondary, fontSize = 11.sp)
                        } else {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp * scale),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                step.freqMap.forEach { pair ->
                                    val isCurrentChar = pair.char == step.currentChar
                                    Surface(
                                        color = if (isCurrentChar) Color(0xFF1A2B3C) else Color(0xFF181824),
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, if (isCurrentChar) BlueAccent else CardBorderColor)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp * scale, vertical = 6.dp * scale),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text("'${pair.char}'", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            Text("count: ${pair.count}", color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ApplicationScenario.RANGE_QUERY_COMPARISON -> {
                // Range Query Side-by-side comparison
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp * scale)
                ) {
                    // Hash Table Card
                    Surface(
                        color = Color(0xFF13131C),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardBorderColor),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp * scale),
                            verticalArrangement = Arrangement.spacedBy(6.dp * scale)
                        ) {
                            Text(
                                "HASH TABLE (UNORDERED):",
                                color = OrangeAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text("Full scan O(capacity + N)", color = TextSecondary, fontSize = 9.sp)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                step.hashBucketKeys?.forEachIndexed { idx, key ->
                                    val isVisited = idx in step.hashVisitedBuckets
                                    val inRange = key != null && key in (step.rangeMin ?: 0)..(step.rangeMax ?: 0)
                                    Surface(
                                        color = when {
                                            isVisited && inRange -> Color(0xFF123820)
                                            isVisited -> Color(0xFF2A1C12)
                                            else -> Color(0xFF181824)
                                        },
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, if (isVisited && inRange) GreenAccent else if (isVisited) OrangeAccent else CardBorderColor),
                                        modifier = Modifier.weight(1f).padding(horizontal = 1.dp * scale)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 4.dp * scale)) {
                                            Text(
                                                "${key ?: "·"}",
                                                color = if (inRange) GreenAccent else TextPrimary,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Balanced BST Card
                    Surface(
                        color = Color(0xFF13131C),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CardBorderColor),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp * scale),
                            verticalArrangement = Arrangement.spacedBy(6.dp * scale)
                        ) {
                            Text(
                                "BALANCED BST (SORTED):",
                                color = BlueAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text("Range [10..25] O(log N + k) tree traversal", color = TextSecondary, fontSize = 9.sp)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                step.bstKeys?.forEach { key ->
                                    val isMatched = key in step.bstMatchedKeys
                                    Surface(
                                        color = if (isMatched) Color(0xFF123820) else Color(0xFF181824),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, if (isMatched) GreenAccent else CardBorderColor),
                                        modifier = Modifier.weight(1f).padding(horizontal = 1.dp * scale)
                                    ) {
                                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 4.dp * scale)) {
                                            Text(
                                                "$key",
                                                color = if (isMatched) GreenAccent else TextSecondary,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ApplicationScenario.MUTABLE_KEY_PITFALL -> {
                // Mutable Key Pitfall visualization
                Surface(
                    color = Color(0xFF13131C),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (step.keyMutated) RedAccent else CardBorderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp * scale),
                        verticalArrangement = Arrangement.spacedBy(6.dp * scale)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "MUTABLE KEY PITFALL",
                                color = if (step.keyMutated) RedAccent else OrangeAccent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (step.keyMutated) {
                                Surface(
                                    color = Color(0xFF381212),
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, RedAccent)
                                ) {
                                    Text(
                                        "KEY MUTATED IN-PLACE",
                                        color = RedAccent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 6.dp * scale, vertical = 3.dp * scale)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp * scale),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (step.keyInserted) "Entry stored at bucket [${step.storedSlotIndex}] (hash(${step.originalKeyId}) % 8)" else "Next: insert User(id=${step.originalKeyId}) into bucket [${step.storedSlotIndex}]",
                                color = BlueAccent,
                                fontSize = 10.sp
                            )
                            if (step.searchedSlotIndex != null) {
                                Text(
                                    text = "➔ Lookup checked bucket [${step.searchedSlotIndex}] (hash(${step.mutatedKeyId}) % 8)",
                                    color = RedAccent,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Array slots 0..7
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            (0..7).forEach { idx ->
                                val isStored = step.keyInserted && idx == step.storedSlotIndex
                                val isSearched = idx == step.searchedSlotIndex
                                Surface(
                                    color = when {
                                        isSearched -> Color(0xFF381212)
                                        isStored -> Color(0xFF13233A)
                                        else -> Color(0xFF181824)
                                    },
                                    shape = RoundedCornerShape(6.dp),
                                    border = BorderStroke(1.dp, when {
                                        isSearched -> RedAccent
                                        isStored -> BlueAccent
                                        else -> CardBorderColor
                                    }),
                                    modifier = Modifier.weight(1f).height(44.dp * scale).padding(horizontal = 1.dp * scale)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = if (isStored) "id:${if (step.keyMutated) step.mutatedKeyId else step.originalKeyId}" else "·",
                                            color = if (isSearched) RedAccent else TextPrimary,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            textAlign = TextAlign.Center
                                        )
                                        Text("[$idx]", color = TextSecondary, fontSize = 8.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HashTableApplicationsDetailsAndStepsContent(
    step: ApplicationsTraceStep,
    steps: List<ApplicationsTraceStep>,
    stepIndex: Int,
    totalSteps: Int,
    scale: Float
) {
    val base = LocalTextStyle.current
    // All three scenarios need the same validated compact presentation; no old-panel fallback.
    val sequence = remember(steps, totalSteps, base) {
        steps.mapIndexed { index, item ->
            r1DataStructureLines(base, index, totalSteps, hashApplicationEssentialStep(item), compact = true)
        }
    }
    val current = r1DataStructureLines(base, stepIndex, totalSteps, hashApplicationEssentialStep(step), compact = true)
    R1NaturalDetailsPanel(
        stepKey = step.scenario to stepIndex, stepIndex = stepIndex, totalSteps = totalSteps,
        normalCurrent = current, compactCurrent = current,
        normalSequence = sequence, compactSequence = sequence,
        displayColor = { index -> if (index == 3) hashApplicationOperationColor(step) else null }
    )
}

private fun hashApplicationEssentialStep(item: ApplicationsTraceStep): R2EssentialStep {
    val recommendation = when (item.scenario) {
        ApplicationScenario.FREQUENCY_COUNTER -> "Expected O(1) per update; O(n) total"
        ApplicationScenario.RANGE_QUERY_COMPARISON -> "Rule: Use BST for range queries & order"
        ApplicationScenario.MUTABLE_KEY_PITFALL -> "Keep hash/equality fields stable"
    }
    return R2EssentialStep(item.explanation, item.badgeText, listOf(
        R2SecondaryDetail("SCENARIO RESULT", TextSecondary), R2SecondaryDetail(recommendation, GreenAccent)
    ))
}

private fun hashApplicationOperationColor(step: ApplicationsTraceStep): Color = when (step.scenario) {
    ApplicationScenario.MUTABLE_KEY_PITFALL -> if (step.keyMutated) RedAccent else OrangeAccent
    ApplicationScenario.RANGE_QUERY_COMPARISON -> BlueAccent
    ApplicationScenario.FREQUENCY_COUNTER -> GreenAccent
}
