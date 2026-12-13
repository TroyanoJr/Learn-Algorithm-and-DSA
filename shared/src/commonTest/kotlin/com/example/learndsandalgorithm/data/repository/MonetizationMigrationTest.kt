package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.Json
import kotlin.test.*

class MonetizationMigrationTest {
    @Test fun lessonPassConfigurationUsesApprovedValues() {
        assertEquals(2, PassKind.LESSON.rewardsRequired)
        assertEquals(43_200_000L, PassKind.LESSON.durationMillis)
    }
    private val lesson = Lesson("locked", "arrays", "Locked", 1, 0, "")
    private val other = Lesson("other", "arrays", "Other", 2, 0, "")
    private val third = Lesson("third", "arrays", "Third", 3, 0, "")
    private val content = object : ContentRepository by productionTestContentRepository() {
        override suspend fun getLessonById(id: String) = listOf(lesson, other, third).find { it.id == id }
        override suspend fun getTopics() = listOf(Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 1))
        override suspend fun getLessonsByTopic(topicId: String) = if (topicId == "arrays") listOf(lesson, other, third) else emptyList()
    }
    private class Storage(var record: String?) : MonetizationStorage {
        var failWrites = false
        var writes = 0
        override fun read() = record
        override fun write(record: String) { if (failWrites) error("write failed"); writes++; this.record = record }
    }
    private val clock = MonetizationClock { 1_000_000L }
    private val target = PassTarget(PassKind.LESSON, "locked")

    @Test fun v3MigrationToV5PreservesLessonAndSharedHistoryAndDropsTopicState() = runBlocking {
        val storage = Storage("""{"version":3,"lessonPasses":{"other":2000000},"topicPasses":{"arrays":3000000},"lessonProgress":{"locked":1},"topicProgress":{"arrays":4},"rewardEvents":["lesson-event","topic-event"],"lessonActivations":1,"topicActivations":1,"pendingLesson":"locked","pendingTopic":"arrays","lessonInFlight":"lesson-session","topicInFlight":"topic-session","usedSessionIds":["lesson-session","topic-session"]}""")
        val repository = MonetizationRepository(content, storage, clock)
        assertEquals(LessonAccess.LESSON_PASS, repository.access("other"))
        assertEquals(LessonAccess.LOCKED, repository.access("locked"))
        assertEquals(2_000_000L, repository.progress(PassTarget(PassKind.LESSON, "other")).expiresAtMillis)
        assertEquals(1, repository.progress(target).earned)
        val migrated = requireNotNull(storage.record)
        val fields = Json.parseToJsonElement(migrated).jsonObject
        assertEquals("5", fields.getValue("version").toString())
        assertEquals(Json.parseToJsonElement("""{"other":2000000}"""), fields.getValue("lessonPasses"))
        assertEquals(Json.parseToJsonElement("""{"locked":1}"""), fields.getValue("lessonProgress"))
        assertEquals(setOf("\"lesson-event\"", "\"topic-event\""), fields.getValue("rewardEvents").jsonArray.map { it.toString() }.toSet())
        assertEquals("1", fields.getValue("lessonActivations").toString())
        assertEquals("\"locked\"", fields.getValue("pendingLesson").toString())
        assertEquals("\"lesson-session\"", fields.getValue("lessonInFlight").toString())
        assertEquals(setOf("\"lesson-session\"", "\"topic-session\""), fields.getValue("usedSessionIds").jsonArray.map { it.toString() }.toSet())
        assertTrue(fields.keys.none { it.startsWith("topic", ignoreCase = true) || it == "pendingTopic" })
        assertEquals(RewardResult.DUPLICATE, repository.recordEarnedReward(target, "topic-event", "lesson-session"))
        assertEquals(RewardResult.DEFERRED, repository.recordEarnedReward(target, "new-event", "lesson-session"))
        assertEquals(2, repository.progress(target).earned)
        val recreated = MonetizationRepository(content, storage, clock)
        assertEquals(2, recreated.progress(target).earned)
        assertEquals(RewardSessionResult.REUSED_ID, recreated.beginRewardSession(target, "topic-session"))
        assertEquals(2_000_000L, recreated.progress(PassTarget(PassKind.LESSON, "other")).expiresAtMillis)
    }

    @Test fun migrationWriteFailurePreservesOriginalRecord() = runBlocking {
        val original = """{"version":2,"lessonPasses":{},"topicPasses":{"arrays":3000000},"lessonProgress":{},"topicProgress":{"arrays":1},"rewardEvents":["old"],"lessonActivations":0,"topicActivations":1}"""
        val storage = Storage(original).also { it.failWrites = true }
        val repository = MonetizationRepository(content, storage, clock)
        assertFailsWith<MonetizationStorageException> { repository.status(target) }
        assertFalse(repository.entitlementSnapshot().temporaryPassesAvailable)
        assertEquals(original, storage.record)
        storage.failWrites = false
        assertEquals(AcquisitionEligibility.ELIGIBLE, repository.status(target).eligibility)
        assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(target))
    }

    @Test fun concurrentLegacyReadsMigrateOnceAndV5ReadsRemainReadOnly() = runBlocking {
        val storage = Storage("""{"version":2,"lessonPasses":{},"topicPasses":{"arrays":3000000},"lessonProgress":{"locked":1},"topicProgress":{},"rewardEvents":["old"],"lessonActivations":0,"topicActivations":1}""")
        val repositories = List(16) { MonetizationRepository(content, storage, clock) }
        val ready = List(repositories.size) { CompletableDeferred<Unit>() }
        val start = CompletableDeferred<Unit>()
        val reads = repositories.mapIndexed { index, repository -> async(Dispatchers.Default) {
            ready[index].complete(Unit)
            start.await()
            repository.progress(target)
        } }
        ready.forEach { it.await() }
        start.complete(Unit)
        assertTrue(reads.awaitAll().all { it.earned == 1 })
        assertEquals(1, storage.writes)
        val migrated = storage.record
        assertEquals("5", Json.parseToJsonElement(requireNotNull(migrated)).jsonObject.getValue("version").toString())
        assertEquals(LessonAccess.LOCKED, repositories.first().access("other"))
        assertEquals(1, MonetizationRepository(content, storage, clock).progress(target).earned)
        assertEquals(migrated, storage.record)
        assertEquals(1, storage.writes)
    }

    @Test fun v4RecordRemainsReadableWithoutWriting() = runBlocking {
        val original = """{"version":4,"lessonPasses":{"other":2000000},"lessonProgress":{"locked":1},"rewardEvents":["old-event"],"lessonActivations":1,"pendingLesson":"locked","lessonInFlight":"old-session","usedSessionIds":["old-session"],"legacyConflicts":false}"""
        val storage = Storage(original)
        val repository = MonetizationRepository(content, storage, clock)
        assertEquals(LessonAccess.LESSON_PASS, repository.access("other"))
        assertEquals(1, repository.progress(target).earned)
        assertEquals(1, repository.status(target).remainingOpportunities)
        assertEquals(RewardResult.DUPLICATE, repository.recordEarnedReward(target, "old-event", "old-session"))
        assertEquals("old-session", repository.rewardRecoverySnapshot().sessionId)
        assertEquals(original, storage.record)
        assertEquals(0, storage.writes)
    }

    @Test fun legacyOverlapsPreserveExpirationsAndForbidFurtherActivation() = runBlocking {
        val storage = Storage("""{"version":2,"lessonPasses":{"locked":2000000,"other":3000000},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":1,"topicActivations":0}""")
        val repository = MonetizationRepository(content, storage, clock)
        assertEquals(2_000_000L, repository.progress(target).expiresAtMillis)
        assertEquals(3_000_000L, repository.progress(PassTarget(PassKind.LESSON, "other")).expiresAtMillis)
        assertEquals(1, repository.status(target).remainingOpportunities)
        val thirdTarget = PassTarget(PassKind.LESSON, third.id)
        assertEquals(AcquisitionEligibility.ANOTHER_LESSON_ACTIVE, repository.status(thirdTarget).eligibility)
        assertEquals(PendingSelectionResult.INELIGIBLE, repository.selectPendingTarget(thirdTarget))
        assertEquals(RewardSessionResult.INELIGIBLE, repository.beginRewardSession(thirdTarget, "third-session"))
        assertEquals(RewardResult.DEFERRED, repository.activateEarned(target))
        assertEquals(2_000_000L, repository.progress(target).expiresAtMillis)
    }

    @Test fun legacyFlagDoesNotBypassStructuralValidation() = runBlocking {
        val invalid = listOf(
            """{"version":4,"lessonPasses":{},"lessonProgress":{"":1},"rewardEvents":[],"lessonActivations":0,"pendingLesson":null,"lessonInFlight":null,"usedSessionIds":[],"legacyConflicts":true}""",
            """{"version":4,"lessonPasses":{},"lessonProgress":{},"rewardEvents":[],"lessonActivations":0,"pendingLesson":"locked","lessonInFlight":"missing","usedSessionIds":[],"legacyConflicts":true}""",
            """{"version":4,"lessonPasses":{},"lessonProgress":{},"rewardEvents":[],"lessonActivations":3,"pendingLesson":null,"lessonInFlight":null,"usedSessionIds":[],"legacyConflicts":true}"""
        )
        for (record in invalid) {
            val storage = Storage(record)
            assertFailsWith<MonetizationStorageException> { MonetizationRepository(content, storage, clock).status(target) }
            assertEquals(record, storage.record)
            assertEquals(0, storage.writes)
        }
    }

    @Test fun ordinaryV4TargetSwitchNeverCreatesLegacyConflicts() = runBlocking {
        val storage = Storage(null)
        val repository = MonetizationRepository(content, storage, clock)
        val second = PassTarget(PassKind.LESSON, other.id)
        assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(target))
        assertEquals(RewardSessionResult.STARTED, repository.beginRewardSession(target, "session"))
        assertEquals(RewardResult.PROGRESS, repository.recordEarnedReward(target, "event", "session"))
        assertEquals(PendingSelectionResult.CONFLICT, repository.selectPendingTarget(second))
        val preview = repository.previewPendingTarget(second)
        assertEquals(PendingSelectionResult.SELECTED,
            repository.selectPendingTarget(second, preview.conflictingProgress, preview.rewardEventCount))
        val fields = Json.parseToJsonElement(requireNotNull(storage.record)).jsonObject
        assertEquals("false", fields.getValue("legacyConflicts").toString())
        assertTrue(repository.pendingProgress(PassKind.LESSON).isEmpty())
    }

    @Test fun v1PreservesLessonProgressAndConservativeActivationHistory() = runBlocking {
        val storage = Storage("""{"version":1,"lessonPasses":{"other":2000000},"topicPasses":{"arrays":500},"lessonProgress":{"locked":1},"topicProgress":{"arrays":1},"rewardEvents":["old-event"]}""")
        val repository = MonetizationRepository(content, storage, clock)
        assertEquals(2_000_000L, repository.progress(PassTarget(PassKind.LESSON, "other")).expiresAtMillis)
        assertEquals(1, repository.progress(target).earned)
        assertEquals(0, repository.status(target).remainingOpportunities)
        val migrated = storage.record
        assertEquals(RewardResult.DUPLICATE, repository.recordEarnedReward(target, "old-event", "unused"))
        assertEquals(migrated, storage.record)
        assertEquals(1, MonetizationRepository(content, storage, clock).progress(target).earned)
        assertEquals(migrated, storage.record)
    }

    @Test fun removedTopicSessionCannotBlockNewLessonAcquisition() = runBlocking {
        val storage = Storage("""{"version":3,"lessonPasses":{},"topicPasses":{},"lessonProgress":{},"topicProgress":{"arrays":1},"rewardEvents":["old-topic-event"],"lessonActivations":0,"topicActivations":0,"pendingLesson":null,"pendingTopic":"arrays","lessonInFlight":null,"topicInFlight":"old-topic-session","usedSessionIds":["old-topic-session"]}""")
        val repository = MonetizationRepository(content, storage, clock)
        assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(target))
        assertEquals(RewardSessionResult.REUSED_ID, repository.beginRewardSession(target, "old-topic-session"))
        assertEquals(RewardSessionResult.STARTED, repository.beginRewardSession(target, "new-session-1"))
        assertEquals(RewardResult.DUPLICATE, repository.recordEarnedReward(target, "old-topic-event", "new-session-1"))
        assertEquals(RewardResult.PROGRESS, repository.recordEarnedReward(target, "new-event-1", "new-session-1"))
        assertEquals(RewardSessionResult.STARTED, repository.beginRewardSession(target, "new-session-2"))
        assertEquals(RewardResult.ACTIVATED, repository.recordEarnedReward(target, "new-event-2", "new-session-2"))
        assertEquals(LessonAccess.LOCKED, repository.access("other"))
    }

    @Test fun v2KeepsConflictingLessonRewardsWhileRemovingTopicConflict() = runBlocking {
        val storage = Storage("""{"version":2,"lessonPasses":{},"topicPasses":{"arrays":3000000},"lessonProgress":{"locked":2,"other":1},"topicProgress":{"arrays":4},"rewardEvents":["old"],"lessonActivations":0,"topicActivations":1,"pendingTopic":"arrays"}""")
        val repository = MonetizationRepository(content, storage, clock)
        assertEquals(mapOf("locked" to 2, "other" to 1), repository.pendingProgress(PassKind.LESSON))
        assertEquals(PendingSelectionResult.PROTECTED, repository.selectPendingTarget(PassTarget(PassKind.LESSON, "other")))
        assertEquals(PendingSelectionResult.SELECTED, repository.prioritizeLegacyEarned(target))
        assertEquals(RewardResult.ACTIVATED, repository.activateEarned(target))
        assertEquals(1, repository.progress(PassTarget(PassKind.LESSON, "other")).earned)
        assertEquals(LessonAccess.LOCKED, repository.access("other"))
    }

    @Test fun unsupportedAndCorruptRecordsAreNotOverwritten() = runBlocking {
        for (record in listOf("{}", "{broken", """{"version":99}""", """{"version":4,"lessonPasses":{},"lessonProgress":{},"rewardEvents":[],"lessonActivations":0,"pendingLesson":null,"lessonInFlight":null}""")) {
            val storage = Storage(record)
            val repository = MonetizationRepository(content, storage, clock)
            assertFailsWith<MonetizationStorageException> { repository.status(target) }
            assertEquals(record, storage.record)
        }
    }

    @Test fun v4RejectsOverlappingPassesAndConflictingPendingProgress() = runBlocking {
        val records = listOf(
            """{"version":4,"lessonPasses":{"locked":2000000,"other":2000000},"lessonProgress":{},"rewardEvents":[],"lessonActivations":2,"pendingLesson":null,"lessonInFlight":null,"usedSessionIds":[],"legacyConflicts":false}""",
            """{"version":4,"lessonPasses":{},"lessonProgress":{"locked":1,"other":1},"rewardEvents":[],"lessonActivations":0,"pendingLesson":"locked","lessonInFlight":null,"usedSessionIds":[],"legacyConflicts":false}"""
        )
        for (record in records) {
            val storage = Storage(record)
            assertFailsWith<MonetizationStorageException> { MonetizationRepository(content, storage, clock).status(target) }
            assertEquals(record, storage.record)
        }
    }
    @Test fun ambiguousV4ExpiredPassAndEmptyPendingTargetArePreservedUntilConfirmedSwitch() = runBlocking {
        val original = """{"version":4,"lessonPasses":{"locked":999999},"lessonProgress":{},"rewardEvents":["old-1","old-2"],"lessonActivations":1,"pendingLesson":"locked","lessonInFlight":null,"usedSessionIds":["old-s1","old-s2"],"legacyConflicts":false}"""
        val storage = Storage(original)
        val repo = MonetizationRepository(content, storage, clock)
        val next = PassTarget(PassKind.LESSON, "other")
        val preview = repo.previewPendingTarget(next)
        assertEquals(mapOf("locked" to 0), preview.conflictingProgress)
        assertEquals(original, storage.record)
        assertEquals(0, storage.writes)
        assertEquals(PendingSelectionResult.CONFLICT, repo.selectPendingTarget(next))
        assertEquals(original, storage.record)
        assertEquals(PendingSelectionResult.SELECTED,
            repo.selectPendingTarget(next, preview.conflictingProgress, preview.rewardEventCount))
        assertEquals(999999L, repo.progress(target).expiresAtMillis)
        assertEquals(RewardSessionResult.REUSED_ID, repo.beginRewardSession(next, "old-s1"))
        assertEquals(1, repo.status(next).remainingOpportunities)
    }

}
