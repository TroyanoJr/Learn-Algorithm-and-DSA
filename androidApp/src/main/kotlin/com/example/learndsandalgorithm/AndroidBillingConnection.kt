package com.example.learndsandalgorithm

import android.content.Context
import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.QueryPurchasesParams
import com.android.billingclient.api.Purchase
import com.example.learndsandalgorithm.core.billing.LifetimeAcknowledgementResult
import com.example.learndsandalgorithm.core.billing.PurchaseAcknowledgementOperation
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.GetBillingConfigParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.PurchasesUpdatedListener
import com.example.learndsandalgorithm.core.billing.BillingAvailability
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailure
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailureReason
import com.example.learndsandalgorithm.core.billing.BillingConnectionManager
import com.example.learndsandalgorithm.core.billing.BillingConnectionResult
import com.example.learndsandalgorithm.core.billing.BillingConnectionSnapshot
import com.example.learndsandalgorithm.core.billing.BillingConnectionState
import com.example.learndsandalgorithm.core.billing.ReactiveBillingEntitlementSource
import com.example.learndsandalgorithm.core.billing.DurablePurchaseRepository
import com.example.learndsandalgorithm.core.billing.PurchaseClock
import com.example.learndsandalgorithm.core.billing.PurchaseEntitlementCoordinator
import com.example.learndsandalgorithm.core.billing.PurchaseVerifier
import com.example.learndsandalgorithm.core.billing.PurchaseReconciliationCoordinator
import com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseFailure
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseLaunchResult
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseRecord
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseUpdate
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseUpdateResult
import com.example.learndsandalgorithm.core.billing.UnverifiedPurchaseStatus
import com.example.learndsandalgorithm.core.advertising.FullscreenGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.ArrayDeque
import java.util.UUID

internal interface BillingSdkListener {
    fun setupFinished(failure: BillingConnectionFailure?)
    fun serviceDisconnected()
}

internal data class BillingSdkProductOffer(
    val handle: String,
    val formattedPrice: String,
    val currencyCode: String,
    val priceAmountMicros: Long
)

internal const val BILLING_PRODUCT_QUERY_TIMEOUT_MILLIS = 10_000L

/** One current query owns the only retained ProductDetails offer; obsolete callbacks are ignored. */
internal class BillingProductOfferHandleStore<T> {
    private var generation = 0L
    private val offers = mutableMapOf<String, T>()

    @Synchronized
    fun beginQuery(): Long {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        offers.clear()
        return generation
    }

    @Synchronized
    fun invalidate() {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        offers.clear()
    }

    @Synchronized
    fun isCurrent(queryGeneration: Long): Boolean = generation == queryGeneration

    @Synchronized
    fun putIfCurrent(queryGeneration: Long, handle: String, value: T): Boolean {
        if (generation != queryGeneration) return false
        offers.clear()
        offers[handle] = value
        return true
    }

    @Synchronized
    fun get(handle: String): T? = offers[handle]

    @Synchronized
    fun size(): Int = offers.size
}

internal sealed interface BillingSdkProductQueryResult {
    data class Available(val offer: BillingSdkProductOffer) : BillingSdkProductQueryResult
    data object Unavailable : BillingSdkProductQueryResult
    data object BillingUnavailable : BillingSdkProductQueryResult
    data class Failed(val failure: LifetimePurchaseFailure) : BillingSdkProductQueryResult
    data class Reported(val result: BillingSdkProductQueryResult, val diagnostic: String) : BillingSdkProductQueryResult
}

internal data class BillingOfferCandidate(
    val token: String,
    val formattedPrice: String,
    val currencyCode: String,
    val amountMicros: Long,
    val isRental: Boolean,
    val isPreorder: Boolean
)

internal data class BillingProductCandidate(
    val productId: String,
    val productType: String,
    val offers: List<BillingOfferCandidate>
)

internal sealed interface BillingLifetimeProductSelection {
    data class Selected(val product: BillingProductCandidate, val offer: BillingOfferCandidate) : BillingLifetimeProductSelection
    data object Unavailable : BillingLifetimeProductSelection
    data class Failed(val failure: LifetimePurchaseFailure) : BillingLifetimeProductSelection
}

/** Only numeric SDK statuses, counts and fixed rejection categories enter this reference. */
internal fun billingProductDiagnostic(response: Int, unfetchedStatus: Int?, fetched: Int,
    offers: List<BillingOfferCandidate>, outcome: String): String {
    val reasons = offers.mapNotNull { offer -> when {
        offer.isRental -> "rental"
        offer.isPreorder -> "preorder"
        offer.token.isBlank() -> "blank_token"
        offer.formattedPrice.isBlank() -> "blank_price"
        offer.currencyCode.length != 3 || !offer.currencyCode.all { it in 'A'..'Z' } -> "currency"
        offer.amountMicros < 0 -> "amount"
        else -> null
    } }
    val eligible = offers.size - reasons.size
    val rejected = reasons.distinct().sorted().joinToString(",").ifEmpty { "none" }
    val safeOutcome = outcome.takeIf { it in setOf("available", "response_error", "unfetched", "no_product",
        "no_eligible_offer", "eligible_offer_ambiguous", "product_details_ambiguous") } ?: "other"
    return "response=$response fetch=${unfetchedStatus?.toString() ?: "none"} fetched=$fetched offers=${offers.size} eligible=$eligible reject=$rejected outcome=$safeOutcome"
}

/** Require exactly one eligible non-rental, non-preorder offer; ambiguity fails closed. */
internal fun selectLifetimePurchaseOffer(products: List<BillingProductCandidate>): BillingLifetimeProductSelection {
    val exact = products.filter {
        it.productId == LIFETIME_PREMIUM_PRODUCT_ID && it.productType == BillingClient.ProductType.INAPP
    }
    if (exact.isEmpty()) return BillingLifetimeProductSelection.Unavailable
    if (exact.size != 1) return BillingLifetimeProductSelection.Failed(LifetimePurchaseFailure("product_details_ambiguous", false))
    val eligible = exact.single().offers.filter { offer ->
        !offer.isRental && !offer.isPreorder && offer.token.isNotBlank() &&
            offer.formattedPrice.isNotBlank() && offer.currencyCode.length == 3 &&
            offer.currencyCode.all { it in 'A'..'Z' } && offer.amountMicros >= 0L
    }
    return when (eligible.size) {
        0 -> BillingLifetimeProductSelection.Unavailable
        1 -> BillingLifetimeProductSelection.Selected(exact.single(), eligible.single())
        else -> BillingLifetimeProductSelection.Failed(LifetimePurchaseFailure("eligible_offer_ambiguous", false))
    }
}

internal data class BillingSdkPurchaseRecord(
    val token: String,
    val products: List<String>,
    val purchaseTimeMillis: Long,
    val state: UnverifiedPurchaseStatus?,
    val originalJson: String? = null,
    val signature: String? = null,
    val acknowledged: Boolean? = null
) {
    override fun toString(): String = "BillingSdkPurchaseRecord(state=$state, acknowledged=$acknowledged)"
}

internal data class BillingSdkPurchaseUpdate(
    val result: LifetimePurchaseUpdateResult,
    val records: List<BillingSdkPurchaseRecord>,
    val failure: LifetimePurchaseFailure? = null
)

internal sealed interface BillingSdkOwnedPurchaseQueryResult {
    data class Observed(val records: List<BillingSdkPurchaseRecord>) : BillingSdkOwnedPurchaseQueryResult
    data class Failed(val failure: LifetimePurchaseFailure) : BillingSdkOwnedPurchaseQueryResult
}

