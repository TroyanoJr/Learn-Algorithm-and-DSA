package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.data.repository.MonetizationClock
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.serialization.json.*
import kotlinx.coroutines.CancellationException

internal sealed interface SimulatedRewardOutcome {
    data class Selection(val result: PendingSelectionResult) : SimulatedRewardOutcome
    data class Session(val result: RewardSessionResult) : SimulatedRewardOutcome
    data class Recorded(val result: RewardResult) : SimulatedRewardOutcome
    data class Unavailable(val stage: String, val detail: String) : SimulatedRewardOutcome
}

internal enum class DebugScenario(val label: String) {
    FREE("Free user"), PREMIUM("Lifetime Premium"), LESSON_PARTIAL("Lesson Pass — Partial"),
    LESSON_READY("Lesson Pass — Ready"), LESSON_ACTIVE("Lesson Pass — Active"),
    TOPIC_PARTIAL("Topic Pass — Partial"), TOPIC_READY("Topic Pass — Ready"),
    TOPIC_ACTIVE("Topic Pass — Active"), EXPIRED("Expired Pass"),
    EXHAUSTED("Acquisition Limits Exhausted"), STORAGE_FAILURE("Monetization Storage Unavailable"),
    PREMIUM_FAILURE("Premium Verification Unavailable"), CONFLICT("Pending Target Conflict"),
    PROTECTED("Protected Pending Target"), OVERLAP("Overlapping Passes")
}

internal class DebugMonetizationStorage : MonetizationStorage {
    private var value: String? = null
    @Volatile var unavailable = false
    @Synchronized override fun read(): String? { check(!unavailable); return value }
    @Synchronized override fun write(record: String) { check(!unavailable); value = record }
    @Synchronized fun reset(record: String? = null) { unavailable = false; value = record }
}

internal class DebugClock : MonetizationClock {
    @Volatile var time = BASE_TIME
    override fun nowMillis() = time
    fun advance(millis: Long) { require(millis >= 0 && time <= Long.MAX_VALUE - millis); time += millis }
    companion object { const val BASE_TIME = 1_700_000_000_000L }
}

internal class DebugPremium : PremiumEntitlementProvider {
    @Volatile var enabled = false
    @Volatile var unavailable = false
    override suspend fun hasVerifiedLifetimePremium(): Boolean { check(!unavailable); return enabled }
}

/** Scenario state is stored only in this process-local debug storage, never in platform preferences. */
internal class MonetizationDebugEnvironment(private val content: ContentRepository) {
    val storage = DebugMonetizationStorage()
    val clock = DebugClock()
    val premium = DebugPremium()
    val repository = MonetizationRepository(content, storage, clock, premium)
    var scenario = DebugScenario.FREE
        private set
    val lesson = PassTarget(PassKind.LESSON, "lesson_arrays_4")
    val otherLesson = PassTarget(PassKind.LESSON, "lesson_arrays_5")
    val topic = PassTarget(PassKind.TOPIC, "arrays")

    suspend fun apply(value: DebugScenario) {
        require(content.getLessonById(lesson.id)?.topicId == topic.id && lesson.id !in FreeLessonCatalog.lessonIds)
        require(content.getLessonById(otherLesson.id)?.topicId == topic.id && otherLesson.id !in FreeLessonCatalog.lessonIds)
        require(content.getTopics().any { it.id == topic.id })
        val now = DebugClock.BASE_TIME
        val lessonFuture = now + PassKind.LESSON.durationMillis
        val topicFuture = now + PassKind.TOPIC.durationMillis
        val expired = now - 1
        val lessonCount = when (value) {
            DebugScenario.LESSON_PARTIAL, DebugScenario.CONFLICT -> 1
            DebugScenario.LESSON_READY, DebugScenario.PROTECTED -> 2
            else -> 0
        }
        val topicCount = when (value) {
            DebugScenario.TOPIC_PARTIAL -> 2
            DebugScenario.TOPIC_READY -> 4
            else -> 0
        }
        val lessonPasses = when (value) {
            DebugScenario.LESSON_ACTIVE, DebugScenario.OVERLAP -> mapOf(lesson.id to lessonFuture)
            DebugScenario.EXPIRED -> mapOf(lesson.id to expired)
            // Lesson passes cannot overlap, so the earlier activation expired at least a day first.
            DebugScenario.EXHAUSTED -> mapOf(lesson.id to expired - PassKind.LESSON.durationMillis, otherLesson.id to expired)
            else -> emptyMap()
        }
        val topicPasses = when (value) {
            DebugScenario.TOPIC_ACTIVE, DebugScenario.OVERLAP -> mapOf(topic.id to topicFuture)
            DebugScenario.EXHAUSTED -> mapOf(topic.id to expired)
            else -> emptyMap()
        }
        val historyCount = lessonCount + topicCount + lessonPasses.size * 2 + topicPasses.size * 4
        val record = buildJsonObject {
            put("version", 3)
            putJsonObject("lessonPasses") { lessonPasses.forEach { (id, end) -> put(id, end) } }
            putJsonObject("topicPasses") { topicPasses.forEach { (id, end) -> put(id, end) } }
            putJsonObject("lessonProgress") { if (lessonCount > 0) put(lesson.id, lessonCount) }
            putJsonObject("topicProgress") { if (topicCount > 0) put(topic.id, topicCount) }
            putJsonArray("rewardEvents") { repeat(historyCount) { add("debug-event-$it") } }
            put("lessonActivations", lessonPasses.size)
            put("topicActivations", topicPasses.size)
            val pendingLesson = if (lessonCount > 0) lesson.id else lessonPasses.keys.lastOrNull()
            val pendingTopic = if (topicCount > 0 || topicPasses.isNotEmpty()) topic.id else null
            put("pendingLesson", pendingLesson?.let(::JsonPrimitive) ?: JsonNull)
            put("pendingTopic", pendingTopic?.let(::JsonPrimitive) ?: JsonNull)
            put("lessonInFlight", JsonNull); put("topicInFlight", JsonNull)
            putJsonArray("usedSessionIds") { repeat(historyCount) { add("debug-session-$it") } }
        }.toString()
        storage.reset(record)
        clock.time = now
        premium.enabled = value == DebugScenario.PREMIUM
        premium.unavailable = value == DebugScenario.PREMIUM_FAILURE
        storage.unavailable = value == DebugScenario.STORAGE_FAILURE
        scenario = value
        if (!storage.unavailable && !premium.unavailable) {
            repository.status(lesson); repository.status(topic)
        }
    }

    suspend fun simulatedReward(target: PassTarget, sessionId: String, eventId: String): SimulatedRewardOutcome {
        var stage = "target selection"
        try {
            val selection = repository.selectPendingTarget(target)
            if (selection != PendingSelectionResult.SELECTED) return SimulatedRewardOutcome.Selection(selection)
            stage = "session creation"
            val started = repository.beginRewardSession(target, sessionId)
            if (started != RewardSessionResult.STARTED) return SimulatedRewardOutcome.Session(started)
            stage = "reward recording"
            return SimulatedRewardOutcome.Recorded(repository.recordEarnedReward(target, eventId, sessionId))
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { return SimulatedRewardOutcome.Unavailable(stage, e.message ?: "Unavailable") }
    }
}
