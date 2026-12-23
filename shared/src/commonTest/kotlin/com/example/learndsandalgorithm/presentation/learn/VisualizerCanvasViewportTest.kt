package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisualizerCanvasViewportTest {
    @Test
    fun fractionalKnapsackRoundedFitDoesNotEnterOverflowClamp() {
        listOf(VisualizerCanvasVerticalAlignment.CENTER, VisualizerCanvasVerticalAlignment.TOP).forEach { alignment ->
            val state = VisualizerCanvasState(verticalAlignment = alignment, topInsetPx = 12f)
            state.updateViewportSize(IntSize(240, 224))
            state.updateContentSize(IntSize(240, 392))
            assertEquals(224f / 392f, state.scale)
            assertEquals(0f, state.translationX)
            assertEquals(0f, state.translationY)
            val visualTop = state.initialY - (392f * state.scale - 392f) / 2f
            assertEquals(0f, visualTop, 0.0001f)
            state.applyClampedTranslation(0f, 0f)
            assertEquals(0f, state.translationY)
        }
        // The same rounded boundary can occur on the horizontal axis.
        val horizontal = VisualizerCanvasState()
        horizontal.updateViewportSize(IntSize(224, 240))
        horizontal.updateContentSize(IntSize(392, 240))
        assertEquals(224f / 392f, horizontal.scale)
        assertEquals(0f, horizontal.translationX)
        assertEquals(0f, horizontal.translationY)
    }

    @Test
    fun fitBoundaryAndGenuineOverflowRemainDistinctThroughPanZoomAndReset() {
        assertFalse(visualizerScaledContentOverflows(392f, 196f, 0.5f))
        assertFalse(visualizerScaledContentOverflows(392f, 224f, 224f / 392f))
        val nextScale = Float.fromBits((224f / 392f).toBits() + 1)
        assertTrue(visualizerScaledContentOverflows(392f, 224f, nextScale))
        assertTrue(visualizerScaledContentOverflows(392f, 224f, 0.6f))
        val state = VisualizerCanvasState()
        state.updateViewportSize(IntSize(240, 224))
        state.updateContentSize(IntSize(240, 392))
        val fit = state.scale
        val centroid = Offset(120f, 112f)
        state.onTransform(2f, Offset.Zero, centroid)
        assertTrue(state.scale > fit)
        state.onTransform(1f, Offset(0f, -10000f), centroid)
        val bottomPanTop = state.initialY - (392f * state.scale - 392f) / 2f + state.translationY
        assertTrue(bottomPanTop <= 0f && bottomPanTop + 392f * state.scale >= 224f - 0.001f)
        state.onTransform(1f, Offset(0f, 20000f), centroid)
        val topPanTop = state.initialY - (392f * state.scale - 392f) / 2f + state.translationY
        assertEquals(0f, topPanTop, 0.001f)
        state.reset()
        assertEquals(fit, state.scale)
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
        assertFalse(state.hasUserInteracted)
    }

    @Test
    fun previousFractionalSceneHeightStillAutoFits() {
        val state = VisualizerCanvasState()
        state.updateViewportSize(IntSize(240, 224))
        state.updateContentSize(IntSize(240, 396))
        assertEquals(224f / 396f, state.scale)
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
    }

    @Test
    fun actualChildChangesDetermineFitWithoutApplyingASequenceEnvelope() {
        val state = VisualizerCanvasState()
        state.updateViewportSize(IntSize(200, 160))
        state.updateContentSize(IntSize(100, 80))
        assertEquals(1f, state.scale)
        assertNull(visualizerActualChildSceneReport(IntSize(300, 200), state.contentSize, state.viewportSize, state.autoFitScale, false))
        state.updateContentSize(IntSize(300, 200))
        assertEquals(2f / 3f, state.scale, 0.001f)
        assertEquals(IntSize(300, 200), state.contentSize)
    }
    @Test
    fun sequenceEnvelopeKeepsViewportStateAcrossDifferentFrameSizes() {
        val envelope = IntSize(300, 200)
        val state = VisualizerCanvasState()
        state.updateViewportSize(IntSize(200, 160))
        state.updateContentSize(visualizerPaddedSceneSize(IntSize(80, 70), envelope))
        assertEquals(2f / 3f, state.scale, 0.001f)
        state.onTransform(2f, Offset(-20f, -10f), Offset(100f, 80f))
        val scale = state.scale
        val x = state.translationX
        val y = state.translationY
        state.updateContentSize(visualizerPaddedSceneSize(IntSize(250, 150), envelope))
        assertEquals(scale, state.scale)
        assertEquals(x, state.translationX)
        assertEquals(y, state.translationY)
        assertEquals(IntSize(301, 200), visualizerPaddedSceneSize(IntSize(301, 100), envelope))
        assertNull(visualizerSequenceSceneReport(envelope, IntSize(301, 200), IntSize(200, 160), scale, true))
    }

    @Test
    fun adaptiveFitEnlargesOnlyWhenBothDimensionsAllowAndDefaultRemainsOne() {
        val cases = listOf(
            Triple(IntSize(400, 300), IntSize(200, 150), 1.25f),
            Triple(IntSize(220, 400), IntSize(200, 150), 1.1f),
            Triple(IntSize(400, 180), IntSize(200, 150), 1.2f),
            Triple(IntSize(400, 120), IntSize(200, 150), 0.8f),
            Triple(IntSize(200, 200), IntSize(1000, 1000), 0.2f)
        )
        cases.forEach { (viewport, content, expected) ->
            val state = VisualizerCanvasState(autoFitMaxScale = 1.25f)
            state.updateViewportSize(viewport)
            state.updateContentSize(content)
            assertEquals(expected, state.scale, 0.001f)
            assertTrue(content.width * state.scale <= viewport.width + 0.001f)
            assertTrue(content.height * state.scale <= viewport.height + 0.001f)
        }
        val default = VisualizerCanvasState()
        default.updateViewportSize(IntSize(400, 300))
        default.updateContentSize(IntSize(200, 150))
        assertEquals(1f, default.scale)
        val legacyManualCap = VisualizerCanvasState(maxScale = 0.8f)
        legacyManualCap.updateViewportSize(IntSize(400, 300))
        legacyManualCap.updateContentSize(IntSize(200, 150))
        assertEquals(0.8f, legacyManualCap.scale)
    }

    @Test
    fun adaptiveFitRecalculatesBeforeInteractionAndResetUsesLatestDimensions() {
        val state = VisualizerCanvasState(autoFitMaxScale = 1.25f)
        state.updateViewportSize(IntSize(400, 300))
        state.updateContentSize(IntSize(200, 150))
        assertEquals(1.25f, state.scale)
        state.updateContentSize(IntSize(400, 200))
        assertEquals(1f, state.scale)
        state.updateViewportSize(IntSize(300, 300))
        assertEquals(0.75f, state.scale)
        state.onTransform(2f, Offset(-20f, 0f), Offset(150f, 150f))
        val manual = state.scale
        state.updateContentSize(IntSize(600, 200))
        assertEquals(manual, state.scale)
        state.reset()
        assertEquals(0.5f, state.scale)
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
        assertFalse(state.hasUserInteracted)
    }

    @Test
    fun adaptiveFitRespectsAlignmentAndIsIndependentOfManualMaximum() {
        listOf(VisualizerCanvasVerticalAlignment.CENTER, VisualizerCanvasVerticalAlignment.TOP).forEach { alignment ->
            val state = VisualizerCanvasState(maxScale = 1f, verticalAlignment = alignment, topInsetPx = 12f, autoFitMaxScale = 1.25f)
            state.updateViewportSize(IntSize(400, 300))
            state.updateContentSize(IntSize(200, 150))
            assertEquals(1.25f, state.scale)
            val visualTop = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f
            assertEquals(if (alignment == VisualizerCanvasVerticalAlignment.TOP) 12f else 56.25f, visualTop, 0.001f)
            assertTrue(visualTop >= 0f && visualTop + state.contentSize.height * state.scale <= state.viewportSize.height)
            state.onTransform(1f, Offset(10f, 10f), Offset(200f, 150f))
            assertEquals(1.25f, state.scale)
            state.reset()
            assertEquals(1.25f, state.scale)
        }
    }

    @Test
    fun invalidCapsAndDimensionsAreSafeAndNaturalModeDoesNotEnlarge() {
        listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 0f).forEach { cap ->
            val state = VisualizerCanvasState(autoFitMaxScale = cap)
            state.updateViewportSize(IntSize(400, 300))
            state.updateContentSize(IntSize(200, 150))
            assertEquals(1f, state.scale)
        }
        val missing = VisualizerCanvasState(autoFitMaxScale = 1.25f)
        missing.updateViewportSize(IntSize.Zero)
        missing.updateContentSize(IntSize(200, 150))
        assertEquals(1f, missing.calculateFitScale())
        missing.reset()
        assertEquals(1f, missing.scale)
        missing.updateViewportSize(IntSize(-1, 300))
        assertEquals(1f, missing.calculateFitScale())
        val natural = VisualizerCanvasState(initialScale = 0.8f, initialScaleMode = VisualizerCanvasInitialScale.NATURAL, autoFitMaxScale = 1.25f)
        natural.updateViewportSize(IntSize(400, 300))
        natural.updateContentSize(IntSize(200, 150))
        assertEquals(0.8f, natural.scale)
        natural.reset()
        assertEquals(0.8f, natural.scale)
    }

    @Test
    fun adaptiveFitBelowManualMinimumSurvivesPanZoomAndReset() {
        val state = VisualizerCanvasState(minScale = 0.5f, autoFitMaxScale = 1.25f)
        state.updateViewportSize(IntSize(200, 200))
        state.updateContentSize(IntSize(1000, 1000))
        assertEquals(0.2f, state.scale, 0.001f)
        state.onTransform(1f, Offset(10f, 0f), Offset(100f, 100f))
        assertEquals(0.2f, state.scale, 0.001f)
        state.onTransform(2f, Offset.Zero, Offset(100f, 100f))
        state.onTransform(0.1f, Offset.Zero, Offset(100f, 100f))
        assertEquals(0.2f, state.scale, 0.001f)
        state.reset()
        assertEquals(0.2f, state.scale, 0.001f)
    }

    @Test
    fun adaptiveZoomKeepsCentroidAndClampsPanThenResets() {
        val state = VisualizerCanvasState(autoFitMaxScale = 1.25f)
        state.updateViewportSize(IntSize(400, 300))
        state.updateContentSize(IntSize(200, 150))
        val centroid = Offset(200f, 150f)
        val oldTop = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f + state.translationY
        val point = (centroid.y - oldTop) / state.scale
        state.onTransform(2f, Offset.Zero, centroid)
        val newTop = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f + state.translationY
        assertEquals(point, (centroid.y - newTop) / state.scale, 0.01f)
        state.onTransform(1f, Offset(-5000f, -5000f), centroid)
        val topAfterPan = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f + state.translationY
        assertTrue(topAfterPan <= 0f && topAfterPan + state.contentSize.height * state.scale >= state.viewportSize.height)
        state.reset()
        assertEquals(1.25f, state.scale)
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
    }

    @Test
    fun scrollingGestureStillPansOnlyItsEnabledAxisWithoutZoom() {
        val state = VisualizerCanvasState(initialScaleMode = VisualizerCanvasInitialScale.NATURAL, autoFitMaxScale = 1.25f)
        state.updateViewportSize(IntSize(200, 100))
        state.updateContentSize(IntSize(600, 100))
        state.onTransform(2f, Offset(-50f, -30f), Offset(100f, 50f), allowZoom = false, allowPanX = true, allowPanY = false)
        assertEquals(1f, state.scale)
        assertEquals(-50f, state.translationX)
        assertEquals(0f, state.translationY)
        state.reset()
        assertEquals(0f, state.translationX)
    }

    @Test
    fun optedInR1SceneSizesBenefitOnlyWhenSpacePermits() {
        val matrix = MultidimensionalArraySceneLayout.calculate()
        val steps = DoublyLinkedListTrace.steps("FORWARD")
        val doubly = DoublyLinkedListSceneLayout.calculate(DoublyLinkedListSceneBuilder.build(steps).first(), DoublyLinkedListSceneLayout.slots(steps))
        val stack = StackSceneLayout.calculate(maxDepth = 2, includeEmptyState = true)
        listOf(matrix.width to matrix.height, doubly.width to doubly.height, stack.requiredSceneWidth to stack.requiredSceneHeight).forEach { (width, height) ->
            val state = VisualizerCanvasState(autoFitMaxScale = 1.25f)
            state.updateViewportSize(IntSize(460, 320))
            state.updateContentSize(IntSize(width.toInt(), height.toInt()))
            assertEquals(1.25f, state.scale, 0.001f)
            assertTrue(width * state.scale <= 460f && height * state.scale <= 320f)
            state.updateViewportSize(IntSize(200, 100))
            assertTrue(state.scale <= 1f)
            assertTrue(width * state.scale <= 200f + 0.01f && height * state.scale <= 100f + 0.01f)
        }
    }

    @Test
    fun activityTimelineAutoFitsEverySnapshotAtLargestProportionalScale() {
        val viewports = listOf(360 to 224, 460 to 320, 400 to 260)
        val snapshots = ActivitySelectionTrace.createTrace()

        viewports.forEach { (width, height) ->
            var expectedScale: Float? = null
            snapshots.forEach { snapshot ->
                val scene = ActivitySelectionSceneBuilder.build(snapshot, width.toFloat(), height.toFloat())
                val state = VisualizerCanvasState(initialScaleMode = VisualizerCanvasInitialScale.AUTO_FIT)
                state.updateViewportSize(IntSize(width, height))
                state.updateContentSize(IntSize(scene.width.toInt(), scene.height.toInt()))
                val expected = minOf(width / scene.width, height / scene.height, 1f)

                assertEquals(expected, state.scale, 0.001f)
                assertEquals(0f, state.translationX)
                assertEquals(0f, state.translationY)
                assertTrue(scene.width * state.scale <= width + 0.001f)
                assertTrue(scene.height * state.scale <= height + 0.001f)
                if (expectedScale == null) expectedScale = state.scale
                assertEquals(expectedScale!!, state.scale, 0.001f)
            }
        }

        val short = ActivitySelectionSceneBuilder.build(snapshots.first(), 360f, 224f)
        assertEquals(215f, short.height)
        assertEquals(1f, minOf(360f / short.width, 224f / short.height, 1f))

        val zoomScene = ActivitySelectionSceneBuilder.build(snapshots.first(), 400f, 260f)
        val zoomState = VisualizerCanvasState(initialScaleMode = VisualizerCanvasInitialScale.AUTO_FIT)
        zoomState.updateViewportSize(IntSize(400, 260))
        zoomState.updateContentSize(IntSize(zoomScene.width.toInt(), zoomScene.height.toInt()))
        val fitScale = minOf(400f / zoomScene.width, 260f / zoomScene.height, 1f)
        assertEquals(fitScale, zoomState.scale, 0.001f)
        zoomState.onTransform(2f, Offset(0f, -1000f), Offset(200f, 130f))
        assertTrue(zoomState.scale > fitScale)
        assertTrue(zoomState.translationY < 0f)
        zoomState.reset()
        assertEquals(fitScale, zoomState.scale, 0.001f)
        assertEquals(0f, zoomState.translationX)
        assertEquals(0f, zoomState.translationY)
    }

    @Test
    fun naturalScaleRemainsStableAcrossMeasurementUpdatesAndDefaultStillFits() {
        val scene = ActivitySelectionSceneBuilder.build(ActivitySelectionTrace.createTrace().first(), 460f, 320f)
        assertEquals(314f, scene.height)
        val natural = VisualizerCanvasState(initialScaleMode = VisualizerCanvasInitialScale.NATURAL)
        natural.updateViewportSize(IntSize(460, 320))
        natural.updateContentSize(IntSize(460, 314))
        assertEquals(1f, natural.scale)
        assertEquals(0f, natural.translationY)
        natural.updateViewportSize(IntSize(360, 224))
        natural.updateContentSize(IntSize(360, 314))
        assertEquals(1f, natural.scale)
        natural.onTransform(1f, Offset(0f, -50f), Offset(180f, 112f))
        assertEquals(-50f, natural.translationY)
        natural.updateContentSize(IntSize(360, 300))
        assertEquals(1f, natural.scale)
        assertEquals(-50f, natural.translationY)
        natural.updateViewportSize(IntSize(460, 320))
        assertEquals(0f, natural.translationY)

        val default = VisualizerCanvasState()
        default.updateViewportSize(IntSize(360, 224))
        default.updateContentSize(IntSize(360, 314))
        assertEquals(224f / 314f, default.scale, 0.001f)
        default.onTransform(2f, Offset.Zero, Offset(180f, 112f))
        default.reset()
        assertEquals(224f / 314f, default.scale, 0.001f)
    }

    @Test
    fun centerPlacementRemainsCenteredAndTopUsesInsetAtScaleOneAndFitScale() {
        val center = VisualizerCanvasState()
        center.viewportSize = IntSize(400, 300)
        center.contentSize = IntSize(200, 150)
        assertEquals(75f, center.initialY)

        val top = VisualizerCanvasState(verticalAlignment = VisualizerCanvasVerticalAlignment.TOP, topInsetPx = 12f)
        top.viewportSize = IntSize(400, 300)
        top.contentSize = IntSize(200, 150)
        assertEquals(12f, top.initialY)

        val fit = VisualizerCanvasState(verticalAlignment = VisualizerCanvasVerticalAlignment.TOP, topInsetPx = 12f)
        fit.viewportSize = IntSize(400, 400)
        fit.contentSize = IntSize(600, 500)
        val visualTop = fit.initialY - (fit.contentSize.height * fit.scale - fit.contentSize.height) / 2f
        assertEquals(12f, visualTop, 0.001f)
        assertTrue(fit.contentSize.height * fit.scale + visualTop <= fit.viewportSize.height)
    }

    @Test
    fun topResetAndZoomKeepGestureCentroidAndClampPan() {
        val state = VisualizerCanvasState(verticalAlignment = VisualizerCanvasVerticalAlignment.TOP, topInsetPx = 12f)
        state.viewportSize = IntSize(400, 400)
        state.contentSize = IntSize(600, 500)
        val centroid = Offset(200f, 120f)
        val beforeOrigin = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f + state.translationY
        val contentPoint = (centroid.y - beforeOrigin) / state.scale
        state.onTransform(2f, Offset.Zero, centroid)
        val afterOrigin = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f + state.translationY
        assertEquals(contentPoint, (centroid.y - afterOrigin) / state.scale, 0.01f)
        state.onTransform(1f, Offset(0f, -5000f), centroid)
        assertTrue(state.translationY >= -1000f)
        state.reset()
        val resetTop = state.initialY - (state.contentSize.height * state.scale - state.contentSize.height) / 2f
        assertEquals(12f, resetTop, 0.001f)
    }

    @Test
    fun testInitialState() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        assertEquals(1.0f, state.scale)
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
    }

    @Test
    fun testScaleClamping() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(400, 300)
        state.contentSize = IntSize(400, 300) // Content matches viewport -> initial scale 1.0f

        // Zoom in beyond maxScale
        state.onTransform(zoomFactor = 5.0f, panChange = Offset.Zero, centroid = Offset(200f, 150f))
        assertEquals(3.5f, state.scale)

        // Zoom out below minScale
        state.onTransform(zoomFactor = 0.05f, panChange = Offset.Zero, centroid = Offset(200f, 150f))
        assertEquals(0.5f, state.scale)
    }

    @Test
    fun testTranslationClampingWhenContentFitsViewport() {
        val state = VisualizerCanvasState(initialScale = 1.0f)
        state.viewportSize = IntSize(400, 300)
        state.contentSize = IntSize(200, 150) // Fits inside viewport

        // Pan attempt
        state.onTransform(zoomFactor = 1.0f, panChange = Offset(100f, 100f), centroid = Offset(200f, 150f))
        // Should remain centered at 0 translation because content fits viewport
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
    }

    @Test
    fun testTranslationClampingWhenContentExceedsViewport() {
        val state = VisualizerCanvasState(initialScale = 1.0f)
        state.viewportSize = IntSize(400, 300)
        state.contentSize = IntSize(600, 500) // Content > Viewport (auto-fit scales to 0.6f)

        // Zoom in so content exceeds viewport at scale > 1.0f
        state.onTransform(zoomFactor = 2.0f, panChange = Offset.Zero, centroid = Offset(200f, 150f))

        // Test clamping with scaled content > viewport
        state.onTransform(zoomFactor = 1.0f, panChange = Offset(-500f, -500f), centroid = Offset(200f, 150f))
        assertEquals(-260.0f, state.translationX, 0.001f)

        // Positive pan clamped to maxTx (60.0f)
        state.onTransform(zoomFactor = 1.0f, panChange = Offset(1000f, 1000f), centroid = Offset(200f, 150f))
        assertEquals(60.0f, state.translationX, 0.001f)
    }

    @Test
    fun testResetRestoresInitialState() {
        val state = VisualizerCanvasState(initialScale = 1.0f)
        state.viewportSize = IntSize(400, 300)
        state.contentSize = IntSize(400, 300)

        state.onTransform(zoomFactor = 2.0f, panChange = Offset(-50f, -50f), centroid = Offset(200f, 150f))
        assertTrue(state.scale != state.calculateFitScale() || state.translationX != 0f)

        state.reset()
        assertEquals(state.calculateFitScale(), state.scale)
        assertEquals(0f, state.translationX)
        assertEquals(0f, state.translationY)
    }

    @Test
    fun testInitialFitBelowMinScale() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(200, 200)
        state.contentSize = IntSize(1000, 1000)

        // Expected fitScale = min(200/1000, 200/1000, 1.0) = 0.2f
        assertEquals(0.2f, state.scale, 0.001f)
    }

    @Test
    fun testRecalculateFitWhenContentChangesBeforeInteraction() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(400, 400)
        state.contentSize = IntSize(400, 400)
        assertEquals(1.0f, state.scale, 0.001f)

        // Change content dimensions before manual interaction -> scale should recalculate
        state.contentSize = IntSize(800, 800)
        assertEquals(0.5f, state.scale, 0.001f)
    }

    @Test
    fun testRecalculateFitWhenViewportChangesBeforeInteraction() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(400, 400)
        state.contentSize = IntSize(800, 800)
        assertEquals(0.5f, state.scale, 0.001f)

        // Reduce viewport dimensions before manual interaction -> scale should recalculate
        state.viewportSize = IntSize(200, 200)
        assertEquals(0.25f, state.scale, 0.001f)
    }

    @Test
    fun testPreserveManualZoomWhenContentChangesAfterInteraction() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(400, 400)
        state.contentSize = IntSize(800, 800)
        assertEquals(0.5f, state.scale, 0.001f)

        // Manual user interaction
        state.onTransform(zoomFactor = 2.0f, panChange = Offset.Zero, centroid = Offset(200f, 200f))
        val manScale = state.scale
        assertTrue(manScale > 0.5f)

        // Change content dimensions after manual interaction -> scale must be preserved
        state.contentSize = IntSize(1000, 1000)
        assertEquals(manScale, state.scale, 0.001f)
    }

    @Test
    fun testResetRestoresFitScaleBelowMinimum() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(200, 200)
        state.contentSize = IntSize(1000, 1000)
        assertEquals(0.2f, state.scale, 0.001f)

        // Zoom in manually
        state.onTransform(zoomFactor = 3.0f, panChange = Offset.Zero, centroid = Offset(100f, 100f))
        assertTrue(state.scale > 0.2f)

        // Reset -> should restore automatic fit scale 0.2f (below minScale 0.5f)
        state.reset()
        assertEquals(0.2f, state.scale, 0.001f)
        assertFalse(state.hasUserInteracted)
    }

    @Test
    fun testPanDoesNotIncreaseScaleBelowMinScale() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(200, 200)
        state.contentSize = IntSize(1000, 1000)
        assertEquals(0.2f, state.scale, 0.001f)

        // Execute a pan gesture with zoomFactor = 1.0f
        state.onTransform(zoomFactor = 1.0f, panChange = Offset(10f, 10f), centroid = Offset(100f, 100f))
        // Assert scale remains 0.2f (not forced to minScale 0.5f)
        assertEquals(0.2f, state.scale, 0.001f)
    }

    @Test
    fun testManualZoomCanReturnToAutoFitBelowMinScale() {
        val state = VisualizerCanvasState(initialScale = 1.0f, minScale = 0.5f, maxScale = 3.5f)
        state.viewportSize = IntSize(200, 200)
        state.contentSize = IntSize(1000, 1000)
        assertEquals(0.2f, state.scale, 0.001f)

        // Zoom in above 0.2f
        state.onTransform(zoomFactor = 2.0f, panChange = Offset.Zero, centroid = Offset(100f, 100f))
        assertEquals(0.4f, state.scale, 0.001f)

        // Zoom out sufficiently
        state.onTransform(zoomFactor = 0.1f, panChange = Offset.Zero, centroid = Offset(100f, 100f))
        // Assert scale returns to autoFitScale 0.2f (not clamped at minScale 0.5f)
        assertEquals(0.2f, state.scale, 0.001f)
    }
}
