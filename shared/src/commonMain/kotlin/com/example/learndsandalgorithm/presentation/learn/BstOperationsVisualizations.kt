package com.example.learndsandalgorithm.presentation.learn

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

private fun BstOpType.detailsLabel(): String = when (this) {
    BstOpType.SEARCH -> "SEARCH"
    BstOpType.INSERT -> "INSERT"
    BstOpType.DELETE_CASE_1_LEAF -> "DELETE LEAF"
    BstOpType.DELETE_CASE_2_ONE_CHILD -> "DELETE 1-CHILD"
    BstOpType.DELETE_CASE_3_TWO_CHILDREN -> "DELETE 2-CHILDREN"
}

private fun bstOperationsStatus(step: BstOperationsTraceStep): String = when (step.opType) {
    BstOpType.SEARCH -> "BST SEARCH (Target ${step.targetVal})"
    BstOpType.INSERT -> "BST INSERT (Target ${step.targetVal})"
    BstOpType.DELETE_CASE_1_LEAF -> "DELETE CASE 1: LEAF NODE [${step.targetVal}]"
    BstOpType.DELETE_CASE_2_ONE_CHILD -> "DELETE CASE 2: 1 CHILD [${step.targetVal}]"
    BstOpType.DELETE_CASE_3_TWO_CHILDREN -> "DELETE CASE 3: 2 CHILDREN [${step.targetVal}]"
}

@Composable
internal fun BstOperationsVisualizationCard(
    title: String = "Binary Search Tree Operations, Complexity, and Trade-offs"
) {
    var selectedOp by rememberSaveable { mutableStateOf(BstOpType.SEARCH) }
    val steps = remember(selectedOp) { BstOperationsTrace.stepsForOperation(selectedOp) }
    val detailSequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText, bstOperationsDetails(it)) } }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0,
        key = selectedOp
    )
    var transitionEpoch by remember { mutableStateOf(0) }
    val viewportState = rememberVisualizerCanvasState(key = selectedOp)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    val bstOpScenes = remember(selectedOp) {
        val s = BstOperationsTrace.stepsForOperation(selectedOp)
        if (s.isNotEmpty()) {
            BstSceneBuilder.buildBstOperationsScenes(s)
        } else {
            emptyList()
        }
    }

    if (!autoExpand) {
        ArrayWindowButton(text = "Open BST operations visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = bstOperationsStatus(step)

        val statusColor = when (step.opType) {
            BstOpType.SEARCH -> BlueAccent
            BstOpType.INSERT -> OrangeAccent
            else -> RedAccent
        }

        VisualizerModal(
            title = title,
            statusText = statusText,
            statusSequence = remember(steps) { steps.map(::bstOperationsStatus) },
            allocationScenarioKey = selectedOp,
            landscapeBody = { modifier, selectorGap, visualWeight, selector, scene, details ->
                TreeLandscapeBody(modifier, selectorGap, visualWeight, selectedOp, detailSequence, bstOpScenes,
                    true, selector, scene, details)
            },
            portraitBody = { modifier, scene, details ->
                TreePortraitBody(modifier, selectedOp, detailSequence, bstOpScenes, scene, details)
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
                BstOperationSelector(
                    selectedOp = selectedOp,
                    onOpSelected = { newOp ->
                        if (newOp != selectedOp) {
                            transitionEpoch++
                            playback.reset()
                            selectedOp = newOp
                        }
                    }
                )
            },
            visualContent = {
                val currentScene = if (stepIndex in bstOpScenes.indices) bstOpScenes[stepIndex] else null
                if (currentScene != null) {
                    TreeSceneRenderer(
                        scene = currentScene,
                        sequence = bstOpScenes,
                        teachingMotion = if (step.opType == BstOpType.DELETE_CASE_3_TWO_CHILDREN) R2B4TreeMotion.SUCCESSOR else null,
                        transitionEpoch = transitionEpoch,
                        modifier = Modifier.fillMaxSize(),
                        viewportState = viewportState
                    )
                } else {
                    FitToPane(modifier = Modifier.fillMaxSize()) {
                        BstOperationsVisualizationContent(step = step, scale = 1f)
                    }
                }
            },
            detailsContent = {
                BstOperationsDetailsAndStepsContent(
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

internal val bstOperationOptions = listOf(
    BstOpType.SEARCH to "Search",
    BstOpType.INSERT to "Insert",
    BstOpType.DELETE_CASE_1_LEAF to "Del Leaf",
    BstOpType.DELETE_CASE_2_ONE_CHILD to "Del 1-Child",
    BstOpType.DELETE_CASE_3_TWO_CHILDREN to "Del 2-Children"
)

@Composable
private fun BstOperationSelector(
    selectedOp: BstOpType,
    onOpSelected: (BstOpType) -> Unit
) {
    val options = bstOperationOptions
    LinkedListScenarioSelector(
        options = options.map { it.first.name to it.second },
        selected = selectedOp.name,
        onSelected = { value -> options.firstOrNull { it.first.name == value }?.first?.let(onOpSelected) }
    )
}

@Composable
private fun BstOperationsVisualizationContent(step: BstOperationsTraceStep, scale: Float) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp * scale),
        modifier = Modifier.padding(horizontal = 8.dp)
    ) {
        // Operation Info Header Card
        Surface(
            color = Color(0xFF13131C),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, CardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(8.dp * scale).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp * scale)) {
                    Text(
                        text = "BST OPERATION: ${step.opType.name}",
                        color = OrangeAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Target Value: ${step.targetVal} | ${if (step.successorVal != null) "In-order Successor: ${step.successorVal}" else "Path cost: O(h + 1)"}",
                        color = TextSecondary,
                        fontSize = 10.sp
                    )
                }

                Surface(
                    color = Color(0xFF123820),
                    shape = RoundedCornerShape(6.dp),
                    border = BorderStroke(1.dp, GreenAccent)
                ) {
                    Text(
                        text = "O(h + 1)",
                        color = GreenAccent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp * scale, vertical = 4.dp * scale)
                    )
                }
            }
        }
    }
}

internal fun bstOperationsDetails(item: BstOperationsTraceStep): List<R2SecondaryDetail> {
    val secondary = mutableListOf(
        R2SecondaryDetail("BST: ${item.opType.detailsLabel()} · TARGET ${item.targetVal}", OrangeAccent),
        R2SecondaryDetail("O(h + 1) · BALANCED O(log N) · SKEWED O(N)", GreenAccent),
        R2SecondaryDetail("INSPECTING: " + (item.inspectedNodeId?.let { id ->
            item.nodes.firstOrNull { it.id == id }?.let { "[${it.value}]" }
        } ?: "NO NODE SELECTED"), TextSecondary)
    )
    item.successorVal?.let { secondary.add(R2SecondaryDetail("SUCCESSOR: $it", BlueAccent)) }
    return secondary
}

@Composable
private fun BstOperationsDetailsAndStepsContent(
    step: BstOperationsTraceStep, steps: List<BstOperationsTraceStep>, stepIndex: Int, totalSteps: Int, scale: Float
) {
    R2EducationalDetails(stepIndex, stepIndex, totalSteps, step.explanation, step.badgeText, bstOperationsDetails(step),
        sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText, bstOperationsDetails(it)) } }, treeTypography = true)
}
