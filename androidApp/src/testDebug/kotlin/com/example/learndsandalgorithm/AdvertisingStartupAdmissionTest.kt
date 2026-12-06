package com.example.learndsandalgorithm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvertisingStartupAdmissionTest {
    @Test fun invocationRemainsBlockedUntilStartupIsProven(): Unit {
        val admission = AdvertisingStartupAdmission()
        var calls = 0
        assertEquals(AdvertisingStartupAdmission.State.INITIALIZING, admission.state())
        assertFalse(admission.runIfReady { calls++ })
        admission.block()
        assertEquals(AdvertisingStartupAdmission.State.BLOCKED, admission.state())
        assertFalse(admission.runIfReady { calls++ })
        assertEquals(0, calls)
    }

    @Test fun onlyReadyAdmissionRunsTheGuardedAction(): Unit {
        val admission = AdvertisingStartupAdmission()
        var calls = 0
        admission.ready()
        assertTrue(admission.runIfReady { calls++ })
        admission.block()
        assertFalse(admission.runIfReady { calls++ })
        assertEquals(1, calls)
    }
}
