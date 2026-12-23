package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

private fun topologicalQueueCardWidths(
    queue: List<String>, order: List<String>, base: TextStyle, density: Density, measurer: TextMeasurer,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL
): Pair<Int, Int>? {
    val bold = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
    val normal = base.merge(TextStyle(fontSize = 11.sp))
    fun width(text: String, style: TextStyle): Int? {
        val value = measurer.measure(text, style).multiParagraph.intrinsics.minIntrinsicWidth
        return if (!value.isFinite() || value < 0f || value >= Int.MAX_VALUE.toFloat()) null else ceil(value.toDouble()).toInt()
    }
    val outer = with(density) { 2L * 4.dp.roundToPx() }
    val chip = with(density) { 2L * graphQueueTokenPadding(cardDensity).roundToPx() }
    fun content(items: List<String>, empty: String): Int? = if (items.isEmpty()) width(empty, normal) else {
        val widths = items.map { item -> width(item, bold)?.toLong()?.plus(chip)?.takeIf { it <= Int.MAX_VALUE.toLong() }?.toInt() }
        if (widths.any { it == null }) null else widths.filterNotNull().maxOrNull()
    }
    val queueContent = content(queue, "Empty") ?: return null
    val orderContent = content(order, "No vertices scheduled yet") ?: return null
    val queueTitle = width("READY (IN=0):", bold) ?: return null
    val orderTitle = width("ORDER (DAG):", bold) ?: return null
    val q = maxOf(queueTitle, queueContent).toLong() + outer
    val o = maxOf(orderTitle, orderContent).toLong() + outer
    return if (q > Int.MAX_VALUE.toLong() || o > Int.MAX_VALUE.toLong()) null else q.toInt() to o.toInt()
}

