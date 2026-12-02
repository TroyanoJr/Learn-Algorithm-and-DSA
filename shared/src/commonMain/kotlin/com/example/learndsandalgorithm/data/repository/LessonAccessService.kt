package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.FreeLessonCatalog
import com.example.learndsandalgorithm.domain.model.LessonAccess
import com.example.learndsandalgorithm.domain.model.PassKind
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Authorization is valid only for the lesson and service that issued it. */
class LessonSession internal constructor(internal val issuer: LessonAccessService, val lesson: Lesson,
    val access: LessonAccess)

data class LessonAccessDecision(val lesson: Lesson, val access: LessonAccess, val allowed: Boolean)

data class AccessPassInfo(val kind: PassKind, val targetId: String, val title: String, val expiresAtMillis: Long)
data class PendingUnlockInfo(val kind: PassKind, val targetId: String, val title: String, val earned: Int, val required: Int)
data class LessonAccessPresentation(
    val premium: Boolean,
    val storageAvailable: Boolean,
    val enforcementEnabled: Boolean,
    val evaluatedAtMillis: Long,
    val decisions: Map<String, LessonAccessDecision>,
    val passes: List<AccessPassInfo>,
    val pending: List<PendingUnlockInfo>,
    val premiumVerificationAvailable: Boolean = true
)

internal fun buildAccessPresentation(
    topics: List<Topic>, lessons: List<Lesson>, snapshot: MonetizationRepository.EntitlementSnapshot, enforcementEnabled: Boolean
): LessonAccessPresentation {
    val topicMap = topics.associateBy { it.id }
    val lessonMap = lessons.filter { it.topicId in topicMap }.associateBy { it.id }
    val decisions = lessonMap.mapValues { (_, lesson) ->
        val access = snapshot.access(lesson)
        LessonAccessDecision(lesson, access, !enforcementEnabled || access != LessonAccess.LOCKED)
    }
    val restrictedLessons = lessonMap.filterValues { it.id !in FreeLessonCatalog.lessonIds }
    val restrictedTopics = restrictedLessons.values.map { it.topicId }.toSet()
    val passes = snapshot.activeLessonPasses.mapNotNull { (id, expires) ->
        restrictedLessons[id]?.let { AccessPassInfo(PassKind.LESSON, id, it.title, expires) }
    } + snapshot.activeTopicPasses.mapNotNull { (id, expires) ->
        topicMap[id]?.takeIf { id in restrictedTopics }?.let { AccessPassInfo(PassKind.TOPIC, id, it.title, expires) }
    }
    val pending = snapshot.pendingLessonProgress.mapNotNull { (id, earned) ->
        restrictedLessons[id]?.let { PendingUnlockInfo(PassKind.LESSON, id, it.title, earned, PassKind.LESSON.rewardsRequired) }
    } + snapshot.pendingTopicProgress.mapNotNull { (id, earned) ->
        topicMap[id]?.takeIf { id in restrictedTopics }?.let { PendingUnlockInfo(PassKind.TOPIC, id, it.title, earned, PassKind.TOPIC.rewardsRequired) }
    }
    return LessonAccessPresentation(snapshot.premium, snapshot.temporaryPassesAvailable, enforcementEnabled,
        snapshot.evaluatedAtMillis, decisions, passes, pending, snapshot.premiumVerificationAvailable)
}

class LessonAccessService(
    private val content: ContentRepository,
    private val monetization: MonetizationRepository,
    val enforcementEnabled: Boolean = false
) {
    private var active: LessonSession? = null
    fun currentTimeMillis(): Long = monetization.currentTimeMillis()

    /** Reads one synchronized entitlement snapshot and validates all display targets against the catalog. */
    suspend fun presentation(): LessonAccessPresentation {
        val topics = content.getTopics()
        val lessons = topics.flatMap { topic ->
            content.getLessonsByTopic(topic.id).filter { it.topicId == topic.id }
        }
        return presentation(topics, lessons)
    }

    internal suspend fun presentation(topics: List<Topic>, lessons: List<Lesson>): LessonAccessPresentation =
        buildAccessPresentation(topics, lessons, monetization.entitlementSnapshot(), enforcementEnabled)

    suspend fun decisions(): Map<String, LessonAccessDecision> = presentation().decisions

    /** Returns a candidate without changing the active session. Unknown IDs fail closed. */
    suspend fun authorize(lessonId: String): LessonSession? = when (val result = evaluate(lessonId)) {
        is LessonAuthorization.Allowed -> result.session
        else -> null
    }

    internal suspend fun evaluate(lessonId: String): LessonAuthorization {
        val lesson = content.getLessonById(lessonId) ?: return LessonAuthorization.Invalid
        if (lesson.id != lessonId || content.getTopics().none { it.id == lesson.topicId } ||
            content.getLessonsByTopic(lesson.topicId).none { it == lesson }) return LessonAuthorization.Invalid
        val snapshot = monetization.entitlementSnapshot()
        val access = snapshot.access(lesson)
        if (!enforcementEnabled || access != LessonAccess.LOCKED)
            return LessonAuthorization.Allowed(LessonSession(this, lesson, access))
        return if (snapshot.premiumVerificationAvailable && snapshot.temporaryPassesAvailable)
            LessonAuthorization.Restricted else LessonAuthorization.Unavailable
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

internal sealed interface LessonAuthorization {
    data class Allowed(val session: LessonSession) : LessonAuthorization
    data object Restricted : LessonAuthorization
    data object Invalid : LessonAuthorization
    data object Unavailable : LessonAuthorization
}

sealed interface LessonRouteResult {
    data class Opened(val session: LessonSession) : LessonRouteResult
    data class Denied(val lessonId: String) : LessonRouteResult
    data object Invalid : LessonRouteResult
    data object Unavailable : LessonRouteResult
    data object Stale : LessonRouteResult
}

/** Latest request wins; denial never revokes the current session. */
class LessonRouteAuthorizer(private val access: LessonAccessService) {
    private var generation = 0L
    suspend fun request(lessonId: String, prepare: suspend (LessonSession) -> Unit = {},
        isCurrent: () -> Boolean = { true }): LessonRouteResult {
        val request = ++generation
        val result = try { access.evaluate(lessonId) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { LessonAuthorization.Unavailable }
        currentCoroutineContext().ensureActive()
        if (generation != request || !isCurrent()) return LessonRouteResult.Stale
        return when (result) {
            is LessonAuthorization.Allowed -> {
                try { prepare(result.session) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { return if (generation == request && isCurrent()) LessonRouteResult.Unavailable else LessonRouteResult.Stale }
                currentCoroutineContext().ensureActive()
                if (generation != request || !isCurrent()) return LessonRouteResult.Stale
                access.activate(result.session)
                LessonRouteResult.Opened(result.session)
            }
            LessonAuthorization.Restricted -> LessonRouteResult.Denied(lessonId)
            LessonAuthorization.Invalid -> LessonRouteResult.Invalid
            LessonAuthorization.Unavailable -> LessonRouteResult.Unavailable
        }
    }
    fun cancelPending() { generation++ }
    fun close() { cancelPending(); access.close() }
}
