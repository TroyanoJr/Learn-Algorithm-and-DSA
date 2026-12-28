package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

internal enum class BstPresentationState { CHECKING, VALID, INVALID }

internal fun bstPresentationState(step: BinaryTreeBstTraceStep): BstPresentationState = when {
    !step.isValidBst -> BstPresentationState.INVALID
    step.scenario == BstComparisonScenario.INVALID_BST_VIOLATION -> BstPresentationState.CHECKING
    else -> BstPresentationState.VALID
}

private val BstPresentationState.label: String get() = when (this) {
    BstPresentationState.CHECKING -> "CHECKING BST"
    BstPresentationState.VALID -> "VALID BST"
    BstPresentationState.INVALID -> "INVALID BST"
}

private val BstPresentationState.accent: Color get() = when (this) {
    BstPresentationState.CHECKING -> OrangeAccent
    BstPresentationState.VALID -> GreenAccent
    BstPresentationState.INVALID -> RedAccent
}

private fun binaryTreeBstStatus(step: BinaryTreeBstTraceStep): String = when (step.scenario) {
    BstComparisonScenario.VALID_BST -> "VALID BINARY SEARCH TREE (left < node < right)"
    BstComparisonScenario.INVALID_BST_VIOLATION -> if (!step.isValidBst) "BST VIOLATION DETECTED!" else "BST INVARIANT CHECK"
    BstComparisonScenario.BALANCED_VS_SKEWED -> "SKEWED TREE DEGENERATION (O(N) HEIGHT)"
}

@Composable
internal fun BinaryTreeBstVisualizationCard(
    title: String = "Binary Trees and Binary Search Trees"
) {
    var selectedScenario by rememberSaveable { mutableStateOf(BstComparisonScenario.VALID_BST) }
    val steps = remember(selectedScenario) { BinaryTreeBstTrace.stepsForScenario(selectedScenario) }
    val compactScenario = bstUseCompactScenario(selectedScenario, LocalDensity.current.fontScale)
    val detailSequence = remember(steps, compactScenario) { steps.map { binaryTreeBstEssentialStep(it, compactScenario) } }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0,
        key = selectedScenario
    )
    var transitionEpoch by remember { mutableStateOf(0) }
    val viewportState = rememberVisualizerCanvasState(key = selectedScenario)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    val bstScenes = remember(selectedScenario) {
        val s = BinaryTreeBstTrace.stepsForScenario(selectedScenario)
        if (s.isNotEmpty()) {
            BstSceneBuilder.buildBstComparisonScenes(s)
        } else {
            emptyList()
        }
    }

    if (!autoExpand) {
        ArrayWindowButton(text = "Open binary tree vs BST visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = binaryTreeBstStatus(step)

        val statusColor = when (step.scenario) {
            BstComparisonScenario.INVALID_BST_VIOLATION -> if (!step.isValidBst) RedAccent else OrangeAccent
            BstComparisonScenario.BALANCED_VS_SKEWED -> OrangeAccent
            BstComparisonScenario.VALID_BST -> GreenAccent
        }

        VisualizerModal(
            title = title,
            statusText = statusText,
            statusSequence = remember(steps) { steps.map(::binaryTreeBstStatus) },
            allocationScenarioKey = selectedScenario,
            landscapeBody = { modifier, selectorGap, visualWeight, selector, scene, details ->
                TreeLandscapeBody(modifier, selectorGap, visualWeight, selectedScenario, detailSequence, bstScenes,
                    true, selector, scene, details)
            },
            portraitBody = { modifier, scene, details ->
                TreePortraitBody(modifier, selectedScenario, detailSequence, bstScenes, scene, details)
            },
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
            statusColor = statusColor,
            onReset = { transitionEpoch++; playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                transitionEpoch++
                playback.reset()
                viewportState.reset()
                isExpanded = false
            },
            topContent = {
                BstScenarioSelector(
                    selectedScenario = selectedScenario,
                    onScenarioSelected = { newScenario ->
                        if (newScenario != selectedScenario) {
                            transitionEpoch++
                            playback.reset()
                            selectedScenario = newScenario
                        }
                    }
                )
            },
            visualContent = {
                val currentScene = if (stepIndex in bstScenes.indices) bstScenes[stepIndex] else null
                if (currentScene != null) {
                    TreeSceneRenderer(
                        scene = currentScene,
                        sequence = bstScenes,
                        transitionEpoch = transitionEpoch,
                        modifier = Modifier.fillMaxSize(),
                        viewportState = viewportState
                    )
                } else {
                    FitToPane(modifier = Modifier.fillMaxSize()) {
                        BinaryTreeBstVisualizationContent(step = step, scale = 1f)
                    }
                }
            },
            detailsContent = {
                BinaryTreeBstDetailsAndStepsContent(
                    step = step,
                    detailSequence = detailSequence,
                    stepIndex = stepIndex,
                    totalSteps = steps.size
                )
            }
        )
    }
}

