package com.example.learndsandalgorithm.data.repository

internal actual class ProgressLock actual constructor() {
    private val monitor = Any()
    actual fun <T> withLock(block: () -> T): T = synchronized(monitor) { block() }
}
