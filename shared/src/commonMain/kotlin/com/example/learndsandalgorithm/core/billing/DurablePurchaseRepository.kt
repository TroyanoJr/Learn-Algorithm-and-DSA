package com.example.learndsandalgorithm.core.billing

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

const val PURCHASE_RECORD_SCHEMA_VERSION = 1
const val PREMIUM_OFFLINE_AUTHORIZATION_MILLIS = 604_800_000L

enum class PurchaseEvidenceState { PENDING, PURCHASED }
enum class PurchaseAcknowledgementState { UNKNOWN, REQUIRED, ACKNOWLEDGED, RETRY_REQUIRED }
enum class PurchaseAcknowledgementOutcome { ACKNOWLEDGED, RETRY_REQUIRED }
enum class PurchaseVerificationState { UNVERIFIED, VALID, INVALID, INCONCLUSIVE }
enum class PurchaseReconciliationState { REQUIRED, IN_PROGRESS, ENUMERATED, COMPLETE, INCOMPLETE }
enum class VerifiedOwnershipState { ACTIVE, PENDING, NOT_OBSERVED, UNCERTAIN, REVOKED }
enum class PurchaseVerificationResult { VALID, INVALID, INCONCLUSIVE }
enum class PurchaseEvidenceResult { ADDED, UPDATED, DUPLICATE, CONFLICT }
enum class OfflinePurchaseAuthorization { AUTHORIZED, UNKNOWN, REVOKED }

@Serializable
data class SignedPurchasePayload(
    val originalSignedPayload: String,
    val signature: String
) {
    override fun toString(): String = "SignedPurchasePayload(redacted)"
}

/** The SDK observation is data, not ownership authority. Its string form deliberately redacts secrets. */
@Serializable
data class ObservedPurchaseEvidence(
    val purchaseToken: String,
    val productIds: List<String>,
    val purchaseTimeMillis: Long,
    val state: PurchaseEvidenceState,
    val originalSignedPayload: String,
    val signature: String
) {
    override fun toString(): String = "ObservedPurchaseEvidence(redacted)"
}

/** Persisted observed facts and workflow state. Verification and acknowledgement remain independent. */
@Serializable
data class PersistedPurchaseEvidence(
    val purchaseToken: String,
    val productIds: List<String>,
    val purchaseTimeMillis: Long,
    val state: PurchaseEvidenceState,
    val originalSignedPayload: String,
    val signature: String,
    val acknowledgementState: PurchaseAcknowledgementState,
    val verificationState: PurchaseVerificationState,
    val verificationTimeMillis: Long?,
    val reconciliationRequired: Boolean,
    val acknowledgementRecoveryRequired: Boolean,
    val priorSignedPayloads: List<SignedPurchasePayload> = emptyList(),
    val staleSignedPayloads: List<SignedPurchasePayload> = emptyList(),
    val nextAcknowledgementOperationId: Long = 0L,
    val acknowledgementOperationId: Long? = null,
    val unverifiedObservations: List<ObservedPurchaseEvidence> = emptyList()
) {
    override fun toString(): String = "PersistedPurchaseEvidence(redacted)"
}

@Serializable
data class VerifiedPurchaseOwnership(
    val purchaseToken: String,
    val productIds: List<String>,
    val lastVerifiedAtMillis: Long?,
    val lastReconciledAtMillis: Long?,
    val state: VerifiedOwnershipState
) {
    override fun toString(): String = "VerifiedPurchaseOwnership(redacted)"
}

@Serializable
data class PurchaseRecordConflict(
    val purchaseToken: String,
    val observations: List<ObservedPurchaseEvidence>
) {
    override fun toString(): String = "PurchaseRecordConflict(redacted)"
}

@ConsistentCopyVisibility
data class PurchaseRepositorySnapshot internal constructor(
    val schemaVersion: Int,
    val evidence: List<PersistedPurchaseEvidence>,
    val conflicts: List<PurchaseRecordConflict>,
    val ownership: List<VerifiedPurchaseOwnership>,
    val reconciliationState: PurchaseReconciliationState,
    val lastReconciledAtMillis: Long?
) {
    override fun toString(): String = "PurchaseRepositorySnapshot(schemaVersion=$schemaVersion, evidenceCount=${evidence.size}, conflictCount=${conflicts.size}, ownershipCount=${ownership.size}, reconciliationState=$reconciliationState)"
}

sealed interface PurchaseStorageRead {
    data object Missing : PurchaseStorageRead
    data class Present(val record: String) : PurchaseStorageRead {
        override fun toString(): String = "PurchaseStorageRead.Present(redacted)"
    }
}

/** A platform record store; implementations must report read/write failures and keep their key stable. */
interface PurchaseStorage {
    val coordinationKey: Any
    suspend fun read(): PurchaseStorageRead
    suspend fun write(record: String)
}

fun interface PurchaseVerifier {
    suspend fun verify(evidence: ObservedPurchaseEvidence): PurchaseVerificationResult
}

fun interface PurchaseClock { fun nowMillis(): Long }

open class PurchaseRepositoryException internal constructor(message: String) : IllegalStateException(message)

internal class PurchaseReconciliationTimeException :
    PurchaseRepositoryException("Purchase reconciliation time is unavailable or moved backward")

internal class PurchaseVerificationInconclusiveException :
    PurchaseRepositoryException("Purchase verification is inconclusive")

class PurchaseStorageCapacityException : IllegalStateException("Purchase record capacity exceeded")

data class PurchaseReconciliationOperation(
    val operationId: Long,
    val evidenceRevision: Long
) {
    override fun toString(): String = "PurchaseReconciliationOperation(id=$operationId, revision=$evidenceRevision)"
}

data class PurchaseAcknowledgementOperation(
    val purchaseToken: String,
    val operationId: Long,
    val evidenceRevision: Long
) {
    override fun toString(): String = "PurchaseAcknowledgementOperation(id=$operationId, revision=$evidenceRevision, token=redacted)"
}

@Serializable
private data class PersistedReconciliationOperation(
    val operationId: Long,
    val evidenceRevision: Long,
    val priorReconciliationState: PurchaseReconciliationState = PurchaseReconciliationState.REQUIRED,
    val enumeratedPurchases: List<ObservedPurchaseEvidence>?,
    val enumeratedAtMillis: Long?,
    val recoveryIngressRevision: Long = 0L,
    val observedAcknowledgements: Map<String, Boolean> = emptyMap()
)

private sealed interface RecordEvidenceDecision {
    data class Finished(val result: PurchaseEvidenceResult) : RecordEvidenceDecision
    data class VerifyReplacement(
        val evidenceRevision: Long,
        val current: PersistedPurchaseEvidence
    ) : RecordEvidenceDecision
}

/** Historical SDK fact, never an independent authorization or acknowledgement proof. */
@Serializable
internal data class ObservedAcknowledgementFact(
    val evidence: ObservedPurchaseEvidence,
    val acknowledged: Boolean
) {
    override fun toString(): String = "ObservedAcknowledgementFact(redacted)"
}

@Serializable
private data class PurchaseDiskRecord(
    val schemaVersion: Int,
    val evidence: List<PersistedPurchaseEvidence>,
    val conflicts: List<PurchaseRecordConflict>,
    val ownership: List<VerifiedPurchaseOwnership>,
    val reconciliationState: PurchaseReconciliationState,
    val lastReconciledAtMillis: Long?,
    val evidenceRevision: Long = 0L,
    val nextReconciliationOperationId: Long = 0L,
    val reconciliationOperation: PersistedReconciliationOperation? = null,
    val reconciliationContractVersion: Int = 0,
    val recoveryInbox: List<ObservedPurchaseEvidence> = emptyList(),
    val recoveryIngressRevision: Long = 0L,
    val recoveryReconciledRevision: Long = 0L,
    val enumerationTimeHighWaterMillis: Long? = null,
    val acknowledgementFacts: List<ObservedAcknowledgementFact> = emptyList(),
    val commercialAuthorization: StoredCommercialAuthorization? = null,
    val commercialRevocations: Map<String, Long> = emptyMap()
)

/** Shared transaction locks serialize read-modify-write across repository instances for one store. */
private class PurchaseTransactionContext {
    val lock = Mutex()
    // null means no failed ingress; an empty list still represents an unresolved callback.
    var pendingIngress: List<ObservedPurchaseEvidence>? = null
    var pendingAcknowledgementFacts: List<ObservedAcknowledgementFact> = emptyList()
    var uncertainCommercialWrite: StoredCommercialAuthorization? = null
    var commercialClockHighWater: Long = 0L
    val uncertainRevocations = mutableMapOf<String, Long>()
}

private object PurchaseTransactionLocks {
    private val registryLock = Mutex()
    private val locks = mutableMapOf<Any, PurchaseTransactionContext>()

    suspend fun forKey(key: Any): PurchaseTransactionContext = registryLock.withLock {
        locks.getOrPut(key) { PurchaseTransactionContext() }
    }
}

/**
 * Durable evidence repository. Verification runs outside the transaction lock, and its result is
 * committed only if the exact evidence is still current. Missing storage remains unreconciled.
 */
