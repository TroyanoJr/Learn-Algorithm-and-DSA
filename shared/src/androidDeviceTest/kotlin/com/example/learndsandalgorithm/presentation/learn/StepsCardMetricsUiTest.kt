package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalTestApi::class)
class StepsCardMetricsUiTest {
    @Test
    fun reportedAndRenderedCardHeightsMatchAllDensityModes() = runComposeUiTest {
        val entry = VisualizerStepCardEntry(0, "A complete explanation with enough words to wrap across the card.")
        val owners = DetailsDensity.entries.associateWith { VisualizerRequirementsOwner(true) }
        val sizes = mutableMapOf<DetailsDensity, IntSize>()
        lateinit var measurer: TextMeasurer
        var widthPx = 0
        setContent {
            val current = rememberTextMeasurer()
            val density = LocalDensity.current
            SideEffect { measurer = current; widthPx = with(density) { 280.dp.roundToPx() } }
            Column(Modifier.verticalScroll(rememberScrollState()).width(280.dp)) {
                DetailsDensity.entries.forEach { mode ->
                    CompositionLocalProvider(LocalVisualizerRequirements provides owners.getValue(mode)) {
                        ReportStepsCardDetails("Steps", listOf(entry), 0, entry, cardDensity = mode)
                        StepsCard("Steps", entry.explanation, 0, 1, true,
                            modifier = Modifier.onSizeChanged { sizes[mode] = it }, cardDensity = mode)
                    }
                }
            }
        }
        runOnIdle {
            for (mode in DetailsDensity.entries) {
                val requirements = assertNotNull(owners.getValue(mode).details, "$mode report")
                val size = assertNotNull(sizes[mode], "$mode size")
                val expected = measureVisualizerDetails(requirements, widthPx) { text, style, width ->
                    measurer.visualizerTextHeight(text, style, width)
                }
                assertEquals(widthPx, size.width, "$mode width")
                assertEquals(expected, size.height, "$mode reported/rendered height")
            }
        }
    }
}
