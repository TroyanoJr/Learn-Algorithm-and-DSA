package com.example.learndsandalgorithm.core.billing

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.serialization.Serializable

/** Opaque authority-specific authorization. Never log the proof. */
@Serializable
data class CommercialPurchaseProof(val payload: String, val signature: String) {
    override fun toString() = "CommercialPurchaseProof(redacted)"
}

/** The authority must authenticate the proof, its application/product/account scope,
 * timestamps and complete commercial decision on EVERY verify call. A negative decision
 * must cover all lifetime rights in that scope, not merely one absent or revoked token.
 * A future backend authority must authenticate all fields independently. A local implementation
 * may instead protect locally observed Play query results within an explicitly weaker device threat
 * model; it must not claim a locally authenticated receipt is a server or account attestation. */
interface PurchaseEntitlementAuthority {
    suspend fun fetch(): CommercialPurchaseProof?
    suspend fun verify(proof: CommercialPurchaseProof): CommercialPurchaseDecision?
}

data class CommercialPurchaseDecision(
    val entitlement: CommercialEntitlement,
    val purchaseToken: String?,
    val verifiedAtMillis: Long,
    val expiresAtMillis: Long
) {
    override fun toString() = "CommercialPurchaseDecision($entitlement, token=redacted)"
}

/** Persist the proof and its authenticated timestamp separately from SDK enumeration. */
@Serializable
internal data class StoredCommercialAuthorization(
    val proof: CommercialPurchaseProof,
    val verifiedAtMillis: Long,
    val observedClockMillis: Long,
    val negativeEvidenceRevision: Long,
    val negativeIngressRevision: Long
)

internal fun CommercialPurchaseDecision.isUsableAt(now: Long): Boolean =
    verifiedAtMillis >= 0L && now >= verifiedAtMillis &&
        verifiedAtMillis <= Long.MAX_VALUE - PREMIUM_OFFLINE_AUTHORIZATION_MILLIS &&
        expiresAtMillis > verifiedAtMillis &&
        expiresAtMillis <= verifiedAtMillis + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS &&
        now < expiresAtMillis && when (entitlement) {
            CommercialEntitlement.VERIFIED_PREMIUM -> !purchaseToken.isNullOrBlank()
            CommercialEntitlement.VERIFIED_NON_PREMIUM -> purchaseToken == null
            CommercialEntitlement.UNKNOWN -> false
        }
