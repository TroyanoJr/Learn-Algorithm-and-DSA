package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextSecondary = Color(0xFF9CA3AF)

internal fun dijkstraRelaxationStatus(step: DijkstraTraceStep, scene: VisualizationScene): String {
    val count = scene.subScenes.flatMap { it.connections }.count { it.visualState == ConnectionVisualState.RELAXING }
    return if (count > 1) {
        "RELAXING $count EDGES FROM ${step.currentVertex}"
    } else {
        "RELAXING EDGE ${step.relaxedEdge?.from} → ${step.relaxedEdge?.to} (w=${step.relaxedEdge?.weight})"
    }
}

@Composable
internal fun DijkstraVisualizationCard(
    title: String = "Dijkstra's Algorithm"
) {
    val steps = remember { DijkstraTrace.stepsForDijkstra() }
    val scenes = remember(steps) { GraphSceneBuilder.buildDijkstraScenes(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0
    )
    val viewportState = rememberVisualizerCanvasState()
    var transitionEpoch by remember { mutableStateOf(0) }
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]
    val scene = scenes[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open Dijkstra visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val structured = dijkstraStructuredDetails(steps, scenes, stepIndex, transitionEpoch)
        val statusSequence = remember(steps, scenes) { steps.mapIndexed { index, item ->
            when (item.event) {
                DijkstraStepEvent.START -> "DIJKSTRA START · SOURCE ${item.source} TO ${item.target}"
                DijkstraStepEvent.DEQUEUE_MIN -> "DEQUEUED MIN DISTANCE VERTEX ${item.currentVertex}"
                DijkstraStepEvent.RELAX_EDGE -> dijkstraRelaxationStatus(item, scenes[index])
                DijkstraStepEvent.DIJKSTRA_COMPLETE -> "DIJKSTRA COMPLETE"
            }
        } }
        val statusText = statusSequence[stepIndex]

        val statusColor = when (step.event) {
            DijkstraStepEvent.DIJKSTRA_COMPLETE -> GreenAccent
            DijkstraStepEvent.RELAX_EDGE -> OrangeAccent
            else -> BlueAccent
        }

        VisualizerModal(
            title = title,
            allocationScenarioKey = Unit,
            structuredDetails = structured,
            compactGraphChrome = true,
            statusText = statusText,
            statusSequence = statusSequence,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            fullWidthVisualWeight = 0.55f,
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
            visualContent = {
                GraphSceneRenderer(
                    scene = scene,
                    nodeClearanceDp = 36f,
                    modifier = Modifier.fillMaxSize(),
                    viewportState = viewportState,
                    sequence = scenes
                )
            },
            detailsContent = {
                DijkstraDetailsAndStepsContent(
                    step = step,
                    stepIndex = stepIndex,
                    totalSteps = steps.size,
                    frame = GraphTransitionFrame(stepIndex, transitionEpoch),
                    scale = 1f
                )
            }
        )
    }
}

