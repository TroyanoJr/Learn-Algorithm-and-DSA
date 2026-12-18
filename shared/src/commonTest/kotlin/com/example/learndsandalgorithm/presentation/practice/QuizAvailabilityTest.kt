package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.home.recommendedPracticeInfo
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.*

class QuizAvailabilityTest {
    @Test fun implementedUnavailableModesAreNotComingSoon() {
        assertEquals("Unavailable", practiceUnavailableLabel(implemented = true))
        assertEquals("Coming Soon", practiceUnavailableLabel(implemented = false))
    }

    private class Fixture(generalTransform: (List<Question>) -> List<Question> = { it }) {
        val topics = listOf("arrays", "trees").mapIndexed { i, id ->
            Topic(id, id, TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, i)
        }
        val lessons = listOf(
            Lesson("lesson_arrays_1", "arrays", "Free", 1, 0, ""),
            Lesson("lesson_arrays_4", "arrays", "Locked", 4, 0, ""),
            Lesson("lesson_trees_4", "trees", "Locked", 4, 0, "")
        )
        private fun q(id: String, topic: String, lesson: String? = null) = Question(
            id, topic, id, listOf("a", "b"), 0, "explanation", QuestionDifficulty.EASY, lesson)
        val general = generalTransform(listOf(q("q_arrays_1", "arrays"), q("q_arrays_2", "arrays"), q("q_trees_3", "trees")))
        val specific = (0 until 8).map { q("free-$it", "arrays", "lesson_arrays_1") } +
            q("locked-array", "arrays", "lesson_arrays_4") + q("locked-tree", "trees", "lesson_trees_4")
        val content = object : ContentRepository {
            override suspend fun getTopics() = topics
            override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
            override suspend fun getLessonById(id: String) = lessons.find { it.id == id }
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = general.filter { it.topicId == topicId }
            override suspend fun getQuestionsByLessonId(lessonId: String) = specific.filter { it.lessonId == lessonId }
        }
        var time = 1_000_000L
        val storage = object : MonetizationStorage {
            var value: String? = null
            override fun read() = value
            override fun write(record: String) { value = record }
        }
        val repo = MonetizationRepository(content, storage, MonetizationClock { time })
        val resolver = QuestionAccessResolver(content, repo)
        val enforced = QuizAvailability(content, resolver, true)
        val unrestricted = QuizAvailability(content, resolver)
        suspend fun activate(kind: PassKind, id: String) {
            val target = PassTarget(kind, id)
            assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(target))
            repeat(kind.rewardsRequired) { i ->
                val token = "${kind.name}-$id-$i"
                assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(target, token))
                val expected = if (i == kind.rewardsRequired - 1) RewardResult.ACTIVATED else RewardResult.PROGRESS
                assertEquals(expected, repo.recordEarnedReward(target, "event-$token", token))
            }
        }
    }

    @Test fun topicCountsAndQuickPoolUseSameAccessAndKeepAssociationsSeparate() = runBlocking {
        val f = Fixture()
        val counts = f.enforced.generalQuestions(f.topics)
        assertEquals(listOf("q_arrays_1"), counts["arrays"]?.map { it.id })
        assertTrue(counts["trees"].isNullOrEmpty())
        assertTrue(counts.values.flatten().all { it.lessonId == null })
        val homeRecommendation = recommendedPracticeInfo(f.topics.first(), counts["arrays"].orEmpty())
        assertEquals(counts["arrays"]?.size, homeRecommendation.questionCount)
        val pool = f.enforced.quickQuestions(f.topics)
        assertEquals(9, pool.size)
        val selected = selectQuickQuizQuestions(pool, Random(1))
        assertEquals(8, selected.size)
        assertEquals(8, selected.map { it.id }.toSet().size)
        assertTrue(selected.all { it in pool })
        assertFailsWith<IllegalArgumentException> { selectQuickQuizQuestions(pool.take(7), Random(1)) }
        assertFailsWith<IllegalStateException> { requireTopicQuestions(counts, "missing") }
        assertFailsWith<IllegalStateException> { requireTopicQuestions(counts, "trees") }
        assertEquals(counts["arrays"], requireTopicQuestions(counts, "arrays"))
    }

    @Test fun malformedGeneralQuestionsDoNotEnterEitherQuizPool() = runBlocking {
        val f = Fixture { questions ->
            questions.map { q ->
                when (q.id) {
                    "q_arrays_1" -> q.copy(correctOptionIndex = q.options.size)
                    "q_arrays_2" -> q.copy(type = QuestionType.TRUE_FALSE, options = listOf("False", "True"))
                    else -> q
                }
            }
        }
        val unrestricted = f.unrestricted.generalQuestions(f.topics)
        assertEquals(setOf("trees"), unrestricted.keys)
        assertEquals(listOf("q_trees_3"), unrestricted.getValue("trees").map { it.id })
        assertEquals(1, prepareQuizQuestions(unrestricted.values.flatten()).size)
        assertTrue(f.enforced.generalQuestions(f.topics).isEmpty())
        val quick = f.unrestricted.quickQuestions(f.topics)
        assertFalse(quick.any { it.id == "q_arrays_1" || it.id == "q_arrays_2" })
        assertTrue(quick.any { it.id == "q_trees_3" })
        val enforcedQuick = f.enforced.quickQuestions(f.topics)
        assertEquals(8, enforcedQuick.size)
        assertEquals(8, selectQuickQuizQuestions(enforcedQuick, Random(2)).size)
    }

    @Test fun genuineRetryPreservesQuestionAndOptionOrderAndRechecksAccess(): Unit = runBlocking {
        val f = Fixture()
        f.activate(PassKind.LESSON, "lesson_arrays_4")
        val accessible = f.enforced.quickQuestions(f.topics)
        val original = prepareQuizQuestions(accessible.filter { it.id.startsWith("free-") }.take(7) + accessible.single { it.id == "locked-array" })
        val snapshots = original.map { it.toSnapshot() }
        assertEquals(original, prepareRetriedQuestions(snapshots, true, accessible))
        val firstId = newPracticeAttemptId(null, Random(7))
        val retryId = newPracticeAttemptId(firstId, Random(8))
        assertNotEquals(firstId, retryId)
        val topicQuestions = f.enforced.generalQuestions(f.topics)["arrays"].orEmpty()
        val topicOriginal = prepareQuizQuestions(topicQuestions).reversed()
        assertEquals(topicOriginal, prepareRetriedQuestions(topicOriginal.map { it.toSnapshot() }, false, topicQuestions))
        f.time += PassKind.LESSON.durationMillis
        assertFailsWith<IllegalArgumentException> { prepareRetriedQuestions(snapshots, true, f.enforced.quickQuestions(f.topics)) }
        assertFailsWith<IllegalArgumentException> { prepareRetriedQuestions(topicOriginal.map { it.toSnapshot() }, false, f.enforced.generalQuestions(f.topics)["arrays"].orEmpty()) }
    }

    @Test fun startsAndRetriesReevaluatePassesWhilePreparedAttemptRemainsStable() = runBlocking {
        val f = Fixture()
        f.activate(PassKind.LESSON, "lesson_arrays_4")
        assertEquals(2, f.enforced.generalQuestions(f.topics)["arrays"]?.size)
        assertTrue(f.enforced.quickQuestions(f.topics).any { it.id == "locked-array" })
        val attempt = prepareQuizQuestions(selectQuickQuizQuestions(f.enforced.quickQuestions(f.topics), Random(4)))
        val serialized = attempt.map { it.toSnapshot() }
        AuthorizedQuizAttempt.record("quick", true, serialized, true)
        val answers = recordQuizAnswer(emptyMap(), attempt.first(), 0)
        val duration = finishQuizDuration(100, 1200, null)
        f.time += PassKind.LESSON.durationMillis
        assertEquals(1, f.enforced.generalQuestions(f.topics)["arrays"]?.size)
        assertFalse(f.enforced.quickQuestions(f.topics).any { it.id == "locked-array" })
        assertTrue(AuthorizedQuizAttempt.matches("quick", true, serialized, true))
        assertFalse(AuthorizedQuizAttempt.matches("quick", true, serialized, false))
        assertEquals(attempt, restoreQuickQuizQuestions(serialized))
        assertEquals(mapOf(attempt.first().id to 0), answers)
        assertEquals(1100L, duration)
        assertFalse(AuthorizedQuizAttempt.matches("arrays", false, serialized, true))
        assertFalse(AuthorizedQuizAttempt.matches("quick", true, serialized.drop(1), true))
        AuthorizedQuizAttempt.clear()
        assertFalse(AuthorizedQuizAttempt.matches("quick", true, serialized, true))
        assertTrue(matchesCanonicalSnapshot(attempt, f.unrestricted.quickQuestions(f.topics)))
        assertFalse(matchesCanonicalSnapshot(attempt.mapIndexed { i, q ->
            if (i == 0) q.copy(statement = "modified") else q
        }, f.unrestricted.quickQuestions(f.topics)))
    }

    @Test fun lessonPassRespectsCrossTopicRequirementAndDefaultIsUnrestricted() = runBlocking {
        val f = Fixture()
        assertEquals(2, f.unrestricted.generalQuestions(f.topics)["arrays"]?.size)
        assertEquals(1, f.unrestricted.generalQuestions(f.topics)["trees"]?.size)
        assertEquals(f.general.size + f.specific.size, f.unrestricted.quickQuestions(f.topics).size)
        assertTrue(f.enforced.generalQuestions(f.topics)["trees"].isNullOrEmpty())
        f.activate(PassKind.LESSON, "lesson_trees_4")
        assertTrue(f.enforced.generalQuestions(f.topics)["trees"].isNullOrEmpty())
        assertTrue(f.enforced.quickQuestions(f.topics).any { it.id == "locked-tree" })
        assertFalse(f.enforced.quickQuestions(f.topics).any { it.id == "locked-array" })
    }
}
