package com.example.learndsandalgorithm.domain.model

/** The source selected for a new session. Unknown lessons always resolve to Locked. */
enum class LessonAccess { FREE, PREMIUM, TOPIC_PASS, LESSON_PASS, LOCKED }

enum class PassKind(val rewardsRequired: Int, val durationMillis: Long) {
    LESSON(2, 24L * 60 * 60 * 1000),
    TOPIC(4, 24L * 60 * 60 * 1000)
}

data class PassTarget(val kind: PassKind, val id: String)
data class RewardProgress(val earned: Int, val required: Int, val expiresAtMillis: Long?)
enum class RewardResult { PROGRESS, ACTIVATED, DUPLICATE, ALREADY_ACTIVE, UNNECESSARY, INVALID_TARGET, DEFERRED, STALE_TARGET }

enum class PassLifecycle { NOT_STARTED, PARTIAL, READY, ACTIVE, EXPIRED }
enum class AcquisitionEligibility { ELIGIBLE, INVALID_TARGET, FREE, PREMIUM, ACTIVE, ANOTHER_LESSON_ACTIVE, EXHAUSTED, READY_TO_ACTIVATE }
data class PassStatus(val lifecycle: PassLifecycle?, val eligibility: AcquisitionEligibility, val earned: Int, val remainingOpportunities: Int, val expiresAtMillis: Long?)

enum class RewardSessionResult { STARTED, CANCELLED, INVALID_TARGET, INELIGIBLE, IN_FLIGHT, REUSED_ID, STALE_SESSION }

enum class PendingSelectionResult { SELECTED, CONFLICT, PROTECTED, IN_FLIGHT, INELIGIBLE, INVALID_TARGET }

/** A preview only. Pass both conflictingProgress and rewardEventCount to a confirmation;
 * the repository rechecks both under its lock. The count is a monotonic snapshot of persisted
 * reward events, preventing an older confirmation from discarding a replacement reward. */
data class PendingTargetPreview(
    val status: PassStatus,
    val conflictingProgress: Map<String, Int>,
    val protectedTargets: Set<String>,
    val rewardEventCount: Int,
    val matchesPendingTarget: Boolean = false
)

/** Implemented by a future trusted billing integration, not by a Settings boolean. */
fun interface PremiumEntitlementProvider {
    suspend fun hasVerifiedLifetimePremium(): Boolean
}
