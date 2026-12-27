package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.Progress

sealed interface CompletionResult {
    data class Completed(val lessonId: String, val xpAwarded: Int) : CompletionResult
    data object AlreadyCompleted : CompletionResult
    data object Unconfirmed : CompletionResult
}

interface ProgressRepository {
    val practiceHistory: com.example.learndsandalgorithm.presentation.practice.PracticeHistoryStore? get() = null
    fun getProgress(): Progress
    fun updateLessonProgress(lessonId: String, isCompleted: Boolean)
    fun getCompletedLessonIds(): Set<String>
    fun getTotalXp(): Int
    fun markLessonCompleted(lessonId: String, xp: Int): CompletionResult
    fun saveQuestionAnswer(lessonId: String, questionId: String, originalOptionIndex: Int)
    fun getQuestionAnswers(lessonId: String): Map<String, Int>
    fun resetProgress()
    fun recordStudyDay(): Boolean = false
    fun currentStudyStreak(): Int = 0
}
