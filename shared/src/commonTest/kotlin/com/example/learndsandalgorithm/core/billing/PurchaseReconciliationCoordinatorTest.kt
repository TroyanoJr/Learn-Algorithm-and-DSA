package com.example.learndsandalgorithm.core.billing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith

class PurchaseReconciliationCoordinatorTest {
    @Test
    fun callbackVariantsArePersistedBeforeAnyOwnershipDecision() = runBlocking {
        val f = Fixture()
        val first = record("one")
        val changed = first.copy(originalJson = "changed", signature = "new-signature")
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.ingest(update(first, changed)))
        val state = f.repository.snapshot()
        assertEquals("changed", state.evidence.single().originalSignedPayload)
        assertEquals("original", state.evidence.single().priorSignedPayloads.single().originalSignedPayload)
        assertEquals(VerifiedOwnershipState.UNCERTAIN, state.ownership.single().state)
        assertEquals(0, f.gateway.queries)
    }

    @Test
    fun failedQueryIsNotAnEmptyEnumeration() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("network", true))
        assertTrue(f.coordinator.reconcile() is PurchaseRecoveryResult.RetryRequired)
        val state = f.repository.snapshot()
        assertEquals(VerifiedOwnershipState.ACTIVE, state.ownership.single().state)
        assertEquals(PurchaseReconciliationState.IN_PROGRESS, state.reconciliationState)
    }

    @Test
    fun stagedEnumerationSurvivesInconclusiveVerificationAndQueuedCallback() = runBlocking {
        val f = Fixture()
        f.verification = PurchaseVerificationResult.INCONCLUSIVE
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("old")))
        assertTrue(f.coordinator.reconcile() is PurchaseRecoveryResult.RetryRequired)
        val operation = f.repository.currentOwnedPurchaseReconciliationOperation()
        assertTrue(f.coordinator.ingest(update(record("new"))) is PurchaseRecoveryResult.RetryRequired)
        assertEquals(operation, f.repository.currentOwnedPurchaseReconciliationOperation())
        assertEquals(PurchaseReconciliationState.ENUMERATED, f.repository.snapshot().reconciliationState)
        f.verification = PurchaseVerificationResult.VALID
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("old"), record("new")))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(setOf("old", "new"), f.repository.snapshot().evidence.map { it.purchaseToken }.toSet())
        assertEquals(null, f.repository.nextRecoveryEvidence())
    }

    @Test
    fun malformedEnumerationCannotBecomeSuccessfulAbsence() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one").copy(signature = null)))
        assertTrue(f.coordinator.reconcile() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(PurchaseReconciliationState.IN_PROGRESS, f.repository.snapshot().reconciliationState)
        assertTrue(f.repository.snapshot().evidence.isEmpty())
    }

    @Test
    fun pendingPurchaseNeverCreatesActiveOwner() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("pending").copy(status = UnverifiedPurchaseStatus.PENDING)))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        assertEquals(VerifiedOwnershipState.PENDING, f.repository.snapshot().ownership.single().state)
    }

    @Test
    fun callbackDuringQueryIsNotLostAndRequiresFreshReconciliation() = runBlocking {
        val f = Fixture()
        val barrier = CompletableDeferred<LifetimeOwnedPurchaseQueryResult>()
        f.gateway.barrier = barrier
        val recovery = async { f.coordinator.reconcile() }
        f.gateway.entered.await()
        val callback = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { f.coordinator.ingest(update(record("new"))) }
        assertTrue(f.repository.nextRecoveryEvidence() != null)
        barrier.complete(LifetimeOwnedPurchaseQueryResult.Observed(emptyList()))
        assertEquals(PurchaseRecoveryResult.Incomplete, recovery.await())
        assertEquals(PurchaseRecoveryResult.Incomplete, callback.await())
        assertEquals("new", f.repository.snapshot().evidence.single().purchaseToken)
        assertEquals(PurchaseReconciliationState.REQUIRED, f.repository.snapshot().reconciliationState)
    }

    @Test
    fun persistedInboxBlocksOfflineAuthorizationUntilProcessed() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        f.repository.enqueueRecoveryEvidence(listOf(ObservedPurchaseEvidence("new", listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L, PurchaseEvidenceState.PURCHASED, "original", "signature")))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(f.repository.snapshot(), 100L))
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one"), record("new")))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
    }

    @Test
    fun malformedCallbackRequiresFreshQueryEvenWithoutPersistableEvidence() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.ingest(update(record("one").copy(signature = null))))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(f.repository.snapshot(), 100L))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
    }

    @Test
    fun duplicateCallbackDuringQueryStillRequiresNewEnumeration() = runBlocking {
        val f = Fixture()
        val item = record("one")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(item))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        f.gateway.entered = CompletableDeferred()
        val barrier = CompletableDeferred<LifetimeOwnedPurchaseQueryResult>()
        f.gateway.barrier = barrier
        val recovery = async { f.coordinator.reconcile() }
        f.gateway.entered.await()
        val callback = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { f.coordinator.ingest(update(item)) }
        barrier.complete(LifetimeOwnedPurchaseQueryResult.Observed(listOf(item)))
        assertEquals(PurchaseRecoveryResult.Incomplete, recovery.await())
        assertEquals(PurchaseRecoveryResult.Incomplete, callback.await())
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(f.repository.snapshot(), 100L))
        f.gateway.barrier = null
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
    }

    @Test
    fun failedInboxWriteIsReportedAndDoesNotMutateStoredRecord() = runBlocking {
        val f = Fixture()
        f.storage.failWrites = true
        assertTrue(f.coordinator.ingest(update(record("one"))) is PurchaseRecoveryResult.RetryRequired)
        assertTrue(f.repository.snapshot().evidence.isEmpty())
        assertEquals(null, f.repository.nextRecoveryEvidence())
        f.storage.failWrites = false
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
    }

    @Test
    fun replayAfterRecordWriteBeforeInboxRemovalIsIdempotent() = runBlocking {
        val f = Fixture()
        val observation = ObservedPurchaseEvidence("one", listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L, PurchaseEvidenceState.PURCHASED, "original", "signature")
        f.repository.enqueueRecoveryEvidence(listOf(observation))
        f.repository.recordEvidence(observation)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(1, f.repository.snapshot().evidence.size)
        assertEquals(null, f.repository.nextRecoveryEvidence())
    }

    @Test
    fun directEvidenceChangePreservesInvalidatedStagedEnumeration(): Unit = runBlocking {
        val f = Fixture()
        val staged = observed("staged")
        val operation = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(staged))
        f.repository.recordEvidence(observed("direct"))
        assertEquals(null, f.repository.currentOwnedPurchaseReconciliationOperation())
        assertEquals(staged, f.repository.nextRecoveryEvidence())
        assertFailsWith<PurchaseRepositoryException> { f.repository.completeOwnedPurchaseReconciliation(operation) }
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(setOf("staged", "direct"), f.repository.snapshot().evidence.map { it.purchaseToken }.toSet())
    }

    @Test
    fun revocationRetainsOtherStagedObservationsWithoutRestoringRevokedToken(): Unit = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("revoked")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        val operation = f.repository.beginOwnedPurchaseReconciliation()
        val staged = observed("other")
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(observed("revoked"), staged))
        f.repository.markRevoked("revoked", 100L)
        assertEquals(staged, f.repository.nextRecoveryEvidence())
        assertFailsWith<PurchaseRepositoryException> { f.repository.completeOwnedPurchaseReconciliation(operation) }
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("other")))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(VerifiedOwnershipState.REVOKED, f.repository.snapshot().ownership.single { it.purchaseToken == "revoked" }.state)
    }

    @Test
    fun failedIngressBlocksOldAuthorizationAndAcknowledgementAcrossRepositoryInstances(): Unit = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        val attempt = f.repository.beginAcknowledgement("one")!!
        f.storage.failWrites = true
        assertTrue(f.coordinator.ingest(update(record("new"))) is PurchaseRecoveryResult.RetryRequired)
        val other = f.anotherRepository()
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(other.snapshot(), 100L))
        assertFailsWith<PurchaseRepositoryException> { other.beginAcknowledgement("one") }
        assertFailsWith<PurchaseRepositoryException> { other.completeAcknowledgement(attempt, PurchaseAcknowledgementOutcome.ACKNOWLEDGED) }
    }

    @Test
    fun failedIngressIsRetriedBeforeQueryEvenWhenThePurchaseIsNotReturned(): Unit = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        f.storage.failWrites = true
        assertTrue(f.coordinator.ingest(update(record("unseen"))) is PurchaseRecoveryResult.RetryRequired)
        f.storage.failWrites = false
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("network", true))
        assertTrue(f.recreate().reconcile() is PurchaseRecoveryResult.RetryRequired)
        assertTrue(f.repository.snapshot().evidence.any { it.purchaseToken == "unseen" })
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(f.repository.snapshot(), 100L))
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(VerifiedOwnershipState.NOT_OBSERVED, f.repository.snapshot().ownership.single { it.purchaseToken == "unseen" }.state)
    }

    @Test
    fun emptyCallbackInvalidatesAtomicCompletionEvenWithEmptyInbox(): Unit = runBlocking {
        val f = Fixture()
        val operation = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(operation, emptyList())
        f.repository.completeOwnedPurchaseReconciliation(operation)
        assertTrue(f.repository.isRecoveryComplete(operation))
        f.repository.enqueueRecoveryEvidence(emptyList())
        assertEquals(null, f.repository.nextRecoveryEvidence())
        assertFalse(f.repository.isRecoveryComplete(operation))
    }

    @Test
    fun duplicateCallbackAndRetirementCannotRestoreOldCompletion(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("one")
        val operation = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(item))
        f.repository.completeOwnedPurchaseReconciliation(operation)
        assertTrue(f.repository.isRecoveryComplete(operation))
        f.repository.enqueueRecoveryEvidence(listOf(item))
        f.repository.recordEvidence(item)
        f.repository.retireRecoveryEvidence(item)
        assertFalse(f.repository.isRecoveryComplete(operation))
        val newer = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(newer, listOf(item))
        f.repository.completeOwnedPurchaseReconciliation(newer)
        assertFalse(f.repository.isRecoveryComplete(operation))
        assertTrue(f.repository.isRecoveryComplete(newer))
    }

    @Test
    fun inconclusiveStagedEnumerationDoesNotPreventFreshAbsenceQuery(): Unit = runBlocking {
        val f = Fixture()
        f.verification = PurchaseVerificationResult.INCONCLUSIVE
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("old")))
        assertTrue(f.coordinator.reconcile() is PurchaseRecoveryResult.RetryRequired)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(2, f.gateway.queries)
        val snapshot = f.repository.snapshot()
        assertEquals("original", snapshot.evidence.single().originalSignedPayload)
        assertEquals(VerifiedOwnershipState.NOT_OBSERVED, snapshot.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 100L))
    }

    @Test
    fun abandonedEnumerationSurvivesRepositoryRecreationBeforeInboxDrain(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("old")
        val operation = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(item))
        f.repository.preserveAndAbandonEnumeration(operation)
        val restarted = f.anotherRepository()
        assertEquals(item, restarted.nextRecoveryEvidence())
        assertFailsWith<PurchaseRepositoryException> { restarted.preserveAndAbandonEnumeration(operation) }
        assertEquals(PurchaseReconciliationState.REQUIRED, restarted.snapshot().reconciliationState)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(item.originalSignedPayload, restarted.snapshot().evidence.single().originalSignedPayload)
    }

    @Test
    fun alreadyAcknowledgedObservationIsRecoveredWithoutSdkCall() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one").copy(acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcileAndRecoverAcknowledgements())
        assertEquals(0, f.gateway.acks.size)
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, f.repository.snapshot().evidence.single().acknowledgementState)
    }

    @Test
    fun eligibleUnacknowledgedPurchaseIsAcknowledgedOnlyAfterReconciliation() = runBlocking {
        val f = Fixture()
        f.gateway.ackResult = LifetimeAcknowledgementResult.Acknowledged
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcileAndRecoverAcknowledgements())
        assertEquals(1, f.gateway.acks.size)
        val state = f.repository.snapshot()
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, state.evidence.single().acknowledgementState)
        assertEquals(100L, state.lastReconciledAtMillis)
        assertEquals(100L, state.ownership.single().lastVerifiedAtMillis)
    }

    @Test
    fun uncertainAcknowledgementRequiresFreshQueryAndCanRecoverObservedSuccess() = runBlocking {
        val f = Fixture()
        f.gateway.ackResult = LifetimeAcknowledgementResult.Failed(LifetimePurchaseFailure("timeout", true))
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        assertTrue(f.coordinator.reconcileAndRecoverAcknowledgements() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(PurchaseAcknowledgementState.RETRY_REQUIRED, f.repository.snapshot().evidence.single().acknowledgementState)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("network", true))
        assertTrue(f.recreate().reconcileAndRecoverAcknowledgements() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(1, f.gateway.acks.size)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one").copy(acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcileAndRecoverAcknowledgements())
        assertEquals(1, f.gateway.acks.size)
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, f.repository.snapshot().evidence.single().acknowledgementState)
    }

    @Test
    fun pendingAndInvalidPurchasesNeverTriggerAcknowledgement() = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("pending").copy(status = UnverifiedPurchaseStatus.PENDING, acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcileAndRecoverAcknowledgements())
        assertEquals(PurchaseAcknowledgementState.UNKNOWN, f.repository.snapshot().evidence.single().acknowledgementState)
        f.verification = PurchaseVerificationResult.INVALID
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("bad").copy(acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.reconcileAndRecoverAcknowledgements())
        assertEquals(0, f.gateway.acks.size)
        assertEquals(PurchaseAcknowledgementState.REQUIRED, f.repository.snapshot().evidence.single { it.purchaseToken == "bad" }.acknowledgementState)
    }

    @Test
    fun stagedAcknowledgementObservationSurvivesRepositoryRecreation() = runBlocking {
        val f = Fixture()
        val op = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(op, listOf(observed("one")), mapOf("one" to true))
        f.anotherRepository().completeOwnedPurchaseReconciliation(op)
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, f.repository.snapshot().evidence.single().acknowledgementState)
    }

    @Test
    fun staleRecoveryOperationCannotBeginAcknowledgement(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("one")
        val op = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(op, listOf(item))
        f.repository.completeOwnedPurchaseReconciliation(op)
        f.repository.enqueueRecoveryEvidence(emptyList())
        assertFailsWith<PurchaseRepositoryException> { f.repository.beginRecoveryAcknowledgement(op, item) }
    }

    @Test
    fun rollbackPreservesStagedObservationAndRecoversAfterClockReturns() = runBlocking {
        val f = Fixture()
        val op = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(op, listOf(observed("one")))
        f.now = 99L
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        // The abandoned enumeration's durable time floor prevents a new query from
        // making an earlier timestamp authoritative.
        assertTrue(f.recreate().reconcile() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(null, f.repository.snapshot().lastReconciledAtMillis)
        assertEquals("one", f.repository.snapshot().evidence.single().purchaseToken)
        f.now = 100L
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals("original", f.repository.snapshot().evidence.single().originalSignedPayload)
    }

    @Test
    fun rejectedStagingKeepsEvidenceForLaterQuery() = runBlocking {
        val f = Fixture()
        f.now = 5L
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("future")))
        assertTrue(f.coordinator.reconcile() is PurchaseRecoveryResult.RetryRequired)
        assertEquals("future", f.repository.nextRecoveryEvidence()?.purchaseToken)
        f.now = 100L
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        assertEquals(VerifiedOwnershipState.NOT_OBSERVED, f.repository.snapshot().ownership.single().state)
    }

    @Test
    fun capacityRejectionCompactsOnlyExactHistoricalDuplicates() = runBlocking {
        val f = Fixture()
        val a = observed("one")
        val b = a.copy(originalSignedPayload = "changed", signature = "changed-signature")
        f.repository.recordEvidence(a)
        f.repository.recordEvidence(b)
        f.repository.recordEvidence(a)
        f.repository.recordEvidence(b)
        val before = f.repository.snapshot().evidence.single()
        assertEquals(3, before.priorSignedPayloads.size)
        f.storage.rejectNextCapacity = true
        f.repository.enqueueRecoveryEvidence(emptyList())
        val after = f.repository.snapshot().evidence.single()
        assertEquals(before.priorSignedPayloads.distinct(), after.priorSignedPayloads)
        assertEquals(before.originalSignedPayload, after.originalSignedPayload)
        assertEquals(before.signature, after.signature)
    }

    @Test
    fun capacityWithoutDuplicatesFailsWithoutDiscardingUniqueObservations() = runBlocking {
        val f = Fixture()
        f.repository.recordEvidence(observed("one"))
        f.storage.rejectNextCapacity = true
        assertTrue(f.coordinator.ingest(update(record("two"))) is PurchaseRecoveryResult.RetryRequired)
        assertEquals(listOf("one"), f.repository.snapshot().evidence.map { it.purchaseToken })
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        assertEquals(setOf("one", "two"), f.repository.snapshot().evidence.map { it.purchaseToken }.toSet())
    }

    @Test
    fun abandonedAcknowledgementFactsSurviveRecreationWithoutGrantingAcknowledgement(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("one")
        val op = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(op, listOf(item), mapOf("one" to true))
        f.repository.preserveAndAbandonEnumeration(op)
        val restarted = f.anotherRepository()
        assertEquals(listOf(ObservedAcknowledgementFact(item, true)), restarted.observedAcknowledgementFacts())
        restarted.drainRecoveryEvidence(item)
        assertEquals(PurchaseAcknowledgementState.REQUIRED, restarted.snapshot().evidence.single().acknowledgementState)
        assertEquals(listOf(ObservedAcknowledgementFact(item, true)), restarted.observedAcknowledgementFacts())
    }

    @Test
    fun failedStagingAndCallbackPreserveExactAcknowledgementVariants(): Unit = runBlocking {
        val f = Fixture()
        f.now = 5L
        val item = observed("one")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one").copy(acknowledged = true)))
        assertTrue(f.coordinator.reconcile() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(listOf(ObservedAcknowledgementFact(item, true)), f.repository.observedAcknowledgementFacts())
        f.now = 100L
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.ingest(update(record("one"))))
        assertEquals(setOf(ObservedAcknowledgementFact(item, true), ObservedAcknowledgementFact(item, false)),
            f.anotherRepository().observedAcknowledgementFacts().toSet())
        assertEquals(PurchaseAcknowledgementState.REQUIRED, f.repository.snapshot().evidence.single().acknowledgementState)
    }

    @Test
    fun contradictoryAcknowledgementRequiresNewConsistentQueryWithoutSendingAgain(): Unit = runBlocking {
        val f = Fixture()
        val item = record("one")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(item.copy(acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcileAndRecoverAcknowledgements())
        f.now = 200L
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(item))
        assertEquals(PurchaseRecoveryResult.Incomplete, f.recreate().reconcileAndRecoverAcknowledgements())
        val snapshot = f.repository.snapshot()
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, snapshot.evidence.single().acknowledgementState)
        assertEquals(VerifiedOwnershipState.UNCERTAIN, snapshot.ownership.single().state)
        assertEquals(100L, snapshot.lastReconciledAtMillis)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 200L))
        assertEquals(0, f.gateway.acks.size)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(item.copy(acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcileAndRecoverAcknowledgements())
        assertEquals(0, f.gateway.acks.size)
    }

    @Test
    fun atomicInboxMoveFitsWhereTwoWritesCannotUnderActualUtf8Limit(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("large").copy(originalSignedPayload = "é".repeat(4096))
        f.repository.enqueueRecoveryEvidence(listOf(item))
        f.storage.maxBytes = f.storage.byteSize + 1024
        assertFailsWith<PurchaseStorageCapacityException> { f.repository.recordEvidence(item) }
        assertEquals(item, f.repository.nextRecoveryEvidence())
        assertEquals(PurchaseEvidenceResult.ADDED, f.repository.drainRecoveryEvidence(item))
        assertEquals(null, f.repository.nextRecoveryEvidence())
        assertEquals(item.originalSignedPayload, f.repository.snapshot().evidence.single().originalSignedPayload)
        assertTrue(f.storage.byteSize <= f.storage.maxBytes)
    }

    @Test
    fun atomicDrainFailureRetainsHeadAndCanRetryAfterCapacityReturns(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("large").copy(originalSignedPayload = "é".repeat(4096))
        f.repository.enqueueRecoveryEvidence(listOf(item))
        val originalSize = f.storage.byteSize
        f.storage.maxBytes = originalSize
        assertFailsWith<PurchaseStorageCapacityException> { f.repository.drainRecoveryEvidence(item) }
        assertEquals(originalSize, f.storage.byteSize)
        assertEquals(item, f.repository.nextRecoveryEvidence())
        assertTrue(f.repository.snapshot().evidence.isEmpty())
        f.storage.maxBytes = originalSize + 1024
        assertEquals(PurchaseEvidenceResult.ADDED, f.repository.drainRecoveryEvidence(item))
        assertEquals(null, f.repository.nextRecoveryEvidence())
    }

    @Test
    fun dispatchRevalidationRejectsCallbackAndClockRollback(): Unit = runBlocking {
        val f = Fixture()
        val item = observed("one")
        val op = f.repository.beginOwnedPurchaseReconciliation()
        f.repository.recordSuccessfulOwnedPurchaseEnumeration(op, listOf(item), mapOf("one" to false))
        f.repository.completeOwnedPurchaseReconciliation(op)
        val ack = f.repository.beginRecoveryAcknowledgement(op, item)!!
        assertTrue(f.repository.isAcknowledgementDispatchCurrent(op, ack, item))
        f.now = 99L
        assertFalse(f.repository.isAcknowledgementDispatchCurrent(op, ack, item))
        f.now = 100L
        f.repository.enqueueRecoveryEvidence(emptyList())
        assertFalse(f.repository.isAcknowledgementDispatchCurrent(op, ack, item))
    }

    @Test
    fun cancelledAcknowledgementRequiresFreshQueryAndRecoversObservedSuccess(): Unit = runBlocking {
        val f = Fixture()
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one")))
        f.gateway.ackBarrier = CompletableDeferred()
        val running = async { f.coordinator.reconcileAndRecoverAcknowledgements() }
        f.gateway.ackEntered.await()
        running.cancelAndJoin()
        assertEquals(1, f.gateway.acks.size)
        assertTrue(f.repository.snapshot().evidence.single().acknowledgementOperationId != null)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("network", true))
        assertTrue(f.recreate().reconcileAndRecoverAcknowledgements() is PurchaseRecoveryResult.RetryRequired)
        assertEquals(1, f.gateway.acks.size)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("one").copy(acknowledged = true)))
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcileAndRecoverAcknowledgements())
        assertEquals(1, f.gateway.acks.size)
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, f.repository.snapshot().evidence.single().acknowledgementState)
    }

    @Test
    fun interruptedAcknowledgementWithUnconfirmedQueryUsesNewOperation(): Unit = runBlocking {
        val f = Fixture()
        val item = record("one")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(item))
        f.gateway.ackBarrier = CompletableDeferred()
        val running = async { f.coordinator.reconcileAndRecoverAcknowledgements() }
        f.gateway.ackEntered.await()
        running.cancelAndJoin()
        val old = f.gateway.acks.single()
        f.gateway.ackBarrier = null
        f.gateway.ackResult = LifetimeAcknowledgementResult.Acknowledged
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcileAndRecoverAcknowledgements())
        assertEquals(2, f.gateway.queries)
        assertEquals(2, f.gateway.acks.size)
        assertTrue(f.gateway.acks.last().operationId > old.operationId)
        assertFailsWith<PurchaseRepositoryException> {
            f.repository.completeAcknowledgement(old, PurchaseAcknowledgementOutcome.ACKNOWLEDGED)
        }
    }

    @Test
    fun enumerationIdentityConflictPersistsBothExactObservations(): Unit = runBlocking {
        val f = Fixture()
        val initial = record("one")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(initial))
        assertEquals(PurchaseRecoveryResult.Complete, f.coordinator.reconcile())
        val conflicting = initial.copy(purchaseTimeMillis = 20L, originalJson = "conflicting", signature = "other-signature")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(conflicting))
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.reconcile())
        val snapshot = f.repository.snapshot()
        val conflict = snapshot.conflicts.single()
        assertEquals("one", conflict.purchaseToken)
        assertEquals(setOf(observed("one"), observed("one").copy(purchaseTimeMillis = 20L,
            originalSignedPayload = "conflicting", signature = "other-signature")), conflict.observations.toSet())
        assertEquals(VerifiedOwnershipState.UNCERTAIN, snapshot.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 100L))
    }

    @Test
    fun invalidEnumerationConflictSurvivesRepositoryRecreationAndAbsence(): Unit = runBlocking {
        val f = Fixture()
        f.verification = PurchaseVerificationResult.INVALID
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(record("invalid")))
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.reconcile())
        val expected = PurchaseRecordConflict("invalid", listOf(observed("invalid")))
        assertEquals(listOf(expected), f.anotherRepository().snapshot().conflicts)
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(PurchaseRecoveryResult.Complete, f.recreate().reconcile())
        val snapshot = f.anotherRepository().snapshot()
        assertEquals(listOf(expected), snapshot.conflicts)
        assertEquals(VerifiedOwnershipState.NOT_OBSERVED, snapshot.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 100L))
    }

    @Test
    fun unresolvedEnumerationConflictPreventsLaterActivationAndAcknowledgement(): Unit = runBlocking {
        val f = Fixture()
        val item = record("one")
        f.gateway.result = LifetimeOwnedPurchaseQueryResult.Observed(listOf(item))
        f.verification = PurchaseVerificationResult.INVALID
        assertEquals(PurchaseRecoveryResult.Incomplete, f.coordinator.reconcile())
        f.verification = PurchaseVerificationResult.VALID
        f.gateway.ackResult = LifetimeAcknowledgementResult.Acknowledged
        assertEquals(PurchaseRecoveryResult.Incomplete, f.recreate().reconcileAndRecoverAcknowledgements())
        val snapshot = f.anotherRepository().snapshot()
        assertEquals(listOf(PurchaseRecordConflict("one", listOf(observed("one")))), snapshot.conflicts)
        assertEquals(VerifiedOwnershipState.UNCERTAIN, snapshot.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 100L))
        assertTrue(f.gateway.acks.isEmpty())
        assertFailsWith<PurchaseRepositoryException> { f.repository.beginAcknowledgement("one") }
    }

    private fun observed(token: String) = ObservedPurchaseEvidence(
        token, listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L,
        PurchaseEvidenceState.PURCHASED, "original", "signature"
    )

    private class Fixture {
        var verification = PurchaseVerificationResult.VALID
        var now = 100L
        val storage = MemoryStorage()
        val repository = newRepository()
        val gateway = Gateway()
        val connection = object : BillingConnectionManager {
            override val snapshot = MutableStateFlow(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null))
            override suspend fun connect() = BillingConnectionResult.ALREADY_CONNECTED
            override suspend fun disconnect() = Unit
        }
        val coordinator = PurchaseReconciliationCoordinator(repository, connection, gateway)
        fun recreate() = PurchaseReconciliationCoordinator(newRepository(), connection, gateway)
        fun anotherRepository() = newRepository()
        private fun newRepository() = DurablePurchaseRepository(storage, PurchaseVerifier { verification }, PurchaseClock { now })
    }

    private class MemoryStorage : PurchaseStorage {
        override val coordinationKey = Any()
        var failWrites = false
        var rejectNextCapacity = false
        var maxBytes = Int.MAX_VALUE
        val byteSize: Int get() = value?.encodeToByteArray()?.size ?: 0
        private var value: String? = null
        override suspend fun read() = value?.let(PurchaseStorageRead::Present) ?: PurchaseStorageRead.Missing
        override suspend fun write(record: String) {
            check(!failWrites)
            if (rejectNextCapacity) { rejectNextCapacity = false; throw PurchaseStorageCapacityException() }
            if (record.encodeToByteArray().size > maxBytes) throw PurchaseStorageCapacityException()
            value = record
        }
    }

    private class Gateway : LifetimePurchaseReconciliationGateway {
        var result: LifetimeOwnedPurchaseQueryResult = LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
        var queries = 0
        var barrier: CompletableDeferred<LifetimeOwnedPurchaseQueryResult>? = null
        var entered = CompletableDeferred<Unit>()
        override suspend fun queryOwnedPurchases(): LifetimeOwnedPurchaseQueryResult {
            queries++
            entered.complete(Unit)
            return barrier?.await() ?: result
        }
        val acks = mutableListOf<PurchaseAcknowledgementOperation>()
        var ackResult: LifetimeAcknowledgementResult? = null
        var ackBarrier: CompletableDeferred<LifetimeAcknowledgementResult>? = null
        val ackEntered = CompletableDeferred<Unit>()
        override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation): LifetimeAcknowledgementResult {
            acks.add(operation)
            ackEntered.complete(Unit)
            return ackBarrier?.await() ?: ackResult ?: error("Unexpected acknowledgement")
        }
    }

    private fun record(token: String) = LifetimePurchaseRecord(token, listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L, UnverifiedPurchaseStatus.PURCHASED, "original", "signature", false)
    private fun update(vararg records: LifetimePurchaseRecord) = LifetimePurchaseUpdate(LifetimePurchaseUpdateResult.OK, records.toList())
}
