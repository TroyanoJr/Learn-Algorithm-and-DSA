package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil
import kotlin.math.sqrt

private val GridRegion = Color(0xFF13131C)
private val GridBorder = Color(0xFF262634)
private val GridOrange = Color(0xFFFA6E13)
private val GridBlue = Color(0xFF38BDF8)
private val GridGreen = Color(0xFF10B981)
private val GridRed = Color(0xFFEF4444)
private val GridSecondary = Color(0xFF9CA3AF)
private const val GridExplanation = "O(4⁽ᴿˣᶜ⁾) is a broad upper bound assuming 4 directions per step. Each cell is visited at most once per simple path, and actual exploration depends heavily on grid dimensions, walls, boundaries, and visited-cell restrictions."
private fun gridPathLabel(frame: GridSceneFrame): String = "Active Path: ${frame.path.map { "(${it.r},${it.c})" }}"
private fun gridCounterLabel(frame: GridSceneFrame): String = "${frame.pathCells} Steps · Path cells: ${frame.pathCells} · Moves: ${frame.moves}"
private fun gridOperationLabel(frame: GridSceneFrame): String = when {
    frame.rejection == GridRejection.OUT_OF_BOUNDS -> "REJECTED: OUT OF BOUNDS ${frame.rejectedCell?.let { "(${it.r},${it.c})" }}"
    frame.rejection == GridRejection.OBSTACLE -> "REJECTED: OBSTACLE ${frame.rejectedCell?.let { "(${it.r},${it.c})" }}"
    frame.rejection == GridRejection.REVISITED -> "REJECTED: REVISITED ${frame.rejectedCell?.let { "(${it.r},${it.c})" }}"
    frame.removedCell != null -> "BACKTRACK FROM (${frame.removedCell.r},${frame.removedCell.c})"
    frame.step.action == GridPathAction.TARGET_REACHED -> "TARGET REACHED"
    frame.step.action == GridPathAction.FINISHED && frame.path.lastOrNull() == frame.step.targetCell -> "COMPLETE: PATH FOUND"
    frame.step.action == GridPathAction.FINISHED -> "COMPLETE: NO PATH"
    else -> "PATH EXPLORATION"
}

