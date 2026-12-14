package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DebugInterstitialIntegrationTest {
    @Test fun actualPracticeEventsRequireCompleteEvidenceBeforeEligibleTransition() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val policyClock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val advertising = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val questions = (1..8).map { "question-$it" }
        val verifier = object : AtomicPracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = candidate.completed &&
                candidate.questionIds == questions && candidate.answeredIds.toSet() == questions.toSet() && candidate.activeMillis >= 60_000L
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = true
            override fun authorizationCurrent(candidate: PracticeCompletion) = true
            override fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit): Boolean { action(); return true }
        }
        val accounting = DebugInterstitialAccounting(policyClock, advertising, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { it in questions }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L }, { "0123456789abcdef0123456789abcdef" })
        val content = object : ContentRepository {
            override suspend fun getTopics() = emptyList<Topic>()
            override suspend fun getLessonsByTopic(topicId: String) = emptyList<Lesson>()
            override suspend fun getLessonById(id: String): Lesson? = null
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = emptyList<Question>()
            override suspend fun getQuestionsByLessonId(lessonId: String) = emptyList<Question>()
        }
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val learn = LearnCompletionBridge(access, accounting.policy, scope)
        val practice = PracticeCompletionBridge(accounting.policy, accounting.practiceJournal)
        var practiceTime = 0L
        val valid: (String) -> Boolean = { it in questions }
        val dispatcher = PracticeAttemptDispatcher(scope, accounting.practiceJournal.eventDelegate(valid), practice,
            accounting.practiceJournal.newTracker(valid), PracticeEventClock { practiceTime }, Dispatchers.Unconfined)
        val terminalSignal = CompletableDeferred<() -> Unit>()
        val expectedReadyToken = Any()
        var shows = 0
        var expectNoShow = true
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = true
            override fun supportsPractice() = true
            override fun requiresAtomicPracticeAuthorization() = true
            override fun practiceReadyToken() = expectedReadyToken
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit) = LearnInvocation.NEVER_INVOKED
            override fun invokePracticeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
                current: () -> Boolean, terminal: () -> Unit): LearnInvocation {
                if (readyToken !== expectedReadyToken || !current()) return LearnInvocation.NEVER_INVOKED
                shows++
                if (expectNoShow) terminal() else terminalSignal.complete(terminal)
                return LearnInvocation.STARTED
            }
        }
        var decision = ""
        val process = LearnInterstitialProcess(scope, access, learn, accounting.policy, gateway, accounting.interstitialSequences,
            practiceDiagnostic = { decision = it })
        try {
            accounting.policy.foregroundChanged(true)
            policyClock.advance(900_000L)
            accounting.policy.lessonCompleted(CompletionResult.Completed("qualifying-lesson", 0))
            dispatcher.environmentChanged(true, false)
            val owner = Any()
            val invalid = requireNotNull(accounting.practiceJournal.next())
            dispatcher.started(invalid, questions); dispatcher.visible(invalid, owner)
            questions.dropLast(1).forEach { dispatcher.answered(invalid, it, owner) }
            practiceTime = 60_000L
            dispatcher.completed(invalid, owner)
            assertTrue(dispatcher.awaitPreviousEvents())
            assertFalse(practice.isLatestCounted(invalid))
            assertEquals(1, requireNotNull(accounting.policy.snapshot()).validActivities)
            assertEquals(LearnInterstitialResult.SKIPPED, withTimeout(5_000L) {
                process.continueFromPractice(invalid, LearnRouteLease(), practice).await()
            })
            assertEquals(0, shows)
            assertTrue(decision.startsWith("Practice completion not eligible; accounting result:"))
            assertTrue(accounting.practiceJournal.noUnresolvedRecords())

            val validAttempt = requireNotNull(accounting.practiceJournal.next())
            val nextOwner = Any()
            dispatcher.started(validAttempt, questions); dispatcher.visible(validAttempt, nextOwner)
            questions.forEach { dispatcher.answered(validAttempt, it, nextOwner) }
            practiceTime = 120_000L
            dispatcher.completed(validAttempt, nextOwner)
            assertTrue(dispatcher.awaitPreviousEvents())
            assertTrue(practice.isLatestCounted(validAttempt))
            expectNoShow = false
            val result = process.continueFromPractice(validAttempt, LearnRouteLease(), practice)
            val terminal = withTimeout(5_000L) { terminalSignal.await() }
            terminal(); terminal()
            assertEquals(LearnInterstitialResult.TERMINATED, withTimeout(5_000L) { result.await() })
            assertEquals(1, shows)
            assertEquals("Presentation terminated", decision)
            val snapshot = requireNotNull(accounting.policy.snapshot())
            assertEquals(1L, snapshot.session)
            assertEquals(1, snapshot.sessionCount)
            assertEquals(1, snapshot.dailyCount)
            assertNull(snapshot.unresolvedPresentation)
            assertNull(accounting.interstitialSequences.pending())
            assertTrue(foundation.fullscreen.isAvailable())
        } finally { access.close(); scope.cancel() }
    }

    @Test fun actualLessonBridgeSuppressesBeforeThresholdThenSettlesOneIsolatedPresentation(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val advertising = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }
        val accounting = DebugInterstitialAccounting(clock, advertising, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L }, { "0123456789abcdef0123456789abcdef" })
        val topic = Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 1)
        val lessons = listOf(Lesson("first", topic.id, "First", 1, 10, ""), Lesson("second", topic.id, "Second", 2, 10, ""))
        val content = object : ContentRepository {
            override suspend fun getTopics() = listOf(topic)
            override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
            override suspend fun getLessonById(id: String) = lessons.firstOrNull { it.id == id }
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = emptyList<Question>()
            override suspend fun getQuestionsByLessonId(lessonId: String) = emptyList<Question>()
        }
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val bridge = LearnCompletionBridge(access, accounting.policy, scope)
        val presented = CompletableDeferred<() -> Unit>()
        var showCount = 0
        var adReady = true
        var expectNoShow = true
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = adReady
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation {
                showCount++
                if (expectNoShow) terminal() else presented.complete(terminal)
                return LearnInvocation.STARTED
            }
        }
        val process = LearnInterstitialProcess(scope, access, bridge, accounting.policy, gateway, accounting.interstitialSequences)
        try {
            assertEquals(PolicyDecision.Eligible, accounting.policy.foregroundChanged(true))
            clock.advance(899_999L)
            val first = (LessonRouteAuthorizer(access).request("first") as LessonRouteResult.Opened).session
            bridge.submit(first, CompletionResult.Completed("first", 10))
            assertTrue(bridge.awaitPreviousEvents())
            assertEquals(LearnInterstitialResult.SKIPPED, withTimeout(5_000L) {
                process.continueFrom("first", null, LearnRouteLease()).await()
            })
            assertEquals(0, showCount)
            val beforeThreshold = requireNotNull(accounting.policy.snapshot())
            assertEquals(1L, beforeThreshold.session)
            assertEquals(899_999L, beforeThreshold.activeMillis)
            assertEquals(0, beforeThreshold.sessionCount)
            assertEquals(0, beforeThreshold.dailyCount)
            clock.advance(1L)
            val second = (LessonRouteAuthorizer(access).request("second") as LessonRouteResult.Opened).session
            bridge.submit(second, CompletionResult.Completed("second", 10))
            assertTrue(bridge.awaitPreviousEvents())
            adReady = false
            assertEquals(LearnInterstitialResult.SKIPPED, withTimeout(5_000L) {
                process.continueFrom("second", null, LearnRouteLease()).await()
            })
            var navigations = 0
            assertTrue(process.continueNavigationIfIdle { navigations++ })
            assertEquals(1, navigations)
            assertEquals(0, showCount)
            adReady = true
            expectNoShow = false
            val result = process.continueFrom("second", null, LearnRouteLease())
            val terminal = withTimeout(5_000L) { presented.await() }
            assertFalse(foundation.fullscreen.isAvailable())
            terminal(); terminal()
            assertEquals(LearnInterstitialResult.TERMINATED, withTimeout(5_000L) { result.await() })
            assertTrue(foundation.fullscreen.isAvailable())
            assertEquals(1, showCount)
            val snapshot = requireNotNull(accounting.policy.snapshot())
            assertEquals(1L, snapshot.session)
            assertEquals(1, snapshot.sessionCount)
            assertEquals(1, snapshot.dailyCount)
            assertNull(snapshot.unresolvedPresentation)
            assertNull(accounting.practiceRecord.read())
            assertNull(accounting.interstitialSequences.pending())
        } finally { access.close(); scope.cancel() }
    }
}
