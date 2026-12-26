package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse

class DpCommitMotionTest {
    @Test
    fun tabulationAnimatesOnlyActualSingleCellFills() {
        val frames = DpTabulationSceneBuilder.build(DpTabulationTrace.createTrace()).frames
        assertEquals(3, frames.zipWithNext().count { (a, b) -> tabulationCommitMotion(a, b) })
        frames.zipWithNext().forEach { (a, b) -> assertEquals(b.step.action == TabulationAction.FILL_TABLE, tabulationCommitMotion(a, b)) }
        assertFalse(tabulationCommitMotion(frames[1], frames[3]))
    }
    @Test
    fun coinMotionOnlyCommitsStrictReachableImprovements() {
        for (coins in listOf(listOf(1, 2, 5), listOf(2), listOf(1, 1), listOf(4, 3, 1))) {
            val frames = CoinChangeDpSceneBuilder.build(CoinChangeDpTrace.createTrace(6, coins)).frames
            frames.zipWithNext().forEach { (a, b) -> assertEquals(b.step.action == CoinChangeDpAction.UPDATE_DP, coinCommitMotion(a, b)) }
        }
    }
    @Test
    fun knapsackMotionHandlesZeroWeightAndDistinctItemOccurrences() {
        val scenarios = listOf(Knapsack01DpTrace.createTrace(), Knapsack01DpTrace.createTrace(
            listOf(Knapsack01Item("A", 0, 2), Knapsack01Item("A", 0, 2), Knapsack01Item("B", 0, 0)), 0))
        scenarios.forEach { steps ->
            val frames = Knapsack01DpSceneBuilder.build(steps).frames
            frames.zipWithNext().forEach { (a, b) -> assertEquals(b.step.action == Knapsack01Action.UPDATE_DP, knapsackCommitMotion(a, b)) }
        }
        val zero = Knapsack01DpSceneBuilder.build(scenarios.last()).frames
        assertEquals(2, zero.zipWithNext().count { (a, b) -> knapsackCommitMotion(a, b) })
        assertEquals(4L, zero.last().step.dpTable[0])
    }
    @Test
    fun dependencyCompletesBeforeResultReveal() {
        assertEquals(0f, dpArrowReveal(0f)); assertEquals(0f, dpCommitReveal(0f))
        assertEquals(1f, dpArrowReveal(.72f)); assertEquals(0f, dpCommitReveal(.72f))
        assertEquals(1f, dpArrowReveal(1f)); assertEquals(1f, dpCommitReveal(1f), .00001f)
        for (i in 0..100) if (dpCommitReveal(i / 100f) > 0f) assertEquals(1f, dpArrowReveal(i / 100f))
    }
    @Test
    fun arrowRouteRevealsContinuouslyAndEndsAtCenter() {
        assertTrue(dpArrowSegments(20f, 90f, 10f, 30f, 30f, 0f).isEmpty())
        val complete = dpArrowSegments(20f, 90f, 10f, 30f, 30f, 1f)
        assertEquals(3, complete.size)
        assertEquals(DpArrowPoint(20f, 30f), complete.first().from)
        assertEquals(DpArrowPoint(90f, 30f), complete.last().to)
        var prior = 0f
        for (i in 1..100) {
            val segments = dpArrowSegments(20f, 90f, 10f, 30f, 30f, i / 100f)
            assertTrue(segments.zipWithNext().all { (a, b) -> a.to == b.from })
            val length = segments.sumOf { (kotlin.math.abs(it.to.x - it.from.x) + kotlin.math.abs(it.to.y - it.from.y)).toDouble() }.toFloat()
            assertTrue(length >= prior)
            assertEquals(110f * i / 100f, length, .0001f)
            prior = length
        }
        assertTrue(dpArrowSegments(20f, 20f, 10f, 30f, 30f, 1f).isEmpty())
    }
    @Test
    fun centeredLanesLeaveLabelsAndValuesClearAtBothMetricScales() {
        for (scale in listOf(1f, 1.5f)) {
            val tab = DpTabulationSceneLayout.calculate(DpTabulationSceneBuilder.build(DpTabulationTrace.createTrace()), 240f, 224f,
                TabMetrics(indexHeight = 12f * scale, valueHeight = 16f * scale))
            val coin = CoinChangeDpSceneLayout.calculate(CoinChangeDpSceneBuilder.build(CoinChangeDpTrace.createTrace()), 240f,
                CoinDpMetrics(textHeight = 14f * scale))
            val kn = Knapsack01DpSceneLayout.calculate(Knapsack01DpSceneBuilder.build(Knapsack01DpTrace.createTrace()), 240f, 224f,
                KnapsackDpMetrics(indexHeight = 12f * scale, valueHeight = 16f * scale))
            assertTrue(tab.indices.all { it.bottom < tab.arrowLane.y })
            assertTrue(coin.indices.all { it.bottom < coin.arrowLane.y })
            assertTrue(kn.indices.all { it.bottom < kn.arrowLane.y })
            assertTrue(tab.cells.all { it.y > tab.arrowLane.bottom && (it.height - 16f * scale) / 2f >= 4f })
            assertTrue(coin.cells.all { it.y > coin.arrowLane.bottom && (it.height - 14f * scale) / 2f >= 7f })
            assertTrue(kn.cells.all { it.y > kn.arrowLane.bottom && (it.height - 16f * scale) / 2f >= 4f })
            val a = tab.dependencyArrow(TabulationDependency(2, 4), 0)
            val b = tab.dependencyArrow(TabulationDependency(3, 4), 1)
            assertEquals(tab.cells[2].centerX, a.startX)
            assertEquals(tab.cells[4].centerX, a.endX)
            assertEquals(a.endX, b.endX)
            assertTrue(a.laneY < b.laneY)
        }
    }
}
