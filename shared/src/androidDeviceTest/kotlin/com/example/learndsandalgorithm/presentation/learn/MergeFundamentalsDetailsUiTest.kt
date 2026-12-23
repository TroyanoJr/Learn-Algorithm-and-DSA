package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** Exercises the production header at every trace step, including the long terminal badge. */
@OptIn(ExperimentalTestApi::class)
class MergeFundamentalsDetailsUiTest {
    @Test
    fun productionSelectionUsesCompactModesWhenEarlierModesAreIneligible() = runComposeUiTest {
        val steps = MergeSortFundamentalsTrace.stepsForMerge()
        val frames = MergeSortFundamentalsSceneBuilder.build(steps)
        var target by mutableStateOf(DetailsDensity.COMPACT)
        var noCandidate by mutableStateOf(false)
        var missingReport by mutableStateOf(false)
        var incompatibleScene by mutableStateOf(false)
        var observed: StructuredAllocationObservation? = null
        setContent {
            val base = mergeFundamentalsStructuredDetails(steps, frames, 0)
            val widths = if (missingReport) emptyMap() else base.minimumWidthsPx.mapValues { (mode, width) ->
                if (noCandidate || mode.ordinal < target.ordinal) Int.MAX_VALUE else width
            }
            val details = VisualizerStructuredDetails(base.identity, base.stepCount, base.currentStep,
                widths, base.reusableTrial, base.sceneFits,
                sceneIdentity = if (incompatibleScene) "different-scene" else base.sceneIdentity,
                observe = { observed = it }) { step, mode, trial ->
                base.panel(step, mode, trial)
            }
            Box(Modifier.requiredWidth(900.dp).requiredHeight(600.dp)) {
                StructuredVisualizerRow(Modifier.fillMaxSize(), 1.6f, 12.dp, details, {
                    MergeSortFundamentalsSceneRenderer(frames[0], frames, Modifier.fillMaxSize())
                })
            }
        }
        for (mode in listOf(DetailsDensity.COMPACT, DetailsDensity.VERY_COMPACT)) {
            runOnIdle { target = mode }
            lateinit var result: StructuredAllocationObservation
            runOnIdle { result = assertNotNull(observed) }
            assertEquals("valid", result.reason, "$result")
            assertEquals(mode, result.density, "$result")
            assertTrue(result.sceneWidthPx > 0 && result.detailsWidthPx > 0, "$result")
        }
        runOnIdle { noCandidate = true }
        lateinit var noFit: StructuredAllocationObservation
        runOnIdle { noFit = assertNotNull(observed) }
        assertEquals("no valid candidate", noFit.reason, "$noFit")
        runOnIdle { missingReport = true }
        lateinit var missing: StructuredAllocationObservation
        runOnIdle { missing = assertNotNull(observed) }
        assertEquals("missing content width requirements", missing.reason, "$missing")
        runOnIdle { missingReport = false; noCandidate = false; incompatibleScene = true }
        lateinit var stale: StructuredAllocationObservation
        runOnIdle { stale = assertNotNull(observed) }
        assertEquals("stale or incompatible scene", stale.reason, "$stale")
    }

    @Test
    fun productionStackReservesFullDetailsAndStableSceneAcrossPlayback() = runComposeUiTest {
        val steps = MergeSortFundamentalsTrace.stepsForMerge()
        val frames = MergeSortFundamentalsSceneBuilder.build(steps)
        var index by mutableIntStateOf(0)
        var observed: StructuredAllocationObservation? = null
        setContent {
            val base = mergeFundamentalsStructuredDetails(steps, frames, index)
            val details = VisualizerStructuredDetails(base.identity, base.stepCount, base.currentStep,
                base.minimumWidthsPx, base.reusableTrial, base.sceneFits, observe = { observed = it }) { step, mode, trial ->
                base.panel(step, mode, trial)
            }
            Box(Modifier.requiredWidth(600.dp).requiredHeight(900.dp)) {
                StructuredVisualizerColumn(Modifier.fillMaxSize(), 1.4f, 8.dp, details, {
                    MergeSortFundamentalsSceneRenderer(frames[index], frames, Modifier.fillMaxSize())
                })
            }
        }
        fun valid(): StructuredAllocationObservation {
            lateinit var result: StructuredAllocationObservation
            runOnIdle { result = assertNotNull(observed) }
            assertEquals("valid", result.reason, "$result")
            val sceneHeight = assertNotNull(result.sceneHeightPx)
            val detailsHeight = assertNotNull(result.detailsHeightPx)
            val required = assertNotNull(result.requiredHeightPx)
            assertTrue(sceneHeight > 0 && detailsHeight >= required, "$result")
            assertTrue(sceneHeight + result.gapPx + detailsHeight <= result.bodyHeightPx, "$result")
            return result
        }
        val first = valid()
        runOnIdle { index = steps.lastIndex }
        val last = valid()
        assertEquals(first.sceneHeightPx, last.sceneHeightPx, "scene height changed during playback")
        assertEquals(first.density, last.density, "density changed during playback")
    }

