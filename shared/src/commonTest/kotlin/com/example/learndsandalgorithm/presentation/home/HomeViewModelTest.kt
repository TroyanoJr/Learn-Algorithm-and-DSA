package com.example.learndsandalgorithm.presentation.home

import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.FreeLessonCatalog
import com.example.learndsandalgorithm.domain.model.GeneralQuestionAccessCatalog
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class HomeViewModelTest {
    @Test fun eachHomeRefreshReadsEachTopicOnceAndUsesFreshCatalog(): Unit = runBlocking {
        val source = productionTestContentRepository()
        val counts = mutableMapOf<String, Int>()
        var excludeFirstArrayLesson = false
        val content = object : ContentRepository by source {
            override suspend fun getLessonsByTopic(topicId: String): List<com.example.learndsandalgorithm.domain.model.Lesson> {
                counts[topicId] = (counts[topicId] ?: 0) + 1
                return source.getLessonsByTopic(topicId).filterNot {
                    excludeFirstArrayLesson && it.id == "lesson_arrays_1"
                }
            }
        }
        val model = HomeViewModel(content, MockProgressRepository(), mainDispatcher = Dispatchers.Unconfined)
        try {
            val initial = withTimeout(10_000) { model.uiState.first { !it.isLoading } }
            assertEquals(source.getTopics().map { it.id }.toSet(), counts.keys)
            assertTrue(counts.values.all { it == 1 })
            assertEquals(94, initial.dsTotalLessons + initial.algoTotalLessons)
            counts.clear()
            excludeFirstArrayLesson = true
            model.loadHomeData(refresh = true)
            val updated = withTimeout(10_000) { model.uiState.first { it.accessRefreshRevision > initial.accessRefreshRevision } }
            assertEquals(source.getTopics().map { it.id }.toSet(), counts.keys)
            assertTrue(counts.values.all { it == 1 })
            assertEquals(93, updated.dsTotalLessons + updated.algoTotalLessons)
            assertEquals(initial.dsTotalLessons - 1, updated.dsTotalLessons)
        } finally { model.dispose() }
    }
    @Test fun progressReadFailureHidesStatisticsAndSubsequentRefreshRecovers(): Unit = runBlocking {
        val content = productionTestContentRepository()
        val stored = MockProgressRepository().apply { markLessonCompleted("lesson_arrays_1", 25) }
        var fail = true
        val progress = object : ProgressRepository by stored {
            override fun getTotalXp(): Int {
                if (fail) error("unavailable")
                return stored.getTotalXp()
            }
        }
        val model = HomeViewModel(content, progress, mainDispatcher = Dispatchers.Unconfined)
        try {
            assertFalse(model.uiState.value.statisticsAvailable)
            assertFailsWith<IllegalStateException> { loadEducationalStats(progress, content) }
            fail = false
            model.loadHomeData(refresh = true)
            assertTrue(model.uiState.value.statisticsAvailable)
            assertEquals(loadEducationalStats(progress, content), model.uiState.value.userStats)
        } finally { model.dispose() }
    }
    @Test fun homeAndSettingsUsePersistedStatisticsAndRecoverFromStreakReadFailure(): Unit = runBlocking {
        val content = productionTestContentRepository()
        val clock = object : StudyClock {
            var day = 0L
            override fun nowMillis() = day * 86_400_000L
            override fun localDay(epochMillis: Long) = epochMillis / 86_400_000L
            override fun snapshotLocalDay(): (Long) -> Long = { it / 86_400_000L }
        }
        val stored = SettingsProgressRepository(com.russhwolf.settings.MapSettings(), clock)
        stored.markLessonCompleted("lesson_arrays_1", 25)
        stored.markLessonCompleted("obsolete_lesson", 75)
        var fail = false
        val progress = object : ProgressRepository by stored {
            override fun currentStudyStreak(): Int {
                if (fail) error("unavailable")
                return stored.currentStudyStreak()
            }
        }
        val model = HomeViewModel(content, progress, mainDispatcher = Dispatchers.Unconfined)
        try {
            assertEquals(0, loadEducationalStats(progress, content).streakDays)
            stored.recordStudyDay()
            clock.day = 1
            stored.recordStudyDay()
            model.loadHomeData(refresh = true)
            val expected = loadEducationalStats(progress, content)
            assertEquals(2, expected.streakDays)
            assertEquals(1, expected.completedLessons)
            assertEquals(100, expected.totalXp)
            assertEquals(expected, model.uiState.value.userStats)
            fail = true
            model.loadHomeData(refresh = true)
            assertNull(model.uiState.value.userStats.streakDays)
            assertNull(loadEducationalStats(progress, content).streakDays)
            assertEquals(2, stored.currentStudyStreak())
            fail = false
            model.loadHomeData(refresh = true)
            assertEquals(expected, model.uiState.value.userStats)
            assertEquals(expected, loadEducationalStats(progress, content))
            assertTrue("obsolete_lesson" in stored.getCompletedLessonIds())
        } finally { model.dispose() }
    }
    @Test fun commercialFailurePreservesEducationalStateAndSafePractice(): Unit = runBlocking {
        val content = productionTestContentRepository()
        val progress = MockProgressRepository().apply {
            markLessonCompleted("lesson_arrays_1", 25)
            markLessonCompleted("obsolete_lesson", 75)
        }
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val repository = MonetizationRepository(content, storage,
            premium = PremiumEntitlementProvider { error("verification unavailable") })
        val access = LessonAccessService(content, repository, enforcementEnabled = true)
        val quizzes = QuizAvailability(content, QuestionAccessResolver(content, repository), enforcementEnabled = true)
        val model = HomeViewModel(content, progress, quizzes, access, Dispatchers.Unconfined)
        try {
            val state = withTimeout(10_000) { model.uiState.first { !it.isLoading } }
            assertEquals(1, state.userStats.completedLessons)
            assertEquals(100, state.userStats.totalXp)
            assertEquals(0, state.userStats.streakDays)
            assertEquals(94, state.dsTotalLessons + state.algoTotalLessons)
            assertEquals(1, state.dsCompletedLessons + state.algoCompletedLessons)
            assertEquals(1, state.progress.overallProgress)
            assertEquals(19, state.topics.size)
            assertNull(state.verifiedPremium)
            assertFalse(state.accessInformationAvailable)
            val next = assertNotNull(state.continueLearning)
            assertTrue(next.lessonId in FreeLessonCatalog.lessonIds)
            assertFalse(next.isAllComplete)
            assertFalse(next.requiresUnlock)
            val practice = assertNotNull(state.recommendedPractice)
            val safePools = quizzes.generalQuestions(content.getTopics())
            assertEquals(safePools[practice.topicId]?.size, practice.questionCount)
            assertTrue(practice.questionCount > 0)
            assertTrue("obsolete_lesson" in progress.getCompletedLessonIds())
        } finally {
            model.dispose()
        }
    }
    @Test fun automaticRetryRecoversAfterEntireAccessPresentationFails(): Unit = runBlocking {
        val source = productionTestContentRepository()
        val progress = MockProgressRepository().apply { markLessonCompleted("lesson_arrays_1", 25) }
        var failed = true
        val accessContent = object : ContentRepository by source {
            override suspend fun getTopics(): List<Topic> {
                if (failed) error("catalog unavailable for access")
                return source.getTopics()
            }
        }
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = error("read-only test")
        }
        val repository = MonetizationRepository(source, storage, MonetizationClock { 1_000L })
        val model = HomeViewModel(source, progress, null, LessonAccessService(accessContent, repository, true), Dispatchers.Unconfined)
        try {
            val initial = withTimeout(10_000) { model.uiState.first { !it.isLoading } }
            assertNull(initial.accessEvaluatedAtMillis)
            assertFalse(initial.accessInformationAvailable)
            assertEquals(25, initial.userStats.totalXp)
            assertEquals(1, initial.userStats.completedLessons)
            assertTrue(assertNotNull(initial.continueLearning).lessonId in FreeLessonCatalog.lessonIds)
            var requestedDelay = 0L
            failed = false
            scheduleHomeRefresh(initial, 1_000L, wait = { requestedDelay = it },
                refresh = { model.loadHomeData(refresh = true) })
            val recovered = withTimeout(10_000) { model.uiState.first { it.accessRefreshRevision > initial.accessRefreshRevision } }
            assertEquals(60_000L, requestedDelay)
            assertTrue(recovered.accessInformationAvailable)
            assertEquals(initial.userStats.totalXp, recovered.userStats.totalXp)
            assertEquals(initial.userStats.completedLessons, recovered.userStats.completedLessons)
            assertEquals(1_000L, recovered.accessEvaluatedAtMillis)
            val expiry = recovered.copy(accessEvaluatedAtMillis = 1_000L, accessRefreshDelayMillis = 10_000L)
            assertEquals(4_000L, homeRefreshDelay(expiry, 7_000L))
            assertEquals(1L, homeRefreshDelay(expiry, 11_000L))
        } finally { model.dispose() }
    }

    @Test fun leavingForegroundCancelsScheduledRetry(): Unit = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var refreshed = false
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            scheduleHomeRefresh(HomeUiState(accessEvaluatedAtMillis = null), 1_000L,
                wait = { delay -> assertEquals(60_000L, delay); entered.complete(Unit); release.await() },
                refresh = { refreshed = true })
        }
        entered.await()
        waiting.cancel()
        release.complete(Unit)
        waiting.join()
        assertFalse(refreshed)
    }

    @Test fun cancelledHomeRefreshCannotOverwriteNewerResult(): Unit = runBlocking {
        val source = productionTestContentRepository()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var block = false
        val accessContent = object : ContentRepository by source {
            override suspend fun getTopics(): List<Topic> {
                if (block) {
                    entered.complete(Unit)
                    withContext(NonCancellable) { release.await() }
                    error("obsolete failure")
                }
                return source.getTopics()
            }
        }
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = error("read-only test")
        }
        val repository = MonetizationRepository(source, storage, MonetizationClock { 1_000L })
        val model = HomeViewModel(source, MockProgressRepository(), null,
            LessonAccessService(accessContent, repository, true), Dispatchers.Unconfined)
        try {
            val initial = withTimeout(10_000) { model.uiState.first { !it.isLoading } }
            block = true
            model.loadHomeData(refresh = true)
            entered.await()
            assertTrue(model.uiState.value.isRefreshing)
            model.cancelHomeLoad()
            assertFalse(model.uiState.value.isRefreshing)
            block = false
            model.loadHomeData(refresh = true)
            val newer = withTimeout(10_000) { model.uiState.first { it.accessRefreshRevision > initial.accessRefreshRevision } }
            release.complete(Unit)
            yield()
            assertEquals(newer.accessRefreshRevision, model.uiState.value.accessRefreshRevision)
            assertTrue(model.uiState.value.accessInformationAvailable)
        } finally { release.complete(Unit); model.dispose() }
    }

    @Test fun permanentlyFreeFallbackNeverIncludesRestrictedQuestions(): Unit = runBlocking {
        val content = productionTestContentRepository()
        val lessons = content.getLessonsByTopic("arrays")
        val questions = content.getQuestionsByTopic("arrays")
        val safe = permanentlyFreeGeneralQuestions("arrays", lessons, questions)
        assertTrue(safe.isNotEmpty())
        assertTrue(safe.all { question ->
            question.lessonId == null && GeneralQuestionAccessCatalog.requirements[question.id]?.any { group ->
                group.isNotEmpty() && group.all { it in FreeLessonCatalog.lessonIds && lessons.any { lesson -> lesson.id == it } }
            } == true
        })
        assertFalse(safe.any { it.id == "q_arrays_2" })
    }


    @Test fun homeRefreshRecoversPendingLessonBeforeReadingAllStatistics(): Unit = runBlocking {
        val backing = com.russhwolf.settings.MapSettings()
        var fail = false
        val settings = object : com.russhwolf.settings.Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("write unavailable")
                backing.putString(key, value)
            }
        }
        val clock = object : StudyClock {
            override fun nowMillis() = 100L
            override fun localDay(epochMillis: Long) = epochMillis / 86_400_000L
            override fun snapshotLocalDay(): (Long) -> Long = { it / 86_400_000L }
        }
        val repo = SettingsProgressRepository(settings, clock)
        val model = HomeViewModel(productionTestContentRepository(), repo, mainDispatcher = Dispatchers.Unconfined)
        try {
            fail = true
            assertEquals(CompletionResult.Unconfirmed, repo.completeLessonStudy("lesson_arrays_1", 25))
            model.loadHomeData(refresh = true)
            assertEquals(0, model.uiState.value.userStats.totalXp)
            assertEquals(0, model.uiState.value.userStats.streakDays)
            fail = false
            model.loadHomeData(refresh = true)
            val stats = model.uiState.value.userStats
            assertEquals(25, stats.totalXp)
            assertEquals(1, stats.completedLessons)
            assertEquals(1, stats.streakDays)
            assertEquals(CompletionResult.AlreadyCompleted, repo.completeLessonStudy("lesson_arrays_1", 25))
        } finally { model.dispose() }
    }

}
