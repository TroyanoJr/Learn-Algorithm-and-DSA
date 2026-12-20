package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.delay

internal class VisualizerSpeedState(initialSpeed: Float = 1f) {
    var multiplier by mutableStateOf(initialSpeed)
}
internal val LocalVisualizerSpeed = staticCompositionLocalOf<VisualizerSpeedState?> { null }
internal fun playbackDelay(baseMillis: Long, multiplier: Float): Long = (baseMillis / multiplier).toLong().coerceAtLeast(1L)

internal suspend fun advancePlaybackAfterDelay(
    state: VisualizerPlaybackState,
    delayMillis: Long,
    wait: suspend (Long) -> Unit = { delay(it) }
) {
    if (!state.isPlaying || state.isCompleted) return
    val generation = state.playbackGeneration
    wait(delayMillis)
    if (state.playbackGeneration == generation && state.isPlaying && !state.isCompleted) state.stepIndex++
}

internal class VisualizerPlaybackState(
    val initialStep: Int,
    val stepCount: Int,
    savedStepIndex: Int = initialStep
) {
    val minStepIndex: Int = initialStep
    val maxStepIndex: Int = if (stepCount > 0) {
        (stepCount - 1).coerceAtLeast(minStepIndex)
    } else {
        minStepIndex
    }

    var stepIndex by mutableIntStateOf(savedStepIndex.coerceIn(minStepIndex, maxStepIndex))
    internal var playbackGeneration by mutableLongStateOf(0L)
        private set
    private var playbackActive by mutableStateOf(false)
    var isPlaying: Boolean
        get() = playbackActive
        set(value) {
            if (playbackActive != value) {
                playbackGeneration++
                playbackActive = value
            }
        }

    val safeStepIndex: Int get() = stepIndex.coerceIn(minStepIndex, maxStepIndex)
    val isCompleted: Boolean get() = stepCount == 0 || safeStepIndex >= maxStepIndex
    val canGoPrevious: Boolean get() = safeStepIndex > minStepIndex

    fun reset() {
        playbackGeneration++
        isPlaying = false
        stepIndex = initialStep
    }

    fun previous() {
        playbackGeneration++
        isPlaying = false
        if (canGoPrevious) {
            stepIndex--
        }
    }

    fun next() {
        playbackGeneration++
        isPlaying = false
        if (!isCompleted) {
            if (safeStepIndex < 0) {
                stepIndex = 0
            } else if (safeStepIndex < maxStepIndex) {
                stepIndex++
            }
        }
    }

    fun togglePlayback() {
        if (!isCompleted) {
            isPlaying = !isPlaying
        } else {
            isPlaying = false
        }
    }

    companion object {
        fun saver(initialStep: Int, stepCount: Int): Saver<VisualizerPlaybackState, Int> = Saver(
            save = { it.safeStepIndex },
            restore = { saved ->
                VisualizerPlaybackState(
                    initialStep = initialStep,
                    stepCount = stepCount,
                    savedStepIndex = saved
                )
            }
        )
    }
}

@Composable
internal fun rememberVisualizerPlaybackState(
    stepCount: Int,
    initialStep: Int = 0,
    stepDelayMillis: Long = 1000L,
    key: Any? = null
): VisualizerPlaybackState {
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val state = rememberSaveable(
        key,
        saver = VisualizerPlaybackState.saver(initialStep, stepCount)
    ) {
        VisualizerPlaybackState(
            initialStep = initialStep,
            stepCount = stepCount,
            savedStepIndex = initialStep
        )
    }

    LaunchedEffect(state.isPlaying, state.safeStepIndex, state.stepCount, state.playbackGeneration, key, speed) {
        if (state.isPlaying && !state.isCompleted) {
            advancePlaybackAfterDelay(state, playbackDelay(stepDelayMillis, speed))
        } else if (state.isCompleted) {
            state.isPlaying = false
        }
    }

    return state
}
