package com.example.learndsandalgorithm

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Serializes startup admission changes with the final SDK invocation boundary. */
internal class AdvertisingStartupAdmission {
    enum class State { INITIALIZING, READY, BLOCKED }
    private val lock = Any()
    private var state = State.INITIALIZING
    private val mutableReady = MutableStateFlow(false)
    val readyState = mutableReady.asStateFlow()
    private var observationCurrent: () -> Boolean = { true }

    fun requireObservation(check: () -> Boolean) = synchronized(lock) { observationCurrent = check }

    fun state(): State = synchronized(lock) { state }
    fun block() = synchronized(lock) { state = State.BLOCKED; mutableReady.value = false }
    fun retryAfterExplicitDebugAuthorization(): Boolean = synchronized(lock) {
        if (state != State.BLOCKED) return@synchronized false
        state = State.INITIALIZING
        true
    }
    fun retryPrerequisite(): Boolean = synchronized(lock) {
        if (state != State.BLOCKED) return@synchronized false
        state = State.INITIALIZING
        true
    }
    fun ready(): Boolean = synchronized(lock) {
        check(state == State.INITIALIZING)
        if (!observationCurrent()) { state = State.BLOCKED; mutableReady.value = false; return@synchronized false }
        state = State.READY
        mutableReady.value = true
        true
    }
    fun runIfReady(action: () -> Unit): Boolean = synchronized(lock) {
        if (state != State.READY || !observationCurrent()) return@synchronized false
        action()
        true
    }
}
