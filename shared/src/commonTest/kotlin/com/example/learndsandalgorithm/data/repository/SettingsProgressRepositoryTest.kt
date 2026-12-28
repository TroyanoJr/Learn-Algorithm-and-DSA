package com.example.learndsandalgorithm.data.repository

import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import com.example.learndsandalgorithm.presentation.navigation.resetProgressIfConfirmed

class SettingsProgressRepositoryTest {
    @Test fun reorderedSearchLessonRetainsCompletionAndXp() = runBlocking {
        val settings = MapSettings()
        val stored = SettingsProgressRepository(settings)
        stored.markLessonCompleted("searching_4", 25)
        val content = productionTestContentRepository()
        assertEquals(5, content.getLessonById("searching_4")?.order)
        assertEquals(4, content.getLessonById("searching_5")?.order)
        val reopened = SettingsProgressRepository(settings)
        assertTrue("searching_4" in reopened.getCompletedLessonIds())
        assertFalse("searching_5" in reopened.getCompletedLessonIds())
        assertEquals(25, reopened.getTotalXp())
        assertEquals(CompletionResult.AlreadyCompleted, reopened.markLessonCompleted("searching_4", 25))
        assertEquals(25, reopened.getTotalXp())
    }
    @Test fun progressLockIsReentrantAndReleasedAfterFailure() {
        val lock = ProgressLock()
        assertEquals(42, lock.withLock { lock.withLock { 42 } })
        assertFailsWith<IllegalStateException> { lock.withLock { error("failure") } }
        assertEquals(7, lock.withLock { 7 })
    }

    @Test fun concurrentDuplicateCompletionAwardsXpOnceAcrossInstances() = runBlocking {
        val settings = MapSettings()
        val first = SettingsProgressRepository(settings)
        val second = SettingsProgressRepository(settings)
        val results = (0 until 30).map { index -> async(Dispatchers.Default) {
            (if (index % 2 == 0) first else second).markLessonCompleted("same_lesson", 50)
        } }.awaitAll()
        assertEquals(1, results.count { it is CompletionResult.Completed })
        assertEquals(29, results.count { it == CompletionResult.AlreadyCompleted })
        assertEquals(50, first.getTotalXp())
        assertEquals(setOf("same_lesson"), second.getCompletedLessonIds())
    }

    @Test fun authoritativeRecordPreservesLegacyAndResetCannotResurrect() {
        val settings = MapSettings().apply {
            putString("completed_lesson_ids", " old, second ")
            putInt("total_xp", 81)
            putString("lesson_answers_old", "q:1")
            putString("purchase_entitlement", "kept")
        }
        val repo = SettingsProgressRepository(settings)
        assertEquals(setOf("old", "second"), repo.getCompletedLessonIds())
        assertEquals(81, repo.getTotalXp())
        assertEquals(mapOf("q" to 1), repo.getQuestionAnswers("old"))
        settings.putInt("total_xp", 999)
        assertEquals(81, SettingsProgressRepository(settings).getTotalXp())
        repo.resetProgress()
        settings.putString("completed_lesson_ids", "old")
        settings.putInt("total_xp", 81)
        assertEquals(emptySet(), SettingsProgressRepository(settings).getCompletedLessonIds())
        assertEquals(0, repo.getTotalXp())
        assertEquals("kept", settings.getString("purchase_entitlement", ""))
    }

    @Test fun corruptAuthoritativeRecordNeverFallsBackToLegacy() {
        val settings = MapSettings().apply {
            putString("completed_lesson_ids", "old")
            putInt("total_xp", 10)
            putString("lesson_progress_v1", "broken")
        }
        val repo = SettingsProgressRepository(settings)
        assertFailsWith<IllegalArgumentException> { repo.getCompletedLessonIds() }
        assertEquals(CompletionResult.Unconfirmed, repo.markLessonCompleted("new", 20))
        assertFailsWith<IllegalArgumentException> { repo.resetProgress() }
        assertEquals("broken", settings.getString("lesson_progress_v1", ""))
    }

