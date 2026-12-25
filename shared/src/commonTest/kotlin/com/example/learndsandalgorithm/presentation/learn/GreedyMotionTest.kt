package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GreedyMotionTest {
    @Test fun durationTracksAllPlaybackSpeeds() {
        for ((speed, duration) in listOf(0.5f to 840, 1f to 420, 1.5f to 280, 2f to 210)) {
            assertEquals(duration, greedyMotionDuration(speed))
            assertTrue(duration < 1000f / speed)
        }
        assertEquals(420, greedyMotionDuration(Float.NaN))
        assertEquals(420, greedyMotionDuration(0f))
    }
    @Test fun speedChangesScaleOnlyTheRemainingMotionDistance() {
        assertEquals(210, greedyRemainingMotionDuration(1f, 0.5f, 1f))
        assertEquals(105, greedyRemainingMotionDuration(2f, 0.5f, 1f))
        assertEquals(420, greedyRemainingMotionDuration(0.5f, 0.5f, 1f))
        assertEquals(1, greedyRemainingMotionDuration(1f, 0f, 1f))
    }
    @Test fun repeatedCoinsHaveIndependentVisibilityTargets() {
        val presentation = DedicatedGreedyCoinChangeSceneBuilder.build(GreedyCoinChangeTrace.createTrace())
        val coins = presentation.frames.last().selectedCoinOccurrences
        assertEquals(listOf(4, 4, 3), coins.map { it.value })
        assertEquals(3, coins.map { it.id }.distinct().size)
        for (frame in presentation.frames) {
            assertEquals(frame.selectedCoinOccurrences.map { it.id }, coins.filter { greedyCoinVisibility(frame, it) == 1f }.map { it.id })
        }
        val first = presentation.frames.first { it.selectedCoinOccurrences.size == 1 }
        val second = presentation.frames.first { it.selectedCoinOccurrences.size == 2 }
        assertEquals(1f, greedyCoinVisibility(first, coins[0]))
        assertEquals(0f, greedyCoinVisibility(first, coins[1]))
        assertEquals(1f, greedyCoinVisibility(second, coins[1]))
    }
    @Test fun coinScaleRemainsInsideItsCanonicalSlot() {
        assertEquals(0.75f, greedyCoinScale(0f))
        assertEquals(1f, greedyCoinScale(1f))
        for (i in 0..100) assertTrue(greedyCoinScale(i / 100f) in 0.75f..1f)
    }
    @Test fun scaledCoinStaysWithinItsReservedSlotAtNormalAndLargeMetrics() {
        val p = DedicatedGreedyCoinChangeSceneBuilder.build(GreedyCoinChangeTrace.createTrace())
        for (width in listOf(240f, 360f, 460f)) for (diameter in listOf(36f, 60f)) {
            val layout = GreedyCoinChangeSceneLayout.calculate(p, width, selectedCoinDiameter = diameter)
            for (slot in layout.selectedCoins) for (i in 0..100) {
                val r = slot.circle
                val scale = greedyCoinScale(i / 100f)
                val scaled = CoinChangeRect(r.x + (1f - scale) * r.width / 2f, r.y + (1f - scale) * r.height / 2f, r.width * scale, r.height * scale)
                assertTrue(scaled.x >= r.x - 0.001f && scaled.right <= r.right + 0.001f)
                assertTrue(scaled.y >= r.y - 0.001f && scaled.bottom <= r.bottom + 0.001f)
            }
        }
    }
    @Test fun capacityAndFractionTargetsMatchTraceAtEveryStep() {
        val p = DedicatedFractionalKnapsackSceneBuilder.build(FractionalKnapsackTrace.createTrace())
        for (f in p.frames) {
            assertEquals((f.items.sumOf { it.takenWeight } / f.step.capacity).toFloat(), fractionalCapacityProgress(f))
            assertTrue(f.items.all { it.fraction in 0.0..1.0 })
        }
        val partial = p.frames.first { it.step.status == FractionalKnapsackStatus.TAKE_FRACTION }
        assertEquals(1f, fractionalCapacityProgress(partial))
        assertEquals(2.0 / 3.0, partial.items.last().fraction, 0.000001)
        assertEquals(240.0, partial.totalValue, 0.000001)
        val empty = DedicatedFractionalKnapsackSceneBuilder.build(FractionalKnapsackTrace.createTrace(capacity = 0.0))
        assertTrue(empty.frames.all { fractionalCapacityProgress(it) == 0f })
    }
}
