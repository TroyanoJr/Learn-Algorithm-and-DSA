package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import org.junit.Assert.*
import org.junit.Test

class TestRewardedSdkGatewayTest {
    private class Backend : FactRewardedBackend<Any, Any> {
        val ad = Any()
        lateinit var reward: (String) -> Unit
        lateinit var terminal: (PresentationTerminal, String) -> Unit
        override fun load(callback: (Result<Any>) -> Unit) = callback(Result.success(ad))
        override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) = Unit
        override fun showWithFacts(ad: Any, host: Any, reward: (String) -> Unit,
            terminal: (PresentationTerminal, String) -> Unit) { this.reward = reward; this.terminal = terminal }
    }

    @Test fun startupAdmissionBlocksFinalInvocationEvenWithVerifiedEntitlement(): Unit {
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val startup = AdvertisingStartupAdmission()
        val host = Any()
        val authority = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host }, { true }, startup)
        authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        var calls = 0
        assertFalse(authority.runRewarded(host, { true }) { calls++ })
        assertFalse(authority.runPractice({ true }) { calls++ })
        startup.block()
        assertFalse(authority.runRewarded(host, { true }) { calls++ })
        assertEquals(0, calls)
    }

    @Test fun readyStartupDoesNotAuthorizeUnknownCommercialEntitlement(): Unit {
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val startup = AdvertisingStartupAdmission()
        startup.ready()
        val host = Any()
        val authority = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host }, { true }, startup)
        var calls = 0
        assertFalse(authority.runRewarded(host, { true }) { calls++ })
        assertFalse(authority.runPractice({ true }) { calls++ })
        assertEquals(0, calls)
    }

    @Test fun atomicTestGatewayRefusesUnknownPremiumAndRevokedConsent(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val policyStorage = object : InterstitialPolicyStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(1_000, 1_000, "boot") },
            InterstitialIntervalSource { 1_200_000L }, foundation.coordinator, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true })
        val host = Any()
        var consent = true
        val startup = AdvertisingStartupAdmission().also { it.ready() }
        val authority = AndroidAdInvocationAuthority(foundation, { policy }, { consent }, { host }, { true }, startup)
        var practiceCalls = 0
        assertFalse(authority.runPractice({ true }) { practiceCalls++ })
        val backend = Backend()
        var initialized = true
        val delegate = TestRewardedSdkGateway(backend, { initialized }, { true }, { 0L })
        val gateway = AtomicTestRewardedSdkGateway(delegate, authority)
        val ad = requireNotNull(gateway.load())
        val ids = RewardedIds("session", "presentation", "event")
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, host, ids, { true }, { }, { }))
        authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_PREMIUM)
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, host, ids, { true }, { }, { }))
        authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        consent = false
        assertFalse(authority.runPractice({ true }) { practiceCalls++ })
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, host, ids, { true }, { }, { }))
        consent = true
        foundation.requestPermission.update(AdvertisingConsent.DENIED)
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, host, ids, { true }, { }, { }))
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        assertTrue(authority.runPractice({ true }) { practiceCalls++ })
        assertEquals(1, practiceCalls)
        initialized = false
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, host, ids, { gateway.initialized() }, { }, { }))
        initialized = true
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, host, ids, { false }, { }, { }))
        assertEquals(RewardedInvocation.NEVER_INVOKED, gateway.showIfCurrent(ad, Any(), ids, { true }, { }, { }))
        assertEquals(RewardedInvocation.STARTED, gateway.showIfCurrent(ad, host, ids, { true }, { }, { }))
        assertFalse(gateway.commercial)
    }

    @Test fun exactRewardAndTerminalCallbacksRemainSeparateAndSingleUse(): Unit = runBlocking {
        var now = 0L
        val backend = Backend()
        val gateway = TestRewardedSdkGateway(backend, { true }, { true }, { now })
        assertFalse(gateway.commercial)
        assertEquals(RewardProvenance.GOOGLE_OFFICIAL_TEST_AD, gateway.provenance)
        val ad = requireNotNull(gateway.load())
        var earned = 0
        val terminals = mutableListOf<PresentationTerminal>()
        gateway.show(ad, Any(), { earned++ }, { terminals.add(it) })
        backend.terminal(PresentationTerminal.DISMISSED, "dismissed")
        backend.terminal(PresentationTerminal.FAILED, "duplicate")
        backend.reward("earned")
        backend.reward("duplicate")
        assertEquals(1, earned)
        assertEquals(listOf(PresentationTerminal.DISMISSED), terminals)
        assertFalse(gateway.usable(ad))
        now = 3_600_000L
        assertFalse(gateway.usable(ad))
    }

    @Test fun presentationFailureDoesNotInventAnEarnedReward(): Unit = runBlocking {
        val backend = Backend()
        val gateway = TestRewardedSdkGateway(backend, { true }, { true }, { 0L })
        val ad = requireNotNull(gateway.load())
        var earned = 0
        var terminal: PresentationTerminal? = null
        gateway.show(ad, Any(), { earned++ }, { terminal = it })
        backend.terminal(PresentationTerminal.FAILED, "failure")
        assertEquals(PresentationTerminal.FAILED, terminal)
        assertEquals(0, earned)
    }
    @Test fun cancelledLoadIgnoresLateSdkCompletion(): Unit = runBlocking {
        val started = CompletableDeferred<Unit>()
        lateinit var completeLoad: (Result<Any>) -> Unit
        val backend = object : FactRewardedBackend<Any, Any> {
            override fun load(callback: (Result<Any>) -> Unit) { completeLoad = callback; started.complete(Unit) }
            override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) = Unit
            override fun showWithFacts(ad: Any, host: Any, reward: (String) -> Unit,
                terminal: (PresentationTerminal, String) -> Unit) = Unit
        }
        val gateway = TestRewardedSdkGateway(backend, { true }, { true }, { 0L })
        val loading = async { gateway.load() }
        started.await()
        loading.cancelAndJoin()
        completeLoad(Result.success(Any()))
        assertTrue(loading.isCancelled)
    }

}
