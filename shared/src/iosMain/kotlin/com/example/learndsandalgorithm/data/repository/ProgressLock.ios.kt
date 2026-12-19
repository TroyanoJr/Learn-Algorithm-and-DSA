package com.example.learndsandalgorithm.data.repository

import platform.Foundation.NSRecursiveLock

internal actual class ProgressLock actual constructor() {
    private val lock = NSRecursiveLock()
    actual fun <T> withLock(block: () -> T): T {
        lock.lock()
        try { return block() } finally { lock.unlock() }
    }
}
