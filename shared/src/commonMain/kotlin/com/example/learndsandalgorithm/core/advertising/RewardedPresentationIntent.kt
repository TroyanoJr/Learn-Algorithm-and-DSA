package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import com.example.learndsandalgorithm.data.repository.RewardedSelectionLease
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select

/** One UI request's permission to start a presentation; callbacks retain their own owner. */
class RewardedPresentationIntent {
    internal var selectionLease: RewardedSelectionLease? = null
    private val active = MutableStateFlow(true)
    private val invocationLock = ReentrantMonitor()
    private var neverInvokedCleanup: (suspend () -> Unit)? = null
    fun setNeverInvokedCleanup(cleanup: suspend () -> Unit) { neverInvokedCleanup = cleanup }
    suspend fun resolveNeverInvoked() {
        val cleanup = neverInvokedCleanup ?: return
        cleanup()
        neverInvokedCleanup = null
    }
    fun isActive(): Boolean = active.value
    fun cancel() { withMonitor(invocationLock) { active.value = false } }

    /** Linearizes dismissal against the non-suspending platform SDK invocation. */
    fun runIfActive(action: () -> Unit): Boolean = withMonitor(invocationLock) {
        if (!active.value) false else { action(); true }
    }

    /** Cancel a pending SDK load without cancelling process-owned presentation callbacks. */
    suspend fun <T> loadWhileActive(load: suspend () -> T?): T? = coroutineScope {
        if (!isActive()) return@coroutineScope null
        val loading = async { load() }
        val cancelled = async { active.first { !it } }
        try {
            select {
                cancelled.onAwait { null }
                loading.onAwait { it }
            }
        } finally {
            loading.cancel()
            cancelled.cancel()
        }
    }
}
