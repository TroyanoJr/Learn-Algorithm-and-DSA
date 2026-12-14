package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class AndroidCommercialAdGatewaysTest {
    private class Fixture {
        var allowed = true
        var owner = true
        var sdk = true
        var clock = 100L
        var requests = 0
        var shows = 0
        var result: ((Result<Any>) -> Unit)? = null
        var completeLoad = true
        var onEarned: (() -> Unit)? = null
        var onTerminal: ((PresentationTerminal) -> Unit)? = null
        var throwShow = false
        val host = Any()
        val ids = RewardedIds("s", "p", "e")
        val loader = CommercialAdLoader({ sdk }, { owner }, { allowed }, { action ->
            if (!allowed) false else { action(); true }
        }, { clock }, request = { callback: (Result<Any>) -> Unit ->
            requests++; result = callback
            if (completeLoad) callback(Result.success(Any()))
        }, timeoutMillis = 25)
        val gateway = CommercialRewardedSdkGateway<Any, Any>(loader, { sdk }, { owner }, { h, current, action ->
            if (!allowed || h !== host || !current()) false else { action(); true }
        }, { _, _, earned, terminal ->
            shows++; onEarned = earned; onTerminal = terminal
            if (throwShow) error("ambiguous")
        })
        fun show(ad: LoadedCommercialAd<Any>, earned: () -> Unit = {}, terminal: (PresentationTerminal) -> Unit = {}) =
            gateway.showIfCurrent(ad, host, ids, { true }, earned, terminal)
    }
    @Test fun commercialBoundaryRequiresStartupConsentAndVerifiedEntitlement() {
        val foundation = AdvertisingFoundation()
        val startup = AdvertisingStartupAdmission()
        val host = Any()
        var consent = false
        var invoked = 0
        val authority = AndroidAdInvocationAuthority(foundation, { null }, { consent }, { host }, { true }, startup)
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        assertFalse(authority.runRewarded(host, { true }) { invoked++ })
        startup.ready()
        consent = true
        assertFalse(authority.runRewarded(host, { true }) { invoked++ })
        authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        assertTrue(authority.runRewarded(host, { true }) { invoked++ })
        consent = false
        assertFalse(authority.runRewarded(host, { true }) { invoked++ })
        authority.updateVerifiedEntitlement(CommercialEntitlement.UNKNOWN)
        consent = true
        assertFalse(authority.runRewarded(host, { true }) { invoked++ })
        assertEquals(1, invoked)
    }

    @Test fun releaseActivationBlocksCommercialLoadBeforeAnySdkRequest() = runBlocking {
        var requests = 0
        val loader = CommercialAdLoader<Any>({ AndroidCommercialActivation.advertisingEnabled }, { true }, { true },
            { action -> action(); true }, { 100L }, { callback -> requests++; callback(Result.success(Any())) })
        assertFalse(AndroidCommercialActivation.advertisingEnabled)
        assertNull(loader.load())
        assertEquals(0, requests)
    }

    @Test fun blockedLoadNeverRequestsSdk() = runBlocking {
        val f = Fixture(); f.allowed = false
        assertNull(f.gateway.load()); assertEquals(0, f.requests)
    }
    @Test fun timeoutIgnoresLateLoadAndAllowsNextAttempt() = runBlocking {
        val f = Fixture(); f.completeLoad = false
        assertNull(f.gateway.load()); val late = checkNotNull(f.result)
        late(Result.success(Any())); f.completeLoad = true
        assertNotNull(f.gateway.load()); assertEquals(2, f.requests)
    }
    @Test fun revokedAuthorizationAndExpiredAdsNeverShow() = runBlocking {
        val f = Fixture(); val ad = checkNotNull(f.gateway.load()); f.allowed = false
        assertEquals(RewardedInvocation.NEVER_INVOKED, f.show(ad)); f.allowed = true; f.clock += 3_600_000L
        assertEquals(RewardedInvocation.NEVER_INVOKED, f.show(ad)); assertEquals(0, f.shows)
    }
    @Test fun callbacksAreDistinctAndDeduplicatedAndAdCannotReplay() = runBlocking {
        val f = Fixture(); val ad = checkNotNull(f.gateway.load()); var earned = 0; var terminal = 0
        assertEquals(RewardedInvocation.STARTED, f.show(ad, { earned++ }, { terminal++ }))
        f.onTerminal!!(PresentationTerminal.DISMISSED); f.onTerminal!!(PresentationTerminal.DISMISSED)
        assertEquals(0, earned); assertEquals(1, terminal)
        f.onEarned!!(); f.onEarned!!(); assertEquals(1, earned)
        assertEquals(RewardedInvocation.NEVER_INVOKED, f.show(ad)); assertEquals(1, f.shows)
        assertEquals(RewardProvenance.GOOGLE_REWARDED_SDK, f.gateway.provenance)
    }
    @Test fun ambiguousPresentationRemainsConsumed() = runBlocking {
        val f = Fixture(); val ad = checkNotNull(f.gateway.load()); f.throwShow = true
        assertEquals(RewardedInvocation.AMBIGUOUS, f.show(ad))
        assertEquals(RewardedInvocation.NEVER_INVOKED, f.show(ad)); assertEquals(1, f.shows)
    }
    @Test fun interstitialNeedsExactTokenAndTerminalOnlyOnce() = runBlocking {
        val f = Fixture(); var terminalCallback: (() -> Unit)? = null; var terminalCount = 0
        val controller = CommercialInterstitialController(f.loader, { f.sdk }, { f.owner }, { f.host },
            { _, _, terminal -> f.shows++; terminalCallback = terminal }, { it() })
        controller.load(); val token = checkNotNull(controller.policyReadyToken())
        assertEquals(LearnInvocation.NEVER_INVOKED, controller.showPolicyOwned(Any(), { true }) {})
        assertEquals(LearnInvocation.NEVER_INVOKED, controller.showPolicyOwned(token, { false }) {})
        assertEquals(LearnInvocation.STARTED, controller.showPolicyOwned(token, { true }) { terminalCount++ })
        assertNull(controller.policyReadyToken()); controller.load(); assertEquals(1, f.requests)
        terminalCallback!!(); terminalCallback!!(); assertEquals(1, terminalCount)
        controller.load(); assertNotNull(controller.policyReadyToken()); assertEquals(2, f.requests)
    }

    @Test fun expiredInterstitialReloadChecksAuthorization(): Unit = runBlocking {
        val f = Fixture()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val expiry = CompletableDeferred<Unit>()
        try {
            val controller = CommercialInterstitialController(f.loader, { f.sdk }, { f.owner }, { f.host },
                { _, _, _ -> f.shows++ }, { it() }, scope, { expiry.await() })
            controller.load()
            assertEquals(1, f.requests)
            f.allowed = false
            f.clock += 3_600_000L
            expiry.complete(Unit)
            assertEquals(1, f.requests)
            assertNull(controller.policyReadyToken())
            assertEquals(0, f.shows)
            f.allowed = true
            controller.load()
            assertEquals(2, f.requests)
            assertNotNull(controller.policyReadyToken())
        } finally { scope.cancel() }
    }
}
