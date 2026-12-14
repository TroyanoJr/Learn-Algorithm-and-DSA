package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.CompletionResult
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class InterstitialAdControllerTest {
    @Test fun policyLoadRequiresStartupAndVerifiedEntitlementAtInvocation(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val startup = AdvertisingStartupAdmission()
            val host = Any()
            val authority = AndroidAdInvocationAuthority(graph, { null }, { true }, { host }, { true }, startup)
            val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, authority.entitlementProvider, graph.fullscreen, graph.requestPermission)
            var loads = 0
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) { loads++; callback(Result.success(Any())) }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) = Unit
            }
            val controller = FullscreenAdController(ads, graph.fullscreen, { true }, { host }, backend, scope,
                { 0L }, AdFormat.INTERSTITIAL, authorizeLoad = { action -> authority.runRewarded(host, { true }, action) })
            controller.load()
            assertEquals(0, loads)
            authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
            controller.load()
            assertEquals(0, loads)
            startup.ready()
            controller.load()
            assertEquals(1, loads)
        } finally { scope.cancel() }
    }

    @Test fun expiredPolicyAdReloadsOnceWithoutShowing(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            var now = 0L
            var loads = 0
            var shows = 0
            val expiry = CompletableDeferred<Unit>()
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) { loads++; callback(Result.success(Any())) }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) { shows++ }
            }
            val controller = FullscreenAdController(ads, graph.fullscreen, { true }, { Any() }, backend,
                scope, { now }, AdFormat.INTERSTITIAL, autoReload = { true }, waitForExpiry = { expiry.await() })
            controller.load()
            assertEquals(1, loads)
            now = 3_600_000L
            expiry.complete(Unit)
            assertEquals(2, loads)
            assertEquals(0, shows)
            assertNotNull(controller.policyReadyToken())
            assertTrue(graph.fullscreen.isAvailable())
        } finally { scope.cancel() }
    }

    @Test fun isolatedLoadRechecksActualConsentAtSdkBoundary() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            val host = Any()
            var consent = true
            var revoke = true
            var modeActive = true
            var loads = 0
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) { loads++; callback(Result.success(Any())) }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) = Unit
            }
            val authority = AndroidAdInvocationAuthority(graph, { null }, { consent }, { host }, { true })
            authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend,
                scope, { 0L }, AdFormat.INTERSTITIAL, authorizeLoad = { action ->
                    if (revoke) consent = false
                    modeActive && authority.runRewarded(host, { modeActive }, action)
                })
            controller.load()
            assertEquals(0, loads)
            assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
            assertTrue(graph.fullscreen.isAvailable())
            revoke = false; consent = true; modeActive = false
            controller.load()
            assertEquals(0, loads)
            modeActive = true
            controller.load()
            assertEquals(1, loads)
            assertEquals(AdAvailability.READY, controller.state.value.availability)
        } finally { scope.cancel() }
    }

    @Test fun policyGatewayRequiresAuthorizationAndExactReadyIdentity(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            var stored: String? = null
            val storage = object : InterstitialPolicyStorage {
                override fun read(): String? = stored
                override fun write(record: String) { stored = record }
            }
            var elapsed = 10_000L
            var wall = 100 * 86_400_000L
            val policy = InterstitialPolicy(storage, InterstitialClock { PolicyTime(wall, elapsed, "boot") },
                InterstitialIntervalSource { 1_200_000L }, coordinator, graph.fullscreen,
                InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
                PolicyQuestionValidator { true }, PolicyLessonValidator { true })
            assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
            elapsed += 1_200_000; wall += 1_200_000
            assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
            elapsed += 1_800_000; wall += 1_800_000
            assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
            assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("one", 0)))
            assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("two", 0)))
            val handle = requireNotNull(policy.openTransition(InterstitialTransition("transition", TransitionKind.LESSON_CONTINUE, "two")))
            val ad = Any(); val host = Any()
            var shows = 0
            var finish: ((String) -> Unit)? = null
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) = callback(Result.success(ad))
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) {
                    shows++; finish = terminal
                }
            }
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend, scope, { 0L }, AdFormat.INTERSTITIAL)
            controller.load()
            val permit = (policy.commit(handle, "presentation") as InterstitialCommitResult.Committed).permit
            val actualAuthority = AndroidAdInvocationAuthority(graph, { policy }, { true }, { host }, { true })
            actualAuthority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
            var outsideWindow = false
            actualAuthority.withAuthorization(permit) { outsideWindow = true }
            assertFalse(outsideWindow)
            var allowed = false
            var retained: (() -> Unit)? = null
            val gateway = PolicyInterstitialGateway(controller, PolicyInvocationAuthorization { _, action ->
                if (allowed) action() else retained = action
            }, { true })
            val lease = LearnRouteLease()
            val original = requireNotNull(gateway.practiceReadyToken())
            assertEquals(LearnInvocation.NEVER_INVOKED, gateway.invokePracticeIfCurrent(permit, lease, original, { true }) { })
            retained!!()
            assertEquals(0, shows)
            allowed = true
            assertEquals(LearnInvocation.NEVER_INVOKED, gateway.invokePracticeIfCurrent(permit, lease, Any(), { true }) { })
            assertEquals(LearnInvocation.NEVER_INVOKED, gateway.invokePracticeIfCurrent(permit, lease, original, { false }) { })
            var terminal = 0
            assertEquals(LearnInvocation.STARTED, gateway.invokePracticeIfCurrent(permit, lease, original, { true }) { terminal++ })
            requireNotNull(finish)("dismissed")
            assertEquals(1, shows)
            assertEquals(1, terminal)
            assertEquals(PolicyDecision.Eligible, policy.presentationTerminated(permit))
        } finally { scope.cancel() }
    }
    @Test fun policyOwnedShowUsesExactAdAndLeavesGateToPolicy(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            var load: ((Result<Any>) -> Unit)? = null
            var finish: ((String) -> Unit)? = null
            var shows = 0
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) { load = callback }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) {
                    shows++; finish = terminal
                }
            }
            var host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend, scope, { 0L }, AdFormat.INTERSTITIAL)
            controller.load()
            val ad = Any()
            load!!(Result.success(ad))
            val token = requireNotNull(graph.fullscreen.tryAcquire(FullscreenOperation.INTERSTITIAL))
            assertEquals(LearnInvocation.NEVER_INVOKED, controller.showPolicyOwned(Any(), { true }) { })
            assertEquals(LearnInvocation.NEVER_INVOKED, controller.showPolicyOwned(ad, { false }) { })
            val originalHost = host
            assertEquals(LearnInvocation.NEVER_INVOKED, controller.showPolicyOwned(ad, { host = Any(); true }) { })
            host = originalHost
            var terminals = 0
            assertEquals(LearnInvocation.STARTED, controller.showPolicyOwned(ad, { true }) { terminals++ })
            assertEquals(1, shows)
            assertNull(controller.policyReadyToken())
            val callback = requireNotNull(finish)
            callback("dismissed")
            callback("duplicate")
            assertEquals(1, terminals)
            assertFalse(graph.fullscreen.isAvailable())
            assertTrue(graph.fullscreen.release(token))
        } finally { scope.cancel() }
    }

    @Test fun policyOwnedShowTreatsInvocationExceptionAsAmbiguous(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            val ad = Any()
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) = callback(Result.success(ad))
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) { error("ambiguous") }
            }
            val host = Any()
            val stable = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend, scope, { 0L }, AdFormat.INTERSTITIAL)
            stable.load()
            assertEquals(LearnInvocation.AMBIGUOUS, stable.showPolicyOwned(ad, { true }) { })
            assertNull(stable.policyReadyToken())
        } finally { scope.cancel() }
    }

    @Test fun failedAndStaleLoadsCannotProduceAReadyInterstitial() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            val loads = mutableListOf<(Result<Any>) -> Unit>()
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) { loads.add(callback) }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) = Unit
            }
            var time = 0L
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend, scope, { time }, AdFormat.INTERSTITIAL)
            controller.load()
            loads[0](Result.failure(IllegalStateException("offline")))
            assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
            controller.load()
            loads[0](Result.success(Any()))
            assertEquals(AdAvailability.LOADING, controller.state.value.availability)
            loads[1](Result.success(Any()))
            assertEquals(AdAvailability.READY, controller.state.value.availability)
            time = 3_600_000L
            controller.show()
            assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
            controller.load()
            time += 3_600_000L
            loads[2](Result.success(Any()))
            assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
        } finally { scope.cancel() }
    }
    @Test fun interstitialConsumesAdSharesGateAndNeverReportsReward() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
                graph.fullscreen, graph.requestPermission)
            var callback: ((Result<Any>) -> Unit)? = null
            var earned: ((String) -> Unit)? = null
            var terminal: ((String) -> Unit)? = null
            var loads = 0
            var shows = 0
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callbackValue: (Result<Any>) -> Unit) { loads++; callback = callbackValue }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminalValue: (String) -> Unit) {
                    shows++; earned = reward; terminal = terminalValue
                }
            }
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend, scope, { 0L }, AdFormat.INTERSTITIAL)
            controller.show()
            assertEquals(0, shows)
            controller.load()
            controller.load()
            assertEquals(1, loads)
            callback!!(Result.success(Any()))
            controller.show()
            assertEquals(1, shows)
            for (format in FullscreenOperation.entries) assertNull(graph.fullscreen.tryAcquire(format))
            earned!!("invalid")
            assertNull(controller.state.value.lastReward)
            assertTrue(controller.state.value.testEvidence.isEmpty())
            val oldTerminal = terminal!!
            oldTerminal("dismissed")
            assertTrue(graph.fullscreen.isAvailable())
            controller.show()
            assertEquals(1, shows)
            val next = requireNotNull(graph.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
            oldTerminal("stale")
            assertFalse(graph.fullscreen.isAvailable())
            assertTrue(graph.fullscreen.release(next))
            controller.load()
            callback!!(Result.success(Any()))
            controller.show()
            terminal!!("presentation failed")
            assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
            assertEquals("presentation failed", controller.state.value.result)
            assertTrue(graph.fullscreen.isAvailable())
        } finally { scope.cancel() }
    }
}
