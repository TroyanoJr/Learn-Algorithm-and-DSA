package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import com.example.learndsandalgorithm.core.billing.EntitlementVerificationUnavailableException
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import com.example.learndsandalgorithm.core.billing.CommercialPurchaseDecision
import com.example.learndsandalgorithm.core.billing.CommercialPurchaseProof
import com.example.learndsandalgorithm.core.billing.PurchaseEntitlementAuthority
import com.example.learndsandalgorithm.core.billing.PurchaseEntitlementCoordinator
import com.example.learndsandalgorithm.core.billing.PurchaseClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** No signing key, server, synthetic grant or negative authority in production. */
internal object UnconfiguredCommercialAuthority : PurchaseEntitlementAuthority {
    override suspend fun fetch(): CommercialPurchaseProof? = null
    override suspend fun verify(proof: CommercialPurchaseProof): CommercialPurchaseDecision? = null
}

/** Process-owned; all entry points and continuations run on the same serialized main dispatcher.
 * Recovery invalidates publication synchronously, before evidence can wait in an ingress queue.
 * The suspending provider re-evaluates durable authorization at access boundaries. The
 * synchronous invocation check is an additional guard, not a replacement for that evaluation. */
internal class AndroidBillingEntitlementOwner(
    private val coordinator: PurchaseEntitlementCoordinator,
    private val clock: PurchaseClock,
    private val scope: CoroutineScope,
    private val wait: suspend (Long) -> Unit = { delay(it) }
) : PremiumEntitlementProvider, CommercialEntitlementProvider {
    private var generation = Any()
    private var recoveryPending = false
    private var evaluation: Job? = null
    private var expiry: Job? = null
    private val mutableVerifiedObservation = MutableStateFlow(CommercialEntitlement.UNKNOWN)
    val verifiedObservation = mutableVerifiedObservation.asStateFlow()

    fun onForeground() = requestEvaluation(refresh = true)

    /** Fresh offline evaluation, on the same dispatcher as recovery and observation changes.
     * No SDK query or network fetch is started by this access check. If a refresh is holding
     * the coordinator, bounded waiting fails closed rather than using a cached Boolean. */
    override suspend fun entitlement(): CommercialEntitlement = withContext(scope.coroutineContext.minusKey(Job)) {
        if (recoveryPending) return@withContext CommercialEntitlement.UNKNOWN
        val ticket = generation
        val current = { generation === ticket && !recoveryPending }
        val decision = withTimeoutOrNull(2_000L) { coordinator.evaluateOffline(current) }
            ?: return@withContext CommercialEntitlement.UNKNOWN
        if (!current() || !coordinator.isObservationCurrent(decision)) CommercialEntitlement.UNKNOWN
        else decision
    }

    override suspend fun hasVerifiedLifetimePremium(): Boolean = when (entitlement()) {
        CommercialEntitlement.VERIFIED_PREMIUM -> true
        CommercialEntitlement.VERIFIED_NON_PREMIUM -> false
        CommercialEntitlement.UNKNOWN -> throw EntitlementVerificationUnavailableException()
    }

    /** Must be called on the owner dispatcher immediately before an SDK invocation, after
     * the suspending eligibility check. Recovery invalidation and wall clock are rechecked. */
    fun isVerifiedNonPremiumNow(): Boolean = !recoveryPending &&
        coordinator.isObservationCurrent(CommercialEntitlement.VERIFIED_NON_PREMIUM)

    fun onRecoveryRequired() {
        mutableVerifiedObservation.value = CommercialEntitlement.UNKNOWN
        recoveryPending = true
        generation = Any()
        coordinator.invalidateObservation()
        evaluation?.cancel()
        expiry?.cancel()
    }

    fun onRecoverySettled() {
        recoveryPending = false
        requestEvaluation(refresh = true)
    }

    private fun requestEvaluation(refresh: Boolean) {
        if (recoveryPending) return
        val ticket = Any()
        generation = ticket
        evaluation?.cancel()
        // An older lease's expiry worker is kept alive until an updated observation is available.
        val current = { generation === ticket && !recoveryPending }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val offline = coordinator.evaluateOffline(current)
            if (!current()) return@launch
            mutableVerifiedObservation.value = if (coordinator.isObservationCurrent(offline)) offline else CommercialEntitlement.UNKNOWN
            scheduleExpiry()
            if (refresh) {
                val completed = withTimeoutOrNull(15_000L) { coordinator.refresh(current) }
                if (!current()) return@launch
                if (completed == null) coordinator.evaluateOffline(current)
                if (current()) {
                    val refreshed = coordinator.evaluateOffline(current)
                    if (current()) mutableVerifiedObservation.value = if (coordinator.isObservationCurrent(refreshed)) refreshed else CommercialEntitlement.UNKNOWN
                    scheduleExpiry()
                }
            }
        }
        evaluation = job
        job.start()
    }

    private fun scheduleExpiry() {
        expiry?.cancel()
        val deadline = coordinator.authorizationExpiryMillis ?: return
        val timer = scope.launch(start = CoroutineStart.LAZY) {
            while (!recoveryPending) {
                val now = try { clock.nowMillis() } catch (_: Exception) { -1L }
                if (!coordinator.observeAuthorizationClock(now) || now >= deadline) {
                    coordinator.invalidateObservation()
                    mutableVerifiedObservation.value = CommercialEntitlement.UNKNOWN
                    requestEvaluation(refresh = false)
                    return@launch
                }
                // Recheck wall clock while delay uses elapsed time; do not write on every tick.
                wait(minOf(deadline - now, 60_000L))
            }
        }
        expiry = timer
        timer.start()
    }
}
