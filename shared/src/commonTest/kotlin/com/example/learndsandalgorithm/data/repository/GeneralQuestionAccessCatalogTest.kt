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
        assertEquals(90, lessons.size)
        assertEquals(133, general.size)
        assertEquals(133, general.map { it.id }.toSet().size)
        assertEquals(270, specific.size)
        assertEquals(270, specific.map { it.id }.toSet().size)
        assertEquals(133, map.size)
        assertEquals(general.map { it.id }.toSet(), map.keys)
        assertTrue(map.keys.intersect(specific.map { it.id }.toSet()).isEmpty())
        val approvedFree = """
            lesson_introduction_ds_1 lesson_introduction_ds_2 lesson_arrays_1 lesson_arrays_2 lesson_arrays_3
            lesson_linked_list_1 lesson_linked_list_2 lesson_stack_1 lesson_stack_2 lesson_queues_1 lesson_queues_2
            lesson_hash_tables_1 lesson_hash_tables_2 lesson_trees_1 lesson_trees_2 lesson_heap_1
            lesson_graphs_1 lesson_graphs_2 lesson_graphs_3 lesson_introduction_algo_1 lesson_introduction_algo_2
            searching_1 searching_2 searching_3 sorting_1 sorting_4 lesson_brute_force_1
            lesson_iteration_recursion_1 lesson_iteration_recursion_3 lesson_divide_conquer_1 lesson_divide_conquer_3
            lesson_greedy_1 lesson_backtracking_1 lesson_dynamic_programming_1 lesson_dynamic_programming_2 lesson_branch_bound_1
        """.trim().split(Regex("\\s+")).toSet()
        assertEquals(36, approvedFree.size)
        assertEquals(approvedFree, FreeLessonCatalog.lessonIds)
        assertEquals(54, lessons.count { it.id !in approvedFree })
        val countsByTopic = general.groupBy { it.topicId }.mapValues { (_, questions) ->
            val free = questions.count { allows(map.getValue(it.id), approvedFree) }
            free to (questions.size - free)
        }
        val freeGeneral = countsByTopic.values.sumOf { it.first }
        val lockedByTopic = countsByTopic.values.sumOf { it.second }
        val freeSpecific = specific.count { question -> question.lessonId?.let { it in approvedFree } == true }
        val lockedGeneral = general.size - freeGeneral
        val lockedSpecific = specific.size - freeSpecific
        assertEquals(65, freeGeneral)
        assertEquals(68, lockedGeneral)
        assertEquals(108, freeSpecific)
        assertEquals(162, lockedSpecific)
        assertEquals(173, freeGeneral + freeSpecific)
        assertEquals(230, lockedGeneral + lockedSpecific)
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = error("Eligibility must not write storage")
        }
        val freeResolver = QuestionAccessResolver(content, MonetizationRepository(content, storage))
        assertEquals(173, freeResolver.filterAccessible(general + specific).size)
        val premiumResolver = QuestionAccessResolver(content, MonetizationRepository(content, storage,
            premium = PremiumEntitlementProvider { true }))
        assertEquals(403, premiumResolver.filterAccessible(general + specific).size)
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
