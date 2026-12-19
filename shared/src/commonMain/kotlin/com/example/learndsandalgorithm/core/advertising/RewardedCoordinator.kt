package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Platform adapter: show must not acquire the shared gate. Never use official test ads here. */
interface RewardedPresentationGateway<H : Any, A : Any> {
    val commercial: Boolean
    val provenance: RewardProvenance
    fun initialized(): Boolean
    suspend fun load(): A?
    fun usable(ad: A): Boolean
    fun show(ad: A, host: H, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit)
}

enum class RewardedInvocation { STARTED, NEVER_INVOKED, AMBIGUOUS }

/** Platform implementation serializes final consent, verified entitlement, host and ad
 * revocation with SDK invocation. It may use current only during this synchronous call. */
interface AtomicRewardedPresentationGateway<H : Any, A : Any> : RewardedPresentationGateway<H, A> {
    fun showIfCurrent(ad: A, host: H, ids: RewardedIds, current: () -> Boolean,
        earned: () -> Unit, terminal: (PresentationTerminal) -> Unit): RewardedInvocation
}

enum class PresentationTerminal { DISMISSED, FAILED }
data class RewardedIds(val sessionId: String, val presentationId: String, val eventId: String)
fun interface RewardedIdSource { fun next(): RewardedIds }
/** Process-owned integration. Return true only when tracking or durable interstitial suppression
 * is established. Implementations must preserve the exact IDs and fail closed on uncertainty.
 * A never-invoked proof applies to the entire durable presentation identity, including retries,
 * not merely to the current call. Terminal facts originate only from the matching SDK callback. */
interface RewardedTrackingBoundary {
    suspend fun beforeInvocation(ids: RewardedIds): Boolean
    suspend fun neverInvoked(ids: RewardedIds)
    suspend fun terminal(ids: RewardedIds, result: PresentationTerminal)
}
enum class RewardedPhase { IDLE, CHECKING, LOADING, READY, AUTHORIZING, PRESENTING, AWAITING_REWARD, PERSISTING, RECONCILING, RECOVERY_REQUIRED, COMPLETED, BLOCKED }
data class RewardedState(
    val phase: RewardedPhase = RewardedPhase.IDLE,
    val presentationActive: Boolean = false,
    val sessionUnresolved: Boolean = false,
    val evidenceAcknowledged: Boolean = false,
    val settlementConfirmed: Boolean = false,
    val progressPending: Boolean = false,
    val ids: RewardedIds? = null,
    val progress: RewardProgress? = null,
    val reason: String? = null,
    val lessonId: String? = null,
    val rewardRevision: Long = 0
)

/** Create exactly one owner for the application process and share it across UI/Activity lifetimes.
 * Neither observing state nor constructing this owner initializes or requests ads. */
