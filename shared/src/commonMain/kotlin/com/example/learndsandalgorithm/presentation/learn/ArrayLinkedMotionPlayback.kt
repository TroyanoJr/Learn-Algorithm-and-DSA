package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp

/** Local progress for trace-backed motion. Reopen, reset, reverse and skipped steps
 * restore an exact snapshot. Existing identity-based reverse shifts remain unchanged. */
@Composable
internal fun rememberB2MotionProgress(sequence: Any, index: Int, enabled: Boolean, durationMs: Long = 420L): Animatable<Float, AnimationVector1D> {
    val previous = remember(sequence) { intArrayOf(index) }
    val forward = remember(sequence, index) { index == previous[0] + 1 && enabled }
    SideEffect { previous[0] = index }
    val phase = remember(sequence, index) { Animatable(if (forward) 0f else 1f) }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    LaunchedEffect(phase, speed) {
        val remaining = (1f - phase.value).coerceIn(0f, 1f)
        if (remaining > 0f) phase.animateTo(1f, tween(
            durationMillis = (playbackDelay(durationMs, speed) * remaining).toInt().coerceAtLeast(1),
            easing = LinearEasing
        ))
    }
    return phase
}

/** Small moving reference marker; drawing stays on the supplied geometric route. */
internal fun DrawScope.drawB2ReferenceMarker(route: List<Point2D>, progress: Float, color: Color, radiusDp: Float = 2.5f) {
    if (progress >= 1f) return
    val point = b2PointAlongRoute(route, progress) ?: return
    val center = Offset(point.x.dp.toPx(), point.y.dp.toPx())
    drawCircle(Color(0xFF13131C), (radiusDp + .7f).dp.toPx(), center)
    drawCircle(color, radiusDp.dp.toPx(), center)
}