    @Test
    fun productionSelectionUsesValidNormalCandidateAndRemainsStableAcrossPlayback() = runComposeUiTest {
        val steps = MergeSortFundamentalsTrace.stepsForMerge()
        val frames = MergeSortFundamentalsSceneBuilder.build(steps)
        var index by mutableIntStateOf(0)
        var observed: StructuredAllocationObservation? = null
        setContent {
            val base = mergeFundamentalsStructuredDetails(steps, frames, index)
            val details = VisualizerStructuredDetails(base.identity, base.stepCount, base.currentStep,
                base.minimumWidthsPx, base.reusableTrial, base.sceneFits, observe = { observed = it }) { step, mode, trial ->
                base.panel(step, mode, trial)
            }
            Box(Modifier.requiredWidth(900.dp).requiredHeight(600.dp)) {
                StructuredVisualizerRow(Modifier.fillMaxSize(), 1.6f, 12.dp, details, {
                    MergeSortFundamentalsSceneRenderer(frames[index], frames, Modifier.fillMaxSize())
                })
            }
        }
        fun valid(): StructuredAllocationObservation {
            lateinit var result: StructuredAllocationObservation
            runOnIdle { result = assertNotNull(observed) }
            assertEquals("valid", result.reason, "$result")
            assertEquals(DetailsDensity.NORMAL, result.density, "$result")
            assertTrue(result.sceneWidthPx > 0 && result.detailsWidthPx > 0, "$result")
            assertTrue(result.sceneWidthPx + result.gapPx + result.detailsWidthPx <= result.bodyWidthPx, "$result")
            val requiredHeightPx = result.requiredHeightPx
            assertTrue(requiredHeightPx != null && requiredHeightPx <= result.bodyHeightPx, "$result")
            return result
        }
        val first = valid()
        runOnIdle { index = steps.lastIndex }
        val last = valid()
        assertEquals(first.detailsWidthPx, last.detailsWidthPx, "pane width changed during playback")
        assertEquals(first.density, last.density, "density changed during playback")
    }

    @Test
    fun productionRowKeepsSceneAndDetailsInsideBodyAtEveryStep() = runComposeUiTest {
        val steps = MergeSortFundamentalsTrace.stepsForMerge()
        val frames = MergeSortFundamentalsSceneBuilder.build(steps)
        var index by mutableIntStateOf(0)
        var gapPx = 0
        setContent {
            val density = LocalDensity.current
            SideEffect { gapPx = with(density) { 12.dp.roundToPx() } }
            val base = mergeFundamentalsStructuredDetails(steps, frames, index)
            val details = VisualizerStructuredDetails(base.identity, base.stepCount, base.currentStep, base.minimumWidthsPx) { step, mode, trial ->
                Column(Modifier.fillMaxWidth().testTag("details")) { base.panel(step, mode, trial) }
            }
            Box(Modifier.fillMaxWidth().height(240.dp).testTag("body")) {
                StructuredVisualizerRow(
                    modifier = Modifier.fillMaxSize(), visualWeight = 1.6f,
                    gap = 12.dp, details = details,
                    visualContent = {
                        Box(Modifier.fillMaxSize().testTag("scene")) {
                            MergeSortFundamentalsSceneRenderer(frames[index], frames, Modifier.fillMaxSize())
                        }
                    }
                )
            }
        }
        val failures = mutableListOf<String>()
        for (step in steps.indices) {
            runOnIdle { index = step }
            val body = onAllNodes(hasTestTag("body"), useUnmergedTree = true).fetchSemanticsNodes().single()
            val scene = onAllNodes(hasTestTag("scene"), useUnmergedTree = true).fetchSemanticsNodes().single()
            val details = onAllNodes(hasTestTag("details"), useUnmergedTree = true).fetchSemanticsNodes()
                .filter { it.layoutInfo.isPlaced }.single()
            runOnIdle {
                val left = body.positionInRoot.x
                val right = left + body.size.width
                val sceneLeft = scene.positionInRoot.x
                val detailsLeft = details.positionInRoot.x
                if (scene.size.width <= 0 || details.size.width <= 0 || sceneLeft < left ||
                    sceneLeft + scene.size.width + gapPx > detailsLeft || detailsLeft + details.size.width > right) {
                    failures += "step=$step body=${body.size} scene=${scene.size} sceneLeft=$sceneLeft " +
                        "details=${details.size} detailsLeft=$detailsLeft bodyLeft=$left"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    @Test
    fun complexityHeaderDoesNotCollapseWhenOperationBadgeIsLong() = runComposeUiTest {
        val steps = MergeSortFundamentalsTrace.stepsForMerge()
        var index by mutableIntStateOf(0)
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Column(Modifier.width(160.dp).testTag("merge-details")) {
                    MergeSortFundamentalsDetailsAndStepsContent(steps[index], index, steps.size)
                }
            }
        }
        val failures = mutableListOf<String>()
        for (step in steps.indices) {
            runOnIdle { index = step }
            val panel = onAllNodes(hasTestTag("merge-details"), useUnmergedTree = true).fetchSemanticsNodes().single()
            val nodes = onAllNodes(hasText("Merge Step: O(N) Linear Time"), useUnmergedTree = true).fetchSemanticsNodes()
            if (nodes.size != 1) {
                failures += "step=$step expected one complexity label; actual=${nodes.size}"
                continue
            }
            runOnIdle {
                val node = nodes.single()
                val layouts = mutableListOf<TextLayoutResult>()
                val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
                if (!obtained || layouts.isEmpty()) failures += "step=$step missing text layout"
                else {
                    val layout = layouts.single()
                    val firstLineCharacters = layout.getLineEnd(0) - layout.getLineStart(0)
                    val panelBounds = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
                    if (firstLineCharacters <= 1 || panelBounds.width < node.size.width)
                        failures += "step=$step badge=${steps[step].badgeText} panel=${panel.size} node=${node.size} " +
                            "firstLineCharacters=$firstLineCharacters visibleBounds=$panelBounds"
                }
            }
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }
}