/** Never filter invalid or unexpected purchases into an authoritative empty result. */
internal fun validateOwnedPurchaseResult(result: BillingSdkOwnedPurchaseQueryResult): BillingSdkOwnedPurchaseQueryResult {
    if (result !is BillingSdkOwnedPurchaseQueryResult.Observed) return result
    val records = result.records.map { it.copy(products = it.products.toList()) }
    if (records.any {
            it.token.isBlank() || it.products != listOf(LIFETIME_PREMIUM_PRODUCT_ID) ||
                it.purchaseTimeMillis < 0L || it.state == null || it.originalJson.isNullOrBlank() ||
                it.signature.isNullOrBlank() || it.acknowledged == null
        } || records.map { it.token }.toSet().size != records.size
    ) return BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("owned_query_invalid_evidence", true))
    return BillingSdkOwnedPurchaseQueryResult.Observed(records)
}

private fun Purchase.toSdkPurchaseRecord() = BillingSdkPurchaseRecord(
    token = purchaseToken,
    products = products.toList(),
    purchaseTimeMillis = purchaseTime,
    state = when (purchaseState) {
        Purchase.PurchaseState.PENDING -> UnverifiedPurchaseStatus.PENDING
        Purchase.PurchaseState.PURCHASED -> UnverifiedPurchaseStatus.PURCHASED
        else -> null
    },
    originalJson = originalJson,
    signature = signature,
    acknowledged = isAcknowledged
)

internal interface BillingSdkClient {
    val sdkIdentity: Any
    fun startConnection(listener: BillingSdkListener)
    fun queryLifetimeProduct(callback: (BillingSdkProductQueryResult) -> Unit)
    fun queryOwnedPurchases(callback: (BillingSdkOwnedPurchaseQueryResult) -> Unit)
    fun acknowledgePurchase(token: String, callback: (LifetimeAcknowledgementResult) -> Unit)
    fun invalidateLifetimeProductOffer()
    fun launchLifetimePurchase(activity: Activity, offerHandle: String): LifetimePurchaseLaunchResult
    fun endConnection()
}

internal fun interface BillingSdkClientFactory {
    fun create(onPurchaseUpdate: (sdkIdentity: Any, update: BillingSdkPurchaseUpdate) -> Unit): BillingSdkClient
}

internal fun interface BillingTimeoutCancellation {
    fun cancel()
}

internal fun interface BillingTimeoutScheduler {
    fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation
}

/** SDK boundary used by the process manager; callbacks contain only setup and connection facts. */
internal class AndroidBillingSdkClientFactory(context: Context) : BillingSdkClientFactory {
    private val applicationContext = context.applicationContext

