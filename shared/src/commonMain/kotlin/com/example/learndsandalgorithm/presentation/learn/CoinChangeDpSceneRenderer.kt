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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.ceil

private val CoinOrange = Color(0xFFFA6E13)
private val CoinBlue = Color(0xFF38BDF8)
private val CoinGreen = Color(0xFF10B981)
private val CoinSource = Color(0xFFA78BFA)
private val CoinRed = Color(0xFFEF4444)
private val CoinGray = Color(0xFF9CA3AF)
private fun coinValue(value: Int?): String = when (value) { null -> "–"; CoinChangeDpTrace.INF -> "∞"; else -> value.toString() }
private fun coinSummary(frame: CoinChangeFrame): List<String> {
    val step = frame.step
    if (frame.destination == null || frame.source == null) return listOf(
        "Ascending amount iteration",
        if (step.action == CoinChangeDpAction.FINISHED) "Complete" else "Choose a denomination",
        if (step.action == CoinChangeDpAction.FINISHED && step.candidateVal == -1) "Result: NO SOLUTION"
        else "Target dp[${step.targetAmount}]: ${coinValue(step.dpTable[step.targetAmount])}"
    )
    val verdict = when {
        step.action == CoinChangeDpAction.UPDATE_DP -> "update committed"
        frame.candidate == CoinChangeDpTrace.INF -> "unreachable"
        frame.improves == true -> "improves"
        frame.candidate == frame.existingBefore -> "equal"
        else -> "worse"
    }
    return listOf(
        "Coin ${step.currentCoin} · amount ${frame.destination} · ascending amounts",
        "dp[${frame.source}] (${coinValue(step.dpTable[frame.source])}) + 1 = ${coinValue(frame.candidate)}",
        "Existing: ${coinValue(frame.existingBefore)} · $verdict · target: ${coinValue(step.dpTable[step.targetAmount])}"
    )
}

