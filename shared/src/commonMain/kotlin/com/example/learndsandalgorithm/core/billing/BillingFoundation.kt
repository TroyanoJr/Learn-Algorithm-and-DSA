package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class BillingConnectionState { DISCONNECTED, CONNECTING, CONNECTED, FAILED }

enum class BillingAvailability { UNKNOWN, AVAILABLE, UNAVAILABLE }

enum class BillingConnectionResult { CONNECTED, ALREADY_CONNECTED, UNAVAILABLE, FAILED }

enum class BillingConnectionFailureReason {
    PLAY_STORE_UNAVAILABLE,
    SERVICE_DISCONNECTED,
    NETWORK_UNAVAILABLE,
    UNKNOWN
}

data class BillingConnectionFailure(
    val reason: BillingConnectionFailureReason,
    val recoverable: Boolean
)

data class BillingConnectionSnapshot(
    val state: BillingConnectionState,
    val availability: BillingAvailability,
    val failure: BillingConnectionFailure?
) {
    init {
        require(when (state) {
            BillingConnectionState.DISCONNECTED ->
                (availability == BillingAvailability.UNKNOWN && failure == null) ||
                    (availability == BillingAvailability.UNAVAILABLE &&
                        failure?.reason == BillingConnectionFailureReason.SERVICE_DISCONNECTED)
            BillingConnectionState.CONNECTING ->
                availability == BillingAvailability.UNKNOWN && failure == null
            BillingConnectionState.CONNECTED ->
                availability == BillingAvailability.AVAILABLE && failure == null
            BillingConnectionState.FAILED ->
                availability == BillingAvailability.UNAVAILABLE && failure != null
        }) { "Incoherent billing connection snapshot" }
    }
}

/** Platform adapters own the connection lifecycle; connection success is not purchase proof. */
interface BillingConnectionManager {
    val snapshot: StateFlow<BillingConnectionSnapshot>

    suspend fun connect(): BillingConnectionResult
    suspend fun disconnect()
}

class EntitlementVerificationUnavailableException :
    IllegalStateException("Verified Premium entitlement is unavailable")

/**
 * Read-only entitlement observation for consumers. Only trusted billing code in this module
 * can publish a verified result; a BillingClient connection alone never changes this state.
 */
class ReactiveBillingEntitlementSource : PremiumEntitlementProvider, CommercialEntitlementProvider {
    private val mutableState = MutableStateFlow(CommercialEntitlement.UNKNOWN)
    val state: StateFlow<CommercialEntitlement> = mutableState.asStateFlow()

    internal fun publishFromTrustedBilling(state: CommercialEntitlement) {
        mutableState.value = state
    }

    override suspend fun entitlement(): CommercialEntitlement = state.value

    override suspend fun hasVerifiedLifetimePremium(): Boolean = when (state.value) {
        CommercialEntitlement.VERIFIED_PREMIUM -> true
        CommercialEntitlement.VERIFIED_NON_PREMIUM -> false
        CommercialEntitlement.UNKNOWN -> throw EntitlementVerificationUnavailableException()
    }
}
