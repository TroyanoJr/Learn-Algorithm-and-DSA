package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import com.example.learndsandalgorithm.core.billing.*
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import kotlin.test.*
import androidx.compose.ui.unit.dp

class PremiumScreenTest {
    private class Storage : MonetizationStorage {
        var record: String? = null
        var writes = 0
        override fun read() = record
        override fun write(record: String) { writes++; this.record = record }
    }
    private fun repository(storage: Storage, provider: PremiumEntitlementProvider) =
        MonetizationRepository(ContentRepositoryImpl { error("Content is not needed") }, storage, premium = provider)

    @Test fun commercialObservationNeverTreatsUnknownAsFreeOrActive() {
        assertEquals(PremiumEntitlementState.ACTIVE, observedPremiumState(CommercialEntitlement.VERIFIED_PREMIUM))
        assertEquals(PremiumEntitlementState.FREE, observedPremiumState(CommercialEntitlement.VERIFIED_NON_PREMIUM))
        val unknown = observedPremiumState(CommercialEntitlement.UNKNOWN)
        assertEquals(PremiumEntitlementState.FAILED, unknown)
        assertFalse(showPremiumPurchase(unknown))
        assertFalse(premiumSettingsPresentation(unknown).showUpgrade)
    }

    @Test fun unknownPremiumDoesNotInvalidateIndependentPass() {
        val target = com.example.learndsandalgorithm.domain.model.PassTarget(
            com.example.learndsandalgorithm.domain.model.PassKind.LESSON, "lesson_arrays_4")
        val pass = com.example.learndsandalgorithm.data.repository.AccessPassInfo(target.kind, target.id, "Arrays", 200L)
        val data = MyPassesData(null, 100L, true, listOf(pass), emptyList(), 1)
        assertTrue(validMyPassAction(data, MyPassAction.OPEN_LESSON, target, 199L))
        assertFalse(validMyPassAction(data, MyPassAction.OPEN_LESSON, target, 200L))
        assertFalse(validMyPassAction(data.copy(storageAvailable = false), MyPassAction.OPEN_LESSON, target, 199L))
        assertFalse(validMyPassAction(data, MyPassAction.PREMIUM, null, 199L))
    }

    @Test fun heroAdaptsWithinReadableBounds() {
        assertEquals(72.dp, premiumHeroHeight(400.dp))
        assertTrue(premiumHeroHeight(800.dp) in 103.dp..105.dp)
        assertEquals(120.dp, premiumHeroHeight(1200.dp))
    }

    @Test fun statesDistinguishLoadingFreeActiveAndFailure() {
        assertEquals("Checking Premium status", premiumSettingsPresentation(PremiumEntitlementState.LOADING).title)
        assertFalse(showPremiumPurchase(PremiumEntitlementState.LOADING))
        assertEquals("Learn DSA Premium", premiumSettingsPresentation(PremiumEntitlementState.FREE).title)
        assertTrue(premiumSettingsPresentation(PremiumEntitlementState.FREE).showUpgrade)
        assertTrue(showPremiumPurchase(PremiumEntitlementState.FREE))
        assertEquals("Active", premiumSettingsPresentation(PremiumEntitlementState.ACTIVE).detail)
        assertFalse(premiumSettingsPresentation(PremiumEntitlementState.ACTIVE).showUpgrade)
        assertFalse(showPremiumPurchase(PremiumEntitlementState.ACTIVE))
        assertEquals("Premium status unavailable", premiumSettingsPresentation(PremiumEntitlementState.FAILED).title)
        assertFalse(showPremiumPurchase(PremiumEntitlementState.FAILED))
    }

    @Test fun verifiedEntitlementAndProviderFailuresAreNotConflated(): Unit = runBlocking {
        val storage = Storage()
        var premium = false
        val repo = repository(storage, PremiumEntitlementProvider { premium })
        assertEquals(PremiumEntitlementState.FREE, loadPremiumEntitlement(repo))
        premium = true
        assertEquals(PremiumEntitlementState.ACTIVE, loadPremiumEntitlement(repo))
        storage.record = "corrupt temporary pass record"
        assertEquals(PremiumEntitlementState.ACTIVE, loadPremiumEntitlement(repo))
        val failed = repository(Storage(), PremiumEntitlementProvider { error("provider unavailable") })
        assertEquals(PremiumEntitlementState.FAILED, loadPremiumEntitlement(failed))
        val cancelled = repository(Storage(), PremiumEntitlementProvider { throw CancellationException("cancel") })
        assertFailsWith<CancellationException> { loadPremiumEntitlement(cancelled) }
    }