@Composable
internal fun CoinChangeDpSceneRenderer(scene: CoinChangePresentation, frame: CoinChangeFrame, stepIndex: Int, resetGeneration: Int) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val measurer = rememberTextMeasurer(cacheSize = 128)
        val density = LocalDensity.current
        fun measure(s: String, size: Int = 10): Pair<Float, Float> {
            val result = measurer.measure(AnnotatedString(s), TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold), softWrap = false)
            return with(density) { ceil(result.size.width.toDp().value) to ceil(result.size.height.toDp().value) }
        }
        fun maximum(values: List<String>, size: Int = 10): Pair<Float, Float> {
            val measured = values.map { measure(it, size) }
            return (measured.maxOfOrNull { it.first } ?: 0f) to (measured.maxOfOrNull { it.second } ?: 0f)
        }
        val layout = remember(scene, maxWidth, density.density, density.fontScale, measurer) {
            val text = maximum(scene.frames.flatMap(::coinSummary) + "1D DP TABLE dp[w] (MIN COINS):")
            val cells = maximum(scene.frames.flatMap { it.step.dpTable }.map(::coinValue) +
                (0 until scene.tableSize).map { "w=$it" }, 11)
            val coins = maximum(scene.frames.flatMap { it.step.coins }.map(Int::toString), 11)
            CoinChangeDpSceneLayout.calculate(scene, maxWidth.value, CoinDpMetrics(text.first, maxOf(text.second, cells.second, coins.second), cells.first, coins.first))
        }
        val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
        val motion = rememberBacktrackingMotion(stepIndex, speed, resetGeneration) { lo, hi ->
            coinCommitMotion(scene.frames[lo], scene.frames[hi])
        }
        VisualizerCanvasViewport(modifier = Modifier.fillMaxSize(), mode = VisualizerCanvasMode.HYBRID,
            state = rememberVisualizerCanvasState(key = "dp-coin-change", initialScaleMode = VisualizerCanvasInitialScale.AUTO_FIT)) {
            Canvas(Modifier.size(layout.width.dp, layout.height.dp)) {
                val candidateEdge = backtrackingMotionEdge(stepIndex, motion.value, scene.frames.size)
                    ?.takeIf { coinCommitMotion(scene.frames[it.lower], scene.frames[it.upper]) }
                val frame = candidateEdge?.let { scene.frames[if (it.progress <= 0f) it.lower else it.upper] } ?: frame
                val edge = candidateEdge?.takeIf { it.progress > 0f && it.progress < 1f }
                val progress = edge?.progress ?: 1f
                val previous = edge?.let { scene.frames[it.lower] }
                val reveal = dpCommitReveal(progress)
                fun text(value: String, rect: CoinDpRect, color: Color, center: Boolean = false, size: Int = 10) {
                    val result = measurer.measure(AnnotatedString(value), TextStyle(fontSize = size.sp, fontWeight = FontWeight.Bold), softWrap = false)
                    val x = rect.x.dp.toPx() + if (center) (rect.width.dp.toPx() - result.size.width) / 2f else 0f
                    drawText(result, topLeft = Offset(x, rect.y.dp.toPx() + (rect.height.dp.toPx() - result.size.height) / 2f), color = color)
                }
                fun card(rect: CoinDpRect, border: Color) {
                    val top = Offset(rect.x.dp.toPx(), rect.y.dp.toPx()); val size = Size(rect.width.dp.toPx(), rect.height.dp.toPx())
                    drawRoundRect(Color(0xFF13131C), top, size, CornerRadius(6.dp.toPx()))
                    drawRoundRect(border, top, size, CornerRadius(6.dp.toPx()), style = Stroke(1.dp.toPx()))
                }
                card(layout.table, Color(0xFF262634))
                text("1D DP TABLE dp[w] (MIN COINS):", layout.heading, CoinOrange)
                frame.step.coins.forEachIndexed { i, coin ->
                    val rect = layout.coins[i]; val center = Offset(rect.centerX.dp.toPx(), (rect.y + rect.height / 2f).dp.toPx())
                    val color = if (frame.step.currentCoinIndex == i && frame.destination != null) CoinOrange else CoinBlue
                    drawCircle(color, minOf(rect.width, rect.height).dp.toPx() / 2f - 1.dp.toPx(), center, style = Stroke(1.dp.toPx()))
                    text(coin.toString(), rect, color, true, 11)
                }
                val source = frame.source; val destination = frame.destination
                frame.step.dpTable.forEachIndexed { i, value ->
                    val terminal = frame.step.action == CoinChangeDpAction.FINISHED && i == frame.step.targetAmount
                    val color = if (terminal) { if (value == CoinChangeDpTrace.INF) CoinRed else CoinGreen }
                        else if (i == destination) CoinOrange else if (i == source) CoinSource
                        else if (value != CoinChangeDpTrace.INF) CoinBlue else CoinGray
                    text("w=$i", layout.indices[i], color, true)
                    card(layout.cells[i], if (i == destination && frame.step.action == CoinChangeDpAction.UPDATE_DP) CoinGreen else color)
                    if (i == destination && previous != null && reveal <= 0f) {
                        text(coinValue(previous.step.dpTable[i]), layout.cells[i], color, true, 11)
                    } else text(coinValue(value), layout.cells[i], color, true, 11)
                }
                if (source != null && destination != null) {
                    val arrow = layout.dependencyArrow(source, destination)
                    drawCenteredDpArrow(arrow.startX, arrow.endX, arrow.laneY, arrow.sourceY, arrow.destinationY,
                        dpArrowReveal(progress), CoinOrange, CoinBlue)
                }
                coinSummary(if (previous != null && reveal <= 0f) previous else frame).forEachIndexed { i, s -> text(s, layout.summary[i],
                    if (i == 2 && frame.step.action == CoinChangeDpAction.FINISHED && frame.step.candidateVal == -1) CoinRed
                    else if (i == 2) CoinGreen else Color.White) }
            }
        }
    }
}
