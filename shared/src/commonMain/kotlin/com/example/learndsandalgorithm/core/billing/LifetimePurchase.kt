package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.FullscreenGate
import com.example.learndsandalgorithm.core.advertising.FullscreenOperation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val LIFETIME_PREMIUM_PRODUCT_ID = "premium_lifetime"
const val MAX_UNVERIFIED_PURCHASE_EVIDENCE = 32

enum class LifetimeProductAvailability { UNKNOWN, LOADING, AVAILABLE, UNAVAILABLE, BILLING_UNAVAILABLE, FAILED }
enum class LifetimePurchaseOutcome {
    IDLE,
    PRODUCT_UNAVAILABLE,
    BILLING_UNAVAILABLE,
    PRODUCT_QUERY_FAILED,
    FULLSCREEN_BUSY,
    HOST_UNAVAILABLE,
    LAUNCH_REJECTED,
    FLOW_ACTIVE,
    USER_CANCELLED,
    PENDING,
    PURCHASED_UNVERIFIED,
    ITEM_ALREADY_OWNED,
    OUTCOME_UNKNOWN,
    FAILED
}

data class LifetimePurchaseFailure(val code: String, val recoverable: Boolean) {
    init { require(code.isNotBlank()) }
}

/** Play-localized display values; the reference USD price is never substituted for Play data. */
data class LifetimePurchaseProduct(
    val productId: String,
    val formattedPrice: String,
    val currencyCode: String,
    val priceAmountMicros: Long,
    val offerHandle: String
) {
    init {
        require(productId == LIFETIME_PREMIUM_PRODUCT_ID)
        require(formattedPrice.isNotBlank())
        require(currencyCode.length == 3 && currencyCode.all { it in 'A'..'Z' })
        require(priceAmountMicros >= 0L)
        require(offerHandle.isNotBlank())
    }
}

sealed interface LifetimeProductState {
    data object Unknown : LifetimeProductState
    data object Loading : LifetimeProductState
    data object Unavailable : LifetimeProductState
    data object BillingUnavailable : LifetimeProductState
    data class Available(val product: LifetimePurchaseProduct) : LifetimeProductState
    data class Failed(val failure: LifetimePurchaseFailure) : LifetimeProductState
}

enum class UnverifiedPurchaseStatus { PENDING, PURCHASED }
enum class LifetimePurchasePresentation { NONE, LAUNCHING, ACTIVE, AMBIGUOUS }

/**
 * In-memory callback evidence only; callbacks can be unsolicited and are not tied to a launch.
 * Batch D must persist these exact fields idempotently by purchase token, recover current owned
 * purchases after process death, reconcile pending-to-purchased transitions with Play, and perform
 * trusted verification before any entitlement decision. This model is neither durable nor
 * authoritative and must not be used to publish Premium.
 */
data class UnverifiedLifetimePurchaseEvidence(
    val purchaseToken: String,
    val productIds: List<String>,
    val purchaseTimeMillis: Long,
    val status: UnverifiedPurchaseStatus,
    val originalJson: String? = null,
    val signature: String? = null,
    val acknowledged: Boolean? = null
) {
    override fun toString(): String = "UnverifiedLifetimePurchaseEvidence(status=$status, acknowledged=$acknowledged)"

    init {
        require(purchaseToken.isNotBlank())
        require(purchaseTimeMillis >= 0L)
    }
}

data class LifetimePurchaseSnapshot(
    val product: LifetimeProductState = LifetimeProductState.Unknown,
    /** Latest individual request result; callbacks and presentation ownership have separate fields. */
    val outcome: LifetimePurchaseOutcome = LifetimePurchaseOutcome.IDLE,
    val purchaseRequestId: Long? = null,
    val purchaseRequestPending: Boolean = false,
    /** Current gate-owning presentation for [presentationRequestId]. */
    val presentation: LifetimePurchasePresentation = LifetimePurchasePresentation.NONE,
    val presentationRequestId: Long? = null,
    /** Uncorrelated Billing callback result; it never settles presentation ownership. */
    val updateOutcome: LifetimePurchaseOutcome? = null,
    val failure: LifetimePurchaseFailure? = null,
    val updateFailure: LifetimePurchaseFailure? = null,
    val evidence: List<UnverifiedLifetimePurchaseEvidence> = emptyList(),
    /**
     * True when the bounded buffer could not retain every distinct callback. Batch D must treat this
     * as requiring full Play purchase reconciliation; the buffer is incomplete and dies with process.
     */
    val evidenceIncomplete: Boolean = false
)

