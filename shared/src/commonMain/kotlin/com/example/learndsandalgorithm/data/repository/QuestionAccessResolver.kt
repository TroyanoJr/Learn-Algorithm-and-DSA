package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.LessonAccess
import com.example.learndsandalgorithm.domain.model.GeneralQuestionAccessCatalog
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.repository.ContentRepository

/** Resolves eligibility against canonical content and a fresh entitlement snapshot. */
class QuestionAccessResolver(
    private val content: ContentRepository,
    private val monetization: MonetizationRepository
) {
    suspend fun isAccessible(question: Question): Boolean = filterAccessible(listOf(question)).isNotEmpty()

    suspend fun filterAccessible(questions: Collection<Question>): List<Question> {
        val topics = content.getTopics()
        val topicIds = topics.map { it.id }.toSet()
        val lessons = topics.flatMap { content.getLessonsByTopic(it.id) }.associateBy { it.id }
        val canonical = (topics.flatMap { content.getQuestionsByTopic(it.id) } +
            lessons.values.flatMap { content.getQuestionsByLessonId(it.id) }).associateBy { it.id }
        val snapshot = monetization.entitlementSnapshot()
        val lessonCache = mutableMapOf<String, Boolean>()
        fun lessonAccessible(id: String): Boolean = lessonCache.getOrPut(id) {
            val lesson = lessons[id] ?: return@getOrPut false
            if (lesson.topicId !in topicIds) return@getOrPut false
            snapshot.access(lesson) != LessonAccess.LOCKED
        }
        val seen = mutableSetOf<String>()
        return questions.mapNotNull { supplied ->
            val question = canonical[supplied.id]
            if (question == null || !seen.add(supplied.id)) null
            else {
                val lessonId = question.lessonId
                val valid = question.topicId in topicIds &&
                    (lessonId == null || lessons[lessonId]?.topicId == question.topicId)
                val allowed = valid && (snapshot.premium || if (lessonId != null) lessonAccessible(lessonId)
                else snapshot.hasTopicPass(question.topicId) ||
                    GeneralQuestionAccessCatalog.requirements[question.id]?.any { group ->
                        group.isNotEmpty() && group.all { lessonAccessible(it) }
                    } == true)
                question.takeIf { allowed }
            }
        }
    }
}
