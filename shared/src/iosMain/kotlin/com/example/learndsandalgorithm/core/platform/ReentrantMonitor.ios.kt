package com.example.learndsandalgorithm.core.platform

import platform.Foundation.NSRecursiveLock

internal actual class ReentrantMonitor actual constructor() {
    private val lock = NSRecursiveLock()
    actual fun lock() = lock.lock()
    actual fun unlock() = lock.unlock()
}
