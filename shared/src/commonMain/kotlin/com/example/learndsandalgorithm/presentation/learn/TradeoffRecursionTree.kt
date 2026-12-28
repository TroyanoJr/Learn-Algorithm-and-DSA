package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TreePanelBackground = Color(0xFF171D27)
private val TreeCanvasBackground = Color(0xFF10141B)
private val TreePrimary = Color(0xFFF3F6FA)
private val TreeSecondary = Color(0xFFB8C3D1)
private val TreeMuted = Color(0xFF8290A0)
private val TreeGreen = Color(0xFF4ADE80)
private val TreeBlue = Color(0xFF60A5FA)
private val TreeOrange = Color(0xFFFBBF24)
private val TreeRed = Color(0xFFF87171)

@Composable
internal fun TradeoffRecursionTree(
    frame: DivideConquerTradeoffsSceneFrame,
    phase: TradeoffPlaybackPhase,
    selection: TradeoffTreeSelection,
    onSelectionChanged: (TradeoffTreeSelection) -> Unit,
    modifier: Modifier = Modifier
) {
    val model = remember(frame, phase, selection) {
        tradeoffTreePresentationModel(
            frame = frame,
            selection = selection,
            revealDepth = phase.revealDepth,
            forceCompleted = phase.kind == TradeoffPlaybackPhaseKind.COMPLETE
        )
    }
    var inspectAll by remember { mutableStateOf(false) }
    val accent = if (selection == TradeoffTreeSelection.BALANCED) TreeGreen else TreeRed

    BoxWithConstraints(modifier.fillMaxSize()) {
        Column(
            Modifier.width(TradeoffRecursionTreeLayout.widthFor(maxWidth.value).dp)
                .fillMaxHeight()
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                val selectedLabel = if (selection == TradeoffTreeSelection.BALANCED) "Balanced Tree" else "Unbalanced Tree"
                Text("$selectedLabel ▾", color = accent,
                    modifier = Modifier.clickable { menuOpen = true }.padding(6.dp))
                AppOverlayMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    listOf(TradeoffTreeSelection.BALANCED to "Balanced Tree", TradeoffTreeSelection.UNBALANCED to "Unbalanced Tree").forEach { (option, label) ->
                        AppOverlayMenuItem(isSelected = option == selection, text = { Text(label) }, onClick = {
                            menuOpen = false
                            onSelectionChanged(option)
                        })
                    }
                }
            }
            CompactComplexityAnnotations(
                model = model,
                accent = accent,
                phase = phase,
                inspectAll = inspectAll,
                onToggleInspector = { inspectAll = !inspectAll }
            )
            if (inspectAll) {
                TreeInspector(model, Modifier.weight(1f).fillMaxWidth())
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val layout = remember(model, maxWidth, maxHeight) {
                        TradeoffRecursionTreeLayout.calculateDiagram(model, maxWidth.value, maxHeight.value)
                    }
                    key(selection) {
                        PartitionDiagram(model, layout, Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactComplexityAnnotations(
    model: TradeoffTreePresentationModel,
    accent: Color,
    phase: TradeoffPlaybackPhase,
    inspectAll: Boolean,
    onToggleInspector: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp)).background(TreePanelBackground)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (phase.kind == TradeoffPlaybackPhaseKind.COMPLETE) model.annotations.depth
                else "DEPTH ${phase.revealDepth} / ${model.nodes.maxOfOrNull { it.depth } ?: 0}",
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (inspectAll) "Diagram" else "Inspect ${model.nodes.size}",
                color = TreeBlue,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onToggleInspector).padding(start = 6.dp, top = 2.dp, bottom = 2.dp)
            )
        }
        Text(
            when {
                phase.kind == TradeoffPlaybackPhaseKind.COMPLETE -> model.annotations.work
                model.selection == TradeoffTreeSelection.UNBALANCED -> "N−1 CHAIN · N=1 BASE · WORK/LEVEL O(N)"
                else -> "NEAR-EQUAL SPLITS · WORK/LEVEL O(N)"
            },
            color = accent,
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun PartitionDiagram(model: TradeoffTreePresentationModel, layout: TradeoffPartitionDiagramLayout, modifier: Modifier = Modifier) {
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val nodeById = remember(model.nodes) { model.nodes.associateBy { it.id } }
    val textMeasurer = rememberTextMeasurer()
    val edgeByKey = remember(model.edges) { model.edges.associateBy { it.connectionKey } }
    val animatedConnectionProgress = layout.connectors.associate { connector ->
        val edge = edgeByKey.getValue(connector.connectionKey)
        val progress by animateFloatAsState(
            targetValue = if (edge.visible) 1f else 0f,
            animationSpec = tween(
                durationMillis = divideConquerMotionMillis(TRADEOFF_NODE_TRANSITION_MILLIS, speed),
                delayMillis = divideConquerMotionMillis(if (edge.visible) tradeoffConnectionRevealDelayMillis(model, edge) else 0, speed)
            ),
            label = "${edge.connectionKey}:drawing"
        )
        connector.connectionKey to progress
    }
    val animatedBars = layout.barBounds.values.map { bar ->
        val node = nodeById.getValue(bar.nodeId)
        key(model.selection, node.id) {
            val revealDelay = tradeoffNodeRevealDelayMillis(model, node)
            val alpha by animateFloatAsState(if (node.visible) 1f else 0.45f,
                tween(divideConquerMotionMillis(TRADEOFF_NODE_TRANSITION_MILLIS, speed),
                    delayMillis = divideConquerMotionMillis(if (node.visible) revealDelay else 0, speed)), label = "${node.id}:reveal-alpha")
            val scale by animateFloatAsState(if (node.visible) 1f else 0.92f,
                tween(divideConquerMotionMillis(TRADEOFF_NODE_TRANSITION_MILLIS, speed),
                    delayMillis = divideConquerMotionMillis(if (node.visible) revealDelay else 0, speed)), label = "${node.id}:reveal-scale")
            val target = when (node.status) {
                TradeoffNodeStatus.PENDING -> TreeBlue
                TradeoffNodeStatus.ACTIVE -> TreeOrange
                TradeoffNodeStatus.COMPLETED -> TreeGreen
            }
            val accent by animateColorAsState(target, tween(divideConquerMotionMillis(320, speed)), label = "${node.id}:bar-state")
            val label = when {
                model.selection == TradeoffTreeSelection.UNBALANCED && bar.bounds.width >= 32f && bar.bounds.height >= 22f -> "${node.size}\n${node.rangeLabel}"
                model.selection == TradeoffTreeSelection.BALANCED && bar.bounds.width >= 34f -> node.rangeLabel
                else -> node.size.toString()
            }
            AnimatedTradeoffBar(bar, alpha, scale, accent, label, node.size == 1)
        }
    }
    Box(
        modifier.size(layout.width.dp, layout.height.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(TreeCanvasBackground)
    ) {
        Canvas(Modifier.fillMaxSize()) {
            layout.connectors.forEach { connector ->
                val edge = edgeByKey.getValue(connector.connectionKey)
                val progress = animatedConnectionProgress.getValue(connector.connectionKey)
                val color = when (edge.visualState) {
                    ConnectionVisualState.HIGHLIGHTED -> TreeOrange
                    ConnectionVisualState.PATH -> TreeGreen
                    ConnectionVisualState.RELAXING -> TreeBlue
                    ConnectionVisualState.DEFAULT -> TreeMuted
                }
                val start = Offset(connector.line.start.x.dp.toPx(), connector.line.start.y.dp.toPx())
                val end = Offset(connector.line.end.x.dp.toPx(), connector.line.end.y.dp.toPx())
                drawLine(color = TreeMuted.copy(alpha = 0.48f), start = start, end = end, strokeWidth = 1.5.dp.toPx())
                if (progress > 0f) drawLine(
                    color = color.copy(alpha = color.alpha * progress),
                    start = start,
                    end = Offset(
                        start.x + (end.x - start.x) * progress,
                        start.y + (end.y - start.y) * progress
                    ),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            animatedBars.forEach { item ->
                val bounds = item.bar.bounds
                val center = Offset(bounds.center.x.dp.toPx(), bounds.center.y.dp.toPx())
                val inset = 1.dp.toPx()
                val left = bounds.left.dp.toPx() + inset
                val top = bounds.top.dp.toPx()
                val barWidth = (bounds.width.dp.toPx() - 2 * inset).coerceAtLeast(0f)
                val barHeight = bounds.height.dp.toPx()
                val corner = CornerRadius(4.dp.toPx())
                val fill = if (item.leaf) TreeGreen else item.accent
                scale(item.scale, item.scale, center) {
                    drawRoundRect(fill.copy(alpha = (if (item.leaf) 0.28f else 0.18f) * item.alpha), Offset(left, top), Size(barWidth, barHeight), corner)
                    drawRoundRect(item.accent.copy(alpha = item.alpha), Offset(left, top), Size(barWidth, barHeight), corner,
                        style = Stroke(width = (if (item.leaf) 1.5.dp else 1.dp).toPx()))
                    if (barWidth > 0f && barHeight > 0f) {
                        val multiline = item.label.contains('\n')
                        val text = textMeasurer.measure(item.label,
                            TextStyle(color = TreePrimary.copy(alpha = item.alpha), fontSize = if (multiline || item.label.contains('[')) 9.sp else 10.sp,
                                lineHeight = if (multiline) 10.sp else 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                            constraints = Constraints(maxWidth = barWidth.toInt().coerceAtLeast(1), maxHeight = barHeight.toInt().coerceAtLeast(1)))
                        drawText(text, topLeft = Offset(left + (barWidth - text.size.width) / 2f, top + (barHeight - text.size.height) / 2f))
                    }
                }
            }
        }
    }
}

private data class AnimatedTradeoffBar(val bar: TradeoffPartitionBarLayout, val alpha: Float, val scale: Float,
    val accent: Color, val label: String, val leaf: Boolean)

@Composable
private fun TreeInspector(model: TradeoffTreePresentationModel, modifier: Modifier) {
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("COMPLETE RECURSION TREE · ${model.nodes.size} CALLS", color = TreePrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        model.nodes.sortedWith(compareBy(TradeoffRecursionNode::depth, TradeoffRecursionNode::low)).forEach { node ->
            TreeNodeCard(node, Modifier.fillMaxWidth())
        }
        Text("ALL ${model.edges.size} CONNECTIONS", color = TreePrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        model.edges.forEach { edge ->
            val state = when {
                !edge.visible || edge.visualState == ConnectionVisualState.DEFAULT -> "pending / unrevealed"
                edge.visualState == ConnectionVisualState.HIGHLIGHTED -> "active"
                edge.visualState == ConnectionVisualState.PATH -> "completed"
                else -> "transitioning"
            }
            Text(
                "${edge.connectionKey}: ${edge.parentId} → ${edge.childId} · $state",
                color = if (edge.visible) TreeSecondary else TreeMuted,
                fontSize = 11.sp,
                lineHeight = 14.sp
            )
        }
    }
}

@Composable
private fun TreeNodeCard(node: TradeoffRecursionNode, modifier: Modifier) {
    val accent = when (node.status) {
        TradeoffNodeStatus.PENDING -> if (node.visible) TreeBlue else TreeMuted
        TradeoffNodeStatus.ACTIVE -> TreeOrange
        TradeoffNodeStatus.COMPLETED -> TreeGreen
    }
    Column(
        modifier.clip(RoundedCornerShape(7.dp)).background(accent.copy(alpha = 0.14f))
            .border(1.dp, accent, RoundedCornerShape(7.dp)).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text("N=${node.size} · ${node.rangeLabel}", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(
            "Depth ${node.depth} · ${node.branch?.let { "Branch $it" } ?: "ROOT"}" +
                (node.parentId?.let { " · Parent $it" } ?: "") +
                " · ${node.status.name.lowercase()} · ID ${node.id}",
            color = TreeSecondary,
            fontSize = 11.sp,
            lineHeight = 14.sp
        )
    }
}
