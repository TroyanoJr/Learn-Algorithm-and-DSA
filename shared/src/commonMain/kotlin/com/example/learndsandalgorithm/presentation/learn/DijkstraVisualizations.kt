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
    val frames = remember(steps, base, density, measurer) {
        val bold11 = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
        val bold10 = base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
        val normal11 = base.merge(TextStyle(fontSize = 11.sp))
        val normal10 = base.merge(TextStyle(fontSize = 10.sp))
        fun minWidth(text: String, style: TextStyle): Int? {
            val value = measurer.measure(text, style).multiParagraph.intrinsics.minIntrinsicWidth
            return if (!value.isFinite() || value < 0f || value >= Int.MAX_VALUE.toFloat()) null else ceil(value.toDouble()).toInt()
        }
        fun bounded(value: Long): Int? = value.takeIf { it >= 0L && it <= Int.MAX_VALUE.toLong() }?.toInt()
        val outer = with(density) { 2 * 4.dp.roundToPx() }
        val chipPadding = with(density) { 2 * 4.dp.roundToPx() }
        val cellPadding = with(density) { 2 * 1.dp.roundToPx() + 2 * 2.dp.roundToPx() }
        val headerGap = with(density) { 6.dp.roundToPx() }
        val heading = measurer.measure("CURRENT STEP", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold)), softWrap = false).size.width
        val complexity = minWidth("Non-negative weights; indexed-heap model: O((V+E) log V)", bold10)
            ?: return@remember emptyList<StructuredWidthFrame>()
        val headerWidth = bounded(heading.toLong() + headerGap + complexity) ?: return@remember emptyList<StructuredWidthFrame>()
        steps.mapIndexed { index, step ->
            if (step.distances.isEmpty()) return@remember emptyList<StructuredWidthFrame>()
            val cells = step.distances.flatMap { (vertex, value) ->
                listOf(minWidth("$vertex: ${value ?: "∞"}", bold11),
                    minWidth("pred: ${step.predecessors[vertex] ?: "—"}", normal10))
            }
            if (cells.any { it == null }) return@remember emptyList<StructuredWidthFrame>()
            val largestCell = cells.filterNotNull().maxOrNull() ?: return@remember emptyList<StructuredWidthFrame>()
            val tableTitle = minWidth("TENTATIVE DISTANCE & PREDECESSOR TABLE:", bold10) ?: return@remember emptyList<StructuredWidthFrame>()
            val tableWidth = bounded(maxOf(tableTitle.toLong() + outer,
                (largestCell.toLong() + cellPadding) * step.distances.size + outer)) ?: return@remember emptyList<StructuredWidthFrame>()
            val queueTitle = minWidth("MIN PRIORITY QUEUE:", bold11) ?: return@remember emptyList<StructuredWidthFrame>()
            val queueValues = if (step.priorityQueue.isEmpty()) listOf(minWidth("Empty", normal11)?.toLong()) else
                step.priorityQueue.map { minWidth("(${it.first}, ${it.second})", bold11)?.toLong()?.plus(chipPadding) }
            if (queueValues.any { it == null }) return@remember emptyList<StructuredWidthFrame>()
            val queueWidth = bounded(maxOf(queueTitle.toLong(), queueValues.filterNotNull().maxOrNull() ?: 0L) + outer)
                ?: return@remember emptyList<StructuredWidthFrame>()
            StructuredWidthFrame(
                header = listOf(
                    VisualizerEssentialText("CURRENT STEP", bold10),
                    VisualizerEssentialText("Non-negative weights; indexed-heap model: O((V+E) log V)", bold10),
                    VisualizerEssentialText(step.badgeText, base.merge(TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)))
                ),
                card = listOf(
                    VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${index + 1} / ${steps.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
                ), extraMinimumPx = maxOf(headerWidth, tableWidth, queueWidth)
            )
        }
    }
    val compatible = remember(steps, scenes) { GraphSceneBuilder.buildDijkstraScenes(steps) == scenes }
    val measuredWidths = rememberStructuredMinimumWidths(frames)
    val minimumWidths = if (compatible) measuredWidths else emptyMap()
    val sceneFits = rememberGraphCandidateSceneFit(scenes, 36f)
    return VisualizerStructuredDetails(steps to scenes, steps.size, stepIndex, minimumWidths,
        reusableTrial = false, sceneFits = sceneFits, fallbackDensity = DetailsDensity.COMPACT, sceneIdentity = scenes) { index, mode, trial ->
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
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp * scale)
    ) {
        DijkstraHeaderContent(
            badgeText = step.badgeText,
            badgeColor = when (step.event) {
                DijkstraStepEvent.DIJKSTRA_COMPLETE -> GreenAccent
                DijkstraStepEvent.RELAX_EDGE -> OrangeAccent
                else -> BlueAccent
            }
        )

        StepsCard(
            label = "Steps",
            explanation = step.explanation,
            stepIndex = stepIndex,
            totalSteps = totalSteps,
            isCompleted = stepIndex == totalSteps - 1,
            compact = true,
            cardDensity = cardDensity
        )

        // Distance & Predecessor Table
        Surface(
            color = Color(0xFF13131C),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, CardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 4.dp * scale, vertical = 3.dp * scale),
                verticalArrangement = Arrangement.spacedBy(2.dp * scale)
            ) {
                Text("TENTATIVE DISTANCE & PREDECESSOR TABLE:", color = BlueAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    step.distances.forEach { (v, dVal) ->
                        val pVal = step.predecessors[v] ?: "—"
                        val isCurrent = v == step.currentVertex
                        Surface(
                            color = if (v == step.currentVertex) Color(0xFF2A1C12) else Color(0xFF181824),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (v == step.currentVertex) OrangeAccent else CardBorderColor),
                            modifier = Modifier.weight(1f).padding(horizontal = 1.dp * scale).let {
                                if (animateChanges) it.graphChangeHighlight(dVal to pVal, frame) else it
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 2.dp * scale, vertical = 1.dp * scale),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("$v: ${dVal ?: "∞"}", color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                Text("pred: $pVal", color = BlueAccent, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }

        val queueItems = step.priorityQueue.map { "(${it.first}, ${it.second})" }
        val queueModifier = if (animateChanges) Modifier.fillMaxWidth().graphChangeHighlight(queueItems, frame) else Modifier.fillMaxWidth()
        Box(queueModifier) {
            DijkstraPriorityQueueCard(items = queueItems, frame = frame, animateChanges = animateChanges)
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
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("CURRENT STEP", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(
                "Non-negative weights; indexed-heap model: O((V+E) log V)",
                color = GreenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
        }
        Text(badgeText, color = badgeColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DijkstraPriorityQueueCard(items: List<String>, frame: GraphTransitionFrame, animateChanges: Boolean = true) {
    val motion = if (animateChanges) rememberGraphSequenceMotion(items, frame) else emptySet<Int>() to 1f
    Surface(
        color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CardBorderColor), modifier = Modifier.fillMaxWidth()
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("MIN PRIORITY QUEUE:", color = OrangeAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            if (items.isEmpty()) {
                Text("Empty", color = TextSecondary, fontSize = 11.sp)
            } else {
                items.forEachIndexed { index, item ->
                    Surface(
                        color = Color(0xFF122838), shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, OrangeAccent),
                        modifier = if (animateChanges) Modifier.graphInsertedItem(index, motion) else Modifier
                    ) {
                        Text(item, color = OrangeAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp))
                    }
                }
            }
        }
    }
}
