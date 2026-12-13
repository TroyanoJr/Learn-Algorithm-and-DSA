package com.example.learndsandalgorithm

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test

class DebugModeTransitionTest {
    private class Ops : DebugModeOperations {
        var safe = true
        var suspended = false
        var active = false
        var pendingActivation = false
        var rewarded = false
        val calls = mutableListOf<String>()
        val failures = mutableMapOf<String, Int>()
        var suspensionEntered: CompletableDeferred<Unit>? = null
        var suspensionRelease: CompletableDeferred<Unit>? = null
        private fun result(name: String): Boolean {
            calls.add(name)
            val left = failures[name] ?: 0
            if (left > 0) { failures[name] = left - 1; return false }
            return true
        }
        override suspend fun safe() = result("safe") && safe
        override suspend fun suspendNormal(): Boolean {
            suspensionEntered?.complete(Unit); suspensionRelease?.await()
            if (!result("suspend")) return false; suspended = true; return true
        }
        override suspend fun resumeNormal(): Boolean { if (!result("resume")) return false; suspended = false; return true }
        override suspend fun activate(): Boolean { pendingActivation = true; if (!result("activate")) return false; active = true; pendingActivation = false; return true }
        override suspend fun deactivate(): Boolean { if (!result("deactivate")) return false; active = false; pendingActivation = false; return true }
        override suspend fun setRewarded(enabled: Boolean): Boolean { if (!result(if (enabled) "enable" else "disable")) return false; rewarded = enabled; return true }
        override fun graphActive() = active
        override fun graphNeedsDeactivation() = active || pendingActivation
        override fun rewardedEnabled() = rewarded
        override fun normalSuspended() = suspended
    }

