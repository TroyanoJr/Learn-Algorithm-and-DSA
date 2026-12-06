package com.example.learndsandalgorithm.presentation.practice

import kotlin.test.Test
import kotlin.test.assertEquals

class PracticeActiveTimeTest {
    @Test fun repeatedBoundariesAndResultsDoNotAddExtraTime() {
        val time = PracticeActiveTime()
        time.boundary(100, foreground = true, attempting = true, fullscreen = false)
        time.boundary(100, foreground = true, attempting = true, fullscreen = false)
        time.boundary(60_100, foreground = true, attempting = false, fullscreen = false)
        time.boundary(100_100, foreground = true, attempting = false, fullscreen = false)
        assertEquals(60_000L, time.freeze())
    }

    @Test fun excludesBackgroundAndFullscreenAndFreezes() {
        val time = PracticeActiveTime()
        time.boundary(0, foreground = true, attempting = true, fullscreen = false)
        time.boundary(10_000, foreground = false, attempting = true, fullscreen = false)
        time.boundary(30_000, foreground = true, attempting = true, fullscreen = false)
        time.boundary(40_000, foreground = true, attempting = true, fullscreen = true)
        time.boundary(90_000, foreground = true, attempting = true, fullscreen = false)
        time.boundary(130_000, foreground = true, attempting = false, fullscreen = false)
        assertEquals(60_000L, time.freeze())
        time.boundary(200_000, foreground = true, attempting = true, fullscreen = false)
        assertEquals(60_000L, time.freeze())
    }

    @Test fun restorationAndUncertainIntervalsAreConservative() {
        val time = PracticeActiveTime(12_000)
        time.boundary(100, foreground = true, attempting = true, fullscreen = false)
        time.invalidateInterval()
        time.boundary(200, foreground = true, attempting = true, fullscreen = false)
        time.boundary(150, foreground = true, attempting = true, fullscreen = false)
        assertEquals(12_000L, time.savedMillis())
        val restored = PracticeActiveTime(time.savedMillis())
        restored.boundary(5_000, foreground = true, attempting = false, fullscreen = false)
        assertEquals(12_000L, restored.freeze())
    }
}
