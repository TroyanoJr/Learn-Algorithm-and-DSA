package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class RewardedAdCacheTest {
    @Test fun concurrentPreparationSharesLoadAndExpiresCachedAd(): Unit = runBlocking {
        val started = CompletableDeferred<Unit>()
        val result = CompletableDeferred<Any?>()
        var loads = 0
        val cache = RewardedAdCache(this, {
            loads++
            started.complete(Unit)
            result.await()
        }, { true })
        val first = async { cache.prepare() }
        started.await()
        val second = async { cache.prepare() }
        yield()
        val ad = Any()
        result.complete(ad)
        first.await()
        second.await()
        assertEquals(1, loads)
        assertSame(ad, cache.take())
        assertNull(cache.take())
    }

    @Test fun expiredAdIsNotTaken(): Unit = runBlocking {
        var valid = true
        val cache = RewardedAdCache(this, { Any() }, { valid })
        cache.prepare()
        valid = false
        assertNull(cache.take())
    }

    @Test fun cancellingWaiterDoesNotCancelProcessOwnedLoad(): Unit = runBlocking {
        val started = CompletableDeferred<Unit>()
        val result = CompletableDeferred<Any?>()
        var loads = 0
        val cache = RewardedAdCache(this, {
            loads++
            started.complete(Unit)
            result.await()
        }, { true })
        val waiter = launch { cache.prepare() }
        started.await()
        waiter.cancelAndJoin()
        val ad = Any()
        result.complete(ad)
        cache.prepare()
        assertEquals(1, loads)
        assertSame(ad, cache.take())
    }
}