@Composable
internal fun dijkstraStructuredDetails(
    steps: List<DijkstraTraceStep>, scenes: List<VisualizationScene>, stepIndex: Int, epoch: Int
): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    val frames = remember(steps, base, density, measurer, direction, resolver) {
        val bold10 = base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
        fun minWidth(text: String, style: TextStyle): Int? {
            val value = measurer.measure(text, style).multiParagraph.intrinsics.minIntrinsicWidth
            return if (!value.isFinite() || value < 0f || value >= Int.MAX_VALUE.toFloat()) null else ceil(value.toDouble()).toInt()
        }
        fun bounded(value: Long): Int? = value.takeIf { it >= 0L && it <= Int.MAX_VALUE.toLong() }?.toInt()
        val headerGap = with(density) { 5.dp.roundToPx() }
        val heading = measurer.measure("CURRENT STEP", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)), softWrap = false).size.width
        val complexity = minWidth("Non-negative weights; indexed-heap model: O((V+E) log V)", bold10)
            ?: return@remember emptyList<StructuredWidthFrame>()
        val headerWidth = bounded(heading.toLong() + headerGap + complexity) ?: return@remember emptyList<StructuredWidthFrame>()
        steps.mapIndexed { index, step ->
            StructuredWidthFrame(
                header = listOf(
                    VisualizerEssentialText("CURRENT STEP", bold10),
                    VisualizerEssentialText("Non-negative weights; indexed-heap model: O((V+E) log V)", bold10),
                    VisualizerEssentialText(step.badgeText, base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)))
                ),
                card = listOf(
                    VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${index + 1} / ${steps.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
                ), extraMinimumPx = headerWidth
            )
        }
    }
    val compatible = remember(steps, scenes) { GraphSceneBuilder.buildDijkstraScenes(steps) == scenes }
    val originalWidths = rememberStructuredMinimumWidths(frames)
    val measuredWidths = DetailsDensity.entries.mapNotNull { mode ->
        originalWidths[graphR2B5BStepsDensity(mode)]?.let { mode to it }
    }.toMap()
    val tableFrames = remember(steps, base) {
        steps.map { step ->
            GraphTableWidthFrame(
                VisualizerEssentialText("TENTATIVE DISTANCE & PREDECESSOR TABLE:",
                    base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))),
                step.distances.flatMap { (vertex, value) -> listOf(
                    VisualizerEssentialText("$vertex: ${value ?: "∞"}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("pred: ${step.predecessors[vertex] ?: "—"}", base.merge(TextStyle(fontSize = 10.sp)))
                ) }, step.distances.size
            )
        }
    }
    val tableWidthsByMode = rememberGraphTableMinimumWidths(tableFrames)
    val queueWidthsByMode = remember(steps, base, density, measurer, direction, resolver) {
        val bold = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
        val normal = base.merge(TextStyle(fontSize = 11.sp))
        fun minWidth(text: String, style: TextStyle): Int? {
            val value = measurer.measure(text, style).multiParagraph.intrinsics.minIntrinsicWidth
            return if (!value.isFinite() || value < 0f || value >= Int.MAX_VALUE.toFloat()) null else ceil(value.toDouble()).toInt()
        }
        val title = minWidth("MIN PRIORITY QUEUE:", bold)
        val empty = minWidth("Empty", normal)
        val outer = with(density) { 2L * 3.dp.roundToPx() }
        DetailsDensity.entries.associateWith { mode ->
            if (steps.isEmpty() || title == null || empty == null) return@associateWith null
            val chipPadding = with(density) { 2L * graphQueueTokenPadding(mode).roundToPx() }
            var widest = maxOf(title, empty).toLong()
            for (step in steps) for ((distance, vertex) in step.priorityQueue) {
                val value = minWidth("($distance, $vertex)", bold) ?: return@associateWith null
                widest = maxOf(widest, value.toLong() + chipPadding)
            }
            (widest + outer).takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()
        }
    }
    val minimumWidths = if (!compatible) emptyMap() else measuredWidths.mapNotNull { (mode, minimum) ->
        val queue = queueWidthsByMode[mode]
        val table = tableWidthsByMode[mode]
        if (queue != null && table != null) mode to maxOf(minimum, queue, table) else null
    }.toMap()
    val sceneFits = rememberGraphCandidateSceneFit(scenes, 36f)
    return VisualizerStructuredDetails(steps to scenes, steps.size, stepIndex, minimumWidths,
        reusableTrial = false, sceneFits = sceneFits, fallbackDensity = DetailsDensity.COMPACT, sceneIdentity = scenes, graphStepsFallback = true) { index, mode, trial ->
        DijkstraDetailsAndStepsContent(steps[index], index, steps.size,
            GraphTransitionFrame(index, if (trial) 0 else epoch), 1f, animateChanges = !trial, cardDensity = mode)
    }
}