@Composable
internal fun GridPathfindingSceneRenderer(presentation: GridPathPresentation, frame: GridSceneFrame, stepIndex: Int, resetGeneration: Int) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val measurer = rememberTextMeasurer(cacheSize = 128)
        val density = LocalDensity.current
        fun style(size: Int, bold: Boolean, lineHeight: Boolean = false) = TextStyle(fontSize = size.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, lineHeight = if (lineHeight) 13.sp else androidx.compose.ui.unit.TextUnit.Unspecified)
        fun extent(text: String, size: Int, bold: Boolean = true, wrap: Boolean = false, lineHeight: Boolean = false, panelWidth: Float = 250f): Pair<Float, Float> {
            val width = with(density) { panelWidth.dp.roundToPx() }.coerceAtLeast(1)
            val result = measurer.measure(AnnotatedString(text), style(size, bold, lineHeight), softWrap = wrap,
                constraints = if (wrap) Constraints(maxWidth = width) else Constraints())
            return with(density) { ceil(result.size.width.toDp().value) to ceil(result.size.height.toDp().value) }
        }
        fun maximum(texts: Iterable<String>, size: Int, bold: Boolean = true, wrap: Boolean = false, panelWidth: Float = 250f): Pair<Float, Float> {
            val all = texts.map { extent(it, size, bold, wrap, panelWidth = panelWidth) }
            return (all.maxOfOrNull { it.first } ?: 1f) to (all.maxOfOrNull { it.second } ?: 1f)
        }
        val layout = remember(presentation, maxWidth, maxHeight, density.density, density.fontScale, measurer) {
        val heading = extent("${presentation.rows}x${presentation.cols} MATRIX GRID MAP:", 10)
        val indexes = maximum((0 until maxOf(presentation.rows, presentation.cols)).map(Int::toString), 9)
        val symbols = 22f to 22f
        val explanationHeading = extent("COMPLEXITY & BOUNDS EXPLANATION:", 9)
        // Measure the full paragraphs at several viable widths and compare the real
        // two-dimensional fit. The final panel is at least as wide as its measurement.
        val choices = listOf(150f, 180f, 210f, 250f).map { candidateWidth ->
            val actualWidth = maxOf(candidateWidth, explanationHeading.first)
            val explanation = extent(GridExplanation, 9, false, true, true, actualWidth)
            val paths = maximum(presentation.frames.map(::gridPathLabel), 11, true, true, actualWidth)
            val counters = maximum(presentation.frames.map(::gridCounterLabel), 10, true, true, actualWidth)
            val operations = maximum(presentation.frames.map(::gridOperationLabel), 9, true, true, actualWidth)
            GridLayoutMetrics(heading.first, heading.second, indexes.first, indexes.second, symbols.first, symbols.second,
                explanationHeading.second, explanation.second, paths.second, counters.second, operations.second, actualWidth)
        }
        GridPathfindingSceneLayout.choose(presentation, maxWidth.value, maxHeight.value, choices)
        }
        val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
        val motion = rememberBacktrackingMotion(stepIndex, speed, resetGeneration) { lo, hi ->
            gridPathMotion(presentation.frames[lo], presentation.frames[hi]) != null
        }
        VisualizerCanvasViewport(modifier = Modifier.fillMaxSize(), mode = VisualizerCanvasMode.HYBRID,
            state = rememberVisualizerCanvasState(key = "backtracking-grid", initialScaleMode = VisualizerCanvasInitialScale.AUTO_FIT)) {
            Canvas(Modifier.size(layout.width.dp, layout.height.dp)) {
                val candidateEdge = backtrackingMotionEdge(stepIndex, motion.value, presentation.frames.size)
                    ?.takeIf { gridPathMotion(presentation.frames[it.lower], presentation.frames[it.upper]) != null }
                val frame = candidateEdge?.let { presentation.frames[if (it.progress <= 0f) it.lower else it.upper] } ?: frame
                val edge = candidateEdge?.takeIf { it.progress > 0f && it.progress < 1f }
                val progress = edge?.progress ?: 1f
                val movement = edge?.let { gridPathMotion(presentation.frames[it.lower], presentation.frames[it.upper]) }
                fun card(rect: GridSceneRect, fill: Color, border: Color, dashed: Boolean = false) {
                    val pos = Offset(rect.x.dp.toPx(), rect.y.dp.toPx()); val size = Size(rect.width.dp.toPx(), rect.height.dp.toPx())
                    drawRoundRect(fill, pos, size, CornerRadius(6.dp.toPx()))
                    drawRoundRect(border, pos, size, CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx(),
                        pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())) else null))
                }
                fun label(text: String, rect: GridSceneRect, color: Color, size: Int, bold: Boolean = true, centered: Boolean = false, wrap: Boolean = false, lineHeight: Boolean = false) {
                    val width = rect.width.dp.roundToPx().coerceAtLeast(1)
                    val result = measurer.measure(AnnotatedString(text), style(size, bold, lineHeight), softWrap = wrap,
                        constraints = if (wrap) Constraints(maxWidth = width) else Constraints())
                    val x = rect.x.dp.toPx() + if (centered) (rect.width.dp.toPx() - result.size.width) / 2f else 0f
                    drawText(result, topLeft = Offset(x, rect.y.dp.toPx() + if (wrap) 0f else (rect.height.dp.toPx() - result.size.height) / 2f), color = color)
                }
                fun arrow(a: GridSceneRect, b: GridSceneRect, color: Color, fraction: Float = 1f) {
                    if (fraction <= 0f) return
                    val segment = backtrackingConnection(backtrackingIconBounds(a.x, a.y, a.width, a.height),
                        backtrackingIconBounds(b.x, b.y, b.width, b.height))
                    val from = Offset(segment.startX.dp.toPx(), segment.startY.dp.toPx()); val to = Offset(segment.endX.dp.toPx(), segment.endY.dp.toPx())
                    val delta = to - from; val length = sqrt(delta.x * delta.x + delta.y * delta.y).coerceAtLeast(1f)
                    val unit = delta / length
                    val tip = from + delta * fraction; val base = tip - unit * (if (fraction >= 1f) 5.dp.toPx() else minOf(5.dp.toPx(), length * fraction * .55f)); val normal = Offset(-unit.y, unit.x) * (if (fraction >= 1f) 3.dp.toPx() else minOf(3.dp.toPx(), length * fraction * .35f))
                    drawLine(color, from, tip, 2.dp.toPx()); drawLine(color, tip, base + normal, 2.dp.toPx()); drawLine(color, tip, base - normal, 2.dp.toPx())
                }
                card(layout.boardRegion, GridRegion, GridBorder)
                label("${presentation.rows}x${presentation.cols} MATRIX GRID MAP:", layout.heading, GridOrange, 10)
                layout.rows.forEachIndexed { i, rect -> label(i.toString(), rect, GridSecondary, 9, centered = true) }
                layout.columns.forEachIndexed { i, rect -> label(i.toString(), rect, GridSecondary, 9, centered = true) }
                presentation.cells.forEach { cell ->
                    val p = cell.position; val rejected = p == frame.rejectedCell; val current = p == frame.path.lastOrNull()
                    val target = p == frame.step.targetCell; val inPath = p in frame.path
                    val fill = when { rejected && inPath -> Color(0xFF123820); rejected -> Color(0xFF381215); current && !target -> Color(0xFF2A1C12); inPath -> Color(0xFF123820); cell.wall -> Color(0xFF22222E); else -> Color(0xFF181824) }
                    val border = when { rejected || p == frame.removedCell -> GridRed; current && !target -> GridOrange; inPath || target -> GridGreen; else -> GridBorder }
                    card(layout.cells.getValue(p), fill, border, p == frame.removedCell)
                }
                frame.connections.forEach {
                    val fraction = if (movement?.forward == true && it.from == movement.from && it.to == movement.to) progress else 1f
                    arrow(layout.cells.getValue(it.from), layout.cells.getValue(it.to), GridGreen, fraction)
                }
                if (frame.rejectionOrigin != null && frame.rejectedCell != null) {
                    val from = layout.cells[frame.rejectionOrigin]; val to = layout.cells[frame.rejectedCell] ?: layout.outside[frame.rejectedCell]
                    if (from != null && to != null) arrow(from, to, GridRed)
                }
                if (frame.removedCell != null && frame.restoredCell != null) {
                    val from = layout.cells[frame.removedCell]; val to = layout.cells[frame.restoredCell]
                    if (from != null && to != null) arrow(from, to, GridRed, if (movement?.forward == false) progress else 1f)
                }
                frame.rejectedCell?.let { rejected -> layout.outside[rejected]?.let {
                    card(it, GridRegion, GridRed, true)
                    drawBacktrackingIcon(BacktrackingIcon.CROSS, backtrackingIconBounds(it.x, it.y, it.width, it.height), GridRed)
                } }
                presentation.cells.forEach { cell ->
                    val p = cell.position
                    val symbol = when {
                        p == frame.rejectedCell && p !in frame.path -> BacktrackingIcon.CROSS
                        p == frame.removedCell -> BacktrackingIcon.POSITION
                        p == frame.step.targetCell -> BacktrackingIcon.TARGET
                        p == frame.path.lastOrNull() || (frame.step.action == GridPathAction.INIT && p == frame.step.currentCell) -> BacktrackingIcon.POSITION
                        p in frame.path -> BacktrackingIcon.PATH
                        cell.wall -> BacktrackingIcon.OBSTACLE
                        else -> BacktrackingIcon.FREE
                    }
                    val rect = layout.cells.getValue(p)
                    val movingEndpoint = movement != null && (p == movement.from || p == movement.to)
                    val stationarySymbol = if (movingEndpoint && symbol == BacktrackingIcon.POSITION) {
                        if (p in frame.path && p != movement?.to) BacktrackingIcon.PATH else BacktrackingIcon.FREE
                    } else symbol
                    if (!movingEndpoint || stationarySymbol == BacktrackingIcon.TARGET || stationarySymbol == BacktrackingIcon.PATH && progress > .35f) {
                        drawBacktrackingIcon(stationarySymbol, backtrackingIconBounds(rect.x, rect.y, rect.width, rect.height),
                            if (p == frame.removedCell) GridRed.copy(alpha = .65f) else Color.White)
                    }
                    if (p == frame.rejectedCell && p in frame.path) {
                        val badge = rect.width * .30f
                        drawBacktrackingIcon(BacktrackingIcon.CROSS, backtrackingIconBounds(rect.right - badge, rect.y, badge, badge), GridRed)
                    }
                }
                movement?.let { move ->
                    val a = layout.cells.getValue(move.from); val b = layout.cells.getValue(move.to)
                    val rect = GridSceneRect(backtrackingMix(a.x, b.x, progress), backtrackingMix(a.y, b.y, progress), a.width, a.height)
                    val fade = if (move.to == frame.step.targetCell) ((1f - progress) / .2f).coerceIn(0f, 1f) else 1f
                    drawBacktrackingIcon(BacktrackingIcon.POSITION, backtrackingIconBounds(rect.x, rect.y, rect.width, rect.height), Color.White.copy(alpha = fade))
                }
                card(layout.explanationRegion, GridRegion, GridBorder)
                label("COMPLEXITY & BOUNDS EXPLANATION:", layout.explanationHeading, GridBlue, 9)
                label(GridExplanation, layout.explanation, Color.White, 9, false, wrap = true, lineHeight = true)
                card(layout.pathRegion, GridRegion, GridBorder)
                label(gridPathLabel(frame), layout.path, Color.White, 11, wrap = true)
                label(gridCounterLabel(frame), layout.counter, GridGreen, 10, wrap = true)
                label(gridOperationLabel(frame), layout.operation, if (frame.rejection != null || frame.removedCell != null) GridRed else GridOrange, 9, wrap = true)
            }
        }
    }
}
