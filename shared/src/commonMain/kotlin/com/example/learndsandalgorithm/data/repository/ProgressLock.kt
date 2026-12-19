package com.example.learndsandalgorithm.data.repository

/** Process-wide coordination for progress repositories sharing settings storage. */
internal expect class ProgressLock() {
    fun <T> withLock(block: () -> T): T
}
