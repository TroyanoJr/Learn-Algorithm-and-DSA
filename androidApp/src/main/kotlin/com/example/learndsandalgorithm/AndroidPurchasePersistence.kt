package com.example.learndsandalgorithm

import android.content.Context
import android.util.AtomicFile
import android.util.Base64
import com.example.learndsandalgorithm.core.billing.ObservedPurchaseEvidence
import com.example.learndsandalgorithm.core.billing.PurchaseEvidenceState
import com.example.learndsandalgorithm.core.billing.PurchaseStorage
import com.example.learndsandalgorithm.core.billing.PurchaseStorageCapacityException
import com.example.learndsandalgorithm.core.billing.PurchaseStorageRead
import com.example.learndsandalgorithm.core.billing.PurchaseVerificationResult
import com.example.learndsandalgorithm.core.billing.PurchaseVerifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.SignatureException
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec

/** Stored only under noBackupFilesDir, which Android excludes from cloud backup and device transfer. */
class AndroidPurchaseStorage(context: Context) : PurchaseStorage {
    private val baseFile = File(context.applicationContext.noBackupFilesDir, "purchase_record_v1.json")
    private val atomicFile = AtomicFile(baseFile)
    private val path = baseFile.absolutePath

    override val coordinationKey: Any get() = path

    override suspend fun read(): PurchaseStorageRead = withContext(Dispatchers.IO) {
        synchronized(lockFor(path)) {
            try {
                atomicFile.openRead().use { input ->
                    val bytes = input.readBounded(MAX_RECORD_BYTES + 1)
                    if (bytes.size > MAX_RECORD_BYTES) {
                        markRecoveryRequired(path)
                        throw PurchaseStorageCapacityException()
                    }
                    if (bytes.isEmpty()) throw IllegalStateException("Purchase record is invalid")
                    val record = bytes.decodeToString(throwOnInvalidSequence = true)
                    clearRecoveryRequired(path)
                    PurchaseStorageRead.Present(record)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (capacity: PurchaseStorageCapacityException) {
                throw capacity
            } catch (_: FileNotFoundException) {
                val backup = File(path + ".bak")
                val pending = File(path + ".new")
                if (baseFile.exists() || backup.exists() || pending.exists()) {
                    markRecoveryRequired(path)
                    throw IllegalStateException("Purchase record is unavailable")
                }
                clearRecoveryRequired(path)
                PurchaseStorageRead.Missing
            } catch (failure: Exception) {
                markRecoveryRequired(path)
                throw IllegalStateException("Purchase record is unavailable")
            }
        }
    }

    override suspend fun write(record: String) = withContext(Dispatchers.IO) {
        if (record.isBlank()) throw IllegalArgumentException("Purchase record is invalid")
        if (record.encodeToByteArray().size > MAX_RECORD_BYTES) throw PurchaseStorageCapacityException()
        synchronized(lockFor(path)) {
            checkRecoveryClear(path)
            val output = try {
                atomicFile.startWrite()
            } catch (_: Exception) {
                markRecoveryRequired(path)
                throw IllegalStateException("Purchase record write failed")
            }
            var finished = false
            try {
                output.write(record.encodeToByteArray())
                atomicFile.finishWrite(output)
                finished = true
                val persisted = atomicFile.openRead().use { it.readBounded(MAX_RECORD_BYTES + 1) }
                    .decodeToString(throwOnInvalidSequence = true)
                check(persisted == record) { "Purchase record verification failed" }
            } catch (cancelled: CancellationException) {
                markRecoveryRequired(path)
                if (!finished) {
                    try { atomicFile.failWrite(output) } catch (_: Exception) { }
                }
                throw cancelled
            } catch (_: Exception) {
                markRecoveryRequired(path)
                if (!finished) {
                    try { atomicFile.failWrite(output) } catch (_: Exception) { }
                }
                throw IllegalStateException("Purchase record write failed")
            }
        }
    }

    private fun checkRecoveryClear(filePath: String) {
        val recoveryRequired = synchronized(recoveryRequiredPaths) { filePath in recoveryRequiredPaths }
        check(!recoveryRequired) { "Purchase record must be read before the next write" }
    }

    private fun InputStream.readBounded(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        while (total < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - total))
            if (count < 0) break
            if (count == 0) throw IllegalStateException("Purchase record read failed")
            output.write(buffer, 0, count)
            total += count
        }
        return output.toByteArray()
    }

    private companion object {
        const val MAX_RECORD_BYTES = 2_097_152
        val locks = mutableMapOf<String, Any>()
        val recoveryRequiredPaths = mutableSetOf<String>()

        fun lockFor(path: String): Any = synchronized(locks) { locks.getOrPut(path) { Any() } }
        fun markRecoveryRequired(path: String) {
            synchronized(recoveryRequiredPaths) { recoveryRequiredPaths.add(path) }
        }
        fun clearRecoveryRequired(path: String) {
            synchronized(recoveryRequiredPaths) { recoveryRequiredPaths.remove(path) }
        }
    }
}

fun interface PlayLicensingPublicKeyProvider {
    /** Base64-encoded X.509 SubjectPublicKeyInfo. Production configuration is supplied separately. */
    fun publicKeyBase64(): String?
}

/** Local Play signature authenticity check; it does not establish current ownership or account state. */
internal fun interface PlayBase64Decoder {
    fun decode(value: String): ByteArray
}

internal fun interface PlaySignatureVerifier {
    fun verify(publicKey: PublicKey, payload: ByteArray, signature: ByteArray): Boolean
}

