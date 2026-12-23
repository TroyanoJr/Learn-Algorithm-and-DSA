package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MergeSortFullPlaybackNavigationTest {
    @Test fun stableDetailsReserveFullSequenceAndMetadataOnlyWhenTheyFit() {
        val heights = MergeSortFullStableHeights(120f, 50f)
        assertTrue(mergeSortFullStableDetailsFit(212f, heights, 30f))
        assertFalse(mergeSortFullStableDetailsFit(211f, heights, 30f))
        assertFalse(mergeSortFullStableDetailsFit(500f, heights.copy(steps = Float.NaN), 30f))
    }

    @Test fun fullMergeSelectsTheFirstFittingCompleteCardMode() {
        val normal = MergeSortFullStableLayout(DetailsDensity.NORMAL, MergeSortFullStableHeights(120f, 50f), 30f)
        val normalInline = normal.copy(metadata = 16f, inlineMetadata = true)
        val compact = MergeSortFullStableLayout(DetailsDensity.COMPACT, MergeSortFullStableHeights(100f, 50f), 30f)
        val veryCompact = MergeSortFullStableLayout(DetailsDensity.VERY_COMPACT, MergeSortFullStableHeights(90f, 50f), 30f)
        val candidates = listOf(normal, normalInline, compact, veryCompact)
        assertEquals(normal, mergeSortFullFirstFitting(candidates.asSequence(), 212f, 6f))
        assertEquals(normalInline, mergeSortFullFirstFitting(candidates.asSequence(), 198f, 6f))
        assertEquals(compact, mergeSortFullFirstFitting(candidates.asSequence(), 192f, 6f))
        assertEquals(veryCompact, mergeSortFullFirstFitting(candidates.asSequence(), 182f, 6f))
        assertEquals(null, mergeSortFullFirstFitting(candidates.asSequence(), 181f, 6f))
    }
    @Test
    fun fullTraceNavigationVisitsEveryStateAndResetReturnsToStart() {
        val trace = MergeSortFullTrace.stepsForFullSort()
        val playback = createMergeSortFullPlaybackController(trace.size, 0)
        trace.indices.forEach { index ->
            assertEquals(index, playback.safeStepIndex)
            if (index < trace.lastIndex) playback.next()
        }
        assertTrue(playback.isCompleted)
        playback.previous()
        assertEquals(trace.lastIndex - 1, playback.safeStepIndex)
        playback.reset()
        assertEquals(0, playback.safeStepIndex)
        assertFalse(playback.isPlaying)
    }

    @Test
    fun shortExplanationUsesMeasuredHeightWhenAllMinimumRegionsFit() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 180f,
            preferredStepsHeightDp = 74f,
            minimumStepsHeightDp = 48f,
            currentOperationHeightDp = 34f,
            minimumMetadataHeightDp = 18f
        )

        assertEquals(74f, allocation.stepsHeightDp)
        assertEquals(34f, allocation.currentOperationHeightDp)
        assertEquals(18f, allocation.minimumMetadataHeightDp)
        assertFalse(allocation.useLocalScrollFallback)
        assertTrue(allocation.stepsHeightDp + allocation.currentOperationHeightDp + allocation.minimumMetadataHeightDp + 12f <= 180f)
    }

    @Test
    fun fullExplanationAndAllMeasuredMetadataFitAtTheirCombinedBoundary() {
        val exact = mergeSortFullDetailsAllocation(
            availableHeightDp = 222f,
            preferredStepsHeightDp = 120f,
            minimumStepsHeightDp = 60f,
            currentOperationHeightDp = 30f,
            minimumMetadataHeightDp = 60f
        )
        assertFalse(exact.useLocalScrollFallback)
        assertEquals(120f, exact.stepsHeightDp)
        assertEquals(60f, exact.minimumMetadataHeightDp)
        val short = mergeSortFullDetailsAllocation(221f, 120f, 60f, 30f, 60f)
        assertEquals(119f, short.stepsHeightDp)
    }

    @Test
    fun longMultilineExplanationGetsAnInternalViewportAndRetainsItsBeginning() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 140f,
            preferredStepsHeightDp = 260f,
            minimumStepsHeightDp = 54f,
            currentOperationHeightDp = 38f,
            minimumMetadataHeightDp = 18f
        )

        assertEquals(72f, allocation.stepsHeightDp)
        assertEquals(38f, allocation.currentOperationHeightDp)
        assertTrue(allocation.stepsHeightDp < 260f)
        assertTrue(allocation.stepsHeightDp >= 54f)
        assertFalse(allocation.useLocalScrollFallback)
        assertTrue(allocation.stepsHeightDp + allocation.currentOperationHeightDp + allocation.minimumMetadataHeightDp + 12f <= 140f)
    }

    @Test
    fun multilineCurrentOperationReservesItsCompleteMeasuredHeight() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 180f,
            preferredStepsHeightDp = 150f,
            minimumStepsHeightDp = 52f,
            currentOperationHeightDp = 78f,
            minimumMetadataHeightDp = 18f
        )

        assertEquals(72f, allocation.stepsHeightDp)
        assertEquals(78f, allocation.currentOperationHeightDp)
        assertTrue(allocation.stepsHeightDp + allocation.currentOperationHeightDp + allocation.minimumMetadataHeightDp + 12f <= 180f)
        assertTrue(allocation.stepsHeightDp >= 52f)
        assertFalse(allocation.useLocalScrollFallback)
    }

    @Test
    fun minimumStepsHeightIncludesHeaderAndTheBeginningOfItsExplanation() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 48f,
            preferredStepsHeightDp = 220f,
            minimumStepsHeightDp = 58f,
            currentOperationHeightDp = 34f,
            minimumMetadataHeightDp = 18f
        )

        assertEquals(58f, allocation.stepsHeightDp)
        assertTrue(allocation.stepsHeightDp > 0f)
        assertTrue(allocation.useLocalScrollFallback)
    }

    @Test
    fun currentOperationMinimumIsReservedBeforeLongStepsConsumeViewport() {
        val operationHeight = 44f
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 140f,
            preferredStepsHeightDp = 320f,
            minimumStepsHeightDp = 50f,
            currentOperationHeightDp = operationHeight,
            minimumMetadataHeightDp = 18f
        )

        assertEquals(operationHeight, allocation.currentOperationHeightDp)
        assertEquals(66f, allocation.stepsHeightDp)
        assertFalse(allocation.useLocalScrollFallback)
        assertTrue(allocation.stepsHeightDp + allocation.currentOperationHeightDp + allocation.minimumMetadataHeightDp + 12f <= 140f)
    }

    @Test
    fun insufficientPanelHeightUsesLocalScrollAndKeepsPrimaryRegionsTogetherWhenFeasible() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 98f,
            preferredStepsHeightDp = 260f,
            minimumStepsHeightDp = 44f,
            currentOperationHeightDp = 30f,
            minimumMetadataHeightDp = 18f
        )

        assertTrue(allocation.useLocalScrollFallback)
        assertEquals(62f, allocation.stepsHeightDp)
        assertTrue(allocation.stepsHeightDp + allocation.currentOperationHeightDp + 6f <= 98f)
        assertTrue(allocation.minimumMetadataHeightDp > 0f)
    }

    @Test
    fun physicallyInsufficientPanelKeepsBothPrimaryRegionsNonzeroAndMarksScrollFallback() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 40f,
            preferredStepsHeightDp = 180f,
            minimumStepsHeightDp = 52f,
            currentOperationHeightDp = 36f,
            minimumMetadataHeightDp = 18f
        )

        assertEquals(52f, allocation.stepsHeightDp)
        assertEquals(36f, allocation.currentOperationHeightDp)
        assertTrue(allocation.stepsHeightDp > 0f)
        assertTrue(allocation.currentOperationHeightDp > 0f)
        assertTrue(allocation.useLocalScrollFallback)
    }

    @Test
    fun increasedFontScaleMeasurementsKeepPrimarySectionsReadableAndBounded() {
        val scale = 1.4f
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 160f,
            preferredStepsHeightDp = 150f * scale,
            minimumStepsHeightDp = 60f * scale,
            currentOperationHeightDp = 36f * scale,
            minimumMetadataHeightDp = 16f * scale
        )

        assertTrue(allocation.stepsHeightDp >= 60f * scale)
        assertTrue(allocation.currentOperationHeightDp >= 36f * scale)
        assertTrue(allocation.useLocalScrollFallback)
        assertTrue(allocation.stepsHeightDp + allocation.currentOperationHeightDp + 6f <= 160f)
    }

    @Test
    fun allocationAccountsForBothSectionGapsAndUsesTheActualPanelHeight() {
        val allocation = mergeSortFullDetailsAllocation(
            availableHeightDp = 132f,
            preferredStepsHeightDp = 200f,
            minimumStepsHeightDp = 36f,
            currentOperationHeightDp = 34f,
            minimumMetadataHeightDp = 20f,
            sectionSpacingDp = 12f
        )

        assertEquals(54f, allocation.stepsHeightDp)
        assertFalse(allocation.useLocalScrollFallback)
        assertEquals(
            132f,
            allocation.stepsHeightDp + allocation.currentOperationHeightDp + allocation.minimumMetadataHeightDp + 24f,
            0.0001f
        )
    }

    @Test
    fun tinyOrInvalidAvailableHeightNeverCreatesZeroSizedMandatoryRegions() {
        listOf(0f, -20f, Float.NaN).forEach { availableHeight ->
            val allocation = mergeSortFullDetailsAllocation(
                availableHeightDp = availableHeight,
                preferredStepsHeightDp = 120f,
                minimumStepsHeightDp = 48f,
                currentOperationHeightDp = 32f,
                minimumMetadataHeightDp = 16f
            )
            assertTrue(allocation.stepsHeightDp >= 48f)
            assertTrue(allocation.currentOperationHeightDp >= 32f)
            assertTrue(allocation.useLocalScrollFallback)
        }
    }

}