class RewardedProcessOwner<H : Any, A : Any>(
    private val advertising: AdvertisingCoordinator,
    gate: FullscreenGate,
    repository: MonetizationRepository,
    content: ContentRepository,
    private val gateway: RewardedPresentationGateway<H, A>,
    host: () -> H?,
    ids: RewardedIdSource,
    clock: MonetizationClock,
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    tracking: RewardedTrackingBoundary? = null
) {
    init {
        require(advertising.sharesFullscreenGate(gate)) { "Advertising and Rewarded must share the fullscreen gate" }
        if (ids is DurableRewardedSequences)
            require(tracking is PolicyRewardedTracking && tracking.ownsProducer(ids) && gateway is AtomicRewardedPresentationGateway<*, *>) {
                "Durable identities require their exact tracking producer and atomic gateway"
            }
    }
    val hasTrackingBoundary: Boolean = tracking != null
    fun acceptsCommercialRewards(): Boolean = gateway.commercial && gateway.provenance != RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
    suspend fun availableForRequest(): Boolean = try {
        acceptsCommercialRewards() && gateway.initialized() && advertising.eligibility() == AdvertisingEligibility.PERMITTED
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    val coordinator = RewardedCoordinator(advertising, gate, repository, content, gateway, host, ids, clock, scope, tracking)
}

class RewardedCoordinator<H : Any, A : Any> internal constructor(
    private val advertising: AdvertisingCoordinator,
    private val gate: FullscreenGate,
    private val repository: MonetizationRepository,
    private val content: ContentRepository,
    private val gateway: RewardedPresentationGateway<H, A>,
    private val host: () -> H?,
    private val ids: RewardedIdSource,
    private val clock: MonetizationClock,
    private val scope: CoroutineScope,
    private val tracking: RewardedTrackingBoundary? = null
) {
    private class Operation(val target: PassTarget, val ids: RewardedIds, val provenance: RewardProvenance) {
        var token: FullscreenGate.Token? = null
        var reservationPossible = false
        var invoked = false
        var trackingAttempted = false
        var terminal = false
        var terminalResult: PresentationTerminal? = null
        var earnedObserved = false
        var evidence: RewardEvidence? = null
        var acknowledged = false
        var confirmed = false
        var progress: RewardProgress? = null
    }
    private val lock = Mutex()
    private val adCache = RewardedAdCache(scope, gateway::load, gateway::usable)
    suspend fun prepareAd() {
        if (gateway.commercial && gateway.provenance != RewardProvenance.GOOGLE_OFFICIAL_TEST_AD &&
            gateway.initialized() && advertising.eligibility() == AdvertisingEligibility.PERMITTED) adCache.prepare()
    }
    private var operation: Operation? = null
    // Callback delivery is process-owned. Keep the exact evidence until at least one durable
    // repository write is confirmed; the producer is a second recovery source when available.
    private val lateEvidenceRetries = linkedMapOf<String, RewardEvidence>()
    private val mutableState = MutableStateFlow(RewardedState())
    val state = mutableState.asStateFlow()

    private fun update(phase: RewardedPhase, op: Operation? = operation, reason: String? = null, progress: RewardProgress? = op?.progress) {
        mutableState.value = RewardedState(phase, op?.let { it.invoked && !it.terminal } == true,
            op?.let { (it.reservationPossible && !it.confirmed) || (it.terminal && it.trackingAttempted) } == true, op?.acknowledged == true,
            op?.confirmed == true, op?.let { it.confirmed && it.progress == null } == true, op?.ids, progress, reason, op?.target?.id, mutableState.value.rewardRevision)
    }

    internal suspend fun selectionCleanupFailed() = lock.withLock {
        update(RewardedPhase.RECOVERY_REQUIRED, reason = "Pending selection cleanup unavailable")
        mutableState.value = mutableState.value.copy(sessionUnresolved = true)
    }

    internal suspend fun selectionCleanupCompleted() = lock.withLock {
        val previous = mutableState.value
        // A startup recovery or another coordinator caller may have advanced while the
        // selection cleanup suspended. Never replace a newer active operation or failure.
        if (operation == null && (previous.phase == RewardedPhase.BLOCKED || previous.phase == RewardedPhase.IDLE ||
                (previous.phase == RewardedPhase.RECOVERY_REQUIRED && previous.reason == "Pending selection cleanup unavailable"))) {
            update(RewardedPhase.BLOCKED, reason = previous.reason)
        }
        mutableState.value = mutableState.value.copy(rewardRevision = previous.rewardRevision + 1)
    }

    private suspend fun recoverClosedBinding() {
        val journal = ids as? DurableRewardedSequences ?: return
        val snapshot = repository.rewardRecoverySnapshot()
        val lesson = snapshot.lessonId ?: return
        val session = snapshot.sessionId ?: return
        val unbound = journal.previousUnbound()
        if (snapshot.presentationId == null && snapshot.eventId == null && unbound?.sessionId == session &&
            snapshot.pendingEvidence == null && !snapshot.hasUnconfirmedEvidence) {
            check(repository.cancelRewardSession(PassTarget(PassKind.LESSON, lesson), session) == RewardSessionResult.CANCELLED)
            return
        }
        val presentation = snapshot.presentationId ?: return
        val event = snapshot.eventId ?: return
        val original = RewardedIds(session, presentation, event)
        if (snapshot.pendingEvidence == null && !snapshot.hasUnconfirmedEvidence &&
            (journal.terminalWithoutEarned(original) || journal.previousUnbound() == original))
            check(repository.closeRewardPresentation(PassTarget(PassKind.LESSON, lesson), original))
    }

    private suspend fun eligible(target: PassTarget, token: FullscreenGate.Token? = null): String? {
        if (!gateway.commercial || gateway.provenance == RewardProvenance.GOOGLE_OFFICIAL_TEST_AD) return "Test advertising cannot grant rewards"
        val adEligibility = advertising.eligibility(token)
        if (adEligibility != AdvertisingEligibility.PERMITTED) return "$adEligibility"
        if (!gateway.initialized()) return "SDK not initialized"
        if (target.kind != PassKind.LESSON || content.getLessonById(target.id)?.id != target.id) return "Invalid canonical lesson"
        val preview = repository.previewPendingTarget(target)
        if (!preview.matchesPendingTarget || preview.conflictingProgress.isNotEmpty() ||
            preview.status.eligibility != AcquisitionEligibility.ELIGIBLE) return "Lesson or pending target ineligible"
        if (content.getLessonById(target.id)?.id != target.id) return "Invalid canonical lesson"
        // Catalog and repository checks can suspend after the first advertising snapshot.
        if (token != null) {
            val latest = advertising.eligibility(token)
            if (latest != AdvertisingEligibility.PERMITTED) return "$latest"
            if (!gateway.initialized()) return "SDK not initialized"
        }
        return null
    }

    /** Caller cancellation before show aborts safely; callback delivery belongs to the owner scope. */
    suspend fun acquire(target: PassTarget, presentationCurrent: () -> Boolean = { true },
        intent: RewardedPresentationIntent? = null): RewardedState = lock.withLock {
        if (operation != null) return@withLock mutableState.value
        if (!gateway.commercial || gateway.provenance == RewardProvenance.GOOGLE_OFFICIAL_TEST_AD) {
            update(RewardedPhase.BLOCKED, reason = "Test advertising cannot grant rewards"); return@withLock mutableState.value
        }
        var op: Operation? = null
        try {
            update(RewardedPhase.RECONCILING)
            if (ids is DurableRewardedSequences && ids.hasEarnedWithoutTimestamp()) {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Earned callback has no reliable timestamp")
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                return@withLock mutableState.value
            }
            retryLateEvidence()
            if (ids is DurableRewardedSequences) ids.recoverEarned(repository)
            val recovery = repository.reconcileAvailableEvidence()
            if (recovery == EvidenceResult.INVALID || recovery == EvidenceResult.INCONSISTENT || recovery == EvidenceResult.PERSISTED_AWAITING_RECONCILIATION) {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Unresolved evidence: $recovery")
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                return@withLock mutableState.value
            }
            if (tracking is PolicyRewardedTracking && !tracking.recoverDurable()) {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Rewarded policy sequence unresolved")
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                return@withLock mutableState.value
            }
            recoverClosedBinding()
            val snapshot = repository.rewardRecoverySnapshot()
            if (snapshot.sessionId != null || snapshot.pendingEvidence != null || snapshot.hasUnconfirmedEvidence) {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Unresolved reward reservation")
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                return@withLock mutableState.value
            }
            if (ids is DurableRewardedSequences && !ids.recoverUnbound(repository)) {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Unbound Rewarded identity unresolved")
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                return@withLock mutableState.value
            }
            update(RewardedPhase.CHECKING)
            val blocked = eligible(target)
            if (blocked != null) { update(RewardedPhase.BLOCKED, reason = blocked); return@withLock mutableState.value }
            val initialHost = host() ?: run { update(RewardedPhase.BLOCKED, reason = "No foreground host"); return@withLock mutableState.value }
            if (!presentationCurrent()) {
                update(RewardedPhase.BLOCKED, reason = "Presentation cancelled"); return@withLock mutableState.value
            }
            update(RewardedPhase.LOADING)
            val ad = try {
                val load: suspend () -> A? = { adCache.prepare(); adCache.take() }
                if (intent == null) load() else intent.loadWhileActive(load)
            } catch (e: CancellationException) {
                withContext(NonCancellable) { adCache.clear() }
                throw e
            }
              catch (_: Exception) { null }
            if (ad == null) {
                if (!presentationCurrent()) adCache.clear()
                update(RewardedPhase.BLOCKED, reason = if (presentationCurrent()) "Ad unavailable" else "Presentation cancelled")
                return@withLock mutableState.value
            }
            if (!presentationCurrent()) {
                update(RewardedPhase.BLOCKED, reason = "Presentation cancelled"); return@withLock mutableState.value
            }
            if (!gateway.usable(ad)) { update(RewardedPhase.BLOCKED, reason = "Ad expired"); return@withLock mutableState.value }
            update(RewardedPhase.READY)
            currentCoroutineContext().ensureActive()
            val generated = ids.next()
            if (listOf(generated.sessionId, generated.presentationId, generated.eventId).any { it.isBlank() }) {
                update(RewardedPhase.BLOCKED, reason = "Invalid identities"); return@withLock mutableState.value
            }
            op = Operation(target, generated, gateway.provenance).also { operation = it }
            update(RewardedPhase.AUTHORIZING, op)
            op.reservationPossible = true // An exception can leave a committed reservation.
            val started = repository.beginRewardSessionForPresentation(target, generated.sessionId, intent?.selectionLease)
            if (started != RewardSessionResult.STARTED) {
                op.reservationPossible = false; operation = null
                if (ids is DurableRewardedSequences && !ids.recoverUnbound(repository)) {
                    update(RewardedPhase.RECOVERY_REQUIRED, null, "Unbound Rewarded identity unresolved")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                    return@withLock mutableState.value
                }
                if (started == RewardSessionResult.IN_FLIGHT) {
                    update(RewardedPhase.RECOVERY_REQUIRED, null, "Authorization: $started")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                } else update(RewardedPhase.BLOCKED, null, "Authorization: $started")
                return@withLock mutableState.value
            }
            val bound = repository.bindRewardPresentation(target, generated.sessionId, generated.presentationId, generated.eventId)
            if (bound != RewardBindingResult.BOUND && bound != RewardBindingResult.ALREADY_BOUND) {
                abortBeforeShow(op, "Binding: $bound"); return@withLock mutableState.value
            }
            // Store ownership before restoring a possibly cancelled caller context.
            withContext(NonCancellable) { op.token = gate.tryAcquire(FullscreenOperation.REWARDED) }
            if (op.token == null) { abortBeforeShow(op, "Fullscreen busy"); return@withLock mutableState.value }
            val finalEligibility = eligible(target, op.token)
            if (finalEligibility != null || host() !== initialHost || !gateway.usable(ad)) {
                abortBeforeShow(op, finalEligibility ?: "Host changed or ad expired"); return@withLock mutableState.value
            }
            val binding = repository.rewardRecoverySnapshot()
            if (binding.lessonId != target.id || binding.sessionId != generated.sessionId ||
                binding.presentationId != generated.presentationId || binding.eventId != generated.eventId ||
                binding.pendingEvidence != null || binding.hasUnconfirmedEvidence) {
                abortBeforeShow(op, "Authorization changed before presentation"); return@withLock mutableState.value
            }
            if (tracking != null) {
                op.trackingAttempted = true
                if (!tracking.beforeInvocation(generated)) {
                    abortBeforeShow(op, "Rewarded tracking unavailable"); return@withLock mutableState.value
                }
                val latestBinding = repository.rewardRecoverySnapshot()
                if (latestBinding.lessonId != target.id || latestBinding.sessionId != generated.sessionId ||
                    latestBinding.presentationId != generated.presentationId || latestBinding.eventId != generated.eventId ||
                    latestBinding.pendingEvidence != null || latestBinding.hasUnconfirmedEvidence) {
                    abortBeforeShow(op, "Authorization changed during Rewarded tracking"); return@withLock mutableState.value
                }
            }
            val finalAdvertising = advertising.eligibility(op.token)
            if (finalAdvertising != AdvertisingEligibility.PERMITTED || !gateway.initialized() || !gateway.commercial ||
                gateway.provenance != op.provenance || gateway.provenance == RewardProvenance.GOOGLE_OFFICIAL_TEST_AD ||
                host() !== initialHost || !gateway.usable(ad)) {
                abortBeforeShow(op, "Eligibility, host or ad changed before presentation"); return@withLock mutableState.value
            }
            currentCoroutineContext().ensureActive()
            val captured = op
            val earnedOnce = Mutex()
            val earned: () -> Unit = {
                if (earnedOnce.tryLock()) {
                    val earnedAt = try { clock.nowMillis().takeIf { it >= 0 } } catch (_: Exception) { null }
                    scope.launch {
                        if (ids is DurableRewardedSequences) {
                            try { ids.recordEarned(captured.ids, earnedAt, captured.provenance) } catch (_: Exception) { /* Repository retains its own evidence. */ }
                        }
                        if (earnedAt == null) onEarnedWithoutTimestamp(captured) else onEarned(captured, earnedAt)
                    }
                }
            }
            val terminal: (PresentationTerminal) -> Unit = { result -> scope.launch { onTerminal(captured, result) } }
            @Suppress("UNCHECKED_CAST")
            val atomic = gateway as? AtomicRewardedPresentationGateway<H, A>
            if (atomic == null) {
                if (!presentationCurrent()) {
                    abortBeforeShow(op, "Presentation cancelled"); return@withLock mutableState.value
                }
                // Legacy standalone gateways retain their original behavior; durable IDs require atomic.
                val invokeLegacy = {
                    captured.invoked = true
                    update(RewardedPhase.PRESENTING, captured)
                    gateway.show(ad, initialHost, earned, terminal)
                }
                if (intent != null && !intent.runIfActive(invokeLegacy)) {
                    abortBeforeShow(op, "Presentation cancelled"); return@withLock mutableState.value
                }
                if (intent == null) invokeLegacy()
            } else {
                var outcome = RewardedInvocation.NEVER_INVOKED
                val window = ReentrantMonitor()
                var open = true
                var currentCheck: (() -> Boolean)? = {
                    presentationCurrent() && host() === initialHost && gateway.initialized() && gateway.commercial &&
                        gateway.provenance == captured.provenance && gateway.usable(ad)
                }
                try {
                    repository.ifExactRewardBinding(target, generated) {
                        val token = captured.token
                        if (token != null) gate.tryRunIfOwned(token) {
                            withMonitor(window) {
                                captured.invoked = true
                                update(RewardedPhase.PRESENTING, captured)
                                val invokeAtomic = {
                                    outcome = atomic.showIfCurrent(ad, initialHost, generated,
                                        { withMonitor(window) { open && currentCheck?.invoke() == true } }, earned, terminal)
                                }
                                if (intent == null) invokeAtomic() else intent.runIfActive(invokeAtomic)
                            }
                        }
                    }
                } finally { withMonitor(window) { open = false; currentCheck = null } }
                if (outcome == RewardedInvocation.NEVER_INVOKED) {
                    captured.invoked = false
                    abortBeforeShow(captured, if (!presentationCurrent()) "Presentation cancelled" else "Authorization changed before SDK invocation")
                    return@withLock mutableState.value
                }
                if (outcome == RewardedInvocation.AMBIGUOUS)
                    update(RewardedPhase.RECOVERY_REQUIRED, captured, "Presentation invocation outcome is ambiguous")
            }
            mutableState.value
        } catch (e: CancellationException) {
            withContext(NonCancellable) { if (op != null && !op.invoked) abortBeforeShow(op, "Cancelled before presentation") }
            if (op == null) update(RewardedPhase.BLOCKED, reason = "Cancelled before presentation")
            else if (op.invoked) update(RewardedPhase.RECOVERY_REQUIRED, op, "Presentation invocation cancelled with unknown outcome")
            throw e
        } catch (e: Exception) {
            if (op != null && op.invoked) update(RewardedPhase.RECOVERY_REQUIRED, op, "Ambiguous show invocation: ${e.message}")
            else if (op != null) {
                withContext(NonCancellable) {
                    op.token?.let { if (gate.release(it)) op.token = null }
                }
                update(RewardedPhase.RECOVERY_REQUIRED, op, "Authorization or binding unresolved: ${e.message}")
            }
            else {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Preparation failed: ${e.message}")
                // The failed read may conceal an existing reservation.
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
            }
            mutableState.value
        }
    }

    private suspend fun abortBeforeShow(op: Operation, reason: String) {
        withContext(NonCancellable) {
            op.token?.let {
                if (!gate.release(it)) {
                    update(RewardedPhase.RECOVERY_REQUIRED, op, "Fullscreen ownership unresolved")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                    return@withContext
                }
                op.token = null
            }
            if (op.trackingAttempted) {
                try { tracking?.neverInvoked(op.ids) }
                catch (_: Exception) {
                    update(RewardedPhase.RECOVERY_REQUIRED, op, "Rewarded tracking unresolved")
                    return@withContext
                }
                op.trackingAttempted = false
            }
            if (op.reservationPossible) {
                try {
                    val cancelled = repository.cancelRewardSession(op.target, op.ids.sessionId)
                    if (cancelled != RewardSessionResult.CANCELLED) {
                        val snapshot = repository.rewardRecoverySnapshot()
                        if (cancelled != RewardSessionResult.STALE_SESSION || snapshot.sessionId != null ||
                            snapshot.pendingEvidence != null || snapshot.hasUnconfirmedEvidence) {
                            update(RewardedPhase.RECOVERY_REQUIRED, op, "Reservation unresolved: $cancelled"); return@withContext
                        }
                    }
                } catch (e: Exception) { update(RewardedPhase.RECOVERY_REQUIRED, op, "Reservation unresolved: ${e.message}"); return@withContext }
            }
            if (ids is DurableRewardedSequences) {
                val resolved = try { ids.recoverUnbound(repository) } catch (_: Exception) { false }
                if (!resolved) {
                    update(RewardedPhase.RECOVERY_REQUIRED, op, "Unbound Rewarded identity unresolved"); return@withContext
                }
            }
            op.reservationPossible = false; operation = null
            update(RewardedPhase.BLOCKED, null, reason)
        }
    }

    private suspend fun onTerminal(op: Operation, result: PresentationTerminal) = lock.withLock {
        if (op.terminal) return@withLock
        op.terminal = true
        op.terminalResult = result
        var trackingResolved = true
        if (result == PresentationTerminal.DISMISSED && op.trackingAttempted) {
            trackingResolved = recordTrackingTerminal(op)
        }
        withContext(NonCancellable) { op.token?.let { gate.release(it); op.token = null } }
        if (result == PresentationTerminal.FAILED && op.trackingAttempted) {
            trackingResolved = recordTrackingTerminal(op)
        }
        if (operation !== op) return@withLock
        if (!trackingResolved) { update(RewardedPhase.RECOVERY_REQUIRED, op, "Rewarded terminal tracking unresolved"); return@withLock }
        if (op.confirmed && op.progress != null) { update(RewardedPhase.COMPLETED, op, "$result", op.progress); operation = null; scope.launch { prepareAd() } }
        else if (op.evidence == null && !op.earnedObserved) {
            archiveTerminal(op)
        } else update(if (op.evidence == null && !op.earnedObserved) RewardedPhase.AWAITING_REWARD else RewardedPhase.RECOVERY_REQUIRED, op, "$result")
    }

    private suspend fun archiveTerminal(op: Operation) {
        try {
            if (!repository.closeRewardPresentation(op.target, op.ids)) {
                update(RewardedPhase.RECOVERY_REQUIRED, op, "Dismissed authorization unresolved")
                return
            }
            op.reservationPossible = false
            retryLateEvidence()
            val reconciled = repository.reconcileAvailableEvidence()
            check(reconciled == EvidenceResult.APPLIED || reconciled == EvidenceResult.NOTHING_TO_RECONCILE) {
                "Reward reconciliation unresolved: $reconciled"
            }
            if (operation === op) {
                operation = null
                update(RewardedPhase.IDLE, null, "${op.terminalResult}")
                scope.launch { prepareAd() }
            }
        } catch (e: Exception) {
            update(RewardedPhase.RECOVERY_REQUIRED, op, "Dismissed authorization unresolved: ${e.message}")
        }
    }

    private suspend fun recordTrackingTerminal(op: Operation): Boolean {
        val result = op.terminalResult ?: return false
        return try {
            checkNotNull(tracking).terminal(op.ids, result)
            op.trackingAttempted = false
            true
        } catch (_: Exception) { false }
    }

    private suspend fun onEarned(op: Operation, earnedAt: Long) = lock.withLock {
        if (op.evidence != null) return@withLock
        op.earnedObserved = true
        // The closure belongs to this invocation even if the terminal callback already arrived.
        op.evidence = RewardEvidence(op.ids.presentationId, op.ids.sessionId, op.ids.eventId,
            op.target.id, earnedAt, op.provenance)
        if (operation !== op) {
            lateEvidenceRetries[op.ids.eventId] = checkNotNull(op.evidence)
            try {
                retryLateEvidence()
                val result = repository.reconcileAvailableEvidence()
                check(result == EvidenceResult.APPLIED || result == EvidenceResult.NOTHING_TO_RECONCILE) {
                    "Late reward reconciliation unresolved: $result"
                }
                if (operation == null) {
                    val exact = repository.persistEarnedEvidence(checkNotNull(op.evidence))
                    if (exact == EvidenceResult.ALREADY_APPLIED) {
                        op.acknowledged = true; op.confirmed = true
                        op.progress = repository.progress(op.target)
                        update(RewardedPhase.COMPLETED, op)
                    } else if (exact == EvidenceResult.PERSISTED_AWAITING_RECONCILIATION) {
                        op.acknowledged = true
                        update(RewardedPhase.IDLE, op, "Earned reward awaiting settlement")
                    } else error("Late reward authorization unresolved: $exact")
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                // Never overwrite a newer presentation's state; the journal retains this callback.
                if (operation == null) {
                    update(RewardedPhase.RECOVERY_REQUIRED, null, "Late reward settlement unresolved")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                }
            } finally {
                mutableState.value = mutableState.value.copy(rewardRevision = mutableState.value.rewardRevision + 1)
            }
            return@withLock
        }
        settle(op)
    }

    private suspend fun retryLateEvidence() {
        for ((eventId, evidence) in lateEvidenceRetries.toMap()) {
            val result = repository.persistEarnedEvidence(evidence)
            check(result == EvidenceResult.ALREADY_APPLIED || result == EvidenceResult.PERSISTED_AWAITING_RECONCILIATION) {
                "Late reward authorization unresolved: $result"
            }
            lateEvidenceRetries.remove(eventId)
        }
    }

    private suspend fun onEarnedWithoutTimestamp(op: Operation) = lock.withLock {
        op.earnedObserved = true
        if (operation === op) update(RewardedPhase.RECOVERY_REQUIRED, op, "Earned callback has no reliable timestamp")
        else if (operation == null) {
            update(RewardedPhase.RECOVERY_REQUIRED, null, "Late earned callback has no reliable timestamp")
            mutableState.value = mutableState.value.copy(sessionUnresolved = true)
        }
    }

    private suspend fun settle(op: Operation) {
        val evidence = op.evidence ?: return
        try {
            if (!op.confirmed) {
                retryLateEvidence()
                update(RewardedPhase.PERSISTING, op)
                when (val persisted = repository.persistEarnedEvidence(evidence)) {
                    EvidenceResult.ALREADY_APPLIED -> { op.acknowledged = true; op.confirmed = true }
                    EvidenceResult.PERSISTED_AWAITING_RECONCILIATION -> {
                        op.acknowledged = true
                        update(RewardedPhase.RECONCILING, op)
                        // Confirm this presentation before draining older compatible rewards.
                        val result = repository.reconcileEarnedEvidence()
                        if (result == EvidenceResult.INVALID || result == EvidenceResult.INCONSISTENT || result == EvidenceResult.PERSISTED_AWAITING_RECONCILIATION) {
                            update(RewardedPhase.RECOVERY_REQUIRED, op, "Reconciliation: $result"); return
                        }
                        // APPLIED and NOTHING_TO_RECONCILE do not identify this presentation.
                        if (repository.persistEarnedEvidence(evidence) != EvidenceResult.ALREADY_APPLIED) {
                            update(RewardedPhase.RECOVERY_REQUIRED, op, "Exact settlement not confirmed"); return
                        }
                        op.confirmed = true
                    }
                    else -> { update(RewardedPhase.RECOVERY_REQUIRED, op, "Evidence: $persisted"); return }
                }
            }
            // A callback for an older closed presentation may have arrived while this
            // reservation was active. Reconcile it now without touching another binding.
            retryLateEvidence()
            val reconciled = repository.reconcileAvailableEvidence()
            check(reconciled == EvidenceResult.APPLIED || reconciled == EvidenceResult.NOTHING_TO_RECONCILE) {
                "Reward reconciliation unresolved: $reconciled"
            }
            val progress = op.progress ?: repository.progress(op.target)
            op.progress = progress
            if (op.terminal && op.trackingAttempted) {
                update(RewardedPhase.RECOVERY_REQUIRED, op, "Rewarded terminal tracking unresolved"); return
            }
            if (op.terminal) { update(RewardedPhase.COMPLETED, op, progress = progress); operation = null; scope.launch { prepareAd() } }
            else update(RewardedPhase.PRESENTING, op, progress = progress)
        } catch (e: CancellationException) { update(RewardedPhase.RECOVERY_REQUIRED, op, "Settlement cancelled"); throw e }
        catch (e: Exception) { update(RewardedPhase.RECOVERY_REQUIRED, op,
            if (op.confirmed) "Progress retrieval pending: ${e.message}" else "Settlement unresolved: ${e.message}") }
    }

    /** Replay only existing evidence, without consulting advertising admission or policy time. */
    suspend fun recoverEarnedEvidence(): Boolean = lock.withLock {
        try {
            retryLateEvidence()
            if (ids is DurableRewardedSequences) ids.recoverEarned(repository)
            val result = repository.reconcileAvailableEvidence()
            result == EvidenceResult.APPLIED || result == EvidenceResult.NOTHING_TO_RECONCILE
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { false }
    }

    /** Controlled retry; never interprets recreation or dismissal as proof no callback can arrive. */
    suspend fun recover(): RewardedState = lock.withLock {
        val op = operation
        if (op != null) {
            if (op.terminal && op.trackingAttempted && !recordTrackingTerminal(op))
                update(RewardedPhase.RECOVERY_REQUIRED, op, "Rewarded terminal tracking unresolved")
            else if (op.evidence != null) settle(op)
            else if (op.earnedObserved) update(RewardedPhase.RECOVERY_REQUIRED, op, "Earned callback has no reliable timestamp")
            else if (op.terminal) archiveTerminal(op)
            else if (!op.invoked) abortBeforeShow(op, "Confirmed never presented")
            else update(RewardedPhase.RECOVERY_REQUIRED, op, "Awaiting definitive reward resolution")
        } else {
            // Recovery reconciles previously authorized evidence.
            // It does not authorize or invoke a new advertisement.
            // Original persisted provenance remains authoritative.
            try {
                if (ids is DurableRewardedSequences && ids.hasEarnedWithoutTimestamp()) {
                    update(RewardedPhase.RECOVERY_REQUIRED, reason = "Earned callback has no reliable timestamp")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                    return@withLock mutableState.value
                }
                retryLateEvidence()
                if (ids is DurableRewardedSequences) ids.recoverEarned(repository)
                val result = repository.reconcileAvailableEvidence()
                if (tracking is PolicyRewardedTracking && !tracking.recoverDurable()) {
                    update(RewardedPhase.RECOVERY_REQUIRED, reason = "Rewarded policy sequence unresolved")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                    return@withLock mutableState.value
                }
                recoverClosedBinding()
                if (ids is DurableRewardedSequences && !ids.recoverUnbound(repository)) {
                    update(RewardedPhase.RECOVERY_REQUIRED, reason = "Unbound Rewarded identity unresolved")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                    return@withLock mutableState.value
                }
                val snapshot = repository.rewardRecoverySnapshot()
                if (snapshot.sessionId != null || snapshot.pendingEvidence != null || snapshot.hasUnconfirmedEvidence ||
                    result !in setOf(EvidenceResult.APPLIED, EvidenceResult.NOTHING_TO_RECONCILE)) {
                    update(RewardedPhase.RECOVERY_REQUIRED, reason = "Unresolved stored reservation or evidence")
                    mutableState.value = mutableState.value.copy(sessionUnresolved = true)
                } else update(RewardedPhase.IDLE)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                update(RewardedPhase.RECOVERY_REQUIRED, reason = "Recovery failed: ${e.message}")
                mutableState.value = mutableState.value.copy(sessionUnresolved = true)
            }
        }
        mutableState.value
    }
}
