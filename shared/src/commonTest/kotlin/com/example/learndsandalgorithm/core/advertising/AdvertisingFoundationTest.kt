package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class AdvertisingFoundationTest {
    @Test fun fullscreenObserverSeesOnlyActualOwnershipChanges(): Unit = runBlocking {
        val gate = FullscreenGate()
        val events = mutableListOf<Boolean>()
        val observer = object : FullscreenBoundaryObserver {
            override fun changed(occupied: Boolean) { events.add(occupied) }
            override fun observationLost() { fail("Unexpected observation loss") }
        }
        assertTrue(gate.observe(observer))
        assertTrue(gate.observe(observer))
        assertFalse(gate.observe(object : FullscreenBoundaryObserver {
            override fun changed(occupied: Boolean) = Unit
            override fun observationLost() = Unit
        }))
        val owner = assertNotNull(gate.tryAcquire(FullscreenOperation.CONSENT))
        assertNull(gate.tryAcquire(FullscreenOperation.REWARDED))
        assertFalse(gate.release(FullscreenGate.Token(FullscreenOperation.CONSENT)))
        assertTrue(gate.release(owner))
        assertFalse(gate.release(owner))
        assertEquals(listOf(false, true, false), events)
    }
    @Test fun requiredConsentFormAndRevocationRejectInvocation(): Unit {
        val permission = AdvertisingPermissionState()
        var invocations = 0
        assertFalse(permission.runIfPermitted { invocations++ })
        permission.update(AdvertisingConsent.GRANTED, requiredFormPending = true)
        assertFalse(permission.runIfPermitted { invocations++ })
        permission.update(AdvertisingConsent.GRANTED)
        assertTrue(permission.runIfPermitted { invocations++ })
        permission.update(AdvertisingConsent.DENIED)
        assertFalse(permission.runIfPermitted { invocations++ })
        assertEquals(1, invocations)
    }
    @Test fun navigationActionIsAtomicAgainstFullscreenAcquisition() = runBlocking {
        val gate = FullscreenGate()
        val acquired = CompletableDeferred<FullscreenGate.Token?>()
        assertTrue(gate.runIfAvailable {
            launch(start = CoroutineStart.UNDISPATCHED) { acquired.complete(gate.tryAcquire(FullscreenOperation.REWARDED)) }
            assertFalse(acquired.isCompleted)
        })
        val token = assertNotNull(acquired.await())
        var navigated = false
        assertFalse(gate.runIfAvailable { navigated = true })
        assertFalse(navigated)
        assertTrue(gate.release(token))
    }
    @Test fun onlyExactFullscreenOwnerCanRevalidateEligibility(): Unit = runBlocking {
        val gate = FullscreenGate()
        val coordinator = coordinator(gate = gate)
        val owner = assertNotNull(gate.tryAcquire(FullscreenOperation.REWARDED))
        assertEquals(AdvertisingEligibility.FULLSCREEN_BUSY, coordinator.eligibility())
        assertEquals(AdvertisingEligibility.PERMITTED, coordinator.eligibility(owner))
        assertEquals(AdvertisingEligibility.FULLSCREEN_BUSY, coordinator.eligibility(FullscreenGate.Token(FullscreenOperation.REWARDED)))
        assertTrue(gate.release(owner))
        assertEquals(AdvertisingEligibility.FULLSCREEN_BUSY, coordinator.eligibility(owner))
        val consent = assertNotNull(gate.tryAcquire(FullscreenOperation.CONSENT))
        assertEquals(AdvertisingEligibility.FULLSCREEN_BUSY, coordinator.eligibility(consent))
        assertTrue(gate.release(consent))
    }
    @Test fun permissionRevokedDuringEntitlementVerificationIsBlocked(): Unit = runBlocking {
        val permission = AdvertisingPermissionState().also { it.update(AdvertisingConsent.GRANTED) }
        val entered = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider {
                entered.complete(Unit)
                resume.await()
                CommercialEntitlement.VERIFIED_NON_PREMIUM
            }, FullscreenGate(), permission)
        val result = async { coordinator.eligibility() }
        entered.await()
        permission.update(AdvertisingConsent.DENIED)
        resume.complete(Unit)
        assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, result.await())
    }
    @Test fun injectedAdvertisingFoundationSurvivesContainerRecreation(): Unit = runBlocking {
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val processFoundation = AdvertisingFoundation()
        val first = AppContainer(storage, advertisingOverride = processFoundation)
        val owner = assertNotNull(first.advertising.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        val recreated = AppContainer(storage, advertisingOverride = processFoundation)
        assertSame(first.advertising, recreated.advertising)
        assertNull(recreated.advertising.fullscreen.tryAcquire(FullscreenOperation.INTERSTITIAL))
        assertTrue(recreated.advertising.fullscreen.release(owner))
    }
    @Test fun changingRequestPermissionIsObservedWithoutReplacingGate(): Unit = runBlocking {
        val state = AdvertisingPermissionState()
        val gate = FullscreenGate()
        val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, gate, state)
        assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator.eligibility())
        state.update(AdvertisingConsent.GRANTED)
        assertEquals(AdvertisingEligibility.PERMITTED, coordinator.eligibility())
        val token = assertNotNull(gate.tryAcquire(FullscreenOperation.CONSENT))
        state.update(AdvertisingConsent.DENIED)
        assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator.eligibility())
        assertFalse(gate.isAvailable())
        assertTrue(gate.release(token))
        assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator.eligibility())
    }

    @Test fun requestPermissionProviderFailureIsFailClosedAndCancellationPropagates(): Unit = runBlocking {
        fun coordinator(provider: AdvertisingConsentProvider) = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED,
            AdvertisingPlatform.SUPPORTED, AdvertisingConsent.UNKNOWN,
            CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM }, FullscreenGate(), provider)
        assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED,
            coordinator(AdvertisingConsentProvider { error("unavailable") }).eligibility())
        assertFailsWith<CancellationException> {
            coordinator(AdvertisingConsentProvider { throw CancellationException("cancelled") }).eligibility()
        }
    }
    private fun coordinator(
        configuration: AdvertisingConfiguration = AdvertisingConfiguration.ENABLED,
        platform: AdvertisingPlatform = AdvertisingPlatform.SUPPORTED,
        consent: AdvertisingConsent = AdvertisingConsent.GRANTED,
        entitlement: CommercialEntitlementProvider = CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
        gate: FullscreenGate = FullscreenGate()
    ) = AdvertisingCoordinator(configuration, platform, consent, entitlement, gate)

    @Test fun eligibilityRequiresEveryGate(): Unit = runBlocking {
        assertEquals(AdvertisingEligibility.PERMITTED, coordinator().eligibility())
        assertEquals(AdvertisingEligibility.CONFIGURATION_DISABLED, coordinator(configuration = AdvertisingConfiguration.DISABLED).eligibility())
        assertEquals(AdvertisingEligibility.PLATFORM_UNSUPPORTED, coordinator(platform = AdvertisingPlatform.UNSUPPORTED).eligibility())
        for (consent in listOf(AdvertisingConsent.UNKNOWN, AdvertisingConsent.DENIED))
            assertEquals(AdvertisingEligibility.CONSENT_NOT_GRANTED, coordinator(consent = consent).eligibility())
        for (entitlement in listOf(CommercialEntitlement.UNKNOWN, CommercialEntitlement.VERIFIED_PREMIUM))
            assertEquals(AdvertisingEligibility.ENTITLEMENT_UNVERIFIED, coordinator(entitlement = CommercialEntitlementProvider { entitlement }).eligibility())
        assertEquals(AdvertisingEligibility.ENTITLEMENT_UNVERIFIED,
            coordinator(entitlement = CommercialEntitlementProvider { error("billing unavailable") }).eligibility())
        assertFailsWith<CancellationException> {
            coordinator(entitlement = CommercialEntitlementProvider { throw CancellationException("cancelled") }).eligibility()
        }
    }

    @Test fun allFullscreenOperationsExcludeEachOtherAndRequireExactOwner(): Unit = runBlocking {
        val gate = FullscreenGate()
        for (operation in FullscreenOperation.entries) {
            val token = assertNotNull(gate.tryAcquire(operation))
            for (other in FullscreenOperation.entries) assertNull(gate.tryAcquire(other))
            assertEquals(AdvertisingEligibility.FULLSCREEN_BUSY, coordinator(gate = gate).eligibility())
            assertFalse(gate.release(FullscreenGate.Token(operation)))
            assertFalse(gate.isAvailable())
            assertTrue(gate.release(token))
            assertFalse(gate.release(token))
            val next = assertNotNull(gate.tryAcquire(operation))
            assertFalse(gate.release(token))
            assertFalse(gate.isAvailable())
            assertTrue(gate.release(next))
            assertEquals(AdvertisingEligibility.PERMITTED, coordinator(gate = gate).eligibility())
        }
    }

    @Test fun purchaseExcludesEveryExistingFullscreenOperationInBothDirections(): Unit = runBlocking {
        val competitors = FullscreenOperation.entries.filter { it != FullscreenOperation.PURCHASE }

        for (operation in competitors) {
            val purchaseGate = FullscreenGate()
            val purchaseOwner = assertNotNull(purchaseGate.tryAcquire(FullscreenOperation.PURCHASE))
            assertNull(purchaseGate.tryAcquire(operation))
            assertFalse(purchaseGate.release(FullscreenGate.Token(FullscreenOperation.PURCHASE)))
            assertFalse(purchaseGate.release(FullscreenGate.Token(operation)))
            assertTrue(purchaseGate.release(purchaseOwner))

            val operationGate = FullscreenGate()
            val operationOwner = assertNotNull(operationGate.tryAcquire(operation))
            assertNull(operationGate.tryAcquire(FullscreenOperation.PURCHASE))
            assertFalse(operationGate.release(FullscreenGate.Token(FullscreenOperation.PURCHASE)))
            assertFalse(operationGate.release(FullscreenGate.Token(operation)))
            assertTrue(operationGate.release(operationOwner))
        }
    }

    @Test fun concurrentAcquisitionsHaveExactlyOneWinner(): Unit = runBlocking {
        val gate = FullscreenGate()
        val start = CompletableDeferred<Unit>()
        val ready = List(32) { CompletableDeferred<Unit>() }
        val attempts = ready.mapIndexed { index, signal -> async(Dispatchers.Default) {
            signal.complete(Unit)
            start.await()
            gate.tryAcquire(FullscreenOperation.entries[index % FullscreenOperation.entries.size])
        } }
        ready.forEach { it.await() }
        start.complete(Unit)
        val owners = attempts.awaitAll().filterNotNull()
        assertEquals(1, owners.size)
        assertTrue(gate.release(owners.single()))
        assertNotNull(gate.tryAcquire(FullscreenOperation.REWARDED))
    }

    @Test fun cancelledContenderCannotReleaseExistingOwner(): Unit = runBlocking {
        val gate = FullscreenGate()
        val owner = assertNotNull(gate.tryAcquire(FullscreenOperation.REWARDED))
        val entered = CompletableDeferred<Unit>()
        val contender = launch {
            assertNull(gate.tryAcquire(FullscreenOperation.CONSENT))
            entered.complete(Unit)
            CompletableDeferred<Unit>().await()
        }
        entered.await()
        contender.cancelAndJoin()
        assertFalse(gate.isAvailable())
        assertTrue(gate.release(owner))
    }

    @Test fun disabledGatewayAndContainerCannotRequestOrGrantAdvertising(): Unit = runBlocking {
        var writes = 0
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) { writes++ }
        }
        val normal = AppContainer(storage, premiumProvider = PremiumEntitlementProvider { false })
        val debug = AppContainer(storage, true, premiumProvider = PremiumEntitlementProvider { false })
        assertNotSame(normal.advertising, debug.advertising)
        assertNotSame(normal.advertising.fullscreen, debug.advertising.fullscreen)
        val debugOwner = assertNotNull(debug.advertising.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        assertTrue(normal.advertising.fullscreen.isAvailable())
        assertTrue(debug.advertising.fullscreen.release(debugOwner))
        for (graph in listOf(normal.advertising, debug.advertising)) {
            assertEquals(CommercialEntitlement.UNKNOWN, graph.entitlementProvider.entitlement())
            assertEquals(AdvertisingEligibility.CONFIGURATION_DISABLED, graph.coordinator.eligibility())
            repeat(2) { for (format in AdFormat.entries) {
                assertEquals(AdAvailability.DISABLED, graph.gateway.availability(format))
                assertEquals(AdRequestResult.DISABLED, graph.gateway.present(format))
            } }
            assertTrue(graph.fullscreen.isAvailable())
        }
        assertEquals(0, writes)
    }
}
