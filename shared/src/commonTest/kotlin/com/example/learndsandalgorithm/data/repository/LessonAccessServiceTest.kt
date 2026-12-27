package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.home.selectContinueLearning
import com.example.learndsandalgorithm.presentation.learn.LessonUiState
import com.example.learndsandalgorithm.presentation.learn.LessonViewModel
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.presentation.navigation.LessonNavigationContext
import com.example.learndsandalgorithm.presentation.navigation.LessonRequestDisposition
import com.example.learndsandalgorithm.presentation.navigation.lessonRequestDisposition
import com.example.learndsandalgorithm.presentation.navigation.closePassesForLesson
import com.example.learndsandalgorithm.presentation.navigation.accessNoticeFor
import com.example.learndsandalgorithm.presentation.navigation.noticeInContext
import com.example.learndsandalgorithm.presentation.navigation.LessonTransitionCoordinator
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class LessonAccessServiceTest {
    private class Fixture(val content: ContentRepository = productionTestContentRepository(), enabled: Boolean = true) {
        var time = 1_000_000L
        var premium = false
        var premiumUnavailable = false
        var premiumRead: suspend () -> Unit = {}
        var reads = 0
        val storage = object : MonetizationStorage {
            var record: String? = null
            override fun read(): String? { reads++; return record }
            override fun write(record: String) { this.record = record }
        }
        val monetization = MonetizationRepository(content, storage, MonetizationClock { time }, PremiumEntitlementProvider {
            premiumRead()
            if (premiumUnavailable) error("verification unavailable")
            premium
        })
        val access = LessonAccessService(content, monetization, enabled)
        val routes = LessonRouteAuthorizer(access)
        suspend fun pass(kind: PassKind, id: String) {
            val target = PassTarget(kind, id)
            assertEquals(PendingSelectionResult.SELECTED, monetization.selectPendingTarget(target))
            repeat(kind.rewardsRequired) { i ->
                val token = "${kind.name}-$id-$i"
                assertEquals(RewardSessionResult.STARTED, monetization.beginRewardSession(target, token))
                assertEquals(if (i == kind.rewardsRequired - 1) RewardResult.ACTIVATED else RewardResult.PROGRESS,
                    monetization.recordEarnedReward(target, "event-$token", token))
            }
        }
    }

    @Test fun transitionWaitsForPreparedAuthorizedDestinationAndRetainsOnlyPresentation(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val coordinator = LessonTransitionCoordinator<String>()
        val preparing = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var snapshot: String? = null
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_2", prepare = {
                preparing.complete(Unit)
                release.await()
                assertTrue(f.access.isActive(source, "lesson_arrays_1"))
                snapshot = "celebration and source pixels"
            })
        }
        preparing.await()
        assertNull(coordinator.current)
        assertTrue(f.access.isActive(source, "lesson_arrays_1"))
        release.complete(Unit)
        val opened = assertIs<LessonRouteResult.Opened>(waiting.await())
        val transition = assertNotNull(coordinator.startAfterOpen(opened, snapshot))
        assertEquals("lesson_arrays_2", transition.destinationId)
        assertEquals("celebration and source pixels", transition.outgoing)
        assertNull(coordinator.startAfterOpen(opened, snapshot))
        assertEquals(transition, coordinator.current)
        assertFalse(f.access.isActive(source, "lesson_arrays_1"))
        assertTrue(f.access.isActive(opened.session, "lesson_arrays_2"))
        coordinator.finish(transition.id)
        assertNull(coordinator.current)
    }

    @Test fun transitionRejectsFailuresAndCleansUpInterruptedPresentations(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val coordinator = LessonTransitionCoordinator<String>()
        val denied = f.routes.request("lesson_arrays_4")
        assertNull(coordinator.startAfterOpen(denied, "source"))
        val failed = f.routes.request("lesson_arrays_2", prepare = { error("snapshot failed") })
        assertEquals(LessonRouteResult.Unavailable, failed)
        assertNull(coordinator.startAfterOpen(failed, "source"))
        assertNull(coordinator.startAfterOpen(LessonRouteResult.Stale, "source"))
        assertTrue(f.access.isActive(source, "lesson_arrays_1"))
        val first = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_2"))
        assertNull(coordinator.startAfterOpen(first, null))
        val firstTransition = assertNotNull(coordinator.startAfterOpen(first, "first frame"))
        val second = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_3"))
        val secondTransition = assertNotNull(coordinator.startAfterOpen(second, "interrupted viewport"))
        coordinator.finish(firstTransition.id)
        assertEquals(secondTransition, coordinator.current)
        coordinator.clear()
        assertNull(coordinator.current)
        coordinator.finish(secondTransition.id)
        assertNull(coordinator.current)
    }

    @Test fun celebrationContinuationKeepsEventUntilCommitAndDoesNotRepeatXp(): Unit = runBlocking {
        val original = productionTestContentRepository()
        val content = object : ContentRepository by original {
            override suspend fun getLessonContent(lesson: Lesson) = "content"
            override suspend fun getQuestionsByLessonId(lessonId: String) = emptyList<Question>()
        }
        val f = Fixture(content)
        val progress = SettingsProgressRepository(MapSettings())
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val sourceModel = LessonViewModel(content, progress, Dispatchers.Unconfined, f.access)
        sourceModel.loadLesson("lesson_arrays_1", source)
        sourceModel.markLessonCompleted()
        val celebration = assertNotNull(assertIs<LessonUiState.Success>(sourceModel.uiState.value).completionEvent)
        val xp = progress.getTotalXp()
        assertTrue(xp > 0)
        assertIs<LessonRouteResult.Denied>(f.routes.request("lesson_arrays_4"))
        assertEquals(celebration, assertIs<LessonUiState.Success>(sourceModel.uiState.value).completionEvent)

        val destination = LessonViewModel(content, progress, Dispatchers.Unconfined, f.access)
        var prepared: LessonViewModel.PreparedLesson? = null
        val opened = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_2", prepare = {
            prepared = destination.prepareCandidate(it)
            assertEquals(celebration, assertIs<LessonUiState.Success>(sourceModel.uiState.value).completionEvent)
        }))
        destination.installPrepared(requireNotNull(prepared))
        val coordinator = LessonTransitionCoordinator<String>()
        assertNotNull(coordinator.startAfterOpen(opened, "celebration pixels"))
        assertNull(coordinator.startAfterOpen(opened, "celebration pixels"))
        assertNull(assertIs<LessonUiState.Success>(destination.uiState.value).completionEvent)
        sourceModel.markLessonCompleted()
        assertEquals(xp, progress.getTotalXp())
    }

    @Test fun myPassesAuthorizationPreservesOriginUntilCurrentSuccess(): Unit = runBlocking {
        val source = productionTestContentRepository()
        var unavailable = false
        val content = object : ContentRepository by source {
            override suspend fun getLessonById(id: String): Lesson? {
                if (unavailable) error("unavailable")
                return source.getLessonById(id)
            }
        }
        val fixture = Fixture(content)
        val home = LessonNavigationContext("HOME", null, null, false, false, false)
        val passes = home.copy(myPassesOpen = true)
        val denied = fixture.routes.request("lesson_arrays_4")
        assertIs<LessonRouteResult.Denied>(denied)
        assertEquals(LessonRequestDisposition.NOTICE, lessonRequestDisposition(denied, passes, passes))
        assertFalse(closePassesForLesson(denied, passes, passes))
        val notice = accessNoticeFor(denied, passes)
        assertNotNull(noticeInContext(notice, passes))
        assertNull(noticeInContext(notice, home))
        unavailable = true
        val failed = fixture.routes.request("lesson_arrays_4")
        assertEquals(LessonRouteResult.Unavailable, failed)
        assertEquals(LessonRequestDisposition.NOTICE, lessonRequestDisposition(failed, passes, passes))
        assertFalse(closePassesForLesson(failed, passes, passes))
        unavailable = false
        val invalid = fixture.routes.request("missing")
        assertEquals(LessonRequestDisposition.NOTICE, lessonRequestDisposition(invalid, passes, passes))
        assertFalse(closePassesForLesson(invalid, passes, passes))
        val opened = fixture.routes.request("lesson_arrays_1")
        assertIs<LessonRouteResult.Opened>(opened)
        assertTrue(closePassesForLesson(opened, passes, passes))
        assertFalse(closePassesForLesson(opened, passes, home))
        assertEquals(LessonRequestDisposition.IGNORE, lessonRequestDisposition(opened, passes, home))
        assertEquals(LessonRequestDisposition.IGNORE, lessonRequestDisposition(LessonRouteResult.Stale, passes, passes))
        fixture.routes.close()
    }

    @Test fun leavingMyPassesInvalidatesPendingAuthorization(): Unit = runBlocking {
        val source = productionTestContentRepository()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val content = object : ContentRepository by source {
            override suspend fun getLessonById(id: String): Lesson? {
                entered.complete(Unit)
                release.await()
                return source.getLessonById(id)
            }
        }
        val fixture = Fixture(content)
        val home = LessonNavigationContext("HOME", null, null, false, false, false)
        val origin = home.copy(myPassesOpen = true)
        var current = origin
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            fixture.routes.request("lesson_arrays_1") { current == origin }
        }
        entered.await()
        current = home
        release.complete(Unit)
        val result = pending.await()
        assertEquals(LessonRouteResult.Stale, result)
        assertFalse(closePassesForLesson(result, origin, current))
        assertNull(fixture.access.activeSessionFor("lesson_arrays_1"))
        fixture.routes.close()
    }

    @Test fun preparedViewModelInstallsOnlyAfterAuthorizationCommit(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val progress = SettingsProgressRepository(MapSettings())
        val savedQuestion = f.content.getQuestionsByLessonId("lesson_arrays_2").first()
        progress.saveQuestionAnswer("lesson_arrays_2", savedQuestion.id, 1)
        val sourceModel = LessonViewModel(f.content, progress, Dispatchers.Unconfined, f.access)
        sourceModel.installPrepared(sourceModel.prepareCandidate(source))
        val destination = LessonViewModel(f.content, progress, Dispatchers.Unconfined, f.access)
        var prepared: LessonViewModel.PreparedLesson? = null
        val result = f.routes.request("lesson_arrays_2", prepare = { candidate ->
            prepared = destination.prepareCandidate(candidate)
            assertTrue(f.access.isActive(source, source.lesson.id))
            assertFailsWith<IllegalStateException> { destination.installPrepared(prepared!!) }
        })
        val next = assertIs<LessonRouteResult.Opened>(result).session
        destination.installPrepared(prepared!!)
        val state = assertIs<LessonUiState.Success>(destination.uiState.value)
        assertEquals(next.lesson.id, state.lesson.id)
        assertEquals(1, state.questionAnswers[savedQuestion.id])
        assertNull(state.completionEvent)
        sourceModel.markLessonCompleted()
        assertTrue(progress.getCompletedLessonIds().isEmpty())
        assertFalse(f.access.isActive(source, source.lesson.id))
        assertTrue(f.access.isActive(next, next.lesson.id))
    }

    @Test fun preparationPreservesSourceUntilDestinationCommit(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_2", prepare = { started.complete(Unit); release.await() })
        }
        started.await()
        assertTrue(f.access.isActive(source, source.lesson.id))
        release.complete(Unit)
        val next = assertIs<LessonRouteResult.Opened>(pending.await()).session
        assertTrue(f.access.isActive(next, next.lesson.id))
        assertFalse(f.access.isActive(source, source.lesson.id))
    }

    @Test fun newerAuthorizationInvalidatesOlderPreparedCandidate(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slow = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_2", prepare = { started.complete(Unit); release.await() })
        }
        started.await()
        assertTrue(f.access.isActive(source, source.lesson.id))
        val newer = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_3")).session
        release.complete(Unit)
        assertEquals(LessonRouteResult.Stale, slow.await())
        assertTrue(f.access.isActive(newer, newer.lesson.id))
    }

    @Test fun failedAndCancelledPreparationNeverRevokeSource(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        assertEquals(LessonRouteResult.Unavailable, f.routes.request("lesson_arrays_2", prepare = { error("failed") }))
        assertTrue(f.access.isActive(source, source.lesson.id))
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_2", prepare = { started.complete(Unit); release.await() })
        }
        started.await()
        f.routes.cancelPending()
        release.complete(Unit)
        assertEquals(LessonRouteResult.Stale, pending.await())
        assertTrue(f.access.isActive(source, source.lesson.id))
        assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_2"))
    }

    @Test fun passExpiringDuringPreparationCannotReplaceActiveSession(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        f.pass(PassKind.LESSON, "lesson_arrays_4")
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_4", prepare = {
                assertEquals(LessonAccess.LESSON_PASS, it.access)
                started.complete(Unit)
                release.await()
            })
        }
        started.await()
        f.time += PassKind.LESSON.durationMillis
        release.complete(Unit)
        assertEquals(LessonRouteResult.Denied("lesson_arrays_4"), pending.await())
        assertTrue(f.access.isActive(source, source.lesson.id))
        assertNull(f.access.activeSessionFor("lesson_arrays_4"))
    }

    @Test fun premiumLossDuringPreparationCannotCommitAndUnknownIsUnavailable(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        f.premium = true
        assertEquals(LessonRouteResult.Denied("lesson_arrays_4"), f.routes.request("lesson_arrays_4", prepare = {
            assertEquals(LessonAccess.PREMIUM, it.access)
            f.premium = false
        }))
        assertTrue(f.access.isActive(source, source.lesson.id))
        f.premium = true
        assertEquals(LessonRouteResult.Unavailable, f.routes.request("lesson_arrays_4", prepare = {
            f.premiumUnavailable = true
        }))
        assertTrue(f.access.isActive(source, source.lesson.id))
        assertNull(f.access.activeSessionFor("lesson_arrays_4"))
    }

    @Test fun freshIndependentPassPreservesPreparedIdentityWhenPremiumBecomesUnknown(): Unit = runBlocking {
        val f = Fixture()
        f.pass(PassKind.LESSON, "lesson_arrays_4")
        f.premium = true
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        val model = LessonViewModel(f.content, SettingsProgressRepository(MapSettings()), Dispatchers.Unconfined, f.access)
        var prepared: LessonViewModel.PreparedLesson? = null
        val opened = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_4", prepare = {
            assertEquals(LessonAccess.PREMIUM, it.access)
            prepared = model.prepareCandidate(it)
            assertTrue(f.access.isActive(source, source.lesson.id))
            f.premiumUnavailable = true
        }))
        assertSame(prepared!!.session, opened.session)
        assertEquals(LessonAccess.LESSON_PASS, opened.session.access)
        model.installPrepared(prepared!!)
        assertEquals("lesson_arrays_4", assertIs<LessonUiState.Success>(model.uiState.value).lesson.id)
        assertFalse(f.access.isActive(source, source.lesson.id))
    }

    @Test fun freshPremiumCanReplaceAnExpiredPassBeforeCommit(): Unit = runBlocking {
        val f = Fixture()
        f.pass(PassKind.LESSON, "lesson_arrays_4")
        var candidate: LessonSession? = null
        val opened = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_4", prepare = {
            candidate = it
            assertEquals(LessonAccess.LESSON_PASS, it.access)
            f.time += PassKind.LESSON.durationMillis
            f.premium = true
        }))
        assertSame(candidate, opened.session)
        assertEquals(LessonAccess.PREMIUM, opened.session.access)
        assertTrue(f.access.isActive(opened.session, opened.session.lesson.id))
    }

    @Test fun newerRequestDuringFinalRecheckPreventsStaleActivation(): Unit = runBlocking {
        val f = Fixture()
        val source = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        f.premium = true
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_4", prepare = {
                f.premiumRead = {
                    entered.complete(Unit)
                    release.await()
                }
            })
        }
        entered.await()
        assertTrue(f.access.isActive(source, source.lesson.id))
        f.premiumRead = {}
        val newer = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_2")).session
        release.complete(Unit)
        assertEquals(LessonRouteResult.Stale, waiting.await())
        assertTrue(f.access.isActive(newer, newer.lesson.id))
    }

    @Test fun catalogClassificationAndSharedEnforcement(): Unit = runBlocking {
        val f = Fixture()
        val before = f.reads
        val production = AppContainer(f.storage)
        assertFalse(production.quizAvailability.enforcementEnabled)
        assertFalse(production.lessonAccessService.enforcementEnabled)
        val enforced = AppContainer(f.storage, enforceQuestionAccess = true)
        assertTrue(enforced.quizAvailability.enforcementEnabled)
        assertTrue(enforced.lessonAccessService.enforcementEnabled)
        val decisions = f.access.decisions()
        assertEquals(1, f.reads - before)
        assertEquals(94, decisions.size)
        assertEquals(37, decisions.values.count { it.access == LessonAccess.FREE && it.allowed })
        assertEquals(57, decisions.values.count { it.access == LessonAccess.LOCKED && !it.allowed })
        assertEquals(LessonAccess.FREE, decisions.getValue("lesson_introduction_algo_3").access)
        listOf("lesson_trees_5", "lesson_graphs_9", "searching_5").forEach { id ->
            assertEquals(LessonAccess.LOCKED, decisions.getValue(id).access)
            assertFalse(decisions.getValue(id).allowed)
        }
        assertNull(f.access.authorize("unknown"))
        val unrestricted = LessonAccessService(f.content, f.monetization, false)
        assertEquals(94, unrestricted.decisions().values.count { it.allowed })
        decisions.keys.forEach { assertNotNull(unrestricted.authorize(it)) }
        assertNull(unrestricted.authorize("unknown"))
        val malformedContent = object : ContentRepository by f.content {
            override suspend fun getLessonById(id: String): Lesson? =
                f.content.getLessonById(id)?.copy(topicId = "missing-topic")
        }
        val malformed = Fixture(malformedContent, enabled = false)
        assertNull(malformed.access.authorize("lesson_arrays_1"))
        val topics = f.content.getTopics()
        val resolver = QuestionAccessResolver(f.content, f.monetization)
        val enforcedQuiz = QuizAvailability(f.content, resolver, true)
        val unrestrictedQuiz = QuizAvailability(f.content, resolver, false)
        assertEquals(152, enforcedQuiz.generalQuestions(topics).values.sumOf { it.size })
        assertEquals(224, unrestrictedQuiz.generalQuestions(topics).values.sumOf { it.size })
        f.premiumUnavailable = true
        assertEquals(37, f.access.decisions().values.count { it.allowed })
        assertEquals(152, enforcedQuiz.generalQuestions(topics).values.sumOf { it.size })
        f.premiumUnavailable = false
        f.premium = true
        assertEquals(94, f.access.decisions().values.count { it.allowed })
        assertEquals(57, f.access.decisions().values.count { it.access == LessonAccess.PREMIUM })
        assertEquals(224, enforcedQuiz.generalQuestions(topics).values.sumOf { it.size })
    }

    @Test fun commercialRefreshCanReuseLoadedCatalog(): Unit = runBlocking {
        val source = productionTestContentRepository()
        var catalogReads = 0
        val tracked = object : ContentRepository by source {
            override suspend fun getTopics(): List<Topic> { catalogReads++; return source.getTopics() }
            override suspend fun getLessonsByTopic(topicId: String): List<Lesson> {
                catalogReads++
                return source.getLessonsByTopic(topicId)
            }
        }
        val f = Fixture(tracked)
        val topics = tracked.getTopics()
        val lessons = topics.flatMap { tracked.getLessonsByTopic(it.id) }
        catalogReads = 0
        assertFalse(f.access.presentation(topics, lessons).premium)
        f.premium = true
        assertTrue(f.access.presentation(topics, lessons).premium)
        assertEquals(0, catalogReads)
    }

    @Test fun passesOverlapExpireIndependentlyAndSessionsRemainBound(): Unit = runBlocking {
        val f = Fixture()
        assertIs<LessonRouteResult.Denied>(f.routes.request("lesson_arrays_4"))
        f.pass(PassKind.LESSON, "lesson_arrays_4")
        val opened = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_4"))
        assertEquals(LessonAccess.LESSON_PASS, opened.session.access)
        assertTrue(f.access.isActive(opened.session, "lesson_arrays_4"))
        assertFalse(f.access.isActive(opened.session, "lesson_trees_4"))
        f.time += PassKind.LESSON.durationMillis
        assertTrue(f.access.isActive(opened.session, "lesson_arrays_4"))
        assertIs<LessonRouteResult.Denied>(f.routes.request("lesson_arrays_4"))
        f.time += 1_000
        f.routes.close()
        assertIs<LessonRouteResult.Denied>(f.routes.request("lesson_arrays_4"))
        assertFalse(f.access.isActive(opened.session, "lesson_arrays_4"))
        assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1"))
    }

    @Test fun contentReadsAndProgressRequireCurrentSessionAndNextDoesNotSkip(): Unit = runBlocking {
        val real = productionTestContentRepository()
        var markdownReads = 0
        var questionReads = 0
        val tracked = object : ContentRepository by real {
            override suspend fun getLessonContent(lesson: Lesson): String { markdownReads++; return "content" }
            override suspend fun getQuestionsByLessonId(lessonId: String): List<Question> { questionReads++; return emptyList() }
        }
        val f = Fixture(tracked)
        val progress = SettingsProgressRepository(MapSettings())
        val model = LessonViewModel(tracked, progress, Dispatchers.Unconfined, f.access)
        model.loadLesson("lesson_arrays_1")
        assertIs<LessonUiState.Error>(model.uiState.value)
        assertEquals(0, markdownReads)
        assertEquals(0, questionReads)
        val session = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        model.loadLesson("lesson_arrays_4", session)
        assertIs<LessonUiState.Error>(model.uiState.value)
        assertEquals(0, markdownReads)
        assertEquals(0, questionReads)
        model.loadLesson("lesson_arrays_1", session)
        val first = assertIs<LessonUiState.Success>(model.uiState.value)
        assertEquals(1, markdownReads)
        assertEquals(1, questionReads)
        val next = first.nextLessonId!!
        val ordered = tracked.getLessonsByTopic(first.lesson.topicId)
        assertEquals(ordered.filter { it.order > first.lesson.order }.minByOrNull { it.order }?.id, next)
        model.loadLesson("lesson_arrays_1") // same ID without a session must not reuse Success
        assertIs<LessonUiState.Error>(model.uiState.value)
        assertEquals(1, markdownReads)
        assertEquals(1, questionReads)
        model.loadLesson("lesson_arrays_1", session)
        f.routes.close()
        model.markLessonCompleted()
        assertTrue(progress.getCompletedLessonIds().isEmpty())
        model.loadLesson("lesson_arrays_1", session)
        assertIs<LessonUiState.Error>(model.uiState.value)
        val current = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_3")).session
        model.loadLesson("lesson_arrays_3", current)
        val lockedNext = assertIs<LessonUiState.Success>(model.uiState.value).nextLessonId
        assertEquals("lesson_arrays_4", lockedNext)
        assertIs<LessonRouteResult.Denied>(f.routes.request(lockedNext!!))
        assertTrue(f.access.isActive(current, "lesson_arrays_3"))
        assertEquals("lesson_arrays_3", assertIs<LessonUiState.Success>(model.uiState.value).lesson.id)
    }

    @Test fun expiredPassDoesNotInterruptAnAuthorizedLessonOrCompletion(): Unit = runBlocking {
        val original = productionTestContentRepository()
        val content = object : ContentRepository by original {
            override suspend fun getLessonContent(lesson: Lesson) = "content"
            override suspend fun getQuestionsByLessonId(lessonId: String) = listOf(
                Question("quiz", "arrays", "Question", listOf("a", "b"), 0, "Explanation",
                    QuestionDifficulty.EASY, "lesson_arrays_4")
            )
        }
        val f = Fixture(content)
        f.pass(PassKind.LESSON, "lesson_arrays_4")
        val session = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_4")).session
        val progress = SettingsProgressRepository(MapSettings())
        val model = LessonViewModel(content, progress, Dispatchers.Unconfined, f.access)
        model.loadLesson("lesson_arrays_4", session)
        f.time += PassKind.LESSON.durationMillis
        assertTrue(f.access.isActive(session, "lesson_arrays_4"))
        assertSame(session, f.access.activeSessionFor("lesson_arrays_4"))
        val recreated = LessonViewModel(content, progress, Dispatchers.Unconfined, f.access)
        recreated.loadLesson("lesson_arrays_4", f.access.activeSessionFor("lesson_arrays_4"))
        assertIs<LessonUiState.Success>(recreated.uiState.value)
        model.loadLesson("lesson_arrays_4", session)
        val question = assertIs<LessonUiState.Success>(model.uiState.value).questions.single()
        model.selectQuestionAnswer(question.id, question.correctOptionIndex)
        model.markLessonCompleted()
        assertTrue("lesson_arrays_4" in progress.getCompletedLessonIds())
        assertTrue(assertIs<LessonUiState.Success>(model.uiState.value).isCompleted)
        f.routes.close()
        assertIs<LessonRouteResult.Denied>(f.routes.request("lesson_arrays_4"))
        assertTrue("lesson_arrays_4" in progress.getCompletedLessonIds())
    }

    @Test fun technicalFailureAndInvalidContentAreNotCommercialDenials(): Unit = runBlocking {
        val content = productionTestContentRepository()
        var broken = false
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val repo = MonetizationRepository(content, storage, MonetizationClock { 1_000_000L },
            PremiumEntitlementProvider { if (broken) error("offline") else false })
        val service = LessonAccessService(content, repo, true)
        val routes = LessonRouteAuthorizer(service)
        val active = assertIs<LessonRouteResult.Opened>(routes.request("lesson_arrays_1")).session
        assertIs<LessonRouteResult.Denied>(routes.request("lesson_arrays_4"))
        broken = true
        assertEquals(LessonRouteResult.Unavailable, routes.request("lesson_arrays_4"))
        assertEquals(LessonRouteResult.Invalid, routes.request("missing"))
        assertTrue(service.isActive(active, "lesson_arrays_1"))
        assertIs<LessonRouteResult.Opened>(routes.request("lesson_arrays_2"))
    }

    @Test fun staleAndCancelledRequestsNeverReplaceCurrentSession(): Unit = runBlocking {
        val original = productionTestContentRepository()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val delayed = object : ContentRepository by original {
            override suspend fun getLessonById(id: String): Lesson? {
                if (id == "lesson_arrays_1") { started.complete(Unit); release.await() }
                return original.getLessonById(id)
            }
        }
        val f = Fixture(delayed)
        val slow = async(start = CoroutineStart.UNDISPATCHED) { f.routes.request("lesson_arrays_1") }
        started.await()
        val newer = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_2"))
        release.complete(Unit)
        assertEquals(LessonRouteResult.Stale, slow.await())
        assertTrue(f.access.isActive(newer.session, "lesson_arrays_2"))
        f.routes.cancelPending()
        assertEquals(LessonRouteResult.Invalid, f.routes.request("unknown"))
        assertTrue(f.access.isActive(newer.session, "lesson_arrays_2"))
        f.routes.close()
        // A restored ID is reauthorized and cannot use the closed session.
        assertNull(f.access.activeSessionFor("lesson_arrays_2"))
        assertFalse(f.access.isActive(newer.session, "lesson_arrays_2"))
        assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_2"))

        val cancelStarted = CompletableDeferred<Unit>()
        val cancelRelease = CompletableDeferred<Unit>()
        val cancelContent = object : ContentRepository by original {
            override suspend fun getLessonById(id: String): Lesson? {
                cancelStarted.complete(Unit)
                cancelRelease.await()
                return original.getLessonById(id)
            }
        }
        val cancelled = Fixture(cancelContent)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { cancelled.routes.request("lesson_arrays_1") }
        cancelStarted.await()
        cancelled.routes.cancelPending()
        cancelRelease.complete(Unit)
        assertEquals(LessonRouteResult.Stale, waiting.await())
        assertNull(cancelled.access.activeSessionFor("lesson_arrays_1"))
    }

    @Test fun changedNavigationContextPreventsSessionActivation(): Unit = runBlocking {
        val original = productionTestContentRepository()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val content = object : ContentRepository by original {
            override suspend fun getLessonById(id: String): Lesson? {
                if (id == "lesson_arrays_2") { started.complete(Unit); release.await() }
                return original.getLessonById(id)
            }
        }
        val f = Fixture(content)
        val active = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        var sameContext = true
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            f.routes.request("lesson_arrays_2") { sameContext }
        }
        started.await()
        sameContext = false
        release.complete(Unit)
        assertEquals(LessonRouteResult.Stale, waiting.await())
        assertTrue(f.access.isActive(active, "lesson_arrays_1"))
    }

    @Test fun obsoleteTechnicalFailureCannotReplaceCurrentSession(): Unit = runBlocking {
        val original = productionTestContentRepository()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val content = object : ContentRepository by original {
            override suspend fun getLessonById(id: String): Lesson? {
                if (id == "lesson_arrays_4") { started.complete(Unit); release.await(); error("read failure") }
                return original.getLessonById(id)
            }
        }
        val f = Fixture(content)
        val slow = async(start = CoroutineStart.UNDISPATCHED) { f.routes.request("lesson_arrays_4") }
        started.await()
        val active = assertIs<LessonRouteResult.Opened>(f.routes.request("lesson_arrays_1")).session
        release.complete(Unit)
        assertEquals(LessonRouteResult.Stale, slow.await())
        assertTrue(f.access.isActive(active, "lesson_arrays_1"))
    }

    @Test fun continueLearningKeepsFullCurriculumAndHistoricalCompletion(): Unit = runBlocking {
        val f = Fixture()
        val topics = f.content.getTopics()
        val lessons = topics.flatMap { f.content.getLessonsByTopic(it.id) }
        val decisions = f.access.decisions()
        val free = decisions.values.filter { it.allowed }.map { it.lesson.id }.toSet()
        val first = selectContinueLearning(topics, lessons, emptySet(), decisions)!!
        assertTrue(decisions.getValue(first.lessonId).allowed)
        val firstLocked = lessons.indexOfFirst { decisions[it.id]?.allowed == false }
        val prefixCompleted = lessons.take(firstLocked).map { it.id }.toSet()
        val accessibleAfterLocked = lessons.drop(firstLocked).first { decisions[it.id]?.allowed == true }
        assertEquals(accessibleAfterLocked.id,
            selectContinueLearning(topics, lessons, prefixCompleted, decisions)?.lessonId)
        val lockedRemaining = selectContinueLearning(topics, lessons, free, decisions)!!
        assertTrue(lockedRemaining.requiresUnlock)
        assertFalse(lockedRemaining.isAllComplete)
        assertFalse(decisions.getValue(lockedRemaining.lessonId).allowed)
        val allComplete = selectContinueLearning(topics, lessons, lessons.map { it.id }.toSet(), decisions)!!
        assertTrue(allComplete.isAllComplete)
        assertFalse(allComplete.requiresUnlock)
        val historical = free + "lesson_arrays_4"
        val next = selectContinueLearning(topics, lessons, historical, decisions)!!
        assertTrue(next.requiresUnlock)
        assertNotEquals("lesson_arrays_4", next.lessonId)
        assertEquals(94, lessons.size)
    }
}
