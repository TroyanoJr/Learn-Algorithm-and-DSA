package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class RangeQueryCanvasUiTest {
    @Test
    fun productionRangeCanvasReportsCompleteGeometryAtBothFontScales() = runComposeUiTest {
        val steps = HashTableApplicationsTrace.stepsForScenario(ApplicationScenario.RANGE_QUERY_COMPARISON)
        val scenes = HashTableApplicationsSceneBuilder.buildScenes(steps)
        val owner = VisualizerRequirementsOwner(hasStableScenario = true)
        var index by mutableStateOf(0)
        var fontScale by mutableStateOf(1f)
        setContent {
            val deviceDensity = LocalDensity.current.density
            CompositionLocalProvider(
                LocalDensity provides Density(deviceDensity, fontScale),
                LocalVisualizerSceneRequirements provides owner
            ) {
                Box(Modifier.width(280.dp).height(170.dp).testTag("range-canvas-viewport")) {
                    HashTableApplicationsSceneRenderer(scenes[index], steps[index], Modifier.fillMaxSize(),
                        rememberVisualizerCanvasState(autoFitMaxScale = 1.25f))
                }
            }
        }
        for (scale in listOf(1f, 1.5f)) {
            for (step in steps.indices.toList() + listOf(11, 0, 14, 0)) {
                runOnIdle { fontScale = scale; index = step }
                val node = onNodeWithTag("range-canvas-viewport").assertIsDisplayed().fetchSemanticsNode()
                runOnIdle {
                    val measured = owner.viewportMeasurements.values.single()
                    val report = owner.scenes.values.single()
                    assertEquals(node.size, measured.viewport)
                    assertEquals(measured.content.width, report.widthPx)
                    assertEquals(measured.content.height, report.heightPx)
                    assertTrue(owner.invalidSceneEnvelopes.isEmpty())
                    assertTrue(report.automaticFitScale > 0f)
                    assertTrue(report.widthPx * report.automaticFitScale <= measured.viewport.width + 1f)
                    assertTrue(report.heightPx * report.automaticFitScale <= measured.viewport.height + 1f)
                    assertEquals(minOf(1.25f, measured.viewport.width.toFloat() / report.widthPx,
                        measured.viewport.height.toFloat() / report.heightPx), report.automaticFitScale)
                }
            }
        }
    }
}
