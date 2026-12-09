package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class BillingFoundationTest {
    @Test
    fun entitlementStartsUnknownAndFailsExplicitlyUntilVerified(): Unit = runBlocking {
        val source = ReactiveBillingEntitlementSource()

        assertEquals(CommercialEntitlement.UNKNOWN, source.state.value)
        assertFailsWith<EntitlementVerificationUnavailableException> {
            source.hasVerifiedLifetimePremium()
        }
    }

    @Test
    fun verifiedEntitlementMapsToExistingPremiumProviderContract(): Unit = runBlocking {
        val source = ReactiveBillingEntitlementSource()

        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, source.state.value)
        assertTrue(source.hasVerifiedLifetimePremium())

        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, source.state.value)
        assertFalse(source.hasVerifiedLifetimePremium())
    }

    @Test
    fun stateFlowPublishesTransitionsWithoutExposingMutableState(): Unit = runBlocking {
        val source = ReactiveBillingEntitlementSource()
        val exposed = source.state

        assertEquals(CommercialEntitlement.UNKNOWN, exposed.value)
        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, exposed.value)
        source.publishFromTrustedBilling(CommercialEntitlement.UNKNOWN)
        assertEquals(CommercialEntitlement.UNKNOWN, exposed.value)
        assertFailsWith<EntitlementVerificationUnavailableException> {
            source.hasVerifiedLifetimePremium()
        }
    }

    @Test
    fun collectorObservesEachEntitlementTransitionWhenGivenCollectionTime(): Unit = runBlocking {
        val source = ReactiveBillingEntitlementSource()
        val observed = Channel<CommercialEntitlement>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            source.state.take(3).collect { observed.send(it) }
        }

        assertEquals(CommercialEntitlement.UNKNOWN, observed.receive())
        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, observed.receive())
        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, observed.receive())
        collector.join()
    }

    @Test
    fun connectionSnapshotRejectsIncoherentCombinations() {
        assertFailsWith<IllegalArgumentException> {
            BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.UNKNOWN, null)
        }
        assertFailsWith<IllegalArgumentException> {
            BillingConnectionSnapshot(BillingConnectionState.FAILED, BillingAvailability.UNAVAILABLE, null)
        }
    }

    @Test
    fun commercialProviderObservesSameStateAsPremiumProvider(): Unit = runBlocking {
        val source = ReactiveBillingEntitlementSource()
        assertEquals(CommercialEntitlement.UNKNOWN, source.entitlement())
        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, source.entitlement())
        assertTrue(source.hasVerifiedLifetimePremium())
        source.publishFromTrustedBilling(CommercialEntitlement.VERIFIED_NON_PREMIUM)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, source.entitlement())
        assertFalse(source.hasVerifiedLifetimePremium())
    }
}
