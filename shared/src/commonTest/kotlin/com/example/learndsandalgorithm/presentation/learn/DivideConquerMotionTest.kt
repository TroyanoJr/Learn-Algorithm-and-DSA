package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DivideConquerMotionTest {
    private fun frames(left: List<Int> = listOf(1, 4, 7), right: List<Int> = listOf(2, 5, 8)) =
        MergeSortFundamentalsSceneBuilder.build(MergeSortFundamentalsTrace.stepsForMerge(left, right))

    private fun overlaps(a: Rect2D, b: Rect2D): Boolean =
        a.left < b.right - 0.001f && a.right > b.left + 0.001f && a.top < b.bottom - 0.001f && a.bottom > b.top + 0.001f

    @Test fun onlyAdjacentActualWritesAnimateIncludingFlush() {
        val frames = frames()
        val layout = MergeSortFundamentalsSceneLayout.calculate(frames)
        val writes = frames.zipWithNext().mapNotNull { (a, b) -> mergeFundamentalsTransfer(a, b, layout) }
        assertEquals(listOf(1, 2, 4, 5, 7, 8), writes.map { it.value })
        assertEquals((0..5).toList(), writes.map { it.destinationIndex })
        assertTrue(writes.any { it.after.step.event == MergeStepEvent.FLUSH_REMAINING })
        for ((a, b) in frames.zipWithNext()) {
            assertEquals(b.step.k == a.step.k + 1, mergeFundamentalsTransfer(a, b, layout) != null)
            assertEquals(b.step.k == a.step.k + 1, mergeFundamentalsTransfer(b, a, layout) != null)
        }
        assertNull(mergeFundamentalsTransfer(null, frames.first(), layout))
        assertNull(mergeFundamentalsTransfer(frames.last(), frames.first(), layout))
        assertNull(mergeFundamentalsTransfer(frames[2], frames[2], layout))
    }

    @Test fun arrivalAndReverseUseExactOriginalCellCenters() {
        val frames = frames()
        val layout = MergeSortFundamentalsSceneLayout.calculate(frames)
        for ((a, b) in frames.zipWithNext()) {
            val move = mergeFundamentalsTransfer(a, b, layout) ?: continue
            val back = assertNotNull(mergeFundamentalsTransfer(b, a, layout))
            val source = if (move.origin.source == MergeSource.LEFT) layout.leftCellBounds else layout.rightCellBounds
            val start = source.getValue(move.origin.index).center
            val finish = layout.outputCellBounds.getValue(move.destinationIndex).center
            for ((p, expected) in listOf(move.carrierBounds(0f).center to start, move.carrierBounds(1f).center to finish,
                back.carrierBounds(0f).center to finish, back.carrierBounds(1f).center to start)) {
                assertTrue(abs(p.x - expected.x) < 0.001f && abs(p.y - expected.y) < 0.001f)
            }
            for (i in 0..100) {
                val forward = move.carrierBounds(i / 100f)
                val reverse = back.carrierBounds(1f - i / 100f)
                assertTrue(abs(forward.left - reverse.left) < 0.001f && abs(forward.top - reverse.top) < 0.001f)
            }
        }
    }

    @Test fun carrierDoesNotIntersectUnrelatedCellsOrLabels() {
        val cases = listOf(listOf(1, 4, 7) to listOf(2, 5, 8), listOf(1, 2, 2) to listOf(2, 3),
            emptyList<Int>() to listOf(1, 2), listOf(-5, 0, 12) to listOf(-3, 7),
            listOf(Int.MIN_VALUE, -1, 0, Int.MAX_VALUE) to listOf(-2))
        for ((left, right) in cases) {
            val frames = frames(left, right)
            val layout = MergeSortFundamentalsSceneLayout.calculate(frames)
            for ((a, b) in frames.zipWithNext()) {
                val move = mergeFundamentalsTransfer(a, b, layout) ?: continue
                val occupied = layout.leftCellBounds.filterKeys { move.origin.source != MergeSource.LEFT || it != move.origin.index }.values +
                    layout.rightCellBounds.filterKeys { move.origin.source != MergeSource.RIGHT || it != move.origin.index }.values +
                    layout.outputCellBounds.filterKeys { it != move.destinationIndex }.values +
                    layout.outputMarkerBounds.values + listOf(layout.headerBounds, layout.comparisonBounds, layout.leftLabelBounds,
                    layout.rightLabelBounds, layout.outputLabelBounds) + listOfNotNull(layout.emptyLeftBounds, layout.emptyRightBounds)
                for (i in 0..400) {
                    val box = move.carrierBounds(i / 400f)
                    val painted = Rect2D(box.left - 0.4f, box.top - 0.4f, box.width + 0.8f, box.height + 0.8f)
                    assertTrue(painted.left >= 0f && painted.top >= 0f && painted.right <= layout.requiredSceneWidth && painted.bottom <= layout.requiredSceneHeight)
                    assertTrue(occupied.none { overlaps(painted, it) }, "Transfer ${move.origin} to ${move.destinationIndex}, sample $i: $painted intersects ${occupied.firstOrNull { overlaps(painted, it) }}")
                }
            }
        }
    }

    @Test fun pendingOutputAndPointersMatchPreWriteSnapshotAndStableOrigins() {
        val frames = frames(listOf(1, 2, 2), listOf(2, 2, 3))
        val layout = MergeSortFundamentalsSceneLayout.calculate(frames)
        val transfers = frames.zipWithNext().mapNotNull { (a, b) -> mergeFundamentalsTransfer(a, b, layout) }
        assertEquals(listOf(MergeElementOrigin(MergeSource.LEFT, 1), MergeElementOrigin(MergeSource.LEFT, 2),
            MergeElementOrigin(MergeSource.RIGHT, 0), MergeElementOrigin(MergeSource.RIGHT, 1)), transfers.filter { it.value == 2 }.map { it.origin })
        for (move in transfers) {
            val before = move.before.step
            val after = move.after.step
            val indicator = move.indicatorStep(after)
            assertEquals(before.k, indicator.k)
            assertEquals(before.i, indicator.i)
            assertEquals(before.j, indicator.j)
            assertEquals(before.outputOrigins, indicator.outputOrigins)
            assertEquals(after.selectedOrigin, indicator.selectedOrigin)
            assertEquals(after.destinationIndex, indicator.destinationIndex)
            assertEquals(before.outputOrigins + move.origin, after.outputOrigins)
        }
    }

    @Test fun durationsAndStaggersScaleTogetherWithoutAddingDelayToFirstBranch() {
        for ((speed, duration, stagger, color, merge) in listOf(
            TimingCase(0.5f, 1300, 160, 640, 1200), TimingCase(1f, 650, 80, 320, 600),
            TimingCase(1.5f, 433, 53, 213, 400), TimingCase(2f, 325, 40, 160, 300)
        )) {
            assertEquals(0, divideConquerMotionMillis(0, speed))
            assertEquals(duration, divideConquerMotionMillis(650, speed))
            assertEquals(stagger, divideConquerMotionMillis(80, speed))
            assertEquals(color, divideConquerMotionMillis(320, speed))
            assertEquals(merge, divideConquerMotionMillis(600, speed))
            assertTrue(divideConquerMotionMillis(9 * 80, speed) + duration < divideConquerMotionMillis(3000, speed))
            assertTrue(merge < divideConquerMotionMillis(1000, speed))
        }
    }
    private data class TimingCase(val speed: Float, val duration: Int, val stagger: Int, val color: Int, val merge: Int)
}
