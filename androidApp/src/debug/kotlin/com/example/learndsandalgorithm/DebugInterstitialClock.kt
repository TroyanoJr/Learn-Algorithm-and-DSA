package com.example.learndsandalgorithm

import android.os.SystemClock
import com.example.learndsandalgorithm.core.advertising.InterstitialClock
import com.example.learndsandalgorithm.core.advertising.PolicyTime

/** A process-local policy timeline. Simulated time never changes the device clock. */
internal class DebugInterstitialClock(
    private val elapsedNow: () -> Long = SystemClock::elapsedRealtime,
    private val initialWallMillis: Long = System.currentTimeMillis(),
    private val bootId: String = "isolated-debug-policy"
) : InterstitialClock {
    private val origin = elapsedNow().also { require(it >= 0) }
    private var lastElapsed = origin
    private var advanced = 0L

    init { require(initialWallMillis >= 0 && bootId.isNotBlank()) }

    @Synchronized override fun sample(): PolicyTime {
        val current = elapsedNow()
        check(current >= lastElapsed) { "Monotonic clock moved backwards" }
        val actual = current - origin
        check(advanced <= Long.MAX_VALUE - actual) { "Debug policy time overflow" }
        val elapsed = actual + advanced
        check(initialWallMillis <= Long.MAX_VALUE - elapsed) { "Debug policy wall time overflow" }
        lastElapsed = current
        return PolicyTime(initialWallMillis + elapsed, elapsed, bootId)
    }

    /** The caller owns the matching policy foreground/background boundaries. */
    @Synchronized fun advance(millis: Long) {
        require(millis >= 0)
        val current = sample()
        require(millis <= Long.MAX_VALUE - current.wallMillis) { "Debug policy time overflow" }
        require(millis <= Long.MAX_VALUE - current.elapsedMillis) { "Debug policy time overflow" }
        advanced += millis
    }
}
