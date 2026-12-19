package com.example.learndsandalgorithm.core.platform

/** A distinct, blocking, reentrant monitor for each owner. */
internal expect class ReentrantMonitor() {
    fun lock()
    fun unlock()
}

internal inline fun <T> withMonitor(monitor: ReentrantMonitor, block: () -> T): T {
    monitor.lock()
    try { return block() } finally { monitor.unlock() }
}
