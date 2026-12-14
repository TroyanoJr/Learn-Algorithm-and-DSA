package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.data.repository.CompletionResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class DebugLearnRewardedAcquisitionTest {
    private val topic = Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 1)
    private val lessons = (1..5).map { Lesson("lesson_arrays_$it", "arrays", "Lesson $it", it, 20, "") }
    private val content = object : ContentRepository {
        override suspend fun getTopics() = listOf(topic)
        override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
        override suspend fun getLessonById(id: String) = lessons.firstOrNull { it.id == id }
        override suspend fun getLessonContent(lesson: Lesson) = ""
        override suspend fun getQuestionsByTopic(topicId: String) = emptyList<Question>()
        override suspend fun getQuestionsByLessonId(lessonId: String) = emptyList<Question>()
    }
    private class Gateway : RewardedPresentationGateway<Any, Any> {
        override val commercial = false
        override val provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
        var ready = true
        var failLoad = false
        var loads = 0
        var throwOnShow = false
        val callbacks = mutableListOf<Pair<() -> Unit, (PresentationTerminal) -> Unit>>()
        override fun initialized() = ready
        override suspend fun load(): Any? { loads++; return if (failLoad) null else Any() }
        override fun usable(ad: Any) = true
        override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) {
            callbacks += earned to terminal
            if (throwOnShow) error("ambiguous invocation")
        }
    }
    private inner class Fixture(scope: CoroutineScope, tracking: RewardedTrackingBoundary? = null,
        val gate: FullscreenGate = FullscreenGate()) {
        val env = MonetizationDebugEnvironment(content)
        val gateway = Gateway()
        val host = Any()
        var hostAvailable = true
        var permitted = true
        var revokeAtInvocation = false
        var sequence = 0
        val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { if (hostAvailable) host else null }, { permitted },
            { _, current, action ->
                if (revokeAtInvocation) permitted = false
                if (permitted && current()) { action(); true } else false
            }, scope, { "identity-${++sequence}" }, tracking)
        suspend fun prepare() {
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
        }
        suspend fun start() {
            assertTrue(adapter.request(env.lesson.id))
            await { it.presentationActive }
        }
        suspend fun await(predicate: (RewardedState) -> Boolean): RewardedState =
            withTimeout(5_000) { adapter.state.first(predicate) }
        fun earned(index: Int = gateway.callbacks.lastIndex) = gateway.callbacks[index].first()
        fun terminal(result: PresentationTerminal = PresentationTerminal.DISMISSED, index: Int = gateway.callbacks.lastIndex) =
            gateway.callbacks[index].second(result)
    }
    private fun exercise(block: suspend Fixture.() -> Unit) = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try { Fixture(scope).block() } finally { scope.cancel() }
    }

    @Test fun preloadDoesNotReserveAndIsReusedByExplicitRequest(): Unit = exercise {
        prepare()
        assertTrue(adapter.setEnabled(true))
        adapter.prepare(env.lesson.id)
        withTimeout(5_000) { while (gateway.loads == 0) yield() }
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        assertEquals(0, env.repository.progress(env.lesson).earned)
        assertTrue(gateway.callbacks.isEmpty())
        start()
        assertEquals(1, gateway.loads)
        earned()
        await { it.settlementConfirmed }
        terminal()
        await { it.phase == RewardedPhase.COMPLETED && !it.sessionUnresolved }
        withTimeout(5_000) { while (gateway.loads < 2) yield() }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
    }

    @Test fun dismissalTrackingUsesOriginalIdentityBeforeFullscreenRelease() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        lateinit var f: Fixture
        var started: RewardedIds? = null
        var terminal: RewardedIds? = null
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds): Boolean {
                assertFalse(f.gate.isAvailable())
                started = ids
                return true
            }
            override suspend fun neverInvoked(ids: RewardedIds) { fail("Presentation was invoked") }
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) {
                assertFalse(f.gate.isAvailable())
                assertEquals(PresentationTerminal.DISMISSED, result)
                terminal = ids
            }
        }
        try {
            f = Fixture(scope, tracking); f.prepare(); f.adapter.setEnabled(true); f.start()
            f.terminal(); f.await { it.phase == RewardedPhase.COMPLETED }
            assertNotNull(started)
            assertEquals(started, terminal)
            assertTrue(f.gate.isAvailable())
            assertFalse(f.adapter.blocksChanges)
        } finally { scope.cancel() }
    }

    @Test fun refusedFinalInvocationResolvesOnlyTheOriginalTrackingAfterRelease() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        lateinit var f: Fixture
        var started: RewardedIds? = null
        var resolved: RewardedIds? = null
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds): Boolean { started = ids; return true }
            override suspend fun neverInvoked(ids: RewardedIds) {
                assertTrue(f.gate.isAvailable())
                resolved = ids
            }
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) { fail("No presentation occurred") }
        }
        try {
            f = Fixture(scope, tracking); f.prepare(); f.adapter.setEnabled(true); f.revokeAtInvocation = true
            assertTrue(f.adapter.request(f.env.lesson.id))
            f.await { it.phase == RewardedPhase.BLOCKED }
            withTimeout(5_000) { while (f.adapter.blocksChanges) yield() }
            assertNotNull(started)
            assertEquals(started, resolved)
            assertTrue(f.gateway.callbacks.isEmpty())
            assertNull(f.env.repository.rewardRecoverySnapshot().sessionId)
            assertEquals(0, f.env.repository.progress(f.env.lesson).earned)
        } finally { scope.cancel() }
    }

    @Test fun trackingFailureRetainsIdentityUntilRecovery() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        var attempts = 0
        var original: RewardedIds? = null
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds): Boolean { original = ids; return true }
            override suspend fun neverInvoked(ids: RewardedIds) { fail("Presentation was invoked") }
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) {
                assertEquals(original, ids)
                if (++attempts == 1) error("tracking unavailable")
            }
        }
        try {
            val f = Fixture(scope, tracking); f.prepare(); f.adapter.setEnabled(true); f.start()
            f.terminal(); f.await { it.phase == RewardedPhase.RECOVERY_REQUIRED && !it.presentationActive }
            assertTrue(f.adapter.blocksChanges)
            assertTrue(f.gate.isAvailable())
            assertTrue(f.adapter.recover())
            f.await { it.phase == RewardedPhase.COMPLETED && !it.sessionUnresolved }
            withTimeout(5_000) { while (f.adapter.blocksChanges) yield() }
            assertEquals(2, attempts)
            assertFalse(f.adapter.blocksChanges)
        } finally { scope.cancel() }
    }

    @Test fun realDebugRewardedDismissalDrivesIsolatedPolicyCooldown() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L })
        try {
            val policy = accounting.policy
            policy.foregroundChanged(true)
            clock.advance(1_200_000L)
            policy.lessonCompleted(CompletionResult.Completed("lesson-a", 0))
            policy.lessonCompleted(CompletionResult.Completed("lesson-b", 0))
            policy.foregroundChanged(false)
            clock.advance(1_800_000L)
            policy.foregroundChanged(true)
            val f = Fixture(scope, accounting.rewardedTracking, foundation.fullscreen)
            f.prepare(); f.adapter.setEnabled(true); f.start()
            assertEquals(1, requireNotNull(policy.snapshot()).unresolvedRewarded)
            f.terminal(); f.await { it.phase == RewardedPhase.COMPLETED }
            assertEquals(0, requireNotNull(policy.snapshot()).unresolvedRewarded)
            policy.lessonCompleted(CompletionResult.Completed("lesson-c", 0))
            val handle = requireNotNull(policy.openTransition(InterstitialTransition("after-reward", TransitionKind.LESSON_CONTINUE, "lesson-c")))
            assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), policy.evaluateSequenced(handle))
            clock.advance(1_200_000L)
            assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(handle))
        } finally { scope.cancel() }
    }

    @Test fun explicitActivationAndMatchingRewardAreIsolatedAndDeduplicated() = exercise {
        prepare()
        assertFalse(adapter.integratedEnabled)
        assertFalse(adapter.request(env.lesson.id))
        assertTrue(adapter.setEnabled(true))
        assertTrue(adapter.verifyAvailability(env.lesson.id))
        start()
        assertFalse(adapter.request(env.lesson.id))
        assertFalse(adapter.setEnabled(false))
        earned(); earned()
        await { it.settlementConfirmed }
        terminal(); terminal()
        await { !it.presentationActive }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertEquals(0, env.repository.progress(env.otherLesson).earned)
        assertEquals(LessonAccess.LOCKED, env.repository.access(env.lesson.id))
        assertTrue(gate.isAvailable())
        assertTrue(adapter.setEnabled(false))
    }

    @Test fun secondEarnedCallbackUsesExistingTwelveHourPass() = exercise {
        prepare(); adapter.setEnabled(true)
        start(); earned(); terminal(); await { it.settlementConfirmed && !it.presentationActive }
        start(); earned(); terminal(); await { it.settlementConfirmed && !it.presentationActive }
        assertEquals(LessonAccess.LESSON_PASS, env.repository.access(env.lesson.id))
        assertEquals(env.clock.time + PassKind.LESSON.durationMillis, env.repository.progress(env.lesson).expiresAtMillis)
    }

    @Test fun terminalBeforeEarnedAndRetirementProtectOriginalEnvironment() = exercise {
        prepare(); adapter.setEnabled(true); start()
        terminal(); await { it.phase == RewardedPhase.COMPLETED }
        earned(); await { it.settlementConfirmed }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertTrue(adapter.retire())
        env.apply(DebugScenario.FREE)
        earned(0); terminal(index = 0)
        yield()
        assertEquals(0, env.repository.progress(env.lesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
    }

    @Test fun loadFailureDismissalAndFailedPresentationNeverReserveSession() = exercise {
        prepare(); adapter.setEnabled(true)
        gateway.failLoad = true
        assertTrue(adapter.request(env.lesson.id)); await { it.phase == RewardedPhase.BLOCKED }
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        gateway.failLoad = false
        start(); terminal(PresentationTerminal.FAILED); await { it.phase == RewardedPhase.COMPLETED }
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        start(); terminal(); await { it.phase == RewardedPhase.COMPLETED }
        assertEquals(0, env.repository.progress(env.lesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
    }

    @Test fun premiumUnknownAndRevokedConsentSuppressInvocation() = exercise {
        prepare(); adapter.setEnabled(true)
        env.premium.enabled = true
        assertFalse(adapter.verifyAvailability(env.lesson.id))
        env.premium.enabled = false; env.premium.unavailable = true
        assertFalse(adapter.verifyAvailability(env.lesson.id))
        env.premium.unavailable = false
        hostAvailable = false
        assertFalse(adapter.verifyAvailability(env.lesson.id))
        hostAvailable = true; revokeAtInvocation = true
        assertTrue(adapter.request(env.lesson.id)); await { it.phase == RewardedPhase.BLOCKED }
        assertTrue(gateway.callbacks.isEmpty())
        assertTrue(gate.isAvailable())
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        permitted = true
        revokeAtInvocation = false
        start()
        terminal()
        await { it.phase == RewardedPhase.COMPLETED }
        assertTrue(gate.isAvailable())
    }

    @Test fun ambiguousWriteRetriesSameSessionAndEvent() = exercise {
        prepare(); adapter.setEnabled(true); start()
        env.storage.failAfterWrites = 1
        earned(); terminal()
        await { it.phase == RewardedPhase.RECOVERY_REQUIRED && !it.presentationActive }
        val reserved = env.repository.rewardRecoverySnapshot().sessionId
        assertNotNull(reserved)
        assertFalse(adapter.retire())
        assertTrue(adapter.recover())
        await { it.settlementConfirmed }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        assertEquals(RewardResult.DUPLICATE, env.repository.recordEarnedReward(env.lesson, "identity-3", reserved!!))
    }

    @Test fun ambiguousInvocationKeepsGateUntilActualTerminal() = exercise {
        prepare(); adapter.setEnabled(true); gateway.throwOnShow = true
        assertTrue(adapter.request(env.lesson.id))
        await { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        assertFalse(gate.isAvailable())
        assertFalse(adapter.setEnabled(false))
        terminal(PresentationTerminal.FAILED)
        await { it.phase == RewardedPhase.COMPLETED }
        assertTrue(gate.isAvailable())
        assertEquals(0, env.repository.progress(env.lesson).earned)
    }
    @Test fun unavailableStorageKeepsEarnedOperationUntilExactRecovery() = exercise {
        prepare(); adapter.setEnabled(true); start()
        env.storage.unavailable = true
        earned(); terminal()
        await { it.phase == RewardedPhase.RECOVERY_REQUIRED && !it.presentationActive }
        assertFalse(adapter.setEnabled(false))
        env.storage.unavailable = false
        assertTrue(adapter.recover())
        await { it.settlementConfirmed }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertTrue(adapter.setEnabled(false))
    }

    @Test fun staleEarnedCannotAffectReplacementTargetAndSeparateStorage() = exercise {
        prepare(); adapter.setEnabled(true); start()
        terminal(); await { it.phase == RewardedPhase.COMPLETED }
        assertTrue(adapter.retire())
        val preview = env.repository.previewPendingTarget(env.otherLesson)
        assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.otherLesson,
            preview.conflictingProgress, preview.rewardEventCount))
        var commercialWrites = 0
        val commercialStorage = object : com.example.learndsandalgorithm.data.repository.MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) { commercialWrites++ }
        }
        val commercial = com.example.learndsandalgorithm.data.repository.MonetizationRepository(content, commercialStorage)
        earned(0); yield()
        assertEquals(0, env.repository.progress(env.lesson).earned)
        assertEquals(0, env.repository.progress(env.otherLesson).earned)
        assertEquals(LessonAccess.LOCKED, commercial.access(env.lesson.id))
        assertEquals(0, commercialWrites)
        assertEquals(SimulatedRewardOutcome.Recorded(RewardResult.PROGRESS),
            env.simulatedReward(env.otherLesson, "ordinary-session", "ordinary-event"))
        assertEquals(1, env.repository.progress(env.otherLesson).earned)
    }

    @Test fun lateCallbackFromFirstPresentationCannotCreditReplacementLesson() = exercise {
        prepare(); adapter.setEnabled(true); start()
        terminal(); await { it.phase == RewardedPhase.COMPLETED }
        val preview = env.repository.previewPendingTarget(env.otherLesson)
        assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.otherLesson,
            preview.conflictingProgress, preview.rewardEventCount))
        assertTrue(adapter.request(env.otherLesson.id))
        await { it.presentationActive && it.lessonId == env.otherLesson.id }
        earned(0); terminal(index = 0)
        yield()
        assertEquals(0, env.repository.progress(env.lesson).earned)
        assertEquals(0, env.repository.progress(env.otherLesson).earned)
        earned(1); terminal(index = 1)
        await { it.settlementConfirmed && !it.presentationActive }
        assertEquals(1, env.repository.progress(env.otherLesson).earned)
        assertEquals(0, env.repository.progress(env.lesson).earned)
    }

    @Test fun committedRewardWithReportedWriteFailureIsNotAwardedTwice() = exercise {
        prepare(); adapter.setEnabled(true); start()
        env.storage.failAfterWrites = 2
        earned(); terminal()
        await { it.phase == RewardedPhase.RECOVERY_REQUIRED && !it.presentationActive }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        assertTrue(adapter.recover())
        await { it.settlementConfirmed }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertEquals(RewardResult.DUPLICATE, env.repository.recordEarnedReward(env.lesson, "identity-3", "identity-1"))
    }

    @Test fun supersededTargetAfterDismissalDoesNotTrapRecovery() = exercise {
        prepare(); adapter.setEnabled(true); start()
        terminal(); await { it.phase == RewardedPhase.COMPLETED }
        val preview = env.repository.previewPendingTarget(env.otherLesson)
        assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.otherLesson,
            preview.conflictingProgress, preview.rewardEventCount))
        earned(0)
        await { it.reason == "Original test target changed" }
        assertEquals(0, env.repository.progress(env.lesson).earned)
        assertEquals(0, env.repository.progress(env.otherLesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        assertTrue(adapter.canRequest(env.otherLesson.id))
        assertTrue(adapter.request(env.otherLesson.id))
        await { it.presentationActive && it.lessonId == env.otherLesson.id }
        earned(1); terminal(index = 1)
        await { it.settlementConfirmed && !it.presentationActive }
        assertEquals(1, env.repository.progress(env.otherLesson).earned)
    }

    @Test fun revokedConsentAtActualLoadBoundaryDoesNotInvokeBackendAndCanRetry() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val foundation = AdvertisingFoundation()
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            val host = Any()
            val authority = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host }, { true })
            authority.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
            var loads = 0
            var revokeAtLoad = true
            lateinit var rewardCallback: (String) -> Unit
            lateinit var terminalCallback: (PresentationTerminal, String) -> Unit
            val backend = object : FactRewardedBackend<Any, Any> {
                override fun load(callback: (Result<Any>) -> Unit) { loads++; callback(Result.success(Any())) }
                override fun show(ad: Any, host: Any, reward: (String) -> Unit, terminal: (String) -> Unit) = Unit
                override fun showWithFacts(ad: Any, host: Any, reward: (String) -> Unit,
                    terminal: (PresentationTerminal, String) -> Unit) {
                    rewardCallback = reward
                    terminalCallback = terminal
                }
            }
            val gateway = TestRewardedSdkGateway(backend, { true }, { true }, { 0L }) { action ->
                if (revokeAtLoad) foundation.requestPermission.update(AdvertisingConsent.DENIED)
                authority.runRewarded(host, { true }, action)
            }
            val adapter = DebugLearnRewardedAcquisition(env, gateway, foundation.fullscreen, { host },
                { foundation.requestPermission.requestPermission() == AdvertisingConsent.GRANTED },
                { expected, current, action -> authority.runRewarded(expected, current, action) }, scope)
            assertTrue(adapter.setEnabled(true))
            assertTrue(adapter.verifyAvailability(env.lesson.id))
            assertTrue(adapter.request(env.lesson.id))
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            assertEquals(0, loads)
            assertEquals(0, env.repository.progress(env.lesson).earned)
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
            assertTrue(foundation.fullscreen.isAvailable())
            revokeAtLoad = false
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            assertTrue(adapter.verifyAvailability(env.lesson.id))
            assertTrue(adapter.request(env.lesson.id))
            withTimeout(5_000) { adapter.state.first { it.presentationActive } }
            assertEquals(1, loads)
            rewardCallback("earned")
            terminalCallback(PresentationTerminal.DISMISSED, "dismissed")
            withTimeout(5_000) { adapter.state.first { it.settlementConfirmed && !it.presentationActive } }
            assertEquals(1, env.repository.progress(env.lesson).earned)
        } finally { scope.cancel() }
    }

    @Test fun cancellationAfterGateBeforeShowReleasesOwnershipAndPreservesCancellation() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val gate = FullscreenGate()
            val gateway = Gateway()
            val host = Any()
            var checks = 0
            var acquisitionJob: Job? = null
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, {
                checks++
                if (checks == 2) {
                    assertFalse(gate.isAvailable())
                    acquisitionJob = currentCoroutineContext()[Job]
                    throw CancellationException("cancel after gate")
                }
                true
            }, { _, current, action -> if (current()) { action(); true } else false }, scope)
            assertTrue(adapter.setEnabled(true))
            assertTrue(adapter.request(env.lesson.id))
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            val job = requireNotNull(acquisitionJob)
            job.join()
            assertTrue(job.isCancelled)
            assertTrue(gateway.callbacks.isEmpty())
            assertTrue(gate.isAvailable())
            assertEquals(0, env.repository.progress(env.lesson).earned)
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
            assertFalse(adapter.state.value.presentationActive)
            assertFalse(adapter.state.value.sessionUnresolved)
            assertTrue(adapter.canRequest(env.lesson.id))
            val nextToken = gate.tryAcquire(FullscreenOperation.REWARDED)
            assertNotNull(nextToken)
            assertTrue(gate.release(requireNotNull(nextToken)))
        } finally { scope.cancel() }
    }

    @Test fun cancellationDuringGateAcquisitionReleasesExactOwnedToken() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val gate = FullscreenGate()
            val gateway = Gateway()
            val host = Any()
            var acquisitionJob: Job? = null
            var cancelledAtGate = false
            assertTrue(gate.observe(object : FullscreenBoundaryObserver {
                override fun changed(occupied: Boolean) {
                    if (occupied && !cancelledAtGate) {
                        cancelledAtGate = true
                        requireNotNull(acquisitionJob).cancel(CancellationException("cancel during acquisition"))
                    }
                }
                override fun observationLost() = Unit
            }))
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, {
                acquisitionJob = currentCoroutineContext()[Job]
                true
            }, { _, current, action -> if (current()) { action(); true } else false }, scope)
            assertTrue(adapter.setEnabled(true))
            assertTrue(adapter.request(env.lesson.id))
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            requireNotNull(acquisitionJob).join()
            assertTrue(cancelledAtGate)
            assertTrue(requireNotNull(acquisitionJob).isCancelled)
            assertTrue(gateway.callbacks.isEmpty())
            assertEquals(0, env.repository.progress(env.lesson).earned)
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
            assertTrue(gate.isAvailable())
            val token = requireNotNull(gate.tryAcquire(FullscreenOperation.REWARDED))
            assertTrue(gate.release(token))
            assertTrue(adapter.canRequest(env.lesson.id))
        } finally { scope.cancel() }
    }

    @Test fun cancelledIntentPreventsLateLoadedAdFromShowing() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val loaded = CompletableDeferred<Any?>()
            val loading = CompletableDeferred<Unit>()
            var shows = 0
            val gateway = object : RewardedPresentationGateway<Any, Any> {
                override val commercial = false
                override val provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
                override fun initialized() = true
                override suspend fun load(): Any? { loading.complete(Unit); return loaded.await() }
                override fun usable(ad: Any) = true
                override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) { shows++ }
            }
            val gate = FullscreenGate()
            val host = Any()
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, { true },
                { _, current, action -> if (current()) { action(); true } else false }, scope)
            adapter.setEnabled(true)
            val intent = RewardedPresentationIntent()
            assertTrue(adapter.request(env.lesson.id, intent))
            loading.await()
            intent.cancel()
            loaded.complete(Any())
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            assertEquals(0, shows)
            assertTrue(gate.isAvailable())
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        } finally { scope.cancel() }
    }

    @Test fun cancellationFinishesWhileSdkLoadRemainsPending() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val entered = CompletableDeferred<Unit>()
            val pending = CompletableDeferred<Any?>()
            var shows = 0
            val gateway = object : RewardedPresentationGateway<Any, Any> {
                override val commercial = false
                override val provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
                override fun initialized() = true
                override suspend fun load(): Any? { entered.complete(Unit); return pending.await() }
                override fun usable(ad: Any) = true
                override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) { shows++ }
            }
            val gate = FullscreenGate()
            val host = Any()
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, { true },
                { _, current, action -> if (current()) { action(); true } else false }, scope)
            assertTrue(adapter.setEnabled(true))
            val intent = RewardedPresentationIntent()
            assertTrue(adapter.request(env.lesson.id, intent))
            entered.await()
            intent.cancel()
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            assertFalse(pending.isCompleted)
            assertEquals(0, shows)
            assertTrue(gate.isAvailable())
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        } finally { scope.cancel() }
    }

    @Test fun cancelledDuringEligibilityDoesNotLoadTestAdvertisement() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val intent = RewardedPresentationIntent()
            var cancelOnLookup = false
            val changingContent = object : ContentRepository by content {
                override suspend fun getLessonById(id: String): Lesson? {
                    if (cancelOnLookup) intent.cancel()
                    return content.getLessonById(id)
                }
            }
            val env = MonetizationDebugEnvironment(changingContent)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            var loads = 0
            val gateway = object : RewardedPresentationGateway<Any, Any> {
                override val commercial = false
                override val provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
                override fun initialized() = true
                override suspend fun load(): Any? { loads++; return Any() }
                override fun usable(ad: Any) = true
                override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) = Unit
            }
            val gate = FullscreenGate()
            val host = Any()
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, { true },
                { _, current, action -> if (current()) { action(); true } else false }, scope)
            assertTrue(adapter.setEnabled(true))
            cancelOnLookup = true
            assertTrue(adapter.request(env.lesson.id, intent))
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            assertEquals(0, loads)
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
            assertTrue(gate.isAvailable())
        } finally { scope.cancel() }
    }

    @Test fun alreadyCancelledIntentCannotStartOrBlockNewRequest() = exercise {
        prepare(); assertTrue(adapter.setEnabled(true))
        val cancelled = RewardedPresentationIntent()
        cancelled.cancel()
        assertFalse(adapter.request(env.lesson.id, cancelled))
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        assertTrue(gate.isAvailable())
        assertTrue(adapter.canRequest(env.lesson.id))
        start()
        terminal()
        await { it.phase == RewardedPhase.COMPLETED }
    }

    @Test fun dismissingOriginAfterSdkInvocationDoesNotCancelEarnedSettlement() = exercise {
        prepare()
        assertTrue(adapter.setEnabled(true))
        val intent = RewardedPresentationIntent()
        assertTrue(adapter.request(env.lesson.id, intent))
        await { it.presentationActive }
        intent.cancel()
        earned()
        terminal()
        await { it.settlementConfirmed && !it.presentationActive }
        assertEquals(1, env.repository.progress(env.lesson).earned)
        assertNull(env.repository.rewardRecoverySnapshot().sessionId)
        assertTrue(gate.isAvailable())
    }

    @Test fun cancelledAcceptedRequestRunsOriginalCleanupAndRetriesFailure() = exercise {
        prepare(); assertTrue(adapter.setEnabled(true))
        gateway.failLoad = true
        var calls = 0
        val intent = RewardedPresentationIntent()
        intent.setNeverInvokedCleanup { calls++; if (calls == 1) error("storage unavailable") }
        assertTrue(adapter.request(env.lesson.id, intent))
        await { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        assertEquals(1, calls)
        assertFalse(adapter.setEnabled(false))
        assertTrue(adapter.recover())
        await { it.phase == RewardedPhase.BLOCKED && !it.sessionUnresolved && it.rewardRevision > 0 }
        assertEquals(2, calls)
        assertTrue(adapter.setEnabled(false))
    }

    @Test fun cancellationAtFinalInvocationDoesNotShowAndReportsCancellation() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val gate = FullscreenGate()
            val gateway = Gateway()
            val host = Any()
            val intent = RewardedPresentationIntent()
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, { true },
                { _, current, action ->
                    intent.cancel()
                    if (current()) { action(); true } else false
                }, scope)
            assertTrue(adapter.setEnabled(true))
            assertTrue(adapter.request(env.lesson.id, intent))
            val state = withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            assertEquals("Test advertisement cancelled", state.reason)
            assertFalse(state.presentationActive)
            assertFalse(state.sessionUnresolved)
            assertTrue(gateway.callbacks.isEmpty())
            assertNull(env.repository.rewardRecoverySnapshot().sessionId)
            assertTrue(gate.isAvailable())
        } finally { scope.cancel() }
    }

    @Test fun laterRequestForSameLessonCannotReviveCancelledLoad() = runBlocking {
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        try {
            val env = MonetizationDebugEnvironment(content)
            env.apply(DebugScenario.FREE)
            assertEquals(PendingSelectionResult.SELECTED, env.repository.selectPendingTarget(env.lesson))
            val entered = kotlinx.coroutines.channels.Channel<Int>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val loads = listOf(CompletableDeferred<Any?>(), CompletableDeferred<Any?>())
            var loadIndex = 0
            var shows = 0
            lateinit var earnedCallback: () -> Unit
            lateinit var terminalCallback: (PresentationTerminal) -> Unit
            val gateway = object : RewardedPresentationGateway<Any, Any> {
                override val commercial = false
                override val provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
                override fun initialized() = true
                override suspend fun load(): Any? {
                    val index = loadIndex++
                    entered.send(index)
                    return loads[index].await()
                }
                override fun usable(ad: Any) = true
                override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) {
                    shows++
                    earnedCallback = earned
                    terminalCallback = terminal
                }
            }
            val gate = FullscreenGate()
            val host = Any()
            val adapter = DebugLearnRewardedAcquisition(env, gateway, gate, { host }, { true },
                { _, current, action -> if (current()) { action(); true } else false }, scope)
            assertTrue(adapter.setEnabled(true))
            val oldIntent = RewardedPresentationIntent()
            assertTrue(adapter.request(env.lesson.id, oldIntent))
            assertEquals(0, entered.receive())
            oldIntent.cancel()
            withTimeout(5_000) { adapter.state.first { it.phase == RewardedPhase.BLOCKED } }
            val newIntent = RewardedPresentationIntent()
            assertTrue(adapter.request(env.lesson.id, newIntent))
            assertEquals(1, entered.receive())
            loads[0].complete(Any())
            assertEquals(0, shows)
            loads[1].complete(Any())
            withTimeout(5_000) { adapter.state.first { it.presentationActive } }
            assertEquals(1, shows)
            earnedCallback()
            terminalCallback(PresentationTerminal.DISMISSED)
            withTimeout(5_000) { adapter.state.first { it.settlementConfirmed && !it.presentationActive } }
            assertEquals(1, env.repository.progress(env.lesson).earned)
            assertTrue(gate.isAvailable())
        } finally { scope.cancel() }
    }

}
