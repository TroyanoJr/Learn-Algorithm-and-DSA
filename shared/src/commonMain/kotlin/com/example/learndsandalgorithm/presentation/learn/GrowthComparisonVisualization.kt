package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.round

@Composable
internal fun GrowthComparisonVisualizationCard(title: String) {
    val playback = rememberVisualizerPlaybackState(stepCount = 30)
    val viewport = rememberVisualizerCanvasState(key = "growth")
    val autoExpand = LocalAutoExpandVisualizer.current
    var expanded by rememberSaveable { mutableStateOf(autoExpand) }
    if (!autoExpand) ArrayWindowButton("Open growth comparison") { expanded = true }
    if (!expanded) return
    val index = playback.safeStepIndex
    val values = GrowthComparisonTrace.values(index + 1)
    val detailFrames = remember { (1..30).map { n ->
        CurriculumDetailFrame("Input size n = $n", "Compare the six growth functions.",
            listOf("Representative values, not execution times.", "Scale: log₁₀(1 + value)"))
    } }
    val base = androidx.compose.material3.LocalTextStyle.current
    val details = curriculumStructuredDetails(detailFrames, index, "growth")
    var resetEpoch by remember { mutableIntStateOf(0) }
    val speed = LocalVisualizerSpeed.current?.multiplier ?: 1f
    val targets = values.map { (log10(1 + it) * 22).toFloat() }
    val lengths = remember(resetEpoch) { targets.map { Animatable(it) } }
    var lastTarget by remember(resetEpoch) { mutableIntStateOf(index) }
    var automatic by remember(resetEpoch) { mutableStateOf(false) }
    LaunchedEffect(index, resetEpoch, speed, playback.isPlaying) {
        if (index != lastTarget) {
            automatic = playback.isPlaying
            lastTarget = index
        }
        // Pausing auto-play holds the current frame. Resuming continues from it.
        if (!automatic || playback.isPlaying || playback.isCompleted) {
            coroutineScope {
                lengths.forEachIndexed { i, length ->
                    launch { length.animateTo(targets[i], tween(playbackDelay(420L, speed).toInt().coerceAtLeast(1))) }
                }
            }
        }
    }
    val labels = listOf("1", "log₂ n", "n", "n log₂ n", "n²", "2ⁿ")
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val labelWidth = with(density) { labels.maxOf { measurer.measure(it, base).size.width }.toDp() } + 2.dp
    val allValues = remember { (1..30).flatMap { GrowthComparisonTrace.values(it) }.map { (round(it * 100) / 100).toString() } }
    val valueWidth = with(density) { allValues.maxOf { measurer.measure(it, base).size.width }.toDp() } + 2.dp
    val maxBarWidth = (log10(1 + GrowthComparisonTrace.values(30).last()) * 22).toFloat().dp
    VisualizerModal(
        title = title, statusText = "REPRESENTATIVE FUNCTIONS · n = ${index + 1}",
        isCompleted = playback.isCompleted, stepIndex = index, stepCount = 30, isPlaying = playback.isPlaying,
        layoutMode = VisualizerLayoutMode.FULL_WIDTH, structuredDetails = details, allocationScenarioKey = "growth", detailsScrollable = false, compactGraphChrome = true, fullWidthVisualWeight = 1.2f,
        landscapeBody = curriculumLargeTextLandscapeBody(details),
        portraitBody = curriculumLargeTextPortraitBody(details),
        onReset = { playback.reset(); resetEpoch++; viewport.reset() }, onPrevious = { playback.previous() }, onNext = { playback.next() },
        onTogglePlayback = { playback.togglePlayback() }, onClose = { playback.reset(); resetEpoch++; viewport.reset(); expanded = false },
        topContent = {
            LinkedListScenarioSelector((1..30).map { it.toString() to "Input size: $it" }, (index + 1).toString()) {
                playback.isPlaying = false; playback.stepIndex = it.toInt() - 1
            }
        },
        visualContent = {
            VisualizerCanvasViewport(Modifier.fillMaxSize().testTag("curriculum-scene"), state = viewport, sequenceIdentity = "growth") {
                Column(Modifier.width(labelWidth + maxBarWidth + valueWidth + 36.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Bar length: log₁₀(1 + value)", color = VisualizerTextPrimary)
                    labels.forEachIndexed { i, label ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(label, modifier = Modifier.width(labelWidth), color = VisualizerTextPrimary)
                            Box(Modifier.width(maxBarWidth).height(18.dp), contentAlignment = Alignment.CenterStart) {
                                if (lengths[i].value > 0f) {
                                    Surface(color = VisualizerBlueAccent,
                                        modifier = Modifier.width(lengths[i].value.coerceIn(0f, maxBarWidth.value).dp).height(18.dp)
                                            .testTag("curriculum-growth-bar-$i")) {}
                                }
                            }
                            Text((round(values[i] * 100) / 100).toString(), Modifier.width(valueWidth),
                                color = VisualizerTextPrimary, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        },
        detailsContent = { StepsCard("Growth comparison", detailFrames[index].explanation, index, 30, playback.isCompleted) }
    )
}
