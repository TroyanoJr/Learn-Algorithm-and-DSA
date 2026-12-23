package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import kotlin.test.Test
import kotlin.test.assertEquals

class TreeDetailsTypographyTest {
    @Test fun bstCompactPresentationOnlyChangesTheTwoAffectedScenarios() {
        BstComparisonScenario.entries.forEach { scenario ->
            val frames = BinaryTreeBstTrace.stepsForScenario(scenario)
            assertEquals(false, bstUseCompactScenario(scenario, 1f))
            assertEquals(false, bstUseCompactScenario(scenario, 1.3f))
            assertEquals(scenario != BstComparisonScenario.VALID_BST, bstUseCompactScenario(scenario, 1.5f))
            frames.forEach { frame ->
                val original = R2EssentialStep(frame.explanation, frame.badgeText, binaryTreeBstDetails(frame))
                assertEquals(original, binaryTreeBstEssentialStep(frame, false))
                if (scenario == BstComparisonScenario.VALID_BST) assertEquals(original, binaryTreeBstEssentialStep(frame, true))
            }
        }
        val invalid = BinaryTreeBstTrace.stepsForScenario(BstComparisonScenario.INVALID_BST_VIOLATION)
            .map { binaryTreeBstEssentialStep(it, true) }
        val violation = invalid.last()
        kotlin.test.assertTrue(violation.explanation.contains("root 5's right subtree") && violation.explanation.contains("4 < 5") && violation.explanation.contains("not a BST"))
        kotlin.test.assertTrue(violation.operation.contains("INVALID BST"))
        val skewed = BinaryTreeBstTrace.stepsForScenario(BstComparisonScenario.BALANCED_VS_SKEWED)
            .map { binaryTreeBstEssentialStep(it, true) }
        kotlin.test.assertTrue(skewed.first().explanation.contains("1,2,3,4,5") && skewed.first().explanation.contains("without balancing"))
        kotlin.test.assertTrue(skewed[1].explanation.contains("N−1 = 4") && skewed[1].explanation.contains("O(log N)") && skewed[1].explanation.contains("O(N)"))
        kotlin.test.assertTrue(skewed.last().explanation.contains("AVL/Red-Black rotations") && skewed.last().explanation.contains("O(log N)"))
        kotlin.test.assertTrue(skewed.all { step -> step.details.any { it.text.contains("1 → 2 → 3 → 4 → 5") } })
    }

    @Test fun enlargedProfilePreservesNormalAndIntermediateScale() {
        assertEquals(false, r2TreeUseCompactDetails(1f))
        assertEquals(false, r2TreeUseCompactDetails(1.3f))
        assertEquals(true, r2TreeUseCompactDetails(1.5f))
        assertEquals(true, r2TreeUseCompactDetails(2f))
        val item = R2EssentialStep("explanation", "operation", listOf(R2SecondaryDetail("data", androidx.compose.ui.graphics.Color.White)))
        val normal = r2TreeTextForStep(TextStyle.Default, 0, 1, item)
        val compact = r1DataStructureLines(TextStyle.Default, 0, 1, item, true)
        assertEquals(normal.map { it.text }, compact.map { it.text })
        assertEquals(listOf(11.sp, 11.sp, 10.sp, 11.sp, 10.sp), compact.map { it.style.fontSize })
        compact.zip(normal).forEach { (small, original) ->
            kotlin.test.assertTrue(small.style.fontSize.value * 1.5f > original.style.fontSize.value)
        }
    }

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
        val natural = measureR2TreeEnvelope(sequence, 100, naturalGapPx = 2) { value, _, _ -> sizes.getValue(value) }!!
        // Frame 0: 22 + 5 + 4 + 8 = 39; frame 1: 5 + 18 + 10 + 10 = 43.
        assertEquals(43L, natural.contentHeight)
        assertEquals(null, measureR2TreeEnvelope(sequence, 100, naturalGapPx = -1) { _, _, _ -> 1 })
        assertEquals(null, measureR2TreeEnvelope(sequence, 100) { _, _, _ -> -1 })
    }
}
