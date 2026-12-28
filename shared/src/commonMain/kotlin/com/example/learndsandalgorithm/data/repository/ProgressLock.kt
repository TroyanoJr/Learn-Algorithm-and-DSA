package com.example.learndsandalgorithm.data.repository

/** Process-wide coordination for progress repositories sharing settings storage. */
internal expect class ProgressLock() {
    fun <T> withLock(block: () -> T): T
}

/** One lock order for educational progress, its reset marker, and Practice history. */
internal val educationalWriteLock = ProgressLock()
