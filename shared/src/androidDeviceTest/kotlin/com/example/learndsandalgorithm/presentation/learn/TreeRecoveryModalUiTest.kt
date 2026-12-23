package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class TreeRecoveryModalUiTest {
    private lateinit var textMeasurer: TextMeasurer
    private data class Scenario(val label: String?, val steps: List<R2EssentialStep>, val selectedLabel: String? = label)
    private data class Fixture(val key: Any, val steps: List<R2EssentialStep>, val scenes: List<VisualizationScene>, val selector: Boolean)

    private fun assertTextGeometry(panel: SemanticsNode, node: SemanticsNode, text: String, context: String, expectedFontScale: Float? = null) {
        val visible = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
        val original = panel.layoutInfo.coordinates.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = false)
        val layouts = mutableListOf<TextLayoutResult>()
        val obtained = node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true
        val layout = layouts.singleOrNull()
        val lastEnd = layout?.takeIf { it.lineCount > 0 }?.let { it.getLineEnd(it.lineCount - 1) }
        val info = "$context text=[$text] visible=$visible unclipped=$original nodeSize=${node.size} " +
            "deltaNodePx=(${visible.width - node.size.width},${visible.height - node.size.height}) " +
            "deltaBoundsPx=(${visible.width - original.width},${visible.height - original.height}) " +
            "layoutSize=${layout?.size} overflowWidth=${layout?.didOverflowWidth} overflowHeight=${layout?.didOverflowHeight} " +
            "lines=${layout?.lineCount} lastEnd=$lastEnd expectedLength=${text.length} actualLength=${layout?.layoutInput?.text?.length}"
        assertTrue(obtained && layout != null, "missing text layout: $info")
        assertTrue(visible.width >= node.size.width, "visible width: $info")
        assertTrue(visible.height >= node.size.height, "visible height: $info")
        val inspection = inspectGraphText(layout!!, textMeasurer, node, panel)
        assertTrue(!inspection.horizontalOverflow, "horizontal overflow: $info inspection=$inspection")
        assertTrue(!inspection.verticalOverflow, "vertical overflow: $info inspection=$inspection")
        assertTrue(!inspection.incomplete && !inspection.clippedByPanel && inspection.equivalentLines, "incomplete or clipped: $info inspection=$inspection")
        if (expectedFontScale != null) assertTrue(layout.layoutInput.density.fontScale == expectedFontScale,
            "modal font scale differs: requested=$expectedFontScale actual=${layout.layoutInput.density.fontScale} $info")
        assertTrue(layout.lineCount > 0, "missing lines: $info")
        assertTrue(layout.layoutInput.text.toString() == text, "layout text differs: $info")
        assertTrue(lastEnd == text.length, "incomplete text: $info")
        if (expectedFontScale != null && r2TreeUseCompactDetails(expectedFontScale)) {
            assertTrue(layout.layoutInput.style.fontSize.value in 10f..11f, "unexpected enlarged profile: $info")
        }
    }

    @Test fun portraitDiagnosticReportsInsufficientSpace() = checkPortraitFallback(false)
    @Test fun portraitDiagnosticReportsMissingSceneGeometry() = checkPortraitFallback(true)

    @Test fun portraitProductionAllocatorAtExactBoundaryAndAdjacentPixels() = runComposeUiTest {
        val steps = TreeFundamentalsTrace.stepsForFundamentals()
        val sequence = steps.map { R2EssentialStep(it.explanation, it.badgeText, treeFundamentalsDetails(it)) }
        val scenes = TreeFundamentalsSceneBuilder.buildFundamentalsScenes(steps)
        var index by mutableIntStateOf(0)
        var bodyHeightPx by mutableIntStateOf(1200)
        var observation: TreePortraitObservation? = null
        var gapPx = 0
        setContent {
            val density = LocalDensity.current
            val measurer = rememberTextMeasurer()
            SideEffect { textMeasurer = measurer; gapPx = with(density) { 8.dp.roundToPx() } }
            CompositionLocalProvider(LocalTreePortraitObserver provides { observation = it }) {
                Box(Modifier.requiredSize(420.dp, with(density) { bodyHeightPx.toDp() })) {
                    TreePortraitBody(Modifier.fillMaxSize(), "fundamentals-boundary", sequence, scenes,
                        scene = { TreeSceneRenderer(scenes[index], modifier = Modifier.fillMaxSize()) },
                        details = { TreeFundamentalsDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f) })
                }
            }
        }
        onNodeWithTag("tree-portrait-body", useUnmergedTree = true).fetchSemanticsNode()
        val required = observation!!.requiredDetailsHeight!!.toInt()
        val exact = required + gapPx + 1 // one pixel is the smallest positive scene viewport
        for (offset in -1..1) {
            runOnIdle { bodyHeightPx = exact + offset; index = 0 }
            val body = onNodeWithTag("tree-portrait-body", useUnmergedTree = true).fetchSemanticsNode()
            val result = observation!!
            assertEquals(exact + offset, body.size.height, "$result")
            assertEquals(required.toLong(), result.requiredDetailsHeight, "$result")
            if (offset < 0) {
                assertTrue(!result.fitted, "$result")
                assertEquals("scene glyph bounds outside canvas or invalid geometry", result.reason, "$result")
                continue
            }
            assertTrue(result.fitted && result.sceneScale != null && result.sceneScale > 0f, "$result")
            assertEquals(required, result.detailsHeight, "$result")
            assertEquals(1 + offset, result.sceneHeight, "$result")
            steps.forEachIndexed { stepIndex, step ->
                runOnIdle { index = stepIndex }
                val panel = onNodeWithTag("tree-details-pane", useUnmergedTree = true).fetchSemanticsNode()
                val scene = onNodeWithTag("tree-scene-pane", useUnmergedTree = true).fetchSemanticsNode()
                assertEquals(required, panel.size.height, "$observation")
                assertEquals(1 + offset, scene.size.height, "$observation")
                val descendants = onAllNodes(hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
                assertTrue(descendants.none { it.config.contains(SemanticsActions.ScrollBy) }, "$observation")
                val texts = listOf("Steps · ${stepIndex + 1} / ${steps.size}", step.explanation, "CURRENT OPERATION", step.badgeText) +
                    treeFundamentalsDetails(step).map { it.text }
                texts.forEach { text ->
                    val node = onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
                    runOnIdle { assertTextGeometry(panel, node, text, "portrait boundary offset=$offset step=$stepIndex") }
                }
            }
        }
    }

    private fun checkPortraitFallback(invalidGeometry: Boolean) = runComposeUiTest {
        val steps = TreeFundamentalsTrace.stepsForFundamentals()
        val sequence = steps.map { R2EssentialStep(it.explanation, it.badgeText, treeFundamentalsDetails(it)) }
        val scenes = if (invalidGeometry) emptyList() else TreeFundamentalsSceneBuilder.buildFundamentalsScenes(steps)
        var observation: TreePortraitObservation? = null
        setContent {
            CompositionLocalProvider(LocalTreePortraitObserver provides { observation = it }) {
                Box(Modifier.requiredSize(420.dp, if (invalidGeometry) 900.dp else 50.dp)) {
                    TreePortraitBody(Modifier.fillMaxSize(), "diagnostic", sequence, scenes,
                        scene = {}, details = { TreeFundamentalsDetailsAndStepsContent(steps.first(), steps, 0, steps.size, 1f) })
                }
            }
        }
        onNodeWithTag("tree-portrait-body", useUnmergedTree = true).fetchSemanticsNode()
        runOnIdle {
            val result = observation
            assertTrue(result != null && !result.fitted, "$result")
            result!!
            assertTrue(result.bodyWidth > 0 && result.bodyHeight > 0 && result.requiredDetailsHeight != null, "$result")
            assertTrue(result.limitingSteps != null && result.limitingOperation != null && result.limitingSecondary != null, "$result")
            if (invalidGeometry) assertTrue(result.envelope == null && result.reason == "missing scene geometry", "$result")
            else assertTrue(result.requiredDetailsHeight!! > result.bodyHeight && result.reason == "details height exceeds available body", "$result")
        }
    }

    @Test fun allSequencesFitInGenerousLandscapeFixtureAndKeepEveryTextGroupVisible() = checkLandscapeFixture(1f)
    @Test fun allSequencesKeepEssentialTextAtEnlargedFontScale() = checkLandscapeFixture(1.5f)

    private fun checkLandscapeFixture(fontScale: Float) = runComposeUiTest {
        val fundamental = TreeFundamentalsTrace.stepsForFundamentals()
        val fixtures = mutableListOf(Fixture("fundamentals", fundamental.map {
            R2EssentialStep(it.explanation, it.badgeText, treeFundamentalsDetails(it))
        }, TreeFundamentalsSceneBuilder.buildFundamentalsScenes(fundamental), false))
        bstScenarioOptions.forEach { (scenario, _) ->
            val steps = BinaryTreeBstTrace.stepsForScenario(scenario)
            fixtures += Fixture(scenario, steps.map { binaryTreeBstEssentialStep(it, bstUseCompactScenario(scenario, fontScale)) },
                BstSceneBuilder.buildBstComparisonScenes(steps), true)
        }
        traversalOrderOptions.forEach { (order, _) ->
            val steps = TreeTraversalsTrace.stepsForOrder(order)
            fixtures += Fixture(order, steps.map { R2EssentialStep(it.explanation, it.badgeText, treeTraversalDetails(it)) },
                TreeTraversalSceneBuilder.buildTraversalScenes(steps), true)
        }
        bstOperationOptions.forEach { (operation, _) ->
            val steps = BstOperationsTrace.stepsForOperation(operation)
            fixtures += Fixture(operation, steps.map { R2EssentialStep(it.explanation, it.badgeText, bstOperationsDetails(it)) },
                BstSceneBuilder.buildBstOperationsScenes(steps), true)
        }
        var fixtureIndex by mutableIntStateOf(0)
        var stepIndex by mutableIntStateOf(0)
        var observation: TreeLandscapeObservation? = null
        setContent {
            val currentMeasurer = rememberTextMeasurer()
            SideEffect { textMeasurer = currentMeasurer }
            val fixture = fixtures[fixtureIndex]
            val step = fixture.steps[stepIndex]
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale), LocalTreeLandscapeObserver provides { observation = it }) {
                Box(Modifier.requiredSize(1200.dp, 600.dp)) {
                    TreeLandscapeBody(Modifier.fillMaxSize(), 4.dp, 1.6f, fixture.key, fixture.steps, fixture.scenes,
                        fixture.selector, selector = { Text("Scenario") },
                        scene = { TreeSceneRenderer(fixture.scenes[stepIndex], sequence = fixture.scenes, modifier = Modifier.fillMaxSize()) },
                        details = { R2EducationalDetails(stepIndex, stepIndex, fixture.steps.size, step.explanation, step.operation,
                            step.details, sequence = fixture.steps, treeTypography = true) })
                }
            }
        }
        fixtures.forEachIndexed { fi, fixture ->
            var firstY: Float? = null
            fixture.steps.forEachIndexed { index, step ->
                runOnIdle { fixtureIndex = fi; stepIndex = index }
                val panel = onNodeWithTag("tree-details-pane", useUnmergedTree = true).fetchSemanticsNode()
                val descendants = onAllNodes(hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
                val heading = onAllNodes(hasText("CURRENT OPERATION") and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
                val explanation = onAllNodes(hasText(step.explanation) and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
                runOnIdle {
                    assertTrue(observation?.fitted == true, "fixture=${fixture.key} step=$index allocation=$observation")
                    assertTrue(descendants.none { it.config.contains(SemanticsActions.ScrollBy) }, "$observation")
                    val y = heading.positionInRoot.y
                    if (r2TreeUseCompactDetails(fontScale)) {
                        val gap = y - explanation.positionInRoot.y - explanation.size.height
                        assertTrue(gap >= -1f && gap <= 2f * textMeasurer.measure("Ag").layoutInput.density.density + 1f,
                            "non-natural gap=$gap fixture=${fixture.key} step=$index")
                    } else if (firstY == null) firstY = y else assertTrue(abs(y - firstY!!) <= 1f, "fixture=${fixture.key} step=$index")
                }
                (listOf(step.explanation, step.operation) + step.details.map { it.text }).forEach { text ->
                    val nodes = onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
                    assertTrue(nodes.isNotEmpty(), "fixture=${fixture.key} step=$index text=$text")
                    val node = nodes.first()
                    runOnIdle {
                        assertTextGeometry(panel, node, text, "landscape fixture scenario=${fixture.key} step=$index fontScale=$fontScale")
                    }
                }
            }
        }
    }

    @Test fun portraitFittingPanelReservesCompleteGroupsThroughoutFundamentals() = runComposeUiTest {
        val steps = TreeFundamentalsTrace.stepsForFundamentals()
        val scenes = TreeFundamentalsSceneBuilder.buildFundamentalsScenes(steps)
        val sequence = steps.map { R2EssentialStep(it.explanation, it.badgeText, treeFundamentalsDetails(it)) }
        var index by mutableIntStateOf(0)
        var observation: TreePortraitObservation? = null
        setContent {
            val currentMeasurer = rememberTextMeasurer()
            SideEffect { textMeasurer = currentMeasurer }
            CompositionLocalProvider(LocalTreePortraitObserver provides { observation = it }) {
                Box(Modifier.requiredSize(420.dp, 900.dp)) {
                    TreePortraitBody(Modifier.fillMaxSize(), "fundamentals", sequence, scenes,
                        scene = { TreeSceneRenderer(scenes[index], modifier = Modifier.fillMaxSize()) },
                        details = { TreeFundamentalsDetailsAndStepsContent(steps[index], steps, index, steps.size, 1f) })
                }
            }
        }
        var firstY: Float? = null
        steps.indices.forEach { stepIndex ->
            runOnIdle { index = stepIndex }
            val panel = onNodeWithTag("tree-details-pane", useUnmergedTree = true).fetchSemanticsNode()
            val heading = onAllNodes(hasText("CURRENT OPERATION") and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
            val descendants = onAllNodes(hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
            runOnIdle {
                val allocation = observation
                assertTrue(allocation != null && allocation.fitted, "$allocation")
                assertTrue(descendants.none { it.config.contains(SemanticsActions.ScrollBy) }, "$allocation")
                val y = heading.positionInRoot.y
                if (firstY == null) firstY = y else assertTrue(abs(y - firstY!!) <= 1f, "step=$stepIndex $allocation")
            }
            val requiredTexts = listOf("Steps · ${stepIndex + 1} / ${steps.size}", steps[stepIndex].explanation,
                "CURRENT OPERATION", steps[stepIndex].badgeText) + treeFundamentalsDetails(steps[stepIndex]).map { it.text }
            requiredTexts.forEach { text ->
            val node = onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
            runOnIdle {
                assertTextGeometry(panel, node, text, "lesson=lesson_trees_1 scenario=fundamentals portrait step=$stepIndex")
            }
            }
        }
    }

    @Test fun fundamentals() {
        val steps = TreeFundamentalsTrace.stepsForFundamentals()
        checkModal("lesson_trees_1", "Open tree terminology visualizer", listOf(Scenario(null,
            steps.map { R2EssentialStep(it.explanation, it.badgeText, treeFundamentalsDetails(it)) })))
    }

    @Test fun comparison() = checkModal("lesson_trees_2", "Open binary tree vs BST visualizer",
        bstScenarioOptions.map { (scenario, label) ->
            Scenario(label, BinaryTreeBstTrace.stepsForScenario(scenario).map {
                R2EssentialStep(it.explanation, it.badgeText, binaryTreeBstDetails(it))
            })
        })

    @Test fun traversals() = checkModal("lesson_trees_3", "Open tree traversals visualizer",
        traversalOrderOptions.map { (order, label) ->
            Scenario(label, TreeTraversalsTrace.stepsForOrder(order).map {
                R2EssentialStep(it.explanation, it.badgeText, treeTraversalDetails(it))
            })
        })

    @Test fun operations() = checkModal("lesson_trees_4", "Open BST operations visualizer",
        bstOperationOptions.map { (operation, label) ->
            Scenario(label, BstOperationsTrace.stepsForOperation(operation).map {
                R2EssentialStep(it.explanation, it.badgeText, bstOperationsDetails(it))
            })
        })

    @Test fun fundamentalsEnlarged() = checkModal("lesson_trees_1", "Open tree terminology visualizer",
        listOf(Scenario(null, TreeFundamentalsTrace.stepsForFundamentals().map {
            R2EssentialStep(it.explanation, it.badgeText, treeFundamentalsDetails(it))
        })), 1.5f)

    @Test fun comparisonEnlarged() = checkModal("lesson_trees_2", "Open binary tree vs BST visualizer",
        bstScenarioOptions.map { (scenario, label) ->
            val compact = bstUseCompactScenario(scenario, 1.5f)
            Scenario(label, BinaryTreeBstTrace.stepsForScenario(scenario).map {
                binaryTreeBstEssentialStep(it, compact)
            }, bstSelectedScenarioLabel(scenario, compact))
        }, 1.5f)

    @Test fun traversalsEnlarged() = checkModal("lesson_trees_3", "Open tree traversals visualizer",
        traversalOrderOptions.map { (order, label) -> Scenario(label, TreeTraversalsTrace.stepsForOrder(order).map {
            R2EssentialStep(it.explanation, it.badgeText, treeTraversalDetails(it))
        }) }, 1.5f)

    @Test fun operationsEnlarged() = checkModal("lesson_trees_4", "Open BST operations visualizer",
        bstOperationOptions.map { (operation, label) -> Scenario(label, BstOperationsTrace.stepsForOperation(operation).map {
            R2EssentialStep(it.explanation, it.badgeText, bstOperationsDetails(it))
        }) }, 1.5f)

    private fun checkModal(lesson: String, open: String, scenarios: List<Scenario>, fontScale: Float? = null) = runComposeUiTest {
        var observation: TreeLandscapeObservation? = null
        val sceneOwner = VisualizerRequirementsOwner()
        var actualHostScale = 0f
        val expectedScale = fontScale ?: 1f
        setContent {
            val currentMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            SideEffect { textMeasurer = currentMeasurer; actualHostScale = density.fontScale }
            CompositionLocalProvider(LocalTreeLandscapeObserver provides { observation = it }, LocalVisualizerSceneRequirements provides sceneOwner) {
                RenderVisualizerCardForLesson(lesson, lesson)
            }
        }
        runOnIdle { assertTrue(actualHostScale == expectedScale, "Set real emulator font_scale=$expectedScale; host=$actualHostScale") }
        onNodeWithText(open, substring = true).assertIsDisplayed().performClick()
        var previousLabel = scenarios.first().selectedLabel
        scenarios.forEach { scenario ->
            if (scenario.selectedLabel != previousLabel && scenario.label != null) {
                onNodeWithText("$previousLabel ▾").performClick()
                onNodeWithText(scenario.label).performClick()
                previousLabel = scenario.selectedLabel
            }
            var operationY: Float? = null
            val visits = scenario.steps.indices.toList() + (scenario.steps.lastIndex - 1 downTo 0).toList()
            visits.forEachIndexed { visit, index ->
                if (visit > 0) onNodeWithContentDescription(if (visit < scenario.steps.size) "Next step" else "Previous step").performClick()
                val panel = onNodeWithTag("tree-details-pane", useUnmergedTree = true).fetchSemanticsNode()
                val scene = onNodeWithTag("tree-scene-pane", useUnmergedTree = true).fetchSemanticsNode()
                val body = onNodeWithTag("tree-landscape-body", useUnmergedTree = true).fetchSemanticsNode()
                val selector = onNodeWithTag("tree-scene-selector", useUnmergedTree = true).fetchSemanticsNode()
                val allocation = observation
                assertTrue(allocation != null, "$lesson ${scenario.label}: missing allocation")
                assertTrue(allocation!!.fitted, "$lesson ${scenario.label} step=$index allocation=$allocation")
                run {
                    runOnIdle {
                        assertTrue(panel.size.height == body.size.height && scene.size.width == allocation.sceneWidth, "$allocation")
                        assertTrue(allocation.sceneScale != null && allocation.sceneScale > 0f, "$allocation")
                        assertTrue(allocation.requiredDetailsHeight != null && allocation.requiredDetailsHeight <= panel.size.height, "$allocation")
                        assertTrue(abs(panel.positionInRoot.y - body.positionInRoot.y) <= 1f, "$allocation")
                        assertTrue(selector.positionInRoot.x + selector.size.width <= scene.positionInRoot.x + scene.size.width + 1f, "$allocation")
                        assertTrue(selector.positionInRoot.y + selector.size.height <= scene.positionInRoot.y + 1f, "$allocation")
                        val actual = sceneOwner.viewportMeasurements.values.single()
                        assertTrue(actual.viewport.width == scene.size.width && actual.viewport.height == scene.size.height, "$actual $allocation")
                        assertTrue(!actual.hasUserInteracted && actual.automaticFitScale + 0.001f >= allocation.sceneScale!!, "$actual $allocation")
                        assertTrue(actual.content.width * actual.automaticFitScale <= actual.viewport.width + 1f &&
                            actual.content.height * actual.automaticFitScale <= actual.viewport.height + 1f, "$actual $allocation")
                    }
                    val descendants = onAllNodes(hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
                    assertTrue(descendants.none { it.config.contains(SemanticsActions.ScrollBy) }, "$allocation")
                    val step = scenario.steps[index]
                    val required = listOf("Steps · ${index + 1} / ${scenario.steps.size}", step.explanation, "CURRENT OPERATION", step.operation) + step.details.map { it.text }
                    required.forEach { text ->
                        val nodes = onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes()
                        assertTrue(nodes.isNotEmpty(), "$lesson ${scenario.label} step=$index missing $text")
                        val node = nodes.first()
                        runOnIdle {
                            assertTextGeometry(panel, node, text, "lesson=$lesson scenario=${scenario.label} step=$index allocation=$allocation", expectedScale)
                        }
                    }
                    val heading = onAllNodes(hasText("CURRENT OPERATION") and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
                    val explanationNode = onAllNodes(hasText(step.explanation) and hasAnyAncestor(hasTestTag("tree-details-pane")), useUnmergedTree = true).fetchSemanticsNodes().first()
                    runOnIdle {
                        val y = heading.positionInRoot.y
                        if (r2TreeUseCompactDetails(fontScale ?: 1f)) {
                            val gap = y - explanationNode.positionInRoot.y - explanationNode.size.height
                            assertTrue(gap >= -1f && gap <= 2f * textMeasurer.measure("Ag").layoutInput.density.density + 1f,
                                "non-natural gap=$gap $lesson step=$index $allocation")
                        } else if (operationY == null) operationY = y else assertTrue(abs(y - operationY!!) <= 1f, "$lesson step=$index $allocation")
                    }
                }
            }
            onNodeWithContentDescription("Reset playback").performClick()
            onNodeWithText(scenario.steps.first().explanation, useUnmergedTree = true).assertIsDisplayed()
            onNodeWithContentDescription("Start playback").performClick()
            onNodeWithContentDescription("Pause playback").performClick()
            onNodeWithContentDescription("Reset playback").performClick()
        }
    }
}
