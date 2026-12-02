package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.CancellationException
import kotlin.test.*

class QuestionAccessResolverTest {
    private class Fixture(omittedLessons: Set<String> = emptySet()) {
        private val lessonPairs = listOf(
            "lesson_arrays_1" to "arrays", "lesson_arrays_2" to "arrays", "lesson_arrays_4" to "arrays",
            "lesson_trees_1" to "trees", "lesson_trees_3" to "trees", "lesson_trees_4" to "trees",
            "lesson_graphs_3" to "graphs", "lesson_graphs_4" to "graphs",
            "lesson_stack_2" to "stack", "lesson_stack_3" to "stack",
            "lesson_divide_conquer_2" to "divide", "searching_3" to "searching"
        )
        val lessons = lessonPairs.filter { it.first !in omittedLessons }.mapIndexed { i, (id, topic) ->
            Lesson(id, topic, id, i, 0, "")
        }
        private fun q(id: String, topic: String, lesson: String? = null) =
            Question(id, topic, id, listOf("a", "b"), 0, "explanation", QuestionDifficulty.EASY, lesson)
        val questions = listOf(
            q("specific_free", "arrays", "lesson_arrays_1"),
            q("specific_array", "arrays", "lesson_arrays_4"),
            q("specific_tree", "trees", "lesson_trees_4"),
            q("specific_tree_other", "trees", "lesson_trees_3"),
            q("specific_graph", "graphs", "lesson_graphs_4"),
            q("q_arrays_1", "arrays"), q("q_arrays_2", "arrays"), q("q_arrays_8", "arrays"),
            q("q_trees_3", "trees"), q("q_trees_6", "trees"), q("q_trees_8", "trees"),
            q("q_stack_4", "stack"), q("q_divide_conquer_2", "divide"),
            q("missing_mapping", "trees"), q("invalid_lesson", "trees", "missing_lesson"),
            q("wrong_topic", "trees", "lesson_arrays_4")
        )
        var topicReads = 0
        var lessonReads = 0
        var generalReads = 0
        var specificReads = 0
        val content = object : ContentRepository {
            override suspend fun getTopics(): List<Topic> {
                topicReads++
                return listOf("arrays", "trees", "graphs", "stack", "divide", "searching").mapIndexed { i, id ->
                    Topic(id, id, TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, i)
                }
            }
            override suspend fun getLessonsByTopic(topicId: String): List<Lesson> {
                lessonReads++
                return lessons.filter { it.topicId == topicId }
            }
            override suspend fun getLessonById(id: String) = lessons.find { it.id == id }
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String): List<Question> {
                generalReads++
                // Malformed entries are deliberately returned as catalog content for integrity tests.
                return questions.filter { it.topicId == topicId &&
                    (it.lessonId == null || it.id == "invalid_lesson" || it.id == "wrong_topic") }
            }
            override suspend fun getQuestionsByLessonId(lessonId: String): List<Question> {
                specificReads++
                return questions.filter { it.lessonId == lessonId && it.id != "wrong_topic" }
            }
        }
        var clock = 1_000_000L
        var premium = false
        var premiumReads = 0
        var reads = 0
        var writes = 0
        var stored: String? = null
        var readFailure: Exception? = null
        val storage = object : MonetizationStorage {
            override fun read(): String? { reads++; readFailure?.let { throw it }; return stored }
            override fun write(record: String) { writes++; stored = record }
        }
        val repository = MonetizationRepository(content, storage, MonetizationClock { clock },
            PremiumEntitlementProvider { premiumReads++; premium })
        val resolver = QuestionAccessResolver(content, repository)
        fun question(id: String) = questions.single { it.id == id }
        suspend fun allowed(id: String) = resolver.isAccessible(question(id))
        suspend fun activate(kind: PassKind, id: String) {
            val target = PassTarget(kind, id)
            assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(target))
            repeat(kind.rewardsRequired) { index ->
                val token = "${kind.name}-$id-$index"
                assertEquals(RewardSessionResult.STARTED, repository.beginRewardSession(target, "session-$token"))
                assertEquals(if (index == kind.rewardsRequired - 1) RewardResult.ACTIVATED else RewardResult.PROGRESS,
                    repository.recordEarnedReward(target, "event-$token", "session-$token"))
            }
        }
    }

    @Test fun freeAccessAndRequirementAlternatives() = runBlocking {
        val f = Fixture()
        assertTrue(f.allowed("specific_free"))
        assertFalse(f.allowed("specific_array"))
        assertTrue(f.allowed("q_arrays_1"))
        assertFalse(f.allowed("q_arrays_2"))
        assertTrue(f.allowed("q_stack_4")) // first alternative
        assertTrue(f.allowed("q_divide_conquer_2")) // cross-topic searching alternative
        assertTrue(f.allowed("q_trees_6")) // cross-topic graphs alternative
        assertFalse(f.allowed("q_arrays_8")) // one of two required lessons
        assertFalse(f.allowed("q_trees_3"))
        val alternative = Fixture(setOf("lesson_stack_2", "searching_3", "lesson_graphs_3"))
        assertFalse(alternative.allowed("q_stack_4"))
        alternative.activate(PassKind.LESSON, "lesson_stack_3")
        assertTrue(alternative.allowed("q_stack_4")) // second alternative
        val cross = Fixture(setOf("searching_3"))
        assertFalse(cross.allowed("q_divide_conquer_2"))
        cross.activate(PassKind.LESSON, "lesson_divide_conquer_2")
        assertTrue(cross.allowed("q_divide_conquer_2"))
        val otherCross = Fixture(setOf("lesson_graphs_3"))
        assertFalse(otherCross.allowed("q_trees_6"))
        otherCross.activate(PassKind.LESSON, "lesson_trees_3")
        assertTrue(otherCross.allowed("q_trees_6"))
        val missingRequirement = Fixture(setOf("lesson_arrays_2"))
        missingRequirement.activate(PassKind.LESSON, "lesson_arrays_4")
        assertFalse(missingRequirement.allowed("q_arrays_8"))
    }

    @Test fun lessonPassSatisfiesRequirementsButDoesNotCoverTopic() = runBlocking {
        val f = Fixture()
        f.activate(PassKind.LESSON, "lesson_arrays_4")
        assertTrue(f.allowed("specific_array"))
        assertTrue(f.allowed("q_arrays_2"))
        assertTrue(f.allowed("q_arrays_8")) // free arrays_2 AND passed arrays_4
        assertFalse(f.allowed("q_trees_3")) // trees_4 is still locked
        assertFalse(f.allowed("specific_tree"))
        assertFalse(f.allowed("missing_mapping"))
    }

    @Test fun topicPassCoversItsOwnQuestionsAndCrossTopicRequirements() = runBlocking {
        val trees = Fixture()
        trees.activate(PassKind.TOPIC, "trees")
        assertTrue(trees.allowed("specific_tree"))
        assertTrue(trees.allowed("specific_tree_other"))
        assertTrue(trees.allowed("q_trees_3")) // arrays_4 remains locked
        assertTrue(trees.allowed("missing_mapping"))
        assertFalse(trees.allowed("specific_array"))
        assertFalse(trees.allowed("specific_graph"))
        assertFalse(trees.allowed("invalid_lesson"))
        assertTrue(trees.resolver.filterAccessible(trees.questions.filter {
            it.topicId == "trees" && it.id != "invalid_lesson" && it.id != "wrong_topic"
        }).size == trees.questions.count {
            it.topicId == "trees" && it.id != "invalid_lesson" && it.id != "wrong_topic"
        })
        val arrays = Fixture()
        arrays.activate(PassKind.TOPIC, "arrays")
        assertFalse(arrays.allowed("q_trees_3"))
        arrays.activate(PassKind.LESSON, "lesson_trees_4")
        assertTrue(arrays.allowed("q_trees_3")) // cross-topic AND across passes
    }

    @Test fun combinedPassesExpireIndependentlyAndDoNotDuplicate() = runBlocking {
        val f = Fixture()
        f.activate(PassKind.LESSON, "lesson_trees_4")
        assertFalse(f.allowed("q_trees_3"))
        f.clock += 1_000
        f.activate(PassKind.TOPIC, "arrays")
        assertTrue(f.allowed("q_trees_3"))
        val q = f.question("specific_array")
        assertEquals(listOf(q), f.resolver.filterAccessible(listOf(q, q)))
        f.clock += PassKind.LESSON.durationMillis - 1_000
        assertFalse(f.allowed("specific_tree"))
        assertFalse(f.allowed("q_trees_3"))
        assertTrue(f.allowed("specific_array"))
        assertTrue(f.allowed("specific_free"))
        f.clock += 1_000
        assertFalse(f.allowed("specific_array"))
        assertTrue(f.allowed("specific_free"))
        val reverse = Fixture()
        reverse.activate(PassKind.TOPIC, "arrays")
        reverse.clock += 1_000
        reverse.activate(PassKind.LESSON, "lesson_trees_4")
        reverse.clock += PassKind.TOPIC.durationMillis - 1_000
        assertFalse(reverse.allowed("specific_array"))
        assertTrue(reverse.allowed("specific_tree"))
        assertFalse(reverse.allowed("q_trees_3"))
        val overlap = Fixture()
        overlap.activate(PassKind.LESSON, "lesson_arrays_4")
        overlap.clock += 1_000
        overlap.activate(PassKind.TOPIC, "arrays")
        overlap.clock += PassKind.LESSON.durationMillis - 1_000
        assertTrue(overlap.allowed("specific_array"))
        assertEquals(listOf(overlap.question("specific_array")), overlap.resolver.filterAccessible(
            listOf(overlap.question("specific_array"), overlap.question("specific_array"))))
    }

    @Test fun premiumIntegrityOrderAndReadOnlyFiltering() = runBlocking {
        val f = Fixture()
        val settings = MapSettings()
        val progress = SettingsProgressRepository(settings)
        progress.markLessonCompleted("lesson_arrays_4", 50)
        progress.saveQuestionAnswer("lesson_arrays_4", "q", 2)
        f.activate(PassKind.LESSON, "lesson_arrays_4")
        val before = f.stored
        val writes = f.writes
        val locked = f.question("specific_tree")
        assertFalse(f.resolver.isAccessible(locked.copy(topicId = "arrays", lessonId = "lesson_arrays_1")))
        assertFalse(f.resolver.isAccessible(locked.copy(id = "unknown")))
        assertFalse(f.allowed("invalid_lesson"))
        assertFalse(f.allowed("wrong_topic"))
        val first = f.question("specific_free").copy(statement = "first supplied content")
        val duplicate = first.copy(statement = "later duplicate")
        val second = f.question("specific_array")
        assertEquals(listOf(second, f.question("specific_free")), f.resolver.filterAccessible(listOf(second, first, duplicate, locked)))
        assertEquals(before, f.stored)
        assertEquals(writes, f.writes)
        assertEquals(50, progress.getTotalXp())
        assertEquals(setOf("lesson_arrays_4"), progress.getCompletedLessonIds())
        assertEquals(mapOf("q" to 2), progress.getQuestionAnswers("lesson_arrays_4"))
        f.premium = true
        val valid = f.questions.filter { it.id != "invalid_lesson" && it.id != "wrong_topic" }
        assertEquals(valid, f.resolver.filterAccessible(f.questions + f.questions))
        assertFalse(f.resolver.isAccessible(locked.copy(id = "unknown")))
        f.premium = false
        assertFalse(f.allowed("specific_tree"))
    }

    @Test fun storageFailureKeepsFreeAndPremiumButNeverPassAccess() = runBlocking {
        val f = Fixture()
        f.activate(PassKind.LESSON, "lesson_arrays_4")
        val record = f.stored
        f.readFailure = IllegalStateException("unavailable")
        assertTrue(f.allowed("specific_free"))
        assertTrue(f.allowed("q_arrays_1"))
        assertFalse(f.allowed("specific_array"))
        assertFalse(f.allowed("q_arrays_2"))
        f.premium = true
        assertTrue(f.allowed("specific_array"))
        assertTrue(f.allowed("q_trees_3"))
        assertFalse(f.allowed("invalid_lesson"))
        assertEquals(record, f.stored)
        f.readFailure = CancellationException("cancelled")
        assertFailsWith<CancellationException> { f.resolver.isAccessible(f.question("specific_free")) }
        val topicPass = Fixture()
        topicPass.activate(PassKind.TOPIC, "trees")
        assertTrue(topicPass.allowed("q_trees_3"))
        topicPass.readFailure = IllegalStateException("unavailable")
        assertFalse(topicPass.allowed("q_trees_3"))
        assertFalse(topicPass.allowed("specific_tree"))
    }

    @Test fun canonicalOutputDiscardsAllCallerSuppliedContent() = runBlocking {
        val f = Fixture()
        val canonical = f.question("specific_free")
        val altered = canonical.copy(topicId = "trees", lessonId = "lesson_trees_4", statement = "altered",
            options = listOf("x", "y"), correctOptionIndex = 1, explanation = "altered", difficulty = QuestionDifficulty.HARD)
        assertEquals(listOf(canonical), f.resolver.filterAccessible(listOf(altered, canonical)))
    }

    @Test fun eachOperationUsesOneFreshSnapshotAndLoadsCatalogOnce() = runBlocking {
        val f = Fixture()
        f.resolver.filterAccessible(f.questions + f.questions)
        assertEquals(1, f.reads)
        assertEquals(1, f.premiumReads)
        assertEquals(1, f.topicReads)
        assertEquals(6, f.lessonReads)
        assertEquals(6, f.generalReads)
        assertEquals(f.lessons.size, f.specificReads)
        f.premium = true
        assertTrue(f.allowed("specific_tree"))
        assertEquals(2, f.reads)
        assertEquals(2, f.premiumReads)
    }
}
