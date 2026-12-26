package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import kotlin.math.abs

private class BacktrackingMotionTarget(var index: Int)

/** Observe the animated index in Canvas only. Unrelated or skipped edges snap, never replay a false operation. */
@Composable
internal fun rememberBacktrackingMotion(index: Int, speed: Float, resetGeneration: Int, eligible: (Int, Int) -> Boolean): State<Float> =
    key(resetGeneration) {
        val position = remember { Animatable(index.toFloat()) }
        val previous = remember { BacktrackingMotionTarget(index) }
        LaunchedEffect(index, speed) {
            val prior = previous.index
            previous.index = index
            if (prior != index) {
                val lower = minOf(prior, index); val upper = maxOf(prior, index)
                if (upper - lower != 1 || !eligible(lower, upper)) {
                    position.snapTo(index.toFloat())
                    return@LaunchedEffect
                }
                if (position.value < lower || position.value > upper) position.snapTo(prior.toFloat())
            }
            val remaining = abs(index - position.value)
            if (remaining > 1f) {
                position.snapTo(index.toFloat())
                return@LaunchedEffect
            }
            if (remaining > 0f) position.animateTo(index.toFloat(), tween(backtrackingMotionDuration(speed, remaining)))
        }
        position.asState()
    }
