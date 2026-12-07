package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.FullscreenGate
import com.example.learndsandalgorithm.core.advertising.FullscreenBoundaryObserver
import com.example.learndsandalgorithm.core.advertising.FullscreenOperation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.StateFlow
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.test.fail

class LifetimePurchaseTest {
    private val product = LifetimePurchaseProduct(
        productId = LIFETIME_PREMIUM_PRODUCT_ID,
        formattedPrice = "US$4.99",
        currencyCode = "USD",
        priceAmountMicros = 4_990_000L,
        offerHandle = "play-offer"
    )

    @Test
    fun canonicalIdentityAndPlayLocalizedPriceAreKeptVerbatim() {
        assertEquals("premium_lifetime", product.productId)
        assertEquals("US$4.99", product.formattedPrice)
        assertEquals("USD", product.currencyCode)
        assertFailsWith<IllegalArgumentException> {
            product.copy(productId = "monthly_subscription")
        }
        assertFailsWith<IllegalArgumentException> {
            product.copy(formattedPrice = "")
        }
    }

    @Test
    fun productUnavailableAndBillingUnavailableHaveDistinctStates(): Unit = runBlocking {
        val gateway = FakeGateway().apply { queryResult = LifetimeProductQueryResult.Unavailable }
        val coordinator = coordinator(gateway)
        assertEquals(LifetimeProductState.Unavailable, coordinator.refreshProduct())
        assertEquals(LifetimePurchaseOutcome.IDLE, coordinator.snapshot.value.outcome)
        assertEquals(LifetimePurchaseOutcome.PRODUCT_UNAVAILABLE, coordinator.purchase())
        assertEquals(0, gateway.launchCount)

        gateway.queryResult = LifetimeProductQueryResult.BillingUnavailable
        assertEquals(LifetimeProductState.BillingUnavailable, coordinator.refreshProduct())
        assertEquals(LifetimePurchaseOutcome.PRODUCT_UNAVAILABLE, coordinator.snapshot.value.outcome)
        assertEquals(LifetimePurchaseOutcome.BILLING_UNAVAILABLE, coordinator.purchase())
        assertEquals(0, gateway.launchCount)
    }

    @Test
    fun productQueryFailureIsDistinctAndCarriesRecoverability(): Unit = runBlocking {
        val failure = LifetimePurchaseFailure("network", true)
        val gateway = FakeGateway().apply {
            queryResult = LifetimeProductQueryResult.Failed(failure)
        }
        val coordinator = coordinator(gateway)
        assertEquals(LifetimeProductState.Failed(failure), coordinator.refreshProduct())
        assertEquals(LifetimePurchaseOutcome.IDLE, coordinator.snapshot.value.outcome)
        assertNull(coordinator.snapshot.value.failure)
        assertEquals(LifetimePurchaseOutcome.PRODUCT_QUERY_FAILED, coordinator.purchase())
        assertEquals(failure, coordinator.snapshot.value.failure)
        assertEquals(0, gateway.launchCount)
    }

    @Test
    fun snapshotsPublishProductAndOperationTogether() = runBlocking {
        val gateway = FakeGateway().apply { queryBarrier = CompletableDeferred() }
        val coordinator = coordinator(gateway)
        val observed: StateFlow<LifetimePurchaseSnapshot> = coordinator.snapshot
        assertEquals(LifetimeProductState.Unknown, observed.value.product)
        assertEquals(LifetimePurchaseOutcome.IDLE, observed.value.outcome)
        val refresh = async(start = CoroutineStart.UNDISPATCHED) { coordinator.refreshProduct() }
        assertEquals(LifetimeProductState.Loading, observed.value.product)
        assertEquals(LifetimePurchaseOutcome.IDLE, observed.value.outcome)
        gateway.queryBarrier!!.complete(LifetimeProductQueryResult.Available(product))
        refresh.await()
        assertEquals(LifetimeProductState.Available(product), observed.value.product)
        assertEquals(LifetimePurchaseOutcome.IDLE, observed.value.outcome)
    }

