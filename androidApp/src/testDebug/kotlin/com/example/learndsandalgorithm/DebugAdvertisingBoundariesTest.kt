package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DebugAdvertisingBoundariesTest {
    private class Observer : FullscreenBoundaryObserver {
        val changes = mutableListOf<Boolean>()
        var lost = false
        var fail = false
        override fun changed(occupied: Boolean) {
            if (fail) error("observation failed")
            changes.add(occupied)
        }
        override fun observationLost() { lost = true }
    }

    @Test fun bothPoliciesObserveTheSameExactGateTransitions() = runBlocking {
        val first = Observer(); val second = Observer(); val gate = FullscreenGate()
        assertTrue(gate.observe(DebugFullscreenBoundaryFanout(first, second)))
        val token = requireNotNull(gate.tryAcquire(FullscreenOperation.REWARDED))
        assertNull(gate.tryAcquire(FullscreenOperation.INTERSTITIAL))
        assertTrue(gate.release(token))
        assertEquals(listOf(false, true, false), first.changes)
        assertEquals(first.changes, second.changes)
        assertFalse(first.lost)
        assertFalse(second.lost)
    }

    @Test fun failedForwardingFailsBothObserversClosed() {
        val first = Observer(); val second = Observer().apply { fail = true }
        DebugFullscreenBoundaryFanout(first, second).changed(true)
        assertTrue(first.lost)
        assertTrue(second.lost)
    }

    @Test fun replacementReceivesRealObservationsAndLostObservationCannotBeReset() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val foundation = AdvertisingFoundation()
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                foundation.fullscreen, foundation.requestPermission)
            val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
            fun newBoundaries(): AdvertisingLifecycleBoundaries {
                val policy = InterstitialPolicy(DebugAdvertisingRecord(), clock, InterstitialIntervalSource { 1_200_000L },
                    coordinator, foundation.fullscreen, InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
                    PolicyQuestionValidator { true }, PolicyLessonValidator { true })
                val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
                    override suspend fun oldest(): PendingPracticeCompletion? = null
                    override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
                })
                val delegate = object : PracticeAttemptEvents {
                    override fun started(attemptId: String, questionIds: List<String>) = Unit
                    override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
                    override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
                    override fun completed(attemptId: String, screenOwner: Any) = Unit
                    override fun abandoned(attemptId: String, screenOwner: Any) = Unit
                }
                val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge,
                    clock = PracticeEventClock { 0L }, consumerDispatcher = Dispatchers.Unconfined)
                return AdvertisingLifecycleBoundaries(policy, clock, dispatcher, scope, initiallyPaused = true)
            }
            val initial = newBoundaries()
            val relay = DebugPolicyBoundaryRelay(initial)
            val missing = newBoundaries()
            assertFalse(relay.replace(missing))
            relay.changed(false)
            relay.foregroundChanged(true)
            val replacement = newBoundaries()
            assertTrue(relay.replace(replacement))
            assertEquals(LifecycleActivation.READY, replacement.activate())
            assertTrue(replacement.pause())
            relay.observationLost()
            assertFalse(replacement.observationIsReliable())
            assertFalse(relay.replace(newBoundaries()))
        } finally { scope.cancel() }
    }
}
