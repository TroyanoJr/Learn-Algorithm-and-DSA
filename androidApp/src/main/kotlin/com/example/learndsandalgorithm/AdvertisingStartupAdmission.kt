package com.example.learndsandalgorithm

/** Serializes startup admission changes with the final SDK invocation boundary. */
internal class AdvertisingStartupAdmission {
    enum class State { INITIALIZING, READY, BLOCKED }
    private val lock = Any()
    private var state = State.INITIALIZING

    fun state(): State = synchronized(lock) { state }
    fun block() = synchronized(lock) { state = State.BLOCKED }
    fun retryAfterExplicitDebugAuthorization(): Boolean = synchronized(lock) {
        if (state != State.BLOCKED) return@synchronized false
        state = State.INITIALIZING
        true
    }
    fun ready() = synchronized(lock) {
        check(state == State.INITIALIZING)
        state = State.READY
    }
    fun runIfReady(action: () -> Unit): Boolean = synchronized(lock) {
        if (state != State.READY) return@synchronized false
        action()
        true
    }
}