    override fun create(onPurchaseUpdate: (sdkIdentity: Any, update: BillingSdkPurchaseUpdate) -> Unit): BillingSdkClient {
        val sdkIdentity = Any()
        val offerHandles = BillingProductOfferHandleStore<Pair<ProductDetails, String>>()
        val client = BillingClient.newBuilder(applicationContext)
            .setListener(PurchasesUpdatedListener { result, purchases ->
                val records = purchases.orEmpty().map { it.toSdkPurchaseRecord() }
                onPurchaseUpdate(sdkIdentity, BillingSdkPurchaseUpdate(
                    result = result.toLifetimePurchaseResult(),
                    records = records,
                    failure = if (result.responseCode == BillingClient.BillingResponseCode.OK ||
                        result.responseCode == BillingClient.BillingResponseCode.USER_CANCELED ||
                        result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED
                    ) null else LifetimePurchaseFailure(
                        "billing_response_${result.responseCode}",
                        result.responseCode != BillingClient.BillingResponseCode.DEVELOPER_ERROR
                    )
                ))
            })
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .build()

        return object : BillingSdkClient {
            override val sdkIdentity: Any = sdkIdentity

            override fun startConnection(listener: BillingSdkListener) {
                offerHandles.invalidate()
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: com.android.billingclient.api.BillingResult) {
                        if (AndroidCommercialActivation.billingDiagnosticsEnabled) {
                            android.util.Log.i("LearnDSBilling", "setup: response=${billingResult.responseCode}, message=${billingResult.debugMessage}")
                        }
                        val failure = if (
                            billingResult.responseCode == BillingClient.BillingResponseCode.OK
                        ) null else failureForResponse(billingResult.responseCode)
                        if (failure == null && AndroidCommercialActivation.billingDiagnosticsEnabled) {
                            try {
                                client.getBillingConfigAsync(GetBillingConfigParams.newBuilder().build()) { result, config ->
                                    try {
                                        if (AndroidCommercialActivation.billingDiagnosticsEnabled) {
                                            val configAvailable = result.responseCode == BillingClient.BillingResponseCode.OK && config != null
                                            // For local validation only, inspect config.countryCode at this breakpoint when configAvailable is true.
                                            android.util.Log.i("LearnDSBilling", "config: response=${result.responseCode}, message=${result.debugMessage}, available=$configAvailable")
                                        }
                                    } catch (_: Exception) { /* Diagnostics must not affect Billing callbacks. */ }
                                }
                            } catch (_: Exception) { /* Setup delivery must not depend on diagnostics. */ }
                        }
                        listener.setupFinished(failure)
                    }

                    override fun onBillingServiceDisconnected() {
                        listener.serviceDisconnected()
                    }
                })
            }

            override fun queryOwnedPurchases(callback: (BillingSdkOwnedPurchaseQueryResult) -> Unit) {
                val params = QueryPurchasesParams.newBuilder()
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
                client.queryPurchasesAsync(params) { result, purchases ->
                    if (AndroidCommercialActivation.billingDiagnosticsEnabled) {
                        android.util.Log.i("LearnDSBilling", "owned: response=${result.responseCode}, message=${result.debugMessage}")
                    }
                    val response = if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        try {
                            // Preserve every record; a malformed record invalidates the whole enumeration.
                            validateOwnedPurchaseResult(BillingSdkOwnedPurchaseQueryResult.Observed(
                                purchases.map { it.toSdkPurchaseRecord() }
                            ))
                        } catch (_: Exception) {
                            BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("owned_query_invalid_evidence", true))
                        }
                    } else BillingSdkOwnedPurchaseQueryResult.Failed(
                        LifetimePurchaseFailure("owned_query_${result.responseCode}",
                            result.responseCode != BillingClient.BillingResponseCode.DEVELOPER_ERROR)
                    )
                    callback(response)
                }
            }

            override fun acknowledgePurchase(token: String, callback: (LifetimeAcknowledgementResult) -> Unit) {
                val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(token).build()
                client.acknowledgePurchase(params) { result ->
                    callback(if (result.responseCode == BillingClient.BillingResponseCode.OK)
                        LifetimeAcknowledgementResult.Acknowledged
                    else LifetimeAcknowledgementResult.Failed(
                        LifetimePurchaseFailure("acknowledgement_${result.responseCode}",
                            result.responseCode != BillingClient.BillingResponseCode.DEVELOPER_ERROR)
                    ))
                }
            }

            override fun queryLifetimeProduct(callback: (BillingSdkProductQueryResult) -> Unit) {
                val queryGeneration = offerHandles.beginQuery()
                val product = QueryProductDetailsParams.Product.newBuilder()
                    .setProductId(LIFETIME_PREMIUM_PRODUCT_ID)
                    .setProductType(BillingClient.ProductType.INAPP)
                    .build()
                val params = QueryProductDetailsParams.newBuilder()
                    .setProductList(listOf(product))
                    .build()
                if (AndroidCommercialActivation.billingDiagnosticsEnabled) {
                    try {
                        val feature = client.isFeatureSupported(BillingClient.FeatureType.PRODUCT_DETAILS)
                        android.util.Log.i("LearnDSBilling", "product preflight: ready=${client.isReady}, connectionState=${client.connectionState}, featureResponse=${feature.responseCode}, featureMessage=${feature.debugMessage}")
                    } catch (_: Exception) { /* Continue the original product query. */ }
                }
                client.queryProductDetailsAsync(params) { result, detailsResult ->
                    if (AndroidCommercialActivation.billingDiagnosticsEnabled) {
                        try {
                            val fetched = detailsResult.productDetailsList.joinToString(prefix = "[", postfix = "]") {
                                "{id=${it.productId}, type=${it.productType}}"
                            }
                            val unfetched = detailsResult.unfetchedProductList.joinToString(prefix = "[", postfix = "]") {
                                "{id=${it.productId}, type=${it.productType}, status=${it.statusCode}}"
                            }
                            android.util.Log.i("LearnDSBilling", "product: response=${result.responseCode}, message=${result.debugMessage}, fetched=$fetched, unfetched=$unfetched")
                        } catch (_: Exception) { /* Continue the original product callback. */ }
                    }
                    if (!offerHandles.isCurrent(queryGeneration)) return@queryProductDetailsAsync
                    val fetched = detailsResult.productDetailsList
                    val unfetched = detailsResult.unfetchedProductList.firstOrNull {
                        it.productId == LIFETIME_PREMIUM_PRODUCT_ID && it.productType == BillingClient.ProductType.INAPP
                    }
                    val candidates = fetched.map { details ->
                        val offers = details.oneTimePurchaseOfferDetailsList ?: listOfNotNull(details.oneTimePurchaseOfferDetails)
                        BillingProductCandidate(details.productId, details.productType, offers.map { offer ->
                            BillingOfferCandidate(offer.offerToken.orEmpty(), offer.formattedPrice,
                                offer.priceCurrencyCode, offer.priceAmountMicros,
                                offer.rentalDetails != null, offer.preorderDetails != null)
                        })
                    }
                    val allOffers = candidates.flatMap { it.offers }
                    fun report(value: BillingSdkProductQueryResult, outcome: String) {
                        callback(BillingSdkProductQueryResult.Reported(value,
                            billingProductDiagnostic(result.responseCode, unfetched?.statusCode, fetched.size, allOffers, outcome)))
                    }
                    if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                        report(if (result.responseCode == BillingClient.BillingResponseCode.SERVICE_DISCONNECTED ||
                            result.responseCode == BillingClient.BillingResponseCode.BILLING_UNAVAILABLE)
                            BillingSdkProductQueryResult.BillingUnavailable else BillingSdkProductQueryResult.Failed(
                                LifetimePurchaseFailure("product_query_${result.responseCode}",
                                    result.responseCode != BillingClient.BillingResponseCode.DEVELOPER_ERROR)), "response_error")
                        return@queryProductDetailsAsync
                    }
                    if (unfetched != null) {
                        report(BillingSdkProductQueryResult.Unavailable, "unfetched")
                        return@queryProductDetailsAsync
                    }
                    val selected = when (val selection = selectLifetimePurchaseOffer(candidates)) {
                        BillingLifetimeProductSelection.Unavailable -> {
                            report(BillingSdkProductQueryResult.Unavailable, if (fetched.isEmpty()) "no_product" else "no_eligible_offer")
                            return@queryProductDetailsAsync
                        }
                        is BillingLifetimeProductSelection.Failed -> {
                            report(BillingSdkProductQueryResult.Failed(selection.failure), selection.failure.code)
                            return@queryProductDetailsAsync
                        }
                        is BillingLifetimeProductSelection.Selected -> selection
                    }
                    val details = fetched.single {
                        it.productId == selected.product.productId && it.productType == selected.product.productType
                    }
                    val offer = selected.offer
                    val handle = UUID.randomUUID().toString()
                    if (!offerHandles.putIfCurrent(queryGeneration, handle, details to offer.token)) return@queryProductDetailsAsync
                    report(BillingSdkProductQueryResult.Available(BillingSdkProductOffer(
                        handle, offer.formattedPrice, offer.currencyCode, offer.amountMicros)), "available")
                }
            }

            override fun launchLifetimePurchase(activity: Activity, offerHandle: String): LifetimePurchaseLaunchResult {
                val (details, offerToken) = offerHandles.get(offerHandle)
                    ?: return LifetimePurchaseLaunchResult.REJECTED
                val productDetails = BillingFlowParams.ProductDetailsParams.newBuilder()
                    .setProductDetails(details)
                    .setOfferToken(offerToken)
                    .build()
                val params = BillingFlowParams.newBuilder()
                    .setProductDetailsParamsList(listOf(productDetails))
                    .build()
                return client.launchBillingFlow(activity, params).toLifetimePurchaseLaunchResult()
            }

            override fun invalidateLifetimeProductOffer() {
                offerHandles.invalidate()
            }

            override fun endConnection() {
                offerHandles.invalidate()
                client.endConnection()
            }
        }
    }

    private fun com.android.billingclient.api.BillingResult.toLifetimePurchaseResult(): LifetimePurchaseUpdateResult = when (responseCode) {
        BillingClient.BillingResponseCode.OK -> LifetimePurchaseUpdateResult.OK
        BillingClient.BillingResponseCode.USER_CANCELED -> LifetimePurchaseUpdateResult.USER_CANCELLED
        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> LifetimePurchaseUpdateResult.ITEM_ALREADY_OWNED
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> LifetimePurchaseUpdateResult.BILLING_UNAVAILABLE
        BillingClient.BillingResponseCode.ERROR,
        BillingClient.BillingResponseCode.NETWORK_ERROR,
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> LifetimePurchaseUpdateResult.ERROR
        else -> LifetimePurchaseUpdateResult.UNKNOWN
    }

    private fun com.android.billingclient.api.BillingResult.toLifetimePurchaseLaunchResult(): LifetimePurchaseLaunchResult = when (responseCode) {
        BillingClient.BillingResponseCode.OK -> LifetimePurchaseLaunchResult.FLOW_STARTED
        BillingClient.BillingResponseCode.USER_CANCELED -> LifetimePurchaseLaunchResult.USER_CANCELLED
        BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> LifetimePurchaseLaunchResult.ITEM_ALREADY_OWNED
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE,
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE
        BillingClient.BillingResponseCode.ERROR,
        BillingClient.BillingResponseCode.NETWORK_ERROR,
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE -> LifetimePurchaseLaunchResult.UNKNOWN
        else -> LifetimePurchaseLaunchResult.REJECTED
    }

    private fun failureForResponse(responseCode: Int): BillingConnectionFailure = when (responseCode) {
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> BillingConnectionFailure(
            BillingConnectionFailureReason.SERVICE_DISCONNECTED,
            recoverable = true
        )
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> BillingConnectionFailure(
            BillingConnectionFailureReason.PLAY_STORE_UNAVAILABLE,
            recoverable = true
        )
        BillingClient.BillingResponseCode.NETWORK_ERROR -> BillingConnectionFailure(
            BillingConnectionFailureReason.NETWORK_UNAVAILABLE,
            recoverable = true
        )
        BillingClient.BillingResponseCode.ERROR -> BillingConnectionFailure(
            BillingConnectionFailureReason.UNKNOWN,
            recoverable = true
        )
        else -> BillingConnectionFailure(
            BillingConnectionFailureReason.UNKNOWN,
            recoverable = false
        )
    }
}

internal class HandlerBillingTimeoutScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper())
) : BillingTimeoutScheduler {
    override fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation {
        val runnable = Runnable(action)
        check(handler.postDelayed(runnable, delayMillis)) {
            "Billing timeout scheduling was rejected"
        }
        return BillingTimeoutCancellation { handler.removeCallbacks(runnable) }
    }
}

/**
 * Process-owned, caller-reconnected manager. All state transitions and SDK calls run on the
 * supplied dispatcher; waiting for setup never holds a lock or blocks that dispatcher.
 */
