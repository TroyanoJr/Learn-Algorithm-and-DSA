package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import kotlin.test.Test
import kotlin.test.assertEquals

class TreeDetailsTypographyTest {
    @Test fun secondaryLineHeightTracksItsOriginalFontSize() {
        assertEquals(14f, r2TreeSecondaryLineHeight(11.sp).value, 0.001f)
        assertEquals(14f * 10f / 11f, r2TreeSecondaryLineHeight(10.sp).value, 0.001f)
    }

    @Test fun spacingIncludesOnlyPresentGroups() {
        assertEquals(4, r2TreeExtraSpacingPx(4, false))
        assertEquals(8, r2TreeExtraSpacingPx(4, true))
        assertEquals(12, r2TreeExtraSpacingPx(6, true))
    }

    @Test fun envelopeReservesIndependentMaximaEvenWhenSecondaryEntriesAppear() {
        fun text(value: String) = VisualizerEssentialText(value, TextStyle.Default)
        val sequence = listOf(
            listOf("h", "long explanation", "op header", "op", "data").map(::text),
            listOf("h", "e", "op header", "long operation", "data", "successor").map(::text)
        )
        val sizes = mapOf("h" to 2, "long explanation" to 20, "e" to 3, "op header" to 2,
            "op" to 3, "long operation" to 16, "data" to 4, "successor" to 6)
        val envelope = measureR2TreeEnvelope(sequence, 100) { value, _, _ -> sizes.getValue(value) }!!
        assertEquals(22, envelope.stepsHeight)
        assertEquals(18, envelope.operationHeight)
        assertEquals(10, envelope.secondaryHeight)
        assertEquals(0, envelope.limitingSteps)
        assertEquals(1, envelope.limitingOperation)
        assertEquals(1, envelope.limitingSecondary)
        assertEquals(50L, envelope.contentHeight)
        assertEquals(null, measureR2TreeEnvelope(sequence, 100) { _, _, _ -> -1 })
    }
}
