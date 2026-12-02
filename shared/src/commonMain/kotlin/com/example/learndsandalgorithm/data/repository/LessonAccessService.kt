package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.LessonAccess
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Authorization is valid only for the lesson and service that issued it. */
class LessonSession internal constructor(internal val issuer: LessonAccessService, val lesson: Lesson,
    val access: LessonAccess)

data class LessonAccessDecision(val lesson: Lesson, val access: LessonAccess, val allowed: Boolean)

class LessonAccessService(
    private val content: ContentRepository,
    private val monetization: MonetizationRepository,
    val enforcementEnabled: Boolean = false
) {
    private var active: LessonSession? = null

    /** Canonical catalog and entitlement data are each read once per bulk decision. */
    suspend fun decisions(): Map<String, LessonAccessDecision> {
        val topics = content.getTopics()
        val canonical = topics.flatMap { topic ->
            content.getLessonsByTopic(topic.id).filter { it.topicId == topic.id }
        }
        val snapshot = monetization.entitlementSnapshot()
        return canonical.associate { lesson ->
            val access = snapshot.access(lesson)
            lesson.id to LessonAccessDecision(lesson, access, !enforcementEnabled || access != LessonAccess.LOCKED)
        }
    }

    /** Returns a candidate without changing the active session. Unknown IDs fail closed. */
    suspend fun authorize(lessonId: String): LessonSession? {
        val lesson = content.getLessonById(lessonId) ?: return null
        if (lesson.id != lessonId || content.getTopics().none { it.id == lesson.topicId } ||
            content.getLessonsByTopic(lesson.topicId).none { it == lesson }) return null
        val snapshot = monetization.entitlementSnapshot()
        val access = snapshot.access(lesson)
        return if (!enforcementEnabled || access != LessonAccess.LOCKED) LessonSession(this, lesson, access) else null
    }

    internal fun activate(session: LessonSession) {
        require(session.issuer === this)
        active = session
    }
    fun isActive(session: LessonSession?, lessonId: String): Boolean =
        session != null && session.issuer === this && active === session && session.lesson.id == lessonId
    fun activeSessionFor(lessonId: String?): LessonSession? = active?.takeIf { it.lesson.id == lessonId }
    fun close() { active = null }
}

sealed interface LessonRouteResult {
    data class Opened(val session: LessonSession) : LessonRouteResult
    data class Denied(val lessonId: String) : LessonRouteResult
    data object Stale : LessonRouteResult
}

/** Latest request wins; denial never revokes the current session. */
class LessonRouteAuthorizer(private val access: LessonAccessService) {
    private var generation = 0L
    suspend fun request(lessonId: String): LessonRouteResult {
        val request = ++generation
        val session = access.authorize(lessonId)
        currentCoroutineContext().ensureActive()
        if (generation != request) return LessonRouteResult.Stale
        if (session == null) return LessonRouteResult.Denied(lessonId)
        access.activate(session)
        return LessonRouteResult.Opened(session)
    }
    fun cancelPending() { generation++ }
    fun close() { cancelPending(); access.close() }
}
