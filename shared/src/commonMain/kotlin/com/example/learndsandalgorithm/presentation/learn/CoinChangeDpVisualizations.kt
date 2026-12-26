package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

@Composable
internal fun CoinChangeDpVisualizationCard(
    title: String = "Unbounded Choice: Coin Change Problem"
) {
    val steps = remember { CoinChangeDpTrace.createTrace() }
    val scene = remember(steps) { CoinChangeDpSceneBuilder.build(steps) }
    val autoExpand = LocalAutoExpandVisualizer.current
    var isExpanded by rememberSaveable { mutableStateOf(autoExpand) }

    val playback = rememberVisualizerPlaybackState(
        stepCount = steps.size,
        initialStep = 0
    )
    var motionResetGeneration by remember { mutableIntStateOf(0) }
    val stepIndex = playback.safeStepIndex
    val isPlaying = playback.isPlaying
    val isCompleted = playback.isCompleted
    val step = steps[stepIndex]

    if (!autoExpand) {
        ArrayWindowButton(text = "Open coin change DP visualizer") {
            isExpanded = true
        }
    }

    if (isExpanded) {
        val statusText = when (step.action) {
            CoinChangeDpAction.INIT -> "UNBOUNDED COIN CHANGE DP: TARGET ${step.targetAmount}"
            CoinChangeDpAction.CHECK_COIN -> "TRY COIN ${step.currentCoin} FOR AMOUNT ${step.currentAmount}"
            CoinChangeDpAction.UPDATE_DP -> "UPDATE dp[${step.currentAmount}] = ${step.candidateVal}"
            CoinChangeDpAction.FINISHED -> if (step.candidateVal == -1) "DP COMPLETE · NO SOLUTION" else "DP COMPLETE · MIN COINS = ${step.dpTable[step.targetAmount]}"
        }

        val statusColor = when (step.action) {
            CoinChangeDpAction.FINISHED -> if (step.candidateVal == -1) RedAccent else GreenAccent
            CoinChangeDpAction.UPDATE_DP -> GreenAccent
            CoinChangeDpAction.CHECK_COIN -> OrangeAccent
            else -> BlueAccent
        }

        VisualizerModal(
            title = title,
            statusText = statusText,
            isCompleted = isCompleted,
            stepIndex = stepIndex,
            stepCount = steps.size,
            isPlaying = isPlaying,
            layoutMode = VisualizerLayoutMode.FULL_WIDTH,
            detailsScrollable = false,
            statusColor = statusColor,
            onReset = { playback.reset(); motionResetGeneration++ },
            onPrevious = { playback.previous() },
            onTogglePlayback = { playback.togglePlayback() },
            onNext = { playback.next() },
            onClose = {
                playback.reset()
                motionResetGeneration++
                isExpanded = false
            },
            visualContent = {
                CoinChangeDpSceneRenderer(scene, scene.frames[stepIndex], stepIndex, motionResetGeneration)
            },
            detailsContent = {
                DynamicProgrammingDetailsPanel("COIN CHANGE DP DECISION", step.badgeText, statusColor,
                    "Time O((W+1)·(C+1)) · table O(W+1)", step.explanation, stepIndex, steps.size, isCompleted,
                    sequence = steps.map { VisualizerTimelineEntry(it.badgeText, it.explanation) })
            }
        )
    }
}