@Composable
internal fun DijkstraDetailsAndStepsContent(
    step: DijkstraTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    frame: GraphTransitionFrame,
    scale: Float,
    animateChanges: Boolean = true,
    cardDensity: DetailsDensity = DetailsDensity.COMPACT
) {
    GraphR2B5BDetailsColumn((when (cardDensity) {
        DetailsDensity.NORMAL -> 4.dp
        DetailsDensity.COMPACT -> 3.dp
        DetailsDensity.VERY_COMPACT -> 2.dp
    }) * scale) {
        DijkstraHeaderContent(
            badgeText = step.badgeText,
            badgeColor = when (step.event) {
                DijkstraStepEvent.DIJKSTRA_COMPLETE -> GreenAccent
                DijkstraStepEvent.RELAX_EDGE -> OrangeAccent
                else -> BlueAccent
            }
        )

        GraphR2B5BStepsCard(
            label = "Steps",
            explanation = step.explanation,
            stepIndex = stepIndex,
            totalSteps = totalSteps,
            isCompleted = stepIndex == totalSteps - 1,
            compact = true,
            cardDensity = cardDensity
        )

        // Distance & Predecessor Table
        Column(
            modifier = Modifier.fillMaxWidth().testTag("dijkstra-distance-table"),
            verticalArrangement = Arrangement.spacedBy(1.dp * scale)
        ) {
                Text("TENTATIVE DISTANCE & PREDECESSOR TABLE:", color = BlueAccent, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    step.distances.forEach { (v, dVal) ->
                        val pVal = step.predecessors[v] ?: "—"
                        Surface(
                            color = if (v == step.currentVertex) Color(0xFF2A1C12) else Color(0xFF181824),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (v == step.currentVertex) OrangeAccent else CardBorderColor),
                            modifier = Modifier.weight(1f).padding(horizontal = graphTableOuterPadding(cardDensity) * scale)
                                .testTag("dijkstra-cell-$v").let {
                                if (animateChanges) it.graphChangeHighlight(dVal to pVal, frame) else it
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = graphTableInnerPadding(cardDensity) * scale, vertical = 1.dp * scale),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("$v: ${dVal ?: "∞"}", color = GreenAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                                Text("pred: $pVal", color = BlueAccent, fontSize = 10.sp, lineHeight = 13.sp)
                            }
                        }
                    }
                }
        }

        val queueItems = step.priorityQueue.map { "(${it.first}, ${it.second})" }
        val queueModifier = if (animateChanges) Modifier.fillMaxWidth().graphChangeHighlight(queueItems, frame) else Modifier.fillMaxWidth()
        Box(queueModifier) {
            DijkstraPriorityQueueCard(items = queueItems, frame = frame, animateChanges = animateChanges, cardDensity = cardDensity)
        }
    }
}

@Composable
private fun DijkstraHeaderContent(
    badgeText: String,
    badgeColor: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("CURRENT STEP", color = TextSecondary, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
            Text(
                "Non-negative weights; indexed-heap model: O((V+E) log V)",
                color = GreenAccent, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }
        Text(badgeText, color = badgeColor, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DijkstraPriorityQueueCard(items: List<String>, frame: GraphTransitionFrame, animateChanges: Boolean = true,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL) {
    val motion = if (animateChanges) rememberGraphSequenceMotion(items, frame) else emptySet<Int>() to 1f
    val itemGap = when (cardDensity) {
        DetailsDensity.NORMAL -> 4.dp
        DetailsDensity.COMPACT -> 3.dp
        DetailsDensity.VERY_COMPACT -> 2.dp
    }
    Surface(
        color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CardBorderColor), modifier = Modifier.fillMaxWidth().testTag("dijkstra-priority-queue")
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(itemGap),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("MIN PRIORITY QUEUE:", color = OrangeAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
            if (items.isEmpty()) {
                Text("Empty", color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
            } else {
                items.forEachIndexed { index, item ->
                    Surface(
                        color = Color(0xFF122838), shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, OrangeAccent),
                        modifier = if (animateChanges) Modifier.graphInsertedItem(index, motion) else Modifier
                    ) {
                        Text(item, color = OrangeAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = graphQueueTokenPadding(cardDensity), vertical = 1.dp))
                    }
                }
            }
        }
    }
}
