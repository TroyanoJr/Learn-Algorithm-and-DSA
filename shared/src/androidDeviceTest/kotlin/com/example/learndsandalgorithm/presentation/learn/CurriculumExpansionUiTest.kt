package com.example.learndsandalgorithm.presentation.learn

import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.material3.MaterialTheme
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.time.Duration.Companion.minutes
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.Density
import kotlin.test.Test
import kotlin.test.assertTrue

// Test-only host: keep the composition attached during incidental device configuration changes.
class CurriculumTestActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Log.i("CurriculumTestHost", "onCreate config=${resources.configuration}")
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Log.i("CurriculumTestHost", "onConfigurationChanged config=$newConfig")
    }

    override fun onDestroy() {
        Log.i("CurriculumTestHost", "onDestroy changingConfigurations=$isChangingConfigurations")
        super.onDestroy()
    }
}

@OptIn(ExperimentalTestApi::class)
class CurriculumExpansionUiTest {
    private fun exercise(launch: String, steps: Int, card: @Composable () -> Unit) = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val expectedScale = InstrumentationRegistry.getArguments().getString("curriculumFontScale")?.toFloatOrNull() ?: 1f
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalAutoExpandVisualizer provides false) { MaterialTheme { card() } }
        }
        mainClock.advanceTimeBy(100)
        onNodeWithText(launch, substring = true).performClick()
        val overflowIssues = mutableListOf<Pair<Float, String>>()
        // Each instrumentation run uses the actual Android system font scale.
        for (fontScale in listOf(expectedScale)) {
            mainClock.advanceTimeBy(150)
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(150)
            repeat(steps) { index ->
                onNode(hasText("CURRENT OPERATION") and hasAnyAncestor(hasTestTag("curriculum-details")), useUnmergedTree = true).assertIsDisplayed()
                for (tag in listOf("curriculum-details", "curriculum-scene")) {
                    val parent = onNodeWithTag(tag, useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode()
                    val children = onAllNodes(hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
                    if (tag == "curriculum-details") {
                        assertTrue(!parent.config.contains(SemanticsActions.ScrollBy) &&
                            children.none { it.config.contains(SemanticsActions.ScrollBy) },
                            "$launch step=$index scale=$fontScale: essential details must not scroll")
                    }
                    for (child in children.filter { it.config.contains(SemanticsActions.GetTextLayoutResult) }) {
                        val full = parent.layoutInfo.coordinates.localBoundingBoxOf(child.layoutInfo.coordinates, clipBounds = false)
                        val visible = parent.layoutInfo.coordinates.localBoundingBoxOf(child.layoutInfo.coordinates, clipBounds = true)
                        var root = child.layoutInfo.coordinates
                        while (root.parentLayoutCoordinates != null) root = requireNotNull(root.parentLayoutCoordinates)
                        val rootFull = root.localBoundingBoxOf(child.layoutInfo.coordinates, clipBounds = false)
                        val rootVisible = root.localBoundingBoxOf(child.layoutInfo.coordinates, clipBounds = true)
                        val layouts = mutableListOf<TextLayoutResult>()
                        val obtained = runOnIdle { child.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts) == true }
                        assertTrue(visible.width + 1f >= full.width && visible.height + 1f >= full.height,
                            "$launch step=$index scale=$fontScale: $tag requires ${full.width}x${full.height}px, visible ${visible.width}x${visible.height}px; pane ${parent.size}")
                        assertTrue(rootVisible.width + 1f >= rootFull.width && rootVisible.height + 1f >= rootFull.height,
                            "$launch step=$index scale=$fontScale: surrounding pane needs ${rootFull.width}x${rootFull.height}px, visible ${rootVisible.width}x${rootVisible.height}px")
                        assertTrue(obtained && layouts.isNotEmpty(),
                            "$launch step=$index scale=$fontScale: missing layout results in $tag, node=${child.id}, obtained=$obtained, count=${layouts.size}")
                        layouts.forEach { layout ->
                            assertTrue(kotlin.math.abs(layout.layoutInput.density.fontScale - fontScale) < 0.01f,
                                "$launch step=$index: expected real fontScale=$fontScale, actual=${layout.layoutInput.density.fontScale}")
                            // MultiParagraph.width can be the full available paragraph width even
                            // when the final Text is measured to its shorter actual line width.
                            // Test line extents, line truncation, height and ancestor clipping instead.
                            val lineOverflow = (0 until layout.lineCount).any { line ->
                                layout.isLineEllipsized(line) ||
                                    layout.getLineLeft(line) < -1f ||
                                    layout.getLineRight(line) > layout.size.width + 1f ||
                                    layout.getLineTop(line) < -1f ||
                                    layout.getLineBottom(line) > layout.size.height + 1f
                            }
                            if (layout.didOverflowHeight || lineOverflow ||
                                (layout.lineCount == 0 && layout.layoutInput.text.isNotEmpty())) {
                                val message = "$launch step=$index scale=$fontScale: text overflow in $tag: '${layout.layoutInput.text.text}', " +
                                    "size=${layout.size}, lines=${layout.lineCount}, widthOverflow=${layout.didOverflowWidth}, " +
                                    "heightOverflow=${layout.didOverflowHeight}, paragraph=${layout.multiParagraph.width}x${layout.multiParagraph.height}, " +
                                    "constraints=${layout.layoutInput.constraints}, pane=${parent.size}, " +
                                    "full=${full.width}x${full.height}, visible=${visible.width}x${visible.height}, " +
                                    "fontSize=${layout.layoutInput.style.fontSize}, lineHeight=${layout.layoutInput.style.lineHeight}, " +
                                    "textDensity=${layout.layoutInput.density.density}, textFontScale=${layout.layoutInput.density.fontScale}"
                                if (overflowIssues.count { it.first == fontScale } < 4) Log.e("CurriculumGeometry", message)
                                overflowIssues += fontScale to message
                            }
                        }
                    }
                }
                if (index < steps - 1) {
                    onNodeWithContentDescription("Next step").assertIsDisplayed().performClick()
                    mainClock.advanceTimeBy(700)
                }
            }
            onNodeWithContentDescription("Previous step").assertIsDisplayed().performClick()
            mainClock.advanceTimeBy(700)
            onNodeWithContentDescription("Reset playback").assertIsDisplayed().performClick()
            mainClock.advanceTimeBy(150)
            onNode(hasText("CURRENT OPERATION") and hasAnyAncestor(hasTestTag("curriculum-details")), useUnmergedTree = true).assertIsDisplayed()
            val initial = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
            onNodeWithTag("curriculum-scene").performTouchInput {
                val c = center
                down(0, c - Offset(20f, 0f)); down(1, c + Offset(20f, 0f))
                moveTo(0, c - Offset(60f, 0f)); moveTo(1, c + Offset(60f, 0f))
                up(1); up(0)
            }
            mainClock.advanceTimeBy(150)
            val zoomed = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
            assertTrue(initial.width == zoomed.width && initial.height == zoomed.height)
            assertTrue((0 until initial.height).any { y -> (0 until initial.width).any { x -> initial[x, y] != zoomed[x, y] } },
                "$launch scale=$fontScale: pinch should visibly zoom the scene")
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(150)
        }
        onNodeWithText("Close", substring = true).performClick()
        assertTrue(overflowIssues.isEmpty(), "${overflowIssues.size} text layout overflows; " +
            overflowIssues.groupBy { it.first }.entries.joinToString("\n") { (scale, issues) ->
                "scale=$scale count=${issues.size}\n" + issues.take(4).joinToString("\n") { it.second }
            })
    }

    @Test fun growthControlsAtTwoFontScales() = exercise("Open growth comparison", 30) {
        GrowthComparisonVisualizationCard("Growth")
    }
    @Test fun avlControlsAtTwoFontScales() = exercise("Open AVL rotations", AvlTeachingTrace.scenario(listOf(30, 20, 10)).size) {
        AvlRotationVisualizationCard("AVL")
    }
    @Test fun primControlsAtTwoFontScales() = exercise("Open Prim visualizer", 4) {
        PrimVisualizationCard("Prim")
    }
    @Test fun boundaryControlsAtTwoFontScales() = exercise("Open boundary search visualizer", BoundarySearchTrace.generate(listOf(1, 2, 4, 4, 4, 7, 9), 4, false).size) {
        BoundarySearchVisualizationCard("Boundaries")
    }

    @Test fun avlScenarioSelectorExposesAllFourCases() = runAndroidComposeUiTest<CurriculumTestActivity> {
        setContent { AvlRotationVisualizationCard("AVL") }
        onNodeWithText("Open AVL rotations", substring = true).performClick()
        val cases = listOf("LL: 30, 20, 10", "RR: 10, 20, 30", "LR: 30, 10, 20", "RL: 10, 30, 20")
        var current = cases.first()
        for (next in cases.drop(1) + cases.first()) {
            onNodeWithText("$current ▾").performClick()
            onNodeWithText(next).performClick()
            onNodeWithText("$next ▾").assertIsDisplayed()
            current = next
        }
    }

    @Test fun avlAutomaticRotationPausesAndResetRestoresInitialScene() = runAndroidComposeUiTest<CurriculumTestActivity> {
        mainClock.autoAdvance = false
        val speed = VisualizerSpeedState(1f)
        setContent { CompositionLocalProvider(LocalVisualizerSpeed provides speed) { AvlRotationVisualizationCard("AVL") } }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open AVL rotations", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        mainClock.autoAdvance = true
        onNodeWithText("LL: 30, 20, 10 ▾").performClick()
        onNodeWithText("LR: 30, 10, 20").performClick()
        onNodeWithText("LR: 30, 10, 20 ▾").assertIsDisplayed()
        mainClock.autoAdvance = false
        mainClock.advanceTimeBy(100)
        val initial = onNodeWithTag("curriculum-avl-tree").captureToImage().toPixelMap()
        onNodeWithContentDescription("Start playback").performClick()
        mainClock.advanceTimeBy(3200)
        onNodeWithContentDescription("Pause playback").performClick()
        mainClock.advanceTimeBy(100)
        val paused = onNodeWithTag("curriculum-avl-tree").captureToImage().toPixelMap()
        runOnIdle { speed.multiplier = 2f }
        mainClock.advanceTimeBy(350)
        val pausedAgain = onNodeWithTag("curriculum-avl-tree").captureToImage().toPixelMap()
        assertTrue(paused.width == pausedAgain.width && paused.height == pausedAgain.height)
        assertTrue((0 until paused.height).all { y -> (0 until paused.width).all { x -> paused[x, y] == pausedAgain[x, y] } })
        onNodeWithContentDescription("Start playback").performClick()
        mainClock.advanceTimeBy(350)
        val resumed = onNodeWithTag("curriculum-avl-tree").captureToImage().toPixelMap()
        assertTrue((0 until paused.height).any { y -> (0 until paused.width).any { x -> paused[x, y] != resumed[x, y] } },
            "resuming at a new speed must continue the paused rotation")
        onNodeWithContentDescription("Reset playback").performClick()
        mainClock.advanceTimeBy(150)
        val reset = onNodeWithTag("curriculum-avl-tree").captureToImage().toPixelMap()
        assertTrue(initial.width == reset.width && initial.height == reset.height)
        assertTrue((0 until reset.height).all { y -> (0 until reset.width).all { x -> reset[x, y] == initial[x, y] } })
    }

    @Test fun avlAllCasesSupportForwardReverseInterruptionAndReset() = runAndroidComposeUiTest<CurriculumTestActivity> {
        mainClock.autoAdvance = false
        setContent { AvlRotationVisualizationCard("AVL") }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open AVL rotations", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        val cases = listOf(
            "LL: 30, 20, 10" to listOf(30, 20, 10),
            "RR: 10, 20, 30" to listOf(10, 20, 30),
            "LR: 30, 10, 20" to listOf(30, 10, 20),
            "RL: 10, 30, 20" to listOf(10, 30, 20)
        )
        var current = cases.first().first
        for ((label, keys) in cases) {
            if (label != current) {
                mainClock.autoAdvance = true
                onNodeWithText("$current ▾").performClick()
                onNodeWithText(label).performClick()
                onNodeWithText("$label ▾").assertIsDisplayed()
                mainClock.autoAdvance = false
                mainClock.advanceTimeBy(100)
                current = label
            }
            val frames = AvlTeachingTrace.scenario(keys)
            for (index in 1 until frames.size) {
                onNodeWithContentDescription("Next step").performClick()
                mainClock.advanceTimeBy(100)
                onNodeWithText(frames[index].operation).assertIsDisplayed()
                if (frames[index].operation.startsWith("Rotate")) {
                    onNodeWithContentDescription("Previous step").performClick()
                    mainClock.advanceTimeBy(100)
                    onNodeWithText(frames[index - 1].operation).assertIsDisplayed()
                    onNodeWithContentDescription("Next step").performClick()
                    mainClock.advanceTimeBy(700)
                    onNodeWithText(frames[index].operation).assertIsDisplayed()
                }
            }
            onNodeWithContentDescription("Reset playback").performClick()
            mainClock.advanceTimeBy(100)
            onNodeWithText(frames.first().operation).assertIsDisplayed()
        }
    }

    @Test fun avlReverseDuringRotationStartsFromDisplayedNodePosition() = runAndroidComposeUiTest<CurriculumTestActivity> {
        mainClock.autoAdvance = false
        setContent { AvlRotationVisualizationCard("AVL") }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open AVL rotations", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        // The viewport may be reallocated while the initial scene requirements settle.
        mainClock.advanceTimeBy(600)
        fun nodeCenterInTree(key: Int): Offset {
            val tree = onNodeWithTag("curriculum-avl-tree", useUnmergedTree = true).fetchSemanticsNode()
            val node = onNodeWithTag("curriculum-avl-node-$key", useUnmergedTree = true).fetchSemanticsNode()
            return runOnIdle {
                val treeCoordinates = tree.layoutInfo.coordinates
                val nodeCoordinates = node.layoutInfo.coordinates
                treeCoordinates.localPositionOf(nodeCoordinates,
                    Offset(nodeCoordinates.size.width / 2f, nodeCoordinates.size.height / 2f))
            }
        }
        val rootBeforeInsertion = nodeCenterInTree(30)
        onNodeWithContentDescription("Next step").performClick()
        mainClock.advanceTimeBy(150)
        val rootDuringInsertion = nodeCenterInTree(30)
        assertTrue(kotlin.math.abs(rootDuringInsertion.x - rootBeforeInsertion.x) <= 1f &&
            kotlin.math.abs(rootDuringInsertion.y - rootBeforeInsertion.y) <= 1f,
            "ordinary BST insertion must not move the existing root to a rotation lane: local before=$rootBeforeInsertion during=$rootDuringInsertion")
        mainClock.advanceTimeBy(600)
        onNodeWithContentDescription("Next step").performClick(); mainClock.advanceTimeBy(750)
        onNodeWithContentDescription("Next step").performClick()
        mainClock.advanceTimeBy(150)
        val before = nodeCenterInTree(20)
        val sceneWidth = onNodeWithTag("curriculum-avl-tree", useUnmergedTree = true).fetchSemanticsNode().size.width
        onNodeWithContentDescription("Previous step").performClick()
        mainClock.advanceTimeBy(16)
        val after = nodeCenterInTree(20)
        val jump = kotlin.math.sqrt((after.x - before.x) * (after.x - before.x) + (after.y - before.y) * (after.y - before.y))
        assertTrue(jump < sceneWidth * 0.15f, "interruption jumped $jump px within scene width $sceneWidth")
    }

    @Test fun growthBarPauseSpeedResumeAndReset() = runAndroidComposeUiTest<CurriculumTestActivity> {
        mainClock.autoAdvance = false
        val speed = VisualizerSpeedState(1f)
        setContent { CompositionLocalProvider(LocalVisualizerSpeed provides speed) { GrowthComparisonVisualizationCard("Growth") } }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open growth comparison", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        val initial = onNodeWithTag("curriculum-growth-bar-5", useUnmergedTree = true).fetchSemanticsNode().size.width
        onNodeWithContentDescription("Start playback").performClick()
        mainClock.advanceTimeBy(1150)
        onNodeWithContentDescription("Pause playback").performClick()
        mainClock.advanceTimeBy(50)
        val paused = onNodeWithTag("curriculum-growth-bar-5", useUnmergedTree = true).fetchSemanticsNode().size.width
        runOnIdle { speed.multiplier = 2f }
        mainClock.advanceTimeBy(350)
        assertTrue(paused == onNodeWithTag("curriculum-growth-bar-5", useUnmergedTree = true).fetchSemanticsNode().size.width)
        onNodeWithContentDescription("Start playback").performClick()
        mainClock.advanceTimeBy(350)
        val resumed = onNodeWithTag("curriculum-growth-bar-5", useUnmergedTree = true).fetchSemanticsNode().size.width
        assertTrue(resumed > paused, "bar must continue toward its target after resuming")
        onNodeWithContentDescription("Reset playback").performClick()
        mainClock.advanceTimeBy(100)
        assertTrue(initial == onNodeWithTag("curriculum-growth-bar-5", useUnmergedTree = true).fetchSemanticsNode().size.width)
    }

    @Test fun boundaryScenariosShowDuplicateMissingEmptyAndSingletonResults() = runAndroidComposeUiTest<CurriculumTestActivity> {
        setContent { BoundarySearchVisualizationCard("Boundaries") }
        onNodeWithText("Open boundary search visualizer", substring = true).performClick()
        val cases = listOf(
            Triple("Lower bound · duplicates", 4, "First 2, last 4."),
            Triple("Upper bound · duplicates", 4, "First 2, last 4."),
            Triple("Lower bound · missing", 4, "Target absent; insertion position 5."),
            Triple("Upper bound · missing", 4, "Target absent; insertion position 5."),
            Triple("Empty array", 1, "Target absent; insertion position 0."),
            Triple("Singleton", 2, "First 0, last 0.")
        )
        var current = cases.first().first
        for ((label, count, result) in cases) {
            if (label != current) {
                onNodeWithText("$current ▾").performClick()
                onNodeWithText(label).performClick()
                current = label
            }
            repeat(count - 1) { onNodeWithContentDescription("Next step").performClick() }
            onNode(hasText(result, substring = true) and hasAnyAncestor(hasTestTag("curriculum-details")), useUnmergedTree = true).assertIsDisplayed()
        }
    }

    @Test fun boundarySwitchesFromLongTraceToEmptyWhilePlaying() = runAndroidComposeUiTest<CurriculumTestActivity> {
        setContent { BoundarySearchVisualizationCard("Boundaries") }
        onNodeWithText("Open boundary search visualizer", substring = true).performClick()
        repeat(2) { onNodeWithContentDescription("Next step").performClick() }
        mainClock.autoAdvance = false
        onNodeWithContentDescription("Start playback").performClick()
        mainClock.advanceTimeBy(100)
        onNodeWithContentDescription("Pause playback").assertIsDisplayed()
        onNodeWithText("Lower bound · duplicates ▾").performClick()
        mainClock.advanceTimeBy(250)
        onNodeWithText("Empty array").performClick()
        mainClock.advanceTimeBy(250)
        mainClock.autoAdvance = true
        onNodeWithText("Empty array ▾").assertIsDisplayed()
        onNode(hasText("Target absent; insertion position 0.", substring = true) and hasAnyAncestor(hasTestTag("curriculum-details")), useUnmergedTree = true).assertIsDisplayed()
        val emptyScene = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        // Keep the colored labels, but prohibit long vertical strokes in an empty scene.
        val lowColor = androidx.compose.ui.graphics.Color(0xFF38BDF8)
        val highColor = androidx.compose.ui.graphics.Color(0xFF10B981)
        fun matchesMarker(pixel: androidx.compose.ui.graphics.Color, color: androidx.compose.ui.graphics.Color): Boolean =
            kotlin.math.abs(pixel.red - color.red) < 0.06f &&
                kotlin.math.abs(pixel.green - color.green) < 0.06f &&
                kotlin.math.abs(pixel.blue - color.blue) < 0.06f
        // A label alone occupies a short band; a pointer adds colored pixels well below it.
        // Cell fills can cover most of a stroke, so a long contiguous run is not required.
        fun markerSpan(pixels: androidx.compose.ui.graphics.PixelMap, color: androidx.compose.ui.graphics.Color): Int {
            var first = pixels.height
            var last = -1
            for (y in 0 until pixels.height) for (x in 0 until pixels.width) {
                if (matchesMarker(pixels[x, y], color)) {
                    first = minOf(first, y)
                    last = maxOf(last, y)
                }
            }
            return if (last < 0) 0 else last - first + 1
        }
        val emptyLowSpan = markerSpan(emptyScene, lowColor)
        val emptyHighSpan = markerSpan(emptyScene, highColor)
        assertTrue(emptyLowSpan > 0 && emptyHighSpan > 0, "empty array must retain both colored labels")
        val emptyLineThreshold = maxOf(8, emptyScene.height / 10)
        assertTrue(emptyLowSpan < emptyLineThreshold && emptyHighSpan < emptyLineThreshold,
            "empty array must not draw vertical Low/High pointer lines: low=$emptyLowSpan high=$emptyHighSpan threshold=$emptyLineThreshold")
        onNodeWithText("Empty array ▾").performClick()
        onNodeWithText("Lower bound · duplicates").performClick()
        onNodeWithText("Lower bound · duplicates ▾").assertIsDisplayed()
        waitForIdle()
        val nonemptyScene = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        val nonemptyLowSpan = markerSpan(nonemptyScene, lowColor)
        val nonemptyHighSpan = markerSpan(nonemptyScene, highColor)
        val nonemptyLineThreshold = maxOf(8, nonemptyScene.height / 10)
        assertTrue(nonemptyLowSpan >= nonemptyLineThreshold && nonemptyHighSpan >= nonemptyLineThreshold,
            "nonempty array must retain vertical pointer lines: low=$nonemptyLowSpan high=$nonemptyHighSpan threshold=$nonemptyLineThreshold")
        onNodeWithText("Lower bound · duplicates ▾").performClick()
        onNodeWithText("Singleton").performClick()
        onNodeWithContentDescription("Next step").performClick()
        onNode(hasText("First 0, last 0.", substring = true) and hasAnyAncestor(hasTestTag("curriculum-details")), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun primDisconnectedAndTieScenariosAreSelectable() = runAndroidComposeUiTest<CurriculumTestActivity> {
        setContent { PrimVisualizationCard("Prim") }
        onNodeWithText("Open Prim visualizer", substring = true).performClick()
        onNodeWithText("Default graph ▾").performClick()
        onNodeWithText("Disconnected vertex").performClick()
        repeat(3) { onNodeWithContentDescription("Next step").performClick() }
        onNodeWithText("No cut edge remains; the graph is disconnected.").assertIsDisplayed()
        onNodeWithText("Disconnected vertex ▾").performClick()
        onNodeWithText("Equal-weight ties").performClick()
        onNodeWithText("Choose A–B(1), the lightest edge crossing the visited cut.").assertIsDisplayed()
    }

    @Test fun boundaryPointersMoveAndResetToTheInitialSnapshot() = runAndroidComposeUiTest<CurriculumTestActivity> {
        mainClock.autoAdvance = false
        setContent { BoundarySearchVisualizationCard("Boundaries") }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open boundary search visualizer", substring = true).performClick()
        mainClock.advanceTimeBy(100)
        val initial = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        onNodeWithContentDescription("Next step").performClick()
        mainClock.advanceTimeBy(100)
        val moving = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        mainClock.advanceTimeBy(600)
        val arrived = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        assertTrue(moving.width == arrived.width && moving.height == arrived.height)
        assertTrue((0 until moving.height).any { y -> (0 until moving.width).any { x -> moving[x, y] != arrived[x, y] } },
            "boundary pointers should move during an interval update")
        onNodeWithContentDescription("Reset playback").performClick()
        mainClock.advanceTimeBy(100)
        val reset = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        assertTrue(initial.width == reset.width && initial.height == reset.height)
        assertTrue((0 until reset.height).all { y -> (0 until reset.width).all { x -> initial[x, y] == reset[x, y] } })
    }

    @Test fun primAcceptedEdgeUsesGraphFamilyMotion() = runAndroidComposeUiTest<CurriculumTestActivity> {
        mainClock.autoAdvance = false
        setContent { PrimVisualizationCard("Prim") }
        mainClock.advanceTimeBy(100)
        onNodeWithText("Open Prim visualizer", substring = true).performClick()
        mainClock.advanceTimeBy(700)
        onNodeWithContentDescription("Next step").performClick()
        mainClock.advanceTimeBy(100)
        val moving = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        mainClock.advanceTimeBy(800)
        val arrived = onNodeWithTag("curriculum-scene").captureToImage().toPixelMap()
        assertTrue(moving.width == arrived.width && moving.height == arrived.height)
        assertTrue((0 until moving.height).any { y -> (0 until moving.width).any { x -> moving[x, y] != arrived[x, y] } },
            "accepted Prim edge should visibly transition")
    }
}
