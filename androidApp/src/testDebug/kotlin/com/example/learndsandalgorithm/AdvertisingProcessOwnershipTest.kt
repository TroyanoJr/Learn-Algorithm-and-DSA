package com.example.learndsandalgorithm

import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class AdvertisingProcessOwnershipTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun concurrentAttemptsDoNotInvalidateRetainedLease() {
        val path = temporaryFolder.newFile("concurrent.lock")
        val first = requireNotNull(AdvertisingProcessFileLease.tryAcquire(path))
        try {
            val executor = java.util.concurrent.Executors.newFixedThreadPool(8)
            try {
                val attempts = (1..32).map { executor.submit<AdvertisingProcessFileLease?> { AdvertisingProcessFileLease.tryAcquire(path) } }
                attempts.forEach { assertNull(it.get()) }
                assertTrue(first.valid)
            } finally { executor.shutdownNow() }
        } finally { first.close() }
        val next = requireNotNull(AdvertisingProcessFileLease.tryAcquire(path))
        next.close()
    }

    @Test fun competingFileLeaseIsRejectedUntilTheOriginalEnds() {
        val path = temporaryFolder.newFile("owner.lock")
        val first = requireNotNull(AdvertisingProcessFileLease.tryAcquire(path))
        try {
            assertTrue(first.valid)
            assertNull(AdvertisingProcessFileLease.tryAcquire(path))
        } finally { first.close() }
        val next = requireNotNull(AdvertisingProcessFileLease.tryAcquire(path))
        try { assertTrue(next.valid) } finally { next.close() }
    }

    @Test fun invalidAndLegacyRecordsCannotEstablishPreviousOwner() {
        for (raw in listOf("", "advertising-process-v1", "advertising-process-v1\ninvalid",
            "legacy\n0123456789abcdef0123456789abcdef",
            "advertising-process-v1\n0123456789abcdef0123456789abcdef\n0123456789abcdef0123456789abcdef")) {
            assertNull(AdvertisingOwnershipRecord.decode(raw))
        }
    }

    @Test fun wellFormedRecordRetainsEachExactIdentity() {
        val first = "0123456789abcdef0123456789abcdef"
        val second = "ffffffffffffffffffffffffffffffff"
        assertEquals(listOf(first, second), AdvertisingOwnershipRecord.decode("advertising-process-v1\n$first\n$second"))
    }
}
