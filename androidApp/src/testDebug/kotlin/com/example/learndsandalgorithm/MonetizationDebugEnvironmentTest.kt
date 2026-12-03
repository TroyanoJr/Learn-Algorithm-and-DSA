package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonRouteAuthorizer
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.data.repository.SettingsProgressRepository
import com.example.learndsandalgorithm.data.repository.PlaybackPreferencesRepository
import com.example.learndsandalgorithm.core.AppContainer
import com.russhwolf.settings.MapSettings
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import org.junit.Assert.*
import org.junit.Test

class MonetizationDebugEnvironmentTest {
    private val topic = Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 1)
    private val lessons = (1..5).map { Lesson("lesson_arrays_$it", "arrays", "Lesson $it", it, 20, "") }
    private val content = object : ContentRepository {
        override suspend fun getTopics() = listOf(topic)
        override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
        override suspend fun getLessonById(id: String) = lessons.firstOrNull { it.id == id }
        override suspend fun getLessonContent(lesson: Lesson) = ""
        override suspend fun getQuestionsByTopic(topicId: String) = emptyList<Question>()
        override suspend fun getQuestionsByLessonId(lessonId: String) = emptyList<Question>()
    }

    @Test fun actionGuardRejectsOverlapsAndReleasesOnCancellation() = runBlocking {
        val runner = DebugActionRunner(this)
        val release = CompletableDeferred<Unit>()
        val first = requireNotNull(runner.start { release.await() })
        assertTrue(runner.busy)
        assertNull(runner.start { fail("overlapping action executed") })
        first.cancelAndJoin()
        assertFalse(runner.busy)
        requireNotNull(runner.start { }).join()
        assertFalse(runner.busy)
    }

    @Test fun cancellationFromRepositoryIsNotReportedAsUnavailable() = runBlocking {
        val cancellingContent = object : ContentRepository by content {
            override suspend fun getLessonById(id: String): Lesson? { throw CancellationException("cancelled") }
        }
        val env = MonetizationDebugEnvironment(cancellingContent)
        try {
            env.simulatedReward(env.lesson, "session", "event")
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
    }

    @Test fun allScenariosAreIndependentAndRespectRepositoryValidation() = runBlocking {
        val env = MonetizationDebugEnvironment(content)
        for (scenario in DebugScenario.entries) {
            env.apply(scenario)
            val snapshot = env.repository.entitlementSnapshot()
            assertEquals(scenario != DebugScenario.STORAGE_FAILURE, snapshot.temporaryPassesAvailable)
            assertEquals(scenario != DebugScenario.PREMIUM_FAILURE, snapshot.premiumVerificationAvailable)
            if (scenario != DebugScenario.STORAGE_FAILURE && scenario != DebugScenario.PREMIUM_FAILURE) {
                val lesson = env.repository.status(env.lesson)
                val topicStatus = env.repository.status(env.topic)
                when (scenario) {
                    DebugScenario.LESSON_PARTIAL, DebugScenario.CONFLICT -> assertEquals(1, lesson.earned)
                    DebugScenario.LESSON_READY, DebugScenario.PROTECTED -> assertEquals(PassLifecycle.READY, lesson.lifecycle)
                    DebugScenario.LESSON_ACTIVE -> {
                        assertEquals(PassLifecycle.ACTIVE, lesson.lifecycle)
                        assertTrue(env.repository.previewPendingTarget(env.lesson).matchesPendingTarget)
                    }
                    DebugScenario.TOPIC_PARTIAL -> assertEquals(2, topicStatus.earned)
                    DebugScenario.TOPIC_READY -> assertEquals(PassLifecycle.READY, topicStatus.lifecycle)
                    DebugScenario.TOPIC_ACTIVE -> {
                        assertEquals(PassLifecycle.ACTIVE, topicStatus.lifecycle)
                        assertTrue(env.repository.previewPendingTarget(env.topic).matchesPendingTarget)
                    }
                    DebugScenario.EXPIRED -> assertEquals(PassLifecycle.EXPIRED, lesson.lifecycle)
                    DebugScenario.EXHAUSTED -> { assertEquals(0, lesson.remainingOpportunities); assertEquals(0, topicStatus.remainingOpportunities) }
                    DebugScenario.OVERLAP -> assertEquals(LessonAccess.TOPIC_PASS, env.repository.access(env.lesson.id))
                    DebugScenario.PREMIUM -> assertEquals(LessonAccess.PREMIUM, env.repository.access(env.lesson.id))
                    else -> Unit
                }
            }
        }
        env.apply(DebugScenario.FREE)
        assertEquals(LessonAccess.LOCKED, env.repository.access(env.lesson.id))
        assertEquals(LessonAccess.FREE, env.repository.access("lesson_arrays_1"))
    }

    @Test fun debugResetAndFailureDoNotTouchRealStorage() = runBlocking {
        var real: String? = null
        var realWrites = 0
        var realPremium = false
        val realStorage = object : MonetizationStorage {
            override fun read() = real
            override fun write(record: String) { realWrites++; real = record }
        }
        val env = MonetizationDebugEnvironment(content)
        val progress = SettingsProgressRepository(MapSettings())
        val preferences = PlaybackPreferencesRepository(MapSettings())
        val normal = AppContainer(realStorage, premiumProvider = PremiumEntitlementProvider { realPremium },
            progressOverride = progress, playbackOverride = preferences)
        val debug = AppContainer(env.storage, true, env.clock, env.premium, progress, preferences)
        preferences.setDefaultSpeed(1.5f)
        progress.markLessonCompleted("lesson_arrays_1", 20)
        progress.saveQuestionAnswer("lesson_arrays_1", "question", 2)
        env.apply(DebugScenario.LESSON_PARTIAL)
        realStorage.write(requireNotNull(env.storage.read()))
        val realRecord = real
        val initialWrites = realWrites
        env.apply(DebugScenario.LESSON_ACTIVE)
        assertTrue(debug.monetizationRepository.entitlementSnapshot().activeLessonPasses.containsKey(env.lesson.id))
        env.apply(DebugScenario.STORAGE_FAILURE)
        env.premium.enabled = true
        assertTrue(debug.monetizationRepository.entitlementSnapshot().premium)
        assertFalse(normal.monetizationRepository.entitlementSnapshot().premium)
        env.apply(DebugScenario.FREE)
        env.clock.advance(60_000)
        assertEquals(SimulatedRewardOutcome.Recorded(RewardResult.PROGRESS), env.simulatedReward(env.lesson, "isolation-session", "isolation-event"))
        assertEquals(realRecord, realStorage.read())
        assertEquals(initialWrites, realWrites)
        assertFalse(realPremium)
        assertSame(progress, debug.progressRepository)
        assertSame(progress, normal.progressRepository)
        assertSame(preferences, debug.playbackPreferences)
        assertSame(preferences, normal.playbackPreferences)
        assertEquals(setOf("lesson_arrays_1"), normal.progressRepository.getCompletedLessonIds())
        assertEquals(20, normal.progressRepository.getTotalXp())
        assertEquals(mapOf("question" to 2), normal.progressRepository.getQuestionAnswers("lesson_arrays_1"))
        assertEquals(1.5f, normal.playbackPreferences.getDefaultSpeed(), 0f)
        assertFalse(env.repository.entitlementSnapshot().premium)
    }

    @Test fun simulatedRewardsUseRepositorySessionsAndClock() = runBlocking {
        val env = MonetizationDebugEnvironment(content)
        val progress = SettingsProgressRepository(MapSettings())
        env.apply(DebugScenario.LESSON_PARTIAL)
        assertEquals(SimulatedRewardOutcome.Recorded(RewardResult.ACTIVATED), env.simulatedReward(env.lesson, "manual-session", "manual-event"))
        assertEquals(0, progress.getTotalXp())
        assertEquals(RewardResult.DUPLICATE, env.repository.recordEarnedReward(env.lesson, "manual-event", "manual-session"))
        val access = LessonAccessService(content, env.repository, true)
        assertTrue(access.authorize(env.lesson.id) != null)
        env.clock.advance(PassKind.LESSON.durationMillis)
        assertNull(access.authorize(env.lesson.id))
    }

    @Test fun protectedAndConflictingTargetsUseProductionRules() = runBlocking {
        val env = MonetizationDebugEnvironment(content)
        env.apply(DebugScenario.CONFLICT)
        assertEquals(PendingSelectionResult.CONFLICT, env.repository.selectPendingTarget(env.otherLesson))
        env.apply(DebugScenario.PROTECTED)
        assertEquals(PendingSelectionResult.PROTECTED, env.repository.selectPendingTarget(env.otherLesson))
    }

    @Test fun simulatedRewardReportsRejectionsAndFailuresAtTheirActualStage() = runBlocking {
        val env = MonetizationDebugEnvironment(content)
        env.apply(DebugScenario.CONFLICT)
        assertEquals(SimulatedRewardOutcome.Selection(PendingSelectionResult.CONFLICT),
            env.simulatedReward(env.otherLesson, "new-session", "event"))
        env.apply(DebugScenario.PROTECTED)
        assertEquals(SimulatedRewardOutcome.Selection(PendingSelectionResult.PROTECTED),
            env.simulatedReward(env.otherLesson, "new-session", "event"))
        env.apply(DebugScenario.LESSON_PARTIAL)
        assertEquals(SimulatedRewardOutcome.Session(RewardSessionResult.REUSED_ID),
            env.simulatedReward(env.lesson, "debug-session-0", "event"))
        env.apply(DebugScenario.STORAGE_FAILURE)
        assertTrue(env.simulatedReward(env.lesson, "session", "event") is SimulatedRewardOutcome.Unavailable)
        env.apply(DebugScenario.LESSON_PARTIAL)
        assertEquals(SimulatedRewardOutcome.Recorded(RewardResult.DUPLICATE),
            env.simulatedReward(env.lesson, "new-duplicate-session", "debug-event-0"))
        env.apply(DebugScenario.LESSON_PARTIAL)
        assertEquals(SimulatedRewardOutcome.Recorded(RewardResult.ACTIVATED),
            env.simulatedReward(env.lesson, "valid-session", "valid-event"))
    }

    @Test fun simulatedRewardExposesDeferredEarnedCallback() = runBlocking {
        var lookups = 0
        lateinit var env: MonetizationDebugEnvironment
        val changingContent = object : ContentRepository by content {
            override suspend fun getLessonById(id: String): Lesson? {
                lookups++
                if (lookups == 3) env.premium.enabled = true
                return content.getLessonById(id)
            }
        }
        env = MonetizationDebugEnvironment(changingContent)
        env.apply(DebugScenario.LESSON_PARTIAL)
        env.premium.enabled = false
        lookups = 0
        assertEquals(SimulatedRewardOutcome.Recorded(RewardResult.DEFERRED),
            env.simulatedReward(env.lesson, "deferred-session", "deferred-event"))
        assertEquals(2, env.repository.progress(env.lesson).earned)
    }

    @Test fun activePassExpirationsUseTheirOwnKindDurations() = runBlocking {
        val env = MonetizationDebugEnvironment(content)
        for (scenario in listOf(DebugScenario.LESSON_ACTIVE, DebugScenario.TOPIC_ACTIVE, DebugScenario.OVERLAP)) {
            env.apply(scenario)
            val snapshot = env.repository.entitlementSnapshot()
            if (scenario != DebugScenario.TOPIC_ACTIVE)
                assertEquals(DebugClock.BASE_TIME + PassKind.LESSON.durationMillis,
                    snapshot.activeLessonPasses[env.lesson.id])
            if (scenario != DebugScenario.LESSON_ACTIVE)
                assertEquals(DebugClock.BASE_TIME + PassKind.TOPIC.durationMillis,
                    snapshot.activeTopicPasses[env.topic.id])
        }
    }

    @Test fun failuresAreIndependentAndReturningToNormalDoesNotLeakEntitlements() = runBlocking {
        val env = MonetizationDebugEnvironment(content)
        env.apply(DebugScenario.STORAGE_FAILURE)
        env.premium.enabled = true
        var snapshot = env.repository.entitlementSnapshot()
        assertTrue(snapshot.premium)
        assertTrue(snapshot.premiumVerificationAvailable)
        assertFalse(snapshot.temporaryPassesAvailable)
        env.apply(DebugScenario.PREMIUM_FAILURE)
        snapshot = env.repository.entitlementSnapshot()
        assertFalse(snapshot.premiumVerificationAvailable)
        assertTrue(snapshot.temporaryPassesAvailable)

        env.apply(DebugScenario.PREMIUM)
        val debugAccess = LessonAccessService(content, env.repository, true)
        val debugRoutes = LessonRouteAuthorizer(debugAccess)
        val debugSession = (debugRoutes.request(env.lesson.id) as LessonRouteResult.Opened).session
        debugRoutes.close()
        assertFalse(debugAccess.isActive(debugSession, env.lesson.id))
        val normalStorage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val normalRepository = MonetizationRepository(content, normalStorage)
        assertFalse(normalRepository.entitlementSnapshot().premium)
        assertEquals(LessonAccess.LOCKED, normalRepository.access(env.lesson.id))
        assertNotNull(LessonAccessService(content, normalRepository).authorize(env.lesson.id))
    }
}
