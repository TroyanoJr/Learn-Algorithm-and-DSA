package com.example.learndsandalgorithm

import android.app.Activity
import com.example.learndsandalgorithm.core.advertising.FullscreenGate
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID
import com.example.learndsandalgorithm.core.billing.LifetimeProductQueryResult
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseCoordinator
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseFailure
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseGateway
import com.example.learndsandalgorithm.core.billing.GuardedPurchaseAcknowledgementGateway
import com.example.learndsandalgorithm.core.billing.LifetimeOwnedPurchaseQueryResult
import com.example.learndsandalgorithm.core.billing.PurchaseAcknowledgementOperation
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseHost
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseProduct
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseRecord
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseUpdate
import com.example.learndsandalgorithm.core.billing.UnverifiedPurchaseStatus
import kotlinx.coroutines.CoroutineScope
import java.lang.ref.WeakReference

/** Deliberately off until the merchant, verifier and commercial authority are configured.
 * Keep both UI admission and the process SDK boundary tied to this same switch.
 */
internal data class CommercialActivationConfiguration(
    val purchasesEnabled: Boolean,
    val advertisingEnabled: Boolean,
    val accessEnforcementEnabled: Boolean,
    val billingDiagnosticsEnabled: Boolean = false
)

internal enum class CommercialActivationProfile(val configuration: CommercialActivationConfiguration) {
    DEVELOPMENT(CommercialActivationConfiguration(false, false, false)),
    BILLING_VALIDATION(CommercialActivationConfiguration(true, false, true, true)),
    PRODUCTION(CommercialActivationConfiguration(true, true, true))
}

internal object AndroidCommercialActivation {
    // Change explicitly for a controlled validation build; never ship validation diagnostics.
    val profile = CommercialActivationProfile.BILLING_VALIDATION
    val purchasesEnabled get() = profile.configuration.purchasesEnabled
    val advertisingEnabled get() = profile.configuration.advertisingEnabled
    val accessEnforcementEnabled get() = profile.configuration.accessEnforcementEnabled
    val billingDiagnosticsEnabled get() = profile.configuration.billingDiagnosticsEnabled
}

/** The Release app and its process-owned purchase coordinator share this one injected gate. */
internal object AndroidReleaseAdvertisingProcess {
    val foundation = AdvertisingFoundation()
}

/** The only Activity handle is weak and valid only for the matching resumed-host generation. */
internal class AndroidPurchaseHost internal constructor(
    val generation: Long,
    activity: Activity
) : LifetimePurchaseHost {
    internal val activity = WeakReference(activity)
}

internal class AndroidPurchaseHostRegistry {
    private var generation = 0L
    private var current: AndroidPurchaseHost? = null

    fun resumed(activity: Activity) {
        generation = nextGeneration(generation)
        current = AndroidPurchaseHost(generation, activity)
    }

    fun paused(activity: Activity) {
        if (current?.activity?.get() === activity) {
            generation = nextGeneration(generation)
            current = null
        }
    }

    fun destroyed(activity: Activity) = paused(activity)

    fun currentHost(): LifetimePurchaseHost? = current?.takeIf(::isCurrent)

    fun isCurrent(host: LifetimePurchaseHost): Boolean {
        val androidHost = host as? AndroidPurchaseHost ?: return false
        val activity = androidHost.activity.get() ?: return false
        return current === androidHost && androidHost.generation == generation &&
            !activity.isFinishing && !activity.isDestroyed
    }

    fun activityIfCurrent(host: LifetimePurchaseHost): Activity? {
        if (!isCurrent(host)) return null
        return (host as AndroidPurchaseHost).activity.get()
    }

    fun isCurrentActivity(activity: Activity): Boolean =
        current?.activity?.get() === activity && !activity.isFinishing && !activity.isDestroyed

    private fun nextGeneration(value: Long): Long = if (value == Long.MAX_VALUE) 1L else value + 1L
}

internal fun BillingSdkPurchaseRecord.toLifetimeRecord() = LifetimePurchaseRecord(
    purchaseToken = token,
    productIds = products.toList(),
    purchaseTimeMillis = purchaseTimeMillis,
    status = state,
    originalJson = originalJson,
    signature = signature,
    acknowledged = acknowledged
)

internal fun BillingSdkPurchaseUpdate.toLifetimeUpdate() = LifetimePurchaseUpdate(
    result = result,
    records = records.map { it.toLifetimeRecord() },
    failure = failure
)

