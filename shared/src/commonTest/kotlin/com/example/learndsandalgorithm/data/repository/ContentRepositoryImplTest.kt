package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.Lesson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ContentRepositoryImplTest {

    @Test
    fun topicLoadFailureIsReportedAndIsNotCachedAsAnEmptyCatalog() {
        runBlocking {
        var attempts = 0
        val repository = ContentRepositoryImpl { path ->
            check(path == "files/topics.json")
            attempts++
            if (attempts == 1) error("resource unavailable")
            """[{"id":"arrays","title":"Arrays","description":"d","category":"DATA_STRUCTURES","level":"BEGINNER","icon":"array","order":1}]"""
        }

        assertFailsWith<IllegalStateException> { repository.getTopics() }
        assertEquals(listOf("arrays"), repository.getTopics().map { it.id })
        assertEquals(2, attempts)
        }
    }

    @Test
    fun invalidLessonJsonIsReportedInsteadOfBecomingNoLessons() {
        runBlocking {
        val repository = ContentRepositoryImpl { path ->
            if (path == "files/lessons.json") "not json" else "[]"
        }

        val error = assertFailsWith<IllegalStateException> { repository.getLessonsByTopic("arrays") }
        assertTrue(error.message.orEmpty().contains("files/lessons.json"))
        }
    }

    @Test
    fun lessonContentFailureIsReportedToThePresentationLayer() {
        runBlocking {
        val repository = ContentRepositoryImpl { error("missing resource") }
        val lesson = Lesson("lesson", "arrays", "Lesson", 1, 10, "files/missing.md")

        val error = assertFailsWith<IllegalStateException> { repository.getLessonContent(lesson) }
        assertTrue(error.message.orEmpty().contains("lesson"))
        }
    }

    @Test
    fun cancellationIsNeverConvertedIntoARepositoryError() {
        runBlocking {
        val repository = ContentRepositoryImpl { throw CancellationException("cancelled") }

        assertFailsWith<CancellationException> { repository.getTopics() }
        }
    }

    @Test
    fun successfulQuestionLoadIsCached() {
        runBlocking {
        var reads = 0
        val repository = ContentRepositoryImpl { path ->
            check(path == "files/questions.json")
            reads++
            """[{"id":"q1","topicId":"arrays","statement":"Question","options":["A","B"],"correctOptionIndex":0,"explanation":"Because","difficulty":"EASY"}]"""
        }

        assertEquals(1, repository.getQuestionsByTopic("arrays").size)
        assertEquals(1, repository.getQuestionsByTopic("arrays").size)
        assertEquals(1, reads)
        }
    }
}
