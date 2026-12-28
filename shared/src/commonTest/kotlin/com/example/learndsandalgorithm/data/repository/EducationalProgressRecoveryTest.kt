package com.example.learndsandalgorithm.data.repository

import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFails

class EducationalProgressRecoveryTest {
    private class Clock(var now: Long = 100L, var offset: Long = 0L) : StudyClock {
        override fun nowMillis() = now
        override fun localDay(epochMillis: Long) = (epochMillis + offset) / 86_400_000L
        override fun snapshotLocalDay(): (Long) -> Long {
            val captured = offset
            return { (it + captured) / 86_400_000L }
        }
    }

    @Test fun migratesV1AndStreakAndV2TakesPrecedenceAfterReset() {
        val settings = MapSettings().apply {
            putString("lesson_progress_v1", """{"version":1,"completed":["old"],"totalXp":25}""")
            putString("study_streak_v1", """{"lastDay":0,"lastMillis":100,"count":3}""")
            putString("purchase_entitlement", "keep")
        }
        val repository = SettingsProgressRepository(settings, Clock())
        assertEquals(setOf("old"), repository.getCompletedLessonIds())
        assertEquals(25, repository.getTotalXp())
        assertEquals(3, repository.currentStudyStreak())
        repository.resetProgress()
        settings.putString("study_streak_v1", """{"lastDay":0,"lastMillis":100,"count":8}""")
        assertEquals(0, SettingsProgressRepository(settings, Clock()).currentStudyStreak())
        assertTrue(SettingsProgressRepository(settings, Clock()).getCompletedLessonIds().isEmpty())
        assertEquals("keep", settings.getString("purchase_entitlement", ""))
    }