/** Opaque host marker. Platform Activity objects must remain inside the Android adapter. */
interface LifetimePurchaseHost

sealed interface LifetimeProductQueryResult {
    data class Available(val product: LifetimePurchaseProduct) : LifetimeProductQueryResult
    data object Unavailable : LifetimeProductQueryResult
    data object BillingUnavailable : LifetimeProductQueryResult
    data class Failed(val failure: LifetimePurchaseFailure) : LifetimeProductQueryResult
}

enum class LifetimePurchaseLaunchResult {
    FLOW_STARTED,
    USER_CANCELLED,
    ITEM_ALREADY_OWNED,
    BILLING_UNAVAILABLE,
    REJECTED,
    UNKNOWN
}

enum class LifetimePurchaseUpdateResult {
    OK,
    USER_CANCELLED,
    ITEM_ALREADY_OWNED,
    BILLING_UNAVAILABLE,
    ERROR,
    UNKNOWN
}

data class LifetimePurchaseRecord(
    val purchaseToken: String,
    val productIds: List<String>,
    val purchaseTimeMillis: Long,
    val status: UnverifiedPurchaseStatus?,
    val originalJson: String? = null,
    val signature: String? = null,
    val acknowledged: Boolean? = null
) {
    override fun toString(): String = "LifetimePurchaseRecord(status=$status, acknowledged=$acknowledged)"
}

/** Purchase callbacks have no launch request identifier and are never correlated by this contract. */
data class LifetimePurchaseUpdate(
    val result: LifetimePurchaseUpdateResult,
    val records: List<LifetimePurchaseRecord> = emptyList(),
    val failure: LifetimePurchaseFailure? = null
)

/** Successful enumeration is an SDK observation, not proof of fresh server ownership.
 * Only D.3 reconciliation may derive entitlement after durable verification.
 */
sealed interface LifetimeOwnedPurchaseQueryResult {
    data class Observed(val records: List<LifetimePurchaseRecord>) : LifetimeOwnedPurchaseQueryResult
    data class Failed(val failure: LifetimePurchaseFailure) : LifetimeOwnedPurchaseQueryResult
}

/** Acknowledgement reports only the SDK operation, never entitlement. */
sealed interface LifetimeAcknowledgementResult {
    data object Acknowledged : LifetimeAcknowledgementResult
    data class Failed(val failure: LifetimePurchaseFailure) : LifetimeAcknowledgementResult
}

/** Separate recovery contract: the caller must first connect and obtain an eligible
 * durable acknowledgement operation from DurablePurchaseRepository. No automatic acknowledgement.
 */
interface LifetimePurchaseReconciliationGateway {
    suspend fun queryOwnedPurchases(): LifetimeOwnedPurchaseQueryResult
    suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation): LifetimeAcknowledgementResult
}

interface LifetimePurchaseGateway {
    suspend fun queryLifetimeProduct(): LifetimeProductQueryResult
    fun isHostValid(host: LifetimePurchaseHost): Boolean
    suspend fun launch(host: LifetimePurchaseHost, offerHandle: String): LifetimePurchaseLaunchResult
    fun setPurchaseUpdateListener(listener: ((LifetimePurchaseUpdate) -> Unit)?)
}

/**
 * Process-owned purchase foundation. A successful SDK launch is only FLOW_ACTIVE, never purchase
 * success. Listener evidence is deliberately uncorrelated and never mutates Premium entitlement.
 * When coordinating presentation state, acquire stateMutex before the FullscreenGate mutex; never
 * call the SDK while either is held. Fullscreen boundary observers must remain nonblocking.
 */