class DurablePurchaseRepository(
    private val storage: PurchaseStorage,
    private val verifier: PurchaseVerifier,
    private val clock: PurchaseClock
) {
    private val json = Json { encodeDefaults = true }

    /** Persist raw callback evidence before any lossy presentation-buffer merge. */
    internal suspend fun enqueueRecoveryEvidence(
        observations: List<ObservedPurchaseEvidence>,
        acknowledgementFacts: List<ObservedAcknowledgementFact> = emptyList()
    ) =
        withContext(NonCancellable) {
            val copies = observations.map { observation ->
                validate(observation)
                if (observation.productIds != listOf(LIFETIME_PREMIUM_PRODUCT_ID))
                    throw PurchaseRepositoryException("Unexpected recovery product")
                observation.copy(productIds = observation.productIds.toList())
            }
            val facts = acknowledgementFacts.map { fact ->
                if (fact.evidence !in copies) throw PurchaseRepositoryException("Unmatched acknowledgement observation")
                fact.copy(evidence = fact.evidence.copy(productIds = fact.evidence.productIds.toList()))
            }
            val context = PurchaseTransactionLocks.forKey(storage.coordinationKey)
            context.lock.withLock {
                // Register before attempting any storage access; failure retains the exact batch
                // in process memory and blocks authorization across all instances of this store.
                context.pendingIngress = (context.pendingIngress.orEmpty() + copies).distinct()
                context.pendingAcknowledgementFacts = (context.pendingAcknowledgementFacts + facts).distinct()
                flushPendingIngress(context)
            }
        }

    internal suspend fun retryPendingRecoveryIngress() {
        val context = PurchaseTransactionLocks.forKey(storage.coordinationKey)
        context.lock.withLock { flushPendingIngress(context) }
    }

    private suspend fun flushPendingIngress(context: PurchaseTransactionContext) {
        val pending = context.pendingIngress ?: return
        val state = readState()
        if (state.recoveryIngressRevision == Long.MAX_VALUE)
            throw PurchaseRepositoryException("Recovery ingress revisions are exhausted")
        writeState(state.copy(
            recoveryInbox = (state.recoveryInbox + pending).distinct(),
            acknowledgementFacts = (state.acknowledgementFacts + context.pendingAcknowledgementFacts).distinct(),
            recoveryIngressRevision = state.recoveryIngressRevision + 1L,
            evidence = state.evidence.map { it.copy(acknowledgementOperationId = null) }
        ))
        context.pendingIngress = null
        context.pendingAcknowledgementFacts = emptyList()
    }

    /** Point-in-time workflow completion, not an entitlement or an authorization lease. */
    internal suspend fun isRecoveryComplete(operation: PurchaseReconciliationOperation): Boolean = transaction {
        readState().isRecoveryCompleteFor(operation) && !hasFailedRecoveryIngress()
    }

    private fun PurchaseDiskRecord.isRecoveryCompleteFor(operation: PurchaseReconciliationOperation): Boolean =
        reconciliationState == PurchaseReconciliationState.COMPLETE &&
            nextReconciliationOperationId == operation.operationId &&
            operation.evidenceRevision < Long.MAX_VALUE &&
            evidenceRevision == operation.evidenceRevision + 1L &&
            !hasUnreconciledRecoveryIngress()

    /** Replace only the exact staged operation, preserving every observation before removal. */
    internal suspend fun preserveAndAbandonEnumeration(operation: PurchaseReconciliationOperation) = transaction {
        val state = readState()
        val attempt = requireCurrentOperation(state, operation)
        if (attempt.enumeratedPurchases == null)
            throw PurchaseRepositoryException("Successful purchase enumeration is required")
        writeState(state.retainStagedEvidence().copy(
            reconciliationOperation = null,
            reconciliationState = PurchaseReconciliationState.REQUIRED
        ))
    }

    internal suspend fun nextRecoveryEvidence(): ObservedPurchaseEvidence? = transaction {
        readState().recoveryInbox.firstOrNull()
    }

    internal suspend fun observedAcknowledgementFacts(): List<ObservedAcknowledgementFact> = transaction {
        readState().acknowledgementFacts.toList()
    }

    internal suspend fun drainRecoveryEvidence(observation: ObservedPurchaseEvidence): PurchaseEvidenceResult =
        recordEvidenceInternal(observation, true)

    private fun PurchaseDiskRecord.retireExactHead(observation: ObservedPurchaseEvidence): PurchaseDiskRecord {
        if (recoveryInbox.firstOrNull() != observation)
            throw PurchaseRepositoryException("Recovery evidence is stale")
        return copy(recoveryInbox = recoveryInbox.drop(1))
    }

    /** Removal is only after recordEvidence has returned successfully. Replay is idempotent. */
    internal suspend fun retireRecoveryEvidence(observation: ObservedPurchaseEvidence) = transaction {
        val state = readState()
        if (state.recoveryInbox.firstOrNull() != observation)
            throw PurchaseRepositoryException("Recovery evidence is stale")
        writeState(state.copy(recoveryInbox = state.recoveryInbox.drop(1)))
    }

    internal data class CommercialFetchBasis(val evidenceRevision: Long, val ingressRevision: Long,
        val reconciliationId: Long)

    internal suspend fun commercialFetchBasis(): CommercialFetchBasis = transaction {
        val state = readState()
        CommercialFetchBasis(state.evidenceRevision, state.recoveryIngressRevision, state.nextReconciliationOperationId)
    }

    internal suspend fun commercialAuthorization(): StoredCommercialAuthorization? = transaction {
        readState().commercialAuthorization
    }

    internal suspend fun commitCommercialAuthorization(
        expected: StoredCommercialAuthorization?, proof: CommercialPurchaseProof,
        decision: CommercialPurchaseDecision, now: Long, basis: CommercialFetchBasis
    ): StoredCommercialAuthorization? = transaction {
        val state = readState()
        val context = PurchaseTransactionLocks.forKey(storage.coordinationKey)
        val previous = state.commercialAuthorization
        val uncertain = context.uncertainCommercialWrite
        if (previous != expected || !decision.isUsableAt(now) ||
            proof.payload.isBlank() || proof.signature.isBlank() || now < context.commercialClockHighWater ||
            (previous != null && (now < previous.observedClockMillis ||
                decision.verifiedAtMillis < previous.verifiedAtMillis ||
                (decision.verifiedAtMillis == previous.verifiedAtMillis && proof != previous.proof))) ||
            (uncertain != null && (now < uncertain.observedClockMillis ||
                decision.verifiedAtMillis < uncertain.verifiedAtMillis ||
                (decision.verifiedAtMillis == uncertain.verifiedAtMillis && proof != uncertain.proof)))
        ) return@transaction null
        if (decision.entitlement == com.example.learndsandalgorithm.core.advertising.CommercialEntitlement.VERIFIED_NON_PREMIUM &&
            (basis != CommercialFetchBasis(state.evidenceRevision, state.recoveryIngressRevision, state.nextReconciliationOperationId) ||
                hasFailedRecoveryIngress() || state.hasUnreconciledRecoveryIngress() ||
                state.reconciliationOperation != null)) return@transaction null
        // A retried exact negative proof must retain its original basis, including an uncertain write.
        val retained = listOfNotNull(previous, uncertain).firstOrNull { it.proof == proof }
        val next = retained?.copy(observedClockMillis = now) ?: StoredCommercialAuthorization(
            proof, decision.verifiedAtMillis, now, state.evidenceRevision, state.recoveryIngressRevision)
        context.commercialClockHighWater = now
        if (next != previous || uncertain != null) {
            context.uncertainCommercialWrite = next
            writeState(state.copy(commercialAuthorization = next))
            context.uncertainCommercialWrite = null
        }
        next
    }

    /** Authenticate outside the lock; check the exact proof and persist observed time even on expiry. */
    internal suspend fun evaluateCommercialAuthorization(
        expected: StoredCommercialAuthorization, decision: CommercialPurchaseDecision, now: Long
    ): Boolean = transaction {
        val state = readState()
        val context = PurchaseTransactionLocks.forKey(storage.coordinationKey)
        if (state.commercialAuthorization != expected || context.uncertainCommercialWrite != null ||
            decision.verifiedAtMillis != expected.verifiedAtMillis || now < expected.observedClockMillis ||
            now < context.commercialClockHighWater) return@transaction false
        context.commercialClockHighWater = now
        if (now != expected.observedClockMillis) {
            val advanced = expected.copy(observedClockMillis = now)
            context.uncertainCommercialWrite = advanced
            writeState(state.copy(commercialAuthorization = advanced))
            context.uncertainCommercialWrite = null
        }
        if (!decision.isUsableAt(now) || hasFailedRecoveryIngress() || state.hasUnreconciledRecoveryIngress() ||
            state.conflicts.isNotEmpty() || context.uncertainRevocations.isNotEmpty()) return@transaction false
        val token = decision.purchaseToken
        if (decision.entitlement == com.example.learndsandalgorithm.core.advertising.CommercialEntitlement.VERIFIED_PREMIUM) {
            if (token in state.commercialRevocations ||
                state.ownership.any { it.purchaseToken == token &&
                    (it.state == VerifiedOwnershipState.REVOKED ||
                        (it.state == VerifiedOwnershipState.NOT_OBSERVED &&
                            (it.lastReconciledAtMillis ?: Long.MIN_VALUE) >= decision.verifiedAtMillis)) } ||
                state.evidence.any { it.purchaseToken == token && (it.state == PurchaseEvidenceState.PENDING ||
                    it.verificationState == PurchaseVerificationState.INVALID || it.unverifiedObservations.isNotEmpty()) })
                return@transaction false
        } else {
            if (state.evidenceRevision != expected.negativeEvidenceRevision ||
                state.recoveryIngressRevision != expected.negativeIngressRevision ||
                state.reconciliationOperation != null ||
                // Keep pending evidence, but accept absence established by the latest complete enumeration.
                state.evidence.any { evidence ->
                    evidence.state == PurchaseEvidenceState.PENDING &&
                        (state.reconciliationState != PurchaseReconciliationState.COMPLETE ||
                            state.ownership.none { owner ->
                                owner.purchaseToken == evidence.purchaseToken &&
                                    owner.productIds == evidence.productIds &&
                                    owner.state == VerifiedOwnershipState.NOT_OBSERVED &&
                                    owner.lastReconciledAtMillis == state.lastReconciledAtMillis &&
                                    owner.lastReconciledAtMillis != null
                            })
                }) return@transaction false
        }
        true
    }

    suspend fun snapshot(): PurchaseRepositorySnapshot {
        val state = transaction { readState() }
        val authenticatedOwnership = mutableListOf<VerifiedPurchaseOwnership>()
        val authenticatedTokens = mutableSetOf<String>()
        for (ownership in state.ownership) {
            if (ownership.state != VerifiedOwnershipState.ACTIVE) {
                authenticatedOwnership.add(ownership)
                continue
            }
            val evidence = state.evidence.firstOrNull { item ->
                item.purchaseToken == ownership.purchaseToken && item.productIds == ownership.productIds &&
                    item.verificationState == PurchaseVerificationState.VALID &&
                    item.verificationTimeMillis == ownership.lastVerifiedAtMillis
            }
            if (evidence == null) {
                authenticatedOwnership.add(ownership.copy(state = VerifiedOwnershipState.UNCERTAIN))
                continue
            }
            val valid = try {
                verifier.verify(evidence.toObservation()) == PurchaseVerificationResult.VALID
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            authenticatedOwnership.add(
                if (valid) ownership else ownership.copy(state = VerifiedOwnershipState.UNCERTAIN)
            )
            if (valid) authenticatedTokens.add(ownership.purchaseToken)
        }
        val (latest, failedIngress) = transaction { readState() to hasFailedRecoveryIngress() }
        if (latest != state) {
            return latest.snapshot(failedIngress).copy(ownership = latest.ownership.map {
                if (it.state != VerifiedOwnershipState.ACTIVE) it else {
                    val oldOwner = state.ownership.firstOrNull { old -> old.purchaseToken == it.purchaseToken }
                    val oldEvidence = state.evidence.firstOrNull { old -> old.purchaseToken == it.purchaseToken }
                    val newEvidence = latest.evidence.firstOrNull { current -> current.purchaseToken == it.purchaseToken }
                    if (it == oldOwner && oldEvidence != null && newEvidence != null &&
                        sameVerifiedObservation(oldEvidence, newEvidence) && it.purchaseToken in authenticatedTokens
                    ) it else it.copy(state = VerifiedOwnershipState.UNCERTAIN)
                }
            })
        }
        return state.snapshot(failedIngress).copy(ownership = authenticatedOwnership.toList())
    }

    suspend fun recordEvidence(observation: ObservedPurchaseEvidence): PurchaseEvidenceResult =
        recordEvidenceInternal(observation, false)

    private suspend fun recordEvidenceInternal(
        observation: ObservedPurchaseEvidence,
        retireHead: Boolean
    ): PurchaseEvidenceResult {
        validate(observation)
        val observed = observation.copy(productIds = observation.productIds.toList())
        suspend fun persist(state: PurchaseDiskRecord) {
            writeState(if (retireHead) state.retireExactHead(observed) else state)
        }
        val decision = transaction {
            val state = readState()
            if (retireHead && state.recoveryInbox.firstOrNull() != observed)
                throw PurchaseRepositoryException("Recovery evidence is stale")
            val existing = state.evidence.firstOrNull { it.purchaseToken == observed.purchaseToken }
            if (existing == null) {
                val entry = PersistedPurchaseEvidence(
                    purchaseToken = observed.purchaseToken,
                    productIds = observed.productIds,
                    purchaseTimeMillis = observed.purchaseTimeMillis,
                    state = observed.state,
                    originalSignedPayload = observed.originalSignedPayload,
                    signature = observed.signature,
                    acknowledgementState = if (observed.state == PurchaseEvidenceState.PURCHASED)
                        PurchaseAcknowledgementState.REQUIRED else PurchaseAcknowledgementState.UNKNOWN,
                    verificationState = PurchaseVerificationState.UNVERIFIED,
                    verificationTimeMillis = null,
                    reconciliationRequired = true,
                    acknowledgementRecoveryRequired = observed.state == PurchaseEvidenceState.PURCHASED
                )
                persist(state.afterEvidenceChange(evidence = state.evidence + entry))
                RecordEvidenceDecision.Finished(PurchaseEvidenceResult.ADDED)
            } else if (existing.productIds != observed.productIds ||
                existing.purchaseTimeMillis != observed.purchaseTimeMillis
            ) {
                persist(state.withConflict(observed, existing.toObservation()))
                RecordEvidenceDecision.Finished(PurchaseEvidenceResult.CONFLICT)
            } else if (existing.state == PurchaseEvidenceState.PURCHASED &&
                observed.state == PurchaseEvidenceState.PENDING
            ) {
                val stale = SignedPurchasePayload(observed.originalSignedPayload, observed.signature)
                if (stale !in existing.staleSignedPayloads) {
                    persist(state.copy(evidence = state.evidence.map {
                        if (it.purchaseToken == observed.purchaseToken)
                            it.copy(staleSignedPayloads = it.staleSignedPayloads + stale) else it
                    }))
                } else if (retireHead) persist(state)
                RecordEvidenceDecision.Finished(PurchaseEvidenceResult.DUPLICATE)
            } else if (existing.toObservation() == observed) {
                // Repeated evidence must not reset acknowledgement or verification state.
                if (retireHead) persist(state)
                RecordEvidenceDecision.Finished(PurchaseEvidenceResult.DUPLICATE)
            } else {
                RecordEvidenceDecision.VerifyReplacement(state.evidenceRevision, existing)
            }
        }
        if (decision is RecordEvidenceDecision.Finished) return decision.result

        decision as RecordEvidenceDecision.VerifyReplacement
        val verification = try {
            verifier.verify(observed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            PurchaseVerificationResult.INCONCLUSIVE
        }

        return transaction {
            val state = readState()
            if (retireHead && state.recoveryInbox.firstOrNull() != observed)
                throw PurchaseRepositoryException("Recovery evidence is stale")
            val current = state.evidence.firstOrNull { it.purchaseToken == observed.purchaseToken }
                ?: if (retireHead) throw PurchaseRepositoryException("Recovery evidence changed")
                else return@transaction PurchaseEvidenceResult.CONFLICT
            if (state.evidenceRevision != decision.evidenceRevision ||
                current.toObservation() != decision.current.toObservation()
            ) {
                persist(state.withConflict(observed, decision.current.toObservation()))
                return@transaction PurchaseEvidenceResult.CONFLICT
            }
            if (verification == PurchaseVerificationResult.INCONCLUSIVE &&
                observed.state == PurchaseEvidenceState.PURCHASED
            ) {
                return@transaction persistUnverifiedObservation(state, current, observed, retireHead)
            }
            if (verification != PurchaseVerificationResult.VALID || observed.state != PurchaseEvidenceState.PURCHASED) {
                val withoutCandidate = state.copy(evidence = state.evidence.map {
                    if (it.purchaseToken == observed.purchaseToken) it.copy(
                        unverifiedObservations = it.unverifiedObservations.filterNot { candidate -> candidate == observed }
                    ) else it
                })
                persist(withoutCandidate.withConflict(observed, current.toObservation()))
                return@transaction PurchaseEvidenceResult.CONFLICT
            }

            val now = safeNow()
            if (now == null || now < observed.purchaseTimeMillis ||
                state.lastReconciledAtMillis?.let { now < it } == true ||
                state.evidence.any { it.verificationTimeMillis?.let { verifiedAt -> now < verifiedAt } == true } ||
                state.ownership.any { owner ->
                    owner.lastVerifiedAtMillis?.let { now < it } == true ||
                        owner.lastReconciledAtMillis?.let { now < it } == true
                }
            ) {
                return@transaction persistUnverifiedObservation(state, current, observed, retireHead)
            }
            val history = if (current.originalSignedPayload == observed.originalSignedPayload &&
                current.signature == observed.signature
            ) current.priorSignedPayloads else current.priorSignedPayloads + SignedPurchasePayload(
                current.originalSignedPayload,
                current.signature
            )
            val ackState = when {
                current.acknowledgementState == PurchaseAcknowledgementState.ACKNOWLEDGED ->
                    PurchaseAcknowledgementState.ACKNOWLEDGED
                current.acknowledgementState == PurchaseAcknowledgementState.RETRY_REQUIRED ->
                    PurchaseAcknowledgementState.RETRY_REQUIRED
                else -> PurchaseAcknowledgementState.REQUIRED
            }
            val updated = current.copy(
                state = PurchaseEvidenceState.PURCHASED,
                originalSignedPayload = observed.originalSignedPayload,
                signature = observed.signature,
                acknowledgementState = ackState,
                verificationState = PurchaseVerificationState.VALID,
                verificationTimeMillis = now,
                reconciliationRequired = true,
                acknowledgementRecoveryRequired = ackState == PurchaseAcknowledgementState.REQUIRED ||
                    ackState == PurchaseAcknowledgementState.RETRY_REQUIRED,
                priorSignedPayloads = history,
                unverifiedObservations = current.unverifiedObservations.filterNot { it == observed }
            )
            val owners = state.ownership.map {
                if (it.purchaseToken == observed.purchaseToken && it.state != VerifiedOwnershipState.REVOKED)
                    it.copy(state = VerifiedOwnershipState.UNCERTAIN)
                else it
            }.let { existingOwners ->
                if (existingOwners.none { it.purchaseToken == observed.purchaseToken }) existingOwners +
                    VerifiedPurchaseOwnership(
                        observed.purchaseToken,
                        observed.productIds.toList(),
                        now,
                        null,
                        VerifiedOwnershipState.UNCERTAIN
                    ) else existingOwners
            }
            persist(state.afterEvidenceChange(
                evidence = state.evidence.map { if (it.purchaseToken == observed.purchaseToken) updated else it },
                ownership = owners
            ))
            PurchaseEvidenceResult.UPDATED
        }
    }

    private suspend fun persistUnverifiedObservation(
        state: PurchaseDiskRecord,
        current: PersistedPurchaseEvidence,
        observation: ObservedPurchaseEvidence,
        retireHead: Boolean = false
    ): PurchaseEvidenceResult {
        if (observation in current.unverifiedObservations && current.reconciliationRequired) {
            if (retireHead) writeState(state.retireExactHead(observation))
            return PurchaseEvidenceResult.CONFLICT
        }
        val updated = current.copy(
            verificationState = if (current.verificationState == PurchaseVerificationState.VALID)
                PurchaseVerificationState.VALID else PurchaseVerificationState.INCONCLUSIVE,
            reconciliationRequired = true,
            unverifiedObservations = (current.unverifiedObservations + observation).distinct()
        )
        val owners = state.ownership.map { owner ->
            if (owner.purchaseToken == observation.purchaseToken &&
                owner.state != VerifiedOwnershipState.REVOKED &&
                owner.state != VerifiedOwnershipState.NOT_OBSERVED
            ) owner.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
            else owner
        }
        val updatedState = state.afterEvidenceChange(
            evidence = state.evidence.map {
                if (it.purchaseToken == observation.purchaseToken) updated else it
            },
            ownership = owners
        )
        writeState(if (retireHead) updatedState.retireExactHead(observation) else updatedState)
        return PurchaseEvidenceResult.CONFLICT
    }

    /** A verified result is recorded only after verification and exact-evidence revalidation. */
    suspend fun verifyPurchase(purchaseToken: String): PurchaseVerificationResult {
        val before = transaction {
            val state = readState()
            state.evidence.firstOrNull { it.purchaseToken == purchaseToken }?.let { evidence ->
                Triple(state.evidenceRevision, evidence.toObservation(), evidence.unverifiedObservations.firstOrNull())
            }
        } ?: return PurchaseVerificationResult.INCONCLUSIVE
        val observation = before.third ?: before.second
        if (observation.state != PurchaseEvidenceState.PURCHASED) return PurchaseVerificationResult.INVALID
        val result = try { verifier.verify(observation) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { PurchaseVerificationResult.INCONCLUSIVE }
        return transaction {
            val state = readState()
            val current = state.evidence.firstOrNull { it.purchaseToken == purchaseToken }
                ?: return@transaction PurchaseVerificationResult.INCONCLUSIVE
            val isRetryingUnverifiedObservation = before.third != null
            if ((isRetryingUnverifiedObservation && observation !in current.unverifiedObservations) ||
                current.toObservation() != before.second ||
                state.evidenceRevision != before.first ||
                state.conflicts.any { it.purchaseToken == purchaseToken }
            )
                return@transaction PurchaseVerificationResult.INCONCLUSIVE
            if (state.ownership.any {
                    it.purchaseToken == purchaseToken && it.state == VerifiedOwnershipState.REVOKED
                }
            ) return@transaction result
            val now = safeNow() ?: return@transaction PurchaseVerificationResult.INCONCLUSIVE
            if (now < observation.purchaseTimeMillis ||
                state.lastReconciledAtMillis?.let { now < it } == true ||
                state.evidence.any { it.verificationTimeMillis?.let { verifiedAt -> now < verifiedAt } == true } ||
                state.ownership.any { owner ->
                    owner.lastVerifiedAtMillis?.let { now < it } == true ||
                        owner.lastReconciledAtMillis?.let { now < it } == true
                }
            ) return@transaction PurchaseVerificationResult.INCONCLUSIVE
            when (result) {
                PurchaseVerificationResult.VALID -> {
                    val owner = state.ownership.firstOrNull { it.purchaseToken == purchaseToken }
                    if (!isRetryingUnverifiedObservation &&
                        current.verificationState == PurchaseVerificationState.VALID &&
                        owner?.state == VerifiedOwnershipState.ACTIVE &&
                        owner.lastVerifiedAtMillis == current.verificationTimeMillis
                    ) return@transaction PurchaseVerificationResult.VALID

                    val history = if (isRetryingUnverifiedObservation &&
                        (current.originalSignedPayload != observation.originalSignedPayload ||
                            current.signature != observation.signature)
                    ) current.priorSignedPayloads + SignedPurchasePayload(
                        current.originalSignedPayload,
                        current.signature
                    ) else current.priorSignedPayloads
                    val updated = current.copy(
                        state = PurchaseEvidenceState.PURCHASED,
                        originalSignedPayload = observation.originalSignedPayload,
                        signature = observation.signature,
                        acknowledgementState = when (current.acknowledgementState) {
                            PurchaseAcknowledgementState.ACKNOWLEDGED -> PurchaseAcknowledgementState.ACKNOWLEDGED
                            PurchaseAcknowledgementState.RETRY_REQUIRED -> PurchaseAcknowledgementState.RETRY_REQUIRED
                            else -> PurchaseAcknowledgementState.REQUIRED
                        },
                        verificationState = PurchaseVerificationState.VALID,
                        verificationTimeMillis = now,
                        reconciliationRequired = true,
                        acknowledgementRecoveryRequired = current.acknowledgementState !=
                            PurchaseAcknowledgementState.ACKNOWLEDGED,
                        priorSignedPayloads = history,
                        unverifiedObservations = if (isRetryingUnverifiedObservation)
                            current.unverifiedObservations.filterNot { it == observation }
                        else current.unverifiedObservations
                    )
                    val owners = state.ownership.map { existing ->
                        if (existing.purchaseToken == purchaseToken &&
                            existing.state != VerifiedOwnershipState.REVOKED &&
                            existing.state != VerifiedOwnershipState.NOT_OBSERVED
                        ) existing.copy(
                            lastVerifiedAtMillis = now,
                            lastReconciledAtMillis = null,
                            state = VerifiedOwnershipState.UNCERTAIN
                        ) else existing
                    }.let { existingOwners ->
                        if (existingOwners.none { it.purchaseToken == purchaseToken }) existingOwners +
                            VerifiedPurchaseOwnership(
                                purchaseToken,
                                observation.productIds.toList(),
                                now,
                                null,
                                VerifiedOwnershipState.UNCERTAIN
                            ) else existingOwners
                    }
                    writeState(state.afterEvidenceChange(
                        evidence = state.evidence.map { if (it.purchaseToken == purchaseToken) updated else it },
                        ownership = owners
                    ))
                }
                PurchaseVerificationResult.INVALID -> {
                    if (isRetryingUnverifiedObservation) {
                        val withoutCandidate = state.copy(evidence = state.evidence.map {
                            if (it.purchaseToken == purchaseToken) it.copy(
                                unverifiedObservations = it.unverifiedObservations.filterNot { candidate ->
                                    candidate == observation
                                }
                            ) else it
                        })
                        writeState(withoutCandidate.withConflict(observation, current.toObservation()))
                    } else {
                        val owners = state.ownership.map {
                            if (it.purchaseToken == purchaseToken && it.state != VerifiedOwnershipState.REVOKED)
                                it.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null) else it
                        }
                        writeState(state.afterEvidenceChange(
                            evidence = state.evidence.map {
                                if (it.purchaseToken == purchaseToken) it.copy(
                                    verificationState = PurchaseVerificationState.INVALID,
                                    verificationTimeMillis = now,
                                    reconciliationRequired = true
                                ) else it
                            },
                            ownership = owners
                        ))
                    }
                }
                PurchaseVerificationResult.INCONCLUSIVE -> {
                    if (!isRetryingUnverifiedObservation &&
                        current.verificationState != PurchaseVerificationState.VALID
                    ) {
                        val owners = state.ownership.map {
                            if (it.purchaseToken == purchaseToken && it.state != VerifiedOwnershipState.REVOKED)
                                it.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
                            else it
                        }
                        writeState(state.afterEvidenceChange(
                            evidence = state.evidence.map {
                                if (it.purchaseToken == purchaseToken) it.copy(
                                    verificationState = PurchaseVerificationState.INCONCLUSIVE,
                                    reconciliationRequired = true
                                ) else it
                            },
                            ownership = owners
                        ))
                    }
                }
            }
            result
        }
    }

    /** Authorizes one SDK acknowledgement attempt for a verified, reconciled purchase. */
    suspend fun beginAcknowledgement(purchaseToken: String): PurchaseAcknowledgementOperation? =
        beginAcknowledgementInternal(purchaseToken, null, null)

    /** The recovery caller must possess the exact completed enumeration and signed observation. */
    internal suspend fun beginRecoveryAcknowledgement(
        operation: PurchaseReconciliationOperation,
        observation: ObservedPurchaseEvidence
    ): PurchaseAcknowledgementOperation? = beginAcknowledgementInternal(observation.purchaseToken, operation, observation)

    private suspend fun beginAcknowledgementInternal(
        purchaseToken: String,
        reconciliation: PurchaseReconciliationOperation?,
        observation: ObservedPurchaseEvidence?
    ): PurchaseAcknowledgementOperation? = transaction {
        val state = readState()
        if (reconciliation != null && !state.isRecoveryCompleteFor(reconciliation))
            throw PurchaseRepositoryException("Acknowledgement enumeration is stale")
        val evidence = state.evidence.firstOrNull { it.purchaseToken == purchaseToken }
            ?: throw PurchaseRepositoryException("Purchase record is unavailable")
        val owner = state.ownership.firstOrNull { it.purchaseToken == purchaseToken }
        if (observation != null && evidence.toObservation() != observation)
            throw PurchaseRepositoryException("Acknowledgement observation is stale")
        if (evidence.state != PurchaseEvidenceState.PURCHASED ||
            evidence.verificationState != PurchaseVerificationState.VALID || evidence.reconciliationRequired ||
            state.reconciliationState != PurchaseReconciliationState.COMPLETE || state.hasUnreconciledRecoveryIngress() ||
            hasFailedRecoveryIngress() ||
            owner?.state != VerifiedOwnershipState.ACTIVE ||
            state.conflicts.any { it.purchaseToken == purchaseToken }
        ) throw PurchaseRepositoryException("Purchase record is not eligible for acknowledgement")
        if (evidence.acknowledgementState == PurchaseAcknowledgementState.ACKNOWLEDGED)
            return@transaction null
        if (evidence.acknowledgementState !in setOf(
                PurchaseAcknowledgementState.REQUIRED,
                PurchaseAcknowledgementState.RETRY_REQUIRED
            )
        ) throw PurchaseRepositoryException("Purchase record is not eligible for acknowledgement")
        if (evidence.nextAcknowledgementOperationId == Long.MAX_VALUE)
            throw PurchaseRepositoryException("Acknowledgement operation IDs are exhausted")
        val id = evidence.nextAcknowledgementOperationId + 1L
        writeState(state.copy(evidence = state.evidence.map {
            if (it.purchaseToken == purchaseToken) it.copy(
                nextAcknowledgementOperationId = id,
                acknowledgementOperationId = id
            ) else it
        }))
        PurchaseAcknowledgementOperation(purchaseToken, id, state.evidenceRevision)
    }

    /** Last local check before dispatch; Android transport must also guard its dispatch boundary. */
    internal suspend fun isAcknowledgementDispatchCurrent(
        reconciliation: PurchaseReconciliationOperation,
        operation: PurchaseAcknowledgementOperation,
        observation: ObservedPurchaseEvidence
    ): Boolean = transaction {
        val state = readState()
        val evidence = state.evidence.firstOrNull { it.purchaseToken == operation.purchaseToken }
        val now = safeNow()
        state.isRecoveryCompleteFor(reconciliation) && !hasFailedRecoveryIngress() &&
            state.evidenceRevision == operation.evidenceRevision &&
            evidence != null && evidence.acknowledgementOperationId == operation.operationId &&
            evidence.toObservation() == observation && evidence.verificationState == PurchaseVerificationState.VALID &&
            evidence.state == PurchaseEvidenceState.PURCHASED && !evidence.reconciliationRequired &&
            state.ownership.any { it.purchaseToken == operation.purchaseToken && it.state == VerifiedOwnershipState.ACTIVE } &&
            now != null && state.lastReconciledAtMillis?.let { now >= it } == true &&
            evidence.verificationTimeMillis?.let { now >= it } == true
    }

    /** Applies an SDK callback only to the exact durable acknowledgement attempt. */
    suspend fun completeAcknowledgement(
        operation: PurchaseAcknowledgementOperation,
        outcome: PurchaseAcknowledgementOutcome
    ) = transaction {
        val state = readState()
        val evidence = state.evidence.firstOrNull { it.purchaseToken == operation.purchaseToken }
            ?: throw PurchaseRepositoryException("Purchase record is unavailable")
        val owner = state.ownership.firstOrNull { it.purchaseToken == operation.purchaseToken }
        if (state.evidenceRevision != operation.evidenceRevision ||
            evidence.acknowledgementOperationId != operation.operationId ||
            evidence.state != PurchaseEvidenceState.PURCHASED ||
            evidence.verificationState != PurchaseVerificationState.VALID || evidence.reconciliationRequired ||
            state.reconciliationState != PurchaseReconciliationState.COMPLETE || state.hasUnreconciledRecoveryIngress() ||
            hasFailedRecoveryIngress() ||
            owner?.state != VerifiedOwnershipState.ACTIVE ||
            state.conflicts.any { it.purchaseToken == operation.purchaseToken }
        ) throw PurchaseRepositoryException("Acknowledgement operation is stale")
        val updatedState = when (outcome) {
            PurchaseAcknowledgementOutcome.ACKNOWLEDGED -> PurchaseAcknowledgementState.ACKNOWLEDGED
            PurchaseAcknowledgementOutcome.RETRY_REQUIRED ->
                if (evidence.acknowledgementState == PurchaseAcknowledgementState.ACKNOWLEDGED)
                    PurchaseAcknowledgementState.ACKNOWLEDGED
                else PurchaseAcknowledgementState.RETRY_REQUIRED
        }
        writeState(state.copy(evidence = state.evidence.map {
            if (it.purchaseToken == operation.purchaseToken) it.copy(
                acknowledgementState = updatedState,
                acknowledgementRecoveryRequired = updatedState != PurchaseAcknowledgementState.ACKNOWLEDGED,
                acknowledgementOperationId = null
            ) else it
        }))
    }

    /** Starts a new exact reconciliation operation and invalidates any older in-flight result. */
    suspend fun beginOwnedPurchaseReconciliation(): PurchaseReconciliationOperation = transaction {
        val state = readState()
        if (state.reconciliationOperation?.enumeratedPurchases != null)
            throw PurchaseRepositoryException("A persisted purchase enumeration must be completed first")
        if (state.nextReconciliationOperationId == Long.MAX_VALUE)
            throw PurchaseRepositoryException("Purchase reconciliation operation IDs are exhausted")
        val id = state.nextReconciliationOperationId + 1L
        val attempt = PersistedReconciliationOperation(
            operationId = id,
            evidenceRevision = state.evidenceRevision,
            priorReconciliationState = state.reconciliationOperation?.priorReconciliationState
                ?: state.reconciliationState,
            enumeratedPurchases = null,
            enumeratedAtMillis = null,
            recoveryIngressRevision = state.recoveryIngressRevision
        )
        writeState(state.copy(
            nextReconciliationOperationId = id,
            evidence = state.evidence.map { it.copy(acknowledgementOperationId = null) },
            reconciliationOperation = attempt,
            reconciliationState = PurchaseReconciliationState.IN_PROGRESS,
            reconciliationContractVersion = 1
        ))
        PurchaseReconciliationOperation(id, state.evidenceRevision)
    }

    /** Returns a persisted operation so D.2 can resume an interrupted enumeration result after restart. */
    suspend fun currentOwnedPurchaseReconciliationOperation(): PurchaseReconciliationOperation? = transaction {
        readState().reconciliationOperation?.let {
            PurchaseReconciliationOperation(it.operationId, it.evidenceRevision)
        }
    }

    /**
     * Records only a successful SDK enumeration. Verification is a separate operation and is done
     * later outside repository locks. The caller must pass the exact observations from that query.
     */
    suspend fun recordSuccessfulOwnedPurchaseEnumeration(
        operation: PurchaseReconciliationOperation,
        purchases: List<ObservedPurchaseEvidence>,
        observedAcknowledgements: Map<String, Boolean> = emptyMap()
    ) = transaction {
        val state = readState()
        val attempt = requireCurrentOperation(state, operation)
        if (attempt.enumeratedPurchases != null) {
            val same = attempt.enumeratedPurchases == purchases &&
                attempt.observedAcknowledgements == observedAcknowledgements
            if (same) return@transaction
            throw PurchaseRepositoryException("Purchase reconciliation enumeration is already recorded")
        }
        val observed = purchases.map { purchase ->
            validate(purchase)
            purchase.copy(productIds = purchase.productIds.toList())
        }
        if (observed.map { it.purchaseToken }.toSet().size != observed.size)
            throw PurchaseRepositoryException("Purchase reconciliation enumeration is invalid")
        if (observedAcknowledgements.keys.any { token -> observed.none { it.purchaseToken == token } })
            throw PurchaseRepositoryException("Acknowledgement observation is not part of enumeration")
        val enumeratedAt = safeNow() ?: throw PurchaseReconciliationTimeException()
        if (state.enumerationTimeHighWaterMillis?.let { enumeratedAt < it } == true ||
            observed.any { it.purchaseTimeMillis > enumeratedAt } ||
            state.evidence.any {
                it.purchaseTimeMillis > enumeratedAt ||
                    it.verificationTimeMillis?.let { verifiedAt -> verifiedAt > enumeratedAt } == true
            } ||
            state.conflicts.any { conflict -> conflict.observations.any { it.purchaseTimeMillis > enumeratedAt } } ||
            state.lastReconciledAtMillis?.let { enumeratedAt < it } == true ||
            state.ownership.any { owner ->
                owner.lastVerifiedAtMillis?.let { enumeratedAt < it } == true ||
                    owner.lastReconciledAtMillis?.let { enumeratedAt < it } == true
            }
        )
            throw PurchaseReconciliationTimeException()
        val updated = attempt.copy(enumeratedPurchases = observed, enumeratedAtMillis = enumeratedAt,
            observedAcknowledgements = observedAcknowledgements.toMap())
        writeState(state.copy(
            reconciliationOperation = updated,
            enumerationTimeHighWaterMillis = enumeratedAt,
            reconciliationState = PurchaseReconciliationState.ENUMERATED
        ))
    }

    /**
     * Verifies every exact enumerated purchase without holding the repository lock, then commits only
     * if neither the operation nor ownership-relevant evidence changed in the meantime.
     */
    suspend fun completeOwnedPurchaseReconciliation(operation: PurchaseReconciliationOperation) {
        val attempt = transaction {
            val state = readState()
            requireCurrentOperation(state, operation).also {
                if (it.enumeratedPurchases == null || it.enumeratedAtMillis == null)
                    throw PurchaseRepositoryException("Successful purchase enumeration is required")
            }
        }
        val observations = attempt.enumeratedPurchases.orEmpty()
        val verification = mutableMapOf<String, PurchaseVerificationResult>()
        for (observation in observations) {
            if (observation.state == PurchaseEvidenceState.PENDING) continue
            val result = try {
                verifier.verify(observation)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                PurchaseVerificationResult.INCONCLUSIVE
            }
            verification[observation.purchaseToken] = result
        }

        transaction {
            val state = readState()
            val currentAttempt = requireCurrentOperation(state, operation)
            if (currentAttempt != attempt || state.evidenceRevision != operation.evidenceRevision)
                throw PurchaseRepositoryException("Purchase reconciliation result is stale")
            if (verification.values.any { it == PurchaseVerificationResult.INCONCLUSIVE })
                throw PurchaseVerificationInconclusiveException()
            val completedAt = safeNow()
                ?: throw PurchaseReconciliationTimeException()
            if (state.enumerationTimeHighWaterMillis?.let { completedAt < it } == true ||
                currentAttempt.enumeratedAtMillis?.let { completedAt < it } != false ||
                state.lastReconciledAtMillis?.let { completedAt < it } == true ||
                state.evidence.any { item ->
                    item.purchaseTimeMillis > completedAt ||
                        item.verificationTimeMillis?.let { it > completedAt } == true
                } ||
                state.ownership.any { owner ->
                    owner.lastVerifiedAtMillis?.let { completedAt < it } == true ||
                        owner.lastReconciledAtMillis?.let { completedAt < it } == true
                }
            ) throw PurchaseReconciliationTimeException()
            if (state.evidenceRevision == Long.MAX_VALUE)
                throw PurchaseRepositoryException("Purchase evidence revision is exhausted")

            var evidence = state.evidence.map { it.copy(acknowledgementOperationId = null) }.toMutableList()
            var owners = state.ownership.toMutableList()
            val conflicts = state.conflicts.toMutableList()
            val presentTokens = observations.map { it.purchaseToken }.toSet()
            var fullyProcessed = true
            val acknowledgementFacts = (state.acknowledgementFacts + observations.mapNotNull { observation ->
                currentAttempt.observedAcknowledgements[observation.purchaseToken]?.let {
                    ObservedAcknowledgementFact(observation, it)
                }
            }).distinct()

            for (observation in observations) {
                val priorEvidence = evidence.firstOrNull { it.purchaseToken == observation.purchaseToken }
                val priorOwner = owners.firstOrNull { it.purchaseToken == observation.purchaseToken }
                val existingConflict = conflicts.any { it.purchaseToken == observation.purchaseToken }

                if (observation.state == PurchaseEvidenceState.PENDING) {
                    val canRecordPending = priorEvidence == null ||
                        priorEvidence.state == PurchaseEvidenceState.PENDING &&
                        priorEvidence.productIds == observation.productIds &&
                        priorEvidence.purchaseTimeMillis == observation.purchaseTimeMillis &&
                        priorEvidence.originalSignedPayload == observation.originalSignedPayload &&
                        priorEvidence.signature == observation.signature
                    if (!canRecordPending || priorOwner?.state == VerifiedOwnershipState.REVOKED || existingConflict) {
                        evidence = preserveReconciliationConflict(evidence, conflicts, owners, observation, priorEvidence)
                        fullyProcessed = false
                    } else {
                        val pending = PersistedPurchaseEvidence(
                            purchaseToken = observation.purchaseToken,
                            productIds = observation.productIds.toList(),
                            purchaseTimeMillis = observation.purchaseTimeMillis,
                            state = PurchaseEvidenceState.PENDING,
                            originalSignedPayload = observation.originalSignedPayload,
                            signature = observation.signature,
                            acknowledgementState = PurchaseAcknowledgementState.UNKNOWN,
                            verificationState = PurchaseVerificationState.UNVERIFIED,
                            verificationTimeMillis = null,
                            reconciliationRequired = false,
                            acknowledgementRecoveryRequired = false,
                            priorSignedPayloads = priorEvidence?.priorSignedPayloads.orEmpty(),
                            staleSignedPayloads = priorEvidence?.staleSignedPayloads.orEmpty(),
                            nextAcknowledgementOperationId = priorEvidence?.nextAcknowledgementOperationId ?: 0L,
                            unverifiedObservations = priorEvidence?.unverifiedObservations.orEmpty()
                        )
                        if (pending.unverifiedObservations.isNotEmpty()) fullyProcessed = false
                        if (priorEvidence == null) evidence.add(pending)
                        else evidence = evidence.map {
                            if (it.purchaseToken == observation.purchaseToken) pending else it
                        }.toMutableList()
                        val pendingOwner = VerifiedPurchaseOwnership(
                            observation.purchaseToken,
                            observation.productIds.toList(),
                            null,
                            currentAttempt.enumeratedAtMillis,
                            VerifiedOwnershipState.PENDING
                        )
                        if (priorOwner == null) owners.add(pendingOwner)
                        else owners = owners.map {
                            if (it.purchaseToken == observation.purchaseToken) pendingOwner else it
                        }.toMutableList()
                    }
                    continue
                }

                val verified = verification[observation.purchaseToken] == PurchaseVerificationResult.VALID
                val identityMatches = priorEvidence == null ||
                    priorEvidence.productIds == observation.productIds &&
                    priorEvidence.purchaseTimeMillis == observation.purchaseTimeMillis
                if (!verified || !identityMatches || existingConflict || priorOwner?.state == VerifiedOwnershipState.REVOKED) {
                    evidence = preserveReconciliationConflict(evidence, conflicts, owners, observation, priorEvidence)
                    fullyProcessed = false
                    continue
                }

                val history = if (priorEvidence != null &&
                    (priorEvidence.originalSignedPayload != observation.originalSignedPayload ||
                        priorEvidence.signature != observation.signature)
                ) priorEvidence.priorSignedPayloads + SignedPurchasePayload(
                    priorEvidence.originalSignedPayload,
                    priorEvidence.signature
                ) else priorEvidence?.priorSignedPayloads.orEmpty()
                val contradictoryAcknowledgement = currentAttempt.observedAcknowledgements[observation.purchaseToken] == false &&
                    priorEvidence?.acknowledgementState == PurchaseAcknowledgementState.ACKNOWLEDGED
                if (contradictoryAcknowledgement) {
                    fullyProcessed = false
                }
                val acknowledgement = when {
                    currentAttempt.observedAcknowledgements[observation.purchaseToken] == true ->
                        PurchaseAcknowledgementState.ACKNOWLEDGED
                    priorEvidence?.acknowledgementState == PurchaseAcknowledgementState.ACKNOWLEDGED ->
                        PurchaseAcknowledgementState.ACKNOWLEDGED
                    priorEvidence?.acknowledgementState == PurchaseAcknowledgementState.RETRY_REQUIRED ->
                        PurchaseAcknowledgementState.RETRY_REQUIRED
                    else -> PurchaseAcknowledgementState.REQUIRED
                }
                val purchased = PersistedPurchaseEvidence(
                    purchaseToken = observation.purchaseToken,
                    productIds = observation.productIds.toList(),
                    purchaseTimeMillis = observation.purchaseTimeMillis,
                    state = PurchaseEvidenceState.PURCHASED,
                    originalSignedPayload = observation.originalSignedPayload,
                    signature = observation.signature,
                    acknowledgementState = acknowledgement,
                    verificationState = PurchaseVerificationState.VALID,
                    verificationTimeMillis = completedAt,
                    reconciliationRequired = false,
                    acknowledgementRecoveryRequired = acknowledgement == PurchaseAcknowledgementState.REQUIRED ||
                        acknowledgement == PurchaseAcknowledgementState.RETRY_REQUIRED,
                    priorSignedPayloads = history,
                    staleSignedPayloads = priorEvidence?.staleSignedPayloads.orEmpty(),
                    nextAcknowledgementOperationId = priorEvidence?.nextAcknowledgementOperationId ?: 0L,
                    unverifiedObservations = priorEvidence?.unverifiedObservations
                        ?.filterNot { it == observation }.orEmpty()
                )
                if (priorEvidence == null) evidence.add(purchased)
                else evidence = evidence.map {
                    if (it.purchaseToken == observation.purchaseToken) purchased else it
                }.toMutableList()
                val unresolvedCandidates = purchased.unverifiedObservations.isNotEmpty() || contradictoryAcknowledgement
                if (unresolvedCandidates) fullyProcessed = false
                val reconciledOwner = VerifiedPurchaseOwnership(
                    observation.purchaseToken,
                    observation.productIds.toList(),
                    completedAt,
                    if (unresolvedCandidates) null else currentAttempt.enumeratedAtMillis,
                    if (unresolvedCandidates) VerifiedOwnershipState.UNCERTAIN else VerifiedOwnershipState.ACTIVE
                )
                if (priorOwner == null) owners.add(reconciledOwner)
                else owners = owners.map {
                    if (it.purchaseToken == observation.purchaseToken) reconciledOwner else it
                }.toMutableList()
            }

            val classifiedTokens = owners.map { it.purchaseToken }.toSet()
            val historicalTokens = (evidence.map { it.purchaseToken } + conflicts.map { it.purchaseToken })
                .toSet() - presentTokens - classifiedTokens
            for (token in historicalTokens) {
                val prior = evidence.firstOrNull { it.purchaseToken == token }
                val products = prior?.productIds ?: conflicts.first { it.purchaseToken == token }
                    .observations.first().productIds
                owners.add(VerifiedPurchaseOwnership(
                    token,
                    products.toList(),
                    prior?.verificationTimeMillis,
                    currentAttempt.enumeratedAtMillis,
                    VerifiedOwnershipState.NOT_OBSERVED
                ))
            }
            owners = owners.map { owner ->
                if (owner.purchaseToken !in presentTokens && owner.state != VerifiedOwnershipState.REVOKED)
                    owner.copy(
                        state = VerifiedOwnershipState.NOT_OBSERVED,
                        lastReconciledAtMillis = currentAttempt.enumeratedAtMillis
                    )
                else owner
            }.toMutableList()

            val updated = state.copy(
                acknowledgementFacts = acknowledgementFacts,
                evidence = evidence,
                ownership = owners,
                conflicts = conflicts,
                evidenceRevision = state.evidenceRevision + 1L,
                reconciliationState = if (fullyProcessed) PurchaseReconciliationState.COMPLETE
                    else PurchaseReconciliationState.INCOMPLETE,
                lastReconciledAtMillis = if (fullyProcessed) currentAttempt.enumeratedAtMillis
                    else state.lastReconciledAtMillis,
                reconciliationOperation = null,
                reconciliationContractVersion = 1,
                recoveryReconciledRevision = if (fullyProcessed && state.recoveryInbox.isEmpty() &&
                    currentAttempt.recoveryIngressRevision == state.recoveryIngressRevision
                ) state.recoveryIngressRevision else state.recoveryReconciledRevision
            )
            writeState(updated)
        }
    }

    suspend fun markRevoked(purchaseToken: String, confirmedAtMillis: Long) = transaction {
        if (purchaseToken.isBlank() || confirmedAtMillis < 0L) throw PurchaseRepositoryException("Invalid revocation timestamp")
        val state = readState()
        val context = PurchaseTransactionLocks.forKey(storage.coordinationKey)
        val evidence = state.evidence.firstOrNull { it.purchaseToken == purchaseToken }
        if (evidence == null) {
            val timestamp = maxOf(confirmedAtMillis, state.commercialRevocations[purchaseToken] ?: 0L,
                context.uncertainRevocations[purchaseToken] ?: 0L)
            context.uncertainRevocations[purchaseToken] = timestamp
            if (state.commercialRevocations[purchaseToken] != timestamp) {
                if (state.evidenceRevision == Long.MAX_VALUE) throw PurchaseRepositoryException("Purchase evidence revision is exhausted")
                writeState(state.afterEvidenceChange().copy(commercialRevocations = state.commercialRevocations + (purchaseToken to timestamp)))
            }
            context.uncertainRevocations.remove(purchaseToken)
            return@transaction
        }
        if (confirmedAtMillis < evidence.purchaseTimeMillis)
            throw PurchaseRepositoryException("Invalid revocation timestamp")
        if (state.evidenceRevision == Long.MAX_VALUE)
            throw PurchaseRepositoryException("Purchase evidence revision is exhausted")
        val prior = state.ownership.firstOrNull { it.purchaseToken == purchaseToken }
        if (prior?.state == VerifiedOwnershipState.REVOKED) {
            context.uncertainRevocations.remove(purchaseToken)
            return@transaction
        }
        context.uncertainRevocations[purchaseToken] = confirmedAtMillis
        val owner = VerifiedPurchaseOwnership(
            purchaseToken,
            evidence.productIds.toList(),
            prior?.lastVerifiedAtMillis ?: evidence.verificationTimeMillis,
            confirmedAtMillis,
            VerifiedOwnershipState.REVOKED
        )
        val updatedOwners = if (prior == null) state.ownership + owner else state.ownership.map {
            if (it.purchaseToken == purchaseToken) owner else it
        }
        val operation = state.reconciliationOperation
        writeState(state.retainStagedEvidence().copy(
            evidence = state.evidence.map { it.copy(acknowledgementOperationId = null) },
            ownership = updatedOwners,
            evidenceRevision = state.evidenceRevision + 1L,
            reconciliationOperation = null,
            reconciliationState = operation?.priorReconciliationState ?: state.reconciliationState,
            reconciliationContractVersion = 1
        ))
        context.uncertainRevocations.remove(purchaseToken)
    }

    private suspend fun <T> transaction(block: suspend () -> T): T {
        val context = PurchaseTransactionLocks.forKey(storage.coordinationKey)
        return context.lock.withLock { block() }
    }

    // Called only under the per-store transaction lock.
    private suspend fun hasFailedRecoveryIngress(): Boolean =
        PurchaseTransactionLocks.forKey(storage.coordinationKey).pendingIngress != null

    private suspend fun readState(): PurchaseDiskRecord {
        val read = try { storage.read() } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (capacity: PurchaseStorageCapacityException) {
            throw capacity
        } catch (_: Exception) {
            throw PurchaseRepositoryException("Purchase storage read failed")
        }
        if (read == PurchaseStorageRead.Missing) return PurchaseDiskRecord(
            schemaVersion = PURCHASE_RECORD_SCHEMA_VERSION,
            evidence = emptyList(),
            conflicts = emptyList(),
            ownership = emptyList(),
            reconciliationState = PurchaseReconciliationState.REQUIRED,
            lastReconciledAtMillis = null,
            reconciliationContractVersion = 1
        )
        val raw = (read as PurchaseStorageRead.Present).record
        if (raw.isBlank()) throw PurchaseRepositoryException("Purchase storage record is invalid")
        val decoded = try { json.decodeFromString<PurchaseDiskRecord>(raw) } catch (_: SerializationException) {
            throw PurchaseRepositoryException("Purchase storage record is invalid")
        } catch (_: IllegalArgumentException) {
            throw PurchaseRepositoryException("Purchase storage record is invalid")
        }
        if (decoded.schemaVersion != PURCHASE_RECORD_SCHEMA_VERSION)
            throw PurchaseRepositoryException("Purchase storage schema is unsupported")
        if (decoded.reconciliationContractVersion < 0)
            throw PurchaseRepositoryException("Purchase storage record is invalid")
        val record = migrateLegacyReconciliation(decoded)
        validateRecord(record)
        return record
    }

    private suspend fun writeState(state: PurchaseDiskRecord) {
        validateRecord(state)
        val encoded = try { json.encodeToString(state) } catch (_: Exception) {
            throw PurchaseRepositoryException("Purchase record could not be encoded")
        }
        try { storage.write(encoded) } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (capacity: PurchaseStorageCapacityException) {
            val compacted = state.compactExactDuplicates()
            if (compacted == state) throw capacity
            validateRecord(compacted)
            try {
                // A capacity exception must mean the proposed write was rejected before mutation.
                storage.write(json.encodeToString(compacted))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (stillFull: PurchaseStorageCapacityException) {
                throw stillFull
            } catch (_: Exception) {
                throw PurchaseRepositoryException("Purchase storage write failed")
            }
        } catch (_: Exception) {
            throw PurchaseRepositoryException("Purchase storage write failed")
        }
    }

    private fun PurchaseDiskRecord.compactExactDuplicates() = copy(
        evidence = evidence.map { item -> item.copy(
            priorSignedPayloads = item.priorSignedPayloads.distinct(),
            staleSignedPayloads = item.staleSignedPayloads.distinct()
        ) },
        conflicts = conflicts.map { it.copy(observations = it.observations.distinct()) }
    )

    private fun PurchaseDiskRecord.snapshot(failedIngress: Boolean = false) = PurchaseRepositorySnapshot(
        schemaVersion = schemaVersion,
        evidence = evidence.map { it.copy(productIds = it.productIds.toList()) },
        conflicts = conflicts.map { conflict -> conflict.copy(observations = conflict.observations.map {
            it.copy(productIds = it.productIds.toList())
        }) },
        ownership = ownership.map { it.copy(productIds = it.productIds.toList()) },
        reconciliationState = if ((failedIngress || hasUnreconciledRecoveryIngress()) && reconciliationState == PurchaseReconciliationState.COMPLETE)
            PurchaseReconciliationState.REQUIRED else reconciliationState,
        lastReconciledAtMillis = lastReconciledAtMillis
    )

    private fun PurchaseDiskRecord.hasUnreconciledRecoveryIngress(): Boolean =
        recoveryInbox.isNotEmpty() || recoveryIngressRevision != recoveryReconciledRevision

    private fun safeNow(): Long? = try {
        clock.nowMillis().takeIf { it >= 0L }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun migrateLegacyReconciliation(record: PurchaseDiskRecord): PurchaseDiskRecord {
        if (record.reconciliationContractVersion >= 1) return record
        var changed = false
        var owners = record.ownership.map { owner ->
            val evidence = record.evidence.firstOrNull { it.purchaseToken == owner.purchaseToken }
            val validActive = owner.state == VerifiedOwnershipState.ACTIVE && evidence != null &&
                evidence.state == PurchaseEvidenceState.PURCHASED &&
                evidence.verificationState == PurchaseVerificationState.VALID &&
                evidence.verificationTimeMillis == owner.lastVerifiedAtMillis &&
                owner.lastVerifiedAtMillis != null && owner.lastReconciledAtMillis != null &&
                owner.lastReconciledAtMillis >= owner.lastVerifiedAtMillis &&
                owner.lastReconciledAtMillis == record.lastReconciledAtMillis
            when {
                owner.state == VerifiedOwnershipState.REVOKED -> {
                    // Earlier code used REVOKED both for query absence and explicit revocation.
                    // That provenance is unknowable, so preserve it as uncertain until re-enumerated.
                    changed = true
                    owner.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
                }
                owner.state == VerifiedOwnershipState.ACTIVE && !validActive -> {
                    changed = true
                    owner.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
                }
                record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
                    owner.state == VerifiedOwnershipState.PENDING &&
                    (owner.lastVerifiedAtMillis != null ||
                        owner.lastReconciledAtMillis == null ||
                        owner.lastReconciledAtMillis < (evidence?.purchaseTimeMillis ?: Long.MAX_VALUE) ||
                        owner.lastReconciledAtMillis != record.lastReconciledAtMillis) -> {
                    changed = true
                    owner.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
                }
                record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
                    owner.state == VerifiedOwnershipState.NOT_OBSERVED &&
                    (owner.lastReconciledAtMillis == null ||
                        owner.lastReconciledAtMillis < (evidence?.purchaseTimeMillis ?: Long.MAX_VALUE) ||
                        owner.lastReconciledAtMillis != record.lastReconciledAtMillis) -> {
                    changed = true
                    owner.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
                }
                record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
                    owner.state == VerifiedOwnershipState.UNCERTAIN -> {
                    changed = true
                    owner
                }
                else -> owner
            }
        }
        if (record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
            record.lastReconciledAtMillis == null
        ) changed = true
        if (record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
            record.lastReconciledAtMillis != null
        ) {
            val pendingOwners = record.evidence.asSequence()
                .filter { it.state == PurchaseEvidenceState.PENDING }
                .filter { pending -> owners.none { it.purchaseToken == pending.purchaseToken } }
                .map { pending -> VerifiedPurchaseOwnership(
                    pending.purchaseToken,
                    pending.productIds.toList(),
                    null,
                    record.lastReconciledAtMillis,
                    VerifiedOwnershipState.PENDING
                ) }
                .toList()
            if (pendingOwners.isNotEmpty()) owners = owners + pendingOwners
        }
        if (record.evidence.any {
                it.state == PurchaseEvidenceState.PURCHASED &&
                    (it.verificationState != PurchaseVerificationState.VALID || it.reconciliationRequired)
            } || record.conflicts.any { conflict ->
                owners.none { it.purchaseToken == conflict.purchaseToken }
            }
        ) changed = true
        return record.copy(
            ownership = owners,
            reconciliationState = if (changed) PurchaseReconciliationState.REQUIRED else record.reconciliationState,
            reconciliationOperation = null,
            reconciliationContractVersion = 1
        )
    }

    private fun validateRecord(record: PurchaseDiskRecord) {
        fun invalid(): Nothing = throw PurchaseRepositoryException("Purchase storage record is invalid")
        if (record.schemaVersion != PURCHASE_RECORD_SCHEMA_VERSION ||
            record.reconciliationContractVersion != 1 || record.evidenceRevision < 0L ||
            record.nextReconciliationOperationId < 0L ||
            record.enumerationTimeHighWaterMillis?.let { it < 0L } == true ||
            record.lastReconciledAtMillis?.let { it < 0L } == true
        ) invalid()

        if (record.recoveryIngressRevision < 0L || record.recoveryReconciledRevision < 0L ||
            record.recoveryReconciledRevision > record.recoveryIngressRevision ||
            record.recoveryInbox.distinct().size != record.recoveryInbox.size ||
            record.recoveryInbox.any { !validObservation(it) } ||
            record.acknowledgementFacts.distinct().size != record.acknowledgementFacts.size ||
            record.acknowledgementFacts.any { !validObservation(it.evidence) }
        ) invalid()

        if (record.commercialRevocations.any { it.key.isBlank() || it.value < 0L }) invalid()
        record.commercialAuthorization?.let {
            if (it.proof.payload.isBlank() || it.proof.signature.isBlank() ||
                it.verifiedAtMillis < 0L || it.observedClockMillis < it.verifiedAtMillis ||
                it.negativeEvidenceRevision < 0L || it.negativeIngressRevision < 0L) invalid()
        }

        val evidenceByToken = record.evidence.associateBy { it.purchaseToken }
        val ownersByToken = record.ownership.associateBy { it.purchaseToken }
        val conflictTokens = record.conflicts.map { it.purchaseToken }.toSet()
        if (evidenceByToken.size != record.evidence.size ||
            ownersByToken.size != record.ownership.size ||
            conflictTokens.size != record.conflicts.size ||
            record.evidence.any { !validPersisted(it) } ||
            record.ownership.any { !validOwnership(it) } ||
            record.conflicts.any { conflict ->
                conflict.purchaseToken.isBlank() || conflict.observations.isEmpty() ||
                    conflict.purchaseToken !in evidenceByToken ||
                    conflict.observations.any { it.purchaseToken != conflict.purchaseToken || !validObservation(it) }
            }
        ) invalid()

        for (evidence in record.evidence) {
            if (evidence.nextAcknowledgementOperationId < 0L ||
                evidence.acknowledgementOperationId?.let {
                    it <= 0L || it > evidence.nextAcknowledgementOperationId
                } == true
            ) invalid()
            when (evidence.state) {
                PurchaseEvidenceState.PENDING -> if (
                    evidence.acknowledgementState != PurchaseAcknowledgementState.UNKNOWN ||
                    evidence.acknowledgementRecoveryRequired ||
                    evidence.verificationState == PurchaseVerificationState.VALID ||
                    evidence.verificationTimeMillis != null || evidence.acknowledgementOperationId != null
                ) invalid()
                PurchaseEvidenceState.PURCHASED -> if (
                    evidence.acknowledgementState == PurchaseAcknowledgementState.UNKNOWN ||
                    evidence.acknowledgementRecoveryRequired !=
                    (evidence.acknowledgementState == PurchaseAcknowledgementState.REQUIRED ||
                        evidence.acknowledgementState == PurchaseAcknowledgementState.RETRY_REQUIRED) ||
                    evidence.nextAcknowledgementOperationId < 0L ||
                    evidence.acknowledgementOperationId?.let {
                        it <= 0L || it > evidence.nextAcknowledgementOperationId ||
                            evidence.acknowledgementState !in setOf(
                                PurchaseAcknowledgementState.REQUIRED,
                                PurchaseAcknowledgementState.RETRY_REQUIRED
                            ) || evidence.verificationState != PurchaseVerificationState.VALID ||
                            evidence.reconciliationRequired
                    } == true
                ) invalid()
            }
            if (evidence.verificationTimeMillis?.let { it < evidence.purchaseTimeMillis } == true) invalid()
        }

        for (owner in record.ownership) {
            val evidence = evidenceByToken[owner.purchaseToken]
            if (evidence == null) invalid()
            if (owner.productIds != evidence.productIds) invalid()
            when (owner.state) {
                VerifiedOwnershipState.ACTIVE -> if (
                    evidence.state != PurchaseEvidenceState.PURCHASED ||
                    evidence.verificationState != PurchaseVerificationState.VALID ||
                    evidence.verificationTimeMillis == null ||
                    evidence.verificationTimeMillis != owner.lastVerifiedAtMillis ||
                    evidence.productIds != owner.productIds || owner.productIds != listOf(LIFETIME_PREMIUM_PRODUCT_ID) ||
                    evidence.reconciliationRequired || evidence.unverifiedObservations.isNotEmpty() ||
                    owner.lastReconciledAtMillis == null ||
                    owner.lastVerifiedAtMillis < owner.lastReconciledAtMillis ||
                    owner.purchaseTimeAfterVerification(evidence) || owner.purchaseToken in conflictTokens ||
                    record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
                    record.lastReconciledAtMillis != owner.lastReconciledAtMillis
                ) invalid()
                VerifiedOwnershipState.PENDING -> if (
                    evidence.state != PurchaseEvidenceState.PENDING || owner.lastVerifiedAtMillis != null ||
                    owner.lastReconciledAtMillis == null ||
                    owner.lastReconciledAtMillis < evidence.purchaseTimeMillis ||
                    record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
                    record.lastReconciledAtMillis != owner.lastReconciledAtMillis
                ) invalid()
                VerifiedOwnershipState.NOT_OBSERVED -> if (
                    owner.lastReconciledAtMillis == null ||
                    owner.lastReconciledAtMillis < evidence.purchaseTimeMillis ||
                    record.reconciliationState == PurchaseReconciliationState.COMPLETE &&
                    record.lastReconciledAtMillis != owner.lastReconciledAtMillis
                ) invalid()
                VerifiedOwnershipState.REVOKED -> if (
                    owner.lastReconciledAtMillis == null ||
                    owner.lastReconciledAtMillis < evidence.purchaseTimeMillis ||
                    owner.lastVerifiedAtMillis?.let { it < evidence.purchaseTimeMillis } == true
                ) invalid()
                VerifiedOwnershipState.UNCERTAIN -> Unit
            }
            if (evidence.acknowledgementOperationId != null &&
                (owner.state != VerifiedOwnershipState.ACTIVE ||
                    record.reconciliationState != PurchaseReconciliationState.COMPLETE ||
                    owner.purchaseToken in conflictTokens)
            ) invalid()
        }

        val operation = record.reconciliationOperation
        when (record.reconciliationState) {
            PurchaseReconciliationState.IN_PROGRESS -> if (
                operation == null || operation.enumeratedPurchases != null || operation.enumeratedAtMillis != null
            ) invalid()
            PurchaseReconciliationState.ENUMERATED -> if (
                operation == null || operation.enumeratedPurchases == null ||
                operation.enumeratedAtMillis == null || operation.enumeratedAtMillis < 0L
            ) invalid()
            PurchaseReconciliationState.COMPLETE -> if (
                operation != null || record.lastReconciledAtMillis == null ||
                    record.ownership.any { it.state == VerifiedOwnershipState.UNCERTAIN } ||
                    evidenceByToken.keys.any { it !in ownersByToken } ||
                    conflictTokens.any { it !in ownersByToken }
            ) invalid()
            PurchaseReconciliationState.REQUIRED,
            PurchaseReconciliationState.INCOMPLETE -> if (operation != null) invalid()
        }
        if (operation != null && (
                operation.operationId <= 0L || operation.operationId > record.nextReconciliationOperationId ||
                    operation.evidenceRevision != record.evidenceRevision ||
                operation.recoveryIngressRevision < 0L ||
                operation.recoveryIngressRevision > record.recoveryIngressRevision ||
                    operation.priorReconciliationState == PurchaseReconciliationState.IN_PROGRESS ||
                    operation.priorReconciliationState == PurchaseReconciliationState.ENUMERATED ||
                    operation.enumeratedPurchases?.map { it.purchaseToken }?.toSet()?.size !=
                    operation.enumeratedPurchases?.size
            )
        ) invalid()
        if (operation?.enumeratedPurchases?.any { !validObservation(it) } == true) invalid()
        if (operation != null && operation.observedAcknowledgements.keys.any { token ->
                operation.enumeratedPurchases.orEmpty().none { it.purchaseToken == token }
            }) invalid()
    }

    private fun VerifiedPurchaseOwnership.purchaseTimeAfterVerification(evidence: PersistedPurchaseEvidence): Boolean =
        evidence.purchaseTimeMillis > (lastVerifiedAtMillis ?: -1L)

    private fun sameVerifiedObservation(
        first: PersistedPurchaseEvidence,
        second: PersistedPurchaseEvidence
    ): Boolean = first.purchaseToken == second.purchaseToken &&
        first.productIds == second.productIds && first.purchaseTimeMillis == second.purchaseTimeMillis &&
        first.state == second.state && first.originalSignedPayload == second.originalSignedPayload &&
        first.signature == second.signature && first.verificationState == second.verificationState &&
        first.verificationTimeMillis == second.verificationTimeMillis &&
        first.reconciliationRequired == second.reconciliationRequired &&
        first.unverifiedObservations == second.unverifiedObservations

    /** Transfer staged observations atomically when an operation is invalidated.
     * Exact observations already retained as current evidence need no second copy.
     * Never transfer ownership or timestamps from the abandoned enumeration.
     */
    private fun PurchaseDiskRecord.retainStagedEvidence(): PurchaseDiskRecord {
        val staged = reconciliationOperation?.enumeratedPurchases.orEmpty()
        val retained = staged.filterNot { observation ->
            evidence.any { it.toObservation() == observation }
        }
        val stagedTime = reconciliationOperation?.enumeratedAtMillis
        val highWater = listOfNotNull(enumerationTimeHighWaterMillis, stagedTime).maxOrNull()
        val facts = staged.mapNotNull { observation ->
            reconciliationOperation?.observedAcknowledgements?.get(observation.purchaseToken)?.let {
                ObservedAcknowledgementFact(observation, it)
            }
        }
        val allFacts = (acknowledgementFacts + facts).distinct()
        if (retained.isEmpty()) return copy(enumerationTimeHighWaterMillis = highWater, acknowledgementFacts = allFacts)
        if (recoveryIngressRevision == Long.MAX_VALUE)
            throw PurchaseRepositoryException("Recovery ingress revisions are exhausted")
        return copy(
            recoveryInbox = (recoveryInbox + retained).distinct(),
            acknowledgementFacts = allFacts,
            recoveryIngressRevision = recoveryIngressRevision + 1L,
            enumerationTimeHighWaterMillis = highWater
        )
    }

    private fun PurchaseDiskRecord.afterEvidenceChange(
        evidence: List<PersistedPurchaseEvidence> = this.evidence,
        ownership: List<VerifiedPurchaseOwnership> = this.ownership,
        conflicts: List<PurchaseRecordConflict> = this.conflicts
    ): PurchaseDiskRecord {
        if (evidenceRevision == Long.MAX_VALUE)
            throw PurchaseRepositoryException("Purchase evidence revision is exhausted")
        return retainStagedEvidence().copy(
            evidence = evidence.map { it.copy(acknowledgementOperationId = null) },
            ownership = ownership,
            conflicts = conflicts,
            evidenceRevision = evidenceRevision + 1L,
            reconciliationState = PurchaseReconciliationState.REQUIRED,
            reconciliationOperation = null,
            reconciliationContractVersion = 1
        )
    }

    private fun PurchaseDiskRecord.withConflict(
        observation: ObservedPurchaseEvidence,
        prior: ObservedPurchaseEvidence
    ): PurchaseDiskRecord {
        val current = conflicts.firstOrNull { it.purchaseToken == observation.purchaseToken }
        val basis = evidence.firstOrNull { it.purchaseToken == observation.purchaseToken }?.toObservation()
            ?: prior
        val values = (current?.observations.orEmpty() + listOf(basis, observation)).distinct()
        val updatedConflict = PurchaseRecordConflict(observation.purchaseToken, values)
        val updatedConflicts = if (current == null) conflicts + updatedConflict else conflicts.map {
            if (it.purchaseToken == observation.purchaseToken) updatedConflict else it
        }
        val existingEvidence = evidence.firstOrNull { it.purchaseToken == observation.purchaseToken }
        val createdEvidence = existingEvidence ?: PersistedPurchaseEvidence(
            purchaseToken = basis.purchaseToken,
            productIds = basis.productIds.toList(),
            purchaseTimeMillis = basis.purchaseTimeMillis,
            state = basis.state,
            originalSignedPayload = basis.originalSignedPayload,
            signature = basis.signature,
            acknowledgementState = if (basis.state == PurchaseEvidenceState.PURCHASED)
                PurchaseAcknowledgementState.REQUIRED else PurchaseAcknowledgementState.UNKNOWN,
            verificationState = PurchaseVerificationState.UNVERIFIED,
            verificationTimeMillis = null,
            reconciliationRequired = true,
            acknowledgementRecoveryRequired = basis.state == PurchaseEvidenceState.PURCHASED
        )
        val updatedEvidence = if (existingEvidence == null) evidence + createdEvidence else evidence.map {
            if (it.purchaseToken == observation.purchaseToken) it.copy(reconciliationRequired = true) else it
        }
        val updatedOwners = ownership.map {
            if (it.purchaseToken == observation.purchaseToken && it.state != VerifiedOwnershipState.REVOKED)
                it.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null) else it
        }.let { existingOwners ->
            if (existingOwners.none { it.purchaseToken == observation.purchaseToken }) existingOwners +
                VerifiedPurchaseOwnership(
                    observation.purchaseToken,
                    prior.productIds.toList(),
                    null,
                    null,
                    VerifiedOwnershipState.UNCERTAIN
                ) else existingOwners
        }
        return afterEvidenceChange(updatedEvidence, updatedOwners, updatedConflicts)
    }

    private fun preserveReconciliationConflict(
        evidence: MutableList<PersistedPurchaseEvidence>,
        conflicts: MutableList<PurchaseRecordConflict>,
        owners: MutableList<VerifiedPurchaseOwnership>,
        observation: ObservedPurchaseEvidence,
        priorEvidence: PersistedPurchaseEvidence?
    ): MutableList<PersistedPurchaseEvidence> {
        val basis = priorEvidence?.toObservation() ?: observation
        val existing = conflicts.firstOrNull { it.purchaseToken == observation.purchaseToken }
        val values = (existing?.observations.orEmpty() + listOf(basis, observation)).distinct()
        val conflict = PurchaseRecordConflict(observation.purchaseToken, values)
        if (existing == null) conflicts.add(conflict)
        else {
            val index = conflicts.indexOf(existing)
            conflicts[index] = conflict
        }
        val nextEvidence = if (priorEvidence == null) {
            evidence.add(PersistedPurchaseEvidence(
                purchaseToken = observation.purchaseToken,
                productIds = observation.productIds.toList(),
                purchaseTimeMillis = observation.purchaseTimeMillis,
                state = observation.state,
                originalSignedPayload = observation.originalSignedPayload,
                signature = observation.signature,
                acknowledgementState = if (observation.state == PurchaseEvidenceState.PURCHASED)
                    PurchaseAcknowledgementState.REQUIRED else PurchaseAcknowledgementState.UNKNOWN,
                verificationState = PurchaseVerificationState.UNVERIFIED,
                verificationTimeMillis = null,
                reconciliationRequired = true,
                acknowledgementRecoveryRequired = observation.state == PurchaseEvidenceState.PURCHASED
            ))
            evidence
        } else {
            evidence.indices.forEach { index ->
                if (evidence[index].purchaseToken == observation.purchaseToken)
                    evidence[index] = evidence[index].copy(reconciliationRequired = true)
            }
            evidence
        }
        val owner = owners.firstOrNull { it.purchaseToken == observation.purchaseToken }
        if (owner == null) owners.add(VerifiedPurchaseOwnership(
            observation.purchaseToken,
            basis.productIds.toList(),
            null,
            null,
            VerifiedOwnershipState.UNCERTAIN
        )) else if (owner.state != VerifiedOwnershipState.REVOKED) {
            val index = owners.indexOf(owner)
            owners[index] = owner.copy(state = VerifiedOwnershipState.UNCERTAIN, lastReconciledAtMillis = null)
        }
        return nextEvidence
    }

    private fun requireCurrentOperation(
        state: PurchaseDiskRecord,
        operation: PurchaseReconciliationOperation
    ): PersistedReconciliationOperation {
        val attempt = state.reconciliationOperation
            ?: throw PurchaseRepositoryException("Purchase reconciliation operation is stale")
        if (state.reconciliationState !in setOf(
                PurchaseReconciliationState.IN_PROGRESS,
                PurchaseReconciliationState.ENUMERATED
            ) || attempt.operationId != operation.operationId ||
            attempt.evidenceRevision != operation.evidenceRevision ||
            attempt.evidenceRevision != state.evidenceRevision
        ) throw PurchaseRepositoryException("Purchase reconciliation operation is stale")
        return attempt
    }

    private fun validate(value: ObservedPurchaseEvidence) {
        if (!validObservation(value)) throw PurchaseRepositoryException("Purchase evidence is invalid")
    }

    private fun validObservation(value: ObservedPurchaseEvidence): Boolean =
        value.purchaseToken.isNotBlank() && value.productIds.isNotEmpty() &&
            value.productIds.all { it.isNotBlank() } && value.purchaseTimeMillis >= 0L &&
            value.originalSignedPayload.isNotBlank() && value.signature.isNotBlank()

    private fun validPersisted(value: PersistedPurchaseEvidence): Boolean =
        value.purchaseToken.isNotBlank() && value.productIds.isNotEmpty() &&
            value.productIds.all { it.isNotBlank() } && value.purchaseTimeMillis >= 0L &&
            value.originalSignedPayload.isNotBlank() && value.signature.isNotBlank() &&
            (value.verificationTimeMillis == null || value.verificationTimeMillis >= 0L) &&
            (value.verificationState != PurchaseVerificationState.VALID || value.verificationTimeMillis != null) &&
            value.priorSignedPayloads.all {
                it.originalSignedPayload.isNotBlank() && it.signature.isNotBlank()
            } && value.staleSignedPayloads.all {
                it.originalSignedPayload.isNotBlank() && it.signature.isNotBlank()
            } && value.unverifiedObservations.map { it }.toSet().size == value.unverifiedObservations.size &&
            value.unverifiedObservations.all {
                validObservation(it) && it.state == PurchaseEvidenceState.PURCHASED &&
                    it.purchaseToken == value.purchaseToken && it.productIds == value.productIds &&
                    it.purchaseTimeMillis == value.purchaseTimeMillis
            }

    private fun validOwnership(value: VerifiedPurchaseOwnership): Boolean =
        value.purchaseToken.isNotBlank() && value.productIds.isNotEmpty() && value.productIds.all { it.isNotBlank() } &&
            (value.lastVerifiedAtMillis == null || value.lastVerifiedAtMillis >= 0L) &&
            (value.lastReconciledAtMillis == null || value.lastReconciledAtMillis >= 0L)

    private fun PersistedPurchaseEvidence.toObservation() = ObservedPurchaseEvidence(
        purchaseToken, productIds, purchaseTimeMillis, state, originalSignedPayload, signature
    )
}

/** Pure decision: it never writes or refreshes the verification timestamp. */
object OfflinePurchaseAuthorizationPolicy {
    fun evaluate(snapshot: PurchaseRepositorySnapshot?, nowMillis: Long): OfflinePurchaseAuthorization {
        if (snapshot == null || nowMillis < 0L || snapshot.schemaVersion != PURCHASE_RECORD_SCHEMA_VERSION)
            return OfflinePurchaseAuthorization.UNKNOWN
        if (
            snapshot.reconciliationState != PurchaseReconciliationState.COMPLETE ||
            snapshot.lastReconciledAtMillis == null || snapshot.lastReconciledAtMillis < 0L ||
            snapshot.lastReconciledAtMillis > nowMillis ||
            snapshot.evidence.map { it.purchaseToken }.toSet().size != snapshot.evidence.size ||
            snapshot.ownership.map { it.purchaseToken }.toSet().size != snapshot.ownership.size ||
            snapshot.conflicts.map { it.purchaseToken }.toSet().size != snapshot.conflicts.size
        ) return OfflinePurchaseAuthorization.UNKNOWN
        val globalReconciledAt = snapshot.lastReconciledAtMillis
            ?: return OfflinePurchaseAuthorization.UNKNOWN
        if (snapshot.evidence.any { evidence ->
                evidence.purchaseTimeMillis < 0L || evidence.purchaseTimeMillis > nowMillis ||
                    evidence.verificationTimeMillis?.let { it < 0L || it > nowMillis } == true
            } || snapshot.ownership.any { owner ->
                owner.lastVerifiedAtMillis?.let { it < 0L || it > nowMillis } == true ||
                    owner.lastReconciledAtMillis?.let { it < 0L || it > nowMillis } == true
            } || snapshot.conflicts.any { conflict ->
                conflict.observations.any { it.purchaseTimeMillis < 0L || it.purchaseTimeMillis > nowMillis }
            }
        ) return OfflinePurchaseAuthorization.UNKNOWN
        val ownersByToken = snapshot.ownership.associateBy { it.purchaseToken }
        val evidenceByToken = snapshot.evidence.associateBy { it.purchaseToken }
        if (snapshot.ownership.any { owner ->
                val evidence = evidenceByToken[owner.purchaseToken]
                evidence == null || owner.productIds != evidence.productIds || when (owner.state) {
                    VerifiedOwnershipState.ACTIVE -> evidence.state != PurchaseEvidenceState.PURCHASED ||
                        evidence.unverifiedObservations.isNotEmpty()
                    VerifiedOwnershipState.PENDING -> evidence.state != PurchaseEvidenceState.PENDING ||
                        owner.lastVerifiedAtMillis != null || owner.lastReconciledAtMillis == null ||
                        owner.lastReconciledAtMillis < evidence.purchaseTimeMillis ||
                        owner.lastReconciledAtMillis != globalReconciledAt
                    VerifiedOwnershipState.NOT_OBSERVED -> owner.lastReconciledAtMillis == null ||
                        owner.lastReconciledAtMillis < evidence.purchaseTimeMillis ||
                        owner.lastReconciledAtMillis != globalReconciledAt
                    VerifiedOwnershipState.UNCERTAIN -> true
                    VerifiedOwnershipState.REVOKED -> owner.lastReconciledAtMillis == null ||
                        owner.lastReconciledAtMillis < evidence.purchaseTimeMillis ||
                        owner.lastVerifiedAtMillis?.let { it < evidence.purchaseTimeMillis } == true
                }
            }
        ) return OfflinePurchaseAuthorization.UNKNOWN
        val hasRelevantConflict = snapshot.conflicts.any { conflict ->
            val owner = ownersByToken[conflict.purchaseToken]
            owner == null || owner.state == VerifiedOwnershipState.ACTIVE ||
                owner.state == VerifiedOwnershipState.UNCERTAIN
        }
        if (hasRelevantConflict) return OfflinePurchaseAuthorization.UNKNOWN

        val active = snapshot.ownership.filter { it.state == VerifiedOwnershipState.ACTIVE }
        if (active.isEmpty()) {
            return if (snapshot.ownership.any { it.state == VerifiedOwnershipState.REVOKED })
                OfflinePurchaseAuthorization.REVOKED else OfflinePurchaseAuthorization.UNKNOWN
        }
        var hasEligibleActive = false
        for (owner in active) {
            val evidence = evidenceByToken[owner.purchaseToken]
                ?: return OfflinePurchaseAuthorization.UNKNOWN
            val verifiedAt = owner.lastVerifiedAtMillis
                ?: return OfflinePurchaseAuthorization.UNKNOWN
            val reconciledAt = owner.lastReconciledAtMillis
                ?: return OfflinePurchaseAuthorization.UNKNOWN
            if (owner.productIds != listOf(LIFETIME_PREMIUM_PRODUCT_ID) ||
                evidence.productIds != owner.productIds || evidence.state != PurchaseEvidenceState.PURCHASED ||
                evidence.verificationState != PurchaseVerificationState.VALID ||
                evidence.verificationTimeMillis != verifiedAt || evidence.reconciliationRequired ||
                evidence.unverifiedObservations.isNotEmpty() ||
                evidence.acknowledgementState == PurchaseAcknowledgementState.UNKNOWN ||
                evidence.purchaseTimeMillis > verifiedAt || verifiedAt < 0L ||
                verifiedAt < reconciledAt || reconciledAt != globalReconciledAt ||
                reconciledAt > nowMillis ||
                reconciledAt > Long.MAX_VALUE - PREMIUM_OFFLINE_AUTHORIZATION_MILLIS
            ) return OfflinePurchaseAuthorization.UNKNOWN
            if (nowMillis < reconciledAt + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS)
                hasEligibleActive = true
        }
        return if (hasEligibleActive) OfflinePurchaseAuthorization.AUTHORIZED
        else OfflinePurchaseAuthorization.UNKNOWN
    }
}