    @Test
    fun concurrentPurchaseRequestsCompeteInsteadOfQueueing(): Unit = runBlocking {
        val gateway = FakeGateway()
        val dispatcher = QueuedDispatcher()
        val coordinator = coordinator(gateway, scope = CoroutineScope(SupervisorJob() + dispatcher))
        coordinator.refreshProduct()
        val first = async(start = CoroutineStart.UNDISPATCHED) { coordinator.purchase() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { coordinator.purchase() }
        dispatcher.runCurrent()
        val outcomes = listOf(first.await(), second.await())
        assertTrue(LifetimePurchaseOutcome.FLOW_ACTIVE in outcomes)
        assertTrue(LifetimePurchaseOutcome.FULLSCREEN_BUSY in outcomes)
        assertEquals(1, gateway.launchCount)
        assertEquals(LifetimePurchasePresentation.ACTIVE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.FULLSCREEN_BUSY, coordinator.snapshot.value.outcome)
        assertFalse(coordinator.snapshot.value.purchaseRequestPending)
        assertTrue(coordinator.snapshot.value.presentationRequestId != coordinator.snapshot.value.purchaseRequestId)
    }

    @Test
    fun productRefreshAndDuplicateRequestDoNotOverwriteAnActivePresentation(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.purchase())
        gateway.emit(purchasedUpdate("active-evidence"))
        val checksBeforeDuplicate = gateway.hostCheckCount

        gateway.queryResult = LifetimeProductQueryResult.Failed(LifetimePurchaseFailure("refresh_failed", true))
        assertTrue(coordinator.refreshProduct() is LifetimeProductState.Failed)
        gateway.hostResults = mutableListOf(false)
        assertEquals(LifetimePurchaseOutcome.FULLSCREEN_BUSY, coordinator.purchase())

        assertEquals(checksBeforeDuplicate, gateway.hostCheckCount)
        assertEquals(LifetimePurchasePresentation.ACTIVE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.FULLSCREEN_BUSY, coordinator.snapshot.value.outcome)
        assertEquals("refresh_failed", (coordinator.snapshot.value.product as LifetimeProductState.Failed).failure.code)
        assertEquals("active-evidence", coordinator.snapshot.value.evidence.single().purchaseToken)
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun hostValidationFailureFromOverlappingRequestDoesNotOverwriteActivePresentation(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply { hostResults = mutableListOf(true, true, false) }
        val secondHostEntered = CompletableDeferred<Unit>()
        val releaseSecondHost = CompletableDeferred<LifetimePurchaseHost?>()
        var hostCalls = 0
        val coordinator = LifetimePurchaseCoordinator(
            gateway = gateway,
            fullscreen = foundation.fullscreen,
            processScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            activeHost = {
                hostCalls++
                if (hostCalls == 1) {
                    secondHostEntered.complete(Unit)
                    releaseSecondHost.await()
                } else {
                    TestHost
                }
            }
        )
        coordinator.refreshProduct()

        val overlappingRequest = async(start = CoroutineStart.UNDISPATCHED) {
            coordinator.purchase()
        }
        secondHostEntered.await()

        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.purchase())
        releaseSecondHost.complete(TestHost)

        assertEquals(LifetimePurchaseOutcome.HOST_UNAVAILABLE, overlappingRequest.await())
        assertEquals(LifetimePurchasePresentation.ACTIVE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.snapshot.value.outcome)
        assertEquals(
            coordinator.snapshot.value.purchaseRequestId,
            coordinator.snapshot.value.presentationRequestId
        )
        assertEquals(1, gateway.launchCount)
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun productRefreshDoesNotOverwriteAnAmbiguousPresentation(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply { launchResult = LifetimePurchaseLaunchResult.UNKNOWN }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.purchase())
        gateway.queryResult = LifetimeProductQueryResult.Failed(LifetimePurchaseFailure("refresh_failed", true))

        coordinator.refreshProduct()

        assertEquals(LifetimePurchasePresentation.AMBIGUOUS, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.outcome)
        assertEquals("refresh_failed", (coordinator.snapshot.value.product as LifetimeProductState.Failed).failure.code)
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun purchaseExcludesRewardedInterstitialConsentAndPrivacyOptionsThroughSameGate(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        for (operation in listOf(
            FullscreenOperation.REWARDED,
            FullscreenOperation.INTERSTITIAL,
            FullscreenOperation.CONSENT,
            FullscreenOperation.PRIVACY_OPTIONS
        )) {
            val coordinator = coordinator(FakeGateway(), foundation.fullscreen)
            coordinator.refreshProduct()
            val token = assertNotNull(foundation.fullscreen.tryAcquire(operation))
            assertEquals(LifetimePurchaseOutcome.FULLSCREEN_BUSY, coordinator.purchase())
            assertTrue(foundation.fullscreen.release(token))
        }
    }

    @Test
    fun launchRejectionReleasesOnlyPurchaseOwnership(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply {
            launchResult = LifetimePurchaseLaunchResult.REJECTED
            onLaunch = { assertNull(foundation.fullscreen.tryAcquire(FullscreenOperation.INTERSTITIAL)) }
        }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.LAUNCH_REJECTED, coordinator.purchase())
        assertTrue(foundation.fullscreen.isAvailable())
        val interstitial = assertNotNull(foundation.fullscreen.tryAcquire(FullscreenOperation.INTERSTITIAL))
        assertTrue(foundation.fullscreen.release(interstitial))
    }

