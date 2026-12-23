package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

class MultidimensionalArrayDetailsAllocationTest {
    @Test fun parentAndChildReserveIndependentSequenceMaxima() {
        fun text(value: Int) = VisualizerEssentialText(value.toString(), TextStyle())
        val sequence = listOf(
            listOf(10, 70, 2, 3, 10, 20).map(::text),
            listOf(10, 20, 2, 3, 10, 70).map(::text)
        )
        val measure: (String, TextStyle, Int) -> Int = { value, _, _ -> value.toInt() }
        val envelope = matrixMeasureDetailsEnvelope(sequence, 200, 4, measure)!!
        assertEquals(169L, envelope.total)
        assertEquals(4, envelope.operationGap)
        val requirements = VisualizerDetailsRequirements(sequence.first(), 0, 4, sequence,
            sequenceGroups = listOf(0..0, 1..3, 4..4, 5..5))
        val allocation = allocateVisualizerVerticalPanes(200, 300, 10, 1,
            VisualizerSceneRequirements(80, 80, 1f, false), requirements, measure)
        assertEquals(envelope.total.toInt(), allocation?.requiredDetailsHeightPx)
        val deficit = resolveVisualizerAllocation<VisualizerVerticalAllocation>(requirements, true, false,
            200, 150, measure) { null }
        assertEquals(VisualizerAllocationOutcome.InsufficientSpace(200, 150, 169, -1, emptyList()), deficit)
        assertNull(matrixMeasureDetailsEnvelope(sequence, 200, 4) { _, _, _ -> VISUALIZER_TEXT_WIDTH_OVERFLOW })
        assertNull(matrixMeasureDetailsEnvelope(sequence, 200, -1, measure))
    }

    @Test fun matrixTextStylesOverrideInheritedLineHeightWithoutChangingFontSizes() {
        val frames = MultidimensionalArraySceneBuilder.build(MultidimensionalArrayTrace.steps(MatrixScenario.ACCESS))
        val base = TextStyle(lineHeight = 24.sp, letterSpacing = 0.5.sp, fontWeight = FontWeight.Normal)
        val styles = matrixDetailsTexts(frames.first(), MatrixScenario.ACCESS, base).map { it.style }
        assertEquals(listOf(12.sp, 13.sp, 10.sp, 10.sp, 10.sp, 12.sp), styles.map { it.fontSize })
        assertEquals(listOf(15.sp, 17.sp, 13.sp, 13.sp, 13.sp, 16.sp), styles.map { it.lineHeight })
        assertEquals(listOf(FontWeight.Bold, FontWeight.Normal, FontWeight.Normal, FontWeight.Normal, FontWeight.Bold, FontWeight.Normal),
            styles.map { it.fontWeight })
        assertEquals(List(6) { 0.5.sp }, styles.map { it.letterSpacing })
    }
    @Test fun sceneSurplusNeverCutsIntoTheEstablishedFittedFootprint() {
        val scene = VisualizerSceneRequirements(300, 180, 1.25f, false)
        assertEquals(275, preferredDetailsWithoutSceneSurplus(500, 180, scene))
        assertEquals(300, preferredDetailsWithoutSceneSurplus(500, 300, scene))
        assertEquals(180, preferredDetailsWithoutSceneSurplus(500, 180, scene.copy(hasUserInteracted = true)))
        assertEquals(180, preferredDetailsWithoutSceneSurplus(200, 180, scene))
        assertEquals(180, preferredDetailsWithoutSceneSurplus(500, 180, scene.copy(automaticFitScale = Float.NaN)))
        assertEquals(319, preferredDetailsWithoutSceneSurplus(500, 180, scene.copy(heightPx = 181, automaticFitScale = 1f)))
        val text = listOf(VisualizerEssentialText("required", TextStyle()))
        val requirements = VisualizerDetailsRequirements(text, 0, 0, listOf(text))
        val allocation = allocateVisualizerVerticalPanes(500, 508, 8,
            preferredDetailsWithoutSceneSurplus(500, 180, scene), scene, requirements) { _, _, _ -> 40 }
        assertEquals(225, allocation?.visualHeightPx)
        assertEquals(275, allocation?.detailsHeightPx)
    }
    @Test fun reservesTheSameTallestExplanationForEveryStepWhenBothGroupsFit() {
        assertEquals(70, matrixStableExplanationHeight(120, listOf(40, 70, 50), listOf(30, 20, 45)))
        assertEquals(70, matrixStableExplanationHeight(115, listOf(40, 70, 50), listOf(30, 20, 45)))
        assertNull(matrixStableExplanationHeight(114, listOf(40, 70, 50), listOf(30, 20, 45)))
    }

    @Test fun rejectsIncompleteOrInvalidMeasurements() {
        assertNull(matrixStableExplanationHeight(100, emptyList(), emptyList()))
        assertNull(matrixStableExplanationHeight(100, listOf(10), listOf(10, 20)))
        assertNull(matrixStableExplanationHeight(100, listOf(Int.MAX_VALUE), listOf(10)))
        assertNull(matrixStableExplanationHeight(100, listOf(10), listOf(-1)))
    }
}