    @Test fun unavailableActionsDoNotChangeEntitlementOrStorage(): Unit = runBlocking {
        val storage = Storage()
        val repository = repository(storage, PremiumEntitlementProvider { false })
        val initial = loadPremiumEntitlement(repository)
        PremiumPlaceholderAction.entries.forEach { action ->
            assertTrue(premiumPlaceholderMessage(action).contains("not available"))
        }
        assertEquals(initial, loadPremiumEntitlement(repository))
        assertEquals(PremiumEntitlementState.FREE, initial)
        assertEquals(0, storage.writes)
        assertNull(storage.record)
    }
    private class CommerceFixture(enabled: Boolean = true) {
        val connection = MutableStateFlow(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null))
        val snapshot = MutableStateFlow(LifetimePurchaseSnapshot(product = LifetimeProductState.Available(
            LifetimePurchaseProduct(LIFETIME_PREMIUM_PRODUCT_ID, "\u20AC4,49", "EUR", 4490000L, "offer"))))
        val recovery = MutableStateFlow(PurchaseCheckStatus.IDLE)
        var verified = CommercialEntitlement.VERIFIED_NON_PREMIUM
        var onVerify: () -> Unit = {}
        var checks = 0
        var launches = 0
        var restores = 0
        var refreshes = 0
        val actions = PremiumBillingActions(enabled, connection, snapshot, recovery,
            CommercialEntitlementProvider { checks++; onVerify(); verified },
            { refreshes++ }, { launches++; LifetimePurchaseOutcome.FLOW_ACTIVE },
            { restores++; recovery.value = PurchaseCheckStatus.CHECKING })
    }

    @Test fun homePurchaseMessageUsesCapabilityAndActualStoreState() {
        val f = CommerceFixture()
        assertEquals("Purchases are not available yet.", purchaseCapabilityMessage(false, f.connection.value, f.snapshot.value))
        assertTrue(purchaseCapabilityMessage(true, f.connection.value, f.snapshot.value).contains("\u20AC4,49"))
        f.snapshot.value = LifetimePurchaseSnapshot(product = LifetimeProductState.Loading)
        assertEquals("Loading store price…", purchaseCapabilityMessage(true, f.connection.value, f.snapshot.value))
        f.snapshot.value = LifetimePurchaseSnapshot(product = LifetimeProductState.Unavailable)
        assertEquals("Store product unavailable.", purchaseCapabilityMessage(true, f.connection.value, f.snapshot.value))
        assertFalse(purchaseAvailable(f.connection.value, f.snapshot.value, f.recovery.value))
        f.snapshot.value = f.snapshot.value.copy(purchaseRequestPending = true)
        assertEquals("Purchase in progress.", purchaseCapabilityMessage(true, f.connection.value, f.snapshot.value))
        f.snapshot.value = LifetimePurchaseSnapshot()
        f.connection.value = BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null)
        assertEquals("Store unavailable.", purchaseCapabilityMessage(true, f.connection.value, f.snapshot.value))
    }

    @Test fun localizedPriceRequiresCurrentConnectedProduct() {
        val f = CommerceFixture()
        assertEquals("\u20AC4,49", localizedLifetimePrice(f.connection.value, f.snapshot.value))
        f.connection.value = BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null)
        assertNull(localizedLifetimePrice(f.connection.value, f.snapshot.value))
        f.connection.value = BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null)
        f.snapshot.value = LifetimePurchaseSnapshot(product = LifetimeProductState.Unavailable)
        assertNull(localizedLifetimePrice(f.connection.value, f.snapshot.value))
    }

    @Test fun disabledPaymentNeverInvokesLaunchEvenWithVerifiedNonPremium(): Unit = runBlocking {
        val f = CommerceFixture(false)
        assertNull(f.actions.requestPurchase())
        assertEquals(0, f.checks)
        assertEquals(0, f.launches)
    }

    @Test fun purchaseRequiresFreshNonPremiumAndCurrentOffer(): Unit = runBlocking {
        val f = CommerceFixture()
        f.verified = CommercialEntitlement.UNKNOWN
        assertNull(f.actions.requestPurchase())
        f.verified = CommercialEntitlement.VERIFIED_PREMIUM
        assertNull(f.actions.requestPurchase())
        f.verified = CommercialEntitlement.VERIFIED_NON_PREMIUM
        val original = f.snapshot.value
        f.onVerify = { f.snapshot.value = LifetimePurchaseSnapshot() }
        assertNull(f.actions.requestPurchase())
        assertEquals(0, f.launches)
        f.snapshot.value = original
        f.onVerify = {}
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, f.actions.requestPurchase())
        assertEquals(1, f.launches)
        f.snapshot.value = original.copy(presentation = LifetimePurchasePresentation.ACTIVE)
        assertNull(f.actions.requestPurchase())
        f.actions.refreshProduct()
        assertEquals(0, f.refreshes)
    }

    @Test fun restorationIsIndependentOfUnknownAndNeverClaimsPremium(): Unit = runBlocking {
        val f = CommerceFixture(false)
        f.verified = CommercialEntitlement.UNKNOWN
        assertTrue(f.actions.requestRestoration())
        assertFalse(f.actions.requestRestoration())
        assertEquals(1, f.restores)
        assertEquals(0, f.launches)
        assertEquals(0, f.checks)
        assertEquals(PurchaseCheckStatus.CHECKED, purchaseCheckStatus(PurchaseRecoveryResult.Complete))
        assertEquals(PurchaseCheckStatus.INCOMPLETE, purchaseCheckStatus(PurchaseRecoveryResult.Incomplete))
        assertEquals(PurchaseCheckStatus.RETRY_REQUIRED, purchaseCheckStatus(PurchaseRecoveryResult.RetryRequired(LifetimePurchaseFailure("offline", true))))
        assertTrue(purchaseCheckMessage(PurchaseCheckStatus.CHECKED).contains("verified entitlement"))
        assertTrue(purchaseOutcomeMessage(LifetimePurchaseOutcome.PURCHASED_UNVERIFIED).contains("Awaiting verification"))
        f.recovery.value = PurchaseCheckStatus.RETRY_REQUIRED
        assertTrue(f.actions.requestRestoration())
        assertEquals(2, f.restores)
    }

}
