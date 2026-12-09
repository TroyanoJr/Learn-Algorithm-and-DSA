package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex

/** Presentation of reconciliation, not proof of Premium or absence of ownership. */
enum class PurchaseCheckStatus { IDLE, CHECKING, CHECKED, INCOMPLETE, RETRY_REQUIRED }

fun purchaseCheckStatus(result: PurchaseRecoveryResult): PurchaseCheckStatus = when (result) {
    PurchaseRecoveryResult.Complete -> PurchaseCheckStatus.CHECKED
    PurchaseRecoveryResult.Incomplete -> PurchaseCheckStatus.INCOMPLETE
    is PurchaseRecoveryResult.RetryRequired -> PurchaseCheckStatus.RETRY_REQUIRED
}

/** UI port to the existing process owners; never owns a BillingClient or publishes rights.
 * The platform must keep purchases disabled until trusted production verification is configured.
 * An enabled platform must additionally recheck authorization at the final SDK invocation.
 */
class PremiumBillingActions(
    val purchaseEnabled: Boolean,
    val connection: StateFlow<BillingConnectionSnapshot>,
    val snapshot: StateFlow<LifetimePurchaseSnapshot>,
    val recovery: StateFlow<PurchaseCheckStatus>,
    private val entitlement: CommercialEntitlementProvider,
    private val refresh: suspend () -> Unit,
    private val launch: suspend () -> LifetimePurchaseOutcome,
    private val restore: () -> Unit
) {
    private val purchaseMutex = Mutex()

    suspend fun refreshProduct() {
        if (snapshot.value.presentation != LifetimePurchasePresentation.NONE || snapshot.value.purchaseRequestPending) return
        refresh()
    }

    /** A null result is a refused request, not a purchase outcome. */
    suspend fun requestPurchase(): LifetimePurchaseOutcome? {
        if (!purchaseEnabled || !purchaseMutex.tryLock()) return null
        try {
            if (!purchaseAvailable(connection.value, snapshot.value, recovery.value)) return null
            val decision = entitlement.entitlement()
            if (decision != CommercialEntitlement.VERIFIED_NON_PREMIUM ||
                !purchaseAvailable(connection.value, snapshot.value, recovery.value)) return null
            return launch()
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return LifetimePurchaseOutcome.FAILED }
        finally { purchaseMutex.unlock() }
    }

    /** True means a request was submitted, never that a purchase was restored. */
    fun requestRestoration(): Boolean {
        if (recovery.value == PurchaseCheckStatus.CHECKING) return false
        return try { restore(); true } catch (_: Exception) { false }
    }
}

fun localizedLifetimePrice(connection: BillingConnectionSnapshot, snapshot: LifetimePurchaseSnapshot): String? =
    if (connection.state == BillingConnectionState.CONNECTED)
        (snapshot.product as? LifetimeProductState.Available)?.product?.formattedPrice else null

fun purchaseAvailable(connection: BillingConnectionSnapshot, snapshot: LifetimePurchaseSnapshot,
    recovery: PurchaseCheckStatus): Boolean = localizedLifetimePrice(connection, snapshot) != null &&
    !snapshot.purchaseRequestPending && snapshot.presentation == LifetimePurchasePresentation.NONE &&
    recovery != PurchaseCheckStatus.CHECKING
