package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidPurchaseRecoveryIntegrationTest {
    @Test
    fun rawVariantsAreRetainedBeforePresentationEvenWithoutGate(): Unit = runBlocking {
        val f = Fixture()
        try {
            val first = record()
            val changed = first.copy(originalJson = "variant", signature = "variant-signature", acknowledged = true)
            val forwarded = CompletableDeferred<String?>()
            f.owner.onPurchaseUpdate(BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, listOf(first, changed))) {
                forwarded.complete(f.storage.value)
            }
            val retained = withTimeout(2_000) { forwarded.await() }.orEmpty()
            assertTrue(retained.contains("original"))
            assertTrue(retained.contains("variant-signature"))
            assertTrue(retained.contains("acknowledgementFacts"))
            assertEquals(PurchaseRecoveryResult.Incomplete, f.owner.lastRetention.value)
            withTimeout(2_000) { f.owner.lastReconciliation.first { it != null } }
            assertEquals(0, f.gateway.acks)
            assertEquals(CommercialEntitlement.UNKNOWN, f.graph.entitlementSource.state.value)
        } finally { f.scope.cancel() }
    }

    @Test
    fun foregroundConnectTriggersRecoveryOnExistingGraphWithoutAcknowledgement(): Unit = runBlocking {
        val f = Fixture()
        try {
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().toLifetimeRecord()))
            val graphOwner = BillingGraphOwner { f.graph }
            assertEquals(BillingConnectionResult.ALREADY_CONNECTED, graphOwner.get().connectForForeground())
            assertEquals(PurchaseRecoveryResult.Complete, withTimeout(2_000) {
                f.owner.lastReconciliation.first { it != null }
            })
            assertEquals(1, f.gateway.queries)
            assertEquals(0, f.gateway.acks)
            assertTrue(graphOwner.get().recoveryOwner === f.owner)
            assertEquals(PurchaseAcknowledgementState.REQUIRED, f.repository.snapshot().evidence.single().acknowledgementState)
            assertEquals(CommercialEntitlement.UNKNOWN, f.graph.entitlementSource.state.value)
        } finally { f.scope.cancel() }
    }

    @Test
    fun failedForegroundConnectionDoesNotStartQueryAndLaterForegroundCanRecover(): Unit = runBlocking {
        val f = Fixture()
        try {
            f.connection.result = BillingConnectionResult.FAILED
            assertEquals(BillingConnectionResult.FAILED, f.graph.connectForForeground())
            assertEquals(0, f.gateway.queries)
            f.connection.result = BillingConnectionResult.ALREADY_CONNECTED
            f.graph.connectForForeground()
            withTimeout(2_000) { f.owner.lastReconciliation.first { it != null } }
            assertEquals(1, f.gateway.queries)
            assertEquals(CommercialEntitlement.UNKNOWN, f.graph.entitlementSource.state.value)
        } finally { f.scope.cancel() }
    }

    @Test
    fun callbackDuringSlowQueryIsRetainedWithoutWaitingAndRequestsAnotherQuery(): Unit = runBlocking {
        val f = Fixture()
        try {
            val barrier = CompletableDeferred<LifetimeOwnedPurchaseQueryResult>()
            f.gateway.firstQueryBarrier = barrier
            f.owner.requestReconciliation()
            withTimeout(2_000) { f.gateway.firstEntered.await() }
            val forwarded = CompletableDeferred<Unit>()
            f.owner.onPurchaseUpdate(BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, listOf(record()))) {
                forwarded.complete(Unit)
            }
            withTimeout(2_000) { forwarded.await() }
            assertTrue(f.storage.value.orEmpty().contains("original"))
            assertEquals(1, f.gateway.queries)
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().toLifetimeRecord()))
            barrier.complete(LifetimeOwnedPurchaseQueryResult.Observed(emptyList()))
            withTimeout(2_000) { f.gateway.secondEntered.await() }
            withTimeout(2_000) { f.owner.lastReconciliation.first { it == PurchaseRecoveryResult.Complete } }
            assertEquals(2, f.gateway.queries)
            assertEquals(VerifiedOwnershipState.ACTIVE, f.repository.snapshot().ownership.single().state)
            assertEquals(0, f.gateway.acks)
        } finally { f.scope.cancel() }
    }

    @Test
    fun failedRetentionStillForwardsUnverifiedPresentationAndRetriesOnNextRequest(): Unit = runBlocking {
        val f = Fixture()
        try {
            f.storage.failWrites = true
            val forwarded = CompletableDeferred<Unit>()
            f.owner.onPurchaseUpdate(BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, listOf(record()))) {
                forwarded.complete(Unit)
            }
            withTimeout(2_000) { forwarded.await() }
            assertTrue(f.owner.lastRetention.value is PurchaseRecoveryResult.RetryRequired)
            withTimeout(2_000) { f.owner.lastReconciliation.first { it is PurchaseRecoveryResult.RetryRequired } }
            f.storage.failWrites = false
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().toLifetimeRecord()))
            f.owner.onAlreadyOwned()
            withTimeout(2_000) { f.owner.lastReconciliation.first { it == PurchaseRecoveryResult.Complete } }
            assertEquals("original", f.repository.snapshot().evidence.single().originalSignedPayload)
            assertEquals(0, f.gateway.acks)
            assertEquals(CommercialEntitlement.UNKNOWN, f.graph.entitlementSource.state.value)
        } finally { f.scope.cancel() }
    }

    @Test
    fun persistedObservationCanBeRecoveredWithNewStoreCoordinationKey(): Unit = runBlocking {
        val first = Fixture()
        try {
            first.gateway.firstQueryBarrier = CompletableDeferred()
            val forwarded = CompletableDeferred<Unit>()
            first.owner.onPurchaseUpdate(BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, listOf(record()))) {
                forwarded.complete(Unit)
            }
            withTimeout(2_000) { forwarded.await() }
            val persisted = requireNotNull(first.storage.value)
            first.scope.cancel()
            val second = Fixture(MemoryStorage(persisted))
            try {
                second.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().toLifetimeRecord()))
                second.graph.connectForForeground()
                withTimeout(2_000) { second.owner.lastReconciliation.first { it == PurchaseRecoveryResult.Complete } }
                assertEquals("original", second.repository.snapshot().evidence.single().originalSignedPayload)
                assertEquals(0, second.gateway.acks)
                assertEquals(CommercialEntitlement.UNKNOWN, second.graph.entitlementSource.state.value)
            } finally { second.scope.cancel() }
        } finally { first.scope.cancel() }
    }

    @Test
    fun automaticRecoveryAcknowledgesOnlyVerifiedPurchasedEvidence(): Unit = runBlocking {
        val f = Fixture(autoAck = true)
        try {
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().toLifetimeRecord()))
            f.graph.connectForForeground()
            assertEquals(PurchaseRecoveryResult.Complete, withTimeout(2_000) {
                f.owner.lastReconciliation.first { it != null }
            })
            assertEquals(1, f.gateway.acks)
            assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, f.repository.snapshot().evidence.single().acknowledgementState)
            assertEquals(CommercialEntitlement.UNKNOWN, f.graph.entitlementSource.state.value)
        } finally { f.scope.cancel() }
    }

    @Test
    fun automaticRecoveryDoesNotAcknowledgePendingOrAlreadyAcknowledgedEvidence(): Unit = runBlocking {
        val f = Fixture(autoAck = true)
        try {
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(
                record().copy(state = UnverifiedPurchaseStatus.PENDING).toLifetimeRecord(),
                record().copy(token = "two", acknowledged = true).toLifetimeRecord()))
            f.graph.connectForForeground()
            withTimeout(2_000) { f.owner.lastReconciliation.first { it != null } }
            assertEquals(0, f.gateway.acks)
            assertEquals(CommercialEntitlement.UNKNOWN, f.graph.entitlementSource.state.value)
        } finally { f.scope.cancel() }
    }

    @Test
    fun remoteAcknowledgementFollowedByLocalWriteFailureRecoversWithoutResending(): Unit = runBlocking {
        val f = Fixture(autoAck = true)
        try {
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().toLifetimeRecord()))
            f.gateway.onAck = { f.storage.failWrites = true }
            f.graph.connectForForeground()
            withTimeout(2_000) { f.owner.lastReconciliation.first { it is PurchaseRecoveryResult.RetryRequired } }
            assertEquals(1, f.gateway.acks)
            f.storage.failWrites = false
            f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record().copy(acknowledged = true).toLifetimeRecord()))
            f.owner.requestReconciliation()
            withTimeout(2_000) { f.owner.lastReconciliation.first { it == PurchaseRecoveryResult.Complete } }
            assertEquals(1, f.gateway.acks)
            assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, f.repository.snapshot().evidence.single().acknowledgementState)
        } finally { f.scope.cancel() }
    }

    private class Fixture(val storage: MemoryStorage = MemoryStorage(), autoAck: Boolean = false) {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val connection = Connection()
        val gateway = Gateway()
        val repository = DurablePurchaseRepository(storage, PurchaseVerifier { PurchaseVerificationResult.VALID }, PurchaseClock { 100L })
        val owner = AndroidPurchaseRecoveryOwner(PurchaseReconciliationCoordinator(repository, connection, gateway), scope, recoverAcknowledgements = autoAck)
        val graph = AndroidBillingGraph(connection, ReactiveBillingEntitlementSource(), recoveryOwner = owner)
    }

    private class MemoryStorage(initial: String? = null) : PurchaseStorage {
        override val coordinationKey = Any()
        var value: String? = initial
        var failWrites = false
        override suspend fun read() = value?.let(PurchaseStorageRead::Present) ?: PurchaseStorageRead.Missing
        override suspend fun write(record: String) { check(!failWrites); value = record }
    }

    private class Connection : BillingConnectionManager {
        override val snapshot = MutableStateFlow(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null))
        var result = BillingConnectionResult.ALREADY_CONNECTED
        override suspend fun connect() = result
        override suspend fun disconnect() = Unit
    }

    private class Gateway : GuardedPurchaseAcknowledgementGateway {
        var result: LifetimeOwnedPurchaseQueryResult = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        var queries = 0
        var acks = 0
        var onAck: () -> Unit = {}
        var firstQueryBarrier: CompletableDeferred<LifetimeOwnedPurchaseQueryResult>? = null
        val firstEntered = CompletableDeferred<Unit>()
        val secondEntered = CompletableDeferred<Unit>()
        override suspend fun queryOwnedPurchases(): LifetimeOwnedPurchaseQueryResult {
            queries++
            if (queries == 1) { firstEntered.complete(Unit); return firstQueryBarrier?.await() ?: result }
            if (queries == 2) secondEntered.complete(Unit)
            return result
        }
        override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation): LifetimeAcknowledgementResult {
            error("Guarded acknowledgement must use the durable validation contract")
        }
        override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation, isCurrent: suspend () -> Boolean): LifetimeAcknowledgementResult {
            if (!isCurrent()) return LifetimeAcknowledgementResult.Failed(LifetimePurchaseFailure("stale", true))
            acks++
            onAck()
            return LifetimeAcknowledgementResult.Acknowledged
        }
    }

    private fun record() = BillingSdkPurchaseRecord("one", listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L,
        UnverifiedPurchaseStatus.PURCHASED, "original", "signature", false)
}