internal val bstScenarioOptions = listOf(
    BstComparisonScenario.VALID_BST to "1. Valid BST Ordering",
    BstComparisonScenario.INVALID_BST_VIOLATION to "2. BST Invariant Violation",
    BstComparisonScenario.BALANCED_VS_SKEWED to "3. Balanced vs Skewed Tree"
)

@Composable
private fun BstScenarioSelector(
    selectedScenario: BstComparisonScenario,
    onScenarioSelected: (BstComparisonScenario) -> Unit
) {
    val options = bstScenarioOptions
    val compact = bstUseCompactScenario(selectedScenario, LocalDensity.current.fontScale)
    if (!compact) {
        LinkedListScenarioSelector(
            options = options.map { it.first.name to it.second },
            selected = selectedScenario.name,
            onSelected = { value -> options.firstOrNull { it.first.name == value }?.first?.let(onScenarioSelected) }
        )
    } else {
        // The selected label limits the scene's minimum width. Keep full names in the menu.
        var menuOpen by remember { mutableStateOf(false) }
        Box {
            Text(bstSelectedScenarioLabel(selectedScenario, true) + " ▾",
                color = OrangeAccent, fontSize = 12.sp, lineHeight = 15.sp,
                modifier = Modifier.clickable { menuOpen = true }.padding(6.dp))
            AppOverlayMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                options.forEach { (scenario, label) ->
                    AppOverlayMenuItem(isSelected = scenario == selectedScenario, text = { Text(label) }, onClick = {
                        menuOpen = false
                        onScenarioSelected(scenario)
                    })
                }
            }
        }
    }
}

@Composable
private fun BinaryTreeBstVisualizationContent(step: BinaryTreeBstTraceStep, scale: Float) {
    val presentation = bstPresentationState(step)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp * scale),
        modifier = Modifier.padding(horizontal = 8.dp)
    ) {
        // Status Header Card
        Surface(
            color = Color(0xFF13131C),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, if (!step.isValidBst) RedAccent else CardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(10.dp * scale).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp * scale)) {
                    Text(
                        text = "BST ORDERING RULE: left < parent < right",
                        color = if (!step.isValidBst) RedAccent else OrangeAccent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (step.violationMessage != null) {
                        Text(
                            text = step.violationMessage,
                            color = RedAccent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text("Check whether each subtree satisfies the ordering rule.", color = TextSecondary, fontSize = 10.sp)
                    }
                }

                Surface(
                    color = when (presentation) {
                        BstPresentationState.INVALID -> Color(0xFF381212)
                        BstPresentationState.VALID -> Color(0xFF123820)
                        BstPresentationState.CHECKING -> Color(0xFF2A1C12)
                    },
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, presentation.accent)
                ) {
                    Text(
                        text = presentation.label,
                        color = presentation.accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp * scale, vertical = 4.dp * scale)
                    )
                }
            }
        }
    }
}

