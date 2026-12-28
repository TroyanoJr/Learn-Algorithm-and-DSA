package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.Progress

sealed interface CompletionResult {
    data class Completed(val lessonId: String, val xpAwarded: Int) : CompletionResult
    data object AlreadyCompleted : CompletionResult
    data object Unconfirmed : CompletionResult
}

@kotlinx.serialization.Serializable
data class QuizStudyTicket(val resetGeneration: Long, val sequence: Long, val attemptId: String,
    @kotlinx.serialization.Required val binding: List<String> = emptyList()) {
    internal val valid: Boolean get() = resetGeneration >= 0 && sequence > 0 && validIdentity(attemptId, binding)
    internal companion object {
        fun validIdentity(id: String, binding: List<String>): Boolean = id.isNotBlank() && id == id.trim() && id.length <= 128 &&
            binding.size <= 65 && binding.all { it.isNotBlank() && it.length <= 16_384 } &&
            binding.sumOf { it.length.toLong() } <= 262_144
    }
}

interface ProgressRepository {
    val practiceHistory: com.example.learndsandalgorithm.presentation.practice.PracticeHistoryStore? get() = null
    val supportsDurableQuizStudy: Boolean get() = false
    fun getProgress(): Progress
    fun updateLessonProgress(lessonId: String, isCompleted: Boolean)
    fun getCompletedLessonIds(): Set<String>
    fun getTotalXp(): Int
    fun markLessonCompleted(lessonId: String, xp: Int): CompletionResult
    /** Establish the generation for a newly authorized lesson session, not a completion retry. */
    fun prepareLessonStudy(lessonId: String) {}
    /** Called only after the lesson's authorization and answer guards have succeeded. */
    fun completeLessonStudy(lessonId: String, xp: Int): CompletionResult {
        val result = markLessonCompleted(lessonId, xp)
        if (result is CompletionResult.Completed) {
            try { recordStudyDay() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { }
        }
        return result
    }
    fun beginQuizStudy(attemptId: String, binding: List<String> = emptyList()): QuizStudyTicket? = null
    fun abandonQuizStudy(ticket: QuizStudyTicket) {}
    fun recoverPendingStudy(): Boolean = true
    /** Only the guarded final Question -> Result transition may capture a new event. */
    fun finishQuizStudy(ticket: QuizStudyTicket): Boolean = false
    /** Result restoration/retry must never capture a new study date. */
    fun retryQuizStudy(ticket: QuizStudyTicket): Boolean = false
    fun hasPendingQuizStudy(ticket: QuizStudyTicket): Boolean = false
    fun isQuizStudyConfirmed(ticket: QuizStudyTicket): Boolean = false
    fun saveQuestionAnswer(lessonId: String, questionId: String, originalOptionIndex: Int)
    fun getQuestionAnswers(lessonId: String): Map<String, Int>
    fun resetProgress()
    fun recordStudyDay(): Boolean = false
    fun currentStudyStreak(): Int = 0
}
