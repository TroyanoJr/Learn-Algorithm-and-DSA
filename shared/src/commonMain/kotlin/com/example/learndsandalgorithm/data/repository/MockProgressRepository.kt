package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.data.mock.mockProgress
import com.example.learndsandalgorithm.domain.model.Progress

class MockProgressRepository : ProgressRepository {
    private var currentProgress = mockProgress
    private val completedLessonIds = mutableSetOf<String>()
    private var totalXp = 0

    override fun getProgress(): Progress {
        return currentProgress
    }

    override fun updateLessonProgress(lessonId: String, isCompleted: Boolean) {
        // Actualización temporal en memoria para el MVP
        currentProgress = currentProgress.copy(
            overallProgress = currentProgress.overallProgress + 1
        )
    }

    override fun getCompletedLessonIds(): Set<String> {
        return completedLessonIds.toSet()
    }

    override fun getTotalXp(): Int {
        return totalXp
    }

    override fun markLessonCompleted(lessonId: String, xp: Int): CompletionResult {
        if (lessonId.isBlank() || lessonId != lessonId.trim()) return CompletionResult.Unconfirmed
        if (!completedLessonIds.add(lessonId)) return CompletionResult.AlreadyCompleted
        val updated = (totalXp.toLong() + xp.coerceAtLeast(0).toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val awarded = updated - totalXp
        totalXp = updated
        return CompletionResult.Completed(lessonId, awarded)
    }

    private val questionAnswers = mutableMapOf<String, MutableMap<String, Int>>()

    override fun resetProgress() {
        completedLessonIds.clear()
        questionAnswers.clear()
        totalXp = 0
        currentProgress = currentProgress.copy(overallProgress = 0)
    }

    override fun saveQuestionAnswer(lessonId: String, questionId: String, originalOptionIndex: Int) {
        if (lessonId.isBlank() || questionId.isBlank()) return
        val answersForLesson = questionAnswers.getOrPut(lessonId) { mutableMapOf() }
        answersForLesson[questionId] = originalOptionIndex
    }

    override fun getQuestionAnswers(lessonId: String): Map<String, Int> {
        return questionAnswers[lessonId]?.toMap() ?: emptyMap()
    }
}