    @Test fun lessonAndStudyDayAreWrittenTogetherAndRetryKeepsOriginalDay() {
        val backing = MapSettings()
        var fail = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("before write")
                backing.putString(key, value)
            }
        }
        val clock = Clock()
        val repository = SettingsProgressRepository(settings, clock)
        assertEquals(0, repository.getTotalXp())
        fail = true
        assertEquals(CompletionResult.Unconfirmed, repository.completeLessonStudy("lesson", 40))
        assertEquals(0, repository.getTotalXp())
        assertEquals(0, repository.currentStudyStreak())
        fail = false
        clock.now += 86_400_000L
        assertEquals(CompletionResult.Completed("lesson", 40), repository.completeLessonStudy("lesson", 40))
        assertEquals(CompletionResult.AlreadyCompleted, repository.completeLessonStudy("lesson", 40))
        clock.now = 100L
        val reopened = SettingsProgressRepository(backing, clock)
        assertEquals(1, reopened.currentStudyStreak())
        assertEquals(40, reopened.getTotalXp())
    }

    @Test fun distinctQuizTicketIsIdempotentAndResetInvalidatesOldTickets() {
        val settings = MapSettings()
        val clock = Clock()
        val first = SettingsProgressRepository(settings, clock)
        val ticket = requireNotNull(first.beginQuizStudy("quick-one"))
        assertTrue(first.finishQuizStudy(ticket))
        assertTrue(SettingsProgressRepository(settings, clock).isQuizStudyConfirmed(ticket))
        assertTrue(first.finishQuizStudy(ticket))
        clock.now += 86_400_000L
        val second = requireNotNull(first.beginQuizStudy("topic-two"))
        assertTrue(first.finishQuizStudy(second))
        assertEquals(2, first.currentStudyStreak())
        first.resetProgress()
        assertFalse(first.finishQuizStudy(ticket))
        assertFalse(first.finishQuizStudy(second))
        assertEquals(0, first.currentStudyStreak())
    }

    @Test fun quizRetryUsesCapturedDateAndFailedCommitDoesNotAffectXp() {
        val backing = MapSettings()
        var fail = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("before write")
                backing.putString(key, value)
            }
        }
        val clock = Clock()
        val repository = SettingsProgressRepository(settings, clock)
        val ticket = requireNotNull(repository.beginQuizStudy("quiz"))
        fail = true
        assertFails { repository.finishQuizStudy(ticket) }
        assertEquals(0, repository.getTotalXp())
        clock.now += 86_400_000L
        fail = false
        assertTrue(repository.finishQuizStudy(ticket))
        clock.now = 100L
        assertEquals(1, repository.currentStudyStreak())
    }

    @Test fun corruptAuthoritativeDataCannotFallBackToLegacy() {
        val settings = MapSettings().apply {
            putString("educational_progress_v2", """{"version":99}""")
            putString("lesson_progress_v1", """{"version":1,"completed":["old"],"totalXp":25}""")
        }
        val repository = SettingsProgressRepository(settings, Clock())
        assertFails { repository.getTotalXp() }
        assertFails { repository.resetProgress() }
        assertEquals("""{"version":99}""", settings.getString("educational_progress_v2", ""))
    }

    @Test fun throwAfterCommitIsReconciledWithoutDuplicateXpOrStreak() {
        val backing = MapSettings()
        var afterWrite = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                backing.putString(key, value)
                if (key == "educational_progress_v2" && afterWrite) error("after write")
            }
        }
        val repository = SettingsProgressRepository(settings, Clock())
        repository.getTotalXp()
        afterWrite = true
        assertEquals(CompletionResult.Completed("lesson", 40), repository.completeLessonStudy("lesson", 40))
        assertEquals(CompletionResult.AlreadyCompleted, repository.completeLessonStudy("lesson", 40))
        assertEquals(40, repository.getTotalXp())
        assertEquals(1, repository.currentStudyStreak())
    }

    @Test fun pendingLessonFromAnotherInstanceCannotReappearAfterReset() {
        val backing = MapSettings()
        var fail = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("before write")
                backing.putString(key, value)
            }
        }
        val one = SettingsProgressRepository(settings, Clock())
        val two = SettingsProgressRepository(settings, Clock())
        one.getTotalXp()
        fail = true
        assertEquals(CompletionResult.Unconfirmed, one.completeLessonStudy("old", 10))
        fail = false
        two.resetProgress()
        assertEquals(CompletionResult.Unconfirmed, one.completeLessonStudy("old", 10))
        assertTrue(two.getCompletedLessonIds().isEmpty())
        assertEquals(0, two.currentStudyStreak())
    }

    @Test fun interruptedResetBlocksHistoryUntilRecoveryAndRejectsOldStudyTicket() {
        val backing = MapSettings()
        var failHistoryReset = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "practice_history_v1" && failHistoryReset) error("history unavailable")
                backing.putString(key, value)
            }
        }
        val repository = SettingsProgressRepository(settings, Clock())
        repository.markLessonCompleted("old", 15)
        repository.saveQuestionAnswer("old", "q", 1)
        val ticket = requireNotNull(repository.beginQuizStudy("old-attempt"))
        failHistoryReset = true
        assertFails { repository.resetProgress() }
        assertFails { repository.practiceHistory.snapshot() }
        failHistoryReset = false
        val reopened = SettingsProgressRepository(settings, Clock())
        assertEquals(0, reopened.getTotalXp())
        assertTrue(reopened.getQuestionAnswers("old").isEmpty())
        assertFalse(reopened.finishQuizStudy(ticket))
        assertTrue(reopened.practiceHistory.snapshot().recent.isEmpty())
    }

    @Test fun failedEarlierDayIsDrainedBeforeLaterDayAcrossRepositories() {
        val backing = MapSettings()
        var fail = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("before write")
                backing.putString(key, value)
            }
        }
        val clock = Clock()
        val first = SettingsProgressRepository(settings, clock)
        val second = SettingsProgressRepository(settings, clock)
        repeat(3) { day -> clock.now = day * 86_400_000L + 100; assertTrue(first.recordStudyDay()) }
        clock.now += 86_400_000L
        fail = true
        assertEquals(CompletionResult.Unconfirmed, first.completeLessonStudy("day-four", 10))
        assertEquals(0, first.getTotalXp())
        clock.now += 86_400_000L
        fail = false
        assertEquals(CompletionResult.Completed("day-five", 20), second.completeLessonStudy("day-five", 20))
        assertEquals(5, second.currentStudyStreak())
        assertEquals(30, first.getTotalXp())
        assertEquals(CompletionResult.AlreadyCompleted, first.completeLessonStudy("day-four", 10))
    }

    @Test fun initialReadFailureKeepsCapturedDateAndZoneAcrossRetry() {
        val backing = MapSettings()
        var failRead = false
        val settings = object : Settings by backing {
            override fun getStringOrNull(key: String): String? {
                if (key == "educational_progress_v2" && failRead) error("read unavailable")
                return backing.getStringOrNull(key)
            }
        }
        val clock = Clock(now = 12 * 3_600_000L)
        val first = SettingsProgressRepository(settings, clock)
        first.recordStudyDay()
        first.prepareLessonStudy("read-failure")
        clock.now += 23 * 3_600_000L
        clock.offset = 3_600_000L
        failRead = true
        assertEquals(CompletionResult.Unconfirmed, first.completeLessonStudy("read-failure", 12))
        failRead = false
        clock.now += 86_400_000L
        clock.offset = -12 * 3_600_000L
        assertEquals(CompletionResult.Completed("read-failure", 12), first.completeLessonStudy("read-failure", 12))
        clock.offset = 3_600_000L
        clock.now -= 86_400_000L
        assertEquals(2, first.currentStudyStreak())
        assertEquals(12, first.getTotalXp())
    }

    @Test fun quizReadFailureAtFinalizationRetainsOriginalDayAndBinding() {
        val backing = MapSettings()
        var failRead = false
        val settings = object : Settings by backing {
            override fun getStringOrNull(key: String): String? {
                if (key == "educational_progress_v2" && failRead) error("read unavailable")
                return backing.getStringOrNull(key)
            }
        }
        val clock = Clock()
        val first = SettingsProgressRepository(settings, clock)
        val ticket = requireNotNull(first.beginQuizStudy("bound", listOf("quick:quick:false", "snapshot")))
        assertFalse(first.finishQuizStudy(ticket.copy(binding = listOf("different"))))
        failRead = true
        assertFails { first.finishQuizStudy(ticket) }
        clock.now += 86_400_000L
        failRead = false
        val reopened = SettingsProgressRepository(settings, clock)
        assertTrue(reopened.hasPendingQuizStudy(ticket))
        assertTrue(reopened.retryQuizStudy(ticket))
        clock.now = 100L
        assertEquals(1, first.currentStudyStreak())
        assertTrue(first.isQuizStudyConfirmed(ticket))
    }

    @Test fun committedFinalizationSurvivesFreshProcessScopeAfterReadbackFailure() {
        val backing = MapSettings()
        var failAfter = false
        var unreadable = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                backing.putString(key, value)
                if (key == "educational_progress_v2" && failAfter) unreadable = true
            }
            override fun getStringOrNull(key: String): String? {
                if (key == "educational_progress_v2" && unreadable) error("readback unavailable")
                return backing.getStringOrNull(key)
            }
        }
        val clock = Clock()
        val first = SettingsProgressRepository(settings, clock)
        val ticket = requireNotNull(first.beginQuizStudy("ambiguous-final"))
        failAfter = true
        assertFails { first.finishQuizStudy(ticket) }
        failAfter = false; unreadable = false
        // A distinct coordination identity simulates loss of the process-local queue.
        val reopened = SettingsProgressRepository(backing, clock, Any())
        assertTrue(reopened.isQuizStudyConfirmed(ticket))
        assertEquals(1, reopened.currentStudyStreak())
        assertTrue(reopened.finishQuizStudy(ticket))
        assertTrue(first.recoverPendingStudy()) // release the original simulated process queue
        assertEquals(0, reopened.getTotalXp())
    }

    @Test fun uncommittedFreshQuizStartCanFinishOnlyWithLiveReservation() {
        val backing = MapSettings()
        var fail = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (key == "educational_progress_v2" && fail) error("before write")
                backing.putString(key, value)
            }
        }
        val clock = Clock()
        val live = SettingsProgressRepository(settings, clock)
        live.getTotalXp()
        fail = true
        val ticket = requireNotNull(live.beginQuizStudy("live-only"))
        fail = false
        val newProcess = SettingsProgressRepository(backing, clock, Any())
        assertFalse(newProcess.finishQuizStudy(ticket))
        assertEquals(0, newProcess.currentStudyStreak())
        assertTrue(live.finishQuizStudy(ticket))
        assertEquals(1, live.currentStudyStreak())
    }

    @Test fun failedAbandonmentStillRevokesLiveTicketAndFreshStartSupersedesIt() {
        val backing = MapSettings()
        var failRead = false
        val settings = object : Settings by backing {
            override fun getStringOrNull(key: String): String? {
                if (key == "educational_progress_v2" && failRead) error("read unavailable")
                return backing.getStringOrNull(key)
            }
        }
        val repo = SettingsProgressRepository(settings, Clock())
        val old = requireNotNull(repo.beginQuizStudy("abandoned"))
        failRead = true
        assertFails { repo.abandonQuizStudy(old) }
        failRead = false
        assertFalse(repo.finishQuizStudy(old))
        assertTrue(repo.recoverPendingStudy())
        assertFalse(repo.finishQuizStudy(old))
        val next = requireNotNull(repo.beginQuizStudy("fresh"))
        assertTrue(repo.finishQuizStudy(next))
        assertEquals(1, repo.currentStudyStreak())
    }

    @Test fun retryingResetCleanupDoesNotAdvancePracticeGenerationAgain() {
        val backing = MapSettings()
        var failCleanup = false
        val settings = object : Settings by backing {
            override fun remove(key: String) {
                if (key == "lesson_answers_old" && failCleanup) error("cleanup unavailable")
                backing.remove(key)
            }
        }
        val repo = SettingsProgressRepository(settings, Clock())
        repo.saveQuestionAnswer("old", "q", 1)
        repo.completeLessonStudy("old", 5)
        failCleanup = true
        assertFails { repo.resetProgress() }
        val history = backing.getString("practice_history_v1", "")
        assertTrue(history.isNotBlank())
        assertFails { repo.getTotalXp() }
        assertEquals(history, backing.getString("practice_history_v1", ""))
        failCleanup = false
        assertEquals(0, repo.getTotalXp())
        assertTrue(repo.getQuestionAnswers("old").isEmpty())
        assertEquals(history, backing.getString("practice_history_v1", ""))
        repo.prepareLessonStudy("old")
        assertEquals(CompletionResult.Completed("old", 5), repo.completeLessonStudy("old", 5))
    }

    @Test fun incompleteV2IsNotAnEmptyInstallAndStreakOnlyMigrationPreservesStudy() {
        val broken = MapSettings().apply {
            putString("educational_progress_v2", """{"version":2}""")
            putString("completed_lesson_ids", "old")
        }
        assertFails { SettingsProgressRepository(broken, Clock()).getTotalXp() }
        assertEquals("""{"version":2}""", broken.getString("educational_progress_v2", ""))
        val old = MapSettings().apply { putString("study_streak_v1", """{"lastDay":0,"lastMillis":100,"count":4}""") }
        val migrated = SettingsProgressRepository(old, Clock())
        assertEquals(0, migrated.getTotalXp())
        assertEquals(4, migrated.currentStudyStreak())
    }


    @Test fun restoredResultWithoutFinalizationCannotMintAnEventThroughRetry() {
        val settings = MapSettings()
        val clock = Clock()
        val first = SettingsProgressRepository(settings, clock)
        val ticket = requireNotNull(first.beginQuizStudy("unfinished"))
        val restored = SettingsProgressRepository(settings, clock, Any())
        assertFalse(restored.hasPendingQuizStudy(ticket))
        assertFalse(restored.retryQuizStudy(ticket))
        assertFalse(restored.isQuizStudyConfirmed(ticket))
        assertEquals(0, restored.currentStudyStreak())
        assertTrue(restored.finishQuizStudy(ticket)) // an actual guarded finalization
        assertTrue(restored.retryQuizStudy(ticket))
        assertEquals(1, restored.currentStudyStreak())
    }

}
