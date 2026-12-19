package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Immutable original producer record. The producer must return the same record after uncertainty. */
data class PendingPracticeCompletion(val sequence: PracticeSequence, val completion: PracticeCompletion)

private fun PendingPracticeCompletion.snapshot(): PendingPracticeCompletion = copy(completion = completion.copy(
    questionIds = completion.questionIds.toList(), answeredIds = completion.answeredIds.toList()))

/**
 * A process-owned durable producer, shared with the policy's PracticeSequenceAuthority.
 * [oldest] returns only a confirmed completion whose original attempt, questions, answers and
 * active time were verified by that producer. Allocations are ordered and never replaced.
 * [oldestAbandonment] returns an abandonment only when it is the oldest unresolved record across
 * both kinds, and the producer has established permanent non-invocation. It must return null if
 * an earlier completion is unresolved. The same rule applies to [oldest] when abandonment is first.
 * [noUnresolvedRecords] may return true only from a coherent durable empty observation; a new
 * allocation must synchronously revoke any earlier presentation authorization before it is visible.
 * [acknowledge] is idempotent and removes only this exact delivered record after durable success.
 * Neither an exception nor cancellation proves that an operation did not commit.
 */
interface PracticeCompletionProducer {
    suspend fun oldest(): PendingPracticeCompletion?
    suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean
    suspend fun oldestAbandonment(): PracticeSequence? = null
    suspend fun acknowledgeAbandonment(sequence: PracticeSequence, result: PolicyRecordResult): Boolean = false
    suspend fun noUnresolvedRecords(): Boolean = false
    /** Recheck canonical question access against fresh entitlement; false if it cannot be proved. */
    suspend fun stillAuthorized(record: PendingPracticeCompletion): Boolean = false
    /** Nonblocking revocation check, updated before a relevant entitlement or catalog change. */
    fun authorizationCurrent(record: PendingPracticeCompletion): Boolean = false
}

/** Production producer must exclude entitlement and catalog revocation during this action. */
interface AtomicPracticeCompletionProducer : PracticeCompletionProducer {
    fun runIfAuthorized(record: PendingPracticeCompletion, action: () -> Unit): Boolean
}

/**
 * Serializes delivery without owning any screen, navigation callback, or Activity. A producer
 * must retain an unresolved record, including after process death. DUPLICATE reconciles durable
 * accounting but cannot recreate the policy's process-local fresh presentation opportunity.
 */
class PracticeCompletionBridge(
    private val policy: InterstitialPolicy,
    private val producer: PracticeCompletionProducer
) {
    private val delivery = Mutex()
    private val latestCounted = MutableStateFlow<PendingPracticeCompletion?>(null)
    private val lastDelivery = MutableStateFlow<PolicyRecordResult?>(null)
    val lastDeliveryResult: PolicyRecordResult? get() = lastDelivery.value
    private val reliable = MutableStateFlow(true)
    private val invocationLock = ReentrantMonitor()
    internal fun sharesPolicy(candidate: InterstitialPolicy): Boolean = policy === candidate
    internal fun hasAtomicAuthorization(): Boolean = producer is AtomicPracticeCompletionProducer
    /** A lost producer event cannot be repaired by guessing which operation it described. */
    fun suppress() { withMonitor(invocationLock) { reliable.value = false; latestCounted.value = null } }

    /** Null means that accounting is empty or uncertain; it is never presentation permission. */
    fun isLatestCounted(attemptId: String): Boolean = reliable.value && latestCounted.value?.completion?.attemptId == attemptId

    fun isAuthorizationCurrent(attemptId: String): Boolean = withMonitor(invocationLock) {
        if (!reliable.value) return@withMonitor false
        val record = latestCounted.value?.takeIf { it.completion.attemptId == attemptId } ?: return@withMonitor false
        val current = try { producer.authorizationCurrent(record.snapshot()) } catch (_: Exception) { false }
        current && reliable.value && latestCounted.value === record
    }

    /** The producer must also serialize its own authorization revocations with invocation. */
    internal fun runIfCurrent(attemptId: String, action: () -> Unit): Boolean = withMonitor(invocationLock) {
        if (!isLatestCounted(attemptId) || !isAuthorizationCurrent(attemptId)) return@withMonitor false
        val record = latestCounted.value ?: return@withMonitor false
        if (producer is AtomicPracticeCompletionProducer) producer.runIfAuthorized(record.snapshot(), action)
        else { action(); true } // Legacy test producers are not a platform authorization authority.
    }

    suspend fun isCurrentlyAuthorized(attemptId: String): Boolean {
        if (!reliable.value) return false
        val record = latestCounted.value?.takeIf { it.completion.attemptId == attemptId } ?: return false
        val verified = try { producer.stillAuthorized(record.snapshot()) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        return verified && isAuthorizationCurrent(attemptId) && latestCounted.value === record
    }

    /**
     * Delivers one oldest record. BLOCKED also covers producer failure, failed acknowledgement,
     * and invalid records, none of which authorize another allocation or an opportunity.
     */
    suspend fun deliverOldest(
        recovery: Boolean = false
    ): PolicyRecordResult = delivery.withLock {
        val prior = withMonitor(invocationLock) {
            val previous = latestCounted.value
            latestCounted.value = null
            if (recovery) null else previous
        }
        if (!reliable.value) return@withLock PolicyRecordResult.BLOCKED
        try {
            val supplied = producer.oldest() ?: run {
                if (producer.noUnresolvedRecords()) withMonitor(invocationLock) { if (reliable.value) latestCounted.value = prior }
                return@withLock PolicyRecordResult.UNCONFIRMED
            }
            val record = supplied.snapshot()
            if (record.sequence.attemptId != record.completion.attemptId) return@withLock PolicyRecordResult.BLOCKED
            val result = policy.practiceCompleted(
                record.sequence,
                record.completion,
                createOpportunity = !recovery
            )
            if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE && result != PolicyRecordResult.COOLDOWN)
                return@withLock result
            if (producer is DurablePracticeCompletions &&
                !policy.isPracticeSequenceConsumed(
                    record.sequence,
                    PracticeSequenceDisposition.COMPLETED
                )
            ) return@withLock PolicyRecordResult.BLOCKED
            if (!producer.acknowledge(record.snapshot(), result)) return@withLock PolicyRecordResult.BLOCKED
            withMonitor(invocationLock) {
                if (!recovery &&
                    result == PolicyRecordResult.COUNTED &&
                    reliable.value) latestCounted.value = record
                else if (result == PolicyRecordResult.DUPLICATE && reliable.value && prior == record) latestCounted.value = prior
            }
            result
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { PolicyRecordResult.BLOCKED }
    }.also { lastDelivery.value = it }

    /** The policy independently verifies the original producer's permanent-abandonment proof. */
    suspend fun abandonOldest(): PolicyRecordResult = delivery.withLock {
        val prior = withMonitor(invocationLock) { latestCounted.value.also { latestCounted.value = null } }
        if (!reliable.value) return@withLock PolicyRecordResult.BLOCKED
        try {
            val sequence = producer.oldestAbandonment() ?: run {
                if (producer.noUnresolvedRecords()) withMonitor(invocationLock) { if (reliable.value) latestCounted.value = prior }
                return@withLock PolicyRecordResult.UNCONFIRMED
            }
            val result = policy.abandonPracticeSequence(sequence)
            if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE) return@withLock result
            if (!producer.acknowledgeAbandonment(sequence, result)) return@withLock PolicyRecordResult.BLOCKED
            result
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { PolicyRecordResult.BLOCKED }
    }
}
