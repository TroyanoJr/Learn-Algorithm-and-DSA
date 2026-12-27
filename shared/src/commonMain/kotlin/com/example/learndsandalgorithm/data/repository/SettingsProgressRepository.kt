package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.data.mock.mockProgress
import com.example.learndsandalgorithm.domain.model.Progress
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class StoredProgress(val version: Int, val completed: Set<String>, val totalXp: Int)

class SettingsProgressRepository(
    private val settings: Settings = Settings(),
    private val studyClock: StudyClock = SystemStudyClock
) : ProgressRepository {
    override val practiceHistory = com.example.learndsandalgorithm.presentation.practice.PracticeHistoryStore(settings)

    override fun resetProgress() {
        progressWriteLock.withLock {
            // Never replace unreadable or corrupt progress with an empty record.
            readProgress()
            // Invalidate all old practice tickets before clearing other progress.
            // A partial reset is reported by the existing caller; never resurrect a cleared history.
            practiceHistory.reset()
            // Keep an authoritative empty record so interrupted legacy-key deletion cannot resurrect progress.
            writeVerified(StoredProgress(1, emptySet(), 0))
            settings.remove(KEY_STREAK)
            check(KEY_STREAK !in settings.keys) { "Study streak reset could not be verified" }
            val keys = settings.keys.filter { it == KEY_COMPLETED_LESSON_IDS || it == KEY_TOTAL_XP || it.startsWith(KEY_PREFIX_LESSON_ANSWERS) }
            keys.forEach { settings.remove(it) }
        }
    }

    companion object {
        private const val KEY_PROGRESS_RECORD = "lesson_progress_v1"
        private const val KEY_STREAK = "study_streak_v1"
        private const val KEY_COMPLETED_LESSON_IDS = "completed_lesson_ids"
        private const val KEY_TOTAL_XP = "total_xp"
        private const val KEY_PREFIX_LESSON_ANSWERS = "lesson_answers_"
        private val progressWriteLock = ProgressLock()
    }

    override fun getProgress(): Progress {
        val completedCount = getCompletedLessonIds().size
        return mockProgress.copy(
            overallProgress = completedCount
        )
    }

    override fun updateLessonProgress(lessonId: String, isCompleted: Boolean) {
        if (isCompleted && lessonId.isNotBlank()) {
            check(markLessonCompleted(lessonId, 0) != CompletionResult.Unconfirmed) { "Progress completion was not confirmed" }
        }
    }

    private val json = Json { encodeDefaults = true }

    override fun currentStudyStreak(): Int = progressWriteLock.withLock {
        val record = readStreak() ?: return@withLock 0
        val now = studyClock.nowMillis()
        val today = studyClock.localDay(now)
        if (now < record.lastMillis || today < record.lastDay || today - record.lastDay > 1) 0 else record.count
    }

    override fun recordStudyDay() = progressWriteLock.withLock {
        val now = studyClock.nowMillis()
        val today = studyClock.localDay(now)
        val previous = readStreak()
        if (previous != null && (now < previous.lastMillis || today < previous.lastDay)) return@withLock false
        if (previous != null && today == previous.lastDay) return@withLock true
        if (previous != null && studyClock.localDay(previous.lastMillis) >= today) return@withLock false
        val next = StudyStreakRecord(today, now, if (previous != null && today - previous.lastDay == 1L)
            (previous.count.toLong() + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 1)
        val encoded = json.encodeToString(next)
        settings.putString(KEY_STREAK, encoded)
        check(readStreak() == next) { "Study streak write could not be verified" }
        true
    }

    private fun readStreak(): StudyStreakRecord? {
        val raw = settings.getStringOrNull(KEY_STREAK) ?: run {
            check(KEY_STREAK !in settings.keys) { "Study streak is unreadable" }
            return null
        }
        return json.decodeFromString<StudyStreakRecord>(raw).also { require(it.count > 0) }
    }

    private fun decode(raw: String): StoredProgress {
        val record = json.decodeFromString<StoredProgress>(raw)
        require(record.version == 1 && record.totalXp >= 0 && record.completed.none { it.isBlank() || it != it.trim() }) {
            "Invalid stored progress"
        }
        return record
    }

    private fun writeVerified(record: StoredProgress) {
        val encoded = json.encodeToString(record)
        try {
            settings.putString(KEY_PROGRESS_RECORD, encoded)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // Some backends can report failure after committing. Reconcile only when read-back confirms it.
            val confirmed = try { settings.getStringOrNull(KEY_PROGRESS_RECORD)?.let(::decode) == record }
                catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { false }
            if (!confirmed) throw e
        }
        check(settings.getStringOrNull(KEY_PROGRESS_RECORD)?.let(::decode) == record) { "Progress write could not be verified" }
    }

    private fun readProgress(): StoredProgress {
        val existing = settings.getStringOrNull(KEY_PROGRESS_RECORD)
        if (existing != null) return decode(existing)
        check(KEY_PROGRESS_RECORD !in settings.keys) { "Stored progress exists but is unreadable" }
        val legacy = settings.getString(KEY_COMPLETED_LESSON_IDS, "")
            .split(",").map(String::trim).filter { it.isNotBlank() }.toSet()
        val record = StoredProgress(1, legacy, settings.getInt(KEY_TOTAL_XP, 0).coerceAtLeast(0))
        writeVerified(record)
        return record
    }

    override fun getCompletedLessonIds(): Set<String> = progressWriteLock.withLock { readProgress().completed }
    override fun getTotalXp(): Int = progressWriteLock.withLock { readProgress().totalXp }

    override fun markLessonCompleted(lessonId: String, xp: Int): CompletionResult {
        if (lessonId.isBlank() || lessonId != lessonId.trim()) return CompletionResult.Unconfirmed
        return progressWriteLock.withLock {
            try {
                val current = readProgress()
                if (lessonId in current.completed) CompletionResult.AlreadyCompleted
                else {
                    val updatedXp = (current.totalXp.toLong() + xp.coerceAtLeast(0).toLong())
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    val updated = current.copy(completed = current.completed + lessonId, totalXp = updatedXp)
                    writeVerified(updated)
                    CompletionResult.Completed(lessonId, updatedXp - current.totalXp)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { CompletionResult.Unconfirmed }
        }
    }

    override fun saveQuestionAnswer(lessonId: String, questionId: String, originalOptionIndex: Int) {
        if (lessonId.isBlank() || questionId.isBlank() || originalOptionIndex < 0) return
        progressWriteLock.withLock {
            val key = KEY_PREFIX_LESSON_ANSWERS + lessonId
            val currentAnswers = getQuestionAnswers(lessonId).toMutableMap()
            currentAnswers[questionId] = originalOptionIndex
            val serialized = currentAnswers.entries.joinToString(",") { "${it.key}:${it.value}" }
            settings.putString(key, serialized)
        }
    }

    override fun getQuestionAnswers(lessonId: String): Map<String, Int> {
        if (lessonId.isBlank()) return emptyMap()
        val key = KEY_PREFIX_LESSON_ANSWERS + lessonId
        val rawString = settings.getString(key, "")
        if (rawString.isBlank()) return emptyMap()

        val result = mutableMapOf<String, Int>()
        rawString.split(",").forEach { pairStr ->
            val parts = pairStr.split(":")
            if (parts.size == 2) {
                val qId = parts[0].trim()
                val optIdx = parts[1].trim().toIntOrNull()
                if (qId.isNotBlank() && optIdx != null && optIdx >= 0) {
                    result[qId] = optIdx
                }
            }
        }
        return result
    }
}
