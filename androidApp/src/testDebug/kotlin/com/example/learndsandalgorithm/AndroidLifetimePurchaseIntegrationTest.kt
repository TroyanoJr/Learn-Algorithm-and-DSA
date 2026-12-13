package com.example.learndsandalgorithm

import android.app.Activity
import com.android.billingclient.api.BillingClient
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.FullscreenOperation
import com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID
import com.example.learndsandalgorithm.core.billing.LifetimeProductQueryResult
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseGateway
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseHost
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseLaunchResult
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseOutcome
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseProduct
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidLifetimePurchaseIntegrationTest {
    @Test
    fun commercialProfilesKeepDefaultAndBillingValidationSafe() {
        val development = CommercialActivationProfile.DEVELOPMENT.configuration
        assertFalse(development.purchasesEnabled)
        assertFalse(development.advertisingEnabled)
        assertFalse(development.accessEnforcementEnabled)
        assertFalse(development.billingDiagnosticsEnabled)
        val validation = CommercialActivationProfile.BILLING_VALIDATION.configuration
        assertTrue(validation.purchasesEnabled)
        assertFalse(validation.advertisingEnabled)
        assertTrue(validation.accessEnforcementEnabled)
        assertTrue(validation.billingDiagnosticsEnabled)
        val production = CommercialActivationProfile.PRODUCTION.configuration
        assertTrue(production.purchasesEnabled && production.advertisingEnabled && production.accessEnforcementEnabled)
        assertFalse(production.billingDiagnosticsEnabled)
        assertEquals(CommercialActivationProfile.DEVELOPMENT, AndroidCommercialActivation.profile)
    }

    @Test
    fun offerDiagnosticsReportOnlySafeCountsAndReasons() {
        val offer = BillingOfferCandidate("sensitive-offer-token", "private-price", "USD", 1, false, false)
        val candidates = listOf(offer, offer.copy(token = ""), offer.copy(isRental = true),
            offer.copy(isPreorder = true), offer.copy(formattedPrice = ""),
            offer.copy(currencyCode = "?"), offer.copy(amountMicros = -1))
        val diagnostic = billingProductDiagnostic(0, 2, 1, candidates, "unfetched")
        assertTrue(diagnostic.contains("response=0 fetch=2 fetched=1 offers=7 eligible=1"))
        for (reason in listOf("blank_token", "rental", "preorder", "blank_price", "currency", "amount"))
            assertTrue(diagnostic.contains(reason))
        assertFalse(diagnostic.contains("sensitive-offer-token"))
        assertFalse(diagnostic.contains("private-price"))
        assertFalse(billingProductDiagnostic(0, null, 0, emptyList(), "secret-account").contains("secret-account"))
        assertSame(BillingLifetimeProductSelection.Unavailable, selectLifetimePurchaseOffer(listOf(
            BillingProductCandidate(LIFETIME_PREMIUM_PRODUCT_ID, BillingClient.ProductType.INAPP, emptyList()))))
        assertSame(BillingLifetimeProductSelection.Unavailable, selectLifetimePurchaseOffer(listOf(
            BillingProductCandidate(LIFETIME_PREMIUM_PRODUCT_ID, BillingClient.ProductType.INAPP, candidates.drop(1)))))
    }

    @Test
    fun canonicalOneTimeOfferIsSelectedOnlyWhenUniqueAndEligible() {
        val offer = BillingOfferCandidate("token", "¥35.00", "CNY", 35_000_000L, false, false)
        val exact = BillingProductCandidate(LIFETIME_PREMIUM_PRODUCT_ID, BillingClient.ProductType.INAPP, listOf(offer))
        val selected = selectLifetimePurchaseOffer(listOf(exact)) as BillingLifetimeProductSelection.Selected
        assertEquals("¥35.00", selected.offer.formattedPrice)
        assertEquals("CNY", selected.offer.currencyCode)
        assertEquals(35_000_000L, selected.offer.amountMicros)
    }

    @Test
    fun wrongProductTypeAndProductIdentityAreUnavailable() {
        val offer = BillingOfferCandidate("token", "$4.99", "USD", 4_990_000L, false, false)
        assertSame(BillingLifetimeProductSelection.Unavailable, selectLifetimePurchaseOffer(
            listOf(BillingProductCandidate("other", BillingClient.ProductType.INAPP, listOf(offer)))
        ))
        assertSame(BillingLifetimeProductSelection.Unavailable, selectLifetimePurchaseOffer(
            listOf(BillingProductCandidate(LIFETIME_PREMIUM_PRODUCT_ID, BillingClient.ProductType.SUBS, listOf(offer)))
        ))
    }

    @Test
    fun multipleEligibleOffersOrDuplicateProductDetailsFailClosed() {
        val first = BillingOfferCandidate("first", "$4.99", "USD", 4_990_000L, false, false)
        val second = first.copy(token = "second", formattedPrice = "$3.99", amountMicros = 3_990_000L)
        val product = BillingProductCandidate(LIFETIME_PREMIUM_PRODUCT_ID, BillingClient.ProductType.INAPP, listOf(first, second))
        val ambiguousOffer = selectLifetimePurchaseOffer(listOf(product)) as BillingLifetimeProductSelection.Failed
        assertEquals("eligible_offer_ambiguous", ambiguousOffer.failure.code)
        val duplicateProduct = selectLifetimePurchaseOffer(listOf(product.copy(offers = listOf(first)), product.copy(offers = listOf(second))))
            as BillingLifetimeProductSelection.Failed
        assertEquals("product_details_ambiguous", duplicateProduct.failure.code)
    }

    @Test
    fun rentalPreorderAndMalformedOffersAreNotSelected() {
        val valid = BillingOfferCandidate("base", "€4.99", "EUR", 4_990_000L, false, false)
        val ignored = listOf(
            valid.copy(token = "rent", isRental = true),
            valid.copy(token = "preorder", isPreorder = true),
            valid.copy(token = "bad-price", formattedPrice = ""),
            valid.copy(token = "bad-currency", currencyCode = "EU")
        )
        val result = selectLifetimePurchaseOffer(listOf(
            BillingProductCandidate(LIFETIME_PREMIUM_PRODUCT_ID, BillingClient.ProductType.INAPP, ignored + valid)
        )) as BillingLifetimeProductSelection.Selected
        assertEquals("base", result.offer.token)
    }

    @Test
    fun obsoleteSdkOfferCallbacksCannotRetainOrReplaceCurrentProductDetails() {
        val handles = BillingProductOfferHandleStore<String>()
        val obsoleteQuery = handles.beginQuery()
        val currentQuery = handles.beginQuery()

        assertFalse(handles.putIfCurrent(obsoleteQuery, "old-handle", "old ProductDetails"))
        assertTrue(handles.putIfCurrent(currentQuery, "current-handle", "current ProductDetails"))
        assertNull(handles.get("old-handle"))
        assertEquals("current ProductDetails", handles.get("current-handle"))
        assertEquals(1, handles.size())

        handles.invalidate()
        assertNull(handles.get("current-handle"))
        assertEquals(0, handles.size())
    }

    @Test
    fun processOwnerBindsExactlyOneAuthoritativeGateAndReusesCoordinator(): Unit = runBlocking {
        val gate = AndroidReleaseAdvertisingProcess.foundation.fullscreen
        val owner = purchaseOwner(FakePurchaseGateway())
        assertTrue(owner.bindAuthoritativeGate(gate))
        val coordinator = owner.coordinator()
        assertNotNull(coordinator)
        assertSame(coordinator, owner.coordinator())
        assertTrue(owner.isBoundTo(gate))
        assertFalse(owner.bindAuthoritativeGate(AdvertisingFoundation().fullscreen))
        assertSame(coordinator, owner.coordinator())
        assertSame(AndroidReleaseAdvertisingProcess.foundation.fullscreen, gate)
    }

    @Test
    fun processCoordinatorUsesTheExactAdvertisingGateForMutualExclusion(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakePurchaseGateway()
        val owner = purchaseOwner(gateway)
        assertTrue(owner.bindAuthoritativeGate(foundation.fullscreen))
        val coordinator = owner.coordinator()!!
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.purchase())
        for (operation in listOf(
            FullscreenOperation.REWARDED,
            FullscreenOperation.INTERSTITIAL,
            FullscreenOperation.CONSENT,
            FullscreenOperation.PRIVACY_OPTIONS
        )) {
            assertNull(foundation.fullscreen.tryAcquire(operation))
        }
        assertFalse(foundation.fullscreen.isAvailable())
        assertEquals(1, gateway.launchCount)
    }

    @Test
    fun billingDisconnectionDoesNotReleaseAnActiveProcessOwnedPresentation(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val manager = newManager()
        val gateway = FakePurchaseGateway()
        val owner = AndroidBillingPurchaseOwner(
            manager,
            AndroidPurchaseHostRegistry(),
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            gatewayOverride = gateway,
            activeHostProvider = { FakeHost }
        )
        assertTrue(owner.bindAuthoritativeGate(foundation.fullscreen))
        val coordinator = owner.coordinator()!!
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.purchase())
        manager.disconnect()

        assertSame(coordinator, owner.coordinator())
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun foreignOrObsoleteHostHandleIsRejected() = runBlocking {
        val manager = newManager()
        val hosts = AndroidPurchaseHostRegistry()
        val gateway = AndroidLifetimePurchaseGateway(manager, hosts)
        val connected = manager.connect()
        assertEquals(com.example.learndsandalgorithm.core.billing.BillingConnectionResult.CONNECTED, connected)
        assertTrue(gateway.queryLifetimeProduct() is LifetimeProductQueryResult.Available)
        val foreignHost = object : LifetimePurchaseHost {}
        assertFalse(gateway.isHostValid(foreignHost))
        assertEquals(LifetimePurchaseLaunchResult.REJECTED, gateway.launch(foreignHost, "handle"))
    }

    @Test
    fun productQueryAndPurchaseOwnerDoNotCreateASecondSdkClient() = runBlocking {
        var clientCreations = 0
        var queries = 0
        val manager = newManager(BillingSdkClientFactory { _ ->
            clientCreations++
            EmptySdkClient(onQuery = { queries++ })
        })
        assertEquals(com.example.learndsandalgorithm.core.billing.BillingConnectionResult.CONNECTED, manager.connect())
        val owner = AndroidBillingPurchaseOwner(manager, AndroidPurchaseHostRegistry(),
            CoroutineScope(SupervisorJob() + Dispatchers.Unconfined))
        assertTrue(owner.bindAuthoritativeGate(AdvertisingFoundation().fullscreen))
        owner.coordinator()?.refreshProduct()
        assertEquals(1, clientCreations)
        assertEquals(1, queries)
    }

    private fun purchaseOwner(gateway: FakePurchaseGateway): AndroidBillingPurchaseOwner = AndroidBillingPurchaseOwner(
        newManager(),
        AndroidPurchaseHostRegistry(),
        CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        gatewayOverride = gateway,
        activeHostProvider = { FakeHost }
    )

    private fun newManager(factory: BillingSdkClientFactory = BillingSdkClientFactory { _ -> EmptySdkClient() }) = AndroidBillingConnectionManager(
        clientFactory = factory,
        dispatcher = Dispatchers.Unconfined,
        timeoutScheduler = BillingTimeoutScheduler { _, _ -> BillingTimeoutCancellation {} }
    )

    private data object FakeHost : LifetimePurchaseHost

    private class FakePurchaseGateway : LifetimePurchaseGateway {
        var launchCount = 0
        private var listener: ((LifetimePurchaseUpdate) -> Unit)? = null
        override suspend fun queryLifetimeProduct(): LifetimeProductQueryResult = LifetimeProductQueryResult.Available(
            LifetimePurchaseProduct(LIFETIME_PREMIUM_PRODUCT_ID, "$4.99", "USD", 4_990_000L, "play-offer")
        )
        override fun isHostValid(host: LifetimePurchaseHost) = host === FakeHost
        override suspend fun launch(host: LifetimePurchaseHost, offerHandle: String): LifetimePurchaseLaunchResult {
            launchCount++
            return LifetimePurchaseLaunchResult.FLOW_STARTED
        }
        override fun setPurchaseUpdateListener(listener: ((LifetimePurchaseUpdate) -> Unit)?) { this.listener = listener }
    }

    private class EmptySdkClient(private val onQuery: () -> Unit = {}) : BillingSdkClient {
        override val sdkIdentity: Any = Any()
        override fun startConnection(listener: BillingSdkListener) {
            listener.setupFinished(null)
        }
        override fun queryLifetimeProduct(callback: (BillingSdkProductQueryResult) -> Unit) {
            onQuery()
            callback(BillingSdkProductQueryResult.Available(BillingSdkProductOffer("handle", "$4.99", "USD", 4_990_000L)))
        }
        override fun queryOwnedPurchases(callback: (BillingSdkOwnedPurchaseQueryResult) -> Unit) {
            callback(BillingSdkOwnedPurchaseQueryResult.Failed(
                com.example.learndsandalgorithm.core.billing.LifetimePurchaseFailure("not_configured", false)
            ))
        }
        override fun acknowledgePurchase(token: String, callback: (com.example.learndsandalgorithm.core.billing.LifetimeAcknowledgementResult) -> Unit) {
            callback(com.example.learndsandalgorithm.core.billing.LifetimeAcknowledgementResult.Failed(
                com.example.learndsandalgorithm.core.billing.LifetimePurchaseFailure("not_configured", false)
            ))
        }
        override fun invalidateLifetimeProductOffer() = Unit
        override fun launchLifetimePurchase(activity: Activity, offerHandle: String) = LifetimePurchaseLaunchResult.REJECTED
        override fun endConnection() = Unit
    }

}
