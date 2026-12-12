package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.*

class PurchaseEntitlementCoordinatorTest {
    private class Storage : PurchaseStorage {
        override val coordinationKey = Any()
        var raw: String? = null
        var fail = false
        override suspend fun read() = raw?.let(PurchaseStorageRead::Present) ?: PurchaseStorageRead.Missing
        override suspend fun write(record: String) { check(!fail); raw = record }
    }
    private class Authority : PurchaseEntitlementAuthority {
        val decisions = mutableMapOf<CommercialPurchaseProof, CommercialPurchaseDecision>()
        var next: CommercialPurchaseProof? = null
        var beforeFetch: suspend () -> Unit = {}
        override suspend fun fetch(): CommercialPurchaseProof? { beforeFetch(); return next }
        override suspend fun verify(proof: CommercialPurchaseProof) = decisions[proof]
    }
    private class Fixture {
        val storage = Storage()
        val authority = Authority()
        var time = 100L
        val clock = PurchaseClock { time }
        val source = ReactiveBillingEntitlementSource()
        fun repository() = DurablePurchaseRepository(storage, PurchaseVerifier { PurchaseVerificationResult.VALID }, clock)
        fun coordinator() = PurchaseEntitlementCoordinator(repository(), authority, clock, source)
        fun proof(at: Long = time, premium: Boolean = true): CommercialPurchaseProof {
            val proof = CommercialPurchaseProof("proof-$at-$premium", "test-signature")
            authority.decisions[proof] = CommercialPurchaseDecision(
                if (premium) CommercialEntitlement.VERIFIED_PREMIUM else CommercialEntitlement.VERIFIED_NON_PREMIUM,
                if (premium) "token" else null, at, at + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS)
            authority.next = proof
            return proof
        }
    }
    @Test fun noProofRemainsUnknown(): Unit = runBlocking {
        val f = Fixture()
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())
        assertNull(f.storage.raw)
    }
    @Test fun authenticatedProofSurvivesRepositoryRecreationUntilExactExpiry(): Unit = runBlocking {
        val f = Fixture(); f.proof()
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, f.coordinator().refresh())
        f.authority.next = null
        f.time += PREMIUM_OFFLINE_AUTHORIZATION_MILLIS - 1
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, f.coordinator().evaluateOffline())
        f.time++
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
    }
    @Test fun replayDoesNotExtendExpiration(): Unit = runBlocking {
        val f = Fixture(); f.proof(); val c = f.coordinator()
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, c.refresh())
        f.time += PREMIUM_OFFLINE_AUTHORIZATION_MILLIS
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
        assertEquals(CommercialEntitlement.UNKNOWN, c.evaluateOffline())
    }
    @Test fun rollbackAfterObservedTimeFailsClosed(): Unit = runBlocking {
        val f = Fixture(); f.proof(); val c = f.coordinator(); c.refresh()
        f.time = 200; assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, c.evaluateOffline())
        f.time = 150; assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
    }
    @Test fun storedProofMustBeAuthenticatedAgain(): Unit = runBlocking {
        val f = Fixture(); val proof = f.proof(); val c = f.coordinator(); c.refresh()
        f.authority.decisions.remove(proof)
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
    }
    @Test fun newerNegativeProofReplacesPremiumAndOlderProofCannotRestoreIt(): Unit = runBlocking {
        val f = Fixture(); val old = f.proof(); val c = f.coordinator(); c.refresh()
        f.time++; f.proof(premium = false)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, c.refresh())
        f.authority.next = old
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, f.coordinator().evaluateOffline())
    }
    @Test fun failedReplacementCannotFallBackInSameCoordinator(): Unit = runBlocking {
        val f = Fixture(); f.proof(); val c = f.coordinator(); c.refresh()
        f.time++; f.proof(premium = false); f.storage.fail = true
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
        f.storage.fail = false
        assertEquals(CommercialEntitlement.UNKNOWN, c.evaluateOffline())
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, c.refresh())
    }
    @Test fun pendingObservationCannotAuthorizeNegativeOrMatchingPremium(): Unit = runBlocking {
        val f = Fixture(); f.proof(); val c = f.coordinator()
        f.repository().recordEvidence(ObservedPurchaseEvidence("token", listOf(LIFETIME_PREMIUM_PRODUCT_ID),
            10L, PurchaseEvidenceState.PENDING, "json", "signature"))
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
        f.time++; f.proof(premium = false)
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
    }
    @Test fun cancelledPendingRequiresCompleteAbsenceAndSurvivesRecreation(): Unit = runBlocking {
        val f = Fixture()
        val repository = f.repository()
        val connection = object : BillingConnectionManager {
            override val snapshot = MutableStateFlow(BillingConnectionSnapshot(
                BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null))
            override suspend fun connect() = BillingConnectionResult.ALREADY_CONNECTED
            override suspend fun disconnect() = Unit
        }
        var result: LifetimeOwnedPurchaseQueryResult = LifetimeOwnedPurchaseQueryResult.Observed(listOf(
            LifetimePurchaseRecord("token", listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L,
                UnverifiedPurchaseStatus.PENDING, "json", "signature", false)))
        var acknowledgements = 0
        val gateway = object : LifetimePurchaseReconciliationGateway {
            override suspend fun queryOwnedPurchases() = result
            override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation): LifetimeAcknowledgementResult {
                acknowledgements++
                return LifetimeAcknowledgementResult.Acknowledged
            }
        }
        val recovery = PurchaseReconciliationCoordinator(repository, connection, gateway)
        assertEquals(PurchaseRecoveryResult.Complete, recovery.reconcileAndRecoverAcknowledgements())
        assertEquals(VerifiedOwnershipState.PENDING, repository.snapshot().ownership.single().state)
        f.proof(premium = false)
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())
        assertEquals(0, acknowledgements)

        result = LifetimeOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("offline", true))
        assertTrue(recovery.reconcile() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(VerifiedOwnershipState.PENDING, repository.snapshot().ownership.single().state)
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
        f.time++
        f.proof(premium = false)
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())

        result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, recovery.reconcileAndRecoverAcknowledgements())
        val snapshot = repository.snapshot()
        assertEquals(VerifiedOwnershipState.NOT_OBSERVED, snapshot.ownership.single().state)
        assertEquals(PurchaseEvidenceState.PENDING, snapshot.evidence.single().state)
        assertEquals(PurchaseAcknowledgementState.UNKNOWN, snapshot.evidence.single().acknowledgementState)
        assertEquals(0, acknowledgements)
        f.time++
        f.proof(premium = false)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, f.coordinator().refresh())
        f.authority.next = null
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, f.coordinator().evaluateOffline())
        f.time += PREMIUM_OFFLINE_AUTHORIZATION_MILLIS
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
    }

    @Test fun explicitLocalRevocationBlocksMatchingProof(): Unit = runBlocking {
        val f = Fixture(); f.proof(); val c = f.coordinator()
        val repository = f.repository()
        repository.recordEvidence(ObservedPurchaseEvidence("token", listOf(LIFETIME_PREMIUM_PRODUCT_ID),
            10L, PurchaseEvidenceState.PURCHASED, "json", "signature"))
        repository.markRevoked("token", 100L)
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
    }
    @Test fun invalidLifetimeAndFutureProofDoNotGrant(): Unit = runBlocking {
        val f = Fixture(); val proof = f.proof(); val c = f.coordinator()
        val decision = f.authority.decisions.getValue(proof)
        f.authority.decisions[proof] = decision.copy(expiresAtMillis = decision.expiresAtMillis + 1)
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
        f.proof(at = 101L)
        assertEquals(CommercialEntitlement.UNKNOWN, c.refresh())
    }
    @Test fun sdkEnumerationDoesNotRenewCommercialProof(): Unit = runBlocking {
        val f = Fixture(); f.proof(); val c = f.coordinator(); c.refresh()
        f.time += PREMIUM_OFFLINE_AUTHORIZATION_MILLIS
        val repository = f.repository()
        val operation = repository.beginOwnedPurchaseReconciliation()
        repository.recordSuccessfulOwnedPurchaseEnumeration(operation, emptyList())
        repository.completeOwnedPurchaseReconciliation(operation)
        assertEquals(CommercialEntitlement.UNKNOWN, c.evaluateOffline())
    }
    @Test fun failedReplacementBlocksRecreatedCoordinatorAndOlderReplay(): Unit = runBlocking {
        val f = Fixture(); val old = f.proof(); f.coordinator().refresh()
        f.time++; val replacement = f.proof(premium = false); f.storage.fail = true
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())
        f.storage.fail = false; f.authority.next = old
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())
        f.authority.next = replacement
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, f.coordinator().refresh())
    }
    @Test fun revocationWithoutSdkEvidenceSurvivesRecreation(): Unit = runBlocking {
        val f = Fixture(); f.proof()
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, f.coordinator().refresh())
        f.repository().markRevoked("token", f.time)
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())
        f.time++; f.proof(premium = false)
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, f.coordinator().refresh())
    }
    @Test fun negativeFetchCannotAbsorbConcurrentPurchase(): Unit = runBlocking {
        val f = Fixture(); f.proof(premium = false)
        val started = CompletableDeferred<Unit>(); val proceed = CompletableDeferred<Unit>()
        f.authority.beforeFetch = { started.complete(Unit); proceed.await() }
        val refresh = async { f.coordinator().refresh() }
        started.await()
        f.repository().recordEvidence(ObservedPurchaseEvidence("token", listOf(LIFETIME_PREMIUM_PRODUCT_ID),
            f.time, PurchaseEvidenceState.PURCHASED, "json", "signature"))
        proceed.complete(Unit)
        assertEquals(CommercialEntitlement.UNKNOWN, refresh.await())
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
    }
    @Test fun observedExpiryCannotBeUndoneByClockRollback(): Unit = runBlocking {
        val f = Fixture(); f.proof(); f.coordinator().refresh()
        f.time += PREMIUM_OFFLINE_AUTHORIZATION_MILLIS
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
        f.time--
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().evaluateOffline())
        assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator().refresh())
    }
}