    @Test fun unreadableExistingRecordIsNeverReplacedByLegacy() {
        val backing = MapSettings().apply {
            putString("lesson_progress_v1", "existing")
            putString("completed_lesson_ids", "old")
            putInt("total_xp", 10)
        }
        val settings = object : Settings by backing {
            override fun getStringOrNull(key: String): String? =
                if (key == "lesson_progress_v1") null else backing.getStringOrNull(key)
        }
        val repo = SettingsProgressRepository(settings)
        assertFailsWith<IllegalStateException> { repo.getTotalXp() }
        assertEquals(CompletionResult.Unconfirmed, repo.markLessonCompleted("new", 10))
        assertEquals("existing", backing.getString("lesson_progress_v1", ""))
    }

    @Test fun completionResultReportsExactSaturatedAward() {
        val settings = MapSettings().apply { putInt("total_xp", Int.MAX_VALUE - 3) }
        val repo = SettingsProgressRepository(settings)
        assertEquals(CompletionResult.Completed("a", 3), repo.markLessonCompleted("a", 50))
        assertEquals(CompletionResult.AlreadyCompleted, repo.markLessonCompleted("a", 50))
        assertEquals(CompletionResult.Completed("b", 0), repo.markLessonCompleted("b", -2))
        assertEquals(Int.MAX_VALUE, repo.getTotalXp())
        assertEquals(setOf("a", "b"), repo.getCompletedLessonIds())
    }

