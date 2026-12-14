package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Process-owned single-ad cache. Loading never creates a reward identity or reservation. */
class RewardedAdCache<A : Any>(
    private val scope: CoroutineScope,
    private val load: suspend () -> A?,
    private val usable: (A) -> Boolean
) {
    private val lock = Mutex()
    private var ready: A? = null
    private var loading: Deferred<A?>? = null

    suspend fun prepare() {
        val pending = lock.withLock {
            if (ready?.let(usable) == false) ready = null
            if (ready != null) return
            loading ?: scope.async { load() }.also { loading = it }
        }
        val loaded = try { pending.await() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        lock.withLock {
            if (loading === pending) {
                loading = null
                ready = loaded?.takeIf(usable)
            }
        }
    }

    suspend fun take(): A? = lock.withLock {
        val ad = ready?.takeIf(usable)
        ready = null
        ad
    }

    suspend fun clear() = lock.withLock {
        ready = null
        loading?.cancel()
        loading = null
    }
}
