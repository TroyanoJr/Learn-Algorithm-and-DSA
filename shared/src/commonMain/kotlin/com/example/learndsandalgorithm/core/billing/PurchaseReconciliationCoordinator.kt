package com.example.learndsandalgorithm.core.billing

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Internal workflow result only. Never maps directly to a commercial entitlement. */
sealed interface PurchaseRecoveryResult {
    data object Complete : PurchaseRecoveryResult
    data object Incomplete : PurchaseRecoveryResult
    data class RetryRequired(val failure: LifetimePurchaseFailure) : PurchaseRecoveryResult
}

/** Optional transport contract for rechecking the exact durable operation at dispatch. */
interface GuardedPurchaseAcknowledgementGateway : LifetimePurchaseReconciliationGateway {
    suspend fun acknowledgePurchase(
        operation: PurchaseAcknowledgementOperation,
        isCurrent: suspend () -> Boolean
    ): LifetimeAcknowledgementResult
}

/** One process-owned instance must serialize all recovery work for a repository.
 * SDK calls never run under repository transaction locks. No entitlement publication here.
 */
class PurchaseReconciliationCoordinator(
    private val repository: DurablePurchaseRepository,
    private val connection: BillingConnectionManager,
    private val gateway: LifetimePurchaseReconciliationGateway
) {
    private val workflow = Mutex()

    /** Call with the original callback, not the reduced presentation snapshot.
     * Persist all structurally valid canonical variants, even for an ambiguous callback.
     * A malformed callback cannot be reported as complete; a fresh enumeration is still required.
     */
    suspend fun ingest(update: LifetimePurchaseUpdate): PurchaseRecoveryResult = guarded {
        retainUpdate(update)
        workflow.withLock {
            finishStagedEnumeration()
            drainInbox()
            // Callback observations alone never prove current ownership.
            PurchaseRecoveryResult.Incomplete
        }
    }

    /** Android ingress can persist independently of a slow query before forwarding presentation.
     * This never verifies ownership or drains the inbox; a subsequent reconciliation is required.
     */
    suspend fun retainForRecovery(update: LifetimePurchaseUpdate): PurchaseRecoveryResult = guarded {
        retainUpdate(update)
        PurchaseRecoveryResult.Incomplete
    }

    private suspend fun retainUpdate(update: LifetimePurchaseUpdate) {
        val observations = update.records.map { it.toRecoveryEvidence() }
        repository.enqueueRecoveryEvidence(observations.filterNotNull(),
            observations.mapIndexedNotNull { index, observation ->
                observation?.let { ObservedAcknowledgementFact(it, requireNotNull(update.records[index].acknowledged)) }
            })
    }

    /** Startup, explicit restoration and foreground recovery use the same fresh-query path.
     * An old staged result is completed or preserved before a fresh query; it is never discarded.
     */
    suspend fun reconcile(): PurchaseRecoveryResult = reconcileInternal(false)

    /** Explicit recovery entry point. Android lifecycle wiring belongs to D3-Integration. */
    suspend fun reconcileAndRecoverAcknowledgements(): PurchaseRecoveryResult = reconcileInternal(true)

    private suspend fun reconcileInternal(recoverAcknowledgements: Boolean): PurchaseRecoveryResult = guarded {
        workflow.withLock {
            try {
                repository.retryPendingRecoveryIngress()
            } catch (capacity: PurchaseStorageCapacityException) {
                finishStagedEnumeration(allowReplacement = true)
                if (!drainInbox()) return@withLock PurchaseRecoveryResult.Incomplete
                repository.retryPendingRecoveryIngress()
            }
            finishStagedEnumeration(allowReplacement = true)
            if (!drainInbox()) return@withLock PurchaseRecoveryResult.Incomplete
            when (connection.connect()) {
                BillingConnectionResult.CONNECTED, BillingConnectionResult.ALREADY_CONNECTED -> Unit
                else -> return@withLock retry("reconciliation_connection_unavailable")
            }
            val operation = repository.beginOwnedPurchaseReconciliation()
            when (val result = gateway.queryOwnedPurchases()) {
                is LifetimeOwnedPurchaseQueryResult.Failed -> PurchaseRecoveryResult.RetryRequired(result.failure)
                is LifetimeOwnedPurchaseQueryResult.Observed -> {
                    val observations = result.records.map { it.toRecoveryEvidence() }
                    if (observations.any { it == null } ||
                        result.records.map { it.purchaseToken }.distinct().size != result.records.size
                    ) return@withLock retry("reconciliation_invalid_enumeration")
                    val exact = observations.filterNotNull()
                    try {
                        repository.recordSuccessfulOwnedPurchaseEnumeration(operation, exact,
                            result.records.associate { it.purchaseToken to requireNotNull(it.acknowledged) })
                    } catch (failure: Exception) {
                        // Keep observations even if staging fails (e.g. clock rollback or capacity).
                        // A failed ingress remains in the repository's process-owned retry buffer.
                        withContext(NonCancellable) {
                            try { repository.enqueueRecoveryEvidence(exact, exact.mapIndexed { index, observation ->
                                ObservedAcknowledgementFact(observation, requireNotNull(result.records[index].acknowledged))
                            }) }
                            catch (_: Exception) { /* Original failure remains authoritative. */ }
                        }
                        throw failure
                    }
                    repository.completeOwnedPurchaseReconciliation(operation)
                    // Evidence arriving during the query is durably queued. Drain it before reporting
                    // completion; changed evidence requires another fresh enumeration, not a loop.
                    if (!drainInbox()) return@withLock PurchaseRecoveryResult.Incomplete
                    if (!repository.isRecoveryComplete(operation)) return@withLock PurchaseRecoveryResult.Incomplete
                    if (recoverAcknowledgements) {
                        for ((index, observation) in exact.withIndex()) {
                            if (observation.state != PurchaseEvidenceState.PURCHASED ||
                                result.records[index].acknowledged == true) continue
                            if (!repository.isRecoveryComplete(operation)) return@withLock PurchaseRecoveryResult.Incomplete
                            val acknowledgement = repository.beginRecoveryAcknowledgement(operation, observation) ?: continue
                            if (!repository.isAcknowledgementDispatchCurrent(operation, acknowledgement, observation))
                                return@withLock PurchaseRecoveryResult.Incomplete
                            val ack = if (gateway is GuardedPurchaseAcknowledgementGateway) {
                                gateway.acknowledgePurchase(acknowledgement) {
                                    repository.isAcknowledgementDispatchCurrent(operation, acknowledgement, observation)
                                }
                            } else gateway.acknowledgePurchase(acknowledgement)
                            when (ack) {
                                LifetimeAcknowledgementResult.Acknowledged -> repository.completeAcknowledgement(
                                    acknowledgement, PurchaseAcknowledgementOutcome.ACKNOWLEDGED)
                                is LifetimeAcknowledgementResult.Failed -> {
                                    repository.completeAcknowledgement(acknowledgement, PurchaseAcknowledgementOutcome.RETRY_REQUIRED)
                                    return@withLock PurchaseRecoveryResult.RetryRequired(ack.failure)
                                }
                            }
                        }
                    }
                    if (repository.isRecoveryComplete(operation)) PurchaseRecoveryResult.Complete else PurchaseRecoveryResult.Incomplete
                }
            }
        }
    }

    private suspend fun finishStagedEnumeration(allowReplacement: Boolean = false) {
        if (repository.snapshot().reconciliationState == PurchaseReconciliationState.ENUMERATED) {
            val operation = repository.currentOwnedPurchaseReconciliationOperation()
                ?: error("Missing staged reconciliation")
            try {
                repository.completeOwnedPurchaseReconciliation(operation)
            } catch (inconclusive: PurchaseVerificationInconclusiveException) {
                if (!allowReplacement) throw inconclusive
                repository.preserveAndAbandonEnumeration(operation)
            } catch (time: PurchaseReconciliationTimeException) {
                if (!allowReplacement) throw time
                repository.preserveAndAbandonEnumeration(operation)
            }
        }
    }

    private suspend fun drainInbox(): Boolean {
        // Bound work per invocation, never the retained evidence. The next invocation resumes.
        repeat(64) {
            val observation = repository.nextRecoveryEvidence() ?: return true
            repository.drainRecoveryEvidence(observation)
        }
        return repository.nextRecoveryEvidence() == null
    }

    private suspend fun guarded(block: suspend () -> PurchaseRecoveryResult): PurchaseRecoveryResult = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: PurchaseStorageCapacityException) {
        retry("reconciliation_storage_capacity")
    } catch (_: Exception) {
        retry("reconciliation_unavailable")
    }

    private fun retry(code: String) = PurchaseRecoveryResult.RetryRequired(LifetimePurchaseFailure(code, true))
}

private fun LifetimePurchaseRecord.toRecoveryEvidence(): ObservedPurchaseEvidence? {
    val state = when (status) {
        UnverifiedPurchaseStatus.PENDING -> PurchaseEvidenceState.PENDING
        UnverifiedPurchaseStatus.PURCHASED -> PurchaseEvidenceState.PURCHASED
        null -> return null
    }
    val payload = originalJson?.takeIf { it.isNotBlank() } ?: return null
    val signed = signature?.takeIf { it.isNotBlank() } ?: return null
    if (purchaseToken.isBlank() || purchaseTimeMillis < 0L ||
        productIds != listOf(LIFETIME_PREMIUM_PRODUCT_ID) || acknowledged == null
    ) return null
    return ObservedPurchaseEvidence(purchaseToken, productIds.toList(), purchaseTimeMillis, state, payload, signed)
}
