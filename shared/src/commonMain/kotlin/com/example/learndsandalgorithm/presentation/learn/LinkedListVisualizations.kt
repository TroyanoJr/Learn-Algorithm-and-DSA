package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DarkCardBgColor = Color(0xFF181820)
private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)
internal val linkedTraversalOptions = listOf("TRAVERSE" to "Traversal", "ACCESS" to "Access index 3", "FOUND" to "Search 45", "MISSING" to "Search 99")
internal val linkedOperationOptions = listOf("HEAD" to "At Head O(1)", "TAIL" to "At Tail O(n)", "MIDDLE" to "In Middle")
internal data class LinkedDetailsEntry(val label: String, val explanation: String, val footer: String? = null)

@Composable
internal fun LinkedListStepsCard(
    label: String,
    explanation: String,
    stepIndex: Int,
    totalSteps: Int,
    isCompleted: Boolean,
    footer: String? = null,
    sequence: List<LinkedDetailsEntry>? = null,
    naturalDetails: Boolean = false
) {
    val base = LocalTextStyle.current
    if (naturalDetails) {
        fun lines(index: Int, entry: LinkedDetailsEntry, compact: Boolean) = buildList {
            add(compactTradeoffLine(base, "Steps · ${index + 1} / $totalSteps", OrangeAccent, if (compact) 11 else 12, if (compact) 14 else 15, true))
            if (entry.label != "Steps") add(compactTradeoffLine(base, entry.label, TextPrimary, if (compact) 11 else 12, if (compact) 14 else 15, true))
            entry.footer?.let { add(compactTradeoffLine(base, it, GreenAccent, if (compact) 10 else 11, if (compact) 13 else 14, true)) }
            add(compactTradeoffLine(base, "CURRENT OPERATION", TextSecondary, 10, 12, true))
            add(compactTradeoffLine(base, entry.explanation, TextPrimary, if (compact) 11 else 13, if (compact) 14 else 18))
        }
        val entry = LinkedDetailsEntry(label, explanation, footer)
        val normal = remember(sequence, totalSteps, base) { sequence?.mapIndexed { i, item -> lines(i, item, false) } }
        val compact = remember(sequence, totalSteps, base) { sequence?.mapIndexed { i, item -> lines(i, item, true) } }
        R1NaturalDetailsPanel(label, stepIndex, totalSteps, lines(stepIndex, entry, false),
            lines(stepIndex, entry, true), normal, compact,
            displayColor = { if (it == 0 && isCompleted) GreenAccent else null })
        return
    }
    val heading = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val labelStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val footerStyle = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
    val operationHeading = base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val explanationStyle = base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
    fun texts(index: Int, entry: LinkedDetailsEntry) = listOf(
        VisualizerEssentialText("Steps · ${index + 1} / $totalSteps", heading), VisualizerEssentialText(entry.label, labelStyle)
    ) + listOfNotNull(entry.footer?.let { VisualizerEssentialText(it, footerStyle) }) + listOf(
        VisualizerEssentialText("CURRENT OPERATION", operationHeading), VisualizerEssentialText(entry.explanation, explanationStyle)
    )
    val current = texts(stepIndex, LinkedDetailsEntry(label, explanation, footer))
    val allTexts = remember(sequence, totalSteps, heading, labelStyle, footerStyle, operationHeading, explanationStyle) {
        sequence?.mapIndexed(::texts)
    }
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val padding = with(density) { 2 * 4.dp.roundToPx() }
    val sectionGapPx = with(density) { 2.dp.roundToPx() }
    ReportVisualizerDetails(VisualizerDetailsRequirements(current, padding, padding + sectionGapPx,
        visualizerVerifiedDetailsSequence(allTexts, current, stepIndex, totalSteps)))
    Surface(color = Color(0xFF161622), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(4.dp)) {
        val width = with(density) { maxWidth.roundToPx() }
        val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
        fun measured(items: List<VisualizerEssentialText>) = measureVisualizerEssentialText(width, items) { text, style, available ->
            measurer.visualizerTextHeight(text, style, available)
        } ?: Int.MAX_VALUE
        val fixed = measured(listOf(current.first(), current[current.lastIndex - 1]))
        val first = measured(current.subList(1, current.lastIndex - 1))
        val second = measured(listOf(current.last()))
        val available = (height.toLong() - fixed - sectionGapPx).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
        val fits = fixed != Int.MAX_VALUE && first != Int.MAX_VALUE && second != Int.MAX_VALUE &&
            fixed.toLong() + first + second + sectionGapPx <= height.toLong()
        val weights = visualizerEssentialSplitWeights(available, first, second)
        Column(Modifier.fillMaxSize()) {
            Text("Steps · ${stepIndex + 1} / $totalSteps", color = if (isCompleted) GreenAccent else OrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            androidx.compose.runtime.key(stepIndex, label) {
                Column(Modifier.fillMaxWidth().let { if (fits) it else it.weight(weights.first).verticalScroll(rememberScrollState()) }) {
                    Text(label, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    footer?.let { Text(it, color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Spacer(Modifier.height(2.dp))
            Text("CURRENT OPERATION", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            androidx.compose.runtime.key(stepIndex, label) {
                Column(Modifier.fillMaxWidth().let { if (fits) it else it.weight(weights.second).verticalScroll(rememberScrollState()) }) {
                    Text(explanation, color = TextPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        }
    }
}

@Composable
private fun LinkedListIntroductionVisual(stepIndex: Int, nodeValues: List<String>) {
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val isHeadHighlighted = stepIndex == 0 || stepIndex == 1
        val headBorderColor = if (isHeadHighlighted) OrangeAccent else CardBorderColor
        val headBgColor = if (isHeadHighlighted) Color(0xFF2A1C12) else Color(0xFF13131C)
        val headTextColor = if (isHeadHighlighted) OrangeAccent else TextSecondary

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(headBgColor)
                .border(1.dp, headBorderColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = "head •",
                color = headTextColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = "──►",
            color = if (isHeadHighlighted) OrangeAccent else TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        nodeValues.forEachIndexed { index, value ->
            val isNodeHighlighted = when (stepIndex) {
                0 -> index == 0
                1 -> true
                2 -> index == 2
                else -> false
            }

            val nodeBg = when {
                isNodeHighlighted && stepIndex == 2 -> Color(0xFF092317)
                isNodeHighlighted -> Color(0xFF2A1C12)
                else -> Color(0xFF13131C)
            }

            val nodeBorder = when {
                isNodeHighlighted && stepIndex == 2 -> GreenAccent
                isNodeHighlighted -> OrangeAccent
                else -> CardBorderColor
            }

            Surface(
                modifier = Modifier,
                color = nodeBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(if (isNodeHighlighted) 1.5.dp else 1.dp, nodeBorder),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "DATA",
                            color = TextSecondary,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = value,
                            color = if (isNodeHighlighted) TextPrimary else TextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.size(6.dp))
                    Box(
                        modifier = Modifier
                            .size(1.dp, 24.dp)
                            .background(CardBorderColor)
                    )
                    Spacer(modifier = Modifier.size(6.dp))

                    val nextTextColor = when {
                        isNodeHighlighted && stepIndex == 2 -> GreenAccent
                        isNodeHighlighted -> OrangeAccent
                        else -> TextSecondary
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "NEXT",
                            color = TextSecondary,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "•",
                            color = nextTextColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            val isArrowHighlighted = when (stepIndex) {
                0 -> index == 0
                1 -> index < nodeValues.size - 1
                2 -> index == nodeValues.size - 1
                else -> false
            }

            Text(
                text = "─►",
                color = if (isArrowHighlighted && stepIndex == 2) GreenAccent else if (isArrowHighlighted) OrangeAccent else TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        val isNullHighlighted = stepIndex == 2
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isNullHighlighted) Color(0xFF092317) else Color(0xFF13131C))
                .border(
                    1.dp,
                    if (isNullHighlighted) GreenAccent else CardBorderColor,
                    RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "null",
                color = if (isNullHighlighted) GreenAccent else TextSecondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

internal fun linkedListIntroductionExplanation(stepIndex: Int): String = when (stepIndex) {
        0 -> "Start at head: the pointer stores the address of node 12; head itself is not a data node."
        1 -> "Follow next: each node holds data and a reference to its successor (12 → 7 → 19)."
        else -> "Reach the end: node 19 points to null (nullptr in C++, None in Python), ending the list."
    }

@Composable
internal fun LinkedListIntroductionDetails(stepIndex: Int, totalSteps: Int, isCompleted: Boolean) {
    LinkedListStepsCard(
        label = "Steps",
        explanation = linkedListIntroductionExplanation(stepIndex),
        stepIndex = stepIndex,
        totalSteps = totalSteps,
        isCompleted = isCompleted,
        sequence = remember(totalSteps) { (0 until totalSteps).map { LinkedDetailsEntry("Steps", linkedListIntroductionExplanation(it)) } },
        naturalDetails = true
    )
}

@Composable
internal fun LinkedListIntroductionVisualizationCard() {
    val nodeValues = listOf("12", "7", "19")
    val scenes = remember(nodeValues) { LinkedListSceneBuilder.buildIntroductionScenes(nodeValues) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val totalSteps = 3
    val playback = rememberVisualizerPlaybackState(stepCount = totalSteps, initialStep = 0)
    val viewportState = rememberVisualizerCanvasState()
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val currentScene = scenes.getOrNull(stepIndex)

    if (!autoExpand) {
        ArrayWindowButton(text = "Open linked list visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        VisualizerModal(
            title = "LINKED LIST INTRODUCTION",
            allocationScenarioKey = Unit,
            statusSequence = listOf("START AT HEAD", "FOLLOW NEXT", "REACH END"),
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
            statusText = when (stepIndex) {
                0 -> "START AT HEAD"
                1 -> "FOLLOW NEXT"
                else -> "REACH END"
            },
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = totalSteps,
            isPlaying = isPlaying,
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            },
            visualContent = {
                if (currentScene != null) {
                    LinkedListSceneRenderer(scene = currentScene, modifier = Modifier.fillMaxSize(), viewportState = viewportState, sequence = scenes)
                } else {
                    LinkedListIntroductionVisual(stepIndex = stepIndex, nodeValues = nodeValues)
                }
            },
            detailsContent = {
                LinkedListIntroductionDetails(stepIndex = stepIndex, totalSteps = totalSteps, isCompleted = isCompleted)
            }
        )
    }
}

@Composable
private fun LinkedListTraversalVisual(
    nodeValues: List<String>,
    currentNode: Int?,
    focusedNode: Int?,
    visitedNodes: Set<Int>
) {
    Row(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val isHeadActive = currentNode == 0
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (isHeadActive) Color(0xFF2A1C12) else Color(0xFF13131C))
                .border(1.dp, if (isHeadActive) OrangeAccent else CardBorderColor, RoundedCornerShape(8.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Text(
                text = "head •",
                color = if (isHeadActive) OrangeAccent else TextSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = "──►",
            color = if (isHeadActive) OrangeAccent else TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        nodeValues.forEachIndexed { index, value ->
            val isCurrent = currentNode == index
            val isVisited = visitedNodes.contains(index)

            val nodeBg = when {
                isCurrent -> Color(0xFF2A1C12)
                isVisited -> Color(0xFF161F1A)
                else -> Color(0xFF13131C)
            }

            val nodeBorder = when {
                isCurrent -> OrangeAccent
                isVisited -> GreenAccent
                else -> CardBorderColor
            }

            Surface(
                modifier = Modifier,
                color = nodeBg,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(if (isCurrent) 1.5.dp else 1.dp, nodeBorder),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "DATA",
                            color = TextSecondary,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = value,
                            color = if (isCurrent || isVisited) TextPrimary else TextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.size(6.dp))
                    Box(
                        modifier = Modifier
                            .size(1.dp, 24.dp)
                            .background(CardBorderColor)
                    )
                    Spacer(modifier = Modifier.size(6.dp))

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "NEXT",
                            color = TextSecondary,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "•",
                            color = if (isCurrent) OrangeAccent else TextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (index < nodeValues.lastIndex) {
                Text(
                    text = "─►",
                    color = if (index < (currentNode ?: -1)) GreenAccent else TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
internal fun LinkedListTraversalDetails(
    label: String,
    explanation: String,
    footer: String,
    stepIndex: Int,
    totalSteps: Int,
    isCompleted: Boolean,
    sequence: List<LinkedDetailsEntry>
) {
    LinkedListStepsCard(
        label = label,
        explanation = explanation,
        stepIndex = stepIndex,
        totalSteps = totalSteps,
        isCompleted = isCompleted,
        footer = footer,
        sequence = sequence,
        naturalDetails = true
    )
}

@Composable
internal fun LinkedListTraversalSearchAccessVisualizationCard() {
    var scenario by rememberSaveable { mutableStateOf("ACCESS") } // "ACCESS", "FOUND", "MISSING"
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val nodeValues = LinkedListTrace.initialTraversalNodeValues
    val steps = remember(scenario) { LinkedListTrace.traversalSteps(scenario) }
    val scenes = remember(steps, nodeValues) { LinkedListSceneBuilder.buildTraversalScenes(steps, nodeValues) }

    val totalSteps = steps.size
    val playback = rememberVisualizerPlaybackState(stepCount = totalSteps, initialStep = 0, key = scenario)
    val viewportState = rememberVisualizerCanvasState(key = scenario)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val currentScene = scenes.getOrNull(stepIndex)

    if (!autoExpand) {
        ArrayWindowButton(text = "Open search & access visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        VisualizerModal(
            title = "LINKED LIST SEARCH & ACCESS",
            allocationScenarioKey = scenario,
            statusSequence = remember(steps) { steps.mapIndexed { i, _ -> if (i == steps.lastIndex) "COMPLETE" else "STEP ${i + 1} / ${steps.size}" } },
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
            statusText = if (isCompleted) "COMPLETE" else "STEP ${stepIndex + 1} / $totalSteps",
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = totalSteps,
            isPlaying = isPlaying,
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
                LinkedListScenarioSelector(
                    options = linkedTraversalOptions,
                    selected = scenario,
                    onSelected = { newScenario: String ->
                        scenario = newScenario
                    }
                )
            },
            visualContent = {
                if (currentScene != null) {
                    LinkedListSceneRenderer(scene = currentScene, modifier = Modifier.fillMaxSize(), viewportState = viewportState, sequence = scenes)
                } else {
                    LinkedListTraversalVisual(
                        nodeValues = nodeValues,
                        currentNode = currentStep.currentNode,
                        focusedNode = currentStep.currentNode,
                        visitedNodes = currentStep.visitedNodes
                    )
                }
            },
            detailsContent = {
                LinkedListTraversalDetails(
                    label = currentStep.title,
                    explanation = currentStep.explanation,
                    footer = currentStep.result,
                    stepIndex = stepIndex,
                    totalSteps = totalSteps,
                    isCompleted = isCompleted,
                    sequence = remember(steps) { steps.map { LinkedDetailsEntry(it.title, it.explanation, it.result) } }
                )
            }
        )
    }
}

@Composable
internal fun LinkedListInsertionVisualizationCard() {
    var scenario by rememberSaveable { mutableStateOf("HEAD") } // "HEAD", "TAIL", "MIDDLE"
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val steps = remember(scenario) { LinkedListTrace.insertionSteps(scenario) }
    val scenes = remember(steps) { LinkedListSceneBuilder.buildInsertionScenes(steps) }

    val totalSteps = steps.size
    val playback = rememberVisualizerPlaybackState(stepCount = totalSteps, initialStep = 0, key = scenario)
    val viewportState = rememberVisualizerCanvasState(key = scenario)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val currentScene = scenes.getOrNull(stepIndex)

    if (!autoExpand) {
        ArrayWindowButton(text = "Open insertion visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        VisualizerModal(
            title = "LINKED LIST INSERTION",
            allocationScenarioKey = scenario,
            statusSequence = remember(steps) { steps.mapIndexed { i, _ -> if (i == steps.lastIndex) "COMPLETE" else "STEP ${i + 1} / ${steps.size}" } },
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
            statusText = if (isCompleted) "COMPLETE" else "STEP ${stepIndex + 1} / $totalSteps",
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = totalSteps,
            isPlaying = isPlaying,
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
                LinkedListScenarioSelector(
                    options = linkedOperationOptions,
                    selected = scenario,
                    onSelected = { newScenario: String ->
                        scenario = newScenario
                    }
                )
            },
            visualContent = {
                if (currentScene != null) {
                    LinkedListSceneRenderer(scene = currentScene, modifier = Modifier.fillMaxSize(), viewportState = viewportState, sequence = scenes)
                } else {
                    FitToPane(modifier = Modifier.fillMaxSize(), fitFillFraction = 0.95f, fitMaxScale = 1.1f) {
                        LinkedListOperationDiagram(
                            nodeOrder = currentStep.order,
                            links = currentStep.links,
                            headValue = currentStep.head,
                            highlightedNodes = currentStep.highlighted,
                            activeNode = currentStep.activeNode,
                            detachedNodes = currentStep.detachedNodes,
                            nodeBadges = currentStep.badges,
                            stepKey = scenario to stepIndex,
                            fitMode = true
                        )
                    }
                }
            },
            detailsContent = {
                LinkedListStepsCard(
                    label = currentStep.title,
                    explanation = currentStep.explanation,
                    stepIndex = stepIndex,
                    totalSteps = totalSteps,
                    isCompleted = isCompleted,
                    sequence = remember(steps) { steps.map { LinkedDetailsEntry(it.title, it.explanation) } }
                )
            }
        )
    }
}

@Composable
internal fun LinkedListRemovalVisualizationCard() {
    var scenario by rememberSaveable { mutableStateOf("HEAD") } // "HEAD", "TAIL", "MIDDLE"
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val steps = remember(scenario) { LinkedListTrace.removalSteps(scenario) }
    val scenes = remember(steps) { LinkedListSceneBuilder.buildRemovalScenes(steps) }

    val totalSteps = steps.size
    val playback = rememberVisualizerPlaybackState(stepCount = totalSteps, initialStep = 0, key = scenario)
    val viewportState = rememberVisualizerCanvasState(key = scenario)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val currentStep = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    val currentScene = scenes.getOrNull(stepIndex)

    if (!autoExpand) {
        ArrayWindowButton(text = "Open removal visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        VisualizerModal(
            title = "LINKED LIST REMOVAL",
            allocationScenarioKey = scenario,
            statusSequence = remember(steps) { steps.mapIndexed { i, _ -> if (i == steps.lastIndex) "COMPLETE" else "STEP ${i + 1} / ${steps.size}" } },
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
            statusText = if (isCompleted) "COMPLETE" else "STEP ${stepIndex + 1} / $totalSteps",
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = totalSteps,
            isPlaying = isPlaying,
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
                LinkedListScenarioSelector(
                    options = linkedOperationOptions,
                    selected = scenario,
                    onSelected = { newScenario: String ->
                        scenario = newScenario
                    }
                )
            },
            visualContent = {
                if (currentScene != null) {
                    LinkedListSceneRenderer(scene = currentScene, modifier = Modifier.fillMaxSize(), viewportState = viewportState, sequence = scenes)
                } else {
                    FitToPane(modifier = Modifier.fillMaxSize(), fitFillFraction = 0.95f, fitMaxScale = 1.1f) {
                        LinkedListOperationDiagram(
                            nodeOrder = currentStep.order,
                            links = currentStep.links,
                            headValue = currentStep.head,
                            highlightedNodes = currentStep.highlighted,
                            activeNode = currentStep.activeNode,
                            detachedNodes = currentStep.detachedNodes,
                            nodeBadges = currentStep.badges,
                            stepKey = scenario to stepIndex,
                            fitMode = true
                        )
                    }
                }
            },
            detailsContent = {
                LinkedListStepsCard(
                    label = currentStep.title,
                    explanation = currentStep.explanation,
                    stepIndex = stepIndex,
                    totalSteps = totalSteps,
                    isCompleted = isCompleted,
                    sequence = remember(steps) { steps.map { LinkedDetailsEntry(it.title, it.explanation) } },
                    naturalDetails = true
                )
            }
        )
    }
}

internal val linkedListComplexityRows = listOf(
    Triple("Access by Index", "Array O(1)", "O(n) traversal required"),
    Triple("Insert / Delete at Head", "Array O(n) shift", "O(1) pointer rewire"),
    Triple("Insert at Tail", "Array O(1) amortized", "O(1) with tail; O(n) without"),
    Triple("Delete at Tail", "Array O(1) amortized", "O(n) to find predecessor")
)

@Composable
internal fun LinkedListPerformanceComparisonVisualizationCard() {
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("ARRAY VS LINKED LIST PERFORMANCE", color = OrangeAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LinkedListTypeCard("Singly Linked List", "Every node stores data and a next pointer. One-directional traversal from head.", doubly = false)
                LinkedListTypeCard("Doubly Linked List", "Nodes store data plus prev and next pointers. Enables bidirectional traversal.", doubly = true)
            }

            Surface(color = Color(0xFF13131C), shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, CardBorderColor), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Time Complexity Summary", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    linkedListComplexityRows.forEach { (operation, arrayCost, listCost) ->
                        LinkedListComplexityRow(operation, arrayCost, listCost)
                    }
                }
            }
        }
    }
}

@Composable
internal fun LinkedListTypeCard(title: String, description: String, doubly: Boolean) {
    Surface(
        color = Color(0xFF13131C),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, color = TextPrimary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (doubly) Text("←", color = BlueAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Surface(color = DarkCardBgColor, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, CardBorderColor)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (doubly) LinkedListNodeField("PREV", "•")
                        LinkedListNodeField("DATA", "12")
                        LinkedListNodeField("NEXT", "•")
                    }
                }
                Text("→", color = OrangeAccent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(if (doubly) "tail" else "null", color = TextSecondary, fontSize = 10.sp)
            }
            Text(description, color = TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
    }
}

@Composable
internal fun LinkedListNodeField(label: String, value: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = 36.dp)
    ) {
        Text(label, color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        Text(value, color = BlueAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun LinkedListComplexityRow(operation: String, arrayCost: String, listCost: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(operation, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(arrayCost, color = BlueAccent, fontSize = 10.sp)
            Text("·", color = TextSecondary, fontSize = 10.sp)
            Text("Singly linked $listCost", color = GreenAccent, fontSize = 10.sp)
        }
    }
}

@Composable
internal fun LinkedListVisualizerHeader(title: String, stepIndex: Int, stepCount: Int, completed: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = OrangeAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
        Text(
            if (completed) "COMPLETE" else "STEP ${stepIndex + 1} / $stepCount",
            color = if (completed) GreenAccent else BlueAccent,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun LinkedListScenarioSelector(
    options: List<Pair<String, String>>,
    selected: String,
    onSelected: (String) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box {
        Text((options.firstOrNull { it.first == selected }?.second ?: selected) + " ▾",
            color = OrangeAccent, modifier = Modifier.clickable { menuOpen = true }.padding(6.dp))
        AppOverlayMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            options.forEach { (value, label) ->
                AppOverlayMenuItem(isSelected = value == selected, text = { Text(label) }, onClick = { menuOpen = false; onSelected(value) })
            }
        }
    }
}

@Composable
internal fun LinkedListOperationDiagram(
    nodeOrder: List<String>,
    links: Set<Pair<String, String>>,
    headValue: String,
    highlightedNodes: Set<String>,
    activeNode: String,
    visibilityTargets: List<String> = emptyList(),
    detachedNodes: List<String> = emptyList(),
    nodeBadges: Map<String, String> = emptyMap(),
    stepKey: Any,
    fitMode: Boolean = true
) {
    val scrollState = rememberScrollState()
    val diagramItems = remember(nodeOrder, detachedNodes) {
        (nodeOrder + "null" + detachedNodes).distinct()
    }
    val requesters = remember(diagramItems) {
        diagramItems.associateWith { BringIntoViewRequester() }
    }
    var skipInitialVisibilityRequest by remember { mutableStateOf(true) }

    LaunchedEffect(stepKey, activeNode, diagramItems) {
        if (skipInitialVisibilityRequest) {
            skipInitialVisibilityRequest = false
            return@LaunchedEffect
        }
        visibilityTargets.forEach { value -> requesters[value]?.bringIntoView() }
        requesters[activeNode]?.bringIntoView()
    }

    Surface(
        color = Color(0xFF13131C),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, CardBorderColor),
        modifier = if (fitMode) Modifier else Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 6.dp, vertical = 6.dp)
                .then(if (fitMode) Modifier else Modifier.fillMaxWidth().horizontalScroll(scrollState)),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = Color(0xFF2A1C12),
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, OrangeAccent)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("HEAD", color = OrangeAccent, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Text(headValue, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            nodeOrder.forEachIndexed { index, value ->
                LinkedListOperationNode(
                    value = value,
                    nextTarget = links.firstOrNull { it.first == value }?.second ?: "—",
                    badge = nodeBadges[value],
                    highlighted = value in highlightedNodes,
                    requester = requesters.getValue(value)
                )
                val nextValue = nodeOrder.getOrNull(index + 1) ?: "null"
                val isLinked = (value to nextValue) in links
                Text(
                    if (isLinked) "─►" else "···",
                    color = if (isLinked && (value in highlightedNodes || nextValue in highlightedNodes)) BlueAccent else TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(16.dp),
                    textAlign = TextAlign.Center
                )
            }

            Box(
                modifier = Modifier
                    .bringIntoViewRequester(requesters.getValue("null"))
                    .clip(RoundedCornerShape(8.dp))
                    .background(if ("null" in highlightedNodes) Color(0xFF092317) else DarkCardBgColor)
                    .border(1.dp, if ("null" in highlightedNodes) GreenAccent else CardBorderColor, RoundedCornerShape(8.dp))
                    .padding(horizontal = 9.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("null", color = if ("null" in highlightedNodes) GreenAccent else TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }

            detachedNodes.forEach { value ->
                LinkedListOperationNode(
                    value = value,
                    nextTarget = links.firstOrNull { it.first == value }?.second ?: "—",
                    badge = nodeBadges[value] ?: "DETACHED",
                    highlighted = value in highlightedNodes,
                    requester = requesters.getValue(value)
                )
            }
        }
    }
}

@Composable
internal fun LinkedListOperationNode(
    value: String,
    nextTarget: String,
    badge: String?,
    highlighted: Boolean,
    requester: BringIntoViewRequester
) {
    Column(
        modifier = Modifier.bringIntoViewRequester(requester),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Box(modifier = Modifier.height(15.dp), contentAlignment = Alignment.Center) {
            if (badge != null) Text(badge, color = if (badge == "REMOVED") RedAccent else OrangeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        Surface(
            color = if (highlighted) Color(0xFF2A1C12) else DarkCardBgColor,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(if (highlighted) 1.5.dp else 1.dp, if (highlighted) OrangeAccent else CardBorderColor)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LinkedListNodeField("DATA", value)
                Box(Modifier.width(1.dp).height(32.dp).background(CardBorderColor))
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(20.dp).height(38.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("NEXT", color = TextSecondary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Text(nextTarget, color = if (nextTarget == "—") TextSecondary else BlueAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
