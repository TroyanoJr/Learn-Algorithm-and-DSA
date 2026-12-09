package com.example.learndsandalgorithm.core.billing

import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DurablePurchaseRepositoryTest {
    @Test
    fun missingStorageIsEmptyButStillRequiresReconciliation() = runBlocking {
        val repo = repository(FakeBackend())
        val state = repo.snapshot()
        assertTrue(state.evidence.isEmpty())
        assertTrue(state.ownership.isEmpty())
        assertEquals(PurchaseReconciliationState.REQUIRED, state.reconciliationState)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(state, 100L))
    }

    @Test
    fun evidenceRoundTripsAcrossRepositoryRecreationWithoutCreatingOwnership() = runBlocking {
        val backend = FakeBackend()
        val first = repository(backend)
        assertEquals(PurchaseEvidenceResult.ADDED, first.recordEvidence(evidence("alpha")))
        val recreated = repository(backend).snapshot()
        assertEquals("alpha", recreated.evidence.single().purchaseToken)
        assertEquals(PurchaseVerificationState.UNVERIFIED, recreated.evidence.single().verificationState)
        assertTrue(recreated.ownership.isEmpty())
    }

    @Test
    fun unsupportedSchemaCorruptRecordAndReadFailureAreExplicit(): Unit = runBlocking {
        val backend = FakeBackend().apply {
            record = """{"schemaVersion":99,"evidence":[],"conflicts":[],"ownership":[],"reconciliationState":"REQUIRED","lastReconciledAtMillis":null}"""
        }
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }
        val incomplete = "{\"schemaVersion\":1}"
        backend.record = incomplete
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }
        assertFailsWith<PurchaseRepositoryException> { repository(backend).recordEvidence(evidence("must-not-replace")) }
        assertEquals(incomplete, backend.record)
        backend.record = "not-json"
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }
        backend.record = null
        backend.readFailure = true
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }
        Unit
    }

    @Test
    fun semanticallyImpossiblePersistedEvidenceAndOwnershipAreRejected(): Unit = runBlocking {
        val backend = FakeBackend().apply {
            record = """{"schemaVersion":1,"evidence":[{"purchaseToken":"pending","productIds":["premium_lifetime"],"purchaseTimeMillis":42,"state":"PENDING","originalSignedPayload":"signed","signature":"sig","acknowledgementState":"ACKNOWLEDGED","verificationState":"VALID","verificationTimeMillis":100,"reconciliationRequired":false,"acknowledgementRecoveryRequired":false}],"conflicts":[],"ownership":[],"reconciliationState":"REQUIRED","lastReconciledAtMillis":null}"""
        }
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }

        backend.record = """{"schemaVersion":1,"evidence":[{"purchaseToken":"pending","productIds":["premium_lifetime"],"purchaseTimeMillis":42,"state":"PENDING","originalSignedPayload":"signed","signature":"sig","acknowledgementState":"UNKNOWN","verificationState":"UNVERIFIED","verificationTimeMillis":null,"reconciliationRequired":false,"acknowledgementRecoveryRequired":false}],"conflicts":[],"ownership":[{"purchaseToken":"pending","productIds":["different.product"],"lastVerifiedAtMillis":null,"lastReconciledAtMillis":100,"state":"PENDING"}],"reconciliationState":"COMPLETE","lastReconciledAtMillis":100}"""
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }

        backend.record = """{"schemaVersion":1,"evidence":[{"purchaseToken":"evidence","productIds":["premium_lifetime"],"purchaseTimeMillis":42,"state":"PURCHASED","originalSignedPayload":"signed","signature":"sig","acknowledgementState":"REQUIRED","verificationState":"VALID","verificationTimeMillis":100,"reconciliationRequired":false,"acknowledgementRecoveryRequired":true}],"conflicts":[],"ownership":[{"purchaseToken":"different-owner","productIds":["premium_lifetime"],"lastVerifiedAtMillis":100,"lastReconciledAtMillis":100,"state":"ACTIVE"}],"reconciliationState":"COMPLETE","lastReconciledAtMillis":100}"""
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }

        backend.record = """{"schemaVersion":1,"evidence":[{"purchaseToken":"future","productIds":["premium_lifetime"],"purchaseTimeMillis":200,"state":"PURCHASED","originalSignedPayload":"signed","signature":"sig","acknowledgementState":"REQUIRED","verificationState":"VALID","verificationTimeMillis":100,"reconciliationRequired":true,"acknowledgementRecoveryRequired":true}],"conflicts":[],"ownership":[],"reconciliationState":"REQUIRED","lastReconciledAtMillis":null}"""
        assertFailsWith<PurchaseRepositoryException> { repository(backend).snapshot() }
        Unit
    }

    @Test
    fun failedWriteDoesNotPublishOrPersistTheProposedEvidence() = runBlocking {
        val backend = FakeBackend()
        val repo = repository(backend)
        repo.recordEvidence(evidence("stable"))
        backend.writeFailure = true
        assertFailsWith<PurchaseRepositoryException> { repo.recordEvidence(evidence("lost")) }
        backend.writeFailure = false
        assertEquals(setOf("stable"), repo.snapshot().evidence.map { it.purchaseToken }.toSet())
    }

    @Test
    fun transientStorageFailuresCanRecoverOnlyAfterASuccessfulRead() = runBlocking {
        val backend = FakeBackend()
        val repo = repository(backend)
        backend.readFailuresRemaining = 1
        assertFailsWith<PurchaseRepositoryException> { repo.snapshot() }
        assertTrue(repo.snapshot().evidence.isEmpty())

        repo.recordEvidence(evidence("stable"))
        backend.writeFailuresRemaining = 1
        assertFailsWith<PurchaseRepositoryException> { repo.recordEvidence(evidence("failed-write")) }
        assertEquals(PurchaseEvidenceResult.ADDED, repo.recordEvidence(evidence("recovered-write")))
        assertEquals(setOf("stable", "recovered-write"), repo.snapshot().evidence.map { it.purchaseToken }.toSet())
    }

    @Test
    fun separateRepositoriesSerializeConcurrentUpdatesWithoutLostTokens() = runBlocking {
        val backend = FakeBackend()
        val first = repository(backend)
        val second = repository(backend)
        val a = async { first.recordEvidence(evidence("a")) }
        val b = async { second.recordEvidence(evidence("b")) }
        a.await(); b.await()
        assertEquals(setOf("a", "b"), first.snapshot().evidence.map { it.purchaseToken }.toSet())
    }

    @Test
    fun sameTokenIsIdempotentAndDistinctTokensAreRetained() = runBlocking {
        val repo = repository(FakeBackend())
        val item = evidence("same")
        assertEquals(PurchaseEvidenceResult.ADDED, repo.recordEvidence(item))
        assertEquals(PurchaseEvidenceResult.DUPLICATE, repo.recordEvidence(item))
        repo.recordEvidence(evidence("other"))
        assertEquals(2, repo.snapshot().evidence.size)
    }

    @Test
    fun pendingAdvancesToPurchasedAndStalePendingCannotDowngradeIt() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        assertEquals(PurchaseEvidenceResult.ADDED, repo.recordEvidence(evidence("token", PurchaseEvidenceState.PENDING, "pending")))
        assertEquals(PurchaseEvidenceResult.UPDATED, repo.recordEvidence(evidence("token", PurchaseEvidenceState.PURCHASED, "purchased")))
        assertEquals(PurchaseEvidenceResult.DUPLICATE, repo.recordEvidence(evidence("token", PurchaseEvidenceState.PENDING, "pending")))
        val stored = repo.snapshot().evidence.single()
        assertEquals(PurchaseEvidenceState.PURCHASED, stored.state)
        assertEquals("purchased", stored.originalSignedPayload)
        assertEquals("pending", stored.priorSignedPayloads.single().originalSignedPayload)
        assertEquals("pending", stored.staleSignedPayloads.single().originalSignedPayload)
    }

    @Test
    fun conflictingImmutableTokenFactsArePreservedAndRequireReconciliation() = runBlocking {
        val repo = repository(FakeBackend())
        repo.recordEvidence(evidence("token"))
        val conflicting = evidence("token").copy(productIds = listOf("unexpected"))
        assertEquals(PurchaseEvidenceResult.CONFLICT, repo.recordEvidence(conflicting))
        val state = repo.snapshot()
        assertEquals("premium_lifetime", state.evidence.single().productIds.single())
        assertEquals(2, state.conflicts.single().observations.size)
        assertTrue(state.evidence.single().reconciliationRequired)
    }

    @Test
    fun verifiedReplacementPreservesPriorSignedPayloadAndRequiresFreshReconciliation() = runBlocking {
        val verifier = MutableVerifier(PurchaseVerificationResult.VALID)
        val repo = repository(FakeBackend(), verifier)
        val original = evidence("token")
        repo.recordEvidence(original)
        reconcile(repo, listOf(original))

        val evolved = original.copy(
            originalSignedPayload = "signed-payload-with-updated-acknowledgement-metadata",
            signature = "signature-for-evolved-payload"
        )
        assertEquals(PurchaseEvidenceResult.UPDATED, repo.recordEvidence(evolved))
        val changed = repo.snapshot()
        assertEquals(evolved.originalSignedPayload, changed.evidence.single().originalSignedPayload)
        assertEquals(original.originalSignedPayload, changed.evidence.single().priorSignedPayloads.single().originalSignedPayload)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(changed, 101L))

        reconcile(repo, listOf(evolved))
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 101L))
    }

    @Test
    fun invalidPayloadEvolutionPreservesPreviouslyAcceptedEvidence() = runBlocking {
        val verifier = MutableVerifier(PurchaseVerificationResult.VALID)
        val repo = repository(FakeBackend(), verifier)
        val original = evidence("token")
        repo.recordEvidence(original)
        reconcile(repo, listOf(original))

        verifier.result = PurchaseVerificationResult.INVALID
        val invalidReplacement = original.copy(originalSignedPayload = "invalid-replacement")
        assertEquals(PurchaseEvidenceResult.CONFLICT, repo.recordEvidence(invalidReplacement))
        val state = repo.snapshot()
        assertEquals(original.originalSignedPayload, state.evidence.single().originalSignedPayload)
        assertEquals(invalidReplacement.originalSignedPayload,
            state.conflicts.single().observations.last().originalSignedPayload)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(state, 101L))
    }

    @Test
    fun replacementEvidenceDuringClockRollbackIsPreservedAsAConflict() = runBlocking {
        val clock = MutableClock(100L)
        val original = evidence("token")
        val backend = FakeBackend()
        val verifier = MutableVerifier(PurchaseVerificationResult.VALID)
        val repo = repository(backend, verifier, clock)
        repo.recordEvidence(original)
        reconcile(repo, listOf(original))
        clock.value = 99L
        val replacement = original.copy(originalSignedPayload = "changed-payload")

        assertEquals(PurchaseEvidenceResult.CONFLICT, repo.recordEvidence(replacement))
        val restarted = repository(backend, verifier, clock)
        val state = restarted.snapshot()
        val stored = state.evidence.single()
        assertEquals(original.originalSignedPayload, stored.originalSignedPayload)
        assertEquals(original.signature, stored.signature)
        assertEquals(replacement, stored.unverifiedObservations.single())
        assertEquals(100L, stored.verificationTimeMillis)
        assertTrue(state.conflicts.isEmpty())
        assertEquals(PurchaseReconciliationState.REQUIRED, state.reconciliationState)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 99L))
        clock.value = 101L
        reconcile(restarted, listOf(replacement))
        val recovered = restarted.snapshot()
        assertEquals(replacement.originalSignedPayload, recovered.evidence.single().originalSignedPayload)
        assertTrue(recovered.evidence.single().unverifiedObservations.isEmpty())
        assertEquals(original.originalSignedPayload, recovered.evidence.single().priorSignedPayloads.single().originalSignedPayload)
        assertEquals(original.signature, recovered.evidence.single().priorSignedPayloads.single().signature)
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(recovered, 101L))
    }

    @Test
    fun stalePurchaseObservationsPreserveAcknowledgementRecoveryAndPendingIsIneligible(): Unit = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        val purchased = evidence("token")
        repo.recordEvidence(purchased)
        reconcile(repo, listOf(purchased))
        acknowledge(repo, "token", PurchaseAcknowledgementOutcome.RETRY_REQUIRED)

        assertEquals(PurchaseEvidenceResult.DUPLICATE, repo.recordEvidence(purchased))
        val stalePending = evidence("token", PurchaseEvidenceState.PENDING, payload = "stale-pending")
        assertEquals(PurchaseEvidenceResult.DUPLICATE, repo.recordEvidence(stalePending))
        val stored = repo.snapshot().evidence.single()
        assertEquals(PurchaseEvidenceState.PURCHASED, stored.state)
        assertEquals(PurchaseAcknowledgementState.RETRY_REQUIRED, stored.acknowledgementState)
        assertTrue(stored.acknowledgementRecoveryRequired)
        acknowledge(repo, "token", PurchaseAcknowledgementOutcome.ACKNOWLEDGED)
        assertEquals(PurchaseEvidenceResult.DUPLICATE, repo.recordEvidence(stalePending))
        val acknowledged = repo.snapshot().evidence.single()
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, acknowledged.acknowledgementState)
        assertFalse(acknowledged.acknowledgementRecoveryRequired)
        assertEquals(null, repo.beginAcknowledgement("token"))

        val pendingRepo = repository(FakeBackend())
        pendingRepo.recordEvidence(evidence("pending", PurchaseEvidenceState.PENDING))
        assertFailsWith<PurchaseRepositoryException> {
            pendingRepo.beginAcknowledgement("pending")
        }
        Unit
    }

    @Test
    fun historicalRevocationAndPendingTokenDoNotBlockAnotherActivePurchase() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        val revokedPurchase = evidence("old")
        repo.recordEvidence(revokedPurchase)
        reconcile(repo, listOf(revokedPurchase))
        repo.markRevoked("old", 100L)

        val pending = evidence("pending", PurchaseEvidenceState.PENDING)
        val active = evidence("new")
        repo.recordEvidence(pending)
        repo.recordEvidence(active)
        reconcile(repo, listOf(active, pending))

        val state = repo.snapshot()
        assertEquals(VerifiedOwnershipState.REVOKED,
            state.ownership.single { it.purchaseToken == "old" }.state)
        assertEquals(VerifiedOwnershipState.PENDING,
            state.ownership.single { it.purchaseToken == "pending" }.state)
        assertEquals(VerifiedOwnershipState.ACTIVE,
            state.ownership.single { it.purchaseToken == "new" }.state)
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 101L))
    }

    @Test
    fun multipleOwnershipRecordsAuthorizeFromAnyConsistentEligibleToken() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        val first = evidence("first")
        val second = evidence("second")
        reconcile(repo, listOf(first, second))
        repo.markRevoked("first", 100L)

        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 101L))
    }

    @Test
    fun staleAcknowledgementCallbackCannotOverwriteANewerAttempt() = runBlocking {
        val backend = FakeBackend()
        val repo = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        val purchase = evidence("token")
        repo.recordEvidence(purchase)
        reconcile(repo, listOf(purchase))

        val stale = repo.beginAcknowledgement("token") ?: error("Expected eligible acknowledgement")
        val restarted = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        val current = restarted.beginAcknowledgement("token") ?: error("Expected eligible acknowledgement")
        assertTrue(current.operationId > stale.operationId)
        assertFailsWith<PurchaseRepositoryException> {
            repo.completeAcknowledgement(stale, PurchaseAcknowledgementOutcome.ACKNOWLEDGED)
        }
        restarted.completeAcknowledgement(current, PurchaseAcknowledgementOutcome.RETRY_REQUIRED)
        assertEquals(PurchaseAcknowledgementState.RETRY_REQUIRED,
            restarted.snapshot().evidence.single().acknowledgementState)
    }

    @Test
    fun relevantConflictBlocksButBecomesIrrelevantAfterSuccessfulAbsenceEnumeration() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        val first = evidence("first")
        val second = evidence("second")
        reconcile(repo, listOf(first, second))

        assertEquals(PurchaseEvidenceResult.CONFLICT,
            repo.recordEvidence(first.copy(purchaseTimeMillis = 43L)))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 101L))

        reconcile(repo, listOf(second))
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 101L))
    }

    @Test
    fun successfulAbsenceIsNotRevocationAndLaterAuthorizedEnumerationRestoresToken() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        val purchase = evidence("account-token")
        reconcile(repo, listOf(purchase))
        reconcile(repo, emptyList())
        assertEquals(VerifiedOwnershipState.NOT_OBSERVED, repo.snapshot().ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 101L))

        reconcile(repo, listOf(purchase))
        assertEquals(VerifiedOwnershipState.ACTIVE, repo.snapshot().ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 101L))
    }

    @Test
    fun ambiguousLegacyRevocationIsPreservedAsUncertainUntilFreshEnumeration() = runBlocking {
        val backend = FakeBackend().apply {
            record = """{"schemaVersion":1,"evidence":[{"purchaseToken":"legacy","productIds":["premium_lifetime"],"purchaseTimeMillis":42,"state":"PURCHASED","originalSignedPayload":"signed-private-data","signature":"signature-private-data","acknowledgementState":"RETRY_REQUIRED","verificationState":"VALID","verificationTimeMillis":100,"reconciliationRequired":false,"acknowledgementRecoveryRequired":true}],"conflicts":[],"ownership":[{"purchaseToken":"legacy","productIds":["premium_lifetime"],"lastVerifiedAtMillis":100,"lastReconciledAtMillis":100,"state":"REVOKED"}],"reconciliationState":"COMPLETE","lastReconciledAtMillis":100}"""
        }
        val repo = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        val migrated = repo.snapshot()
        assertEquals(PurchaseReconciliationState.REQUIRED, migrated.reconciliationState)
        assertEquals(VerifiedOwnershipState.UNCERTAIN, migrated.ownership.single().state)
        assertEquals("signed-private-data", migrated.evidence.single().originalSignedPayload)
        assertEquals(PurchaseAcknowledgementState.RETRY_REQUIRED,
            migrated.evidence.single().acknowledgementState)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(migrated, 100L))

        reconcile(repo, listOf(evidence("legacy")))
        assertEquals(VerifiedOwnershipState.ACTIVE, repo.snapshot().ownership.single().state)
    }

    @Test
    fun unverifiedEnumeratedPurchaseLeavesReconciliationIncomplete() = runBlocking {
        val backend = FakeBackend()
        val verifier = MutableVerifier(PurchaseVerificationResult.INCONCLUSIVE)
        val repo = repository(backend, verifier)
        val purchase = evidence("unknown")
        val operation = repo.beginOwnedPurchaseReconciliation()
        repo.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(purchase))
        assertFailsWith<PurchaseRepositoryException> {
            repo.completeOwnedPurchaseReconciliation(operation)
        }
        val restarted = repository(backend, verifier)
        val state = restarted.snapshot()
        assertEquals(PurchaseReconciliationState.ENUMERATED, state.reconciliationState)
        assertTrue(state.ownership.isEmpty())
        assertEquals(operation, restarted.currentOwnedPurchaseReconciliationOperation())
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 101L))
        assertFailsWith<PurchaseRepositoryException> {
            restarted.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(purchase.copy(signature = "different")))
        }
        verifier.result = PurchaseVerificationResult.VALID
        restarted.completeOwnedPurchaseReconciliation(operation)
        val recovered = restarted.snapshot()
        assertEquals(PurchaseReconciliationState.COMPLETE, recovered.reconciliationState)
        assertEquals(purchase.originalSignedPayload, recovered.evidence.single().originalSignedPayload)
        assertEquals(purchase.signature, recovered.evidence.single().signature)
        assertEquals(VerifiedOwnershipState.ACTIVE, recovered.ownership.single().state)
    }

    @Test
    fun persistedReconciliationOperationResumesAcrossBothProcessBoundaries() = runBlocking {
        val backend = FakeBackend()
        val first = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        val purchase = evidence("resumed")
        val operation = first.beginOwnedPurchaseReconciliation()

        val restartedBeforeEnumeration = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        assertEquals(operation, restartedBeforeEnumeration.currentOwnedPurchaseReconciliationOperation())
        restartedBeforeEnumeration.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(purchase))

        val restartedAfterEnumeration = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        assertEquals(operation, restartedAfterEnumeration.currentOwnedPurchaseReconciliationOperation())
        assertFailsWith<PurchaseRepositoryException> {
            restartedAfterEnumeration.beginOwnedPurchaseReconciliation()
        }
        restartedAfterEnumeration.completeOwnedPurchaseReconciliation(operation)

        val state = restartedAfterEnumeration.snapshot()
        assertEquals(PurchaseReconciliationState.COMPLETE, state.reconciliationState)
        assertEquals(VerifiedOwnershipState.ACTIVE, state.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 101L))
    }

    @Test
    fun clockCancellationPropagatesAndLeavesThePersistedOperationRecoverable() = runBlocking {
        val repo = DurablePurchaseRepository(
            FakeStorage(FakeBackend()),
            MutableVerifier(PurchaseVerificationResult.VALID),
            PurchaseClock { throw CancellationException("clock cancelled") }
        )
        val operation = repo.beginOwnedPurchaseReconciliation()
        assertFailsWith<CancellationException> {
            repo.recordSuccessfulOwnedPurchaseEnumeration(operation, emptyList())
        }
        assertEquals(PurchaseReconciliationState.IN_PROGRESS, repo.snapshot().reconciliationState)
        assertEquals(operation, repo.currentOwnedPurchaseReconciliationOperation())
    }

    @Test
    fun evidenceArrivalDuringVerificationRejectsTheOldReconciliationResult() = runBlocking {
        supervisorScope {
            val verifier = BlockingVerifier()
            val repo = repository(FakeBackend(), verifier)
            val operation = repo.beginOwnedPurchaseReconciliation()
            repo.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(evidence("queried")))
            val completion = async { repo.completeOwnedPurchaseReconciliation(operation) }
            try {
                withTimeout(5_000L) { verifier.entered.await() }

                repo.recordEvidence(evidence("arrived-during-query"))
                verifier.release.complete(PurchaseVerificationResult.VALID)
                assertFailsWith<PurchaseRepositoryException> { withTimeout(5_000L) { completion.await() } }
                assertEquals(setOf("arrived-during-query"),
                    repo.snapshot().evidence.map { it.purchaseToken }.toSet())
                assertEquals(PurchaseReconciliationState.REQUIRED, repo.snapshot().reconciliationState)
            } finally {
                verifier.release.complete(PurchaseVerificationResult.VALID)
                completion.cancel()
            }
        }
        Unit
    }

    @Test
    fun overlappingReconciliationOperationsRejectTheOlderResult() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        val older = repo.beginOwnedPurchaseReconciliation()
        val newer = repo.beginOwnedPurchaseReconciliation()
        assertTrue(newer.operationId > older.operationId)
        assertFailsWith<PurchaseRepositoryException> {
            repo.recordSuccessfulOwnedPurchaseEnumeration(older, listOf(evidence("old")))
        }
        reconcile(repo, listOf(evidence("new")))
        assertEquals(VerifiedOwnershipState.ACTIVE,
            repo.snapshot().ownership.single { it.purchaseToken == "new" }.state)
    }

    @Test
    fun revocationDuringEnumerationCannotBeUndoneByTheStaleQueryResult() = runBlocking {
        supervisorScope {
            val backend = FakeBackend()
            val setup = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
            val purchase = evidence("token")
            reconcile(setup, listOf(purchase))
            val verifier = BlockingVerifier()
            val repo = repository(backend, verifier)
            val operation = repo.beginOwnedPurchaseReconciliation()
            repo.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(purchase))
            val completion = async { repo.completeOwnedPurchaseReconciliation(operation) }
            try {
                withTimeout(5_000L) { verifier.entered.await() }
                repo.markRevoked("token", 100L)
                verifier.release.complete(PurchaseVerificationResult.VALID)

                assertFailsWith<PurchaseRepositoryException> { withTimeout(5_000L) { completion.await() } }
                assertEquals(VerifiedOwnershipState.REVOKED, repo.snapshot().ownership.single().state)
                assertEquals(OfflinePurchaseAuthorization.REVOKED,
                    OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 100L))
            } finally {
                verifier.release.complete(PurchaseVerificationResult.VALID)
                completion.cancel()
            }
        }
        Unit
    }

    @Test
    fun evidenceHistoryHasNoArbitraryRecordLimit() = runBlocking {
        val repo = repository(FakeBackend())
        repeat(40) { repo.recordEvidence(evidence("token-$it")) }
        assertEquals(40, repo.snapshot().evidence.size)
    }

    @Test
    fun onlyVerifierCanCreateVerifiedOwnershipAndAcknowledgementIsIndependent() = runBlocking {
        val backend = FakeBackend()
        val verifier = MutableVerifier(PurchaseVerificationResult.VALID)
        val repo = repository(backend, verifier)
        repo.recordEvidence(evidence("verified"))
        assertEquals(PurchaseVerificationResult.VALID, repo.verifyPurchase("verified"))
        val unreconciled = repo.snapshot()
        assertEquals(VerifiedOwnershipState.UNCERTAIN, unreconciled.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(unreconciled, 101L))
        reconcile(repo, listOf(evidence("verified")))
        acknowledge(repo, "verified", PurchaseAcknowledgementOutcome.RETRY_REQUIRED)
        var state = repo.snapshot()
        assertEquals(PurchaseVerificationState.VALID, state.evidence.single().verificationState)
        assertEquals(PurchaseAcknowledgementState.RETRY_REQUIRED, state.evidence.single().acknowledgementState)
        assertEquals(100L, state.evidence.single().verificationTimeMillis)
        assertEquals(VerifiedOwnershipState.ACTIVE, state.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 101L))
        val recreated = repository(backend, verifier).snapshot()
        assertEquals(PurchaseAcknowledgementState.RETRY_REQUIRED,
            recreated.evidence.single().acknowledgementState)
        assertTrue(recreated.evidence.single().acknowledgementRecoveryRequired)
        acknowledge(repo, "verified", PurchaseAcknowledgementOutcome.ACKNOWLEDGED)
        state = repository(backend, verifier, clock = FixedClock(200L)).snapshot()
        assertEquals(PurchaseAcknowledgementState.ACKNOWLEDGED, state.evidence.single().acknowledgementState)
        assertEquals(100L, state.ownership.single().lastVerifiedAtMillis)
    }

    @Test
    fun invalidAndInconclusiveVerificationNeverCreateOwnership() = runBlocking {
        for (result in listOf(PurchaseVerificationResult.INVALID, PurchaseVerificationResult.INCONCLUSIVE)) {
            val repo = repository(FakeBackend(), MutableVerifier(result))
            repo.recordEvidence(evidence("token"))
            assertEquals(result, repo.verifyPurchase("token"))
            assertTrue(repo.snapshot().ownership.isEmpty())
        }
    }

    @Test
    fun verifierResultCommitsOnlyWhenTheExactEvidenceStillMatches() = runBlocking {
        val backend = FakeBackend()
        val verifier = BlockingVerifier()
        val repo = repository(backend, verifier)
        repo.recordEvidence(evidence("token"))
        val verification = async { repo.verifyPurchase("token") }
        withTimeout(5_000L) { verifier.entered.await() }
        repo.recordEvidence(evidence("token").copy(productIds = listOf("conflicting-product")))
        verifier.release.complete(PurchaseVerificationResult.VALID)
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE, verification.await())
        assertEquals(VerifiedOwnershipState.UNCERTAIN, repo.snapshot().ownership.single().state)
    }

    @Test
    fun snapshotDoesNotReturnOwnershipReadBeforeConcurrentRevocation() = runBlocking {
        val backend = FakeBackend()
        val setup = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        setup.recordEvidence(evidence("token"))
        setup.verifyPurchase("token")
        reconcile(setup, listOf(evidence("token")))

        val verifier = BlockingVerifier()
        val reader = repository(backend, verifier)
        val pendingSnapshot = async { reader.snapshot() }
        withTimeout(5_000L) { verifier.entered.await() }
        reader.markRevoked("token", 160L)
        verifier.release.complete(PurchaseVerificationResult.VALID)

        val snapshot = pendingSnapshot.await()
        assertEquals(OfflinePurchaseAuthorization.REVOKED,
            OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 160L))
        assertTrue(snapshot.ownership.any { it.state == VerifiedOwnershipState.REVOKED })
    }

    @Test
    fun ownedReconciliationEnablesOnlyVerifiedPresentOwnership() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        repo.recordEvidence(evidence("token"))
        repo.verifyPurchase("token")
        reconcile(repo, listOf(evidence("token")))
        val state = repo.snapshot()
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED, OfflinePurchaseAuthorizationPolicy.evaluate(state, 151L))
    }

    @Test
    fun deserializedVerifiedFlagsAloneDoNotSurviveWithoutAuthenticityVerification() = runBlocking {
        val backend = FakeBackend()
        val trusted = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        trusted.recordEvidence(evidence("token"))
        trusted.verifyPurchase("token")
        reconcile(trusted, listOf(evidence("token")))

        val unavailable = repository(backend, MutableVerifier(PurchaseVerificationResult.INCONCLUSIVE)).snapshot()
        assertEquals(VerifiedOwnershipState.UNCERTAIN, unavailable.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(unavailable, 151L))
        assertTrue(repository(backend, MutableVerifier(PurchaseVerificationResult.VALID)).snapshot().ownership.isNotEmpty())
    }

    @Test
    fun acknowledgementRetryDoesNotExtendOfflineAuthorization() = runBlocking {
        val backend = FakeBackend()
        val repo = repository(backend, MutableVerifier(PurchaseVerificationResult.VALID))
        repo.recordEvidence(evidence("token"))
        repo.verifyPurchase("token")
        reconcile(repo, listOf(evidence("token")))
        val initial = repo.snapshot()
        acknowledge(repo, "token", PurchaseAcknowledgementOutcome.RETRY_REQUIRED)
        val afterRetry = repo.snapshot()
        assertEquals(initial.ownership.single().lastVerifiedAtMillis, afterRetry.ownership.single().lastVerifiedAtMillis)
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED, OfflinePurchaseAuthorizationPolicy.evaluate(afterRetry, 151L))
    }

    @Test
    fun revocationInvalidatesCachedAuthorizationImmediately() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        repo.recordEvidence(evidence("token")); repo.verifyPurchase("token")
        reconcile(repo, listOf(evidence("token")))
        repo.markRevoked("token", 151L)
        assertEquals(OfflinePurchaseAuthorization.REVOKED, OfflinePurchaseAuthorizationPolicy.evaluate(repo.snapshot(), 151L))
    }

    @Test
    fun localReverificationCannotClearConfirmedRevocation() = runBlocking {
        val backend = FakeBackend()
        val verifier = MutableVerifier(PurchaseVerificationResult.VALID)
        val repo = repository(backend, verifier)
        repo.recordEvidence(evidence("token"))
        repo.verifyPurchase("token")
        reconcile(repo, listOf(evidence("token")))
        repo.markRevoked("token", 160L)

        assertEquals(PurchaseVerificationResult.VALID, repo.verifyPurchase("token"))
        val snapshot = repo.snapshot()
        assertEquals(VerifiedOwnershipState.REVOKED, snapshot.ownership.single().state)
        assertEquals(OfflinePurchaseAuthorization.REVOKED,
            OfflinePurchaseAuthorizationPolicy.evaluate(snapshot, 160L))
    }

    @Test
    fun verificationAndReconciliationTimestampsCannotMoveBackward() = runBlocking {
        val backend = FakeBackend()
        val verifier = MutableVerifier(PurchaseVerificationResult.VALID)
        val clockNow = MutableClock(100L)
        val initial = repository(backend, verifier, clock = clockNow)
        initial.recordEvidence(evidence("token"))
        initial.verifyPurchase("token")
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE,
            repository(backend, verifier, clock = FixedClock(99L)).verifyPurchase("token"))
        val operation = initial.beginOwnedPurchaseReconciliation()
        initial.recordSuccessfulOwnedPurchaseEnumeration(operation, listOf(evidence("token")))
        initial.completeOwnedPurchaseReconciliation(operation)
        val rollbackOperation = initial.beginOwnedPurchaseReconciliation()
        initial.recordSuccessfulOwnedPurchaseEnumeration(rollbackOperation, listOf(evidence("token")))
        clockNow.value = 99L
        assertFailsWith<PurchaseRepositoryException> {
            initial.completeOwnedPurchaseReconciliation(rollbackOperation)
        }
        clockNow.value = 100L
        assertEquals(100L, initial.snapshot().lastReconciledAtMillis)
    }

    @Test
    fun offlinePolicyEnforcesSevenDayBoundaryAndTimestampSanity() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        repo.recordEvidence(evidence("token")); repo.verifyPurchase("token")
        reconcile(repo, listOf(evidence("token")))
        val state = repo.snapshot()
        assertEquals(OfflinePurchaseAuthorization.AUTHORIZED,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 100L + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS - 1L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state, 100L + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(state, 99L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(state.copy(
            ownership = state.ownership.map { it.copy(lastVerifiedAtMillis = null) }
        ), 101L))
        val nearOverflow = state.copy(
            evidence = state.evidence.map { it.copy(verificationTimeMillis = Long.MAX_VALUE - PREMIUM_OFFLINE_AUTHORIZATION_MILLIS + 1L) },
            ownership = state.ownership.map {
                it.copy(lastVerifiedAtMillis = Long.MAX_VALUE - PREMIUM_OFFLINE_AUTHORIZATION_MILLIS + 1L,
                    lastReconciledAtMillis = Long.MAX_VALUE)
            },
            lastReconciledAtMillis = Long.MAX_VALUE
        )
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(nearOverflow, Long.MAX_VALUE))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state.copy(lastReconciledAtMillis = 149L), 200L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state.copy(
                ownership = state.ownership.map {
                    it.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
                }
            ), 200L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state.copy(
                ownership = state.ownership.map { it.copy(lastReconciledAtMillis = 201L) }
            ), 200L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(state.copy(
                ownership = state.ownership.map {
                    it.copy(state = VerifiedOwnershipState.REVOKED, lastReconciledAtMillis = 41L)
                }
            ), 200L))
        val contradictoryOwner = state.copy(ownership = state.ownership + state.ownership.single().copy(
            purchaseToken = "other-token", productIds = listOf("unexpected.product")
        ))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN,
            OfflinePurchaseAuthorizationPolicy.evaluate(contradictoryOwner, 200L))
    }

    @Test
    fun missingOrIncompleteEvidenceAndCorruptStorageCannotAuthorizeOffline() = runBlocking {
        val repo = repository(FakeBackend(), MutableVerifier(PurchaseVerificationResult.VALID))
        repo.recordEvidence(evidence("token")); repo.verifyPurchase("token")
        val state = repo.snapshot()
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(null, 100L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(state, 100L))
        assertEquals(OfflinePurchaseAuthorization.UNKNOWN, OfflinePurchaseAuthorizationPolicy.evaluate(
            state.copy(evidence = state.evidence.map { it.copy(verificationState = PurchaseVerificationState.INVALID) },
                reconciliationState = PurchaseReconciliationState.COMPLETE, lastReconciledAtMillis = 100L), 100L))
    }

    @Test
    fun sensitivePurchaseValuesAreRedactedFromModelStringForms() {
        val item = evidence("secret-token")
        assertFalse(item.toString().contains("secret-token"))
        assertFalse(item.toString().contains("signed-private-data"))
    }

    private fun repository(
        backend: FakeBackend,
        verifier: PurchaseVerifier = MutableVerifier(PurchaseVerificationResult.INCONCLUSIVE),
        clock: PurchaseClock = FixedClock(100L)
    ) = DurablePurchaseRepository(FakeStorage(backend), verifier, clock)

    private suspend fun reconcile(repo: DurablePurchaseRepository, purchases: List<ObservedPurchaseEvidence>) {
        val operation = repo.beginOwnedPurchaseReconciliation()
        repo.recordSuccessfulOwnedPurchaseEnumeration(operation, purchases)
        repo.completeOwnedPurchaseReconciliation(operation)
    }

    private suspend fun acknowledge(
        repo: DurablePurchaseRepository,
        token: String,
        outcome: PurchaseAcknowledgementOutcome
    ) {
        val operation = repo.beginAcknowledgement(token)
            ?: throw AssertionError("Expected an acknowledgement operation")
        repo.completeAcknowledgement(operation, outcome)
    }

    private fun evidence(token: String, state: PurchaseEvidenceState = PurchaseEvidenceState.PURCHASED, payload: String = "signed-private-data") =
        ObservedPurchaseEvidence(token, listOf("premium_lifetime"), 42L, state, payload, "signature-private-data")

    private class FixedClock(private val value: Long) : PurchaseClock { override fun nowMillis() = value }
    private class MutableClock(var value: Long) : PurchaseClock { override fun nowMillis() = value }
    private class MutableVerifier(var result: PurchaseVerificationResult) : PurchaseVerifier {
        override suspend fun verify(evidence: ObservedPurchaseEvidence) = result
    }
    private class BlockingVerifier : PurchaseVerifier {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<PurchaseVerificationResult>()
        override suspend fun verify(evidence: ObservedPurchaseEvidence): PurchaseVerificationResult {
            entered.complete(Unit)
            return release.await()
        }
    }

    private class FakeBackend {
        val lock = Mutex()
        var record: String? = null
        var readFailure = false
        var writeFailure = false
        var readFailuresRemaining = 0
        var writeFailuresRemaining = 0
    }

    private class FakeStorage(private val backend: FakeBackend) : PurchaseStorage {
        override val coordinationKey: Any = backend
        override suspend fun read(): PurchaseStorageRead = backend.lock.withLock {
            if (backend.readFailuresRemaining > 0) {
                backend.readFailuresRemaining--
                error("transient read failure")
            }
            check(!backend.readFailure)
            backend.record?.let(PurchaseStorageRead::Present) ?: PurchaseStorageRead.Missing
        }
        override suspend fun write(record: String) = backend.lock.withLock {
            if (backend.writeFailuresRemaining > 0) {
                backend.writeFailuresRemaining--
                error("transient write failure")
            }
            check(!backend.writeFailure)
            backend.record = record
        }
    }
}
