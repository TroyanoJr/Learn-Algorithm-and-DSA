package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.PolicyTime
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class AndroidInterstitialClockTest {
    @Test fun clockUsesObservedBootAndMonotonicValues(): Unit {
        var boot = 7
        val clock = AndroidInterstitialClock({ 1_000L }, { 500L }, { boot })
        assertEquals(PolicyTime(1_000L, 500L, "android-boot-7"), clock.sample())
        boot = 8
        assertEquals(PolicyTime(1_000L, 500L, "android-boot-8"), clock.sample())
    }

    @Test fun unavailableBootIdentityFailsClosed(): Unit {
        val clock = AndroidInterstitialClock({ 1_000L }, { 500L }, { -1 })
        try { clock.sample(); fail("An unknown boot must not be replaced by a guessed identity") }
        catch (_: IllegalStateException) { }
    }
}
