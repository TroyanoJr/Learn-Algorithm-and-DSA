package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID
import com.example.learndsandalgorithm.core.billing.ObservedPurchaseEvidence
import com.example.learndsandalgorithm.core.billing.PurchaseEvidenceState
import com.example.learndsandalgorithm.core.billing.PurchaseVerificationResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class AndroidPlayPurchaseVerifierTest {
    @Test
    fun validOriginalSignedPayloadIsAcceptedAndModifiedPayloadIsRejected() = runBlocking {
        val keyPair = keyPair()
        val payload = payload()
        val signed = evidence(payload, sign(keyPair, payload))
        assertEquals(PurchaseVerificationResult.VALID, verifier(keyPair).verify(signed))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(keyPair).verify(signed.copy(originalSignedPayload = payload.replace("premium_lifetime", "other"))))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(keyPair).verify(signed.copy(signature = Base64.getEncoder().encodeToString(ByteArray(32)))))
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE,
            AndroidPlayPurchaseVerifier("", PlayLicensingPublicKeyProvider { null }, testDecoder).verify(signed))
    }

    @Test
    fun missingAndMalformedPublicKeysFailClosed() = runBlocking {
        val item = evidence(payload(), "signature")
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE,
            AndroidPlayPurchaseVerifier(PACKAGE, PlayLicensingPublicKeyProvider { null }, testDecoder).verify(item))
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE,
            AndroidPlayPurchaseVerifier(PACKAGE, PlayLicensingPublicKeyProvider { "not-a-key" }, testDecoder).verify(item))
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE,
            AndroidPlayPurchaseVerifier(
                PACKAGE,
                PlayLicensingPublicKeyProvider { "not-a-key!" },
                testDecoder
            ).verify(item))
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE,
            AndroidPlayPurchaseVerifier("", PlayLicensingPublicKeyProvider { null }, testDecoder).verify(item))
    }

    @Test
    fun malformedBase64AndWrongLengthSignatureAreInvalid() = runBlocking {
        val pair = keyPair()
        val raw = payload()
        val signed = evidence(raw, sign(pair, raw))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(signed.copy(signature = "%%%not-base64%%%")))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(signed.copy(signature = signed.signature + "!")))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(signed.copy(signature = Base64.getEncoder().encodeToString(ByteArray(128)))))
    }

    @Test
    fun sameLengthMismatchAndDifferentRsaKeyAreInvalid() = runBlocking {
        val pair = keyPair()
        val otherPair = keyPair()
        val raw = payload()
        val signed = evidence(raw, sign(pair, raw))
        val wrongSameLength = Base64.getEncoder().encodeToString(ByteArray(256) { 0x5a.toByte() })
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(signed.copy(signature = wrongSameLength)))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(signed.copy(signature = sign(otherPair, raw))))
    }

    @Test
    fun cryptoProviderFailureIsInconclusiveAndKeyProviderCancellationPropagates() = runBlocking {
        val pair = keyPair()
        val raw = payload()
        val signed = evidence(raw, sign(pair, raw))
        val unavailable = AndroidPlayPurchaseVerifier(
            PACKAGE,
            PlayLicensingPublicKeyProvider { Base64.getEncoder().encodeToString(pair.public.encoded) },
            testDecoder,
            PlaySignatureVerifier { _, _, _ -> throw IllegalStateException("provider unavailable") }
        )
        assertEquals(PurchaseVerificationResult.INCONCLUSIVE, unavailable.verify(signed))
        try {
            AndroidPlayPurchaseVerifier(
                PACKAGE,
                PlayLicensingPublicKeyProvider { throw CancellationException("cancelled") },
                testDecoder
            ).verify(signed)
            fail("Expected cancellation to propagate")
        } catch (_: CancellationException) {
            // Expected cancellation.
        }
        try {
            AndroidPlayPurchaseVerifier(
                PACKAGE,
                PlayLicensingPublicKeyProvider { Base64.getEncoder().encodeToString(pair.public.encoded) },
                testDecoder,
                PlaySignatureVerifier { _, _, _ -> throw CancellationException("cancelled") }
            ).verify(signed)
            fail("Expected signature verification cancellation to propagate")
        } catch (_: CancellationException) {
            // Expected cancellation.
        }
    }

    @Test
    fun malformedSignedJsonAndFieldMismatchesAreRejected() = runBlocking {
        val pair = keyPair()
        val malformed = "{"
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(evidence(malformed, sign(pair, malformed))))

        val cases = listOf(
            payload(packageName = "wrong.package"),
            payload(productId = "other.product"),
            payload(purchaseToken = "other-token"),
            payload(purchaseTime = 11L),
            payload(purchaseState = 7),
            JSONObject(payload()).put("purchaseTime", "10").toString(),
            JSONObject(payload()).put("purchaseState", "0").toString()
        )
        cases.forEach { raw ->
            assertEquals(PurchaseVerificationResult.INVALID,
                verifier(pair).verify(evidence(raw, sign(pair, raw))))
        }
    }

    @Test
    fun separatelySignedMetadataVariantsWithSameImmutableIdentityAreVerified() = runBlocking {
        val pair = keyPair()
        val original = payload()
        val evolved = JSONObject(payload()).put("acknowledged", true).toString()
        assertEquals(PurchaseVerificationResult.VALID,
            verifier(pair).verify(evidence(original, sign(pair, original))))
        assertEquals(PurchaseVerificationResult.VALID,
            verifier(pair).verify(evidence(evolved, sign(pair, evolved))))
    }

    @Test
    fun pendingAndUnknownEvidenceStatesCannotVerify() = runBlocking {
        val pair = keyPair()
        val validPayload = payload()
        val signature = sign(pair, validPayload)
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(evidence(validPayload, signature, PurchaseEvidenceState.PENDING)))
        assertEquals(PurchaseVerificationResult.INVALID,
            verifier(pair).verify(evidence(payload(purchaseState = 2), sign(pair, payload(purchaseState = 2)))))
    }

    private fun verifier(pair: KeyPair) = AndroidPlayPurchaseVerifier(
        PACKAGE,
        PlayLicensingPublicKeyProvider { Base64.getEncoder().encodeToString(pair.public.encoded) },
        testDecoder
    )

    private fun keyPair() = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()

    private fun sign(pair: KeyPair, payload: String): String = Base64.getEncoder().encodeToString(
        Signature.getInstance("SHA1withRSA").run {
            initSign(pair.private)
            update(payload.toByteArray(Charsets.UTF_8))
            sign()
        }
    )

    private fun payload(
        packageName: String = PACKAGE,
        productId: String = LIFETIME_PREMIUM_PRODUCT_ID,
        purchaseToken: String = TOKEN,
        purchaseState: Int = 0,
        purchaseTime: Long = 10L
    ) = JSONObject()
        .put("packageName", packageName)
        .put("productId", productId)
        .put("purchaseToken", purchaseToken)
        .put("purchaseTime", purchaseTime)
        .put("purchaseState", purchaseState)
        .toString()

    private fun evidence(payload: String, signature: String, state: PurchaseEvidenceState = PurchaseEvidenceState.PURCHASED) =
        ObservedPurchaseEvidence(TOKEN, listOf(LIFETIME_PREMIUM_PRODUCT_ID), 10L, state, payload, signature)

    private companion object {
        const val PACKAGE = "com.troyadev.learndsandalgorithm"
        const val TOKEN = "test-purchase-token"
        val testDecoder = PlayBase64Decoder { Base64.getDecoder().decode(it) }
    }
}
