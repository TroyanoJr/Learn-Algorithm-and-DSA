package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class AndroidLocalCommercialAuthorityTest {
    private val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val publicKey = Base64.getEncoder().encodeToString(pair.public.encoded)
    private val decoder = PlayBase64Decoder { Base64.getDecoder().decode(it) }
    private val provider = PlayLicensingPublicKeyProvider { publicKey }
    private val verifier = AndroidPlayPurchaseVerifier("test.package", provider, decoder)
    private var now = 100L
    private var response: BillingSdkOwnedPurchaseQueryResult = BillingSdkOwnedPurchaseQueryResult.Observed(emptyList())
    private val mac = object : LocalReceiptMac {
        private fun digest(payload: String) = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(ByteArray(32) { 7 }, "HmacSHA256")); doFinal(payload.toByteArray())
        }
        override fun sign(payload: String) = Base64.getEncoder().encodeToString(digest(payload))
        override fun verify(payload: String, signature: String) = try {
            MessageDigest.isEqual(digest(payload), Base64.getDecoder().decode(signature))
        } catch (_: Exception) { false }
    }
    private val authority = AndroidLocalCommercialAuthority({ response }, verifier, provider,
        PurchaseClock { now }, mac, { Base64.getDecoder().decode(it) })

    private fun purchase(state: UnverifiedPurchaseStatus = UnverifiedPurchaseStatus.PURCHASED): BillingSdkPurchaseRecord {
        val json = JSONObject().put("packageName", "test.package").put("productId", LIFETIME_PREMIUM_PRODUCT_ID)
            .put("purchaseToken", "token").put("purchaseTime", 10L).put("purchaseState", 0).toString()
        val signature = Signature.getInstance("SHA1withRSA").run {
            initSign(pair.private); update(json.toByteArray()); Base64.getEncoder().encodeToString(sign())
        }
        return BillingSdkPurchaseRecord("token", listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L, state, json, signature, false)
    }

    @Test fun verifiedPurchaseAndEmptyQueryProduceLocallyAuthenticatedDecisions() = runBlocking {
        response = BillingSdkOwnedPurchaseQueryResult.Observed(listOf(purchase()))
        val proof = requireNotNull(authority.fetch())
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, authority.verify(proof)?.entitlement)
        assertNull(authority.verify(proof.copy(payload = proof.payload.replace("token", "other"))))
        now++
        response = BillingSdkOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, authority.verify(requireNotNull(authority.fetch()))?.entitlement)
    }

    @Test fun pendingInvalidAmbiguousAndFailedQueriesDoNotProduceDecisions() = runBlocking {
        val item = purchase()
        for (records in listOf(listOf(item.copy(state = UnverifiedPurchaseStatus.PENDING)),
            listOf(item.copy(signature = "invalid")), listOf(item.copy(token = "wrong")), listOf(item, item))) {
            response = BillingSdkOwnedPurchaseQueryResult.Observed(records)
            assertNull(authority.verify(requireNotNull(authority.fetch())))
        }
        response = BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("offline", true))
        assertNull(authority.fetch())
    }

    @Test fun offlineExpiryAndSuccessfulRevocationUseDurableCoordinator() = runBlocking {
        val storage = object : PurchaseStorage {
            override val coordinationKey = Any()
            var raw: String? = null
            override suspend fun read() = raw?.let(PurchaseStorageRead::Present) ?: PurchaseStorageRead.Missing
            override suspend fun write(record: String) { raw = record }
        }
        val clock = PurchaseClock { now }
        val repository = DurablePurchaseRepository(storage, verifier, clock)
        val coordinator = PurchaseEntitlementCoordinator(repository, authority, clock, ReactiveBillingEntitlementSource())
        response = BillingSdkOwnedPurchaseQueryResult.Observed(listOf(purchase()))
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, coordinator.refresh())
        response = BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("offline", true))
        now++
        assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, coordinator.refresh())
        now = 100L + PREMIUM_OFFLINE_AUTHORIZATION_MILLIS
        assertEquals(CommercialEntitlement.UNKNOWN, coordinator.evaluateOffline())
        now++
        response = BillingSdkOwnedPurchaseQueryResult.Observed(emptyList())
        assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, coordinator.refresh())
    }

    @Test fun missingKeyFailsClosedEvenForEmptyQuery() = runBlocking {
        val missing = PlayLicensingPublicKeyProvider { null }
        val local = AndroidLocalCommercialAuthority({ response }, verifier, missing, PurchaseClock { now }, mac,
            { Base64.getDecoder().decode(it) })
        assertNull(local.fetch())
    }
}