internal fun binaryTreeBstDetails(item: BinaryTreeBstTraceStep): List<R2SecondaryDetail> {
    val presentation = bstPresentationState(item)
    val secondary = mutableListOf(
        R2SecondaryDetail("BST ORDERING RULE: left < parent < right", OrangeAccent),
        R2SecondaryDetail(presentation.label, presentation.accent)
    )
    when (item.scenario) {
        BstComparisonScenario.VALID_BST -> secondary.add(R2SecondaryDetail("Root 5 · < 5 left · > 5 right", TextSecondary))
        BstComparisonScenario.INVALID_BST_VIOLATION -> item.violationMessage?.let { secondary.add(R2SecondaryDetail(it, RedAccent)) }
        BstComparisonScenario.BALANCED_VS_SKEWED -> {
            secondary.add(R2SecondaryDetail("SKEWED BINARY TREE (SORTED INPUT 1,2,3,4,5):", OrangeAccent))
            secondary.add(R2SecondaryDetail("↘ right: 1 → 2 → 3 → 4 → 5 · leaf: 5", TextPrimary))
        }
    }
    return secondary
}

internal fun bstUseCompactScenario(scenario: BstComparisonScenario, fontScale: Float): Boolean =
    r2TreeUseCompactDetails(fontScale) && scenario != BstComparisonScenario.VALID_BST

internal fun bstSelectedScenarioLabel(scenario: BstComparisonScenario, compact: Boolean): String = when {
    compact && scenario == BstComparisonScenario.INVALID_BST_VIOLATION -> "2. BST violation"
    compact && scenario == BstComparisonScenario.BALANCED_VS_SKEWED -> "3. Balanced / skewed"
    else -> bstScenarioOptions.first { it.first == scenario }.second
}

/** Presentation-only wording. The original trace and scene stay unchanged. */
internal fun binaryTreeBstEssentialStep(item: BinaryTreeBstTraceStep, compact: Boolean): R2EssentialStep {
    val original = R2EssentialStep(item.explanation, item.badgeText, binaryTreeBstDetails(item))
    if (!compact || item.scenario == BstComparisonScenario.VALID_BST) return original
    val rule = R2SecondaryDetail("BST rule: left < parent < right", OrangeAccent)
    return when (item.scenario) {
        BstComparisonScenario.INVALID_BST_VIOLATION -> when {
            !item.isValidBst && item.inspectedNodeId == "N4_bad" -> R2EssentialStep(
                "Node 4 is in root 5's right subtree, but 4 < 5. This binary tree is not a BST.",
                "INVALID BST · node 4", listOf(rule))
            item.inspectedNodeId == "N5" -> R2EssentialStep(
                "Check root 5: all left descendants < 5 and all right descendants > 5.",
                "CHECK ROOT 5", listOf(rule, R2SecondaryDetail("CHECKING BST", OrangeAccent)))
            item.inspectedNodeId == null -> R2EssentialStep(
                "Not every binary tree is a BST. Check all descendants against ancestor bounds.",
                "BST INVARIANT CHECK", listOf(rule, R2SecondaryDetail("CHECKING BST", OrangeAccent)))
            else -> original
        }
        BstComparisonScenario.BALANCED_VS_SKEWED -> {
            val details = listOf(
                R2SecondaryDetail("VALID BST · left < parent < right", GreenAccent),
                R2SecondaryDetail("Right chain: 1 → 2 → 3 → 4 → 5 · leaf: 5", TextPrimary)
            )
            when {
                item.inspectedNodeId == null -> R2EssentialStep(
                    "Sorted input 1,2,3,4,5 creates a right-skewed ordinary BST without balancing.",
                    "SKEWED BST", details)
                item.inspectedNodeId == "N1" -> R2EssentialStep(
                    "Height N−1 = 4; operations degrade from O(log N) to O(N), like a linked list.",
                    "HEIGHT 4 · O(N)", details)
                item.isTerminal && item.inspectedNodeId == "N5" -> R2EssentialStep(
                    "AVL/Red-Black rotations maintain O(log N) height.",
                    "BALANCING · O(log N)", details)
                else -> original
            }
        }
        BstComparisonScenario.VALID_BST -> original
    }
}

@Composable
private fun BinaryTreeBstDetailsAndStepsContent(
    step: BinaryTreeBstTraceStep, detailSequence: List<R2EssentialStep>, stepIndex: Int, totalSteps: Int
) {
    val current = detailSequence[stepIndex]
    R2EducationalDetails(stepIndex, stepIndex, totalSteps, current.explanation, current.operation,
        current.details, bstPresentationState(step).accent, sequence = detailSequence, treeTypography = true)
}