    @Test fun successfulTransitionsPublishOnlyConfirmedModes() = runBlocking {
        val ops = Ops(); val controller = DebugModeTransition(ops, Mutex())
        assertTrue(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        assertEquals(DebugAdvertisingMode.SIMULATION_ONLY, controller.state.value.mode)
        assertTrue(ops.suspended); assertFalse(ops.active); assertFalse(ops.rewarded)
        assertTrue(controller.transition(DebugAdvertisingMode.INTEGRATED_TEST_ADS))
        assertTrue(ops.active); assertTrue(ops.rewarded)
        assertTrue(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        assertFalse(ops.active); assertFalse(ops.rewarded); assertTrue(ops.suspended)
        assertTrue(controller.transition(DebugAdvertisingMode.NORMAL))
        assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
        assertFalse(ops.suspended)
        assertEquals(listOf("suspend", "activate", "enable", "disable", "deactivate", "resume"),
            ops.calls.filter { it != "safe" })
    }

    @Test fun failedSuspensionRestoresNormalWithoutIntegratedAdmission() = runBlocking {
        val ops = Ops(); ops.failures["suspend"] = 1
        val controller = DebugModeTransition(ops, Mutex())
        assertFalse(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
        assertEquals(listOf("suspend", "resume"), ops.calls.filter { it != "safe" })
        assertFalse(ops.active); assertFalse(ops.rewarded)
        ops.failures["suspend"] = 1
        var applied = false
        assertFalse(controller.applyScenario { applied = true })
        assertFalse(applied)
        assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
    }

    @Test fun failedSuspensionAndRestorationRequireExplicitRecovery() = runBlocking {
        val ops = Ops(); ops.failures["suspend"] = 1; ops.failures["resume"] = 1
        val controller = DebugModeTransition(ops, Mutex())
        assertFalse(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        assertEquals(DebugAdvertisingMode.RECOVERY_REQUIRED, controller.state.value.mode)
        assertFalse(ops.active); assertFalse(ops.rewarded)
        assertTrue(controller.recover())
        assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
    }

    @Test fun activationFailureRollsBackOrEntersRecoveryWhenCleanupFails() = runBlocking {
        for (cleanupFails in listOf(false, true)) {
            val ops = Ops(); val controller = DebugModeTransition(ops, Mutex())
            assertTrue(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
            ops.failures["activate"] = 1
            if (cleanupFails) ops.failures["deactivate"] = 1
            assertFalse(controller.transition(DebugAdvertisingMode.INTEGRATED_TEST_ADS))
            assertEquals(if (cleanupFails) DebugAdvertisingMode.RECOVERY_REQUIRED else DebugAdvertisingMode.SIMULATION_ONLY, controller.state.value.mode)
            assertFalse(ops.rewarded)
            assertTrue(ops.suspended)
            if (cleanupFails) {
                assertTrue(controller.recover())
                assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
                assertFalse(ops.pendingActivation); assertFalse(ops.suspended)
            }
        }
    }

    @Test fun failedDeactivationAndNormalRestorationNeverPublishFalseSuccess() = runBlocking {
        val ops = Ops(); val controller = DebugModeTransition(ops, Mutex())
        assertTrue(controller.transition(DebugAdvertisingMode.INTEGRATED_TEST_ADS))
        ops.failures["deactivate"] = 1
        assertFalse(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        assertEquals(DebugAdvertisingMode.INTEGRATED_TEST_ADS, controller.state.value.mode)
        assertTrue(ops.active); assertTrue(ops.rewarded)
        ops.failures["resume"] = 1
        assertFalse(controller.transition(DebugAdvertisingMode.NORMAL))
        assertEquals(DebugAdvertisingMode.INTEGRATED_TEST_ADS, controller.state.value.mode)
        assertTrue(ops.active); assertTrue(ops.rewarded); assertTrue(ops.suspended)
        assertTrue(controller.transition(DebugAdvertisingMode.NORMAL))
        assertFalse(ops.active); assertFalse(ops.rewarded); assertFalse(ops.suspended)
    }

    @Test fun unresolvedOwnershipBlocksTransitionAndScenarioMustNotRun() = runBlocking {
        val ops = Ops(); ops.safe = false
        val controller = DebugModeTransition(ops, Mutex())
        var scenarioApplied = false
        assertFalse(controller.applyScenario { scenarioApplied = true })
        assertFalse(scenarioApplied)
        assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
        ops.safe = true
        assertTrue(controller.applyScenario { scenarioApplied = true })
        assertTrue(scenarioApplied)
        assertEquals(DebugAdvertisingMode.SIMULATION_ONLY, controller.state.value.mode)
    }

    @Test fun unresolvedOwnershipPreventsResetWithoutDiscardingState() = runBlocking {
        val ops = Ops(); val controller = DebugModeTransition(ops, Mutex())
        assertTrue(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        ops.safe = false
        var reset = false
        assertFalse(controller.reset { reset = true; true })
        assertFalse(reset)
        assertEquals(DebugAdvertisingMode.SIMULATION_ONLY, controller.state.value.mode)
        assertTrue(ops.suspended)
    }

    @Test fun lostObservationSuppressesIntegratedModeUntilRecovery() = runBlocking {
        val ops = Ops(); val controller = DebugModeTransition(ops, Mutex())
        assertTrue(controller.transition(DebugAdvertisingMode.INTEGRATED_TEST_ADS))
        controller.observationLost()
        assertEquals(DebugAdvertisingMode.RECOVERY_REQUIRED, controller.state.value.mode)
        assertFalse(controller.transition(DebugAdvertisingMode.SIMULATION_ONLY))
        assertTrue(controller.recover())
        assertEquals(DebugAdvertisingMode.NORMAL, controller.state.value.mode)
        assertFalse(ops.active); assertFalse(ops.rewarded); assertFalse(ops.suspended)
    }

    @Test fun concurrentModeChangesAreRejectedWhileTransitionIsSuspended() = runBlocking {
        val ops = Ops(); ops.suspensionEntered = CompletableDeferred(); ops.suspensionRelease = CompletableDeferred()
        val controller = DebugModeTransition(ops, Mutex())
        val first = async(start = CoroutineStart.UNDISPATCHED) { controller.transition(DebugAdvertisingMode.SIMULATION_ONLY) }
        requireNotNull(ops.suspensionEntered).await()
        assertEquals(DebugAdvertisingMode.TRANSITIONING, controller.state.value.mode)
        assertFalse(controller.transition(DebugAdvertisingMode.INTEGRATED_TEST_ADS))
        assertFalse(controller.reset { fail("Reset must not run"); true })
        assertFalse(controller.recover())
        requireNotNull(ops.suspensionRelease).complete(Unit)
        assertTrue(first.await())
        assertEquals(DebugAdvertisingMode.SIMULATION_ONLY, controller.state.value.mode)
    }
}