internal class AndroidBillingConnectionManager(
    private val clientFactory: BillingSdkClientFactory,
    private val dispatcher: CoroutineDispatcher,
    private val timeoutScheduler: BillingTimeoutScheduler,
    private val setupTimeoutMillis: Long = 15_000L,
    private val productQueryTimeoutMillis: Long = BILLING_PRODUCT_QUERY_TIMEOUT_MILLIS,
    private val recoveryOperationTimeoutMillis: Long = 15_000L
) : BillingConnectionManager {
    private data class Attempt(
        val generation: Long,
        val client: BillingSdkClient,
        val result: CompletableDeferred<BillingConnectionResult>,
        var timeout: BillingTimeoutCancellation? = null
    )

    private data class ProductQuery(
        val generation: Long,
        val client: BillingSdkClient,
        val result: CompletableDeferred<BillingSdkProductQueryResult>,
        var timeout: BillingTimeoutCancellation? = null
    )

    private class RecoveryRequest<T>(
        val generation: Long,
        val client: BillingSdkClient,
        val key: PurchaseAcknowledgementOperation?,
        val result: CompletableDeferred<T> = CompletableDeferred(),
        var timeout: BillingTimeoutCancellation? = null
    )

    private class RecoverySlot<T>(val failed: (String) -> T) {
        var current: RecoveryRequest<T>? = null
    }

    private val ownedQuerySlot = RecoverySlot<BillingSdkOwnedPurchaseQueryResult> {
        BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure(it, true))
    }
    private val acknowledgementSlot = RecoverySlot<LifetimeAcknowledgementResult> {
        LifetimeAcknowledgementResult.Failed(LifetimePurchaseFailure(it, true))
    }

    private data class CachedLifetimeOffer(
        val generation: Long,
        val client: BillingSdkClient,
        val offer: BillingSdkProductOffer
    )

    private data class QueuedEvent(
        val action: () -> Unit,
        val rejected: (Throwable) -> Unit
    )

    private val processJob = SupervisorJob()
    private val processScope = CoroutineScope(processJob + dispatcher)
    private val mutableSnapshot = MutableStateFlow(
        BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null)
    )
    override val snapshot: StateFlow<BillingConnectionSnapshot> = mutableSnapshot.asStateFlow()
    private val mutableProductDiagnostic = MutableStateFlow<String?>(null)
    val productDiagnostic: StateFlow<String?> = mutableProductDiagnostic.asStateFlow()

    private val eventLock = Any()
    private val events = ArrayDeque<QueuedEvent>()
    private var drainingEvents = false

    private var generation = 0L
    private var client: BillingSdkClient? = null
    private var uncertainTeardownClient: BillingSdkClient? = null
    private var activeAttempt: Attempt? = null
    private var pendingProductQuery: ProductQuery? = null
    private var cachedLifetimeOffer: CachedLifetimeOffer? = null
    @Volatile private var purchaseUpdateListener: ((BillingSdkPurchaseUpdate) -> Unit)? = null
    @Volatile private var recoveryObserver: BillingPurchaseRecoveryObserver? = null
    private var recoveryIngressEpoch = 0L

    init {
        require(setupTimeoutMillis > 0L)
        require(productQueryTimeoutMillis > 0L)
        require(recoveryOperationTimeoutMillis > 0L)
        processJob.invokeOnCompletion { cause ->
            if (cause != null) rejectQueuedEvents(cause)
        }
    }

    override suspend fun connect(): BillingConnectionResult {
        val request = CompletableDeferred<CompletableDeferred<BillingConnectionResult>>()
        enqueue({
            try {
                request.complete(beginOrJoinAttempt())
            } catch (cancelled: CancellationException) {
                resetAfterCancellation(cancelled)
                request.completeExceptionally(cancelled)
            } catch (failure: Exception) {
                val attempt = activeAttempt
                if (attempt != null) {
                    terminateAttempt(
                        attempt,
                        failure as? CancellationException,
                        unknownRecoverableFailure(),
                        operationFailure = failure.takeUnless { it is CancellationException }
                    )
                    request.complete(attempt.result)
                } else if (failure is CancellationException) {
                    publishDisconnected()
                    request.completeExceptionally(failure)
                } else {
                    publishFailure(unknownRecoverableFailure())
                    request.complete(completed(BillingConnectionResult.FAILED))
                }
            }
        }, onRejected = { cause -> request.completeExceptionally(cause) })
        // The request and attempt are owned by processScope, never by this caller's Job.
        return request.await().await()
    }

    private fun beginOrJoinAttempt(): CompletableDeferred<BillingConnectionResult> {
        if (uncertainTeardownClient != null) {
            publishFailure(uncertainTeardownFailure())
            return completed(BillingConnectionResult.UNAVAILABLE)
        }
        if (mutableSnapshot.value.state == BillingConnectionState.CONNECTED) {
            return completed(BillingConnectionResult.ALREADY_CONNECTED)
        }
        activeAttempt?.let { return it.result }

        val currentClient = client ?: try {
            clientFactory.create(::receivePurchaseUpdate).also { client = it }
        } catch (cancelled: CancellationException) {
            publishDisconnected()
            return completedExceptionally(cancelled)
        } catch (_: Exception) {
            publishFailure(unknownRecoverableFailure())
            return completed(BillingConnectionResult.FAILED)
        }

        val attempt = Attempt(nextGeneration(), currentClient, CompletableDeferred())
        invalidatePurchaseOperations()
        activeAttempt = attempt
        publishConnecting()

        try {
            attempt.timeout = timeoutScheduler.schedule(setupTimeoutMillis) {
                enqueue(action = { finishTimedOutAttempt(attempt) })
            }
        } catch (cancelled: CancellationException) {
            terminateAttempt(attempt, cancelled, unknownRecoverableFailure())
            return attempt.result
        } catch (_: Exception) {
            terminateAttempt(attempt, null, unknownRecoverableFailure())
            return attempt.result
        }

        try {
            currentClient.startConnection(object : BillingSdkListener {
                override fun setupFinished(failure: BillingConnectionFailure?) {
                    enqueue(action = { finishSetup(attempt, failure) })
                }

                override fun serviceDisconnected() {
                    enqueue(action = { finishServiceDisconnection(attempt) })
                }
            })
        } catch (cancelled: CancellationException) {
            terminateAttempt(attempt, cancelled, unknownRecoverableFailure())
        } catch (_: Exception) {
            terminateAttempt(attempt, null, unknownRecoverableFailure())
        }
        return attempt.result
    }

    private fun finishSetup(attempt: Attempt, failure: BillingConnectionFailure?) {
        if (!isCurrent(attempt)) return

        val timeoutFailure = cancelTimeout(attempt)
        if (timeoutFailure != null) {
            terminateAttempt(
                attempt,
                timeoutFailure as? CancellationException,
                unknownRecoverableFailure(),
                operationFailure = timeoutFailure
            )
            return
        }
        if (failure != null) {
            terminateAttempt(attempt, null, failure)
            return
        }

        activeAttempt = null
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.CONNECTED,
            BillingAvailability.AVAILABLE,
            null
        )
        attempt.result.complete(BillingConnectionResult.CONNECTED)
    }

    private fun finishTimedOutAttempt(attempt: Attempt) {
        if (!isCurrent(attempt)) return

        attempt.timeout = null
        terminateAttempt(attempt, null, unknownRecoverableFailure())
    }

    private fun finishServiceDisconnection(attempt: Attempt) {
        if (generation != attempt.generation || client !== attempt.client) return

        val pending = activeAttempt
        if (pending != null && pending !== attempt) return
        activeAttempt = null
        nextGeneration()
        invalidatePurchaseOperations()
        val timeoutFailure = pending?.let(::cancelTimeout)
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.DISCONNECTED,
            BillingAvailability.UNAVAILABLE,
            BillingConnectionFailure(
                BillingConnectionFailureReason.SERVICE_DISCONNECTED,
                recoverable = true
            )
        )
        when (timeoutFailure) {
            is Exception -> pending?.result?.completeExceptionally(timeoutFailure)
            else -> pending?.result?.complete(BillingConnectionResult.UNAVAILABLE)
        }
        // Keep this client open; the next explicit connect request starts a fresh attempt on it.
    }

    private fun isCurrent(attempt: Attempt): Boolean =
        generation == attempt.generation && activeAttempt === attempt && client === attempt.client

    override suspend fun disconnect() {
        val finished = CompletableDeferred<Unit>()
        enqueue({
            nextGeneration()
            if (uncertainTeardownClient != null) {
                publishFailure(uncertainTeardownFailure())
                finished.completeExceptionally(
                    IllegalStateException("BillingClient teardown remains uncertain until process restart")
                )
                return@enqueue
            }
            val attempt = activeAttempt
            activeAttempt = null
            invalidatePurchaseOperations()
            val timeoutFailure = attempt?.let(::cancelTimeout)
            val oldClient = client
            client = null
            val teardownFailure = endClient(oldClient)
            if (teardownFailure == null) publishDisconnected()
            else publishFailure(uncertainTeardownFailure())
            attempt?.result?.complete(BillingConnectionResult.UNAVAILABLE)
            val terminalFailure = sequenceOf(timeoutFailure, teardownFailure)
                .filterNotNull()
                .firstOrNull { it is CancellationException }
                ?: timeoutFailure
                ?: teardownFailure
            when (val failure = terminalFailure) {
                is CancellationException -> finished.completeExceptionally(failure)
                is Exception -> finished.completeExceptionally(failure)
                else -> finished.complete(Unit)
            }
        }, onRejected = { cause -> finished.completeExceptionally(cause) })
        withContext(NonCancellable) { finished.await() }
    }

    private fun terminateAttempt(
        attempt: Attempt,
        cancellation: CancellationException?,
        failure: BillingConnectionFailure,
        operationFailure: Exception? = null
    ) {
        if (!isCurrent(attempt)) {
            return
        }
        activeAttempt = null
        nextGeneration()
        invalidatePurchaseOperations()
        val timeoutFailure = cancelTimeout(attempt)
        val oldClient = client
        if (oldClient === attempt.client) client = null
        val teardownFailure = endClient(oldClient)
        val fatalCancellation = cancellation
            ?: operationFailure as? CancellationException
            ?: timeoutFailure as? CancellationException
            ?: teardownFailure as? CancellationException
        if (teardownFailure != null) {
            publishFailure(uncertainTeardownFailure())
            if (fatalCancellation != null) attempt.result.completeExceptionally(fatalCancellation)
            else attempt.result.completeExceptionally(teardownFailure)
        } else if (fatalCancellation != null) {
            publishDisconnected()
            attempt.result.completeExceptionally(fatalCancellation)
        } else {
            publishFailure(failure)
            val terminalFailure = operationFailure ?: timeoutFailure ?: teardownFailure
            if (terminalFailure != null) attempt.result.completeExceptionally(terminalFailure)
            else attempt.result.complete(BillingConnectionResult.FAILED)
        }
    }

    private fun cancelTimeout(attempt: Attempt): Exception? {
        val timeout = attempt.timeout ?: return null
        attempt.timeout = null
        return try {
            timeout.cancel()
            null
        } catch (failure: Exception) {
            failure
        }
    }

    private fun endClient(value: BillingSdkClient?): Exception? {
        if (value == null) return null
        return try {
            value.endConnection()
            null
        } catch (failure: Exception) {
            // Keep ownership and fail closed; there is no safe retry/closure proof in this adapter.
            uncertainTeardownClient = value
            failure
        }
    }

    private fun uncertainTeardownFailure() = BillingConnectionFailure(
        BillingConnectionFailureReason.UNKNOWN,
        recoverable = false
    )

    private fun publishDisconnected() {
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.DISCONNECTED,
            BillingAvailability.UNKNOWN,
            null
        )
    }

    private fun publishConnecting() {
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.CONNECTING,
            BillingAvailability.UNKNOWN,
            null
        )
    }

    private fun publishFailure(failure: BillingConnectionFailure) {
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.FAILED,
            BillingAvailability.UNAVAILABLE,
            failure
        )
    }

    private fun enqueue(
        action: () -> Unit,
        onRejected: (Throwable) -> Unit = {}
    ) {
        val shouldDrain = synchronized(eventLock) {
            events.addLast(QueuedEvent(action, onRejected))
            if (drainingEvents) false else {
                drainingEvents = true
                true
            }
        }
        if (shouldDrain) {
            try {
                if (!processJob.isActive) {
                    rejectQueuedEvents(CancellationException("Billing event scope is cancelled"))
                    return
                }
                val context = processScope.coroutineContext
                val drain = Runnable {
                    if (processJob.isActive) {
                        drainEvents()
                    } else {
                        rejectQueuedEvents(CancellationException("Billing event scope is cancelled"))
                    }
                }
                if (dispatcher.isDispatchNeeded(context)) dispatcher.dispatch(context, drain)
                else drain.run()
            } catch (cause: Throwable) {
                rejectQueuedEvents(cause)
            }
        }
    }

    private fun drainEvents() {
        while (true) {
            val event = synchronized(eventLock) {
                if (events.isEmpty()) {
                    drainingEvents = false
                    null
                } else events.removeFirst()
            } ?: return
            try {
                event.action()
            } catch (cancelled: CancellationException) {
                try { event.rejected(cancelled) } catch (_: Exception) { }
                recoverUnexpectedEventFailure(cancelled)
            } catch (failure: Exception) {
                try { event.rejected(failure) } catch (_: Exception) { }
                recoverUnexpectedEventFailure(failure)
            }
        }
    }

    private fun rejectQueuedEvents(cause: Throwable) {
        val rejected = synchronized(eventLock) {
            drainingEvents = false
            buildList {
                while (events.isNotEmpty()) add(events.removeFirst())
            }
        }
        rejected.forEach { event ->
            try { event.rejected(cause) } catch (_: Exception) { }
        }
    }

    private fun recoverUnexpectedEventFailure(failure: Exception) {
        val attempt = activeAttempt ?: return
        terminateAttempt(
            attempt,
            failure as? CancellationException,
            unknownRecoverableFailure()
        )
    }

    private fun resetAfterCancellation(cause: CancellationException) {
        val attempt = activeAttempt
        if (attempt != null) terminateAttempt(attempt, cause, unknownRecoverableFailure())
        else publishDisconnected()
    }

    private fun unknownRecoverableFailure() = BillingConnectionFailure(
        BillingConnectionFailureReason.UNKNOWN,
        recoverable = true
    )

    internal fun setPurchaseUpdateListener(listener: ((BillingSdkPurchaseUpdate) -> Unit)?) {
        purchaseUpdateListener = listener
    }

    /** Install once, before connection. Presentation binding cannot replace durable ingress. */
    @Synchronized
    internal fun installRecoveryObserver(observer: BillingPurchaseRecoveryObserver): Boolean {
        val current = recoveryObserver
        if (current != null) return current === observer
        recoveryObserver = observer
        return true
    }

    private fun receivePurchaseUpdate(sdkIdentity: Any, update: BillingSdkPurchaseUpdate) {
        enqueue(action = {
            if (client?.sdkIdentity !== sdkIdentity) return@enqueue
            recoveryIngressEpoch++
            val exact = update.copy(records = update.records.map { it.copy(products = it.products.toList()) })
            val presentation = purchaseUpdateListener
            val recovery = recoveryObserver
            if (recovery == null) presentation?.invoke(exact)
            else recovery.onPurchaseUpdate(exact) {
                // Already accepted on the current-client queue; deliver the original captured listener
                // only after the independent retention attempt. Never correlate it to a later launch.
                enqueue(action = { presentation?.invoke(exact) })
            }
        })
    }

    private fun invalidatePurchaseOperations() {
        invalidateRecoverySlot(ownedQuerySlot)
        invalidateRecoverySlot(acknowledgementSlot)
        cachedLifetimeOffer = null
        val pending = pendingProductQuery
        if (pending == null) client?.invalidateLifetimeProductOffer()
        else settleProductQuery(pending, BillingSdkProductQueryResult.BillingUnavailable)
    }

    /** Called only on the serialized manager queue. Exact identity prevents stale callbacks settling newer queries. */
    private fun settleProductQuery(
        query: ProductQuery,
        result: BillingSdkProductQueryResult,
        invalidateSdkOffer: Boolean = false
    ) {
        if (pendingProductQuery !== query) return
        pendingProductQuery = null
        query.timeout?.let { timeout ->
            query.timeout = null
            try {
                timeout.cancel()
            } catch (_: Exception) {
                // A fired stale timeout is harmless after the exact query identity is cleared.
            }
        }
        val isCurrent = generation == query.generation &&
            client === query.client &&
            mutableSnapshot.value.state == BillingConnectionState.CONNECTED
        if (!isCurrent) {
            query.client.invalidateLifetimeProductOffer()
            cachedLifetimeOffer = null
            mutableProductDiagnostic.value = "outcome=connection_changed state=${mutableSnapshot.value.state}"
            query.result.complete(BillingSdkProductQueryResult.BillingUnavailable)
            return
        }
        val resolved = if (result is BillingSdkProductQueryResult.Reported) result.result else result
        mutableProductDiagnostic.value = if (result is BillingSdkProductQueryResult.Reported) result.diagnostic else when (resolved) {
            is BillingSdkProductQueryResult.Failed -> "outcome=${resolved.failure.code}"
            BillingSdkProductQueryResult.BillingUnavailable -> "outcome=connection_unavailable"
            BillingSdkProductQueryResult.Unavailable -> "outcome=unavailable"
            is BillingSdkProductQueryResult.Available -> "outcome=available"
            is BillingSdkProductQueryResult.Reported -> "outcome=invalid_result"
        }
        if (invalidateSdkOffer || resolved !is BillingSdkProductQueryResult.Available) {
            query.client.invalidateLifetimeProductOffer()
        }
        cachedLifetimeOffer = (resolved as? BillingSdkProductQueryResult.Available)
            ?.let { CachedLifetimeOffer(query.generation, query.client, it.offer) }
        query.result.complete(resolved)
    }

    private fun failUnprocessedProductQuery(query: ProductQuery, cause: Throwable, code: String) {
        // Rejected dispatch may run outside the manager queue and belong to an older query.
        // Never invalidate the newer SDK offer from here. A new query invalidates it on the queue.
        query.timeout?.let { timeout ->
            query.timeout = null
            try { timeout.cancel() } catch (_: Exception) { }
        }
        if (cause is CancellationException) query.result.completeExceptionally(cause)
        else query.result.complete(
            BillingSdkProductQueryResult.Failed(LifetimePurchaseFailure(code, true))
        )
    }

    internal suspend fun queryLifetimeProduct(): BillingSdkProductQueryResult {
        val request = CompletableDeferred<CompletableDeferred<BillingSdkProductQueryResult>>()
        var createdQuery: ProductQuery? = null
        enqueue({
            val current = client
            if (current == null || mutableSnapshot.value.state != BillingConnectionState.CONNECTED || uncertainTeardownClient != null) {
                mutableProductDiagnostic.value = "outcome=connection_unavailable state=${mutableSnapshot.value.state} reason=${mutableSnapshot.value.failure?.reason ?: "none"}"
                request.complete(CompletableDeferred(BillingSdkProductQueryResult.BillingUnavailable))
                return@enqueue
            }
            pendingProductQuery?.takeIf { it.result.isCompleted }?.let {
                pendingProductQuery = null
            }
            pendingProductQuery?.let {
                request.complete(it.result)
                return@enqueue
            }
            cachedLifetimeOffer = null
            mutableProductDiagnostic.value = "outcome=loading"
            current.invalidateLifetimeProductOffer()
            val query = ProductQuery(generation, current, CompletableDeferred())
            pendingProductQuery = query
            createdQuery = query
            request.complete(query.result)
            try {
                query.timeout = timeoutScheduler.schedule(productQueryTimeoutMillis) {
                    enqueue({
                        settleProductQuery(
                            query,
                            BillingSdkProductQueryResult.Failed(
                                LifetimePurchaseFailure("product_query_timeout", true)
                            ),
                            invalidateSdkOffer = true
                        )
                    }, onRejected = { cause ->
                        failUnprocessedProductQuery(query, cause, "product_query_timeout_dispatch_failed")
                    })
                }
            } catch (cancelled: CancellationException) {
                pendingProductQuery = null
                cachedLifetimeOffer = null
                query.result.completeExceptionally(cancelled)
                return@enqueue
            } catch (_: Exception) {
                settleProductQuery(
                    query,
                    BillingSdkProductQueryResult.Failed(
                        LifetimePurchaseFailure("product_query_timeout_schedule_failed", true)
                    )
                )
                return@enqueue
            }
            try {
                current.queryLifetimeProduct { result ->
                    enqueue({
                        settleProductQuery(query, result)
                    }, onRejected = { cause ->
                        failUnprocessedProductQuery(query, cause, "product_query_callback_dispatch_failed")
                    })
                }
            } catch (cancelled: CancellationException) {
                if (pendingProductQuery === query) {
                    pendingProductQuery = null
                    cachedLifetimeOffer = null
                    current.invalidateLifetimeProductOffer()
                    query.timeout?.let { timeout ->
                        query.timeout = null
                        try { timeout.cancel() } catch (_: Exception) { }
                    }
                    query.result.completeExceptionally(cancelled)
                }
            } catch (_: Exception) {
                current.invalidateLifetimeProductOffer()
                settleProductQuery(
                    query,
                    BillingSdkProductQueryResult.Failed(
                        LifetimePurchaseFailure("product_query_invocation_failed", true)
                    )
                )
            }
        }, onRejected = { cause ->
            val query = createdQuery
            if (query == null) request.completeExceptionally(cause)
            else failUnprocessedProductQuery(query, cause, "product_query_operation_failed")
        })
        return request.await().await()
    }

    /** Connected-client operations are owned by the process, not by any individual waiter. */
    internal suspend fun queryOwnedPurchases(): BillingSdkOwnedPurchaseQueryResult =
        runRecoveryOperation(ownedQuerySlot, null) { sdk, callback ->
            sdk.queryOwnedPurchases { callback(validateOwnedPurchaseResult(it)) }
        }

    internal suspend fun acknowledgePurchase(
        operation: PurchaseAcknowledgementOperation,
        isCurrent: (suspend () -> Boolean)? = null
    ): LifetimeAcknowledgementResult {
        val token = operation.purchaseToken
        if (token.isBlank() || operation.operationId <= 0L || operation.evidenceRevision < 0L) return LifetimeAcknowledgementResult.Failed(
            LifetimePurchaseFailure("acknowledgement_invalid_operation", false)
        )
        return runRecoveryOperation(acknowledgementSlot, operation, isCurrent) { sdk, callback ->
            sdk.acknowledgePurchase(token, callback)
        }
    }

    /** All slot changes and SDK invocations are serialized on the existing event queue. */
    private suspend fun <T> runRecoveryOperation(
        slot: RecoverySlot<T>,
        key: PurchaseAcknowledgementOperation?,
        isCurrent: (suspend () -> Boolean)? = null,
        invoke: (BillingSdkClient, (T) -> Unit) -> Unit
    ): T {
        val request = CompletableDeferred<CompletableDeferred<T>>()
        var created: RecoveryRequest<T>? = null
        enqueue({
            val sdk = client
            if (sdk == null || uncertainTeardownClient != null ||
                mutableSnapshot.value.state != BillingConnectionState.CONNECTED
            ) {
                request.complete(CompletableDeferred(slot.failed("recovery_billing_unavailable")))
                return@enqueue
            }
            if (key != null && recoveryObserver != null && isCurrent == null) {
                request.complete(CompletableDeferred(slot.failed("acknowledgement_guard_required")))
                return@enqueue
            }
            // A rejected callback dispatch can finish a deferred outside this queue. Retire that
            // exact request here before starting another one; never touch a newer request.
            slot.current?.takeIf { it.result.isCompleted }?.let {
                retireRecoveryRequest(slot, it)
            }
            slot.current?.let { previous ->
                request.complete(if (previous.key == key) previous.result
                    else CompletableDeferred(slot.failed("recovery_operation_busy")))
                return@enqueue
            }
            val operation = RecoveryRequest<T>(generation, sdk, key)
            slot.current = operation
            created = operation
            request.complete(operation.result)
            try {
                operation.timeout = timeoutScheduler.schedule(recoveryOperationTimeoutMillis) {
                    enqueue({ settleRecoveryRequest(slot, operation, slot.failed("recovery_timeout")) },
                        onRejected = { rejectRecoveryRequest(slot, operation, it) })
                }
            } catch (cancelled: CancellationException) {
                retireRecoveryRequest(slot, operation)
                operation.result.completeExceptionally(cancelled)
                return@enqueue
            } catch (_: Exception) {
                settleRecoveryRequest(slot, operation, slot.failed("recovery_timeout_schedule_failed"))
                return@enqueue
            }
            fun dispatchToSdk() {
                try {
                    invoke(sdk) { value ->
                        enqueue({ settleRecoveryRequest(slot, operation, value) },
                            onRejected = { rejectRecoveryRequest(slot, operation, it) })
                    }
                } catch (cancelled: CancellationException) {
                    retireRecoveryRequest(slot, operation)
                    operation.result.completeExceptionally(cancelled)
                } catch (_: Exception) {
                    settleRecoveryRequest(slot, operation, slot.failed("recovery_invocation_failed"))
                }
            }
            if (isCurrent == null) {
                dispatchToSdk()
            } else {
                val epoch = recoveryIngressEpoch
                if (recoveryObserver?.hasPendingIngress() == true) {
                    settleRecoveryRequest(slot, operation, slot.failed("acknowledgement_ingress_pending"))
                    return@enqueue
                }
                // The durable read can suspend. Never block the SDK queue or hold a repository
                // transaction while invoking Play. Re-enter the queue and check identity and ingress.
                val validation = processScope.launch {
                    val valid = try { isCurrent() }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { false }
                    enqueue(action = dispatchCheck@{
                        if (slot.current !== operation || operation.result.isCompleted) return@dispatchCheck
                        if (!valid || recoveryIngressEpoch != epoch || recoveryObserver?.hasPendingIngress() == true ||
                            generation != operation.generation || client !== sdk || uncertainTeardownClient != null ||
                            mutableSnapshot.value.state != BillingConnectionState.CONNECTED) {
                            settleRecoveryRequest(slot, operation, slot.failed("acknowledgement_dispatch_stale"))
                        } else dispatchToSdk()
                    }, onRejected = { rejectRecoveryRequest(slot, operation, it) })
                }
                validation.invokeOnCompletion { cause ->
                    if (cause != null) enqueue({
                        if (slot.current === operation) {
                            retireRecoveryRequest(slot, operation)
                            if (cause is CancellationException) operation.result.completeExceptionally(cause)
                            else operation.result.complete(slot.failed("acknowledgement_guard_failed"))
                        }
                    }, onRejected = { rejectRecoveryRequest(slot, operation, it) })
                }
            }
        }, onRejected = { cause ->
            val operation = created
            if (operation == null) request.completeExceptionally(cause)
            else rejectRecoveryRequest(slot, operation, cause)
        })
        return request.await().await()
    }

    private fun <T> rejectRecoveryRequest(slot: RecoverySlot<T>, operation: RecoveryRequest<T>, cause: Throwable) {
        // No shared slot, timeout or SDK mutation from outside the serialized queue.
        if (cause is CancellationException) operation.result.completeExceptionally(cause)
        else operation.result.complete(slot.failed("recovery_dispatch_failed"))
    }

    private fun <T> retireRecoveryRequest(slot: RecoverySlot<T>, operation: RecoveryRequest<T>) {
        if (slot.current !== operation) return
        slot.current = null
        val timeout = operation.timeout
        operation.timeout = null
        try { timeout?.cancel() } catch (_: Exception) { }
    }

    private fun <T> settleRecoveryRequest(slot: RecoverySlot<T>, operation: RecoveryRequest<T>, value: T) {
        if (slot.current !== operation) return
        retireRecoveryRequest(slot, operation)
        val current = client === operation.client && generation == operation.generation &&
            mutableSnapshot.value.state == BillingConnectionState.CONNECTED && uncertainTeardownClient == null
        operation.result.complete(if (current) value else slot.failed("recovery_billing_unavailable"))
    }

    private fun <T> invalidateRecoverySlot(slot: RecoverySlot<T>) {
        val operation = slot.current ?: return
        retireRecoveryRequest(slot, operation)
        operation.result.complete(slot.failed("recovery_billing_unavailable"))
    }

    internal suspend fun launchLifetimePurchase(
        offerHandle: String,
        purchaseAuthorizedNow: () -> Boolean,
        launchOnCurrentClient: (BillingSdkClient) -> LifetimePurchaseLaunchResult
    ): LifetimePurchaseLaunchResult {
        val request = CompletableDeferred<LifetimePurchaseLaunchResult>()
        enqueue({
            val current = client
            val offer = cachedLifetimeOffer
            if (current == null || offer == null || offer.offer.handle != offerHandle ||
                offer.client !== current || offer.generation != generation ||
                mutableSnapshot.value.state != BillingConnectionState.CONNECTED || uncertainTeardownClient != null
            ) {
                request.complete(LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE)
                return@enqueue
            }
            // The UI's earlier decision is not authority at this boundary. Check on the
            // serialized SDK dispatcher, after the current client/offer checks, without suspension.
            val authorized = try {
                recoveryObserver?.hasPendingIngress() != true && purchaseAuthorizedNow()
            } catch (cancelled: CancellationException) {
                request.completeExceptionally(cancelled)
                return@enqueue
            } catch (_: Exception) { false }
            if (!authorized) {
                request.complete(LifetimePurchaseLaunchResult.REJECTED)
                return@enqueue
            }
            try {
                val result = launchOnCurrentClient(current)
                if (result == LifetimePurchaseLaunchResult.ITEM_ALREADY_OWNED) {
                    recoveryIngressEpoch++
                    recoveryObserver?.onAlreadyOwned()
                }
                request.complete(result)
            } catch (cancelled: CancellationException) {
                request.completeExceptionally(cancelled)
            } catch (_: Exception) {
                request.complete(LifetimePurchaseLaunchResult.UNKNOWN)
            }
        }, onRejected = { cause ->
            if (cause is CancellationException) request.completeExceptionally(cause)
            else request.complete(LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE)
        })
        return request.await()
    }

    private fun completed(result: BillingConnectionResult) =
        CompletableDeferred(result)

    private fun completedExceptionally(cause: Exception) =
        CompletableDeferred<BillingConnectionResult>().also { it.completeExceptionally(cause) }

    private fun nextGeneration(): Long {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        return generation
    }
}

