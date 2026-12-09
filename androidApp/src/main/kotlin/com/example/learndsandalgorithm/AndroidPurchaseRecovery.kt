package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.billing.PurchaseReconciliationCoordinator
import com.example.learndsandalgorithm.core.billing.PurchaseRecoveryResult
import com.example.learndsandalgorithm.core.billing.PurchaseCheckStatus
import com.example.learndsandalgorithm.core.billing.purchaseCheckStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** Internal fan-out of the one SDK listener, independent of the presentation gate. */
internal interface BillingPurchaseRecoveryObserver {
    fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit)
    fun onAlreadyOwned()
    fun hasPendingIngress(): Boolean = false
}

/** One instance and two process-owned workers: ordered durable ingress and conflated recovery.
 * Ingress never waits for the coordinator workflow mutex or an SDK query. A callback received
 * during a query schedules a further reconciliation after its retention attempt. Acknowledgement
 * is opt-in and guarded by the transport; only the separate commercial owner evaluates rights.
 */
internal class AndroidPurchaseRecoveryOwner(
    private val coordinator: PurchaseReconciliationCoordinator,
    private val scope: CoroutineScope,
    private val recoverAcknowledgements: Boolean = false,
    private val entitlementOwner: AndroidBillingEntitlementOwner? = null
) : BillingPurchaseRecoveryObserver {
    private data class Ingress(val update: BillingSdkPurchaseUpdate, val forward: () -> Unit)
    private val ingress = Channel<Ingress>(Channel.UNLIMITED)
    private val pendingIngress = AtomicInteger()
    private val recoveryGeneration = AtomicLong()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val mutableRetention = MutableStateFlow<PurchaseRecoveryResult?>(null)
    val lastRetention: StateFlow<PurchaseRecoveryResult?> = mutableRetention.asStateFlow()
    private val mutableReconciliation = MutableStateFlow<PurchaseRecoveryResult?>(null)
    val lastReconciliation: StateFlow<PurchaseRecoveryResult?> = mutableReconciliation.asStateFlow()

    private val mutableCheckStatus = MutableStateFlow(PurchaseCheckStatus.IDLE)
    val checkStatus: StateFlow<PurchaseCheckStatus> = mutableCheckStatus.asStateFlow()

    init {
        scope.launch {
            for (item in ingress) {
                try {
                    mutableRetention.value = coordinator.retainForRecovery(item.update.toLifetimeUpdate())
                } finally {
                    // On failed writes the repository retains pending ingress in process memory.
                    // Presentation remains unverified and must not wait for network reconciliation.
                    pendingIngress.decrementAndGet()
                    try { item.forward() } finally { requestReconciliation() }
                }
            }
        }.invokeOnCompletion { ingress.close() }
        scope.launch {
            for (signal in requests) {
                val generation = recoveryGeneration.get()
                val result = if (recoverAcknowledgements)
                    coordinator.reconcileAndRecoverAcknowledgements() else coordinator.reconcile()
                mutableReconciliation.value = result
                // Equal consecutive results still trigger evaluation. A newer callback or
                // request must settle before this generation may publish commercial rights.
                if (generation == recoveryGeneration.get() && !hasPendingIngress()) {
                    mutableCheckStatus.value = purchaseCheckStatus(result)
                    entitlementOwner?.onRecoverySettled()
                }
            }
        }.invokeOnCompletion { requests.close() }
    }

    override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) {
        val exact = update.copy(records = update.records.map { it.copy(products = it.products.toList()) })
        pendingIngress.incrementAndGet()
        invalidateCommercialObservation()
        if (!ingress.trySend(Ingress(exact, forwardPresentation)).isSuccess) {
            // Closed ingress cannot safely authorize dispatch. Keep the pending marker fail closed.
            mutableCheckStatus.value = PurchaseCheckStatus.RETRY_REQUIRED
            forwardPresentation()
        }
    }

    override fun hasPendingIngress(): Boolean = pendingIngress.get() != 0

    override fun onAlreadyOwned() = requestReconciliation()

    private fun invalidateCommercialObservation() {
        recoveryGeneration.incrementAndGet()
        mutableCheckStatus.value = PurchaseCheckStatus.CHECKING
        entitlementOwner?.onRecoveryRequired()
    }

    fun requestReconciliation() {
        invalidateCommercialObservation()
        if (!requests.trySend(Unit).isSuccess) mutableCheckStatus.value = PurchaseCheckStatus.RETRY_REQUIRED
    }
}
