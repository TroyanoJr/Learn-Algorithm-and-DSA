package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CancellationException

internal data class LearnSearchResult(val topic: Topic, val lesson: Lesson? = null, val topicAvailable: Boolean = true) {
    val key: String get() = lesson?.let { "lesson:${it.id}" } ?: "topic:${topic.id}"
    val title: String get() = lesson?.title ?: topic.title
}

private fun words(text: String): List<String> = buildList {
    val word = StringBuilder()
    fun flush() {
        if (word.isNotEmpty()) { add(word.toString()); word.clear() }
    }
    text.lowercase().forEach { char ->
        if (char.isLetterOrDigit()) word.append(char) else flush()
    }
    flush()
}
private fun normalized(text: String): String = words(text).joinToString(" ")

/** Index natural-language material, not code samples or displayed protected content. */
private fun searchableProse(markdown: String): String = buildString {
    var fence: Char? = null
    markdown.lineSequence().forEach { line ->
        val trimmed = line.trimStart()
        val marker = when {
            trimmed.startsWith("```") -> '`'
            trimmed.startsWith("~~~") -> '~'
            else -> null
        }
        if (marker != null) {
            if (fence == null) fence = marker else if (fence == marker) fence = null
        } else if (fence == null) appendLine(line)
    }
}

/** Catalog-only destinations; no entitlement or authorization is derived from a match. */
internal class LearnSearchIndex(
    topics: List<Topic>,
    lessons: List<Lesson>,
    proseByLesson: Map<String, String>,
    val missingContentCount: Int = 0
) {
    private data class Entry(val result: LearnSearchResult, val title: String, val titleWords: Set<String>, val allWords: Set<String>)
    private val entries: List<Entry> = buildList {
        val byTopic = lessons.distinctBy { it.id }.groupBy { it.topicId }
        topics.distinctBy { it.id }.forEach { topic ->
            val children = byTopic[topic.id].orEmpty()
            val topicTitle = normalized(topic.title)
            add(Entry(LearnSearchResult(topic, topicAvailable = children.isNotEmpty()), topicTitle,
                words(topic.title).toSet(), words(topic.title).toSet()))
            children.forEach { lesson ->
                val title = normalized(lesson.title)
                add(Entry(LearnSearchResult(topic, lesson), title, words(lesson.title).toSet(),
                    words(lesson.title + " " + topic.title + " " + searchableProse(proseByLesson[lesson.id].orEmpty())).toSet()))
            }
        }
    }

    fun search(query: String): List<LearnSearchResult> {
        val tokens = words(query.take(160)).distinct()
        if (tokens.isEmpty()) return emptyList()
        val phrase = tokens.joinToString(" ")
        fun matches(tokens: List<String>, available: Set<String>) = tokens.all { term ->
            available.any { word -> word == term || word.startsWith(term) }
        }
        return entries.mapNotNull { entry ->
            if (!matches(tokens, entry.allWords)) null else {
                val rank = when {
                    entry.title == phrase -> 0
                    entry.title.startsWith(phrase) -> 1
                    entry.title.contains(phrase) -> 2
                    matches(tokens, entry.titleWords) -> 3
                    else -> 4
                }
                rank to entry.result
            }
        }.sortedWith(compareBy<Pair<Int, LearnSearchResult>> { it.first }
            .thenBy { it.second.topic.order }.thenBy { it.second.lesson?.order ?: 0 }
            .thenBy { it.second.key }).map { it.second }
    }
}

internal suspend fun buildLearnSearchIndex(repository: ContentRepository, topics: List<Topic>, lessons: List<Lesson>): LearnSearchIndex {
    val prose = mutableMapOf<String, String>()
    var missing = 0
    lessons.distinctBy { it.id }.forEach { lesson ->
        try {
            prose[lesson.id] = repository.getLessonContent(lesson)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Titles remain searchable; explicitly expose incomplete coverage, never a false full index.
            missing++
        }
    }
    return LearnSearchIndex(topics, lessons, prose, missing)
}