    @Test fun failedWritesAndReadbackRecoverWithoutDoubleAward() {
        val backing = MapSettings()
        var mode = 0
        var failRead = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && mode == 1) error("before write")
                backing.putString(key, value)
                if (key == "educational_progress_v2" && mode == 2) error("after write")
                if (key == "educational_progress_v2" && mode == 3) failRead = true
            }
            override fun getStringOrNull(key: String): String? {
                if (key == "educational_progress_v2" && failRead) error("read failed")
                return backing.getStringOrNull(key)
            }
        }
        val repo = SettingsProgressRepository(settings)
        assertEquals(0, repo.getTotalXp())
        mode = 1
        assertEquals(CompletionResult.Unconfirmed, repo.markLessonCompleted("a", 10))
        assertFailsWith<IllegalStateException> { repo.updateLessonProgress("a", true) }
        mode = 2
        assertEquals(CompletionResult.Completed("a", 10), repo.markLessonCompleted("a", 10))
        mode = 3
        assertEquals(CompletionResult.Unconfirmed, repo.markLessonCompleted("b", 20))
        failRead = false; mode = 0
        assertEquals(CompletionResult.AlreadyCompleted, repo.markLessonCompleted("b", 20))
        assertEquals(setOf("a", "b"), repo.getCompletedLessonIds())
        assertEquals(30, repo.getTotalXp())
    }

    @Test fun separateRepositoriesSerializeCompletionUpdates(): Unit = runBlocking {
        val storage = MapSettings()
        val first = SettingsProgressRepository(storage)
        val second = SettingsProgressRepository(storage)
        (0 until 30).map { index -> async(Dispatchers.Default) {
            (if (index % 2 == 0) first else second).markLessonCompleted("concurrent_$index", 7)
        } }.awaitAll().forEach { assertIs<CompletionResult.Completed>(it) }
        assertEquals(30, first.getCompletedLessonIds().size)
        assertEquals(210, second.getTotalXp())
    }

    @Test fun migrationReadbackFailureRecoversStoredRecordWithoutAddingLegacyXp() {
        val backing = MapSettings().apply { putString("completed_lesson_ids", "old"); putInt("total_xp", 42) }
        var failRead = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                backing.putString(key, value)
                if (key == "educational_progress_v2") failRead = true
            }
            override fun getStringOrNull(key: String): String? {
                if (key == "educational_progress_v2" && failRead) error("readback unavailable")
                return backing.getStringOrNull(key)
            }
        }
        val repo = SettingsProgressRepository(settings)
        assertFailsWith<IllegalStateException> { repo.getTotalXp() }
        failRead = false
        backing.putInt("total_xp", 999)
        assertEquals(42, repo.getTotalXp())
        assertEquals(setOf("old"), repo.getCompletedLessonIds())
    }

    @Test fun interruptedMigrationPreservesLegacyAndRecovers() {
        val backing = MapSettings().apply { putString("completed_lesson_ids", "old"); putInt("total_xp", 42) }
        var fail = true
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("write unavailable")
                backing.putString(key, value)
            }
        }
        val repo = SettingsProgressRepository(settings)
        assertFailsWith<IllegalStateException> { repo.getTotalXp() }
        assertEquals("old", backing.getString("completed_lesson_ids", ""))
        fail = false
        assertEquals(42, repo.getTotalXp())
        assertEquals(setOf("old"), repo.getCompletedLessonIds())
    }

    @Test
    fun resetFailureIsNotReportedAsSuccess() {
        val backing = MockProgressRepository()
        val failing = object : ProgressRepository by backing {
            override fun resetProgress() { error("storage failure") }
        }
        assertFalse(resetProgressIfConfirmed(false, failing))
        assertFailsWith<IllegalStateException> { resetProgressIfConfirmed(true, failing) }
    }

    @Test
    fun resetRemovesOnlyLearningDataAndIsRepeatable() {
        val settings = MapSettings()
        val progress = SettingsProgressRepository(settings)
        val preferences = PlaybackPreferencesRepository(settings)
        progress.markLessonCompleted("old_lesson", 50)
        progress.saveQuestionAnswer("old_lesson", "q1", 1)
        progress.saveQuestionAnswer("unregistered_lesson", "q2", 0)
        progress.recordStudyDay()
        assertEquals(1, progress.currentStudyStreak())
        preferences.setDefaultSpeed(1.5f)
        settings.putString("purchase_entitlement", "preserve")
        assertFalse(resetProgressIfConfirmed(false, progress))
        assertEquals(50, progress.getTotalXp())
        assertEquals(mapOf("q1" to 1), progress.getQuestionAnswers("old_lesson"))
        assertTrue(resetProgressIfConfirmed(true, progress))
        progress.resetProgress()
        assertTrue(progress.getCompletedLessonIds().isEmpty())
        assertEquals(0, progress.getTotalXp())
        assertEquals(0, progress.currentStudyStreak())
        assertTrue(progress.getQuestionAnswers("old_lesson").isEmpty())
        assertTrue(progress.getQuestionAnswers("unregistered_lesson").isEmpty())
        assertEquals(1.5f, preferences.getDefaultSpeed())
        assertEquals("preserve", settings.getString("purchase_entitlement", ""))
    }

    @Test
    fun playbackPreferencePersistsAndRejectsInvalidValues() {
        val settings = MapSettings()
        assertEquals(1f, PlaybackPreferencesRepository(settings).getDefaultSpeed())
        PlaybackPreferencesRepository.supportedSpeeds.forEach { speed ->
            PlaybackPreferencesRepository(settings).setDefaultSpeed(speed)
            assertEquals(speed, PlaybackPreferencesRepository(settings).getDefaultSpeed())
        }
        settings.putString("default_playback_speed", "invalid")
        assertEquals(1f, PlaybackPreferencesRepository(settings).getDefaultSpeed())
        settings.putString("default_playback_speed", "3")
        assertEquals(1f, PlaybackPreferencesRepository(settings).getDefaultSpeed())
    }

    @Test
    fun testEmptyInitialState() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        assertTrue(repository.getCompletedLessonIds().isEmpty(), "Initial completed lessons should be empty")
        assertEquals(0, repository.getTotalXp(), "Initial total XP should be 0")
    }

    @Test
    fun testCompletingOneLessonStoresIdAndXp() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.markLessonCompleted("lesson_arrays_1", 50)

        assertEquals(setOf("lesson_arrays_1"), repository.getCompletedLessonIds())
        assertEquals(50, repository.getTotalXp())
    }

    @Test
    fun testCompletingSameLessonTwiceIsIdempotent() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.markLessonCompleted("lesson_arrays_1", 50)
        repository.markLessonCompleted("lesson_arrays_1", 50) // Duplicate call

        assertEquals(1, repository.getCompletedLessonIds().size, "Lesson ID should not be duplicated")
        assertEquals(setOf("lesson_arrays_1"), repository.getCompletedLessonIds())
        assertEquals(50, repository.getTotalXp(), "XP should not be duplicated")
    }

    @Test
    fun testCompletingMultipleLessonsAccumulatesXp() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.markLessonCompleted("lesson_arrays_1", 50)
        repository.markLessonCompleted("searching_1", 25)
        repository.markLessonCompleted("sorting_1", 15)

        assertEquals(setOf("lesson_arrays_1", "searching_1", "sorting_1"), repository.getCompletedLessonIds())
        assertEquals(90, repository.getTotalXp(), "XP should accumulate correctly (50 + 25 + 15)")
    }

    @Test
    fun testNewRepositoryInstanceReadsExistingStorage() {
        val sharedSettings = MapSettings()
        val repo1 = SettingsProgressRepository(sharedSettings)

        repo1.markLessonCompleted("lesson_arrays_1", 50)
        repo1.markLessonCompleted("searching_1", 25)

        // Create a separate repository instance sharing the same storage
        val repo2 = SettingsProgressRepository(sharedSettings)

        assertEquals(setOf("lesson_arrays_1", "searching_1"), repo2.getCompletedLessonIds())
        assertEquals(75, repo2.getTotalXp())
    }

    @Test
    fun testSaveAndRestoreAnsweredQuestion() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.saveQuestionAnswer("lesson_arrays_1", "q1", 0)

        val answers = repository.getQuestionAnswers("lesson_arrays_1")
        assertEquals(mapOf("q1" to 0), answers)
    }

    @Test
    fun testSaveAndRestoreIncorrectAnswerAsAnswered() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.saveQuestionAnswer("lesson_arrays_1", "q1", 3) // Option 3 is incorrect

        val answers = repository.getQuestionAnswers("lesson_arrays_1")
        assertEquals(mapOf("q1" to 3), answers)
        assertTrue(answers.containsKey("q1"), "Incorrect answer must count as answered")
    }

    @Test
    fun testAnswersIsolatedBetweenLessons() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.saveQuestionAnswer("lesson_arrays_1", "q1", 0)
        repository.saveQuestionAnswer("lesson_arrays_2", "q2", 1)

        assertEquals(mapOf("q1" to 0), repository.getQuestionAnswers("lesson_arrays_1"))
        assertEquals(mapOf("q2" to 1), repository.getQuestionAnswers("lesson_arrays_2"))
    }

    @Test
    fun testAnswersIsolatedBetweenQuestionIds() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.saveQuestionAnswer("lesson_arrays_1", "q1", 0)
        repository.saveQuestionAnswer("lesson_arrays_1", "q2", 2)

        val answers = repository.getQuestionAnswers("lesson_arrays_1")
        assertEquals(2, answers.size)
        assertEquals(0, answers["q1"])
        assertEquals(2, answers["q2"])
    }

    @Test
    fun testUpdatingExistingAnswerPreservesAnsweredStatus() {
        val settings = MapSettings()
        val repository = SettingsProgressRepository(settings)

        repository.saveQuestionAnswer("lesson_arrays_1", "q1", 1)
        repository.saveQuestionAnswer("lesson_arrays_1", "q1", 3) // Update answer

        val answers = repository.getQuestionAnswers("lesson_arrays_1")
        assertEquals(mapOf("q1" to 3), answers)
    }

    @Test
    fun testConcurrentCompletionKeepsEveryLessonAndXpAward() {
        runBlocking {
            val repository = SettingsProgressRepository(MapSettings())

            (1..40).map { index ->
                async(Dispatchers.Default) { repository.markLessonCompleted("lesson_$index", 10) }
            }.awaitAll()

            assertEquals(40, repository.getCompletedLessonIds().size)
            assertEquals(400, repository.getTotalXp())
        }
    }

    @Test
    fun testMalformedPersistedProgressIsReadSafely() {
        val settings = MapSettings().apply {
            putString("completed_lesson_ids", " lesson_1, ,lesson_2,, ")
            putInt("total_xp", -50)
            putString("lesson_answers_lesson_1", "q1:2,broken,q2:-1,q3:not-a-number")
        }
        val repository = SettingsProgressRepository(settings)

        assertEquals(setOf("lesson_1", "lesson_2"), repository.getCompletedLessonIds())
        assertEquals(0, repository.getTotalXp())
        assertEquals(mapOf("q1" to 2), repository.getQuestionAnswers("lesson_1"))
    }

    @Test
    fun testNegativeAnswerAndXpAreIgnored() {
        val repository = SettingsProgressRepository(MapSettings())

        repository.saveQuestionAnswer("lesson_1", "q1", -1)
        repository.markLessonCompleted("lesson_1", -10)

        assertTrue(repository.getQuestionAnswers("lesson_1").isEmpty())
        assertEquals(0, repository.getTotalXp())
    }
}
