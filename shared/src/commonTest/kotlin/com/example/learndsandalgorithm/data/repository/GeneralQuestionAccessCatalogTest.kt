package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.FreeLessonCatalog
import com.example.learndsandalgorithm.domain.model.GeneralQuestionAccessCatalog
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeneralQuestionAccessCatalogTest {
    private fun allows(paths: List<Set<String>>, lessons: Set<String>) = paths.any { lessons.containsAll(it) }

    @Test fun catalogCoversGeneralQuestionsAndValidLessons() = runBlocking {
        val content = productionTestContentRepository()
        val topics = content.getTopics()
        val lessons = topics.flatMap { content.getLessonsByTopic(it.id) }
        val general = topics.flatMap { content.getQuestionsByTopic(it.id) }
        val specific = lessons.flatMap { content.getQuestionsByLessonId(it.id) }
        val map = GeneralQuestionAccessCatalog.requirements
        val ids = lessons.map { it.id }.toSet()
        assertEquals(19, topics.size)
        assertEquals(94, lessons.size)
        assertEquals(224, general.size)
        assertEquals(224, general.map { it.id }.toSet().size)
        assertEquals(282, specific.size)
        assertEquals(282, specific.map { it.id }.toSet().size)
        assertEquals(224, map.size)
        assertEquals(general.map { it.id }.toSet(), map.keys)
        assertTrue(map.keys.intersect(specific.map { it.id }.toSet()).isEmpty())
        val approvedFree = """
            lesson_introduction_ds_1 lesson_introduction_ds_2 lesson_arrays_1 lesson_arrays_2 lesson_arrays_3
            lesson_linked_list_1 lesson_linked_list_2 lesson_stack_1 lesson_stack_2 lesson_queues_1 lesson_queues_2
            lesson_hash_tables_1 lesson_hash_tables_2 lesson_trees_1 lesson_trees_2 lesson_heap_1
            lesson_graphs_1 lesson_graphs_2 lesson_graphs_3 lesson_introduction_algo_1 lesson_introduction_algo_2 lesson_introduction_algo_3
            searching_1 searching_2 searching_3 sorting_1 sorting_4 lesson_brute_force_1
            lesson_iteration_recursion_1 lesson_iteration_recursion_3 lesson_divide_conquer_1 lesson_divide_conquer_3
            lesson_greedy_1 lesson_backtracking_1 lesson_dynamic_programming_1 lesson_dynamic_programming_2 lesson_branch_bound_1
        """.trim().split(Regex("\\s+")).toSet()
        assertEquals(37, approvedFree.size)
        assertEquals(approvedFree, FreeLessonCatalog.lessonIds)
        assertEquals(57, lessons.count { it.id !in approvedFree })
        val countsByTopic = general.groupBy { it.topicId }.mapValues { (_, questions) ->
            val free = questions.count { allows(map.getValue(it.id), approvedFree) }
            free to (questions.size - free)
        }
        assertEquals(topics.map { it.id }.toSet(), countsByTopic.keys)
        assertEquals(8 to 0, countsByTopic["introduction_ds"])
        assertEquals(8 to 0, countsByTopic["introduction_algo"])
        assertEquals(8 to 4, countsByTopic["linked_list"])
        assertEquals(8 to 8, countsByTopic["greedy"])
        assertEquals(8 to 7, countsByTopic["graphs"])
        assertEquals(8 to 7, countsByTopic["brute_force"])
        val freeGeneral = countsByTopic.values.sumOf { it.first }
        val lockedByTopic = countsByTopic.values.sumOf { it.second }
        val freeSpecific = specific.count { question -> question.lessonId?.let { it in approvedFree } == true }
        val lockedGeneral = general.size - freeGeneral
        val lockedSpecific = specific.size - freeSpecific
        assertEquals(152, freeGeneral)
        assertEquals(72, lockedGeneral)
        assertEquals(111, freeSpecific)
        assertEquals(171, lockedSpecific)
        assertEquals(263, freeGeneral + freeSpecific)
        assertEquals(243, lockedGeneral + lockedSpecific)
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = error("Eligibility must not write storage")
        }
        val freeResolver = QuestionAccessResolver(content, MonetizationRepository(content, storage))
        assertEquals(263, freeResolver.filterAccessible(general + specific).size)
        val newQuestions = specific.filter { it.lessonId in setOf("lesson_introduction_algo_3", "lesson_trees_5", "lesson_graphs_9", "searching_5") }
        assertEquals(12, newQuestions.size)
        assertEquals(setOf("lesson_introduction_algo_3"), freeResolver.filterAccessible(newQuestions).mapNotNull { it.lessonId }.toSet())
        assertEquals(3, freeResolver.filterAccessible(newQuestions).size)
        val introGeneral = general.filter { it.topicId == "introduction_ds" || it.topicId == "introduction_algo" }
        assertEquals(16, introGeneral.size)
        assertEquals(introGeneral.map { it.id }.toSet(), freeResolver.filterAccessible(introGeneral).map { it.id }.toSet())
        val addedFreeIds = setOf("q_linked_list_6", "q_linked_list_7", "q_greedy_9", "q_greedy_10", "q_greedy_11", "q_graphs_9", "q_graphs_10", "q_graphs_11", "q_brute_force_9", "q_brute_force_10", "q_brute_force_11")
        val addedRestrictedIds = setOf("q_linked_list_8", "q_greedy_12", "q_graphs_12", "q_brute_force_12")
        val addedGeneral = general.filter { it.id in addedFreeIds || it.id in addedRestrictedIds }
        assertEquals(15, addedGeneral.size)
        assertEquals(addedFreeIds, freeResolver.filterAccessible(addedGeneral).map { it.id }.toSet())
        val premiumResolver = QuestionAccessResolver(content, MonetizationRepository(content, storage,
            premium = PremiumEntitlementProvider { true }))
        assertEquals(506, premiumResolver.filterAccessible(general + specific).size)
        assertEquals(addedFreeIds + addedRestrictedIds, premiumResolver.filterAccessible(addedGeneral).map { it.id }.toSet())
        assertEquals(lockedGeneral, lockedByTopic)
        assertEquals(general.size, freeGeneral + lockedGeneral)
        assertEquals(specific.size, freeSpecific + lockedSpecific)
        map.values.forEach { paths ->
            assertTrue(paths.isNotEmpty())
            assertEquals(paths.size, paths.toSet().size)
            paths.forEach { group -> assertTrue(group.isNotEmpty()); assertTrue(ids.containsAll(group)) }
            assertTrue(allows(paths, ids))
        }
    }

    @Test fun r5b2EveryTopicHasEightValidPermanentFreeGeneralQuestions() = runBlocking {
        val content = productionTestContentRepository()
        val topics = content.getTopics()
        val lessons = topics.flatMap { content.getLessonsByTopic(it.id) }.associateBy { it.id }
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = error("Catalog access must not write storage")
        }
        val free = com.example.learndsandalgorithm.presentation.practice.QuizAvailability(content,
            QuestionAccessResolver(content, MonetizationRepository(content, storage)), true)
        val premium = com.example.learndsandalgorithm.presentation.practice.QuizAvailability(content,
            QuestionAccessResolver(content, MonetizationRepository(content, storage,
                premium = PremiumEntitlementProvider { true })), true)
        val freePools = free.generalQuestions(topics)
        val premiumPools = premium.generalQuestions(topics)
        val expectedPremium = mapOf(
            "introduction_ds" to 8,
            "introduction_algo" to 8,
            "arrays" to 11,
            "linear_search" to 8,
            "linked_list" to 12,
            "sorting" to 13,
            "stack" to 11,
            "brute_force" to 15,
            "queues" to 12,
            "iteration_recursion" to 11,
            "hash_tables" to 11,
            "divide_conquer" to 12,
            "trees" to 12,
            "greedy" to 16,
            "heap" to 13,
            "backtracking" to 12,
            "graphs" to 15,
            "dynamic_programming" to 12,
            "branch_bound" to 12,
        )
        assertEquals(topics.map { it.id }.toSet(), freePools.keys)
        assertEquals(topics.map { it.id }.toSet(), premiumPools.keys)
        assertEquals(topics.associate { it.id to 8 }, freePools.mapValues { it.value.size })
        assertEquals(expectedPremium, premiumPools.mapValues { it.value.size })
        val all = premiumPools.values.flatten()
        val freeQuestions = freePools.values.flatten()
        val newQuestions = all.filter { it.id.startsWith("q_r5b2_") }
        assertEquals(60, newQuestions.size)
        assertEquals(60, newQuestions.map { it.id }.toSet().size)
        assertEquals(60, newQuestions.map { it.statement.trim() }.toSet().size)
        assertTrue(freeQuestions.map { it.id }.toSet().containsAll(newQuestions.map { it.id }))
        assertTrue(newQuestions.all { it.lessonId == null && it.options.size == 4 && it.options.toSet().size == 4 })
        assertEquals((0..3).associateWith { 15 }, newQuestions.groupingBy { it.correctOptionIndex }.eachCount())
        newQuestions.forEach { question ->
            val paths = GeneralQuestionAccessCatalog.requirements.getValue(question.id)
            assertEquals(1, paths.size, question.id)
            val lessonId = paths.single().single()
            assertTrue(lessonId in FreeLessonCatalog.lessonIds, question.id)
            assertEquals(question.topicId, lessons.getValue(lessonId).topicId, question.id)
        }
        assertEquals(263, free.quickQuestions(topics).size)
        assertEquals(506, premium.quickQuestions(topics).size)
    }

    @Test fun alternativesAndJointRequirementsUseOrAndSemantics() {
        val paths = GeneralQuestionAccessCatalog.requirements.getValue("q_divide_conquer_2")
        assertTrue(allows(paths, setOf("searching_3")))
        assertTrue(allows(paths, setOf("lesson_divide_conquer_2")))
        assertFalse(allows(paths, emptySet()))
        val joint = GeneralQuestionAccessCatalog.requirements.getValue("q_graphs_3")
        assertFalse(allows(joint, setOf("lesson_graphs_3")))
        assertFalse(allows(joint, setOf("lesson_graphs_4")))
        assertTrue(allows(joint, setOf("lesson_graphs_3", "lesson_graphs_4")))
        val append = GeneralQuestionAccessCatalog.requirements.getValue("q_arrays_8")
        assertFalse(allows(append, setOf("lesson_arrays_2")))
        assertTrue(allows(append, setOf("lesson_arrays_2", "lesson_arrays_4")))
        val definition = GeneralQuestionAccessCatalog.requirements.getValue("q_sorting_quiz_8")
        assertTrue(allows(definition, setOf("sorting_1")))
        assertFalse(allows(definition, setOf("sorting_4")))
        val treeArrayComparison = GeneralQuestionAccessCatalog.requirements.getValue("q_trees_3")
        assertFalse(allows(treeArrayComparison, setOf("lesson_trees_4")))
        assertTrue(allows(treeArrayComparison, setOf("lesson_trees_4", "lesson_arrays_4")))
        assertEquals(listOf(setOf("lesson_stack_2"), setOf("lesson_stack_3")), GeneralQuestionAccessCatalog.requirements.getValue("q_stack_4"))
        assertEquals(listOf(setOf("lesson_queues_3"), setOf("lesson_queues_5")), GeneralQuestionAccessCatalog.requirements.getValue("q_queues_6"))
        assertEquals(listOf(setOf("lesson_hash_tables_3")), GeneralQuestionAccessCatalog.requirements.getValue("q_hash_tables_5"))
        assertEquals(listOf(setOf("lesson_graphs_3"), setOf("lesson_graphs_6")), GeneralQuestionAccessCatalog.requirements.getValue("q_graphs_2"))
        assertEquals(listOf(setOf("lesson_hash_tables_4")), GeneralQuestionAccessCatalog.requirements.getValue("q_hash_tables_7"))
        assertEquals(listOf(setOf("lesson_trees_4")), GeneralQuestionAccessCatalog.requirements.getValue("q_trees_8"))
        assertEquals(listOf(setOf("lesson_branch_bound_1")), GeneralQuestionAccessCatalog.requirements.getValue("q_branch_bound_3"))
    }
}
