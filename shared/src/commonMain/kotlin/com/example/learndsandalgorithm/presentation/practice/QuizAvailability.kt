package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.data.repository.QuestionAccessResolver
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.repository.ContentRepository

/** Central switch for the future unlock experience. Production leaves enforcement disabled. */
class QuizAvailability(
    private val content: ContentRepository,
    private val resolver: QuestionAccessResolver,
    val enforcementEnabled: Boolean = false
) {
    private suspend fun eligible(questions: List<Question>): List<Question> =
        if (enforcementEnabled) resolver.filterAccessible(questions) else questions

    suspend fun generalQuestions(topics: List<Topic>): Map<String, List<Question>> {
        val raw = topics.flatMap { content.getQuestionsByTopic(it.id) }.filter { it.lessonId == null }
        return eligible(raw).filter { it.lessonId == null && isValidQuickQuestion(it) }.distinctBy { it.id }.groupBy { it.topicId }
    }

    suspend fun quickQuestions(topics: List<Topic>): List<Question> =
        eligible(loadQuickQuizPool(content, topics)).filter(::isValidQuickQuestion).distinctBy { it.id }
}

internal fun requireTopicQuestions(pools: Map<String, List<Question>>, topicId: String): List<Question> =
    pools[topicId]?.takeIf { it.isNotEmpty() }
        ?: error("No accessible questions are available for this topic.")

internal fun matchesCanonicalSnapshot(saved: List<QuizQuestionState>, canonical: List<Question>): Boolean {
    val byId = canonical.associateBy { it.id }
    return saved.isNotEmpty() && saved.map { it.id }.toSet().size == saved.size && saved.all { item ->
        val source = byId[item.id]
        source != null && item.statement == source.statement && item.explanation == source.explanation &&
            item.type == source.type && item.options.sorted() == source.options.sorted() &&
            item.correctOptionIndex in item.options.indices && source.correctOptionIndex in source.options.indices &&
            item.options[item.correctOptionIndex] == source.options[source.correctOptionIndex] &&
            (item.type != com.example.learndsandalgorithm.domain.model.QuestionType.TRUE_FALSE || item.options == source.options)
    }
}

/* The saved strings preserve presentation state; this in-memory proof binds them to an attempt
 * authorized in this process. After process death it is deliberately unavailable. */
internal object AuthorizedQuizAttempt {
    private var topic: String? = null
    private var quick = false
    private var enforced = false
    private var snapshots: List<String> = emptyList()
    private var ownerAttempt: String? = null
    private var lastOwner: Any? = null
    fun bindOwner(attemptId: String, owner: Any) { ownerAttempt = attemptId; lastOwner = owner }
    fun lastOwner(attemptId: String): Any? = lastOwner.takeIf { ownerAttempt == attemptId }
    fun record(topicId: String, isQuick: Boolean, questions: List<String>, enforcementEnabled: Boolean) {
        topic = topicId; quick = isQuick; enforced = enforcementEnabled; snapshots = questions.toList()
    }
    fun matches(topicId: String, isQuick: Boolean, questions: List<String>, enforcementEnabled: Boolean): Boolean =
        topic == topicId && quick == isQuick && enforced == enforcementEnabled &&
            snapshots.isNotEmpty() && snapshots == questions
    fun clear() { topic = null; snapshots = emptyList(); ownerAttempt = null; lastOwner = null }
}
