package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SearchingSceneMotionTest {
    private val linear = SearchSortSceneBuilder.buildLinearSearchFrames(LinearSearchTrace.steps, LinearSearchTrace.values, LinearSearchTrace.target)
    private val binary = SearchSortSceneBuilder.buildBinarySearchFrames(BinarySearchTrace.steps, BinarySearchTrace.values, BinarySearchTrace.target)

    @Test fun linearFocusMovesAcrossEveryActualComparisonInBothDirections() {
        val layout = SearchSortSceneLayout.calculate(linear)
        for (i in 2..linear.lastIndex) {
            val a = linear[i - 1]; val b = linear[i]
            assertTrue(searchingAdjacentMotionStep(a, b))
            val start = layout.cellBounds.getValue(i - 2); val end = layout.cellBounds.getValue(i - 1)
            assertEquals(start, searchingFocusBounds(a, b, layout, 0f))
            assertEquals(end, searchingFocusBounds(a, b, layout, 1f))
            assertEquals(end, searchingFocusBounds(b, a, layout, 0f))
            assertEquals(start, searchingFocusBounds(b, a, layout, 1f))
            assertEquals((start.left + end.left) / 2f, assertNotNull(searchingFocusBounds(a, b, layout, .5f)).left)
        }
        assertEquals(9, linear.last().meta.foundIndex)
    }

    @Test fun binaryFocusJumpsOnlyBetweenRecordedMidpoints() {
        val layout = SearchSortSceneLayout.calculate(binary)
        assertEquals(listOf(4, 7, 5), binary.drop(1).map { searchingFocusIndex(it) })
        for (i in 2..binary.lastIndex) {
            val a = binary[i - 1]; val b = binary[i]
            val start = layout.cellBounds.getValue(a.meta.midIndex!!)
            val end = layout.cellBounds.getValue(b.meta.midIndex!!)
            for (n in 0..100) {
                val t = n / 100f
                val pose = assertNotNull(searchingFocusBounds(a, b, layout, t))
                assertTrue(pose.left in minOf(start.left, end.left)..maxOf(start.left, end.left))
                assertEquals(start.top, pose.top); assertEquals(start.width, pose.width)
                assertEquals(start.height, pose.height)
            }
            assertEquals(start, searchingFocusBounds(a, b, layout, 0f))
            assertEquals(end, searchingFocusBounds(a, b, layout, 1f))
            assertEquals(start, searchingFocusBounds(b, a, layout, 1f))
        }
        assertEquals(5, binary.last().meta.foundIndex)
    }

    @Test fun binaryMarkersRetainAllLabelsAndExactEndpoints() {
        val layout = SearchSortSceneLayout.calculate(binary)
        for (i in 2..binary.lastIndex) {
            for ((a,b) in listOf(binary[i - 1] to binary[i], binary[i] to binary[i - 1])) {
                assertEquals(SearchSortSceneLayout.pointerBounds(a, layout), searchingPointerPoses(a,b,layout,0f).associate { it.label to it.bounds })
                assertEquals(SearchSortSceneLayout.pointerBounds(b, layout), searchingPointerPoses(a,b,layout,1f).associate { it.label to it.bounds })
                for (n in 0..100) {
                    val poses = searchingPointerPoses(a,b,layout,n/100f)
                    assertEquals(listOf("L","M","R"), poses.flatMap { it.label.split(',') }.sorted())
                    assertTrue(poses.all { it.bounds.left >= 0f && it.bounds.right <= layout.requiredSceneWidth && it.bounds.top >= 0f && it.bounds.bottom <= layout.requiredSceneHeight })
                    poses.sortedBy { it.bounds.left }.zipWithNext().forEach { (left, right) ->
                        assertTrue(left.bounds.right <= right.bounds.left + .001f, "Pointer bounds overlap at $n/100")
                    }
                }
            }
        }
        assertTrue("L,M" in searchingPointerPoses(null,binary.last(),layout,1f).map { it.label })
    }

    @Test fun initialResetNonAdjacentAndNotFoundUseCanonicalSnapshots() {
        val layout = SearchSortSceneLayout.calculate(linear)
        assertFalse(searchingAdjacentMotionStep(null, linear[1]))
        assertFalse(searchingAdjacentMotionStep(linear[0],linear[1]))
        assertFalse(searchingAdjacentMotionStep(linear[1],linear[3]))
        assertFalse(searchingAdjacentMotionStep(linear.last(),linear.first()))
        assertNull(searchingFocusBounds(linear.last(),linear.first(),layout,.5f))
        val missing = SearchSortSceneBuilder.buildLinearSearchFrames(LinearSearchTrace.generate(listOf(1,2),3),listOf(1,2),3)
        assertTrue(missing.last().meta.notFound)
        assertFalse(searchingAdjacentMotionStep(missing[missing.lastIndex-1],missing.last()))
        assertTrue(searchingPointerPoses(null,linear.first(),layout,1f).isEmpty())
    }

    @Test fun sortingAndDifferentSequencesCannotUseSearchMotion() {
        val sorts = SearchSortSceneBuilder.buildSelectionSortFrames(SelectionSortTrace.steps)
        assertFalse(searchingAdjacentMotionStep(sorts[0],sorts[1]))
        assertFalse(searchingAdjacentMotionStep(linear[1],binary[2]))
        val other = linear[2].copy(values = linear[2].values.reversed())
        assertFalse(searchingAdjacentMotionStep(linear[1],other))
    }
}
