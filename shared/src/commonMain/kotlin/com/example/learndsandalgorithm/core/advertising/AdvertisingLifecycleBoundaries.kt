package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch

/** One process-owned source for foreground and the existing fullscreen gate. */
enum class LifecycleActivation { READY, WAITING, LOST }

class AdvertisingLifecycleBoundaries(
    private val policy: InterstitialPolicy,
    private val clock: InterstitialClock,
    private val practice: PracticeAttemptDispatcher,
    scope: CoroutineScope,
    initiallyPaused: Boolean = false,
    private val onObservationLost: () -> Unit = {}
) : FullscreenBoundaryObserver {
    private data class Boundary(val generation: Long, val foreground: Boolean?, val observed: PolicyTime?,
        val activation: CompletableDeferred<Boolean>? = null, val suspendAccounting: Boolean? = null)
    private val lock = ReentrantMonitor()
    private val events = Channel<Boundary>(64)
    private var foreground = false
    private var foregroundKnown = false
    private var fullscreen = true
    private var fullscreenKnown = false
    private var reliable = true
    private var active = !initiallyPaused
    private var activationWaiter: CompletableDeferred<Boolean>? = null
    private var observationRevision = 0L

    init {
        val worker = scope.launch {
            var activating: CompletableDeferred<Boolean>? = null
            try {
                for (event in events) {
                    activating = event.activation
                    if (!isReliable()) break
                    if (event.foreground != null && policy.foregroundChangedAt(event.foreground, event.observed) != PolicyDecision.Eligible) {
                        event.activation?.complete(false); observationLost(); break
                    }
                    if (policy.settleObservedBoundary(event.generation, event.suspendAccounting) != PolicyDecision.Eligible) {
                        event.activation?.complete(false); observationLost(); break
                    }
                    event.activation?.complete(isReliable())
                    activating = null
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { observationLost() }
            finally { activating?.complete(false); observationLost(); events.cancel() }
        }
        worker.invokeOnCompletion { observationLost(); events.cancel() }
    }

    private fun isReliable(): Boolean = withMonitor(lock) { reliable }
    fun observationIsReliable(): Boolean = isReliable()

    /** Capture a fresh boundary only after policy recovery; earlier observations accrue no time. */
    suspend fun activate(): LifecycleActivation {
      while (true) {
        val completion = CompletableDeferred<Boolean>()
        var capturedRevision = 0L
        val immediate = withMonitor(lock) {
            if (!reliable) return@withMonitor LifecycleActivation.LOST
            if (!foregroundKnown || !fullscreenKnown) return@withMonitor LifecycleActivation.WAITING
            val observed = try { clock.sample() } catch (_: Exception) { observationLost(); return@withMonitor LifecycleActivation.LOST }
            capturedRevision = observationRevision
            val generation = policy.noteUnsettledBoundary(foregroundChanged = true)
            active = true
            activationWaiter = completion
            practice.environmentChanged(foreground, fullscreen)
            if (events.trySend(Boundary(generation, foreground, observed, completion, false)).isFailure) {
                observationLost(); return@withMonitor LifecycleActivation.LOST
            }
            null
        }
        if (immediate != null) return immediate
        val success = completion.await()
        withMonitor(lock) { if (activationWaiter === completion) activationWaiter = null }
        if (!success || !isReliable()) return LifecycleActivation.LOST
        if (withMonitor(lock) { observationRevision == capturedRevision }) return LifecycleActivation.READY
      }
    }
    /** Stop accounting while retaining real observations for a later activation. The caller must
     * serialize activation and pause and establish that no owned presentation is unresolved. */
    suspend fun pause(): Boolean {
        val completion = CompletableDeferred<Boolean>()
        val immediate = withMonitor(lock) {
            if (!reliable) return@withMonitor false
            if (!active) return@withMonitor true
            val observed = try { clock.sample() } catch (_: Exception) { observationLost(); return@withMonitor false }
            val generation = policy.noteUnsettledBoundary(foregroundChanged = true)
            active = false
            activationWaiter = completion
            practice.environmentChanged(false, fullscreen)
            if (events.trySend(Boundary(generation, false, observed, completion)).isFailure) {
                observationLost(); return@withMonitor false
            }
            null
        }
        if (immediate != null) return immediate
        val success = completion.await()
        withMonitor(lock) { if (activationWaiter === completion) activationWaiter = null }
        return success && isReliable()
    }
    /** Temporarily stop accounting without inventing a background event. Queued boundaries are
     * drained first; a later activate establishes a fresh anchor without crediting the gap. */
    suspend fun suspendAccounting(): Boolean {
        val completion = CompletableDeferred<Boolean>()
        val immediate = withMonitor(lock) {
            if (!reliable) return@withMonitor false
            if (!active) return@withMonitor true
            val generation = policy.noteUnsettledBoundary(foregroundChanged = true)
            active = false
            activationWaiter = completion
            practice.environmentChanged(false, fullscreen)
            if (events.trySend(Boundary(generation, null, null, completion, true)).isFailure) {
                observationLost(); return@withMonitor false
            }
            null
        }
        if (immediate != null) return immediate
        val success = completion.await()
        withMonitor(lock) { if (activationWaiter === completion) activationWaiter = null }
        return success && isReliable()
    }
    suspend fun attach(gate: FullscreenGate): Boolean {
        if (!policy.sharesFullscreenGate(gate) || !gate.observe(this)) {
            observationLost()
            return false
        }
        return true
    }
    private fun submit(value: Boolean?, isForeground: Boolean) {
        withMonitor(lock) {
            if (!reliable) return
            if (isForeground) {
                if (foregroundKnown && foreground == value) return
                foreground = checkNotNull(value); foregroundKnown = true
            } else {
                if (fullscreenKnown && fullscreen == value) return
                fullscreen = checkNotNull(value); fullscreenKnown = true
            }
            if (observationRevision == Long.MAX_VALUE) { observationLost(); return }
            observationRevision++
            if (!active) return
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
        withMonitor(lock) {
            if (!reliable) return
            reliable = false
            activationWaiter?.complete(false)
            policy.noteUnsettledBoundary(foregroundChanged = true)
            practice.observationLost()
            onObservationLost()
        }
    }
}
