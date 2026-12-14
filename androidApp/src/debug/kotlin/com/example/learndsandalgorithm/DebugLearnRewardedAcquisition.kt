package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** Process-local test accounting. All public calls and state transitions run on the owner dispatcher. */
internal class DebugLearnRewardedAcquisition<H : Any, A : Any>(
    private val environment: MonetizationDebugEnvironment,
    private val gateway: RewardedPresentationGateway<H, A>,
    private val gate: FullscreenGate,
    private val host: () -> H?,
    private val permission: suspend () -> Boolean,
    private val invoke: (H, () -> Boolean, () -> Unit) -> Boolean,
    private val scope: CoroutineScope,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val tracking: RewardedTrackingBoundary? = null,
    private val admission: () -> Boolean = { true }
) : LearnRewardedAcquisition {
    private data class Operation(val generation: Long, val target: PassTarget, val ids: RewardedIds,
        var token: FullscreenGate.Token? = null, var earned: Boolean = false, var terminal: Boolean = false,
        var settling: Boolean = false, var failed: Boolean = false,
        var trackingPending: Boolean = false, var trackingFailed: Boolean = false,
        var terminalResult: PresentationTerminal? = null)
    private sealed interface Fact {
        data class Earned(val op: Operation) : Fact
        data class Terminal(val op: Operation, val result: PresentationTerminal) : Fact
    }
    private val facts = Channel<Fact>(Channel.UNLIMITED)
    private val factLock = Any()
    private var pendingFacts = 0
    private var factsAlive = true
    private fun enqueue(fact: Fact) = synchronized(factLock) {
        pendingFacts++
        if (!facts.trySend(fact).isSuccess) pendingFacts--
    }
    private val mutableState = MutableStateFlow(RewardedState())
    override val state = mutableState.asStateFlow()
    private val mutableTarget = MutableStateFlow<String?>(null)
    override val targetLessonId = mutableTarget.asStateFlow()
    private var generation = 0L
    private var current: Operation? = null
    private var enabled = false
    private val adCache = RewardedAdCache(scope, gateway::load, gateway::usable)
    private var working = false
    private var pendingSelectionCleanup: RewardedPresentationIntent? = null
    val integratedEnabled get() = enabled
    val blocksChanges get() = synchronized(factLock) { !factsAlive || pendingFacts != 0 || working || current?.let {
        !it.terminal || it.settling || it.failed || it.trackingPending || it.trackingFailed
    } == true }

    init {
        require(!gateway.commercial && gateway.provenance == RewardProvenance.GOOGLE_OFFICIAL_TEST_AD)
        scope.launch {
            try {
                for (fact in facts) {
                    try {
                        when (fact) {
                            is Fact.Earned -> earned(fact.op)
                            is Fact.Terminal -> terminal(fact.op, fact.result)
                        }
                    } finally { synchronized(factLock) { pendingFacts-- } }
                }
            } finally { synchronized(factLock) { factsAlive = false; facts.close() } }
        }
    }

    /** Retires even a dismissed, unearned operation; later callbacks cannot cross generations. */
    fun setEnabled(value: Boolean): Boolean {
        if (!retire()) return false
        enabled = value
        return true
    }
    fun retire(): Boolean = synchronized(factLock) {
        if (blocksChanges) return@synchronized false
        generation++
        current = null
        mutableTarget.value = null
        mutableState.value = RewardedState(rewardRevision = mutableState.value.rewardRevision)
        true
    }

    override fun canRequest(lessonId: String): Boolean = enabled && admission() && scope.isActive && !blocksChanges &&
        lessonId.isNotBlank() && lessonId == lessonId.trim()

    private suspend fun eligible(target: PassTarget, requireSelected: Boolean): Boolean {
        if (!environment.isCanonicalLesson(target.id)) return false
        val preview = environment.repository.previewPendingTarget(target)
        val recovery = environment.repository.rewardRecoverySnapshot()
        return preview.status.eligibility == AcquisitionEligibility.ELIGIBLE &&
            (!requireSelected || preview.matchesPendingTarget) && preview.conflictingProgress.isEmpty() &&
            recovery.sessionId == null && !recovery.hasUnconfirmedEvidence && recovery.pendingEvidence == null
    }
    override suspend fun verifyAvailability(lessonId: String): Boolean = try {
        canRequest(lessonId) && gateway.initialized() && permission() && host() != null && gate.isAvailable() &&
            eligible(PassTarget(PassKind.LESSON, lessonId), false)
    } catch (e: CancellationException) { throw e } catch (_: Exception) { false }

    override fun prepare(lessonId: String) {
        if (canRequest(lessonId)) scope.launch {
            if (verifyAvailability(lessonId)) adCache.prepare()
        }
    }

    override fun request(lessonId: String): Boolean = request(lessonId, RewardedPresentationIntent())

    override fun request(lessonId: String, intent: RewardedPresentationIntent): Boolean {
        if (!intent.isActive() || !canRequest(lessonId) || !retire()) return false
        val op = Operation(generation, PassTarget(PassKind.LESSON, lessonId), RewardedIds(newId(), newId(), newId()))
        current = op
        working = true
        mutableTarget.value = lessonId
        mutableState.value = RewardedState(phase = RewardedPhase.CHECKING, ids = op.ids, lessonId = lessonId,
            rewardRevision = mutableState.value.rewardRevision)
        scope.launch { present(op, intent) }
        return true
    }
    private fun isCurrent(op: Operation) = enabled && current === op && op.generation == generation
    private suspend fun present(op: Operation, intent: RewardedPresentationIntent) {
        var entered = false
        try {
            if (!isCurrent(op) || !gateway.initialized() || !permission() || host() == null ||
                !eligible(op.target, true)) return block(op, "Test advertisement unavailable")
            if (!intent.isActive()) return block(op, "Test advertisement cancelled")
            mutableState.value = mutableState.value.copy(phase = RewardedPhase.LOADING)
            val ad = intent.loadWhileActive { adCache.prepare(); adCache.take() }
            if (ad == null) {
                if (!intent.isActive()) adCache.clear()
                return block(op, if (intent.isActive()) "Test advertisement failed to load" else "Test advertisement cancelled")
            }
            if (!intent.isActive()) return block(op, "Test advertisement cancelled")
            withContext(NonCancellable) { op.token = gate.tryAcquire(FullscreenOperation.REWARDED) }
            if (op.token == null) return block(op, "Another fullscreen operation is active")
            currentCoroutineContext().ensureActive()
            val initialHost = host()
            if (!isCurrent(op) || initialHost == null || !gateway.initialized() || !gateway.usable(ad) ||
                !permission() || !eligible(op.target, true) || host() !== initialHost) {
                if (releaseBeforeShow(op)) block(op, "Test advertisement authorization changed")
                return
            }
            if (tracking != null) {
                op.trackingPending = true
                if (!tracking.beforeInvocation(op.ids)) {
                    if (releaseBeforeShow(op)) block(op, "Test advertisement tracking unavailable")
                    return
                }
            }
            mutableState.value = mutableState.value.copy(phase = RewardedPhase.PRESENTING, presentationActive = true)
            var invoked = false
            intent.runIfActive {
              invoked = invoke(initialHost, {
                intent.isActive() && isCurrent(op) && host() === initialHost && gateway.initialized() && gateway.usable(ad) &&
                    !environment.premium.enabled && !environment.premium.unavailable
            }) {
                entered = true
                gateway.show(ad, initialHost,
                    { enqueue(Fact.Earned(op)) }, { enqueue(Fact.Terminal(op, it)) })
              }
            }
            if (!invoked && !entered) {
                if (releaseBeforeShow(op))
                    block(op, if (intent.isActive()) "Test advertisement authorization changed" else "Test advertisement cancelled")
            }
        } catch (e: CancellationException) {
            if (!entered) {
                withContext(NonCancellable) { adCache.clear() }
                if (releaseBeforeShow(op)) block(op, "Test advertisement cancelled")
            } else {
                mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                    sessionUnresolved = true, reason = "Presentation outcome is uncertain")
            }
            throw e
        }
        catch (_: Exception) {
            if (entered) {
                mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                    reason = "Presentation outcome is uncertain", sessionUnresolved = true)
            } else {
                if (releaseBeforeShow(op)) block(op, "Test advertisement unavailable")
            }
        } finally {
            try {
                try {
                    if (!entered && op.trackingPending && op.token == null) resolveTracking(op, null)
                } finally {
                    if (!entered && op.terminal && !op.failed) {
                        try {
                            withContext(NonCancellable) { intent.resolveNeverInvoked() }
                            mutableState.value = mutableState.value.copy(rewardRevision = mutableState.value.rewardRevision + 1)
                        } catch (e: CancellationException) {
                            pendingSelectionCleanup = intent
                            op.failed = true
                            mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                                sessionUnresolved = true, reason = "Pending selection cleanup unavailable")
                            throw e
                        } catch (_: Exception) {
                            pendingSelectionCleanup = intent
                            op.failed = true
                            mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                                sessionUnresolved = true, reason = "Pending selection cleanup unavailable")
                        }
                    }
                }
            } finally { working = false }
        }
    }
    private fun trackingFailed(op: Operation) {
        op.trackingFailed = true
        mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
            sessionUnresolved = true, reason = "Test advertisement policy tracking unresolved")
    }
    private suspend fun resolveTracking(op: Operation, terminal: PresentationTerminal?): Boolean = withContext(NonCancellable) {
        if (!op.trackingPending) return@withContext true
        try {
            val tracker = checkNotNull(tracking)
            if (terminal == null) tracker.neverInvoked(op.ids) else tracker.terminal(op.ids, terminal)
            op.trackingPending = false
            op.trackingFailed = false
            true
        } catch (e: CancellationException) {
            trackingFailed(op)
            throw e
        } catch (_: Exception) {
            trackingFailed(op)
            false
        }
    }
    /** A failed release must retain the original token and fail closed. */
    private suspend fun releaseBeforeShow(op: Operation): Boolean = withContext(NonCancellable) {
        val token = op.token ?: return@withContext true
        if (gate.release(token)) {
            op.token = null
            true
        } else {
            op.failed = true
            mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                presentationActive = false, sessionUnresolved = true,
                reason = "Fullscreen ownership could not be resolved")
            false
        }
    }
    private fun block(op: Operation, reason: String) {
        if (!isCurrent(op)) return
        op.terminal = true
        mutableState.value = mutableState.value.copy(phase = RewardedPhase.BLOCKED, presentationActive = false, reason = reason)
    }
    private suspend fun terminal(op: Operation, result: PresentationTerminal) {
        if (!isCurrent(op) || op.terminal) return
        op.terminalResult = result
        var trackingCancellation: CancellationException? = null
        if (result == PresentationTerminal.DISMISSED) try { resolveTracking(op, result) }
            catch (e: CancellationException) { trackingCancellation = e }
        val token = op.token
        if (token != null && !withContext(NonCancellable) { gate.release(token) }) {
            op.failed = true
            mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                sessionUnresolved = true, reason = "Fullscreen ownership could not be resolved")
            trackingCancellation?.let { throw it }
            return
        }
        op.token = null
        op.terminal = true
        if (result == PresentationTerminal.FAILED) try { resolveTracking(op, result) }
            catch (e: CancellationException) { trackingCancellation = e }
        // A callback is definitive even if invocation threw after entering the SDK.
        if (!op.settling && !op.earned) op.failed = false
        mutableState.value = mutableState.value.copy(presentationActive = false,
            phase = if (op.failed || op.trackingFailed) RewardedPhase.RECOVERY_REQUIRED else if (op.settling) RewardedPhase.PERSISTING else RewardedPhase.COMPLETED,
            sessionUnresolved = op.failed || op.trackingFailed,
            reason = if (op.trackingFailed) "Test advertisement policy tracking unresolved" else if (result == PresentationTerminal.FAILED) "Test advertisement failed" else null)
        if (!op.failed && !op.trackingFailed && !op.settling) scope.launch { yield(); prepare(op.target.id) }
        trackingCancellation?.let { throw it }
    }
    private fun earned(op: Operation) {
        if (!isCurrent(op) || op.earned) return
        op.earned = true
        op.settling = true
        scope.launch { settle(op) }
    }
    private suspend fun settle(op: Operation) {
        if (!isCurrent(op)) return
        op.settling = true
        mutableState.value = mutableState.value.copy(phase = RewardedPhase.PERSISTING, sessionUnresolved = true)
        try {
            val repo = environment.repository
            val snapshot = repo.rewardRecoverySnapshot()
            if (snapshot.presentationId != null || snapshot.eventId != null || snapshot.pendingEvidence != null ||
                snapshot.hasUnconfirmedEvidence) error("Commercial evidence is not accepted in test accounting")
            if (snapshot.sessionId != null && (snapshot.sessionId != op.ids.sessionId || snapshot.lessonId != op.target.id))
                error("Another reward session is present")
            if (snapshot.sessionId == null) {
                // Duplicate is checked before session association, including after an ambiguous write.
                val prior = repo.recordEarnedReward(op.target, op.ids.eventId, op.ids.sessionId)
                if (prior != RewardResult.DUPLICATE) {
                    if (prior != RewardResult.STALE_TARGET) error("Original test reward is unresolved")
                    val fresh = repo.rewardRecoverySnapshot()
                    if (fresh.sessionId == null && fresh.lessonId != op.target.id &&
                        fresh.presentationId == null && fresh.eventId == null &&
                        fresh.pendingEvidence == null && !fresh.hasUnconfirmedEvidence) {
                        op.settling = false
                        op.failed = false
                        mutableState.value = mutableState.value.copy(
                            phase = if (op.trackingFailed) RewardedPhase.RECOVERY_REQUIRED else if (op.terminal) RewardedPhase.COMPLETED else RewardedPhase.AWAITING_REWARD,
                            sessionUnresolved = op.trackingFailed, reason = if (op.trackingFailed) "Test advertisement policy tracking unresolved" else "Original test target changed")
                        return
                    }
                    if (!eligible(op.target, true)) error("Original target changed")
                    if (repo.beginRewardSession(op.target, op.ids.sessionId) != RewardSessionResult.STARTED)
                        error("Could not reserve original test session")
                } else {
                    settled(op); return
                }
            }
            when (repo.recordEarnedReward(op.target, op.ids.eventId, op.ids.sessionId)) {
                RewardResult.PROGRESS, RewardResult.ACTIVATED, RewardResult.DEFERRED, RewardResult.DUPLICATE -> {
                    // DEFERRED can also mean no write. Confirm the exact event is present.
                    if (repo.recordEarnedReward(op.target, op.ids.eventId, op.ids.sessionId) != RewardResult.DUPLICATE)
                        error("Test reward write is not confirmed")
                    settled(op)
                }
                else -> error("Original test reward could not be recorded")
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            op.failed = true
            op.settling = false
            mutableState.value = mutableState.value.copy(phase = RewardedPhase.RECOVERY_REQUIRED,
                sessionUnresolved = true, reason = "Test reward needs recovery")
        } finally { op.settling = false }
    }
    private fun settled(op: Operation) {
        op.failed = false
        op.settling = false
        mutableState.value = mutableState.value.copy(phase = if (op.trackingFailed) RewardedPhase.RECOVERY_REQUIRED else if (op.terminal) RewardedPhase.COMPLETED else RewardedPhase.AWAITING_REWARD,
            sessionUnresolved = op.trackingFailed, evidenceAcknowledged = true, settlementConfirmed = true,
            rewardRevision = mutableState.value.rewardRevision + 1,
            reason = if (op.trackingFailed) "Test advertisement policy tracking unresolved" else null)
        if (op.terminal && !op.trackingFailed) scope.launch { yield(); prepare(op.target.id) }
    }
    override fun recover(): Boolean {
        val op = current ?: return false
        if (op.trackingFailed && op.token == null && !working && !op.settling) {
            working = true
            scope.launch {
                try {
                    if (resolveTracking(op, op.terminalResult)) {
                        mutableState.value = mutableState.value.copy(
                            phase = if (op.failed) RewardedPhase.RECOVERY_REQUIRED else if (op.terminalResult != null) RewardedPhase.COMPLETED else RewardedPhase.BLOCKED,
                            sessionUnresolved = op.failed, reason = if (op.failed) "Test reward needs recovery" else null)
                    }
                } finally { working = false }
            }
            return true
        }
        val cleanup = pendingSelectionCleanup
        if (cleanup != null) {
            if (!isCurrent(op) || working) return false
            working = true
            scope.launch {
                try {
                    cleanup.resolveNeverInvoked()
                    pendingSelectionCleanup = null
                    op.failed = false
                    mutableState.value = mutableState.value.copy(phase = RewardedPhase.BLOCKED,
                        sessionUnresolved = false, reason = "Test advertisement cancelled",
                        rewardRevision = mutableState.value.rewardRevision + 1)
                } catch (e: CancellationException) { throw e }
                  catch (_: Exception) { /* Keep the exact cleanup for another retry. */ }
                finally { working = false }
            }
            return true
        }
        if (!isCurrent(op) || !op.earned || !op.failed || op.settling || working) return false
        op.settling = true
        scope.launch { settle(op) }
        return true
    }
}