@Composable
internal fun TopologicalSortVisualizationCard(
    title: String = "Topological Sorting"
) {
    val steps = remember { TopologicalSortTrace.stepsForTopoSort() }
    val scenes = remember(steps) { GraphSceneBuilder.buildTopologicalSortScenes(steps) }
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
        ArrayWindowButton(text = "Open topological sort visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val structured = topologicalStructuredDetails(steps, scenes, stepIndex, transitionEpoch)
        val statusSequence = remember(steps) { steps.map { item ->
            when (item.event) {
                TopoSortEvent.START -> "KAHN'S ALGORITHM · ZERO IN-DEGREE QUEUE"
                TopoSortEvent.DEQUEUE_ZERO_INDEGREE, TopoSortEvent.DECREASE_INDEGREE -> "DEQUEUED ZERO-INDEGREE VERTEX ${item.currentVertex}"
                TopoSortEvent.TOPO_COMPLETE -> "TOPOLOGICAL SORT COMPLETE"
            }
        } }
        val statusText = statusSequence[stepIndex]

        val statusColor = when (step.event) {
            TopoSortEvent.TOPO_COMPLETE -> GreenAccent
            TopoSortEvent.DEQUEUE_ZERO_INDEGREE -> OrangeAccent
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
                TopologicalSortDetailsAndStepsContent(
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
internal fun topologicalStructuredDetails(
    steps: List<TopologicalSortTraceStep>, scenes: List<VisualizationScene>, stepIndex: Int, epoch: Int
): VisualizerStructuredDetails {
    val base = LocalTextStyle.current
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val resolver = androidx.compose.ui.platform.LocalFontFamilyResolver.current
    val frames = remember(steps, base, density, measurer, direction, resolver) {
        steps.mapIndexed { index, step ->
            StructuredWidthFrame(
                header = listOf(
                    VisualizerEssentialText("CURRENT STEP", base.merge(TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("Kahn's Cost: O(V + E) Time", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.badgeText, base.merge(TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold)))
                ),
                card = listOf(
                    VisualizerEssentialText("Steps", base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText("STEP ${index + 1} / ${steps.size}", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))),
                    VisualizerEssentialText(step.explanation, base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp)))
                )
            )
        }
    }
    val compatible = remember(steps, scenes) { GraphSceneBuilder.buildTopologicalSortScenes(steps) == scenes }
    val measuredWidths = rememberStructuredMinimumWidths(frames)
    val tableFrames = remember(steps, base) {
        steps.map { step ->
            GraphTableWidthFrame(
                VisualizerEssentialText("CURRENT IN-DEGREES:", base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))),
                step.inDegrees.map { (vertex, value) ->
                    VisualizerEssentialText("$vertex: $value", base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)))
                }, step.inDegrees.size
            )
        }
    }
    val tableWidthsByMode = rememberGraphTableMinimumWidths(tableFrames)
    val queueWidthsByMode = remember(steps, base, density, measurer, direction, resolver) {
        val gap = with(density) { 4.dp.roundToPx() }
        DetailsDensity.entries.associateWith { mode ->
            val widths = steps.map { topologicalQueueCardWidths(it.queue, it.topoOrder, base, density, measurer, mode) }
            if (widths.isEmpty() || widths.any { it == null }) null else {
                val single = widths.filterNotNull().maxOf { maxOf(it.first, it.second) }
                val sideBySide = single.toLong() * 2L + gap
                sideBySide.takeIf { it <= Int.MAX_VALUE }?.let { single to it.toInt() }
            }
        }
    }
    val minimumWidths = if (!compatible) emptyMap() else measuredWidths.mapNotNull { (mode, minimum) ->
        val queue = queueWidthsByMode[mode]?.first
        val table = tableWidthsByMode[mode]
        if (queue != null && table != null) mode to maxOf(minimum, queue, table) else null
    }.toMap()
    val sceneFits = rememberGraphCandidateSceneFit(scenes, 36f)
    return VisualizerStructuredDetails(steps to scenes, steps.size, stepIndex, minimumWidths,
        reusableTrial = false, sceneFits = sceneFits, fallbackDensity = DetailsDensity.COMPACT, sceneIdentity = scenes) { index, mode, trial ->
        TopologicalSortDetailsAndStepsContent(steps[index], index, steps.size,
            GraphTransitionFrame(index, if (trial) 0 else epoch), 1f, cardDensity = mode, animateChanges = !trial,
            queueSideBySideMinimumPx = queueWidthsByMode[mode]?.second)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopologicalSortDetailsAndStepsContent(
    step: TopologicalSortTraceStep,
    stepIndex: Int,
    totalSteps: Int,
    frame: GraphTransitionFrame,
    scale: Float,
    cardDensity: DetailsDensity = DetailsDensity.COMPACT,
    animateChanges: Boolean = true,
    queueSideBySideMinimumPx: Int? = null
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy((when (cardDensity) {
            DetailsDensity.NORMAL -> 3.dp
            DetailsDensity.COMPACT -> 2.dp
            DetailsDensity.VERY_COMPACT -> 1.dp
        }) * scale)
    ) {
        TopologicalHeaderContent(
            badgeText = step.badgeText,
            badgeColor = when (step.event) {
                TopoSortEvent.TOPO_COMPLETE -> GreenAccent
                TopoSortEvent.DEQUEUE_ZERO_INDEGREE -> OrangeAccent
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

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val widthPx = with(LocalDensity.current) { maxWidth.roundToPx() }
            val stack = queueSideBySideMinimumPx != null && widthPx < queueSideBySideMinimumPx
            if (stack) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp * scale)) {
                    Box(Modifier.fillMaxWidth().let { if (animateChanges) it.graphChangeHighlight(step.queue, frame) else it }) {
                        TopologicalQueueCard(items = step.queue, frame = frame, animateChanges = animateChanges, cardDensity = cardDensity)
                    }
                    Box(Modifier.fillMaxWidth().let { if (animateChanges) it.graphChangeHighlight(step.topoOrder, frame) else it }) {
                        TopologicalOrderCard(order = step.topoOrder, frame = frame, animateChanges = animateChanges, cardDensity = cardDensity)
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp * scale), verticalAlignment = Alignment.Top) {
                    Box(Modifier.weight(1f).let { if (animateChanges) it.graphChangeHighlight(step.queue, frame) else it }) {
                        TopologicalQueueCard(items = step.queue, frame = frame, animateChanges = animateChanges, cardDensity = cardDensity)
                    }
                    Box(Modifier.weight(1f).let { if (animateChanges) it.graphChangeHighlight(step.topoOrder, frame) else it }) {
                        TopologicalOrderCard(order = step.topoOrder, frame = frame, animateChanges = animateChanges, cardDensity = cardDensity)
                    }
                }
            }
        }

        // In-Degrees Table
        Column(
            modifier = Modifier.fillMaxWidth().testTag("topological-indegree-table"),
            verticalArrangement = Arrangement.spacedBy(2.dp * scale)
        ) {
                Text("CURRENT IN-DEGREES:", color = OrangeAccent, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    step.inDegrees.forEach { (v, degVal) ->
                        val isZero = degVal == 0
                        Surface(
                            color = if (isZero) Color(0xFF123820) else Color(0xFF181824),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, if (isZero) GreenAccent else CardBorderColor),
                            modifier = Modifier.weight(1f).padding(horizontal = graphTableOuterPadding(cardDensity) * scale)
                                .testTag("topological-cell-$v").let {
                                if (animateChanges) it.graphChangeHighlight(degVal, frame) else it
                            }
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = graphTableInnerPadding(cardDensity) * scale, vertical = 1.dp * scale),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("$v: $degVal", color = if (isZero) GreenAccent else TextPrimary, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
        }

    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopologicalHeaderContent(
    badgeText: String,
    badgeColor: Color
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text("CURRENT STEP", color = TextSecondary, fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
            Text("Kahn's Cost: O(V + E) Time", color = GreenAccent, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold)
        }
        Text(badgeText, color = badgeColor, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopologicalQueueCard(items: List<String>, frame: GraphTransitionFrame, animateChanges: Boolean = true,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL) {
    val motion = if (animateChanges) rememberGraphSequenceMotion(items, frame) else emptySet<Int>() to 1f
    Surface(
        color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CardBorderColor), modifier = Modifier.fillMaxWidth().testTag("topological-ready-queue")
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(if (cardDensity == DetailsDensity.VERY_COMPACT) 2.dp else 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("READY (IN=0):", color = BlueAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
            if (items.isEmpty()) {
                Text("Empty", color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
            } else {
                items.forEachIndexed { index, item ->
                    Surface(
                        color = Color(0xFF122838), shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, BlueAccent),
                        modifier = if (animateChanges) Modifier.graphInsertedItem(index, motion) else Modifier
                    ) {
                        Text(item, color = BlueAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = graphQueueTokenPadding(cardDensity), vertical = 1.dp))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TopologicalOrderCard(order: List<String>, frame: GraphTransitionFrame, animateChanges: Boolean = true,
    cardDensity: DetailsDensity = DetailsDensity.NORMAL) {
    val motion = if (animateChanges) rememberGraphSequenceMotion(order, frame) else emptySet<Int>() to 1f
    Surface(
        color = Color(0xFF13131C), shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, CardBorderColor), modifier = Modifier.fillMaxWidth().testTag("topological-output-order")
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(if (cardDensity == DetailsDensity.VERY_COMPACT) 2.dp else 3.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text("ORDER (DAG):", color = GreenAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold)
            if (order.isEmpty()) {
                Text("No vertices scheduled yet", color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp)
            } else {
                order.forEachIndexed { index, vertex ->
                    Surface(
                        color = Color(0xFF123820), shape = RoundedCornerShape(4.dp),
                        border = BorderStroke(1.dp, GreenAccent),
                        modifier = if (animateChanges) Modifier.graphInsertedItem(index, motion) else Modifier
                    ) {
                        Text(vertex, color = GreenAccent, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = graphQueueTokenPadding(cardDensity), vertical = 1.dp))
                    }
                }
            }
        }
    }
}
