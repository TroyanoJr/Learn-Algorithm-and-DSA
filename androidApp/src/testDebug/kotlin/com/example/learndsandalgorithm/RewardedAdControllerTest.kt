package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class RewardedAdControllerTest {
    @Test fun lateAndDuplicateCallbacksKeepTheirOwnPresentationIdentity() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, fake, scope, { 0L })
            controller.load(); fake.loads.last()(Result.success(Any())); controller.show()
            val rewardA = fake.reward
            fake.terminal("dismissed")
            assertTrue(controller.state.value.testEvidence.isEmpty())
            controller.load(); fake.loads.last()(Result.success(Any())); controller.show()
            fake.reward("B"); fake.reward("duplicate B")
            rewardA("A"); rewardA("duplicate A")
            val items = controller.state.value.testEvidence
            assertEquals(2, items.size)
            assertNotEquals(items[0].presentationId, items[1].presentationId)
            assertNotEquals(items[0].sessionId, items[1].sessionId)
            assertNotEquals(items[0].eventId, items[1].eventId)
            assertTrue(items.all { it.provenance == RewardProvenance.GOOGLE_OFFICIAL_TEST_AD && it.lessonId == null })
            assertEquals("B", controller.state.value.lastReward)
        } finally { scope.cancel() }
    }
    @Test fun rewardEvidenceDoesNotWriteMonetizationStorage() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            var writes = 0
            val storage = object : MonetizationStorage {
                override fun read(): String? = null
                override fun write(record: String) { writes++ }
            }
            val graph = AdvertisingFoundation()
            AppContainer(storage, advertisingOverride = graph)
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, fake, scope, { 0L })
            controller.load()
            fake.loads.single()(Result.success(Any()))
            controller.show()
            fake.reward("test reward")
            fake.terminal("dismissed")
            assertEquals("test reward", controller.state.value.lastReward)
            assertEquals(0, writes)
        } finally { scope.cancel() }
    }
    private class Fake : FullscreenAdBackend<Any, Any> {
        val loads = mutableListOf<(Result<Any>) -> Unit>()
        var shows = 0
        lateinit var reward: (String) -> Unit
        lateinit var terminal: (String) -> Unit
        override fun load(callback: (Result<Any>) -> Unit) { loads += callback }
        override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) {
            shows++
            this.reward = reward
            this.terminal = terminal
        }
    }

    @Test fun loadAndCallbacksRespectOwnershipAndRewardEvidence() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, fake, scope, { 0L })
            controller.load()
            controller.load()
            assertEquals(1, fake.loads.size)
            fake.loads[0](Result.failure(IllegalStateException("offline")))
            controller.load()
            fake.loads[0](Result.success(Any()))
            assertEquals(AdAvailability.LOADING, controller.state.value.availability)
            fake.loads[1](Result.success(Any()))
            assertEquals(AdAvailability.READY, controller.state.value.availability)
            controller.show()
            assertEquals(1, fake.shows)
            assertNull(graph.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
            controller.show()
            assertEquals(1, fake.shows)
            fake.reward("reward")
            fake.reward("duplicate")
            assertEquals("reward", controller.state.value.lastReward)
            val oldTerminal = fake.terminal
            oldTerminal("dismissed")
            val other = requireNotNull(graph.fullscreen.tryAcquire(FullscreenOperation.PRIVACY_OPTIONS))
            oldTerminal("duplicate")
            assertFalse(graph.fullscreen.isAvailable())
            assertTrue(graph.fullscreen.release(other))
        } finally { scope.cancel() }
    }

    @Test fun consentRevocationAndExpiryPreventPresentation() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            val host = Any()
            var time = 0L
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, fake, scope, { time })
            controller.load()
            fake.loads.single()(Result.success(Any()))
            graph.requestPermission.update(AdvertisingConsent.DENIED)
            controller.show()
            assertEquals(0, fake.shows)
            assertTrue(graph.fullscreen.isAvailable())
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            time = 3_600_000L
            controller.show()
            assertEquals(0, fake.shows)
            assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
        } finally { scope.cancel() }
    }

    @Test fun missingHostAndUninitializedSdkDoNotInvokeBackend() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            var initialized = false
            var host: Any? = null
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { initialized }, { host }, fake, scope, { 0L })
            controller.show()
            controller.load()
            assertTrue(fake.loads.isEmpty())
            initialized = true
            controller.load()
            fake.loads.single()(Result.success(Any()))
            controller.show()
            assertEquals(0, fake.shows)
            assertTrue(graph.fullscreen.isAvailable())
            host = Any()
            controller.show()
            assertEquals(1, fake.shows)
            fake.terminal("dismissed")
            assertNull(controller.state.value.lastReward)
        } finally { scope.cancel() }
    }

    @Test fun disabledUnsupportedAndUnverifiedEntitlementsCannotLoad() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val cases = listOf(
                Triple(AdvertisingConfiguration.DISABLED, AdvertisingPlatform.SUPPORTED, CommercialEntitlement.VERIFIED_NON_PREMIUM),
                Triple(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.UNSUPPORTED, CommercialEntitlement.VERIFIED_NON_PREMIUM),
                Triple(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED, CommercialEntitlement.UNKNOWN),
                Triple(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED, CommercialEntitlement.VERIFIED_PREMIUM))
            for ((configuration, platform, entitlement) in cases) {
                val fake = Fake()
                val coordinator = AdvertisingCoordinator(configuration, platform, AdvertisingConsent.UNKNOWN,
                    CommercialEntitlementProvider { entitlement }, graph.fullscreen, graph.requestPermission)
                val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { Any() }, fake, scope, { 0L })
                controller.load()
                assertTrue(fake.loads.isEmpty())
                assertEquals(AdAvailability.UNAVAILABLE, controller.state.value.availability)
            }
        } finally { scope.cancel() }
    }

    @Test fun replacementDuringEligibilityAbortsAndReleasesToken() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            var verify: CompletableDeferred<Unit>? = null
            val entered = CompletableDeferred<Unit>()
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider {
                    verify?.let { entered.complete(Unit); it.await() }
                    CommercialEntitlement.VERIFIED_NON_PREMIUM
                }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            var host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, fake, scope, { 0L })
            controller.load()
            fake.loads.single()(Result.success(Any()))
            verify = CompletableDeferred()
            val attempt = launch { controller.show() }
            entered.await()
            assertFalse(graph.fullscreen.isAvailable())
            host = Any()
            verify!!.complete(Unit)
            attempt.join()
            assertEquals(0, fake.shows)
            assertTrue(graph.fullscreen.isAvailable())
        } finally { scope.cancel() }
    }

    @Test fun callerCancellationDoesNotEndAnActivePresentationAndLateRewardIsRetained() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            val fake = Fake()
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, fake, scope, { 0L })
            controller.load()
            fake.loads.single()(Result.success(Any()))
            val caller = launch(start = CoroutineStart.UNDISPATCHED) { controller.show(); awaitCancellation() }
            caller.cancelAndJoin()
            assertFalse(graph.fullscreen.isAvailable())
            fake.terminal("dismissed")
            fake.reward("late reward")
            assertEquals("late reward", controller.state.value.lastReward)
            assertTrue(graph.fullscreen.isAvailable())
        } finally { scope.cancel() }
    }

    @Test fun invocationExceptionDoesNotPretendAnAlreadyStartedAdEnded() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val graph = AdvertisingFoundation()
            graph.requestPermission.update(AdvertisingConsent.GRANTED)
            val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, graph.fullscreen, graph.requestPermission)
            var savedTerminal: ((String) -> Unit)? = null
            val backend = object : FullscreenAdBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) = callback(Result.success(Any()))
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) {
                    savedTerminal = terminal
                    error("ambiguous invocation failure")
                }
            }
            val host = Any()
            val controller = FullscreenAdController(coordinator, graph.fullscreen, { true }, { host }, backend, scope, { 0L })
            controller.load()
            controller.show()
            assertFalse(graph.fullscreen.isAvailable())
            savedTerminal!!("terminal")
            assertTrue(graph.fullscreen.isAvailable())
        } finally { scope.cancel() }
    }
}
