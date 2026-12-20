package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.learndsandalgorithm.core.platform.LandscapeOrientationEffect

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF181820)
private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
private fun ArrayStepsAndOperation(frame: ArraySceneFrame, sequence: List<ArraySceneFrame>) {
    val base = LocalTextStyle.current
    val headingStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val labelStyle = base.merge(TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold))
    val footerStyle = base.merge(TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold))
    val operationHeadingStyle = base.merge(TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    val explanationStyle = base.merge(TextStyle(fontSize = 13.sp, lineHeight = 18.sp))
    fun texts(item: ArraySceneFrame) = listOf(
        VisualizerEssentialText("Steps · ${item.snapshotIndex + 1} / ${item.snapshotCount}", headingStyle),
        VisualizerEssentialText(item.detailsLabel, labelStyle)
    ) + listOfNotNull(item.footer?.let { VisualizerEssentialText(it, footerStyle) }) + listOf(
        VisualizerEssentialText("CURRENT OPERATION", operationHeadingStyle),
        VisualizerEssentialText(item.explanation, explanationStyle)
    )
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val allTexts = remember(sequence, headingStyle, labelStyle, footerStyle, operationHeadingStyle, explanationStyle) { sequence.map(::texts) }
    val current = texts(frame)
    val padding = with(density) { 2 * 8.dp.roundToPx() }
    ReportVisualizerDetails(VisualizerDetailsRequirements(current, padding, padding,
        visualizerVerifiedDetailsSequence(allTexts, current, frame.snapshotIndex, frame.snapshotCount)))
    Surface(color = Color(0xFF161622), shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(8.dp)) {
        val width = with(density) { maxWidth.roundToPx().coerceAtLeast(1) }
        val height = with(density) { maxHeight.roundToPx().coerceAtLeast(0) }
        fun measured(items: List<VisualizerEssentialText>) = measureVisualizerEssentialText(width, items) { text, style, available ->
            measurer.measure(text, style, constraints = Constraints(maxWidth = available)).size.height
        } ?: Int.MAX_VALUE
        val fixed = measured(listOf(current.first(), current[current.lastIndex - 1]))
        val first = measured(current.subList(1, current.lastIndex - 1))
        val second = measured(listOf(current.last()))
        val weights = visualizerEssentialSplitWeights((height.toLong() - fixed).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), first, second)
        Column(Modifier.fillMaxSize()) {
            Text("Steps · ${frame.snapshotIndex + 1} / ${frame.snapshotCount}", color = if (frame.isCompleted) GreenAccent else OrangeAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            androidx.compose.runtime.key(frame.snapshotIndex, frame.detailsLabel) {
                Column(Modifier.fillMaxWidth().weight(weights.first).verticalScroll(rememberScrollState())) {
                    Text(frame.detailsLabel, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    frame.footer?.let { Text(it, color = GreenAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                }
            }
            Text("CURRENT OPERATION", color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            androidx.compose.runtime.key(frame.snapshotIndex, frame.detailsLabel) {
                Column(Modifier.fillMaxWidth().weight(weights.second).verticalScroll(rememberScrollState())) {
                    Text(frame.explanation, color = TextPrimary, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
        }
    }
}

@Composable
internal fun ArrayVisualizationCard() {
    val arrayItems = listOf(
        "10", "20", "30", "40", "50", "60", "70", "80", "90", "100"
    )
    val scene = remember {
        ArraySceneBuilder.buildStaticArray(
            values = arrayItems,
            highlightedIndices = setOf(2),
            explanation = "Each index labels the value in its cell. Index 2 contains 30, so numbers[2] returns 30 directly in O(1) time."
        )
    }

    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "ARRAY INDEX EXAMPLE",
                color = OrangeAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp
            )
            Text(
                text = "Each index labels the value in its cell. Index 2 contains 30, so numbers[2] returns 30 directly in O(1) time.",
                color = TextPrimary,
                fontSize = 13.sp,
                lineHeight = 18.sp
            )
            ArraySceneRenderer(
                frame = scene,
                sequence = listOf(scene),
                modifier = Modifier.fillMaxWidth(),
                naturalHeight = true,
                viewportKey = "arrays_fundamentals"
            )
        }
    }
}

@Composable
internal fun ArrayElementRow(
    values: List<String?>,
    highlightedIndices: Set<Int> = emptySet(),
    cellHeight: Dp = 36.dp,
    startIndex: Int = 0,
    spacing: Dp = 14.dp
) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val cellWidth = (maxWidth - spacing * (values.size - 1).toFloat()) / values.size.toFloat()
        val valueFontSize = 15.sp
        val indexFontSize = 11.sp
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.CenterVertically
        ) {
            values.forEachIndexed { offset, value ->
                val index = startIndex + offset
                val isHighlighted = index in highlightedIndices
                val isEmpty = value.isNullOrBlank()
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(cellHeight)
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                when {
                                    isHighlighted -> Color(0xFF2A1C12)
                                    isEmpty -> Color(0xFF101015)
                                    else -> Color(0xFF13131C)
                                }
                            )
                            .border(
                                width = if (isHighlighted) 2.dp else 1.dp,
                                color = if (isHighlighted) OrangeAccent else CardBorderColor,
                                shape = RoundedCornerShape(8.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            value?.takeUnless { it.isBlank() } ?: "·",
                            color = when {
                                isHighlighted -> OrangeAccent
                                isEmpty -> TextSecondary
                                else -> TextPrimary
                            },
                            fontSize = valueFontSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        index.toString(),
                        color = if (isHighlighted) OrangeAccent else TextSecondary,
                        fontSize = indexFontSize,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
internal fun ArrayStorageRow(
    label: String,
    slots: List<String?>,
    highlightedIndices: Set<Int> = emptySet(),
    cellHeight: Dp = 36.dp
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "$label · capacity ${slots.size} · size ${slots.count { it != null }}",
            color = TextSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        val chunkSize = when {
            slots.size <= 8 -> 8
            slots.size <= 16 -> 8
            else -> 10
        }

        slots.chunked(chunkSize).forEachIndexed { rowIndex, rowSlots ->
            val startIdx = rowIndex * chunkSize
            if (rowIndex > 0) {
                Text(
                    text = "Continue at index $startIdx ↓",
                    color = BlueAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            ArrayElementRow(
                values = rowSlots,
                highlightedIndices = highlightedIndices,
                startIndex = startIdx,
                cellHeight = cellHeight,
                spacing = 4.dp
            )
        }
    }
}

@Composable
internal fun ArrayResizeVisualizationCard() {
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by remember { mutableStateOf(autoExpand) }

    val steps = remember { ArrayTrace.resizeSteps() }
    val frames = remember(steps) { ArraySceneBuilder.buildResizeFrames(steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0)
    val viewportState = rememberVisualizerCanvasState(key = "array_resize", verticalAlignment = VisualizerCanvasVerticalAlignment.TOP)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val frame = frames[stepIndex.coerceIn(0, frames.lastIndex)]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open resize visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        ArrayResizeExpandedDialog(
            frame = frame,
            sequence = frames,
            isPlaying = isPlaying,
            isCompleted = isCompleted,
            viewportState = viewportState,
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onPlayPause = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            }
        )
    }
}

@Composable
internal fun ArrayResizeExpandedDialog(
    frame: ArraySceneFrame,
    sequence: List<ArraySceneFrame>,
    isPlaying: Boolean,
    isCompleted: Boolean,
    viewportState: VisualizerCanvasState,
    onReset: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    VisualizerModal(
        title = "DYNAMIC ARRAY RESIZE",
        statusText = frame.statusText,
        statusSequence = remember(sequence) { sequence.map { it.statusText } },
        allocationScenarioKey = sequence,
        isCompleted = isCompleted,
        stepIndex = frame.snapshotIndex,
        stepCount = frame.snapshotCount,
        isPlaying = isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH,
        fitMaxScale = 1.0f,
        fitFillFraction = 0.85f,
        onReset = onReset,
        onPrevious = onPrevious,
        onTogglePlayback = onPlayPause,
        onNext = onNext,
        onClose = onClose,
        visualContent = {
            ArraySceneRenderer(frame, sequence, modifier = Modifier.fillMaxSize(), viewportKey = "array_resize", viewportState = viewportState)
        },
        detailsScrollable = false,
        detailsContent = { ArrayStepsAndOperation(frame, sequence) }
    )
}

@Composable
internal fun ArrayTraversalVisualizationCard() {
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by remember { mutableStateOf(autoExpand) }

    val steps = remember { ArrayTrace.traversalSteps() }
    val frames = remember(steps) { ArraySceneBuilder.buildTraversalFrames(steps) }
    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0)
    val viewportState = rememberVisualizerCanvasState(key = "array_traversal", verticalAlignment = VisualizerCanvasVerticalAlignment.TOP)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val frame = frames[stepIndex.coerceIn(0, frames.lastIndex)]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open traversal visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        ArrayTraversalExpandedDialog(
            frame = frame,
            sequence = frames,
            isPlaying = isPlaying,
            viewportState = viewportState,
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onPlayPause = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            }
        )
    }
}

@Composable
internal fun ArrayTraversalExpandedDialog(
    frame: ArraySceneFrame,
    sequence: List<ArraySceneFrame>,
    isPlaying: Boolean,
    viewportState: VisualizerCanvasState,
    onReset: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    VisualizerModal(
        title = "ARRAY TRAVERSAL",
        statusText = frame.statusText,
        statusSequence = remember(sequence) { sequence.map { it.statusText } },
        allocationScenarioKey = sequence,
        statusColor = when {
            frame.statusText == "READY" -> TextSecondary
            frame.isCompleted -> GreenAccent
            else -> BlueAccent
        },
        isCompleted = frame.isCompleted,
        stepIndex = frame.snapshotIndex,
        stepCount = frame.snapshotCount,
        isPlaying = isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH,
        fitMaxScale = 1.0f,
        fitFillFraction = 0.85f,
        onReset = onReset,
        onPrevious = onPrevious,
        onTogglePlayback = onPlayPause,
        onNext = onNext,
        onClose = onClose,
        visualContent = {
            ArraySceneRenderer(frame, sequence, modifier = Modifier.fillMaxSize(), viewportKey = "array_traversal", viewportState = viewportState)
        },
        detailsScrollable = false,
        detailsContent = { ArrayStepsAndOperation(frame, sequence) }
    )
}

internal val ArrayInsertDeleteModes = listOf("INSERT", "DELETE")

@Composable
internal fun ArrayInsertDeleteVisualizationCard() {
    var operationMode by remember { mutableStateOf("INSERT") }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by remember { mutableStateOf(autoExpand) }

    val steps = remember(operationMode) { ArrayTrace.insertDeleteSteps(operationMode) }
    val frames = remember(operationMode, steps) { ArraySceneBuilder.buildInsertDeleteFrames(steps, operationMode) }

    val playback = rememberVisualizerPlaybackState(stepCount = steps.size, initialStep = 0, key = operationMode)
    val viewportState = rememberVisualizerCanvasState(key = operationMode, verticalAlignment = VisualizerCanvasVerticalAlignment.TOP)
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val frame = frames[stepIndex.coerceIn(0, frames.lastIndex)]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open insert / delete visualizer") { isExpanded = true }
    }

    if (isExpanded) {
        ArrayInsertDeleteExpandedDialog(
            operationMode = operationMode,
            frame = frame,
            sequence = frames,
            isPlaying = isPlaying,
            isCompleted = isCompleted,
            viewportState = viewportState,
            onOperationModeChange = { newMode ->
                operationMode = newMode
                playback.reset()
            },
            onReset = { playback.reset(); viewportState.reset() },
            onPrevious = { playback.previous() },
            onPlayPause = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                viewportState.reset()
                isExpanded = false
            }
        )
    }
}

@Composable
internal fun ArrayInsertDeleteExpandedDialog(
    operationMode: String,
    frame: ArraySceneFrame,
    sequence: List<ArraySceneFrame>,
    isPlaying: Boolean,
    isCompleted: Boolean,
    viewportState: VisualizerCanvasState,
    onOperationModeChange: (String) -> Unit,
    onReset: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    VisualizerModal(
        title = "INSERT & DELETE",
        statusText = frame.statusText,
        statusSequence = remember(sequence) { sequence.map { it.statusText } },
        allocationScenarioKey = operationMode,
        statusColor = when {
            frame.statusText == "READY" -> TextSecondary
            frame.isCompleted -> GreenAccent
            else -> BlueAccent
        },
        isCompleted = isCompleted,
        stepIndex = frame.snapshotIndex,
        stepCount = frame.snapshotCount,
        isPlaying = isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH,
        fitMaxScale = 1.0f,
        fitFillFraction = 0.85f,
        onReset = onReset,
        onPrevious = onPrevious,
        onTogglePlayback = onPlayPause,
        onNext = onNext,
        onClose = onClose,
        topContent = {
            var menuExpanded by remember { mutableStateOf(false) }
            Box {
                Text(
                    text = operationMode.lowercase().replaceFirstChar { it.uppercase() } + " ▾",
                    color = OrangeAccent,
                    modifier = Modifier.clickable { menuExpanded = true }.padding(6.dp)
                )
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    ArrayInsertDeleteModes.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.lowercase().replaceFirstChar { it.uppercase() }) },
                            onClick = { onOperationModeChange(mode); menuExpanded = false }
                        )
                    }
                }
            }
        },
        visualContent = {
            ArraySceneRenderer(frame, sequence, modifier = Modifier.fillMaxSize(), viewportKey = operationMode, viewportState = viewportState)
        },
        detailsScrollable = false,
        detailsContent = { ArrayStepsAndOperation(frame, sequence) }
    )
}

@Composable
internal fun ArrayComplexityComparisonCard() {
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "ARRAY COMPLEXITY SUMMARY",
                color = OrangeAccent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp
            )

            val complexityRows = listOf(
                Triple("Access by Index", "O(1)", "Constant time via direct memory offset"),
                Triple("Sequential Traversal", "O(n)", "Linear time to inspect all n elements"),
                Triple("Middle Insertion", "O(n)", "Linear time due to element shifting right"),
                Triple("Middle Deletion", "O(n)", "Linear time due to element shifting left")
            )

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                complexityRows.forEach { (operation, complexity, note) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF13131C))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = operation,
                                color = TextPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = note,
                                color = TextSecondary,
                                fontSize = 11.sp
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (complexity == "O(1)") Color(0xFF092317) else Color(0xFF2A1C12))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = complexity,
                                color = if (complexity == "O(1)") GreenAccent else OrangeAccent,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}
