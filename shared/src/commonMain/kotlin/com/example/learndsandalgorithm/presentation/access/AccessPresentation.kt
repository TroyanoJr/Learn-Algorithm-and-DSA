package com.example.learndsandalgorithm.presentation.access

import com.example.learndsandalgorithm.data.repository.AccessPassInfo
import com.example.learndsandalgorithm.data.repository.LessonAccessDecision
import com.example.learndsandalgorithm.data.repository.LessonAccessPresentation
import com.example.learndsandalgorithm.domain.model.PassKind
import com.example.learndsandalgorithm.domain.model.LessonAccess

internal enum class LessonIndicator { NORMAL, LOCKED, LESSON_PASS, TOPIC_PASS, UNAVAILABLE }

internal fun lessonIndicator(decision: LessonAccessDecision?, presentation: LessonAccessPresentation?,
    nowMillis: Long = presentation?.evaluatedAtMillis ?: 0L): LessonIndicator {
    if (presentation == null || decision == null) return LessonIndicator.UNAVAILABLE
    if (decision.access == LessonAccess.FREE) return LessonIndicator.NORMAL
    if (presentation.passes.any { it.kind == PassKind.LESSON && it.targetId == decision.lesson.id && it.expiresAtMillis > nowMillis })
        return LessonIndicator.LESSON_PASS
    if (presentation.passes.any { it.kind == PassKind.TOPIC && it.targetId == decision.lesson.topicId && it.expiresAtMillis > nowMillis })
        return LessonIndicator.TOPIC_PASS
    if (!presentation.enforcementEnabled || decision.access == LessonAccess.PREMIUM) return LessonIndicator.NORMAL
    return if (presentation.storageAvailable && presentation.premiumVerificationAvailable) LessonIndicator.LOCKED else LessonIndicator.UNAVAILABLE
}

internal data class LessonRowPresentation(val completed: Boolean, val indicator: LessonIndicator)

internal fun lessonRowPresentation(completed: Boolean, decision: LessonAccessDecision?,
    presentation: LessonAccessPresentation?, nowMillis: Long): LessonRowPresentation =
    LessonRowPresentation(completed, lessonIndicator(decision, presentation, nowMillis))

internal fun formatRemainingTime(expiresAtMillis: Long, nowMillis: Long): String {
    if (expiresAtMillis <= nowMillis) return "Expired"
    val remaining = expiresAtMillis - nowMillis
    if (remaining < 60_000L) return "< 1m"
    val totalMinutes = remaining / 60_000L
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

/** Re-read the entitlement snapshot at least every minute and exactly at an earlier expiry. */
internal fun accessRefreshDelay(presentation: LessonAccessPresentation, now: Long = presentation.evaluatedAtMillis): Long {
    return accessRefreshDelay(presentation.passes, now)
}

internal fun accessRefreshDelay(passes: List<AccessPassInfo>, now: Long): Long {
    val nextExpiry = passes.minOfOrNull { (it.expiresAtMillis - now).coerceAtLeast(1L) }
    return minOf(60_000L, nextExpiry ?: 60_000L)
}
