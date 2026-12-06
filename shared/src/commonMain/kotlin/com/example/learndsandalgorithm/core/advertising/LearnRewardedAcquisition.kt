package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.domain.model.PassKind
import com.example.learndsandalgorithm.domain.model.PassTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex

/** A screen can request an ad, but the process owner retains acquisition and settlement. */
sealed interface LearnRewardedAcquisition {
    val state: StateFlow<RewardedState>
    val targetLessonId: StateFlow<String?>
    fun canRequest(lessonId: String): Boolean
    suspend fun verifyAvailability(lessonId: String): Boolean
    fun request(lessonId: String): Boolean
    fun recover(): Boolean
}

class LearnRewardedProcess<H : Any, A : Any>(
    private val owner: RewardedProcessOwner<H, A>,
    private val processScope: CoroutineScope
) : LearnRewardedAcquisition {
    init { require(owner.hasTrackingBoundary) { "Learn Rewarded requires a tracking boundary" } }
    private val requestLock = Mutex()
    private val mutableTarget = MutableStateFlow<String?>(null)
    override val targetLessonId = mutableTarget.asStateFlow()
    override val state: StateFlow<RewardedState> = owner.coordinator.state

    override fun canRequest(lessonId: String): Boolean {
        val current = state.value
        return processScope.isActive && owner.acceptsCommercialRewards() && !requestLock.isLocked &&
            lessonId.isNotBlank() && lessonId == lessonId.trim() &&
            current.phase in setOf(RewardedPhase.IDLE, RewardedPhase.BLOCKED, RewardedPhase.COMPLETED) &&
            !current.presentationActive && !current.sessionUnresolved && !current.progressPending
    }

    override fun request(lessonId: String): Boolean {
        if (!canRequest(lessonId) || !requestLock.tryLock()) return false
        val current = state.value
        if (!owner.acceptsCommercialRewards() || current.phase !in setOf(RewardedPhase.IDLE, RewardedPhase.BLOCKED, RewardedPhase.COMPLETED) ||
            current.presentationActive || current.sessionUnresolved || current.progressPending) {
            requestLock.unlock(); return false
        }
        mutableTarget.value = lessonId
        val job = processScope.launch { owner.coordinator.acquire(PassTarget(PassKind.LESSON, lessonId)) }
        job.invokeOnCompletion { requestLock.unlock() }
        return true
    }

    override suspend fun verifyAvailability(lessonId: String): Boolean = canRequest(lessonId) && owner.availableForRequest()

    override fun recover(): Boolean {
        if (!processScope.isActive || !requestLock.tryLock()) return false
        val current = state.value
        if (current.phase != RewardedPhase.RECOVERY_REQUIRED && !current.progressPending) {
            requestLock.unlock(); return false
        }
        val job = processScope.launch { owner.coordinator.recover() }
        job.invokeOnCompletion { requestLock.unlock() }
        return true
    }
}
