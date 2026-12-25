package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NaiveStringMatchingMotionTest {
    private val frames = BruteForceSceneBuilder.stringMatching(NaiveStringMatchingTrace.stepsForNaiveMatch())
    private val layout = BruteForceSceneLayout.calculate(frames)
    private val pairs = frames.zipWithNext().filter { (a, b) ->
        a.meta.alignmentStart != null && b.meta.alignmentStart != null && a.meta.alignmentStart != b.meta.alignmentStart
    }

    @Test fun realTraceShiftsOnlyBetweenConsecutiveAlignments() {
        assertEquals(2, pairs.size)
        assertEquals(listOf(NaivePatternShift(0, 1), NaivePatternShift(1, 2)), pairs.map { (a, b) -> naivePatternShift(a, b) })
        assertEquals(listOf(NaivePatternShift(1, 0), NaivePatternShift(2, 1)), pairs.map { (a, b) -> naivePatternShift(b, a) })
        frames.zipWithNext().filterNot { it in pairs }.forEach { (a, b) -> assertNull(naivePatternShift(a, b)) }
    }

    @Test fun exactEndpointsInBothDirections() {
        pairs.flatMap { (a, b) -> listOf(a to b, b to a) }.forEach { (a, b) ->
            val shift = assertNotNull(naivePatternShift(a, b))
            val start = BruteForceSceneLayout.patternCellBounds(a, layout)
            val end = BruteForceSceneLayout.patternCellBounds(b, layout)
            end.forEach { (i, cell) ->
                assertEquals(start.getValue(i).left, cell.left + shift.horizontalOffset(layout, 0f))
                assertEquals(cell.left, cell.left + shift.horizontalOffset(layout, 1f))
                assertEquals(start.getValue(i).top, cell.top)
            }
        }
    }

    @Test fun sampledMotionKeepsCellsAndIndicesWithinSceneWithoutOverlap() {
        pairs.flatMap { (a, b) -> listOf(a to b, b to a) }.forEach { (a, b) ->
            val shift = assertNotNull(naivePatternShift(a, b))
            val cells = BruteForceSceneLayout.patternCellBounds(b, layout)
            val indices = BruteForceSceneLayout.patternIndexBounds(b, layout)
            for (sample in 0..100) {
                val dx = shift.horizontalOffset(layout, sample / 100f)
                val moved = cells.values.map { it.copy(left = it.left + dx) }
                assertTrue((moved + indices.values.map { it.copy(left = it.left + dx) }).all {
                    it.left >= 0f && it.right <= layout.requiredSceneWidth && it.top >= 0f && it.bottom <= layout.requiredSceneHeight
                })
                assertTrue(moved.zipWithNext().all { (left, right) -> left.right <= right.left })
            }
        }
    }

    @Test fun comparisonsAreSuppressedUntilMotionCompletes() {
        val (a, b) = pairs.first()
        val shift = assertNotNull(naivePatternShift(a, b))
        for (i in 0..99) assertTrue(shift.isMoving(i / 100f))
        assertEquals(false, shift.isMoving(1f))
        assertTrue(b.meta.comparisonOffset != null)
        assertEquals(0f, shift.horizontalOffset(layout, 1f))
    }

    @Test fun initialTerminalNonAdjacentAndInvalidAlignmentsDoNotAnimate() {
        assertNull(naivePatternShift(null, frames.first()))
        assertNull(naivePatternShift(frames.first(), frames.last()))
        assertNull(naivePatternShift(frames.last(), frames[frames.lastIndex - 1]))
        assertNull(naivePatternShift(frames.first(), pairs.first().second))
        val (a, b) = pairs.first()
        assertNull(naivePatternShift(a, b.copy(meta = b.meta.copy(alignmentStart = -1))))
        assertNull(naivePatternShift(a, b.copy(meta = b.meta.copy(pattern = ""))))
        for ((text, pattern) in listOf("" to "A", "AB" to "", "A" to "ABA")) {
            val sequence = BruteForceSceneBuilder.stringMatching(NaiveStringMatchingTrace.stepsForNaiveMatch(text, pattern))
            sequence.zipWithNext().forEach { (before, after) -> assertNull(naivePatternShift(before, after)) }
        }
    }
}
