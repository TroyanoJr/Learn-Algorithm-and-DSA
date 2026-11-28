package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.data.dto.LessonDto
import com.example.learndsandalgorithm.data.dto.QuestionDto
import com.example.learndsandalgorithm.data.dto.TopicDto
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import learndsandalgorithm.shared.generated.resources.Res

class ContentRepositoryImpl(
    private val readResourceText: suspend (String) -> String = { path ->
        Res.readBytes(path).decodeToString()
    }
) : ContentRepository {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private var cachedTopics: List<Topic>? = null
    private var cachedLessons: List<Lesson>? = null
    private var cachedQuestions: List<Question>? = null
    private val topicsMutex = Mutex()
    private val lessonsMutex = Mutex()
    private val questionsMutex = Mutex()

    override suspend fun getTopics(): List<Topic> {
        cachedTopics?.let { return it }
        return topicsMutex.withLock {
            cachedTopics?.let { return@withLock it }
            try {
                val topicsJson = readResourceText("files/topics.json")
                json.decodeFromString<List<TopicDto>>(topicsJson)
                    .map { it.toDomain() }
                    .sortedBy { it.order }
                    .also { cachedTopics = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException("Failed to load topics from files/topics.json", e)
            }
        }
    }

    override suspend fun getLessonsByTopic(topicId: String): List<Lesson> {
        if (topicId.isBlank()) return emptyList()
        val allLessons = getAllLessons()
        return allLessons.filter { it.topicId == topicId }.sortedBy { it.order }
    }

    override suspend fun getLessonById(id: String): Lesson? {
        if (id.isBlank()) return null
        val allLessons = getAllLessons()
        return allLessons.find { it.id == id }
    }

    override suspend fun getLessonContent(lesson: Lesson): String {
        require(lesson.contentPath.isNotBlank()) { "Lesson '${lesson.id}' has an invalid content path." }
        return try {
            readResourceText(lesson.contentPath)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalStateException("Failed to load lesson content for '${lesson.id}' from ${lesson.contentPath}", e)
        }
    }

    override suspend fun getQuestionsByTopic(topicId: String): List<Question> {
        if (topicId.isBlank()) return emptyList()
        val allQuestions = getAllQuestions()
        return allQuestions.filter { it.topicId == topicId && it.lessonId == null }
    }

    override suspend fun getQuestionsByLessonId(lessonId: String): List<Question> {
        if (lessonId.isBlank()) return emptyList()
        val allQuestions = getAllQuestions()
        return allQuestions.filter { it.lessonId == lessonId }
    }

    private suspend fun getAllLessons(): List<Lesson> {
        cachedLessons?.let { return it }
        return lessonsMutex.withLock {
            cachedLessons?.let { return@withLock it }
            try {
                val lessonsJson = readResourceText("files/lessons.json")
                json.decodeFromString<List<LessonDto>>(lessonsJson)
                    .map { it.toDomain() }
                    .also { cachedLessons = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException("Failed to load lessons from files/lessons.json", e)
            }
        }
    }

    private suspend fun getAllQuestions(): List<Question> {
        cachedQuestions?.let { return it }
        return questionsMutex.withLock {
            cachedQuestions?.let { return@withLock it }
            try {
                val questionsJson = readResourceText("files/questions.json")
                json.decodeFromString<List<QuestionDto>>(questionsJson)
                    .map { it.toDomain() }
                    .also { cachedQuestions = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException("Failed to load questions from files/questions.json: ${e.message}", e)
            }
        }
    }
}
