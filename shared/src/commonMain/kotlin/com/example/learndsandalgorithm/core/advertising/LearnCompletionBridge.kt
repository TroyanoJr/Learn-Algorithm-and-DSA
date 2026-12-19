package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import com.example.learndsandalgorithm.data.repository.CompletionResult
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.selects.select

/** Receives a confirmed, newly persisted completion from an authorized lesson session. */
fun interface ConfirmedLessonSink {
    fun submit(session: LessonSession, completion: CompletionResult.Completed)
}

/** The supplied scope and policy must be owned by the process, not a screen or Activity. */
class LearnCompletionBridge(
    private val access: LessonAccessService,
    private val policy: InterstitialPolicy,
    private val processScope: CoroutineScope
) : ConfirmedLessonSink {
    private sealed interface Queued {
        data class Completion(val generation: Long, val completion: CompletionResult.Completed) : Queued
        data class Barrier(val done: CompletableDeferred<Unit>) : Queued
    }
    private data class Latest(val generation: Long, val lessonId: String?)
    private val queue = Channel<Queued>(64)
    private val mutableReliable = MutableStateFlow(true)
    private val latest = MutableStateFlow(Latest(0, null))
    private val invocationLock = ReentrantMonitor()
    private val submissionLock = ReentrantMonitor()
    private val consumer: Job
    /** A continuation owner must not authorize advertising once accounting becomes uncertain. */
    val accountingReliable = mutableReliable.asStateFlow()
    fun isLatestAccounted(lessonId: String): Boolean = mutableReliable.value && latest.value.lessonId == lessonId
    /** Prevent completion replacement from racing the final SDK invocation. */
    internal fun runIfLatestAccounted(lessonId: String, action: () -> Unit): Boolean = withMonitor(invocationLock) {
        if (!isLatestAccounted(lessonId)) false else { action(); true }
    }

    init {
        consumer = processScope.launch {
            try {
                for (item in queue) {
                    if (item is Queued.Barrier) { item.done.complete(Unit); continue }
                    item as Queued.Completion
                    try {
                        val result = policy.lessonCompleted(item.completion)
                        withMonitor(invocationLock) {
                            if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE)
                                mutableReliable.value = false
                            if (result == PolicyRecordResult.COUNTED)
                                latest.compareAndSet(Latest(item.generation, null), Latest(item.generation, item.completion.lessonId))
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { withMonitor(invocationLock) { mutableReliable.value = false } }
                }
            } finally { withMonitor(invocationLock) { mutableReliable.value = false }; queue.close() }
        }
        consumer.invokeOnCompletion { withMonitor(invocationLock) { mutableReliable.value = false }; queue.close() }
    }

    override fun submit(session: LessonSession, completion: CompletionResult.Completed) {
        if (!access.isActive(session, completion.lessonId) || session.lesson.id != completion.lessonId) return
        withMonitor(submissionLock) {
            val item = withMonitor(invocationLock) {
                val old = latest.value
                if (old.generation == Long.MAX_VALUE) { mutableReliable.value = false; return }
                val generation = old.generation + 1
                latest.value = Latest(generation, null)
                Queued.Completion(generation, completion)
            }
            // trySend can resume the consumer inline; never call it while holding invocationLock.
            if (queue.trySend(item).isFailure) withMonitor(invocationLock) { mutableReliable.value = false }
        }
    }

    /** Wait for earlier completion submissions without creating an advertising opportunity. */
    suspend fun awaitPreviousEvents(): Boolean {
        val done = CompletableDeferred<Unit>()
        withMonitor(submissionLock) {
            if (!mutableReliable.value || queue.trySend(Queued.Barrier(done)).isFailure) return false
        }
        return select {
            done.onAwait { mutableReliable.value }
            consumer.onJoin { false }
        }
    }
}
