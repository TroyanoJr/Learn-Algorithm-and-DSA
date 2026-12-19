package com.example.learndsandalgorithm.core.platform

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReentrantMonitorTest {
    @Test fun nestedAcquisitionAndExceptionRelease() {
        val monitor = ReentrantMonitor()
        assertEquals(42, withMonitor(monitor) { withMonitor(monitor) { 42 } })
        assertFailsWith<IllegalStateException> { withMonitor(monitor) { error("failure") } }
        assertEquals(7, withMonitor(monitor) { 7 })
    }

    @Test fun independentMonitorDoesNotWaitForAnotherOwner() = runBlocking {
        val first = ReentrantMonitor()
        val second = ReentrantMonitor()
        val held = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val owner = async(Dispatchers.Default) {
            withMonitor(first) { held.complete(Unit); runBlocking { release.await() } }
        }
        try {
            withTimeout(5_000) { held.await() }
            val other = async(Dispatchers.Default) { withMonitor(second) { 9 } }
            assertEquals(9, withTimeout(5_000) { other.await() })
        } finally { release.complete(Unit); owner.await() }
    }

    @Test fun nonLocalReturnReleasesMonitor() {
        val monitor = ReentrantMonitor()
        fun leave(): Int { withMonitor(monitor) { return 11 } }
        assertEquals(11, leave())
        assertEquals(12, withMonitor(monitor) { 12 })
    }

    @Test fun concurrentOwnersSerializeReadModifyWrite() = runBlocking {
        val monitor = ReentrantMonitor()
        var value = 0
        (0 until 8).map {
            async(Dispatchers.Default) { repeat(250) { withMonitor(monitor) { value++ } } }
        }.awaitAll()
        assertEquals(2_000, value)
    }
}
