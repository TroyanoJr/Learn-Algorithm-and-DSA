package com.example.learndsandalgorithm

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException

/**
 * Process-owned storage for the advertising startup cutover plan.
 *
 * A missing record is not proof of a clean installation.
 * AtomicFile protects this record only, not transactions across
 * the independent policy and producer records.
 */
internal interface AdvertisingCutoverPlanStorage {
    fun read(): AdvertisingCutoverStorage.ReadResult
    fun write(record: String): Boolean
}

internal class AdvertisingCutoverStorage(context: Context, recordName: String = "advertising_cutover_v1.json") : AdvertisingCutoverPlanStorage {

    sealed interface ReadResult {
        data object Missing : ReadResult
        data object Invalid : ReadResult
        data class Present(val record: String) : ReadResult
    }

    private val baseFile = File(
        context.applicationContext.noBackupFilesDir,
        recordName
    )

    private val atomicFile = AtomicFile(baseFile)

    private companion object {
        val lock = Any()
        const val MAX_RECORD_BYTES = 65_536
    }

    private var failed = false

    override fun read(): ReadResult = synchronized(lock) {
        if (failed) {
            return@synchronized ReadResult.Invalid
        }

        try {
            atomicFile.openRead().use { input ->
                val bytes = input.readNBytesCompat(
                    MAX_RECORD_BYTES + 1
                )

                if (bytes.isEmpty() ||
                    bytes.size > MAX_RECORD_BYTES
                ) {
                    return@synchronized ReadResult.Invalid
                }

                val record = bytes.decodeToString(
                    throwOnInvalidSequence = true
                )

                if (record.isBlank()) {
                    return@synchronized ReadResult.Invalid
                }

                ReadResult.Present(record)
            }
        } catch (_: FileNotFoundException) {
            val backup = File(baseFile.path + ".bak")
            val pending = File(baseFile.path + ".new")

            if (baseFile.exists() ||
                backup.exists() ||
                pending.exists()
            ) {
                ReadResult.Invalid
            } else {
                ReadResult.Missing
            }
        } catch (_: Exception) {
            ReadResult.Invalid
        }
    }

    override fun write(record: String): Boolean = synchronized(lock) {
        if (failed || record.isBlank()) {
            return@synchronized false
        }

        val bytes = record.encodeToByteArray()

        if (bytes.size > MAX_RECORD_BYTES) {
            return@synchronized false
        }

        val output = try {
            atomicFile.startWrite()
        } catch (_: Exception) {
            failed = true
            return@synchronized false
        }

        try {
            output.write(bytes)
            atomicFile.finishWrite(output)

            val verified = read()

            if (verified !is ReadResult.Present ||
                verified.record != record
            ) {
                failed = true
                return@synchronized false
            }

            true
        } catch (_: Exception) {
            failed = true

            try {
                atomicFile.failWrite(output)
            } catch (_: Exception) {
                // Preserve the fail-stop state.
            }

            false
        }
    }

    private fun java.io.InputStream.readNBytesCompat(
        limit: Int
    ): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var remaining = limit

        while (remaining > 0) {
            val count = read(
                buffer,
                0,
                minOf(buffer.size, remaining)
            )

            if (count < 0) break
            if (count == 0) break

            output.write(buffer, 0, count)
            remaining -= count
        }

        return output.toByteArray()
    }
}
