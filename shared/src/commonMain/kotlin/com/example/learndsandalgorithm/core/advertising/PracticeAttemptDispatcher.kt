package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import com.example.learndsandalgorithm.presentation.practice.QuizMonotonicClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.selects.select

/** Nonnegative monotonic milliseconds, captured when an event is submitted, not when consumed. */
fun interface PracticeEventClock { fun nowMillis(): Long }

/** Process-local origin; it must never be compared with a timestamp restored from another process. */
object PracticeProcessClock : PracticeEventClock {
    override fun nowMillis(): Long = QuizMonotonicClock.nowMillis()
}

/**
 * Ordered, nonblocking UI handoff. The supplied delegate and scope are process-owned. A dropped
 * event, stopped scope or producer failure permanently suppresses this bridge for this process;
 * durable producer recovery must reconcile the original records, never fabricate a replacement.
 */
class PracticeAttemptDispatcher(
    scope: CoroutineScope,
    private val delegate: PracticeAttemptEvents,
    private val bridge: PracticeCompletionBridge,
    private val tracker: PracticeAttemptTracker? = null,
    private val clock: PracticeEventClock? = null,
    private val consumerDispatcher: CoroutineDispatcher = Dispatchers.Default
) : PracticeAttemptEvents {
    private sealed interface Event {
        data class Started(val id: String, val ids: List<String>) : Event
        data class Restored(val id: String, val ids: List<String>, val owner: Any, val previous: Any?) : Event
        data class Visible(val id: String, val owner: Any) : Event
        data class Suspended(val id: String, val owner: Any) : Event
        data class Answered(val id: String, val question: String, val owner: Any) : Event
        data class Completed(val id: String, val owner: Any) : Event
        data class Abandoned(val id: String, val owner: Any) : Event
        data class Environment(val foreground: Boolean, val fullscreen: Boolean) : Event
        data object ObservationLost : Event
        data class Barrier(val done: CompletableDeferred<Unit>) : Event
    }
    private data class Stamped(val event: Event, val millis: Long)
    private val events = Channel<Stamped>(64)
    private val submissionLock = ReentrantMonitor()
    private val reliable = MutableStateFlow(true)
    val accountingReliable = reliable.asStateFlow()
    private val worker: Job

    private fun stop() {
        reliable.value = false
        bridge.suppress()
        // Drop queued opaque owner tokens once accounting is suppressed.
        events.cancel()
    }

    init {
        worker = scope.launch(consumerDispatcher) {
            try {
                for ((event, now) in events) {
                    if (!reliable.value) break
                    when (event) {
                        is Event.Started -> {
                            if ((delegate as? PracticeAttemptAdmission)?.acceptsStart(event.id, event.ids) != false &&
                                tracker?.started(now, event.id, event.ids) != false) delegate.started(event.id, event.ids)
                        }
                        is Event.Restored -> {
                            if (
                                (delegate as? PracticeAttemptAdmission)
                                    ?.acceptsRestore(event.id, event.ids) != false &&
                                tracker?.restored(
                                    now,
                                    event.id,
                                    event.ids,
                                    event.owner,
                                    event.previous
                                ) != false
                            ) {
                                delegate.restored(
                                    event.id,
                                    event.ids,
                                    event.owner,
                                    event.previous
                                )
                            }
                        }
                        is Event.Visible -> {
                            if (tracker?.visible(now, event.id, event.owner) != false) delegate.visible(event.id, event.owner)
                        }
                        is Event.Suspended -> {
                            if (tracker?.suspended(now, event.id, event.owner) != false) delegate.suspended(event.id, event.owner)
                        }
                        is Event.Answered -> {
                            if (tracker?.answered(now, event.id, event.question, event.owner) != false)
                                delegate.answered(event.id, event.question, event.owner)
                        }
                        is Event.Completed -> {
                            if (tracker?.completed(now, event.id, event.owner) != false) {
                                delegate.completed(event.id, event.owner)
                                if (reliable.value) bridge.deliverOldest()
                            }
                        }
                        is Event.Abandoned -> {
                            if (tracker?.abandoned(now, event.id, event.owner) != false) delegate.abandoned(event.id, event.owner)
                        }
                        is Event.Environment -> tracker?.environment(now, event.foreground, event.fullscreen)
                        Event.ObservationLost -> tracker?.observationLost(now)
                        is Event.Barrier -> event.done.complete(Unit)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* No accounting may proceed after an unobserved event. */ }
            finally { stop() }
        }
        worker.invokeOnCompletion { stop() }
    }

    /** Recovery must wait for the consumer to finish before touching tracker-owned state. */
    suspend fun awaitStopped() { worker.join() }

    private fun enqueue(event: Event): Boolean {
        withMonitor(submissionLock) {
            if (!reliable.value) return false
            val now = if (tracker == null) 0L else try { clock?.nowMillis() ?: -1L }
                catch (_: Exception) { -1L }
            if (now < 0 || events.trySend(Stamped(event, now)).isFailure) { stop(); return false }
            return true
        }
    }
    private fun submit(event: Event) { enqueue(event) }

    /** Waits for previously submitted events without blocking the caller's thread. */
    suspend fun awaitPreviousEvents(): Boolean {
        val done = CompletableDeferred<Unit>()
        if (!enqueue(Event.Barrier(done))) return false
        return select {
            done.onAwait { true }
            worker.onJoin { false }
        }
    }

    /** Platform owner must serialize every verified lifecycle and fullscreen boundary here. */
    fun environmentChanged(foreground: Boolean, fullscreen: Boolean) = submit(Event.Environment(foreground, fullscreen))
    fun observationLost() = submit(Event.ObservationLost)
    override fun started(attemptId: String, questionIds: List<String>) = submit(Event.Started(attemptId, questionIds.toList()))
    override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = submit(Event.Restored(attemptId, questionIds.toList(), restorationOwner, previousOwner))
    override fun visible(attemptId: String, screenOwner: Any) = submit(Event.Visible(attemptId, screenOwner))
    override fun suspended(attemptId: String, screenOwner: Any) = submit(Event.Suspended(attemptId, screenOwner))
    override fun answered(attemptId: String, questionId: String, screenOwner: Any) = submit(Event.Answered(attemptId, questionId, screenOwner))
    override fun completed(attemptId: String, screenOwner: Any) = submit(Event.Completed(attemptId, screenOwner))
    override fun abandoned(attemptId: String, screenOwner: Any) = submit(Event.Abandoned(attemptId, screenOwner))
}
