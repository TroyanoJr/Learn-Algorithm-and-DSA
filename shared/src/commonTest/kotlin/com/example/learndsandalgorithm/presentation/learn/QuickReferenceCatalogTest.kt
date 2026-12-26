package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.model.TopicLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class QuickReferenceCatalogTest {
    private val arrays = Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 2)
    private val searching = Topic("linear_search", "Searching", TopicCategory.ALGORITHMS, TopicLevel.FOUNDATION, 2)
    private val arrayLesson = Lesson("lesson_arrays_2", arrays.id, "Operations", 2, 0, "a.md")
    private val searchLesson = Lesson("searching_3", searching.id, "Binary Search", 3, 0, "b.md")

    @Test fun canonicalOrderAndTitles() {
        val result = quickReferenceCatalog(listOf(searching, arrays), listOf(searchLesson, arrayLesson))
        assertEquals(listOf(arrays, searching), result.map { it.topic })
        assertEquals("Binary Search", result.last().entries.single().title)
    }
    @Test fun missingLessonsDoNotBecomeLinks() {
        assertTrue(quickReferenceCatalog(listOf(arrays), emptyList()).isEmpty())
    }
    @Test fun crossTopicLinksRejected() {
        assertTrue(quickReferenceCatalog(listOf(arrays), listOf(arrayLesson.copy(topicId = searching.id))).isEmpty())
    }
    @Test fun repeatedTopicsDoNotDuplicateSections() {
        assertEquals(1, quickReferenceCatalog(listOf(arrays, arrays), listOf(arrayLesson)).size)
    }
    @Test fun builtInReferencesAreUniqueAndCoverAllTopics() {
        assertEquals(19, quickReferenceEntries.map { it.topicId }.distinct().size)
        assertEquals(80, quickReferenceEntries.size)
        assertEquals(80, quickReferenceEntries.map { it.lessonId to it.title }.distinct().size)
        assertTrue(quickReferenceEntries.all { it.condition.isNotBlank() && it.title.isNotBlank() })
    }
}
