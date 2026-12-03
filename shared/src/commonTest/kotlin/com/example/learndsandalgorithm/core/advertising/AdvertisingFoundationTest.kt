package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class AdvertisingFoundationTest {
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