internal class MalformedPlaySignatureException : Exception()

private object JcaPlaySignatureVerifier : PlaySignatureVerifier {
    override fun verify(publicKey: PublicKey, payload: ByteArray, signature: ByteArray): Boolean {
        val verifier = Signature.getInstance("SHA1withRSA")
        verifier.initVerify(publicKey)
        verifier.update(payload)
        return try {
            verifier.verify(signature)
        } catch (_: SignatureException) {
            throw MalformedPlaySignatureException()
        }
    }
}

internal class AndroidPlayPurchaseVerifier(
    private val expectedPackageName: String,
    private val keyProvider: PlayLicensingPublicKeyProvider,
    private val base64Decoder: PlayBase64Decoder = PlayBase64Decoder { Base64.decode(it, Base64.DEFAULT) },
    private val signatureVerifier: PlaySignatureVerifier = JcaPlaySignatureVerifier
) : PurchaseVerifier {
    override suspend fun verify(evidence: ObservedPurchaseEvidence): PurchaseVerificationResult {
        if (evidence.state != PurchaseEvidenceState.PURCHASED ||
            evidence.productIds != listOf(com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID) ||
            evidence.purchaseToken.isBlank() || evidence.purchaseTimeMillis < 0L ||
            evidence.signature.isBlank()
        ) return PurchaseVerificationResult.INVALID
        if (expectedPackageName.isBlank()) return PurchaseVerificationResult.INCONCLUSIVE
        if (evidence.originalSignedPayload.length > MAX_SIGNED_PAYLOAD_CHARS)
            return PurchaseVerificationResult.INVALID
        val keyText = try { keyProvider.publicKeyBase64()?.takeIf { it.isNotBlank() } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null } ?: return PurchaseVerificationResult.INCONCLUSIVE
        if (keyText.length > MAX_KEY_BASE64_CHARS) return PurchaseVerificationResult.INCONCLUSIVE
        if (!isWellFormedBase64(keyText)) return PurchaseVerificationResult.INCONCLUSIVE
        if (evidence.signature.length > MAX_SIGNATURE_BASE64_CHARS) return PurchaseVerificationResult.INVALID
        if (!isWellFormedBase64(evidence.signature)) return PurchaseVerificationResult.INVALID
        val publicKey = try {
            val bytes = base64Decoder.decode(keyText)
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(bytes)) as? RSAPublicKey
                ?: return PurchaseVerificationResult.INCONCLUSIVE
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return PurchaseVerificationResult.INCONCLUSIVE
        }
        val signatureBytes = try { base64Decoder.decode(evidence.signature) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return PurchaseVerificationResult.INVALID }
        val expectedSignatureSize = (publicKey.modulus.bitLength() + 7) / 8
        if (signatureBytes.size != expectedSignatureSize) return PurchaseVerificationResult.INVALID
        val verified = try {
            signatureVerifier.verify(
                publicKey,
                evidence.originalSignedPayload.toByteArray(Charsets.UTF_8),
                signatureBytes
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: MalformedPlaySignatureException) {
            return PurchaseVerificationResult.INVALID
        } catch (_: Exception) {
            return PurchaseVerificationResult.INCONCLUSIVE
        }
        if (!verified) return PurchaseVerificationResult.INVALID
        return try {
            val payload = JSONObject(evidence.originalSignedPayload)
            val packageName = payload.get("packageName") as? String
            val productId = payload.get("productId") as? String
            val purchaseToken = payload.get("purchaseToken") as? String
            val purchaseTime = when (val value = payload.get("purchaseTime")) {
                is Int -> value.toLong()
                is Long -> value
                else -> return PurchaseVerificationResult.INVALID
            }
            val purchaseState = when (val value = payload.get("purchaseState")) {
                is Int -> value
                is Long -> if (value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) value.toInt() else null
                else -> null
            }
            if (packageName != expectedPackageName ||
                productId != com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID ||
                purchaseToken != evidence.purchaseToken ||
                purchaseTime != evidence.purchaseTimeMillis ||
                purchaseState != PURCHASE_STATE_PURCHASED
            ) PurchaseVerificationResult.INVALID else PurchaseVerificationResult.VALID
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            PurchaseVerificationResult.INVALID
        }
    }

    private companion object {
        const val PURCHASE_STATE_PURCHASED = 0
        const val MAX_KEY_BASE64_CHARS = 16_384
        const val MAX_SIGNATURE_BASE64_CHARS = 8_192
        const val MAX_SIGNED_PAYLOAD_CHARS = 262_144

        fun isWellFormedBase64(value: String): Boolean {
            val compact = value.filterNot { it == ' ' || it == '\t' || it == '\r' || it == '\n' }
            if (compact.isEmpty() || compact.any { char ->
                    char !in 'A'..'Z' && char !in 'a'..'z' && char !in '0'..'9' &&
                        char != '+' && char != '/' && char != '='
                }
            ) return false
            val firstPadding = compact.indexOf('=')
            val dataLength = if (firstPadding < 0) compact.length else firstPadding
            val paddingCount = compact.length - dataLength
            if (firstPadding >= 0 && compact.substring(firstPadding).any { it != '=' }) return false
            if (paddingCount > 2 || dataLength % 4 == 1) return false
            if (paddingCount == 0) return true
            if (compact.length % 4 != 0) return false
            val requiredPadding = (4 - dataLength % 4) % 4
            return paddingCount == requiredPadding
        }
    }
}
