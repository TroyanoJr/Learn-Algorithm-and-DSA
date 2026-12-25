package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlin.math.abs
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.ui.text.TextLayoutResult

private class GreedyMotionTarget(var value: Float, var distance: Float = 0f)

/** Retarget from the visible value; a speed change scales the remaining distance. */
@Composable
internal fun greedyAnimatedValue(target: Float, speed: Float, resetGeneration: Int): State<Float> =
    key(resetGeneration) {
        val animation = remember { Animatable(target) }
        val previous = remember { GreedyMotionTarget(target) }
        LaunchedEffect(target, speed) {
            val remaining = abs(target - animation.value)
            if (previous.value != target) {
                previous.value = target
                previous.distance = remaining
            }
            if (remaining > 0f) {
                animation.animateTo(target, tween(greedyRemainingMotionDuration(speed, remaining, previous.distance)))
            }
        }
        animation.asState()
    }

/** Owned by one frame, layout and text context. No animated values in keys. */
internal class GreedyDrawTextCache {
    private val layouts = mutableMapOf<List<Any>, TextLayoutResult>()
    fun measure(key: List<Any>, create: () -> TextLayoutResult): TextLayoutResult {
        val existing = layouts[key]
        if (existing != null && !existing.multiParagraph.intrinsics.hasStaleResolvedFonts) return existing
        val result = create()
        if (layouts.size >= 256) layouts.clear()
        layouts[key] = result
        return result
    }
}
