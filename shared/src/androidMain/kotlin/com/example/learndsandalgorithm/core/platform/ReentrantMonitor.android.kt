package com.example.learndsandalgorithm.core.platform

import java.util.concurrent.locks.ReentrantLock

internal actual class ReentrantMonitor actual constructor() {
    private val lock = ReentrantLock()
    actual fun lock() = lock.lock()
    actual fun unlock() = lock.unlock()
}
