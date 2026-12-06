package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext

class AdvertisingSdkInitializerTest {
    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.add(block) }
        fun runAll() { while (true) (tasks.poll() ?: return).run() }
    }

    private fun coordinator(configuration: AdvertisingConfiguration = AdvertisingConfiguration.ENABLED,
        consent: AdvertisingConsent = AdvertisingConsent.GRANTED,
        entitlement: CommercialEntitlement = CommercialEntitlement.VERIFIED_NON_PREMIUM,
        platform: AdvertisingPlatform = AdvertisingPlatform.SUPPORTED,
        provider: CommercialEntitlementProvider = CommercialEntitlementProvider { entitlement },
        gate: FullscreenGate = FullscreenGate()) =
        AdvertisingCoordinator(configuration, platform, consent, provider, gate)

    @Test fun gatesPreventInitialization() = runBlocking {
        val calls = AtomicInteger()
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val graph = AppContainer(storage, premiumProvider = PremiumEntitlementProvider { false }).advertising
        assertEquals(CommercialEntitlement.UNKNOWN, graph.entitlementProvider.entitlement())
        for (c in listOf(coordinator(configuration = AdvertisingConfiguration.DISABLED),
            coordinator(consent = AdvertisingConsent.UNKNOWN),
            coordinator(consent = AdvertisingConsent.DENIED),
            coordinator(platform = AdvertisingPlatform.UNSUPPORTED),
            coordinator(entitlement = CommercialEntitlement.UNKNOWN),
            coordinator(entitlement = CommercialEntitlement.VERIFIED_PREMIUM),
            coordinator(provider = CommercialEntitlementProvider { error("unavailable") }), graph.coordinator)) {
            val initializer = AdvertisingSdkInitializer(c, SdkInitializationOwner()) { calls.incrementAndGet() }
            assertTrue(initializer.initializeIfAllowed() is InitializationResult.Blocked)
            assertEquals(SdkInitializationState.NOT_INITIALIZED, initializer.state())
        }
        assertEquals(0, calls.get())
    }

    @Test fun occupiedFullscreenAndProviderCancellationBlockInvocation() = runBlocking {
        val calls = AtomicInteger()
        val gate = FullscreenGate()
        val token = requireNotNull(gate.tryAcquire(FullscreenOperation.CONSENT))
        try {
            val busy = AdvertisingSdkInitializer(coordinator(gate = gate), SdkInitializationOwner()) { calls.incrementAndGet() }
            assertEquals(InitializationResult.Blocked(AdvertisingEligibility.FULLSCREEN_BUSY), busy.initializeIfAllowed())
        } finally { gate.release(token) }
        val cancelled = AdvertisingSdkInitializer(coordinator(provider = CommercialEntitlementProvider {
            throw CancellationException("provider cancelled")
        }), SdkInitializationOwner()) { calls.incrementAndGet() }
        try { cancelled.initializeIfAllowed(); fail("Expected cancellation") }
        catch (_: CancellationException) { }
        assertEquals(SdkInitializationState.NOT_INITIALIZED, cancelled.state())
        assertEquals(0, calls.get())
    }

    @Test fun cancellationBeforeDispatcherRunsPreventsCommitment() = runBlocking {
        val dispatcher = QueuedDispatcher()
        val calls = AtomicInteger()
        val initializer = AdvertisingSdkInitializer(coordinator(), SdkInitializationOwner(), dispatcher) { calls.incrementAndGet() }
        val caller = launch(start = CoroutineStart.UNDISPATCHED) { initializer.initializeIfAllowed() }
        caller.cancel()
        dispatcher.runAll()
        caller.join()
        assertTrue(caller.isCancelled)
        assertEquals(0, calls.get())
        assertEquals(SdkInitializationState.NOT_INITIALIZED, initializer.state())
    }

    @Test fun cancellationDuringEligibilityPreventsCommitment() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val initializer = AdvertisingSdkInitializer(coordinator(provider = CommercialEntitlementProvider {
            entered.complete(Unit)
            awaitCancellation()
        }), SdkInitializationOwner()) { calls.incrementAndGet() }
        val caller = launch { initializer.initializeIfAllowed() }
        entered.await()
        caller.cancelAndJoin()
        assertEquals(0, calls.get())
        assertEquals(SdkInitializationState.NOT_INITIALIZED, initializer.state())
    }

    @Test fun eligibilityIsReadAfterDispatcherScheduling() = runBlocking {
        val dispatcher = QueuedDispatcher()
        val entitlement = AtomicReference(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        val calls = AtomicInteger()
        val coordinator = coordinator(provider = CommercialEntitlementProvider { entitlement.get() })
        val initializer = AdvertisingSdkInitializer(coordinator, SdkInitializationOwner(), dispatcher) { calls.incrementAndGet() }
        val result = async(start = CoroutineStart.UNDISPATCHED) { initializer.initializeIfAllowed() }
        entitlement.set(CommercialEntitlement.VERIFIED_PREMIUM)
        dispatcher.runAll()
        assertEquals(InitializationResult.Blocked(AdvertisingEligibility.ENTITLEMENT_UNVERIFIED), result.await())
        assertEquals(0, calls.get())
        assertEquals(SdkInitializationState.NOT_INITIALIZED, initializer.state())
    }

    @Test fun synchronousCompletionIsReported() = runBlocking {
        val initializer = AdvertisingSdkInitializer(coordinator(), SdkInitializationOwner()) { it() }
        assertEquals(InitializationResult.State(SdkInitializationState.COMPLETION_CALLBACK_RECEIVED), initializer.initializeIfAllowed())
    }

    @Test fun cancellationThrownByInvocationPropagatesAndDoesNotPermitRetry() = runBlocking {
        val calls = AtomicInteger()
        val initializer = AdvertisingSdkInitializer(coordinator(), SdkInitializationOwner()) {
            calls.incrementAndGet()
            throw CancellationException("SDK invocation cancelled")
        }
        try { initializer.initializeIfAllowed(); fail("Expected cancellation") }
        catch (_: CancellationException) { }
        assertEquals(SdkInitializationState.INVOCATION_FAILED, initializer.state())
        assertEquals(InitializationResult.State(SdkInitializationState.INVOCATION_FAILED), initializer.initializeIfAllowed())
        assertEquals(1, calls.get())
    }

    @Test fun concurrentFacadesShareOneAttemptAndCallbackCompletesIt() = runBlocking {
        val owner = SdkInitializationOwner()
        val calls = AtomicInteger()
        lateinit var callback: () -> Unit
        val first = AdvertisingSdkInitializer(coordinator(), owner) { calls.incrementAndGet(); callback = it }
        val second = AdvertisingSdkInitializer(coordinator(), owner) { calls.incrementAndGet(); callback = it }
        val results = (1..20).map { async(Dispatchers.Default) {
            (if (it % 2 == 0) first else second).initializeIfAllowed()
        } }.awaitAll()
        assertEquals(1, calls.get())
        assertTrue(results.all { it == InitializationResult.State(SdkInitializationState.INITIALIZING) })
        callback()
        callback()
        assertEquals(SdkInitializationState.COMPLETION_CALLBACK_RECEIVED, first.state())
        assertEquals(InitializationResult.State(SdkInitializationState.COMPLETION_CALLBACK_RECEIVED), second.initializeIfAllowed())
        assertEquals(1, calls.get())
        assertEquals(SdkInitializationState.NOT_INITIALIZED, SdkInitializationOwner().snapshot())
    }

    @Test fun failureIsTerminalAndLateCallbackCannotOverwriteIt() = runBlocking {
        lateinit var callback: () -> Unit
        val calls = AtomicInteger()
        val initializer = AdvertisingSdkInitializer(coordinator(), SdkInitializationOwner()) {
            callback = it; calls.incrementAndGet(); error("failure")
        }
        assertEquals(InitializationResult.State(SdkInitializationState.INVOCATION_FAILED), initializer.initializeIfAllowed())
        callback()
        assertEquals(SdkInitializationState.INVOCATION_FAILED, initializer.state())
        initializer.initializeIfAllowed()
        assertEquals(1, calls.get())
    }

    @Test fun cancellingCallerDoesNotPermitAnotherAttempt() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val unblock = CountDownLatch(1)
        val calls = AtomicInteger()
        val owner = SdkInitializationOwner()
        val initializer = AdvertisingSdkInitializer(coordinator(), owner) {
            calls.incrementAndGet(); entered.complete(Unit); unblock.await()
        }
        val caller = launch { initializer.initializeIfAllowed() }
        try {
            entered.await()
            caller.cancel()
            val other = AdvertisingSdkInitializer(coordinator(), owner) { calls.incrementAndGet() }
            assertEquals(InitializationResult.State(SdkInitializationState.INITIALIZING), other.initializeIfAllowed())
        } finally { unblock.countDown() }
        caller.join()
        assertEquals(1, calls.get())
        assertEquals(SdkInitializationState.INITIALIZING, initializer.state())
    }
}
