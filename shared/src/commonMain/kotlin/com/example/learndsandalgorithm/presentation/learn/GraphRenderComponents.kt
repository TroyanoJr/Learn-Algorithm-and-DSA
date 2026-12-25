package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val GraphCardBorderColor = Color(0xFF262634)
internal val GraphOrangeAccent = Color(0xFFFA6E13)
internal val GraphBlueAccent = Color(0xFF38BDF8)
internal val GraphGreenAccent = Color(0xFF10B981)
internal val GraphRedAccent = Color(0xFFEF4444)
internal val GraphTextPrimary = Color(0xFFFFFFFF)

/** Local token padding for the Dijkstra and topological auxiliary queues. */
internal fun graphQueueTokenPadding(mode: DetailsDensity): Dp = when (mode) {
    DetailsDensity.NORMAL -> 4.dp
    DetailsDensity.COMPACT -> 3.dp
    DetailsDensity.VERY_COMPACT -> 2.dp
}

/** Horizontal table-cell insets for the Dijkstra and topological detail panels. */
internal fun graphTableOuterPadding(mode: DetailsDensity): Dp = when (mode) {
    DetailsDensity.NORMAL, DetailsDensity.COMPACT -> 1.dp
    DetailsDensity.VERY_COMPACT -> 0.5.dp
}

internal fun graphTableInnerPadding(mode: DetailsDensity): Dp = when (mode) {
    DetailsDensity.NORMAL -> 2.dp
    DetailsDensity.COMPACT, DetailsDensity.VERY_COMPACT -> 1.dp
}
internal val GraphTextSecondary = Color(0xFF9CA3AF)

internal data class GraphTransitionFrame(val stepIndex: Int, val epoch: Int)

internal fun graphIsAdjacentTransition(previous: GraphTransitionFrame, current: GraphTransitionFrame): Boolean =
    previous.epoch == current.epoch && kotlin.math.abs(previous.stepIndex - current.stepIndex) == 1

/** Emphasize a real adjacent step change; reset and reopening start without an effect. */
@Composable
internal fun Modifier.graphChangeHighlight(value: Any?, frame: GraphTransitionFrame): Modifier {
    val highlight = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(value) }
    var previousFrame by remember { mutableStateOf(frame) }
    LaunchedEffect(value, frame) {
        val animate = previous != value && graphIsAdjacentTransition(previousFrame, frame)
        previous = value
        previousFrame = frame
        if (animate) {
            highlight.snapTo(1f)
            highlight.animateTo(0f, animationSpec = tween(500))
        } else {
            highlight.snapTo(0f)
        }
    }
    return drawWithContent {
        drawContent()
        if (highlight.value > 0f) {
            drawRoundRect(color = GraphOrangeAccent.copy(alpha = highlight.value), style = Stroke(width = 2.dp.toPx()))
        }
    }
}

/** Match occurrences rather than values alone, so duplicate entries remain distinct. */
internal fun graphInsertedIndices(previous: List<String>, current: List<String>): Set<Int> {
    val remaining = previous.groupingBy { it }.eachCount().toMutableMap()
    return current.indices.filterTo(mutableSetOf()) { index ->
        val item = current[index]
        val count = remaining[item] ?: 0
        if (count == 0) true else {
            remaining[item] = count - 1
            false
        }
    }
}

/** New destination entries brighten in place; prior snapshots are never overlaid. */
@Composable
internal fun rememberGraphSequenceMotion(items: List<String>, frame: GraphTransitionFrame): Pair<Set<Int>, Float> {
    val progress = remember { Animatable(1f) }
    var previous by remember { mutableStateOf(items.toList()) }
    var previousFrame by remember { mutableStateOf(frame) }
    var inserted by remember { mutableStateOf(emptySet<Int>()) }
    LaunchedEffect(items, frame) {
        val animate = previous != items && graphIsAdjacentTransition(previousFrame, frame)
        val additions = if (animate) graphInsertedIndices(previous, items) else emptySet()
        previous = items.toList()
        previousFrame = frame
        if (animate) {
            progress.snapTo(0f)
            inserted = additions
            progress.animateTo(1f, tween(350))
        } else {
            progress.snapTo(1f)
        }
        inserted = emptySet()
    }
    return inserted to progress.value
}

@Composable
internal fun Modifier.graphInsertedItem(index: Int, motion: Pair<Set<Int>, Float>): Modifier =
    graphicsLayer {
        if (index in motion.first) alpha = 0.7f + 0.3f * motion.second
    }

@Composable
internal fun GraphVertexCircle(
    label: String,
    isActive: Boolean = false,
    isVisited: Boolean = false,
    isQueued: Boolean = false,
    isCycle: Boolean = false,
    badgeText: String? = null,
    vertexSize: Dp = 38.dp
) {
    val bgColor = when {
        isCycle -> Color(0xFF381212)
        isActive -> Color(0xFF2A1C12)
        isVisited -> Color(0xFF123820)
        isQueued -> Color(0xFF122838)
        else -> Color(0xFF13233A)
    }

    val borderColor = when {
        isCycle -> GraphRedAccent
        isActive -> GraphOrangeAccent
        isVisited -> GraphGreenAccent
        isQueued -> GraphBlueAccent
        else -> GraphCardBorderColor
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        if (badgeText != null) {
            Text(
                text = badgeText,
                color = if (isCycle) GraphRedAccent else if (isActive) GraphOrangeAccent else GraphBlueAccent,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Surface(
            color = bgColor,
            shape = CircleShape,
            border = BorderStroke(1.5.dp, borderColor),
            modifier = Modifier.size(vertexSize)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = label,
                    color = if (isCycle) GraphRedAccent else if (isActive) GraphOrangeAccent else GraphTextPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GraphQueueRow(
    title: String = "QUEUE (FRONT → REAR):",
    items: List<String>,
    frame: GraphTransitionFrame,
    accentColor: Color = GraphBlueAccent,
    animateChanges: Boolean = true,
    compactInsets: Boolean = false
) {
    val motion = if (animateChanges) rememberGraphSequenceMotion(items, frame) else emptySet<Int>() to 1f
    val surfaceModifier = if (animateChanges) Modifier.fillMaxWidth().graphChangeHighlight(items, frame) else Modifier.fillMaxWidth()
    Surface(
        color = Color(0xFF13131C),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, GraphCardBorderColor),
        modifier = surfaceModifier
    ) {
        Column(
            modifier = Modifier.padding(if (compactInsets) 3.dp else 4.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(title, color = accentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            if (items.isEmpty()) {
                Text("Empty", color = GraphTextSecondary, fontSize = 11.sp)
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items.forEachIndexed { index, item ->
                        Surface(
                            color = Color(0xFF122838),
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, accentColor),
                            modifier = if (animateChanges) Modifier.graphInsertedItem(index, motion) else Modifier
                        ) {
                            Text(
                                text = item,
                                color = accentColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = if (compactInsets) 5.dp else 6.dp, vertical = if (compactInsets) 1.dp else 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
