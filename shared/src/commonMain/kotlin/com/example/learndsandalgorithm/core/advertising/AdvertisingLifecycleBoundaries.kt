package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One process-owned source for foreground and the existing fullscreen gate. */
class AdvertisingLifecycleBoundaries(
    private val policy: InterstitialPolicy,
    private val clock: InterstitialClock,
    private val practice: PracticeAttemptDispatcher,
    scope: CoroutineScope
) : FullscreenBoundaryObserver {
    private data class Boundary(val generation: Long, val foreground: Boolean?, val observed: PolicyTime?)
    private val lock = Any()
    private val events = Channel<Boundary>(64)
    private var foreground = false
    private var foregroundKnown = false
    private var fullscreen = true
    private var fullscreenKnown = false
    private var reliable = true

    init {
        val worker = scope.launch {
            try {
                for (event in events) {
                    if (!isReliable()) break
                    if (event.foreground != null && policy.foregroundChangedAt(event.foreground, event.observed) != PolicyDecision.Eligible) {
                        observationLost(); break
                    }
                    if (policy.settleObservedBoundary(event.generation) != PolicyDecision.Eligible) {
                        observationLost(); break
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { observationLost() }
            finally { observationLost(); events.cancel() }
        }
        worker.invokeOnCompletion { observationLost(); events.cancel() }
    }

    private fun isReliable(): Boolean = synchronized(lock) { reliable }
    suspend fun attach(gate: FullscreenGate): Boolean {
        if (!policy.sharesFullscreenGate(gate) || !gate.observe(this)) {
            observationLost()
            return false
        }
        return true
    }
    private fun submit(value: Boolean?, isForeground: Boolean) {
        synchronized(lock) {
            if (!reliable) return
            if (isForeground) {
                if (foregroundKnown && foreground == value) return
                foreground = checkNotNull(value); foregroundKnown = true
            } else {
                if (fullscreenKnown && fullscreen == value) return
                fullscreen = checkNotNull(value); fullscreenKnown = true
            }
            val generation = policy.noteUnsettledBoundary(foregroundChanged = isForeground)
            val observed = if (isForeground) try { clock.sample() } catch (_: Exception) { null } else null
            if (isForeground && observed == null) { observationLost(); return }
            practice.environmentChanged(foreground, fullscreen)
            if (events.trySend(Boundary(generation, if (isForeground) value else null, observed)).isFailure) observationLost()
        }
    }

    fun foregroundChanged(value: Boolean) = submit(value, isForeground = true)
    override fun changed(occupied: Boolean) = submit(occupied, isForeground = false)
    override fun observationLost() {
        synchronized(lock) {
            if (!reliable) return
            reliable = false
            policy.noteUnsettledBoundary(foregroundChanged = true)
            practice.observationLost()
        }
    }
}
