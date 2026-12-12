package com.example.learndsandalgorithm

import android.content.Context
import android.util.AtomicFile
import com.example.learndsandalgorithm.core.advertising.AdvertisingProcessAuthority
import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.util.UUID

/** A lease is retained by the process owner. Closing is used only for independent test leases. */
internal class AdvertisingProcessFileLease private constructor(
    private val file: RandomAccessFile, private val channel: FileChannel, private val lock: FileLock,
    private val path: String
) : AutoCloseable {
    val valid: Boolean get() = lock.isValid
    override fun close() = synchronized(paths) {
        try { lock.release() } finally {
            try { channel.close() } finally { try { file.close() } finally { paths.remove(path) } }
        }
    }
    companion object {
        private val paths = mutableSetOf<String>()
        fun tryAcquire(path: File): AdvertisingProcessFileLease? = synchronized(paths) {
            val key = path.canonicalPath
            if (key in paths) return@synchronized null
            val file = RandomAccessFile(path, "rw")
            val channel = file.channel
            val lock = try { channel.tryLock() } catch (_: OverlappingFileLockException) { null }
                catch (_: Exception) { null }
            if (lock == null) { channel.close(); file.close(); return@synchronized null }
            paths.add(key)
            AdvertisingProcessFileLease(file, channel, lock, key)
        }
    }
}

/** Missing or invalid records never prove a previous owner. */
internal object AdvertisingOwnershipRecord {
    fun validId(value: String) = value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' }
    fun decode(raw: String): List<String>? {
        val lines = raw.split('\n')
        if (lines.firstOrNull() != "advertising-process-v1") return null
        val values = lines.drop(1)
        return values.takeIf { it.isNotEmpty() && it.all(::validId) && it.distinct().size == it.size }
    }
}

/** The OS lock and its channel are intentionally retained for the process lifetime.
 * Acquiring a lock alone is not evidence that any particular operation belonged to its
 * previous holder. The persisted identities can only be used with an exact durable binding. */
internal class AdvertisingProcessOwnership private constructor(
    private val lease: AdvertisingProcessFileLease,
    private val identity: String?,
    private val previousIdentities: Set<String>,
    val available: Boolean
) : AdvertisingProcessAuthority {
    override val currentIdentity: String? get() = if (available && lease.valid) identity else null
    override fun verifiesPreviousOwner(identity: String): Boolean = available && lease.valid &&
        identity != currentIdentity && identity in previousIdentities

    companion object {
        // Retain every acquired lease even if later graph construction fails.
        private val retainedLeases = mutableListOf<AdvertisingProcessOwnership>()
        private fun retain(lease: AdvertisingProcessOwnership): AdvertisingProcessOwnership = synchronized(retainedLeases) {
            retainedLeases.add(lease); lease
        }
        private fun validId(value: String) = AdvertisingOwnershipRecord.validId(value)

        /** Use distinct fixed names per variant. Missing evidence creates a new identity but
         * never proves that an older operation had no owner or that a callback was absent. */
        fun acquire(context: Context, namespace: String): AdvertisingProcessOwnership? {
            require(namespace == "debug" || namespace == "commercial")
            val directory = context.applicationContext.noBackupFilesDir
            val lease = AdvertisingProcessFileLease.tryAcquire(File(directory, "advertising_owner_${namespace}.lock")) ?: return null
            // Never release this lock after an ambiguous state write: another process must not
            // infer that this still-running owner is gone. The owner keeps even failed leases.
            try {
                val recordPath = File(directory, "advertising_owner_${namespace}.v1")
                val record = AtomicFile(recordPath)
                // An unfinished write is ambiguous even if an older base file exists.
                check(!File(recordPath.path + ".new").exists() && !File(recordPath.path + ".bak").exists())
                val hasEvidence = recordPath.exists()
                val ids = if (!hasEvidence) emptyList() else {
                    val raw = record.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
                    requireNotNull(AdvertisingOwnershipRecord.decode(raw))
                }
                val current = UUID.randomUUID().toString().replace("-", "")
                check(validId(current) && current !in ids)
                val payload = (listOf("advertising-process-v1") + ids + current).joinToString("\n")
                val output = record.startWrite()
                try {
                    output.write(payload.toByteArray(Charsets.UTF_8)); output.fd.sync()
                    record.finishWrite(output)
                } catch (e: Exception) { record.failWrite(output); throw e }
                check(record.openRead().bufferedReader(Charsets.UTF_8).use { it.readText() } == payload)
                return retain(AdvertisingProcessOwnership(lease, current, ids.toSet(), true))
            } catch (_: Exception) {
                return retain(AdvertisingProcessOwnership(lease, null, emptySet(), false))
            }
        }
    }
}
