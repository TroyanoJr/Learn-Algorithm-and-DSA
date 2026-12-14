package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.domain.model.PassKind
import com.example.learndsandalgorithm.domain.model.PassTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex

/** A screen can request an ad, but the process owner retains acquisition and settlement. */
interface LearnRewardedAcquisition {
    val state: StateFlow<RewardedState>
    val targetLessonId: StateFlow<String?>
    fun canRequest(lessonId: String): Boolean
    suspend fun verifyAvailability(lessonId: String): Boolean
    fun prepare(lessonId: String) {}
    fun request(lessonId: String): Boolean
    fun request(lessonId: String, intent: RewardedPresentationIntent): Boolean
    fun recover(): Boolean
}

class LearnRewardedProcess<H : Any, A : Any>(
    private val owner: RewardedProcessOwner<H, A>,
    private val processScope: CoroutineScope
) : LearnRewardedAcquisition {
    init { require(owner.hasTrackingBoundary) { "Learn Rewarded requires a tracking boundary" } }
    private val requestLock = Mutex()
    private var pendingSelectionCleanup: RewardedPresentationIntent? = null
    private var pendingNeverInvokedRecovery: RewardedPresentationIntent? = null
    private val mutableTarget = MutableStateFlow<String?>(null)
    override val targetLessonId = mutableTarget.asStateFlow()
    override val state: StateFlow<RewardedState> = owner.coordinator.state

    /** Read-only mode-transition guard; it does not resolve or cancel an operation. */
    fun hasUnresolvedOperation(): Boolean {
        val current = state.value
        return requestLock.isLocked || current.presentationActive || current.sessionUnresolved || current.progressPending ||
            current.phase !in setOf(RewardedPhase.IDLE, RewardedPhase.BLOCKED, RewardedPhase.COMPLETED)
    }

    override fun canRequest(lessonId: String): Boolean {
        val current = state.value
        return processScope.isActive && owner.acceptsCommercialRewards() && !requestLock.isLocked &&
            lessonId.isNotBlank() && lessonId == lessonId.trim() &&
            current.phase in setOf(RewardedPhase.IDLE, RewardedPhase.BLOCKED, RewardedPhase.COMPLETED) &&
            !current.presentationActive && !current.sessionUnresolved && !current.progressPending
    }

    override fun request(lessonId: String): Boolean = request(lessonId, RewardedPresentationIntent())

    override fun request(lessonId: String, intent: RewardedPresentationIntent): Boolean {
        if (!intent.isActive() || !canRequest(lessonId) || !requestLock.tryLock()) return false
        val current = state.value
        if (!intent.isActive() || !owner.acceptsCommercialRewards() || current.phase !in setOf(RewardedPhase.IDLE, RewardedPhase.BLOCKED, RewardedPhase.COMPLETED) ||
            current.presentationActive || current.sessionUnresolved || current.progressPending) {
            requestLock.unlock(); return false
        }
        mutableTarget.value = lessonId
        val job = processScope.launch {
            val result = try {
                owner.coordinator.acquire(PassTarget(PassKind.LESSON, lessonId), intent::isActive, intent)
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable) {
                    val state = owner.coordinator.state.value
                    if (state.phase == RewardedPhase.BLOCKED && !state.presentationActive && !state.sessionUnresolved) {
                        try {
                            intent.resolveNeverInvoked()
                            owner.coordinator.selectionCleanupCompleted()
                        } catch (_: Exception) {
                            pendingSelectionCleanup = intent
                            owner.coordinator.selectionCleanupFailed()
                        }
                    }
                }
                throw cancelled
            }
            if (result.phase == RewardedPhase.RECOVERY_REQUIRED && !result.presentationActive) {
                // The coordinator retains an unresolved pre-invocation operation. Do not
                // clear its target until recovery establishes a safe never-invoked result.
                pendingNeverInvokedRecovery = intent
            }
            if (result.phase == RewardedPhase.BLOCKED) {
                try {
                    intent.resolveNeverInvoked()
                    owner.coordinator.selectionCleanupCompleted()
                }
                catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) {
                    pendingSelectionCleanup = intent
                    owner.coordinator.selectionCleanupFailed()
                }
            }
        }
        job.invokeOnCompletion { requestLock.unlock() }
        return true
    }

    override suspend fun verifyAvailability(lessonId: String): Boolean = canRequest(lessonId) && owner.availableForRequest()

    override fun prepare(lessonId: String) {
        if (canRequest(lessonId)) processScope.launch {
            if (verifyAvailability(lessonId)) owner.coordinator.prepareAd()
        }
    }

    override fun recover(): Boolean {
        if (!processScope.isActive || !requestLock.tryLock()) return false
        val cleanup = pendingSelectionCleanup
        if (cleanup != null) {
            val job = processScope.launch {
                try {
                    cleanup.resolveNeverInvoked()
                    pendingSelectionCleanup = null
                    owner.coordinator.selectionCleanupCompleted()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                  catch (_: Exception) { owner.coordinator.selectionCleanupFailed() }
            }
            job.invokeOnCompletion { requestLock.unlock() }
            return true
        }
        val current = state.value
        if (current.phase != RewardedPhase.RECOVERY_REQUIRED && !current.progressPending) {
            requestLock.unlock(); return false
        }
        val job = processScope.launch {
            val result = owner.coordinator.recover()
            val pending = pendingNeverInvokedRecovery
            if (pending != null && result.phase in setOf(RewardedPhase.BLOCKED, RewardedPhase.IDLE) &&
                !result.presentationActive && !result.sessionUnresolved) {
                try {
                    pending.resolveNeverInvoked()
                    pendingNeverInvokedRecovery = null
                    owner.coordinator.selectionCleanupCompleted()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                  catch (_: Exception) {
                    pendingNeverInvokedRecovery = null
                    pendingSelectionCleanup = pending
                    owner.coordinator.selectionCleanupFailed()
                }
            }
        }
        job.invokeOnCompletion { requestLock.unlock() }
        return true
    }
}