    @Test
    fun immediateLaunchOutcomesAreDistinctAndCleanUpTheGate(): Unit = runBlocking {
        for ((launch, expected) in listOf(
            LifetimePurchaseLaunchResult.USER_CANCELLED to LifetimePurchaseOutcome.USER_CANCELLED,
            LifetimePurchaseLaunchResult.ITEM_ALREADY_OWNED to LifetimePurchaseOutcome.ITEM_ALREADY_OWNED,
            LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE to LifetimePurchaseOutcome.BILLING_UNAVAILABLE
        )) {
            val foundation = AdvertisingFoundation()
            val coordinator = coordinator(FakeGateway().apply { launchResult = launch }, foundation.fullscreen)
            coordinator.refreshProduct()
            assertEquals(expected, coordinator.purchase())
            assertTrue(foundation.fullscreen.isAvailable())
        }
    }

    @Test
    fun cancellationOfCallerDoesNotReleaseActivePurchaseOwnership(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway, foundation.fullscreen, CoroutineScope(SupervisorJob() + dispatcher))
        coordinator.refreshProduct()
        val caller = async(start = CoroutineStart.UNDISPATCHED) { coordinator.purchase() }
        caller.cancelAndJoin()
        dispatcher.runCurrent()
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.snapshot.value.outcome)
        assertFalse(foundation.fullscreen.isAvailable())
        assertEquals(1, gateway.launchCount)
    }

    @Test
    fun cancellationDuringProductQueryPublishesTerminalProductState(): Unit = runBlocking {
        val gateway = FakeGateway().apply { queryBarrier = CompletableDeferred() }
        val coordinator = coordinator(gateway)
        val refresh = async(start = CoroutineStart.UNDISPATCHED) { coordinator.refreshProduct() }
        assertEquals(LifetimeProductState.Loading, coordinator.snapshot.value.product)

        refresh.cancelAndJoin()

        assertEquals(
            LifetimeProductState.Failed(LifetimePurchaseFailure("query_cancelled", true)),
            coordinator.snapshot.value.product
        )
        assertEquals(LifetimePurchasePresentation.NONE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.IDLE, coordinator.snapshot.value.outcome)
    }

    @Test
    fun cancellationAfterFullscreenAcquireRetainsAmbiguousOwnership(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply {
            launchFailure = CancellationException("launch caller cancelled after invocation began")
        }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        try {
            coordinator.purchase()
            fail("Launch cancellation must propagate")
        } catch (_: CancellationException) {
            // The launch may have reached Play, so the exact token remains held.
        }

        assertEquals(LifetimePurchasePresentation.AMBIGUOUS, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.outcome)
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun cancellationDuringGateAcquisitionReleasesTokenBeforeAnyLaunch(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway, foundation.fullscreen, processScope)
        val observer = object : FullscreenBoundaryObserver {
            override fun changed(occupied: Boolean) {
                if (occupied) processScope.cancel()
            }
            override fun observationLost() = Unit
        }
        assertTrue(foundation.fullscreen.observe(observer))
        coordinator.refreshProduct()
        try {
            coordinator.purchase()
            fail("Cancellation during acquire must propagate")
        } catch (_: CancellationException) {
            // Acquire and registration are atomic; cancellation is observed before SDK invocation.
        }

        assertEquals(0, gateway.launchCount)
        assertEquals(LifetimePurchasePresentation.NONE, coordinator.snapshot.value.presentation)
        assertTrue(foundation.fullscreen.isAvailable())
    }

    @Test
    fun cancellationBeforeProcessOwnedPurchaseStartsCannotOrphanItsResultOrGate(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val processScope = CoroutineScope(SupervisorJob() + dispatcher)
        val foundation = AdvertisingFoundation()
        val coordinator = coordinator(FakeGateway(), foundation.fullscreen, processScope)
        coordinator.refreshProduct()
        val caller = async(start = CoroutineStart.UNDISPATCHED) { coordinator.purchase() }

        processScope.cancel()
        dispatcher.runCurrent()
        try {
            caller.await()
            fail("A process-owned operation that cannot start must settle the waiter")
        } catch (_: CancellationException) {
            // The failed launch completes the caller's deferred instead of orphaning it.
        }
        assertEquals(LifetimePurchasePresentation.NONE, coordinator.snapshot.value.presentation)
        assertTrue(foundation.fullscreen.isAvailable())
    }

    @Test
    fun cancellationDuringDefinitiveCleanupReleasesOnlyItsExactToken(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = FakeGateway().apply {
            launchResult = LifetimePurchaseLaunchResult.REJECTED
            onLaunch = { processScope.cancel() }
        }
        val coordinator = coordinator(gateway, foundation.fullscreen, processScope)
        coordinator.refreshProduct()
        try {
            coordinator.purchase()
        } catch (_: CancellationException) {
            // The synchronous rejection is definitive; cleanup is non-cancellable and exact-token scoped.
        }
        assertTrue(foundation.fullscreen.isAvailable())
        assertEquals(LifetimePurchasePresentation.NONE, coordinator.snapshot.value.presentation)
    }

    @Test
    fun oldPresentationCleanupCannotOverwriteANewerAcquisition(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val processScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gateway = FakeGateway().apply { launchResult = LifetimePurchaseLaunchResult.REJECTED }
        lateinit var coordinator: LifetimePurchaseCoordinator
        val secondResult = CompletableDeferred<LifetimePurchaseOutcome>()
        var observedOccupied = false
        var startedSecond = false
        val observer = object : FullscreenBoundaryObserver {
            override fun changed(occupied: Boolean) {
                if (occupied) {
                    observedOccupied = true
                } else if (observedOccupied && !startedSecond) {
                    startedSecond = true
                    gateway.launchResult = LifetimePurchaseLaunchResult.FLOW_STARTED
                    processScope.launch { secondResult.complete(coordinator.purchase()) }
                }
            }
            override fun observationLost() = Unit
        }
        assertTrue(foundation.fullscreen.observe(observer))
        coordinator = coordinator(gateway, foundation.fullscreen, processScope)
        coordinator.refreshProduct()

        assertEquals(
            LifetimePurchaseOutcome.LAUNCH_REJECTED,
            withTimeout(1_000) { coordinator.purchase() }
        )
        assertTrue(observedOccupied)
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, withTimeout(1_000) { secondResult.await() })
        assertEquals(LifetimePurchasePresentation.ACTIVE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.snapshot.value.outcome)
        assertEquals(coordinator.snapshot.value.purchaseRequestId, coordinator.snapshot.value.presentationRequestId)
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun duplicateAndUnsolicitedCallbacksAreNotAttributedToALaunch(): Unit = runBlocking {
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway)
        coordinator.refreshProduct()
        gateway.emit(purchasedUpdate("token-1"))
        gateway.emit(purchasedUpdate("token-1"))
        assertEquals(LifetimePurchaseOutcome.PURCHASED_UNVERIFIED, coordinator.snapshot.value.updateOutcome)
        assertEquals(1, coordinator.snapshot.value.evidence.size)

        gateway.emit(LifetimePurchaseUpdate(LifetimePurchaseUpdateResult.USER_CANCELLED))
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
    }

    @Test
    fun laterCallbackAfterSuccessfulLaunchIsEvidenceOnlyAndKeepsPresentationOwnership(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()

        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.purchase())
        gateway.emit(purchasedUpdate("later-callback"))

        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.snapshot.value.outcome)
        assertEquals(LifetimePurchasePresentation.ACTIVE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
        assertEquals("later-callback", coordinator.snapshot.value.evidence.single().purchaseToken)
        assertFalse(foundation.fullscreen.isAvailable())
        assertEquals(1, gateway.launchCount)
    }

    @Test
    fun pendingEvidenceCanAdvanceToPurchasedForTheSameToken(): Unit = runBlocking {
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway)
        coordinator.refreshProduct()
        gateway.emit(LifetimePurchaseUpdate(
            LifetimePurchaseUpdateResult.OK,
            listOf(record("token-2", UnverifiedPurchaseStatus.PENDING))
        ))
        assertEquals(LifetimePurchaseOutcome.PENDING, coordinator.snapshot.value.updateOutcome)
        gateway.emit(purchasedUpdate("token-2"))
        assertEquals(LifetimePurchaseOutcome.PURCHASED_UNVERIFIED, coordinator.snapshot.value.updateOutcome)
        assertEquals(1, coordinator.snapshot.value.evidence.size)
        assertEquals(UnverifiedPurchaseStatus.PURCHASED, coordinator.snapshot.value.evidence.single().status)
    }

    @Test
    fun purchaseEvidenceNeverPublishesPremiumEntitlement(): Unit = runBlocking {
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway)
        val entitlement = com.example.learndsandalgorithm.core.billing.ReactiveBillingEntitlementSource()
        coordinator.refreshProduct()
        gateway.emit(purchasedUpdate("token-3"))
        assertEquals(CommercialEntitlement.UNKNOWN, entitlement.state.value)
        assertEquals(LifetimePurchaseOutcome.PURCHASED_UNVERIFIED, coordinator.snapshot.value.updateOutcome)
        assertEquals("token-3", coordinator.snapshot.value.evidence.single().purchaseToken)
    }

    @Test
    fun ambiguousPresentationAndUncorrelatedPurchaseUpdateFailClosed(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply { launchResult = LifetimePurchaseLaunchResult.UNKNOWN }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.purchase())
        gateway.emit(purchasedUpdate("token-4"))
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.outcome)
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
        assertFalse(foundation.fullscreen.isAvailable())
    }

    @Test
    fun synchronousUncorrelatedCallbackCannotReleasePurchaseOwnership(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply { onLaunch = { emit(purchasedUpdate("sync-token")) } }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.purchase())
        assertEquals(LifetimePurchaseOutcome.FLOW_ACTIVE, coordinator.snapshot.value.outcome)
        assertEquals(LifetimePurchasePresentation.ACTIVE, coordinator.snapshot.value.presentation)
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
        assertFalse(foundation.fullscreen.isAvailable())
        assertEquals("sync-token", coordinator.snapshot.value.evidence.single().purchaseToken)
    }

    @Test
    fun synchronousLaunchExceptionIsAmbiguousAndFailsClosed(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply { launchFailure = IllegalStateException("launch outcome unknown") }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.purchase())
        assertFalse(foundation.fullscreen.isAvailable())
        assertTrue(coordinator.snapshot.value.failure?.recoverable == false)
    }

    @Test
    fun finalHostValidationRejectsAHostThatBecameObsolete(): Unit = runBlocking {
        val foundation = AdvertisingFoundation()
        val gateway = FakeGateway().apply { hostResults = mutableListOf(true, false) }
        val coordinator = coordinator(gateway, foundation.fullscreen)
        coordinator.refreshProduct()
        assertEquals(LifetimePurchaseOutcome.HOST_UNAVAILABLE, coordinator.purchase())
        assertEquals(0, gateway.launchCount)
        assertTrue(foundation.fullscreen.isAvailable())
    }

    @Test
    fun unexpectedProductsAreNotForwardedAsPremiumEvidence(): Unit = runBlocking {
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway)
        coordinator.refreshProduct()
        gateway.emit(LifetimePurchaseUpdate(
            LifetimePurchaseUpdateResult.OK,
            listOf(LifetimePurchaseRecord("other-token", listOf("coins"), 10, UnverifiedPurchaseStatus.PURCHASED))
        ))
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
        assertTrue(coordinator.snapshot.value.evidence.isEmpty())
    }

    @Test
    fun multipleRecordsPreserveOnlyExactCanonicalEvidenceAndMarkOutcomeAmbiguous(): Unit = runBlocking {
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway)
        coordinator.refreshProduct()
        gateway.emit(LifetimePurchaseUpdate(
            LifetimePurchaseUpdateResult.OK,
            listOf(
                record("canonical", UnverifiedPurchaseStatus.PURCHASED),
                LifetimePurchaseRecord("unexpected", listOf("coins"), 10, UnverifiedPurchaseStatus.PURCHASED)
            )
        ))
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
        assertEquals(listOf("canonical"), coordinator.snapshot.value.evidence.map { it.purchaseToken })
    }

    @Test
    fun evidenceCollectionIsBoundedWithoutEvictingEarlierEvidence(): Unit = runBlocking {
        val gateway = FakeGateway()
        val coordinator = coordinator(gateway)
        coordinator.refreshProduct()
        repeat(MAX_UNVERIFIED_PURCHASE_EVIDENCE + 4) { index -> gateway.emit(purchasedUpdate("bounded-$index")) }
        assertEquals(MAX_UNVERIFIED_PURCHASE_EVIDENCE, coordinator.snapshot.value.evidence.size)
        assertEquals("bounded-0", coordinator.snapshot.value.evidence.first().purchaseToken)
        assertEquals("bounded-${MAX_UNVERIFIED_PURCHASE_EVIDENCE - 1}", coordinator.snapshot.value.evidence.last().purchaseToken)
        assertTrue(coordinator.snapshot.value.evidenceIncomplete)
        assertEquals(LifetimePurchaseOutcome.OUTCOME_UNKNOWN, coordinator.snapshot.value.updateOutcome)
        assertEquals("evidence_capacity_exhausted", coordinator.snapshot.value.updateFailure?.code)
        gateway.queryResult = LifetimeProductQueryResult.Failed(LifetimePurchaseFailure("refresh_failed", true))
        coordinator.refreshProduct()
        assertEquals(MAX_UNVERIFIED_PURCHASE_EVIDENCE, coordinator.snapshot.value.evidence.size)
        assertTrue(coordinator.snapshot.value.evidenceIncomplete)
        assertEquals("evidence_capacity_exhausted", coordinator.snapshot.value.updateFailure?.code)
    }

    @Test
    fun offerHandleMustBeNonBlankAndPriceMustComeFromTheGateway() {
        assertFailsWith<IllegalArgumentException> { product.copy(offerHandle = " ") }
        assertFailsWith<IllegalArgumentException> { product.copy(currencyCode = "usd") }
    }

    private fun coordinator(
        gateway: FakeGateway,
        gate: FullscreenGate = AdvertisingFoundation().fullscreen,
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    ) = LifetimePurchaseCoordinator(gateway, gate, scope) { TestHost }

    private fun record(token: String, status: UnverifiedPurchaseStatus) = LifetimePurchaseRecord(
        purchaseToken = token,
        productIds = listOf(LIFETIME_PREMIUM_PRODUCT_ID),
        purchaseTimeMillis = 1234L,
        status = status
    )

    private fun purchasedUpdate(token: String) = LifetimePurchaseUpdate(
        result = LifetimePurchaseUpdateResult.OK,
        records = listOf(record(token, UnverifiedPurchaseStatus.PURCHASED))
    )

    private data object TestHost : LifetimePurchaseHost

    private class FakeGateway : LifetimePurchaseGateway {
        var queryResult: LifetimeProductQueryResult = LifetimeProductQueryResult.Available(
            LifetimePurchaseProduct(LIFETIME_PREMIUM_PRODUCT_ID, "US$4.99", "USD", 4_990_000L, "play-offer")
        )
        var queryBarrier: CompletableDeferred<LifetimeProductQueryResult>? = null
        var launchResult = LifetimePurchaseLaunchResult.FLOW_STARTED
        var listener: ((LifetimePurchaseUpdate) -> Unit)? = null
        var launchCount = 0
        var hostCheckCount = 0
        var hostResults = mutableListOf(true, true)
        var onLaunch: (suspend () -> Unit)? = null
        var launchFailure: Exception? = null

        override suspend fun queryLifetimeProduct() = queryBarrier?.await() ?: queryResult
        override fun isHostValid(host: LifetimePurchaseHost): Boolean {
            hostCheckCount++
            return if (hostResults.isEmpty()) true else hostResults.removeAt(0)
        }
        override suspend fun launch(host: LifetimePurchaseHost, offerHandle: String): LifetimePurchaseLaunchResult {
            launchCount++
            onLaunch?.invoke()
            launchFailure?.let { throw it }
            return launchResult
        }
        override fun setPurchaseUpdateListener(listener: ((LifetimePurchaseUpdate) -> Unit)?) {
            this.listener = listener
        }
        fun emit(update: LifetimePurchaseUpdate) { listener?.invoke(update) }
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = mutableListOf<() -> Unit>()
        override fun isDispatchNeeded(context: CoroutineContext): Boolean = true
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.add { block.run() } }
        fun runCurrent() {
            while (tasks.isNotEmpty()) tasks.removeAt(0).invoke()
        }
    }
}
