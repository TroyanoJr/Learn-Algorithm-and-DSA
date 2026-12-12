package com.example.learndsandalgorithm

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.*
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.spec.X509EncodedKeySpec
import android.util.Base64
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/** Local receipts protect ordinary persisted state, not a compromised app or device. Neither the
 * query nor the device clock authenticates an account or provides backend attestation. */
internal class AndroidLocalCommercialAuthority(
    private val query: suspend () -> BillingSdkOwnedPurchaseQueryResult,
    private val verifier: AndroidPlayPurchaseVerifier,
    private val keyProvider: PlayLicensingPublicKeyProvider,
    private val clock: PurchaseClock,
    private val receiptMac: LocalReceiptMac,
    private val decode: (String) -> ByteArray = { Base64.decode(it, Base64.DEFAULT) }
) : PurchaseEntitlementAuthority {
    private var inconclusiveObservation = false

    override suspend fun fetch(): CommercialPurchaseProof? {
        if (!configured()) return null
        val result = query()
        if (result is BillingSdkOwnedPurchaseQueryResult.Failed) {
            if (result.failure.code == "owned_query_invalid_evidence") {
                inconclusiveObservation = true
                return INCONCLUSIVE
            }
            return null
        }
        if (result !is BillingSdkOwnedPurchaseQueryResult.Observed) return null
        val checked = validateOwnedPurchaseResult(result)
        if (checked !is BillingSdkOwnedPurchaseQueryResult.Observed || checked.records.size > 1) {
            inconclusiveObservation = true
            return INCONCLUSIVE
        }
        val item = checked.records.singleOrNull()
        if (item != null && (item.state != UnverifiedPurchaseStatus.PURCHASED ||
                verifier.verify(item.evidence()) != PurchaseVerificationResult.VALID)) {
            inconclusiveObservation = true
            return INCONCLUSIVE
        }
        val now = clock.nowMillis()
        if (now < 0 || now > Long.MAX_VALUE - PREMIUM_OFFLINE_AUTHORIZATION_MILLIS) return INCONCLUSIVE
        val payload = JSONObject().put("version", 1).put("time", now)
            .put("premium", item != null)
        if (item != null) payload.put("token", item.token).put("purchaseTime", item.purchaseTimeMillis)
            .put("purchase", item.originalJson).put("playSignature", item.signature)
        val raw = payload.toString()
        inconclusiveObservation = false
        return CommercialPurchaseProof(raw, receiptMac.sign(raw))
    }

    override suspend fun verify(proof: CommercialPurchaseProof): CommercialPurchaseDecision? {
        if (inconclusiveObservation || !configured() || !receiptMac.verify(proof.payload, proof.signature)) return null
        return try {
            val json = JSONObject(proof.payload)
            if (json.getInt("version") != 1) return null
            val time = json.getLong("time")
            if (time < 0 || time > Long.MAX_VALUE - PREMIUM_OFFLINE_AUTHORIZATION_MILLIS) return null
            val premium = json.getBoolean("premium")
            val token = if (premium) json.getString("token") else null
            if (premium) {
                val evidence = ObservedPurchaseEvidence(token!!, listOf(LIFETIME_PREMIUM_PRODUCT_ID),
                    json.getLong("purchaseTime"), PurchaseEvidenceState.PURCHASED,
                    json.getString("purchase"), json.getString("playSignature"))
                if (verifier.verify(evidence) != PurchaseVerificationResult.VALID) return null
            }
            CommercialPurchaseDecision(if (premium) CommercialEntitlement.VERIFIED_PREMIUM
                else CommercialEntitlement.VERIFIED_NON_PREMIUM, token, time,
                time + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
    }

    private fun configured(): Boolean { return try {
        val key = keyProvider.publicKeyBase64() ?: return false
        val bytes = decode(key.filterNot { it.isWhitespace() })
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes)) is java.security.interfaces.RSAPublicKey
    } catch (_: Exception) { false } }

    private fun BillingSdkPurchaseRecord.evidence() = ObservedPurchaseEvidence(token, products,
        purchaseTimeMillis, PurchaseEvidenceState.PURCHASED, requireNotNull(originalJson), requireNotNull(signature))

    private companion object {
        val INCONCLUSIVE = CommercialPurchaseProof("inconclusive", "inconclusive")
    }
}

internal interface LocalReceiptMac {
    fun sign(payload: String): String
    fun verify(payload: String, signature: String): Boolean
}

/** A Keystore key never leaves this installation; loss of the key invalidates old receipts. */
internal class AndroidKeystoreReceiptMac : LocalReceiptMac {
    private fun key(create: Boolean): SecretKey? = synchronized(LOCK) {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null || !create) return@synchronized existing
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                .setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKey()
    }
    private fun mac(payload: String, key: SecretKey): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(key); doFinal(payload.toByteArray(Charsets.UTF_8))
    }
    override fun sign(payload: String): String = Base64.encodeToString(mac(payload, requireNotNull(key(true))), Base64.NO_WRAP)
    override fun verify(payload: String, signature: String): Boolean { return try {
        val key = key(false) ?: return false
        MessageDigest.isEqual(mac(payload, key), Base64.decode(signature, Base64.DEFAULT))
    } catch (_: Exception) { false } }
    private companion object {
        const val ALIAS = "local_commercial_receipt_v1"
        val LOCK = Any()
    }
}
