package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.model.QuestionDifficulty
import com.example.learndsandalgorithm.domain.model.QuestionType
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.model.TopicLevel
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.runBlocking
import com.example.learndsandalgorithm.data.repository.SettingsProgressRepository
import com.russhwolf.settings.MapSettings
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class QuickQuizTest {
    @Test fun poolLoadsTopicAndLessonQuestionsAcrossAllTopics() = runBlocking {
        val topics = (0 until 19).map { Topic("topic$it", "Topic $it", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, it) }
        val repository = object : ContentRepository {
            override suspend fun getTopics() = topics
            override suspend fun getLessonsByTopic(topicId: String) = listOf(Lesson("lesson$topicId", topicId, "Lesson", 1, 0, ""))
            override suspend fun getLessonById(id: String): Lesson? = null
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = listOf(question(topicId.removePrefix("topic").toInt() * 2))
            override suspend fun getQuestionsByLessonId(lessonId: String) = listOf(question(lessonId.removePrefix("lessontopic").toInt() * 2 + 1))
        }
        val pool = loadQuickQuizPool(repository, topics)
        assertEquals(38, pool.size)
        assertEquals((0 until 38).map { "q$it" }.toSet(), pool.map { it.id }.toSet())
    }
    private fun question(index: Int) = Question(
        id = "q$index", topicId = "topic${index % 19}", statement = "Question $index",
        options = listOf("a", "b"), correctOptionIndex = 1, explanation = "b",
        difficulty = QuestionDifficulty.EASY, lessonId = if (index % 2 == 0) "lesson$index" else null
    )

    @Test fun selectionIsUniqueAndDeterministicWithInjectedRandom() {
        val pool = (0 until 30).map(::question)
        val first = selectQuickQuizQuestions(pool, Random(42))
        assertEquals(8, first.size)
        assertEquals(8, first.map { it.id }.toSet().size)
        assertEquals(first, selectQuickQuizQuestions(pool, Random(42)))
        assertTrue(first.all { it in pool })
        assertFailsWith<IllegalArgumentException> { selectQuickQuizQuestions(List(8) { question(0) }, Random(1)) }
        assertFailsWith<IllegalArgumentException> {
            selectQuickQuizQuestions((0 until 8).map { if (it == 0) question(it).copy(correctOptionIndex = 99) else question(it) }, Random(1))
        }
        assertFailsWith<IllegalArgumentException> {
            selectQuickQuizQuestions((0 until 8).map { if (it == 0) question(it).copy(explanation = "") else question(it) }, Random(1))
        }
        val invalidFirst = question(0).copy(correctOptionIndex = 99)
        val validPool = listOf(invalidFirst) + (0 until 8).map(::question)
        assertEquals((0 until 8).map { "q$it" }.toSet(), selectQuickQuizQuestions(validPool, Random(5)).map { it.id }.toSet())
    }

    @Test fun allTopicsAndBothAssociationsRemainEligible() {
        val pool = (0 until 38).map(::question)
        val selected = (0 until 200).flatMap { selectQuickQuizQuestions(pool, Random(it)) }
        assertEquals(pool.map { it.id }.toSet(), selected.map { it.id }.toSet())
        assertEquals(pool.map { it.topicId }.toSet(), selected.map { it.topicId }.toSet())
        assertTrue(selected.any { it.lessonId == null })
        assertTrue(selected.any { it.lessonId != null })
    }

    @Test fun durationFormatsBoundaries() {
        assertEquals("00:00", formatQuizDuration(0))
        assertEquals("00:45", formatQuizDuration(45_000))
        assertEquals("02:34", formatQuizDuration(154_000))
        assertEquals("01:05:12", formatQuizDuration(3_912_000))
        assertEquals("100:00:00", formatQuizDuration(360_000_000))
        assertEquals("00:00", formatQuizDuration(-1))
        assertEquals(154000L, elapsedQuizMillis(1000, 155000))
        assertEquals(0L, elapsedQuizMillis(1000, 500))
        val completed = finishQuizDuration(1_000, 155_000, null)
        assertEquals(154_000L, completed)
        assertEquals(completed, finishQuizDuration(1_000, 200_000, completed))
        assertEquals(5_000L, finishQuizDuration(200_000, 205_000, null))
    }

    @Test fun elapsedTimeUsesOneStartAcrossQuestionsAndNewStartAfterAbandonment() {
        val start = 10_000L
        val firstQuestion = elapsedQuizMillis(start, 15_000L)
        val laterQuestion = elapsedQuizMillis(start, 45_000L)
        assertEquals(5_000L, firstQuestion)
        assertEquals(35_000L, laterQuestion)
        val frozen = finishQuizDuration(start, 50_000L, null)
        assertEquals(40_000L, finishQuizDuration(start, 90_000L, frozen))
        val newStart = 100_000L
        assertEquals(3_000L, finishQuizDuration(newStart, 103_000L, null))
    }

    @Test fun answersAreRecordedOnceAndScoredForEveryQuestionType() {
        val questions = QuestionType.entries.mapIndexed { index, type ->
            QuizQuestionState("q$index", "prompt", if (type == QuestionType.TRUE_FALSE) listOf("True", "False") else listOf("a", "b"), 1, "explanation", type)
        }
        var answers = emptyMap<String, Int>()
        questions.forEach { answers = recordQuizAnswer(answers, it, 1) }
        assertEquals(3, quizCorrectCount(questions, answers))
        assertEquals(answers, recordQuizAnswer(answers, questions.first(), 0))
        assertEquals(answers, recordQuizAnswer(answers, questions.first().copy(id = "new"), 9))
    }

    @Test fun completeAttemptRetainsOrderAnswersAndAccuracy() {
        val selected = selectQuickQuizQuestions((0 until 30).map(::question), Random(9))
        val prepared = prepareQuizQuestions(selected)
        val restored = prepared.map { it.toSnapshot() }.mapNotNull { it.fromSnapshot() }
        assertEquals(prepared, restored)
        assertEquals(prepared, restoreQuickQuizQuestions(prepared.map { it.toSnapshot() }))
        assertFailsWith<IllegalArgumentException> { restoreQuickQuizQuestions(prepared.take(7).map { it.toSnapshot() }) }
        assertFailsWith<IllegalArgumentException> { restoreQuickQuizQuestions(List(8) { prepared.first().toSnapshot() }) }
        assertFailsWith<IllegalArgumentException> {
            restoreQuickQuizQuestions((listOf(prepared.first().copy(correctOptionIndex = 99)) + prepared.drop(1)).map { it.toSnapshot() })
        }
        var answers = emptyMap<String, Int>()
        restored.forEachIndexed { index, item ->
            val choice = if (index < 5) item.correctOptionIndex else (item.correctOptionIndex + 1) % item.options.size
            answers = recordQuizAnswer(answers, item, choice)
        }
        assertEquals(8, answers.size)
        assertEquals(5, quizCorrectCount(restored, answers))
        assertEquals(62, quizCorrectCount(restored, answers) * 100 / restored.size)
        assertEquals(answers, recordQuizAnswer(answers, restored.first(), 1 - restored.first().correctOptionIndex))
        val nextAttempt = selectQuickQuizQuestions((0 until 30).map(::question), Random(14))
        assertEquals(8, nextAttempt.size)
        assertEquals(8, nextAttempt.map { it.id }.toSet().size)
        assertEquals(0, quizCorrectCount(prepareQuizQuestions(nextAttempt), emptyMap()))
    }

    @Test fun quickAttemptDoesNotAlterSavedLessonProgressOrXp() {
        val progress = SettingsProgressRepository(MapSettings())
        progress.markLessonCompleted("existing", 50)
        progress.saveQuestionAnswer("existing", "question", 1)
        val questions = prepareQuizQuestions(selectQuickQuizQuestions((0 until 20).map(::question), Random(2)))
        var answers = emptyMap<String, Int>()
        questions.forEach { answers = recordQuizAnswer(answers, it, it.correctOptionIndex) }
        assertEquals(8, quizCorrectCount(questions, answers))
        assertEquals(setOf("existing"), progress.getCompletedLessonIds())
        assertEquals(mapOf("question" to 1), progress.getQuestionAnswers("existing"))
        assertEquals(50, progress.getTotalXp())
    }
}