/** Adapter between shared purchase contracts and the process-owned BillingClient manager. */
internal class AndroidLifetimePurchaseGateway(
    private val manager: AndroidBillingConnectionManager,
    private val hosts: AndroidPurchaseHostRegistry,
    private val purchaseAuthorizedNow: () -> Boolean = { false }
) : LifetimePurchaseGateway, GuardedPurchaseAcknowledgementGateway {
    override suspend fun queryOwnedPurchases(): LifetimeOwnedPurchaseQueryResult =
        when (val result = manager.queryOwnedPurchases()) {
            is BillingSdkOwnedPurchaseQueryResult.Observed -> LifetimeOwnedPurchaseQueryResult.Observed(
                result.records.map { it.toLifetimeRecord() }
            )
            is BillingSdkOwnedPurchaseQueryResult.Failed -> LifetimeOwnedPurchaseQueryResult.Failed(result.failure)
        }

    override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation) =
        manager.acknowledgePurchase(operation)

    override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation, isCurrent: suspend () -> Boolean) =
        manager.acknowledgePurchase(operation, isCurrent)

    override suspend fun queryLifetimeProduct(): LifetimeProductQueryResult = when (val result = manager.queryLifetimeProduct()) {
        is BillingSdkProductQueryResult.Available -> LifetimeProductQueryResult.Available(
            LifetimePurchaseProduct(
                productId = LIFETIME_PREMIUM_PRODUCT_ID,
                formattedPrice = result.offer.formattedPrice,
                currencyCode = result.offer.currencyCode,
                priceAmountMicros = result.offer.priceAmountMicros,
                offerHandle = result.offer.handle
            )
        )
        BillingSdkProductQueryResult.Unavailable -> LifetimeProductQueryResult.Unavailable
        BillingSdkProductQueryResult.BillingUnavailable -> LifetimeProductQueryResult.BillingUnavailable
        is BillingSdkProductQueryResult.Failed -> LifetimeProductQueryResult.Failed(result.failure)
        is BillingSdkProductQueryResult.Reported -> LifetimeProductQueryResult.Failed(LifetimePurchaseFailure("unexpected_query_result", true))
    }

    override fun isHostValid(host: LifetimePurchaseHost): Boolean = hosts.isCurrent(host)

    override suspend fun launch(host: LifetimePurchaseHost, offerHandle: String) =
        manager.launchLifetimePurchase(offerHandle, purchaseAuthorizedNow) { client ->
            hosts.activityIfCurrent(host)?.let { activity ->
                client.launchLifetimePurchase(activity, offerHandle)
            } ?: com.example.learndsandalgorithm.core.billing.LifetimePurchaseLaunchResult.REJECTED
        }

    override fun setPurchaseUpdateListener(listener: ((LifetimePurchaseUpdate) -> Unit)?) {
        manager.setPurchaseUpdateListener(listener?.let { sink ->
            { update -> sink(update.toLifetimeUpdate()) }
        })
    }
}

/** Binds a coordinator only to the app's authoritative AdvertisingFoundation gate. */
internal class AndroidBillingPurchaseOwner(
    private val manager: AndroidBillingConnectionManager,
    private val hosts: AndroidPurchaseHostRegistry,
    private val processScope: CoroutineScope,
    private val gatewayOverride: LifetimePurchaseGateway? = null,
    private val activeHostProvider: suspend () -> LifetimePurchaseHost? = { hosts.currentHost() }
) {
    private val lock = Any()
    private var boundGate: FullscreenGate? = null
    private var coordinatorValue: LifetimePurchaseCoordinator? = null

    fun bindAuthoritativeGate(gate: FullscreenGate): Boolean = synchronized(lock) {
        val existing = boundGate
        if (existing != null) return@synchronized existing === gate

        val gateway = gatewayOverride ?: AndroidLifetimePurchaseGateway(manager, hosts)
        coordinatorValue = LifetimePurchaseCoordinator(
            gateway = gateway,
            fullscreen = gate,
            processScope = processScope,
            activeHost = activeHostProvider
        )
        boundGate = gate
        true
    }

    fun coordinator(): LifetimePurchaseCoordinator? = synchronized(lock) { coordinatorValue }

    fun isBoundTo(gate: FullscreenGate): Boolean = synchronized(lock) { boundGate === gate }

    fun hostResumed(activity: Activity) = hosts.resumed(activity)
    fun hostPaused(activity: Activity) = hosts.paused(activity)
    fun hostDestroyed(activity: Activity) = hosts.destroyed(activity)
}