class LifetimePurchaseCoordinator(
    private val gateway: LifetimePurchaseGateway,
    private val fullscreen: FullscreenGate,
    private val processScope: CoroutineScope,
    private val activeHost: suspend () -> LifetimePurchaseHost?
) {
    private val stateMutex = Mutex()
    private val queryMutex = Mutex()
    private val mutableSnapshot = MutableStateFlow(LifetimePurchaseSnapshot())
    val snapshot: StateFlow<LifetimePurchaseSnapshot> = mutableSnapshot.asStateFlow()

    private var presentationToken: FullscreenGate.Token? = null
    private var presentationRequestId: Long? = null
    private var retainedEvidence = emptyList<UnverifiedLifetimePurchaseEvidence>()
    private var evidenceIncomplete = false
    private var nextRequestId = 0L

    init {
        gateway.setPurchaseUpdateListener(::receivePurchaseUpdate)
    }

    suspend fun refreshProduct(): LifetimeProductState = queryMutex.withLock {
        try {
            stateMutex.withLock {
                mutableSnapshot.value = mutableSnapshot.value.copy(product = LifetimeProductState.Loading)
            }
            val result = try {
                gateway.queryLifetimeProduct()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                LifetimeProductQueryResult.Failed(LifetimePurchaseFailure("query_failed", true))
            }
            val productState = when (result) {
                is LifetimeProductQueryResult.Available ->
                    if (result.product.productId == LIFETIME_PREMIUM_PRODUCT_ID)
                        LifetimeProductState.Available(result.product)
                    else LifetimeProductState.Unavailable
                LifetimeProductQueryResult.Unavailable -> LifetimeProductState.Unavailable
                LifetimeProductQueryResult.BillingUnavailable -> LifetimeProductState.BillingUnavailable
                is LifetimeProductQueryResult.Failed -> LifetimeProductState.Failed(result.failure)
            }
            withContext(NonCancellable) {
                stateMutex.withLock {
                    mutableSnapshot.value = mutableSnapshot.value.copy(
                        product = productState,
                        evidence = retainedEvidence,
                        evidenceIncomplete = evidenceIncomplete
                    )
                }
            }
            productState
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                stateMutex.withLock {
                    if (mutableSnapshot.value.product == LifetimeProductState.Loading) {
                        mutableSnapshot.value = mutableSnapshot.value.copy(
                            product = LifetimeProductState.Failed(LifetimePurchaseFailure("query_cancelled", true))
                        )
                    }
                }
            }
            throw cancelled
        }
    }

    /** The launch operation continues in processScope if its initiating caller stops waiting. */
    suspend fun purchase(): LifetimePurchaseOutcome {
        val result = CompletableDeferred<LifetimePurchaseOutcome>()
        val job = try {
            processScope.launch {
            try {
                result.complete(startPurchase())
            } catch (cancelled: CancellationException) {
                result.completeExceptionally(cancelled)
            } catch (_: Exception) {
                result.complete(LifetimePurchaseOutcome.FAILED)
            }
            }
        } catch (cancelled: CancellationException) {
            result.completeExceptionally(cancelled)
            return result.await()
        } catch (failure: Exception) {
            result.completeExceptionally(failure)
            return result.await()
        }
        job.invokeOnCompletion { cause ->
            if (!result.isCompleted) {
                if (cause != null) result.completeExceptionally(cause)
                else result.complete(LifetimePurchaseOutcome.FAILED)
            }
        }
        return result.await()
    }

    private suspend fun startPurchase(): LifetimePurchaseOutcome {
        val requestId = beginPurchaseRequest()
        return try {
            startPurchase(requestId)
        } catch (cancelled: CancellationException) {
            markUnexpectedTermination(requestId, cancelled)
            throw cancelled
        } catch (_: Exception) {
            markUnexpectedTermination(requestId, null)
        }
    }

    private suspend fun startPurchase(requestId: Long): LifetimePurchaseOutcome {
        if (stateMutex.withLock { presentationToken != null }) {
            return publishRequestOutcome(requestId, LifetimePurchaseOutcome.FULLSCREEN_BUSY)
        }
        val productState = snapshot.value.product
        val product = (productState as? LifetimeProductState.Available)?.product ?: return when (productState) {
            LifetimeProductState.BillingUnavailable -> publishRequestOutcome(requestId, LifetimePurchaseOutcome.BILLING_UNAVAILABLE)
            is LifetimeProductState.Failed -> publishRequestOutcome(requestId,
                LifetimePurchaseOutcome.PRODUCT_QUERY_FAILED,
                productState.failure
            )
            else -> publishRequestOutcome(requestId, LifetimePurchaseOutcome.PRODUCT_UNAVAILABLE)
        }
        val host = activeHost()
            ?: return publishRequestOutcome(requestId, LifetimePurchaseOutcome.HOST_UNAVAILABLE)
        if (!gateway.isHostValid(host)) return publishRequestOutcome(requestId, LifetimePurchaseOutcome.HOST_UNAVAILABLE)

        val token = acquirePresentation(requestId)
            ?: return publishRequestOutcome(requestId, LifetimePurchaseOutcome.FULLSCREEN_BUSY)
        try {
            currentCoroutineContext().ensureActive()
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                releasePresentation(token, requestId, LifetimePurchaseOutcome.FAILED)
            }
            throw cancelled
        }

        val launchResult = try {
            if (!gateway.isHostValid(host)) {
                return releasePresentation(token, requestId, LifetimePurchaseOutcome.HOST_UNAVAILABLE)
            }
            gateway.launch(host, product.offerHandle)
        } catch (cancelled: CancellationException) {
            retainAmbiguousPresentation(token, requestId, "launch_cancelled")
            throw cancelled
        } catch (_: Exception) {
            return retainAmbiguousPresentation(token, requestId, "launch_outcome_unknown")
        }

        return when (launchResult) {
            LifetimePurchaseLaunchResult.FLOW_STARTED -> setFlowActiveIfOwned(token, requestId)
            LifetimePurchaseLaunchResult.USER_CANCELLED -> releasePresentation(token, requestId, LifetimePurchaseOutcome.USER_CANCELLED)
            LifetimePurchaseLaunchResult.ITEM_ALREADY_OWNED -> releasePresentation(token, requestId, LifetimePurchaseOutcome.ITEM_ALREADY_OWNED)
            LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE -> releasePresentation(token, requestId, LifetimePurchaseOutcome.BILLING_UNAVAILABLE)
            LifetimePurchaseLaunchResult.REJECTED -> releasePresentation(token, requestId, LifetimePurchaseOutcome.LAUNCH_REJECTED)
            LifetimePurchaseLaunchResult.UNKNOWN -> {
                retainAmbiguousPresentation(token, requestId, "launch_outcome_unknown")
            }
        }
    }

    private suspend fun releasePresentation(
        token: FullscreenGate.Token,
        requestId: Long,
        outcome: LifetimePurchaseOutcome
    ): LifetimePurchaseOutcome = withContext(NonCancellable) {
        stateMutex.withLock {
            if (presentationToken !== token) return@withLock LifetimePurchaseOutcome.OUTCOME_UNKNOWN
            // Lock order is stateMutex -> FullscreenGate mutex for both acquisition and release.
            // No SDK call occurs while either lock is held.
            val released = fullscreen.release(token)
            val result = if (released) outcome else LifetimePurchaseOutcome.OUTCOME_UNKNOWN
            if (released) {
                presentationToken = null
                presentationRequestId = null
            }
            val current = mutableSnapshot.value
            mutableSnapshot.value = current.copy(
                presentation = if (released) LifetimePurchasePresentation.NONE else LifetimePurchasePresentation.AMBIGUOUS,
                presentationRequestId = if (released) null else current.presentationRequestId,
                purchaseRequestPending = if (current.purchaseRequestId == requestId) false else current.purchaseRequestPending,
                outcome = if (current.purchaseRequestId == requestId) result else current.outcome,
                failure = if (!released && current.purchaseRequestId == requestId)
                    LifetimePurchaseFailure("fullscreen_ownership_lost", false)
                else if (current.purchaseRequestId == requestId) null else current.failure
            )
            result
        }
    }

    private suspend fun retainAmbiguousPresentation(
        token: FullscreenGate.Token,
        requestId: Long,
        code: String
    ): LifetimePurchaseOutcome = withContext(NonCancellable) {
        stateMutex.withLock {
            if (presentationToken === token && presentationRequestId == requestId) {
                val current = mutableSnapshot.value
                mutableSnapshot.value = current.copy(
                    presentation = LifetimePurchasePresentation.AMBIGUOUS,
                    purchaseRequestPending = if (current.purchaseRequestId == requestId) false else current.purchaseRequestPending,
                    outcome = if (current.purchaseRequestId == requestId) LifetimePurchaseOutcome.OUTCOME_UNKNOWN else current.outcome,
                    failure = if (current.purchaseRequestId == requestId) LifetimePurchaseFailure(code, false) else current.failure
                )
            }
            LifetimePurchaseOutcome.OUTCOME_UNKNOWN
        }
    }

    private suspend fun beginPurchaseRequest(): Long = stateMutex.withLock {
        nextRequestId = if (nextRequestId == Long.MAX_VALUE) 1L else nextRequestId + 1L
        mutableSnapshot.value = mutableSnapshot.value.copy(
            purchaseRequestId = nextRequestId,
            purchaseRequestPending = true,
            outcome = LifetimePurchaseOutcome.IDLE,
            failure = null
        )
        nextRequestId
    }

    private suspend fun acquirePresentation(requestId: Long): FullscreenGate.Token? {
        try {
            return stateMutex.withLock {
                if (presentationToken != null) return@withLock null
                withContext(NonCancellable) {
                    val token = fullscreen.tryAcquire(FullscreenOperation.PURCHASE)
                        ?: return@withContext null
                    presentationToken = token
                    presentationRequestId = requestId
                    val current = mutableSnapshot.value
                    mutableSnapshot.value = current.copy(
                        presentation = LifetimePurchasePresentation.LAUNCHING,
                        presentationRequestId = requestId,
                        outcome = if (current.purchaseRequestId == requestId) LifetimePurchaseOutcome.IDLE else current.outcome,
                        failure = if (current.purchaseRequestId == requestId) null else current.failure
                    )
                    token
                }
            }
        } catch (cancelled: CancellationException) {
            withContext(NonCancellable) {
                val acquired = stateMutex.withLock {
                    presentationToken?.takeIf { presentationRequestId == requestId }
                }
                if (acquired != null) releasePresentation(acquired, requestId, LifetimePurchaseOutcome.FAILED)
            }
            throw cancelled
        }
    }

    private suspend fun publishRequestOutcome(
        requestId: Long,
        outcome: LifetimePurchaseOutcome,
        failure: LifetimePurchaseFailure? = null
    ): LifetimePurchaseOutcome {
        stateMutex.withLock {
            val current = mutableSnapshot.value
            if (current.purchaseRequestId == requestId) {
                mutableSnapshot.value = current.copy(
                    outcome = outcome,
                    purchaseRequestPending = false,
                    failure = failure
                )
            }
        }
        return outcome
    }

    private suspend fun setFlowActiveIfOwned(token: FullscreenGate.Token, requestId: Long): LifetimePurchaseOutcome =
        stateMutex.withLock {
            if (presentationToken === token) {
                val current = mutableSnapshot.value
                mutableSnapshot.value = current.copy(
                    presentation = LifetimePurchasePresentation.ACTIVE,
                    purchaseRequestPending = if (current.purchaseRequestId == requestId) false else current.purchaseRequestPending,
                    outcome = if (current.purchaseRequestId == requestId) LifetimePurchaseOutcome.FLOW_ACTIVE else current.outcome,
                    failure = if (current.purchaseRequestId == requestId) null else current.failure
                )
                LifetimePurchaseOutcome.FLOW_ACTIVE
            } else {
                LifetimePurchaseOutcome.OUTCOME_UNKNOWN
            }
        }

    private suspend fun markUnexpectedTermination(
        requestId: Long,
        cause: CancellationException?
    ): LifetimePurchaseOutcome = withContext(NonCancellable) {
        stateMutex.withLock {
            val current = mutableSnapshot.value
            if (presentationToken != null && presentationRequestId == requestId) {
                mutableSnapshot.value = current.copy(
                    presentation = LifetimePurchasePresentation.AMBIGUOUS,
                    purchaseRequestPending = if (current.purchaseRequestId == requestId) false else current.purchaseRequestPending,
                    outcome = if (current.purchaseRequestId == requestId) LifetimePurchaseOutcome.OUTCOME_UNKNOWN else current.outcome,
                    failure = if (current.purchaseRequestId == requestId)
                        LifetimePurchaseFailure("launch_termination_unknown", false) else current.failure
                )
                LifetimePurchaseOutcome.OUTCOME_UNKNOWN
            } else {
                val outcome = LifetimePurchaseOutcome.FAILED
                if (current.purchaseRequestId == requestId) {
                    mutableSnapshot.value = current.copy(
                        outcome = outcome,
                        purchaseRequestPending = false,
                        failure = LifetimePurchaseFailure(
                            if (cause != null) "purchase_cancelled_before_launch" else "purchase_failed",
                            true
                        )
                    )
                }
                outcome
            }
        }
    }

    private fun receivePurchaseUpdate(update: LifetimePurchaseUpdate) {
        processScope.launch {
            stateMutex.withLock {
                val valid = update.records.mapNotNull(::validEvidence)
                val merge = mergeEvidence(retainedEvidence, valid)
                retainedEvidence = merge.evidence
                evidenceIncomplete = evidenceIncomplete || merge.overflowed
                val hasUnexpected = update.records.any { it.productIds != listOf(LIFETIME_PREMIUM_PRODUCT_ID) }
                val uncorrelated = presentationToken != null
                val callbackOutcome = when {
                    merge.overflowed -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    uncorrelated -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    hasUnexpected || update.records.size > 1 -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    update.result == LifetimePurchaseUpdateResult.USER_CANCELLED -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    update.result == LifetimePurchaseUpdateResult.ITEM_ALREADY_OWNED -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    update.result == LifetimePurchaseUpdateResult.BILLING_UNAVAILABLE -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    update.result != LifetimePurchaseUpdateResult.OK -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                    valid.any { it.status == UnverifiedPurchaseStatus.PENDING } -> LifetimePurchaseOutcome.PENDING
                    valid.any { it.status == UnverifiedPurchaseStatus.PURCHASED } -> LifetimePurchaseOutcome.PURCHASED_UNVERIFIED
                    else -> LifetimePurchaseOutcome.OUTCOME_UNKNOWN
                }
                mutableSnapshot.value = mutableSnapshot.value.copy(
                    updateOutcome = callbackOutcome,
                    updateFailure = if (evidenceIncomplete)
                        LifetimePurchaseFailure("evidence_capacity_exhausted", false)
                    else update.failure,
                    evidence = retainedEvidence,
                    evidenceIncomplete = evidenceIncomplete
                )
            }
        }
    }

    private fun validEvidence(record: LifetimePurchaseRecord): UnverifiedLifetimePurchaseEvidence? {
        val status = record.status ?: return null
        if (record.purchaseToken.isBlank() || record.purchaseTimeMillis < 0L ||
            record.productIds != listOf(LIFETIME_PREMIUM_PRODUCT_ID)
        ) return null
        return UnverifiedLifetimePurchaseEvidence(
            purchaseToken = record.purchaseToken,
            productIds = record.productIds.toList(),
            purchaseTimeMillis = record.purchaseTimeMillis,
            status = status,
            originalJson = record.originalJson,
            signature = record.signature,
            acknowledged = record.acknowledged
        )
    }

    private data class EvidenceMerge(
        val evidence: List<UnverifiedLifetimePurchaseEvidence>,
        val overflowed: Boolean
    )

    private fun mergeEvidence(
        prior: List<UnverifiedLifetimePurchaseEvidence>,
        incoming: List<UnverifiedLifetimePurchaseEvidence>
    ): EvidenceMerge {
        val merged = prior.toMutableList()
        var overflowed = false
        incoming.forEach { value ->
            val index = merged.indexOfFirst { it.purchaseToken == value.purchaseToken }
            if (index < 0 && merged.size < MAX_UNVERIFIED_PURCHASE_EVIDENCE) merged.add(value)
            else if (index < 0) overflowed = true
            else if (merged[index].status == UnverifiedPurchaseStatus.PENDING &&
                value.status == UnverifiedPurchaseStatus.PURCHASED
            ) merged[index] = value
        }
        return EvidenceMerge(merged, overflowed)
    }

}
