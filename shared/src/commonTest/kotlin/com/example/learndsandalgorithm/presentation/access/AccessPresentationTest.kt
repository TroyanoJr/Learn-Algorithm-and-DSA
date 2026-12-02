package com.example.learndsandalgorithm.presentation.access

import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.presentation.home.canonicalCompletedCount
import com.example.learndsandalgorithm.presentation.home.curriculumProgressPercent
import com.example.learndsandalgorithm.presentation.home.selectContinueLearning
import com.example.learndsandalgorithm.presentation.home.shouldShowPremiumPromotion
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class AccessPresentationTest {
    private class Fixture(enabled: Boolean = true) {
        val content = productionTestContentRepository()
        var now = 1_000_000L
        var premium = false
        var premiumFailure = false
        var writes = 0
        var raw: String? = null
        val storage = object : MonetizationStorage {
            override fun read() = raw
            override fun write(record: String) { writes++; raw = record }
        }
        val repository = MonetizationRepository(content, storage, MonetizationClock { now }, PremiumEntitlementProvider { if (premiumFailure) error("unavailable") else premium })
        val service = LessonAccessService(content, repository, enabled)
    }

    @Test fun overlappingPassesAndPendingProgressAreCanonicalAndIndependent(): Unit = runBlocking {
        val f = Fixture()
        f.raw = """{"version":2,"lessonPasses":{"lesson_arrays_4":1060000,"lesson_trees_4":1120000,"missing":1120000},"topicPasses":{"arrays":1180000,"missing":1180000},"lessonProgress":{"lesson_trees_3":1,"missing":1},"topicProgress":{"trees":2,"missing":1},"rewardEvents":[],"lessonActivations":2,"topicActivations":1}"""
        val before = f.raw
        val presentation = f.service.presentation()
        assertEquals(setOf("lesson_arrays_4", "lesson_trees_4", "arrays"), presentation.passes.map { it.targetId }.toSet())
        assertEquals(setOf("lesson_trees_3", "trees"), presentation.pending.map { it.targetId }.toSet())
        assertEquals(2, presentation.pending.single { it.targetId == "lesson_trees_3" }.required)
        assertEquals(4, presentation.pending.single { it.targetId == "trees" }.required)
        assertEquals(LessonIndicator.LESSON_PASS, lessonIndicator(presentation.decisions["lesson_arrays_4"], presentation))
        assertEquals(LessonIndicator.LESSON_PASS, lessonIndicator(presentation.decisions["lesson_trees_4"], presentation))
        assertEquals(LessonIndicator.NORMAL, lessonIndicator(presentation.decisions["lesson_arrays_1"], presentation))
        assertEquals(LessonAccess.FREE, presentation.decisions.getValue("lesson_arrays_1").access)
        assertEquals(LessonIndicator.UNAVAILABLE, lessonIndicator(null, presentation))
        assertEquals(60_000L, accessRefreshDelay(presentation))
        assertEquals(30_000L, accessRefreshDelay(presentation, presentation.evaluatedAtMillis + 30_000L))
        assertEquals(1L, accessRefreshDelay(presentation, 1_060_000L))
        f.now = 1_060_000L
        val afterExpiry = f.service.presentation()
        assertFalse(afterExpiry.passes.any { it.targetId == "lesson_arrays_4" })
        assertTrue(afterExpiry.passes.any { it.targetId == "arrays" })
        assertEquals(LessonIndicator.TOPIC_PASS, lessonIndicator(afterExpiry.decisions["lesson_arrays_4"], afterExpiry))
        assertEquals(before, f.raw)
        assertEquals(0, f.writes)
    }

    @Test fun overlappingPassIndicatorsExpireIndependently(): Unit = runBlocking {
        val f = Fixture()
        f.raw = """{"version":2,"lessonPasses":{"lesson_arrays_4":1120000},"topicPasses":{"arrays":1060000},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":1,"topicActivations":1}"""
        val view = f.service.presentation()
        val decision = view.decisions.getValue("lesson_arrays_4")
        assertTrue(view.passes.any { it.kind == PassKind.TOPIC && it.targetId == "arrays" })
        assertEquals(LessonIndicator.LESSON_PASS, lessonIndicator(decision, view, 1_000_000L))
        assertEquals(LessonIndicator.LESSON_PASS, lessonIndicator(decision, view, 1_060_000L))
        f.premium = true
        val premiumView = f.service.presentation()
        assertEquals(LessonIndicator.LESSON_PASS, lessonIndicator(premiumView.decisions["lesson_arrays_4"], premiumView))
        assertTrue(premiumView.passes.any { it.kind == PassKind.TOPIC && it.targetId == "arrays" })
        val expired = lessonRowPresentation(true, decision, view, 1_120_000L)
        assertTrue(expired.completed)
        assertEquals(LessonIndicator.LOCKED, expired.indicator)
    }

    @Test fun bypassPremiumLockedAndUnavailableAreDistinct(): Unit = runBlocking {
        val f = Fixture()
        val locked = f.service.presentation()
        val decision = locked.decisions.getValue("lesson_arrays_4")
        assertEquals(LessonIndicator.LOCKED, lessonIndicator(decision, locked))
        val completed = lessonRowPresentation(true, decision, locked, locked.evaluatedAtMillis)
        assertTrue(completed.completed)
        assertEquals(LessonIndicator.LOCKED, completed.indicator)
        val bypass = LessonAccessService(f.content, f.repository, false).presentation()
        assertFalse(bypass.premium)
        assertTrue(bypass.decisions.getValue("lesson_arrays_4").allowed)
        assertEquals(LessonIndicator.NORMAL, lessonIndicator(bypass.decisions["lesson_arrays_4"], bypass))
        assertTrue(shouldShowPremiumPromotion(bypass.premium))
        f.premium = true
        val premium = f.service.presentation()
        assertEquals(LessonAccess.PREMIUM, premium.decisions.getValue("lesson_arrays_4").access)
        assertEquals(LessonIndicator.NORMAL, lessonIndicator(premium.decisions["lesson_arrays_4"], premium))
        assertFalse(shouldShowPremiumPromotion(premium.premium))
        assertFalse(shouldShowPremiumPromotion(null))
        f.premium = false
        f.raw = "corrupt"
        val degraded = f.service.presentation()
        assertFalse(degraded.storageAvailable)
        assertTrue(degraded.passes.isEmpty())
        assertTrue(degraded.pending.isEmpty())
        assertEquals(LessonIndicator.UNAVAILABLE, lessonIndicator(degraded.decisions["lesson_arrays_4"], degraded))
        assertEquals(LessonIndicator.NORMAL, lessonIndicator(degraded.decisions["lesson_arrays_1"], degraded))
        assertEquals("corrupt", f.raw)
        f.premium = true
        val premiumDegraded = f.service.presentation()
        assertTrue(premiumDegraded.premium)
        assertFalse(premiumDegraded.storageAvailable)
        assertEquals(LessonIndicator.NORMAL, lessonIndicator(premiumDegraded.decisions["lesson_arrays_4"], premiumDegraded))
        assertTrue(premiumDegraded.passes.isEmpty())
    }

    @Test fun verificationFailurePreservesFreeLessonsAndIndependentPasses(): Unit = runBlocking {
        val f = Fixture()
        f.raw = """{"version":2,"lessonPasses":{"lesson_arrays_4":1060000},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":1,"topicActivations":0}"""
        f.premiumFailure = true
        val view = f.service.presentation()
        assertFalse(view.premiumVerificationAvailable)
        assertEquals(LessonAccess.FREE, view.decisions.getValue("lesson_arrays_1").access)
        assertNotNull(f.service.authorize("lesson_arrays_1"))
        assertEquals(LessonAccess.LESSON_PASS, view.decisions.getValue("lesson_arrays_4").access)
        assertNotNull(f.service.authorize("lesson_arrays_4"))
        assertEquals(LessonIndicator.UNAVAILABLE, lessonIndicator(view.decisions["lesson_trees_4"], view))
        assertFalse(shouldShowPremiumPromotion(view.takeIf { it.premiumVerificationAvailable }?.premium))
        val topics = f.content.getTopics()
        val lessons = topics.flatMap { f.content.getLessonsByTopic(it.id) }
        val availableQuestions = QuizAvailability(f.content, QuestionAccessResolver(f.content, f.repository), true)
            .generalQuestions(topics)
        assertTrue(availableQuestions.values.flatten().isNotEmpty())
        val accessible = view.decisions.values.filter { it.allowed }.map { it.lesson.id }.toSet()
        assertNull(selectContinueLearning(topics, lessons, accessible, view.decisions, restrictionConfirmed = false))
        f.premiumFailure = false
        assertTrue(f.service.presentation().premiumVerificationAvailable)
        assertFalse(f.service.presentation().premium)
    }

    @Test fun freeLegacyPassesAreFilteredWithoutChangingStorage(): Unit = runBlocking {
        val f = Fixture()
        f.raw = """{"version":2,"lessonPasses":{"lesson_arrays_1":1060000,"lesson_arrays_4":1060000},"topicPasses":{"introduction_ds":1060000},"lessonProgress":{"lesson_arrays_2":1},"topicProgress":{"introduction_ds":1},"rewardEvents":[],"lessonActivations":2,"topicActivations":1}"""
        val before = f.raw
        val view = f.service.presentation()
        assertEquals(listOf("lesson_arrays_4"), view.passes.map { it.targetId })
        assertTrue(view.pending.isEmpty())
        assertEquals(before, f.raw)
        assertEquals(0, f.writes)
        val bypass = LessonAccessService(f.content, f.repository, false).presentation()
        assertEquals(LessonIndicator.LESSON_PASS, lessonIndicator(bypass.decisions["lesson_arrays_4"], bypass))
    }

    @Test fun timeFormattingUsesActualExpiration() {
        val now = 1_000_000L
        assertEquals("Expired", formatRemainingTime(now, now))
        assertEquals("Expired", formatRemainingTime(now - 1, now))
        assertEquals("< 1m", formatRemainingTime(now + 59_999, now))
        assertEquals("45m", formatRemainingTime(now + 45 * 60_000L, now))
        assertEquals("21h 35m", formatRemainingTime(now + (21 * 60 + 35) * 60_000L, now))
    }

    @Test fun homeUsesCanonicalCompletionAndAccess(): Unit = runBlocking {
        val f = Fixture()
        val topics = f.content.getTopics()
        val lessons = topics.flatMap { f.content.getLessonsByTopic(it.id) }
        val snapshot = f.service.presentation()
        val free = snapshot.decisions.values.filter { it.allowed }.map { it.lesson.id }.toSet()
        assertEquals(1, canonicalCompletedCount(lessons, setOf(lessons.first().id, "obsolete")))
        assertEquals(0, curriculumProgressPercent(lessons, setOf("obsolete")))
        assertEquals(100, curriculumProgressPercent(lessons, lessons.map { it.id }.toSet() + "obsolete"))
        val first = selectContinueLearning(topics, lessons, emptySet(), snapshot.decisions)!!
        assertTrue(snapshot.decisions.getValue(first.lessonId).allowed)
        val restricted = selectContinueLearning(topics, lessons, free, snapshot.decisions)!!
        assertTrue(restricted.requiresUnlock)
        assertFalse(restricted.isAllComplete)
        val complete = selectContinueLearning(topics, lessons, lessons.map { it.id }.toSet(), snapshot.decisions)!!
        assertTrue(complete.isAllComplete)
    }
}
