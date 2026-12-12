package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.InterstitialClock
import com.example.learndsandalgorithm.core.advertising.PolicyTime
import org.junit.Assert.*
import org.junit.Test

class AndroidPolicyClockRecoveryTest {
    @Test fun independentNetworkTimeAndStableBootAreRequired() {
        val previous = PolicyTime(1_000, 100, "android-boot-1")
        val replacement = PolicyTime(2_000, 1_100, "android-boot-1")
        var observed = replacement
        var network: Long? = 2_000
        val authority = AndroidPolicyClockRecoveryAuthority(InterstitialClock { observed }) { network }
        assertTrue(authority.verifies(previous, replacement))
        network = null
        assertFalse(authority.verifies(previous, replacement))
        network = 20_000
        assertFalse(authority.verifies(previous, replacement))
        network = 2_000
        observed = replacement.copy(bootId = "android-boot-2")
        assertFalse(authority.verifies(previous, replacement))
        observed = replacement.copy(elapsedMillis = 1_000)
        assertFalse(authority.verifies(previous, replacement))
    }
}
