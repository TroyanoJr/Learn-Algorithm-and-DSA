package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.model.TopicLevel
import com.example.learndsandalgorithm.presentation.navigation.AppDestination
import com.example.learndsandalgorithm.presentation.navigation.returnsHomeAfterLesson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LearnSearchIndexTest {
    private val topic = Topic("searching", "Searching", TopicCategory.ALGORITHMS, TopicLevel.FOUNDATION, 1)
    private val linear = Lesson("linear", topic.id, "Linear Search", 1, 0, "linear.md")
    private val binary = Lesson("binary", topic.id, "Binary Search", 2, 0, "binary.md")
    private val index = LearnSearchIndex(listOf(topic), listOf(linear, binary), mapOf(
        linear.id to "Works on unsorted input.\n```java\nSECRET_CODE_ONLY\n```",
        binary.id to "Requires sorted input. Divide the interval in half. O(log N)."
    ))

    @Test fun exactTitleRanksBeforeContentMatches() {
        assertEquals(binary.id, index.search(" Binary SEARCH ").first().lesson?.id)
    }
    @Test fun naturalLanguageTermsAndPrefixesAreSearchable() {
        assertEquals(listOf(binary.id), index.search("sorted input").mapNotNull { it.lesson?.id })
        assertEquals(binary.id, index.search("divid inter").first().lesson?.id)
    }
    @Test fun blankAndNonMatchingQueriesReturnNoResults() {
        assertTrue(index.search("   ").isEmpty())
        assertTrue(index.search("%%%%").isEmpty())
        assertTrue(index.search("notfoundterm").isEmpty())
    }
    @Test fun topicAndLessonIdsRemainCanonicalAndUnique() {
        val results = index.search("searching")
        assertEquals("topic:searching", results.first().key)
        assertEquals(setOf("topic:searching", "lesson:linear", "lesson:binary"), results.map { it.key }.toSet())
    }
    @Test fun fencedCodeIsNotIndexedAndNoContentIsReturned() {
        assertTrue(index.search("secret_code_only").isEmpty())
        assertEquals(binary.title, index.search("interval").single().title)
    }
    @Test fun partialIndexKeepsTitlesAndUnavailableTopics() {
        val empty = topic.copy(id = "other", title = "Other")
        val partial = LearnSearchIndex(listOf(topic, empty), listOf(binary, binary), emptyMap(), 1)
        assertEquals(1, partial.missingContentCount)
        assertEquals(listOf(binary.id), partial.search("binary").mapNotNull { it.lesson?.id })
        assertEquals(false, partial.search("other").single().topicAvailable)
    }
    @Test fun directSearchBackRemainsInLearnAndHomeOriginIsUnchanged() {
        assertEquals(false, returnsHomeAfterLesson(AppDestination.LEARN, null))
        assertEquals(false, returnsHomeAfterLesson(AppDestination.LEARN, "searching"))
        assertEquals(true, returnsHomeAfterLesson(AppDestination.HOME, null))
        assertEquals(false, returnsHomeAfterLesson(AppDestination.HOME, "searching"))
    }
}