internal data class AndroidBillingGraph(
    val connectionManager: BillingConnectionManager,
    val entitlementSource: ReactiveBillingEntitlementSource,
    val purchaseOwner: AndroidBillingPurchaseOwner? = null,
    val recoveryOwner: AndroidPurchaseRecoveryOwner? = null,
    val entitlementOwner: AndroidBillingEntitlementOwner? = null
) {
    suspend fun connectForForeground(): BillingConnectionResult {
        entitlementOwner?.onForeground()
        val result = connectionManager.connect()
        if (result == BillingConnectionResult.CONNECTED || result == BillingConnectionResult.ALREADY_CONNECTED) {
            recoveryOwner?.requestReconciliation()
        }
        return result
    }

    fun requestRestoration() { recoveryOwner?.requestReconciliation() }
}

/** Lazy graph owner, separated so host recreation reuse is deterministic to verify. */
internal class BillingGraphOwner(private val createGraph: () -> AndroidBillingGraph) {
    @Volatile
    private var graph: AndroidBillingGraph? = null

    fun get(): AndroidBillingGraph = graph ?: synchronized(this) {
        graph ?: createGraph().also { graph = it }
    }
}

/** The application lifecycle requests one connection per foreground transition. */
internal class BillingForegroundConnectionLifecycle(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val timeoutScheduler: BillingTimeoutScheduler,
    private val dispatchForeground: (() -> Unit) -> Unit,
    private val connect: suspend () -> BillingConnectionResult,
    private val backgroundGraceMillis: Long = 700L
) {
    private class BackgroundTransition(val generation: Long) {
        var cancellation: BillingTimeoutCancellation? = null
        var invalidated = false
        var fired = false
    }

    private var startedHosts = 0
    private var foreground = false
    private var generation = 0L
    private var backgroundTransition: BackgroundTransition? = null

    init {
        require(backgroundGraceMillis > 0L)
    }

    fun hostStarted() {
        if (startedHosts == 0) {
            val previous = backgroundTransition
            backgroundTransition = null
            if (previous != null) {
                nextGeneration()
                previous.invalidated = true
            }
            startedHosts++
            var cancellation: CancellationException? = null
            if (previous?.cancellation != null) {
                try {
                    previous.cancellation?.cancel()
                } catch (failure: CancellationException) {
                    cancellation = failure
                }
            }
            if (!foreground) {
                foreground = true
                try {
                    dispatchForeground {
                        scope.launch(dispatcher) {
                            try { connect() }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { /* Billing failure cannot block application startup. */ }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    foreground = false
                    throw cancelled
                } catch (_: Exception) {
                    // A later foreground transition can retry dispatch without blocking startup.
                    foreground = false
                }
            }
            cancellation?.let { throw it }
            return
        }
        startedHosts++
    }

    fun hostStopped() {
        if (startedHosts == 0) return
        startedHosts--
        if (startedHosts == 0 && foreground && backgroundTransition == null) {
            val transition = BackgroundTransition(nextGeneration())
            backgroundTransition = transition
            try {
                val cancellation = timeoutScheduler.schedule(backgroundGraceMillis) {
                    if (backgroundTransition === transition &&
                        generation == transition.generation &&
                        !transition.invalidated &&
                        startedHosts == 0
                    ) {
                        transition.fired = true
                        backgroundTransition = null
                        foreground = false
                        nextGeneration()
                    }
                }
                if (backgroundTransition === transition && !transition.fired && !transition.invalidated) {
                    transition.cancellation = cancellation
                } else if (transition.invalidated) {
                    cancellation.cancel()
                }
            } catch (cancelled: CancellationException) {
                if (backgroundTransition === transition) {
                    backgroundTransition = null
                    transition.invalidated = true
                    foreground = false
                    nextGeneration()
                }
                throw cancelled
            } catch (_: Exception) {
                // A later start remains idempotent through the process-owned manager.
                if (backgroundTransition === transition) {
                    backgroundTransition = null
                    transition.invalidated = true
                    foreground = false
                    nextGeneration()
                }
            }
        }
    }

    private fun nextGeneration(): Long {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        return generation
    }
}

/** Lazy singleton graph owner. Activities provide only application context and are not retained. */
internal object AndroidBillingConnectionOwner {
    @Volatile
    private var processOwner: BillingGraphOwner? = null
    private val purchaseScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun get(context: Context): AndroidBillingGraph {
        val appContext = context.applicationContext
        val owner = processOwner ?: synchronized(this) {
            processOwner ?: BillingGraphOwner {
                val manager = AndroidBillingConnectionManager(
                    clientFactory = AndroidBillingSdkClientFactory(appContext),
                    dispatcher = Dispatchers.Main.immediate,
                    timeoutScheduler = HandlerBillingTimeoutScheduler()
                )
                val hosts = AndroidPurchaseHostRegistry()
                val keyProvider = PlayLicensingPublicKeyProvider {
                    try {
                        appContext.packageManager.getApplicationInfo(appContext.packageName,
                            android.content.pm.PackageManager.GET_META_DATA).metaData
                            ?.getString("com.example.learndsandalgorithm.PLAY_LICENSING_PUBLIC_KEY")
                            ?.takeIf { it.isNotBlank() }
                    } catch (_: Exception) { null }
                }
                val verifier = AndroidPlayPurchaseVerifier(appContext.packageName, keyProvider)
                val clock = PurchaseClock { System.currentTimeMillis() }
                val repository = DurablePurchaseRepository(
                    AndroidPurchaseStorage(appContext),
                    PurchaseVerifier { evidence -> withContext(Dispatchers.Default) { verifier.verify(evidence) } },
                    clock
                )
                val entitlementSource = ReactiveBillingEntitlementSource()
                val authority = AndroidLocalCommercialAuthority(
                    query = {
                        when (manager.connect()) {
                            BillingConnectionResult.CONNECTED, BillingConnectionResult.ALREADY_CONNECTED -> manager.queryOwnedPurchases()
                            else -> BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("connection_unavailable", true))
                        }
                    }, verifier = verifier, keyProvider = keyProvider, clock = clock,
                    receiptMac = AndroidKeystoreReceiptMac()
                )
                val entitlementOwner = AndroidBillingEntitlementOwner(
                    PurchaseEntitlementCoordinator(repository, authority, clock, entitlementSource),
                    clock, purchaseScope
                )
                val gateway = AndroidLifetimePurchaseGateway(manager, hosts) {
                    AndroidCommercialActivation.purchasesEnabled && entitlementOwner.isVerifiedNonPremiumNow()
                }
                val recovery = AndroidPurchaseRecoveryOwner(
                    PurchaseReconciliationCoordinator(repository, manager, gateway), purchaseScope,
                    recoverAcknowledgements = true,
                    entitlementOwner = entitlementOwner
                )
                check(manager.installRecoveryObserver(recovery))
                AndroidBillingGraph(
                    connectionManager = manager,
                    entitlementSource = entitlementSource,
                    purchaseOwner = AndroidBillingPurchaseOwner(manager, hosts, purchaseScope, gatewayOverride = gateway),
                    recoveryOwner = recovery,
                    entitlementOwner = entitlementOwner
                )
            }.also { processOwner = it }
        }
        return owner.get()
    }

    fun bindPurchaseGate(context: Context, gate: FullscreenGate): Boolean =
        get(context).purchaseOwner?.bindAuthoritativeGate(gate) == true
}

/** Process integration shared by Debug and Release; billing state is not wired into education. */
class BillingProcessApplication : Application(), Application.ActivityLifecycleCallbacks {
    private val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var lifecycle: BillingForegroundConnectionLifecycle

    override fun onCreate() {
        super.onCreate()
        val graph = AndroidBillingConnectionOwner.get(applicationContext)
        lifecycle = BillingForegroundConnectionLifecycle(
            scope = connectionScope,
            dispatcher = Dispatchers.Main.immediate,
            timeoutScheduler = HandlerBillingTimeoutScheduler(),
            dispatchForeground = { task ->
                check(Handler(Looper.getMainLooper()).post(Runnable(task))) {
                    "Billing foreground dispatch was rejected"
                }
            },
            connect = { graph.connectForForeground() }
        )
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) = lifecycle.hostStarted()
    override fun onActivityStopped(activity: Activity) = lifecycle.hostStopped()
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) {
        AndroidBillingConnectionOwner.get(applicationContext).purchaseOwner?.hostResumed(activity)
    }
    override fun onActivityPaused(activity: Activity) {
        AndroidBillingConnectionOwner.get(applicationContext).purchaseOwner?.hostPaused(activity)
    }
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) {
        AndroidBillingConnectionOwner.get(applicationContext).purchaseOwner?.hostDestroyed(activity)
    }
}
