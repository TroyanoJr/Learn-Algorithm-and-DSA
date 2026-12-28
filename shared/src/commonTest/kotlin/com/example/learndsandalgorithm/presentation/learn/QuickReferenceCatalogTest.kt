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

    @Test fun keyAlgorithmsExplainTheirMechanismAndRetainQualifications() {
        val byTitle = quickReferenceEntries.associateBy { it.title }
        fun condition(title: String) = byTitle.getValue(title).condition
        assertTrue(condition("Selection Sort").contains("smallest remaining element"))
        assertTrue(condition("Selection Sort").contains("at most N−1 swaps"))
        assertTrue(condition("Binary Search").contains("discard the half"))
        assertEquals("O(log N)", byTitle.getValue("Binary Search").time)
        assertTrue(condition("Merge Sort").contains("merge the sorted halves"))
        assertTrue(condition("Merge Sort").contains("ties take left first"))
        assertTrue(condition("Dijkstra").contains("smallest tentative distance"))
        assertTrue(condition("Dijkstra").contains("Non-negative weights"))
        assertTrue(condition("Coin Change").contains("minimum number of coins"))
        assertTrue(condition("0/1 Knapsack").contains("at most once"))
        assertTrue(condition("Longest Common Subsequence").contains("not necessarily contiguously"))
        assertTrue(quickReferenceEntries.all { it.condition.length <= 240 })
    }
}
