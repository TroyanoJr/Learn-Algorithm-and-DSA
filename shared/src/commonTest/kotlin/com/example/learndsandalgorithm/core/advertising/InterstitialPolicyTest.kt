package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.data.repository.CompletionResult
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonRouteAuthorizer
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.presentation.learn.FakeContentRepository
import com.example.learndsandalgorithm.presentation.navigation.commitPracticeNavigation
import kotlinx.coroutines.*
import kotlin.coroutines.ContinuationInterceptor
import kotlin.test.*

class InterstitialPolicyTest {
    @Test fun firstSessionAcceptsOneFreshCompletionAfterFifteenMinutes(): Unit = runBlocking {
        val f = Fixture()
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChanged(true))
        f.clock.advance(900_000L)
        assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-first-only"))
        val handle = f.open("first-only-transition", "lesson-first-only")
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(handle))
        assertEquals(1L, f.policy.snapshot()!!.session)
        assertEquals(1, f.policy.snapshot()!!.validActivities)
    }

    @Test fun diagnosticUsesPolicyAndDoesNotConsumeEducationalOpportunity() = runBlocking {
        val f = Fixture()
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChanged(true))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.ACTIVE_TIME), f.policy.diagnose())
        f.clock.advance(899_999)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.ACTIVE_TIME), f.policy.diagnose())
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, f.policy.diagnose())
        assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-diagnostic-a"))
        assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-diagnostic-b"))
        assertEquals(PolicyDecision.Eligible, f.policy.diagnose())
        f.foundation.requestPermission.update(AdvertisingConsent.DENIED)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CONSENT_UNAVAILABLE), f.policy.diagnose())
        f.foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val handle = f.open("diagnostic-transition", "lesson-diagnostic-b")
        assertEquals(PolicyDecision.Eligible, f.policy.evaluateSequenced(handle))
    }
    @Test fun cutoverReadDoesNotCreateOrChangePolicyRecord(): Unit = runBlocking {
        val f = Fixture()
        assertEquals(PolicyCutoverRead.Missing, f.policy.readCutoverSnapshot())
        assertEquals(0, f.store.writes)
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChanged(true))
        val original = f.store.record
        val writes = f.store.writes
        val snapshot = assertIs<PolicyCutoverRead.Present>(f.policy.readCutoverSnapshot()).snapshot
        assertEquals(0L, snapshot.practiceWatermark)
        assertEquals(0L, snapshot.rewardWatermark)
        assertEquals(0L, snapshot.interstitialWatermark)
        assertEquals(original, f.store.record)
        assertEquals(writes, f.store.writes)
        f.store.record = "{invalid"
        assertEquals(PolicyCutoverRead.Invalid, f.policy.readCutoverSnapshot())
    }
    @Test fun routeLeaseAllowsInvocationOnlyBeforeRevocation(): Unit {
        val lease = LearnRouteLease()
        var invocations = 0
        assertTrue(lease.invokeWhileCurrent { invocations++ })
        lease.invalidate()
        assertFalse(lease.invokeWhileCurrent { invocations++ })
        assertEquals(1, invocations)
    }
    @Test fun exactLivePermitIsRequiredAtInvocationBoundary(): Unit = runBlocking {
        val f = Fixture()
        f.enterSecondSession()
        val handle = f.eligibleHandle("live-invocation")
        val permit = f.committed(handle, "live-invocation-presentation")
        var calls = 0
        assertFalse(f.policy.ownsInvocation(permit))
        assertTrue(f.policy.tryInvokePermit(permit) { assertTrue(f.policy.ownsInvocation(permit)); calls++ })
        assertFalse(f.policy.ownsInvocation(permit))
        f.policy.closeTransition(handle)
        assertFalse(f.policy.tryInvokePermit(permit) { calls++ })
        assertEquals(PolicyDecision.Eligible, f.policy.abortNeverInvoked(permit))
        assertFalse(f.policy.tryInvokePermit(permit) { calls++ })
        assertEquals(1, calls)
    }
    @Test fun permitReleaseWaitsForInvocationBoundary(): Unit = runBlocking {
        val f = Fixture()
        f.enterSecondSession()
        val handle = f.eligibleHandle("invocation-release")
        val permit = f.committed(handle, "invocation-release-presentation")
        val released = CompletableDeferred<PolicyDecision>()
        assertTrue(f.policy.tryInvokePermit(permit) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                released.complete(f.policy.abortNeverInvoked(permit))
            }
            assertFalse(released.isCompleted)
        })
        assertEquals(PolicyDecision.Eligible, released.await())
        assertFalse(f.policy.tryInvokePermit(permit) { fail("stale permit invoked") })
    }
    @Test fun delayedForegroundBoundaryDiscardsOpenIntervalAndUsesObservedSessionGap(): Unit = runBlocking {
        val f = Fixture()
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChanged(true))
        f.clock.advance(10_000)
        val background = f.clock.sample()
        val first = f.policy.noteUnsettledBoundary(foregroundChanged = true)
        f.clock.advance(5_000)
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChangedAt(false, background))
        assertEquals(PolicyDecision.Eligible, f.policy.settleObservedBoundary(first))
        assertEquals(0L, f.policy.snapshot()!!.activeMillis)
        f.clock.advance(1_795_000)
        val resumed = f.clock.sample()
        val second = f.policy.noteUnsettledBoundary(foregroundChanged = true)
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChangedAt(true, resumed))
        assertEquals(PolicyDecision.Eligible, f.policy.settleObservedBoundary(second))
        assertEquals(2L, f.policy.snapshot()!!.session)
    }

    @Test fun staleObservedForegroundBoundaryFailsClosed(): Unit = runBlocking {
        val f = Fixture()
        f.policy.foregroundChanged(true)
        f.clock.advance(1_000)
        val old = f.clock.sample()
        f.policy.noteUnsettledBoundary(foregroundChanged = true)
        f.clock.advance(1_000)
        f.policy.snapshot()
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), f.policy.foregroundChangedAt(false, old))
    }
    @Test fun lifecycleAndSharedGateExcludeFullscreenPracticeTime(): Unit = runBlocking {
        val f = Fixture()
        val candidates = mutableListOf<PracticeCompletion>()
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { candidates.add(it) })
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { now }, Dispatchers.Unconfined)
        val boundaries = AdvertisingLifecycleBoundaries(f.policy, f.clock, dispatcher, scope)
        assertTrue(boundaries.attach(f.foundation.fullscreen))
        boundaries.foregroundChanged(true)
        boundaries.foregroundChanged(true)
        val owner = Any()
        dispatcher.started("lifecycle-attempt", questions())
        dispatcher.visible("lifecycle-attempt", owner)
        now = 1
        questions().forEach { dispatcher.answered("lifecycle-attempt", it, owner) }
        now = 10_000; f.clock.advance(10_000)
        val token = assertNotNull(f.foundation.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        now = 100_000; f.clock.advance(90_000)
        assertTrue(f.foundation.fullscreen.release(token))
        now = 150_000; f.clock.advance(50_000)
        dispatcher.completed("lifecycle-attempt", owner)
        assertEquals(60_000L, candidates.single().activeMillis)
        scope.cancel()
    }
    @Test fun pausedLifecyclePreservesObservationUntilClockRecovery() = runBlocking {
        val f = Fixture()
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChanged(true))
        f.clock.boot = "lifecycle-reboot"; f.clock.elapsed = 50; f.clock.wall = 1
        val policy = f.create()
        val tracker = PracticeAttemptTracker({ true }, PracticeCandidateSink { })
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { 0 }, Dispatchers.Unconfined)
            val boundaries = AdvertisingLifecycleBoundaries(policy, f.clock, dispatcher, scope, initiallyPaused = true)
            assertEquals(LifecycleActivation.WAITING, boundaries.activate())
            assertTrue(boundaries.attach(f.foundation.fullscreen))
            boundaries.foregroundChanged(true)
            f.clock.advance(30_000)
            assertTrue(boundaries.observationIsReliable())
            assertEquals(PolicyDecision.Eligible, policy.recoverClockIfNeeded())
            assertEquals(LifecycleActivation.READY, boundaries.activate())
            assertEquals(0L, assertNotNull(policy.snapshot()).activeMillis)
            f.clock.advance(2_000)
            assertEquals(2_000L, assertNotNull(policy.snapshot()).activeMillis)
            boundaries.observationLost()
            assertEquals(LifecycleActivation.LOST, boundaries.activate())
        } finally { scope.cancel() }
    }
    @Test fun pausedLifecycleStopsActiveAccountingAndReactivatesFromRealObservations() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, clock = PracticeEventClock { 0 }, consumerDispatcher = Dispatchers.Unconfined)
            val boundaries = AdvertisingLifecycleBoundaries(f.policy, f.clock, dispatcher, scope, initiallyPaused = true)
            assertTrue(boundaries.attach(f.foundation.fullscreen))
            boundaries.foregroundChanged(true)
            assertEquals(LifecycleActivation.READY, boundaries.activate())
            f.clock.advance(2_000)
            assertEquals(2_000L, assertNotNull(f.policy.snapshot()).activeMillis)
            assertTrue(boundaries.pause())
            f.clock.advance(1_800_000)
            assertEquals(2_000L, assertNotNull(f.policy.snapshot()).activeMillis)
            boundaries.foregroundChanged(false)
            boundaries.foregroundChanged(true)
            assertEquals(LifecycleActivation.READY, boundaries.activate())
            val resumed = assertNotNull(f.policy.snapshot())
            assertEquals(2_000L, resumed.activeMillis)
            assertEquals(2L, resumed.session)
        } finally { scope.cancel() }
    }
    @Test fun suspendedAccountingDoesNotWriteOrCreditIsolatedSimulationTime() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, clock = PracticeEventClock { 0L }, consumerDispatcher = Dispatchers.Unconfined)
            val boundaries = AdvertisingLifecycleBoundaries(f.policy, f.clock, dispatcher, scope, initiallyPaused = true)
            assertTrue(boundaries.attach(f.foundation.fullscreen))
            boundaries.foregroundChanged(true)
            assertEquals(LifecycleActivation.READY, boundaries.activate())
            f.clock.advance(2_000L)
            assertEquals(2_000L, assertNotNull(f.policy.snapshot()).activeMillis)
            assertTrue(boundaries.suspendAccounting())
            val writesAtSuspension = f.store.writes
            f.clock.advance(1_000L)
            assertEquals(2_000L, assertNotNull(f.policy.snapshot()).activeMillis)
            assertEquals(PolicyDecision.Blocked(PolicyBlock.HOST_UNAVAILABLE), f.policy.diagnose())
            f.clock.advance(2_000L)
            assertEquals(2_000L, assertNotNull(f.policy.snapshot()).activeMillis)
            assertEquals(PolicyDecision.Blocked(PolicyBlock.HOST_UNAVAILABLE), f.policy.diagnose())
            val writesAfterDiagnostics = f.store.writes
            val token = assertNotNull(f.foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
            assertTrue(f.foundation.fullscreen.release(token))
            f.clock.advance(3_600_000L)
            boundaries.foregroundChanged(false)
            boundaries.foregroundChanged(true)
            assertTrue(writesAfterDiagnostics >= writesAtSuspension)
            assertEquals(writesAfterDiagnostics, f.store.writes)
            assertEquals(LifecycleActivation.READY, boundaries.activate())
            val snapshot = assertNotNull(f.policy.snapshot())
            assertEquals(2_000L, snapshot.activeMillis)
            assertEquals(1L, snapshot.session)
            f.clock.advance(3_000L)
            assertEquals(5_000L, assertNotNull(f.policy.snapshot()).activeMillis)
        } finally { scope.cancel() }
    }
    private class Store : InterstitialPolicyStorage {
        var record: String? = null
        var failRead = false
        var failWrite = false
        var ambiguous = false
        var writes = 0
        var afterWrite: ((String) -> Unit)? = null
        override fun read(): String? { check(!failRead); return record }
        override fun write(record: String) {
            writes++
            if (ambiguous) { this.record = record; error("ambiguous") }
            check(!failWrite)
            this.record = record
            afterWrite?.invoke(record)
        }
    }
    private class Clock : InterstitialClock {
        var wall = 100 * 86_400_000L
        var elapsed = 10_000L
        var boot = "boot-1"
        var cancel = false
        override fun sample(): PolicyTime { if (cancel) throw CancellationException("clock cancelled"); return PolicyTime(wall, elapsed, boot) }
        fun advance(ms: Long) { wall += ms; elapsed += ms }
    }
    private inner class Fixture(
        config: AdvertisingConfiguration = AdvertisingConfiguration.ENABLED,
        platform: AdvertisingPlatform = AdvertisingPlatform.SUPPORTED,
        var interval: Long = 1_200_000L
    ) {
        val store = Store()
        val clock = Clock()
        val foundation = AdvertisingFoundation()
        var entitlement = CommercialEntitlement.VERIFIED_NON_PREMIUM
        var entitlementBarrier: CompletableDeferred<Unit>? = null
        var entitlementCalls = 0
        var barrierAtCall = 1
        val entitlementEntered = CompletableDeferred<Unit>()
        val advertising = AdvertisingCoordinator(config, platform, AdvertisingConsent.UNKNOWN,
            CommercialEntitlementProvider { entitlementCalls++; if (entitlementCalls >= barrierAtCall) entitlementBarrier?.let { entitlementEntered.complete(Unit); it.await() }; entitlement },
            foundation.fullscreen, foundation.requestPermission)
        var sdk = true; var host = true; var ad = true; var samples = 0
        val policy = create()
        init { foundation.requestPermission.update(AdvertisingConsent.GRANTED) }
        fun create(backing: Store = store, authority: AccountingRecoveryAuthority = AccountingRecoveryAuthority { _, _, _ -> false },
            clockAuthority: PolicyClockRecoveryAuthority = PolicyClockRecoveryAuthority { _, _ -> false },
            practiceAuthority: PracticeSequenceAuthority = PracticeSequenceAuthority { _, _ -> false },
            rewardAuthority: RewardedSequenceAuthority = RewardedSequenceAuthority { _, _ -> false },
            interstitialAuthority: InterstitialSequenceAuthority = InterstitialSequenceAuthority { _, _ -> false }) =
            InterstitialPolicy(backing, clock, InterstitialIntervalSource { samples++; interval }, advertising,
            foundation.fullscreen, InterstitialReadinessSource { InterstitialReadiness(sdk, host, ad) },
            PolicyQuestionValidator { it.startsWith("q") }, PolicyLessonValidator { it.startsWith("lesson") }, authority, clockAuthority, practiceAuthority, rewardAuthority, interstitialAuthority)
        suspend fun lesson(id: String) = policy.lessonCompleted(CompletionResult.Completed(id, 0))
        suspend fun open(id: String, activity: String, kind: TransitionKind = TransitionKind.LESSON_CONTINUE) =
            requireNotNull(policy.openTransition(InterstitialTransition(id, kind, activity)))
        suspend fun enterSecondSession() {
            assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
            clock.advance(1_200_000)
            assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
            clock.advance(1_800_000)
            assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        }
        suspend fun eligibleHandle(suffix: String): InterstitialTransitionHandle {
            assertEquals(PolicyRecordResult.COUNTED, lesson("lesson-${suffix}-a"))
            assertEquals(PolicyRecordResult.COUNTED, lesson("lesson-${suffix}-b"))
            return open("transition-$suffix", "lesson-${suffix}-b")
        }
        suspend fun committed(handle: InterstitialTransitionHandle, id: String): InterstitialPermit {
            val outcome = policy.commit(handle, id)
            assertIs<InterstitialCommitResult.Committed>(outcome)
            return outcome.permit
        }
    }
    private fun questions(start: Int = 1) = (start until start + 8).map { "q$it" }
    private fun attempt(id: String, qs: List<String> = questions(), duration: Long = 60_000L,
        completed: Boolean = true, confirmed: Boolean = true, answered: List<String> = qs) =
        PracticeCompletion(id, qs, answered, duration, completed, confirmed)

    @Test fun legacyIntervalsNormalizeWithoutDiscardingPendingAccounting(): Unit = runBlocking {
        val f = Fixture()
        f.enterSecondSession()
        val permit = f.committed(f.eligibleHandle("legacy-interval"), "legacy-interval-p")
        val before = assertNotNull(f.policy.snapshot())
        val record = assertNotNull(f.store.record)
        assertTrue(record.contains("\"intervalMillis\":900000"))
        assertTrue(record.contains("\"priorInterval\":900000"))
        f.store.record = record.replace("\"intervalMillis\":900000", "\"intervalMillis\":1200000")
            .replace("\"priorInterval\":900000", "\"priorInterval\":1800000")
        val legacyRecord = f.store.record
        val writes = f.store.writes
        assertIs<PolicyCutoverRead.Present>(f.create().readCutoverSnapshot())
        assertEquals(legacyRecord, f.store.record)
        assertEquals(writes, f.store.writes)
        val after = assertNotNull(f.create().snapshot())
        assertEquals(900_000L, after.intervalMillis)
        assertEquals(before.sessionCount, after.sessionCount)
        assertEquals(before.dailyCount, after.dailyCount)
        assertEquals(before.unresolvedPresentation, after.unresolvedPresentation)
        val normalized = assertNotNull(f.store.record)
        assertTrue(normalized.contains("\"priorInterval\":900000"))
        assertTrue(f.foundation.fullscreen.release(permit.token))
    }

    @Test fun previousDayPendingPresentationKeepsItsOriginalDayAfterFallback() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val permit = f.committed(f.eligibleHandle("prior-day"), "prior-day-p")
        f.clock.advance(86_400_000L - f.clock.wall % 86_400_000L)
        assertEquals(0, assertNotNull(f.policy.snapshot()).dailyCount)
        assertTrue(f.foundation.fullscreen.release(permit.token)) // Prior process no longer owns the gate.
        f.clock.boot = "prior-day-reboot"; f.clock.elapsed = 100; f.clock.wall = 1
        val proof = AccountingRecoveryAuthority { _, id, evidence ->
            id == "prior-day-p" && evidence == AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED
        }
        val recovered = f.create(authority = proof)
        assertEquals(PolicyDecision.Eligible, recovered.recoverClockIfNeeded())
        val pending = assertNotNull(recovered.snapshot())
        assertEquals("prior-day-p", pending.unresolvedPresentation)
        assertEquals(0, pending.dailyCount)
        assertEquals(PolicyDecision.Eligible, recovered.recoverAccounting("prior-day-p", AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED))
        assertEquals(0, assertNotNull(recovered.snapshot()).dailyCount)
        assertTrue(requireNotNull(f.store.record).contains("\"rollingGuard\":true"))
    }

    @Test fun monotonicRebootHoldPersistsAndRestartsWithoutTrustedWallTime() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val before = assertNotNull(f.policy.snapshot())
        f.clock.boot = "fallback-2"; f.clock.elapsed = 100; f.clock.wall = 1
        val first = f.create()
        assertEquals(PolicyDecision.Eligible, first.recoverClockIfNeeded())
        val after = assertNotNull(first.snapshot())
        assertEquals(before.sessionCount, after.sessionCount)
        assertEquals(before.dailyCount, after.dailyCount)
        assertEquals(before.activeMillis, after.activeMillis)
        assertEquals(PolicyDecision.Eligible, first.foregroundChanged(true))
        first.lessonCompleted(CompletionResult.Completed("lesson-fallback-a", 0))
        first.lessonCompleted(CompletionResult.Completed("lesson-fallback-b", 0))
        var handle = requireNotNull(first.openTransition(InterstitialTransition("fallback-t", TransitionKind.LESSON_CONTINUE, "lesson-fallback-b")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), first.evaluate(handle))
        f.clock.advance(86_400_000L - 1)
        val recreated = f.create()
        assertEquals(PolicyDecision.Eligible, recreated.recoverClockIfNeeded())
        assertEquals(PolicyDecision.Eligible, recreated.foregroundChanged(true))
        recreated.lessonCompleted(CompletionResult.Completed("lesson-fallback-c", 0))
        handle = requireNotNull(recreated.openTransition(InterstitialTransition("fallback-t2", TransitionKind.LESSON_CONTINUE, "lesson-fallback-c")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), recreated.evaluate(handle))
        f.clock.boot = "fallback-3"; f.clock.elapsed = 50; f.clock.wall = 1
        val rebooted = f.create()
        assertEquals(PolicyDecision.Eligible, rebooted.recoverClockIfNeeded())
        assertEquals(PolicyDecision.Eligible, rebooted.foregroundChanged(true))
        rebooted.lessonCompleted(CompletionResult.Completed("lesson-fallback-d", 0))
        handle = requireNotNull(rebooted.openTransition(InterstitialTransition("fallback-t3", TransitionKind.LESSON_CONTINUE, "lesson-fallback-d")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), rebooted.evaluate(handle))
        f.clock.advance(86_400_000L - 1)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), rebooted.evaluate(handle))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, rebooted.evaluate(handle))
    }

    @Test fun fallbackRollingLimitSurvivesRecreationAndVerifiedUtcTransition() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        f.clock.boot = "rolling-boot"; f.clock.elapsed = 100; f.clock.wall = 1
        var policy = f.create()
        assertEquals(PolicyDecision.Eligible, policy.recoverClockIfNeeded())
        f.clock.advance(86_400_000L)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        var first = 0L
        repeat(5) { index ->
            if (index == 3) {
                assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
                f.clock.advance(1_800_000L)
                assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
            }
            f.clock.advance(1_200_000L)
            policy.lessonCompleted(CompletionResult.Completed("lesson-roll-$index-a", 0))
            policy.lessonCompleted(CompletionResult.Completed("lesson-roll-$index-b", 0))
            val handle = requireNotNull(policy.openTransition(InterstitialTransition("roll-$index", TransitionKind.LESSON_CONTINUE, "lesson-roll-$index-b")))
            val permit = assertIs<InterstitialCommitResult.Committed>(policy.commit(handle, "roll-p-$index")).permit
            if (index == 0) first = f.clock.elapsed
            assertEquals(PolicyDecision.Eligible, policy.presentationTerminated(permit))
        }
        val savedWall = f.clock.wall
        val savedElapsed = f.clock.elapsed
        val copiedStore = Store().also { it.record = f.store.record }
        val recreated = f.create(backing = copiedStore)
        assertEquals(PolicyDecision.Eligible, recreated.recoverClockIfNeeded())
        assertEquals(PolicyDecision.Eligible, recreated.foregroundChanged(true))
        recreated.lessonCompleted(CompletionResult.Completed("lesson-boundary-a", 0))
        recreated.lessonCompleted(CompletionResult.Completed("lesson-boundary-b", 0))
        f.clock.advance(first + 86_400_000L - 1 - f.clock.elapsed)
        val boundary = requireNotNull(recreated.openTransition(InterstitialTransition("rolling-boundary", TransitionKind.LESSON_CONTINUE, "lesson-boundary-b")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), recreated.evaluate(boundary))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, recreated.evaluate(boundary))
        f.clock.wall = savedWall
        f.clock.elapsed = savedElapsed
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
        f.clock.advance(1_800_000L)
        f.clock.wall = 110 * 86_400_000L
        policy = f.create(clockAuthority = PolicyClockRecoveryAuthority { _, _ -> true })
        assertEquals(PolicyDecision.Eligible, policy.recoverClockIfNeeded())
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        policy.lessonCompleted(CompletionResult.Completed("lesson-roll-end-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-roll-end-b", 0))
        f.clock.advance(first + 86_400_000L - 1 - f.clock.elapsed)
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("roll-end", TransitionKind.LESSON_CONTINUE, "lesson-roll-end-b")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), policy.evaluate(handle))
        f.clock.advance(1)
        // Verified UTC recovery also retains its own conservative daily hold.
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), policy.evaluate(handle))
        f.clock.advance(10_000_000L)
        assertEquals(PolicyDecision.Eligible, policy.evaluate(handle))
    }

    private class PracticeProbe(var outcome: LearnInvocation) : LearnInterstitialGateway {
        var terminal: (() -> Unit)? = null
        var calls = 0
        var available = true
        var readyToken: Any = Any()
        var beforeFinalCheck: () -> Unit = {}
        var capturedCheck: (() -> Boolean)? = null
        override fun ready() = available
        override fun supportsPractice() = true
        override fun practiceReadyToken(): Any? = readyToken.takeIf { available }
        override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation {
            calls++
            this.terminal = terminal
            return outcome
        }
        override fun invokePracticeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
            current: () -> Boolean, terminal: () -> Unit): LearnInvocation {
            capturedCheck = current
            beforeFinalCheck()
            return if (readyToken === this.readyToken && current()) invokeIfCurrent(permit, lease, terminal) else LearnInvocation.NEVER_INVOKED
        }
    }
    private data class PracticeOwnerRig(val fixture: Fixture, val policy: InterstitialPolicy,
        val owner: LearnInterstitialProcess, val bridge: PracticeCompletionBridge, val scope: CoroutineScope,
        val abandoned: MutableList<InterstitialPolicySequence>)

    private suspend fun practiceOwnerRig(gateway: LearnInterstitialGateway, authorizationBarrier: CompletableDeferred<Unit>? = null,
        authorized: () -> Boolean = { true }, ownerScope: CoroutineScope? = null,
        producerOverride: LearnInterstitialSequenceProducer? = null): PracticeOwnerRig {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true },
            interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        f.clock.advance(1_200_000)
        policy.lessonCompleted(CompletionResult.Completed("lesson-practice-fixture", 0))
        val record = PendingPracticeCompletion(PracticeSequence(1, "practice-fixture"), attempt("practice-fixture"))
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = record
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = true
            override suspend fun stillAuthorized(record: PendingPracticeCompletion): Boolean {
                authorizationBarrier?.await()
                return authorized()
            }
            override fun authorizationCurrent(record: PendingPracticeCompletion) = authorized()
        })
        check(bridge.deliverOldest() == PolicyRecordResult.COUNTED)
        val content = FakeContentRepository()
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val scope = ownerScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val learn = LearnCompletionBridge(access, policy, scope)
        val abandoned = mutableListOf<InterstitialPolicySequence>()
        val producer = producerOverride ?: object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String): InterstitialPolicySequence? = null
            override suspend fun allocatePractice(attemptId: String) = InterstitialPolicySequence(1, "practice-fixture-presentation")
            override suspend fun abandon(sequence: InterstitialPolicySequence): Boolean { abandoned.add(sequence); return true }
        }
        return PracticeOwnerRig(f, policy, LearnInterstitialProcess(scope, access, learn, policy, gateway, producer), bridge, scope, abandoned)
    }

    @Test fun dispatcherBarrierOrdersAbandonmentBeforeNewDurableIdentity(): Unit = runBlocking {
        val f = Fixture()
        val storage = object : PracticeCompletionStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }
        val journal = DurablePracticeCompletions(storage, verifier) { "0123456789abcdef0123456789abcdef" }
        val bridge = PracticeCompletionBridge(f.policy, journal)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, journal.eventDelegate { it in questions() }, bridge,
            journal.newTracker { it in questions() }, PracticeEventClock { 0L }, Dispatchers.Unconfined)
        val original = assertNotNull(journal.next())
        val owner = Any()
        dispatcher.started(original, questions())
        dispatcher.visible(original, owner)
        dispatcher.suspended(original, owner)
        dispatcher.abandoned(original, owner)
        assertTrue(dispatcher.awaitPreviousEvents())
        val next = assertNotNull(journal.next())
        assertNotEquals(original, next)
        scope.cancel()
    }

    @Test fun cutoverReconciliationRejectsUnresolvedPracticeWithoutErasingIt(): Unit = runBlocking {
        val f = Fixture()
        val practiceStorage = object : PracticeCompletionStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }
        val practice = DurablePracticeCompletions(practiceStorage, verifier) { "0123456789abcdef0123456789abcdef" }
        val rewardStorage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val interstitialStorage = object : InterstitialSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val reward = DurableRewardedSequences(rewardStorage) { "0123456789abcdef0123456789abcdef" }
        val interstitial = DurableInterstitialSequences(interstitialStorage) { "0123456789abcdef0123456789abcdef" }
        assertTrue(practice.initializeCleanBaseline(0))
        assertTrue(reward.initializeCleanBaseline(0))
        assertTrue(interstitial.initializeCleanBaseline(0))
        val policy = f.create(practiceAuthority = practice, rewardAuthority = reward, interstitialAuthority = interstitial)
        policy.foregroundChanged(true)
        val bridge = PracticeCompletionBridge(policy, practice)
        val tracking = PolicyRewardedTracking(policy, reward)
        val cutover = AdvertisingCutoverReconciliation(policy, practice, bridge, reward, interstitial) { tracking.recoverDurable() }
        assertTrue(cutover.reconcile())
        val rewardIds = reward.next()
        val rewardSequence = assertNotNull(reward.allocate(rewardIds))
        assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(rewardSequence))
        val interstitialSequence = assertNotNull(interstitial.allocate("lesson-cutover"))
        assertTrue(interstitial.recordNeverInvoked(interstitialSequence))
        val unknownReward = rewardStorage.record
        val pendingInterstitial = interstitialStorage.record
        assertFalse(cutover.reconcile())
        assertEquals(unknownReward, rewardStorage.record)
        assertEquals(pendingInterstitial, interstitialStorage.record)
        assertFalse(reward.recordResolution(rewardIds.copy(eventId = "wrong"), rewardSequence, RewardedSequenceFact.TERMINAL_FAILURE))
        assertTrue(reward.recordResolution(rewardIds, rewardSequence, RewardedSequenceFact.TERMINAL_FAILURE))
        assertTrue(cutover.reconcile())
        assertNull(reward.pending())
        assertNull(interstitial.pending())
        val resolved = assertIs<PolicyCutoverRead.Present>(policy.readCutoverSnapshot()).snapshot
        assertEquals(1L, resolved.rewardWatermark)
        assertEquals(1L, resolved.interstitialWatermark)
        val issued = assertNotNull(practice.next())
        val before = practiceStorage.record
        assertFalse(cutover.reconcile())
        assertEquals(before, practiceStorage.record)
        assertNotNull(issued)
    }

    @Test fun fallbackAttemptDoesNotSuppressDurableRecoveryAndLaterAttempt(): Unit = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val storage = object : PracticeCompletionStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        var verified = false
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = verified
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = true
            override fun authorizationCurrent(candidate: PracticeCompletion) = true
        }
        val journal = DurablePracticeCompletions(storage, verifier) { "0123456789abcdef0123456789abcdef" }
        val policy = f.create(practiceAuthority = journal)
        policy.foregroundChanged(true)
        val bridge = PracticeCompletionBridge(policy, journal)
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, journal.eventDelegate { it in questions() }, bridge,
            journal.newTracker { it in questions() }, PracticeEventClock { now }, Dispatchers.Unconfined)
        val identities = RecoveringPracticeAttemptIdentitySource(dispatcher, bridge, journal)
        val original = assertNotNull(identities.next())
        val owner = Any()
        dispatcher.environmentChanged(true, false)
        dispatcher.started(original, questions())
        dispatcher.visible(original, owner)
        now = 1
        questions().forEach { dispatcher.answered(original, it, owner) }
        now = 60_000
        dispatcher.completed(original, owner)
        assertTrue(dispatcher.awaitPreviousEvents())
        assertNull(identities.next())
        val fallbackOwner = Any()
        dispatcher.started("educational-fallback", questions())
        dispatcher.visible("educational-fallback", fallbackOwner)
        dispatcher.completed("educational-fallback", fallbackOwner)
        assertTrue(dispatcher.awaitPreviousEvents())
        assertTrue(dispatcher.accountingReliable.value)
        assertFalse(journal.noUnresolvedRecords())
        verified = true
        val next = assertNotNull(identities.next())
        assertTrue(bridge.isLatestCounted(original))
        assertNotEquals(original, next)
        dispatcher.started(next, questions())
        dispatcher.visible(next, owner)
        assertTrue(dispatcher.awaitPreviousEvents())
        assertTrue(dispatcher.accountingReliable.value)
        assertFalse(journal.noUnresolvedRecords())
        dispatcher.abandoned(next, owner)
        assertTrue(dispatcher.awaitPreviousEvents())
        assertTrue(journal.noUnresolvedRecords())
        scope.cancel()
    }

    @Test fun unissuedStartCannotConsumeTheActualDurableIdentity(): Unit = runBlocking {
        val f = Fixture()
        val storage = object : PracticeCompletionStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }
        val journal = DurablePracticeCompletions(storage, verifier) { "0123456789abcdef0123456789abcdef" }
        val bridge = PracticeCompletionBridge(f.policy, journal)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, journal.eventDelegate { it in questions() }, bridge,
            journal.newTracker { it in questions() }, PracticeEventClock { 0L }, Dispatchers.Unconfined)
        val issued = assertNotNull(journal.next())
        val owner = Any()
        dispatcher.started("unissued", questions())
        dispatcher.visible("unissued", owner)
        assertTrue(dispatcher.awaitPreviousEvents())
        dispatcher.started(issued, questions())
        dispatcher.visible(issued, owner)
        dispatcher.abandoned(issued, owner)
        assertTrue(dispatcher.awaitPreviousEvents())
        assertTrue(dispatcher.accountingReliable.value)
        assertTrue(journal.noUnresolvedRecords())
        scope.cancel()
    }

    @Test fun practiceJournalDeliversVerifiedOriginalOnlyOnce(): Unit = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val storage = object : PracticeCompletionStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        var expectedAttempt: String? = null
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = candidate.attemptId == expectedAttempt
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = true
            override fun authorizationCurrent(candidate: PracticeCompletion) = true
        }
        val journal = DurablePracticeCompletions(storage, verifier) { "0123456789abcdef0123456789abcdef" }
        val attemptId = assertNotNull(journal.next())
        expectedAttempt = attemptId
        val policy = f.create(practiceAuthority = journal)
        policy.foregroundChanged(true)
        val bridge = PracticeCompletionBridge(policy, journal)
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, journal.eventDelegate { it in questions() }, bridge,
            journal.newTracker { it in questions() }, PracticeEventClock { now }, Dispatchers.Unconfined)
        val owner = Any()
        dispatcher.environmentChanged(true, false)
        dispatcher.started(attemptId, questions())
        dispatcher.visible(attemptId, owner)
        now = 1
        questions().forEach { dispatcher.answered(attemptId, it, owner) }
        now = 60_000
        dispatcher.completed(attemptId, owner)
        assertTrue(bridge.isLatestCounted(attemptId))
        assertEquals(PolicyRecordResult.UNCONFIRMED, bridge.deliverOldest())
        assertEquals(1, policy.snapshot()!!.validActivities)
        scope.cancel()
    }

    @Test fun practiceRecoveryAcknowledgesExactAlreadyConsumedRecordWithoutOpportunity(): Unit = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val storage = object : PracticeCompletionStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = true
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = true
            override fun authorizationCurrent(candidate: PracticeCompletion) = true
        }
        val journal = DurablePracticeCompletions(storage, verifier) { "0123456789abcdef0123456789abcdef" }
        val id = assertNotNull(journal.next())
        val tracker = journal.newTracker { it in questions() }
        val delegate = journal.eventDelegate { it in questions() }
        val owner = Any()
        tracker.environment(0, true, false)
        assertTrue(tracker.started(0, id, questions()))
        delegate.started(id, questions())
        assertTrue(tracker.visible(0, id, owner))
        questions().forEach { assertTrue(tracker.answered(1, id, it, owner)) }
        assertTrue(tracker.completed(60_000, id, owner))
        val record = assertNotNull(journal.oldest())
        val policy = f.create(practiceAuthority = journal)
        policy.foregroundChanged(true)
        assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(record.sequence, record.completion))
        val bridge = PracticeCompletionBridge(policy, journal)
        assertEquals(PolicyRecordResult.DUPLICATE, bridge.deliverOldest(recovery = true))
        assertFalse(bridge.isLatestCounted(id))
        assertTrue(journal.noUnresolvedRecords())
        assertNotNull(journal.next())
    }

    @Test fun previousProcessInterstitialRecoveryKeepsCommittedLimitsAndIsIdempotent(): Unit = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val storage = object : InterstitialSequenceStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val prior = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"; var current = prior
        val owner = object : AdvertisingProcessAuthority {
            override val currentIdentity get() = current
            override fun verifiesPreviousOwner(identity: String) = identity == prior && current != prior
        }
        val journal = DurableInterstitialSequences(storage, owner) { "0123456789abcdef0123456789abcdef" }
        val policy = f.create(authority = journal, interstitialAuthority = journal)
        policy.foregroundChanged(true); f.clock.advance(1_200_000)
        policy.lessonCompleted(CompletionResult.Completed("lesson-owner-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-owner-b", 0))
        val sequence = assertNotNull(journal.allocate("lesson-owner-b"))
        val handle = assertNotNull(policy.openTransition(InterstitialTransition("owner-transition", TransitionKind.LESSON_CONTINUE, "lesson-owner-b")))
        val permit = (policy.commit(handle, sequence) as InterstitialCommitResult.Committed).permit
        assertTrue(journal.prepareInvocation(sequence))
        val snapshot = (policy.readCutoverSnapshot() as PolicyCutoverRead.Present).snapshot
        assertFalse(journal.recordPreviousProcessEnded(snapshot))
        // Simulates OS release after the previous process has ended; Activity recreation alone does not release it.
        assertTrue(f.foundation.fullscreen.release(permit.token))
        current = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val restartedJournal = DurableInterstitialSequences(storage, owner) { error("existing namespace") }
        val restarted = f.create(authority = restartedJournal, interstitialAuthority = restartedJournal)
        assertTrue(restartedJournal.recordPreviousProcessEnded(snapshot))
        assertEquals(PolicyRecordResult.COUNTED, restartedJournal.recoverRecorded(restarted))
        assertNull(restartedJournal.pending())
        assertEquals(PolicyRecordResult.UNCONFIRMED, restartedJournal.recoverRecorded(restarted))
        val after = assertNotNull(restarted.snapshot())
        assertEquals(1, after.sessionCount)
        assertEquals(1, after.dailyCount)
    }

    @Test fun interstitialJournalReconcilesAlreadySettledOriginalSequence(): Unit = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val journalStorage = object : InterstitialSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableInterstitialSequences(journalStorage) { "0123456789abcdef0123456789abcdef" }
        val policy = f.create(authority = journal, interstitialAuthority = journal)
        policy.foregroundChanged(true)
        f.clock.advance(1_200_000)
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-journal-a", 0)))
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-journal-b", 0)))
        val sequence = assertNotNull(journal.allocate("lesson-journal-b"))
        val handle = assertNotNull(policy.openTransition(InterstitialTransition("journal-transition", TransitionKind.LESSON_CONTINUE, "lesson-journal-b")))
        val permit = (policy.commit(handle, sequence) as InterstitialCommitResult.Committed).permit
        assertTrue(journal.prepareInvocation(sequence))
        assertEquals(PolicyRecordResult.UNCONFIRMED, journal.recoverRecorded(policy))
        assertTrue(journal.recordTerminal(sequence))
        assertEquals(PolicyDecision.Eligible, policy.presentationTerminated(permit))
        val restarted = DurableInterstitialSequences(journalStorage) { "0123456789abcdef0123456789abcdef" }
        val recoveredPolicy = f.create(authority = restarted, interstitialAuthority = restarted)
        assertFalse(recoveredPolicy.isResolvedSequence(sequence.copy(number = sequence.number + 1), AccountingRecoveryProof.CONFIRMED_TERMINAL))
        assertFalse(recoveredPolicy.isResolvedSequence(sequence.copy(presentationId = "other-presentation"), AccountingRecoveryProof.CONFIRMED_TERMINAL))
        assertFalse(recoveredPolicy.isResolvedSequence(sequence, AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED))
        assertTrue(recoveredPolicy.isResolvedSequence(sequence, AccountingRecoveryProof.CONFIRMED_TERMINAL))
        assertEquals(PolicyRecordResult.COUNTED, restarted.recoverRecorded(recoveredPolicy))
        assertNull(restarted.pending())
        assertEquals(PolicyRecordResult.UNCONFIRMED, restarted.recoverRecorded(recoveredPolicy))
    }

    @Test fun interstitialRecoveryCannotResolveDifferentSequenceWithSamePresentation(): Unit = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val storage = object : InterstitialSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableInterstitialSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val policy = f.create(authority = journal, interstitialAuthority = journal)
        policy.foregroundChanged(true)
        f.clock.advance(1_200_000)
        policy.lessonCompleted(CompletionResult.Completed("lesson-recovery-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-recovery-b", 0))
        val sequence = assertNotNull(journal.allocate("lesson-recovery-b"))
        val handle = assertNotNull(policy.openTransition(InterstitialTransition("recovery-transition", TransitionKind.LESSON_CONTINUE, "lesson-recovery-b")))
        val permit = (policy.commit(handle, sequence) as InterstitialCommitResult.Committed).permit
        assertTrue(journal.prepareInvocation(sequence))
        assertTrue(journal.recordTerminal(sequence))
        assertTrue(f.foundation.fullscreen.release(permit.token))
        val restarted = f.create(authority = journal, interstitialAuthority = journal)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), restarted.recoverSequencedAccounting(
            sequence.copy(number = sequence.number + 1), AccountingRecoveryProof.CONFIRMED_TERMINAL))
        assertEquals(sequence.presentationId, restarted.snapshot()?.unresolvedPresentation)
        assertEquals(PolicyDecision.Eligible, restarted.recoverSequencedAccounting(sequence, AccountingRecoveryProof.CONFIRMED_TERMINAL))
    }

    @Test fun uncommittedNeverInvokedInterstitialRecoversWithoutCountingPresentation(): Unit = runBlocking {
        val f = Fixture()
        val storage = object : InterstitialSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableInterstitialSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val policy = f.create(authority = journal, interstitialAuthority = journal)
        policy.foregroundChanged(true)
        val before = assertNotNull(policy.snapshot())
        val sequence = assertNotNull(journal.allocate("lesson-never-invoked"))
        assertTrue(journal.recordNeverInvoked(sequence))
        assertEquals(PolicyRecordResult.COUNTED, journal.recoverRecorded(policy))
        assertNull(journal.pending())
        assertEquals(2L, assertNotNull(journal.allocate("lesson-next")).number)
        assertEquals(before.sessionCount, assertNotNull(policy.snapshot()).sessionCount)
        assertEquals(before.dailyCount, assertNotNull(policy.snapshot()).dailyCount)
    }

    @Test fun durableInterstitialFactsPrecedeRollbackAndAcknowledgement(): Unit = runBlocking {
        val calls = mutableListOf<String>()
        val expected = InterstitialPolicySequence(1, "practice-fixture-presentation")
        val producer = object : DurableInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String): InterstitialPolicySequence? = null
            override suspend fun allocatePractice(attemptId: String): InterstitialPolicySequence? = expected
            override suspend fun abandon(sequence: InterstitialPolicySequence): Boolean { calls.add("abandon"); return true }
            override suspend fun prepareInvocation(sequence: InterstitialPolicySequence): Boolean { calls.add("prepare"); return sequence == expected }
            override suspend fun recordNeverInvoked(sequence: InterstitialPolicySequence): Boolean { calls.add("never"); return sequence == expected }
            override suspend fun recordTerminal(sequence: InterstitialPolicySequence): Boolean { calls.add("terminal"); return sequence == expected }
            override suspend fun acknowledge(sequence: InterstitialPolicySequence): Boolean { calls.add("ack"); return sequence == expected }
        }
        val probe = PracticeProbe(LearnInvocation.NEVER_INVOKED)
        val rig = practiceOwnerRig(probe, producerOverride = producer)
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertEquals(listOf("prepare", "never", "ack"), calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        rig.scope.cancel()
    }

    @Test fun practiceVerifiedNeverInvokedRollsBackExactPermit() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.NEVER_INVOKED)
        val rig = practiceOwnerRig(probe)
        val prior = rig.policy.snapshot()!!.sessionCount
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertEquals(1, probe.calls)
        assertEquals(prior, rig.policy.snapshot()!!.sessionCount)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun practiceAmbiguousInvocationRetainsPermitUntilExactTerminal() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.AMBIGUOUS)
        val rig = practiceOwnerRig(probe)
        val pending = rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge)
        yield()
        assertNotNull(probe.terminal)
        assertFalse(pending.isCompleted)
        assertFalse(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel(); yield()
        assertTrue(pending.isCancelled)
        assertFalse(rig.fixture.foundation.fullscreen.isAvailable())
        probe.terminal!!.invoke(); yield()
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        val unrelated = requireNotNull(rig.fixture.foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        probe.terminal!!.invoke(); yield()
        assertFalse(rig.fixture.foundation.fullscreen.isAvailable())
        assertTrue(rig.fixture.foundation.fullscreen.release(unrelated))
    }

    @Test fun invalidatedPracticeRouteDoesNotEndAnInvokedPresentation() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val rig = practiceOwnerRig(probe)
        val lease = LearnRouteLease()
        val pending = rig.owner.continueFromPractice("practice-fixture", lease, rig.bridge)
        yield()
        assertNotNull(probe.terminal)
        lease.invalidate()
        assertFalse(pending.isCompleted)
        assertFalse(rig.fixture.foundation.fullscreen.isAvailable())
        var navigations = 0
        assertFalse(rig.owner.continueNavigationIfIdle { navigations++ })
        assertEquals(0, navigations)
        probe.terminal!!.invoke()
        assertEquals(LearnInterstitialResult.TERMINATED, pending.await())
        assertFalse(lease.isCurrent)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun practiceCancellationBeforeInvocationLeavesGateFree() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val barrier = CompletableDeferred<Unit>()
        val rig = practiceOwnerRig(probe, barrier)
        val pending = rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge)
        yield()
        rig.scope.cancel(); yield()
        assertTrue(pending.isCancelled)
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
    }

    @Test fun cancelledPracticeCommitAbandonsOnlyItsOriginalSequence() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val rig = practiceOwnerRig(probe)
        rig.fixture.entitlementBarrier = CompletableDeferred()
        rig.fixture.barrierAtCall = 2
        val pending = rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge)
        withTimeout(10_000) { rig.fixture.entitlementEntered.await() }
        rig.scope.cancel(); yield()
        assertTrue(pending.isCancelled)
        assertEquals(listOf(InterstitialPolicySequence(1, "practice-fixture-presentation")), rig.abandoned)
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
    }

    @Test fun stalePracticeLeaseCannotInvokeOrSettleTheNewLease() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val barrier = CompletableDeferred<Unit>()
        val rig = practiceOwnerRig(probe, barrier)
        val old = LearnRouteLease()
        val first = rig.owner.continueFromPractice("practice-fixture", old, rig.bridge)
        yield()
        old.invalidate()
        barrier.complete(Unit)
        assertEquals(LearnInterstitialResult.SKIPPED, first.await())
        assertEquals(0, probe.calls)
        yield()
        val newer = LearnRouteLease()
        val second = rig.owner.continueFromPractice("practice-fixture", newer, rig.bridge)
        yield()
        assertEquals(1, probe.calls)
        assertFalse(second.isCompleted)
        assertFalse(old.isCurrent)
        assertTrue(newer.isCurrent)
        probe.terminal!!.invoke()
        assertEquals(LearnInterstitialResult.TERMINATED, second.await())
        rig.scope.cancel()
    }

    @Test fun practiceRevocationDuringCommitPreventsInvocationAndRollsBack() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        var authorized = true
        val rig = practiceOwnerRig(probe, authorized = { authorized })
        rig.fixture.store.afterWrite = { value -> if (value.contains("\"pending\":{")) authorized = false }
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertFalse(authorized)
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun suppressedPracticeOpportunityCannotInvokeGateway(): Unit = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val rig = practiceOwnerRig(probe)
        probe.beforeFinalCheck = { rig.bridge.suppress() }
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertEquals(0, probe.calls)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun practiceGatewayChecksAuthorizationAtTheInvocationBoundary() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        var authorized = true
        val rig = practiceOwnerRig(probe, authorized = { authorized })
        probe.beforeFinalCheck = { authorized = false }
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertEquals(0, probe.calls)
        assertFalse(requireNotNull(probe.capturedCheck).invoke())
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun legacyLearnGatewayCannotImplicitlyInvokePractice() = runBlocking {
        var calls = 0
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = true
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation {
                calls++
                return LearnInvocation.STARTED
            }
        }
        val rig = practiceOwnerRig(gateway)
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertEquals(0, calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(requireNotNull(rig.fixture.store.record).contains("\"presentationWatermark\":0"))
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun practiceUnverifiedAuthorizationCannotInvoke() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val rig = practiceOwnerRig(probe, authorized = { false })
        assertTrue(rig.owner.sharesFullscreenGate(rig.fixture.foundation.fullscreen))
        assertFalse(rig.owner.sharesFullscreenGate(FullscreenGate()))
        assertFalse(commitPracticeNavigation(rig.owner, FullscreenGate()) { fail("mismatched gate") })
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun unavailablePracticeAdAllowsNavigationWithoutLoadingOrInvocation() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED).also { it.available = false }
        val rig = practiceOwnerRig(probe)
        assertEquals(LearnInterstitialResult.SKIPPED,
            rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge).await())
        var navigations = 0
        assertTrue(rig.owner.continueNavigationIfIdle { navigations++ })
        assertEquals(1, navigations)
        assertEquals(0, probe.calls)
        rig.scope.cancel()
    }

    @Test fun practiceDoesNotQueueAnAdThatBecomesReadyAfterTheTap() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED).also { it.available = false }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val rig = practiceOwnerRig(probe, ownerScope = scope)
        val result = rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge)
        probe.available = true
        yield()
        assertEquals(LearnInterstitialResult.SKIPPED, result.await())
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        rig.scope.cancel()
    }

    @Test fun practiceDoesNotQueueAnActivityCountedAfterTheTap() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val rig = practiceOwnerRig(probe, ownerScope = scope)
        val second = PendingPracticeCompletion(PracticeSequence(2, "later"), attempt("later", questions(9)))
        val bridge = PracticeCompletionBridge(rig.policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = second
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = true
            override suspend fun stillAuthorized(record: PendingPracticeCompletion) = true
            override fun authorizationCurrent(record: PendingPracticeCompletion) = true
        })
        val result = rig.owner.continueFromPractice("later", LearnRouteLease(), bridge)
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        yield()
        assertEquals(LearnInterstitialResult.SKIPPED, result.await())
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        rig.scope.cancel()
    }

    @Test fun practiceDoesNotSubstituteAnAdLoadedAfterTheTap() = runBlocking {
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val rig = practiceOwnerRig(probe, ownerScope = scope)
        val result = rig.owner.continueFromPractice("practice-fixture", LearnRouteLease(), rig.bridge)
        probe.readyToken = Any()
        yield()
        assertEquals(LearnInterstitialResult.SKIPPED, result.await())
        assertEquals(0, probe.calls)
        assertNull(rig.policy.snapshot()!!.unresolvedPresentation)
        assertTrue(rig.fixture.foundation.fullscreen.isAvailable())
        rig.scope.cancel()
    }

    @Test fun practiceBridgeRetainsExactRecordAfterUncertainAcknowledgement() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { sequence, _ ->
            sequence.attemptId == "bridge-${sequence.number}"
        })
        policy.foregroundChanged(true)
        val first = PendingPracticeCompletion(PracticeSequence(1, "bridge-1"), attempt("bridge-1"))
        val second = PendingPracticeCompletion(PracticeSequence(2, "bridge-2"), attempt("bridge-2", questions(9)))
        val pending = mutableListOf(first, second)
        var acknowledge = false
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = pending.firstOrNull()
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                if (!acknowledge || pending.firstOrNull() != record) return false
                pending.removeAt(0)
                return true
            }
        })
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        assertEquals(first, pending.first())
        assertFalse(bridge.isLatestCounted("bridge-1"))
        acknowledge = true
        assertEquals(PolicyRecordResult.DUPLICATE, bridge.deliverOldest())
        assertFalse(bridge.isLatestCounted("bridge-1"))
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertTrue(bridge.isLatestCounted("bridge-2"))
        assertEquals(2, policy.snapshot()!!.validActivities)
    }

    @Test fun ambiguousPracticeWriteRetriesOriginalSequenceAfterRestart() = runBlocking {
        val f = Fixture()
        val authority = PracticeSequenceAuthority { sequence, _ -> sequence == PracticeSequence(1, "ambiguous-practice") }
        val policy = f.create(practiceAuthority = authority)
        policy.foregroundChanged(true)
        val original = PendingPracticeCompletion(PracticeSequence(1, "ambiguous-practice"), attempt("ambiguous-practice"))
        var pending: PendingPracticeCompletion? = original
        var acknowledgements = 0
        val producer = object : PracticeCompletionProducer {
            override suspend fun oldest() = pending
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                if (pending != record) return false
                acknowledgements++
                pending = null
                return true
            }
        }
        f.store.ambiguous = true
        assertEquals(PolicyRecordResult.BLOCKED, PracticeCompletionBridge(policy, producer).deliverOldest())
        assertEquals(original, pending)
        assertEquals(0, acknowledgements)
        val recoveredStorage = Store().also { it.record = f.store.record }
        val recoveredPolicy = f.create(backing = recoveredStorage, practiceAuthority = authority)
        recoveredPolicy.foregroundChanged(true)
        val recoveredBridge = PracticeCompletionBridge(recoveredPolicy, producer)
        assertEquals(PolicyRecordResult.DUPLICATE, recoveredBridge.deliverOldest())
        assertEquals(1, acknowledgements)
        assertNull(pending)
        assertFalse(recoveredBridge.isLatestCounted("ambiguous-practice"))
        assertEquals(1, recoveredPolicy.snapshot()!!.validActivities)
    }

    @Test fun practiceBridgeDoesNotSkipGapOrReplacePendingRecord() = runBlocking {
        val f = Fixture()
        val authority = PracticeSequenceAuthority { sequence, _ -> sequence.attemptId == "gap-${sequence.number}" }
        val policy = f.create(practiceAuthority = authority)
        policy.foregroundChanged(true)
        val first = PendingPracticeCompletion(PracticeSequence(1, "gap-1"), attempt("gap-1"))
        val second = PendingPracticeCompletion(PracticeSequence(2, "gap-2"), attempt("gap-2", questions(9)))
        val pending = mutableListOf(second)
        val acknowledged = mutableListOf<PendingPracticeCompletion>()
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = pending.firstOrNull()
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                if (pending.firstOrNull() != record) return false
                acknowledged.add(record)
                pending.removeAt(0)
                return true
            }
        })
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        assertEquals(listOf(second), pending)
        assertTrue(acknowledged.isEmpty())
        pending.add(0, first)
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertEquals(listOf(first, second), acknowledged)
        assertEquals(2, policy.snapshot()!!.validActivities)
    }

    @Test fun practiceAbandonmentRequiresProofAndPreservesOrderedDelivery() = runBlocking {
        val f = Fixture()
        var proof = false
        val first = PracticeSequence(1, "abandoned-original")
        val second = PendingPracticeCompletion(PracticeSequence(2, "completed-original"), attempt("completed-original"))
        val authority = PracticeSequenceAuthority { sequence, disposition ->
            when (disposition) {
                PracticeSequenceDisposition.ABANDONED -> proof && sequence == first
                PracticeSequenceDisposition.COMPLETED -> sequence == second.sequence
            }
        }
        val policy = f.create(practiceAuthority = authority)
        policy.foregroundChanged(true)
        var pendingAbandonment = true
        var pendingCompletion = true
        var allowAbandonmentAck = false
        val producer = object : PracticeCompletionProducer {
            override suspend fun oldest() = second.takeIf { !pendingAbandonment && pendingCompletion }
            override suspend fun oldestAbandonment() = first.takeIf { pendingAbandonment }
            override suspend fun acknowledgeAbandonment(sequence: PracticeSequence, result: PolicyRecordResult): Boolean {
                if (!allowAbandonmentAck || !pendingAbandonment || sequence != first) return false
                pendingAbandonment = false
                return true
            }
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                if (!pendingCompletion || record != second) return false
                pendingCompletion = false
                return true
            }
        }
        val bridge = PracticeCompletionBridge(policy, producer)
        assertEquals(PolicyRecordResult.UNCONFIRMED, bridge.deliverOldest())
        assertEquals(PolicyRecordResult.BLOCKED, bridge.abandonOldest())
        assertTrue(pendingAbandonment)
        proof = true
        assertEquals(PolicyRecordResult.BLOCKED, bridge.abandonOldest())
        assertTrue(pendingAbandonment)
        allowAbandonmentAck = true
        assertEquals(PolicyRecordResult.DUPLICATE, bridge.abandonOldest())
        assertFalse(pendingAbandonment)
        assertEquals(0, policy.snapshot()!!.validActivities)
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertEquals(1, policy.snapshot()!!.validActivities)
    }

    @Test fun sequencedPracticeBridgeCountsRepeatedQuestionSets() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { sequence, _ -> sequence.attemptId == "cool-${sequence.number}" })
        policy.foregroundChanged(true)
        val q = questions()
        val records = mutableListOf(
            PendingPracticeCompletion(PracticeSequence(1, "cool-1"), attempt("cool-1", q)),
            PendingPracticeCompletion(PracticeSequence(2, "cool-2"), attempt("cool-2", q.reversed())),
            PendingPracticeCompletion(PracticeSequence(3, "cool-3"), attempt("cool-3", q.reversed()))
        )
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = records.firstOrNull()
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                if (records.firstOrNull() != record) return false
                records.removeAt(0)
                return true
            }
        })
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        f.clock.advance(1_799_999)
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertTrue(bridge.isLatestCounted("cool-2"))
        f.clock.advance(1)
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertEquals(3, policy.snapshot()!!.validActivities)
        assertTrue(bridge.isLatestCounted("cool-3"))
    }

    @Test fun practiceBridgeRejectsMismatchedOriginalAndDoesNotAdvance() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        val record = PendingPracticeCompletion(PracticeSequence(1, "original"), attempt("replacement"))
        var acknowledged = false
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = record
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                acknowledged = true
                return true
            }
        })
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        assertFalse(acknowledged)
        assertFalse(bridge.isLatestCounted("original"))
    }

    @Test fun practiceBridgeRechecksAuthorizationAndPreservesEmptyPollOpportunity() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        val record = PendingPracticeCompletion(PracticeSequence(1, "practice-check"), attempt("practice-check"))
        var current: PendingPracticeCompletion? = record
        var authorized = true
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = current
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                current = null
                return true
            }
            override suspend fun stillAuthorized(record: PendingPracticeCompletion) = authorized
            override fun authorizationCurrent(record: PendingPracticeCompletion) = authorized
            override suspend fun noUnresolvedRecords() = current == null
        })
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertTrue(bridge.isCurrentlyAuthorized("practice-check"))
        authorized = false
        assertFalse(bridge.isCurrentlyAuthorized("practice-check"))
        assertEquals(PolicyRecordResult.UNCONFIRMED, bridge.deliverOldest())
        assertTrue(bridge.isLatestCounted("practice-check"))
        assertFalse(bridge.isCurrentlyAuthorized("practice-check"))
    }

    @Test fun exactDuplicateDoesNotRecreateConsumedPracticeOpportunity() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        val record = PendingPracticeCompletion(PracticeSequence(1, "repeat"), attempt("repeat"))
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = record
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = true
        })
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("repeat", TransitionKind.PRACTICE_RESULTS_BACK, "repeat")))
        policy.closeTransition(handle)
        assertEquals(PolicyRecordResult.DUPLICATE, bridge.deliverOldest())
        assertTrue(bridge.isLatestCounted("repeat"))
        assertNull(policy.openTransition(InterstitialTransition("repeat", TransitionKind.PRACTICE_RESULTS_BACK, "repeat")))
        assertEquals(1, policy.snapshot()!!.validActivities)
    }

    @Test fun pendingAbandonmentSuppressesEarlierCountedOpportunity() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        val first = PendingPracticeCompletion(PracticeSequence(1, "first"), attempt("first"))
        var pendingCompletion: PendingPracticeCompletion? = first
        var pendingAbandonment: PracticeSequence? = null
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = pendingCompletion
            override suspend fun oldestAbandonment() = pendingAbandonment
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                pendingCompletion = null
                return true
            }
        })
        assertEquals(PolicyRecordResult.COUNTED, bridge.deliverOldest())
        assertTrue(bridge.isLatestCounted("first"))
        pendingAbandonment = PracticeSequence(2, "second")
        assertEquals(PolicyRecordResult.UNCONFIRMED, bridge.deliverOldest())
        assertFalse(bridge.isLatestCounted("first"))
    }

    @Test fun practiceDispatcherOrdersEventsAndSuppressesOnShutdown() = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        val record = PendingPracticeCompletion(PracticeSequence(1, "practice-events"), attempt("practice-events"))
        var pending: PendingPracticeCompletion? = null
        val bridge = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = pending
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                pending = null
                return true
            }
        })
        val observed = mutableListOf<String>()
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) { observed.add("start:$attemptId") }
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) { observed.add("restore:$attemptId") }
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) { observed.add("answer:$questionId") }
            override fun completed(attemptId: String, screenOwner: Any) { observed.add("complete:$attemptId"); pending = record }
            override fun abandoned(attemptId: String, screenOwner: Any) { observed.add("abandon:$attemptId") }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, consumerDispatcher = Dispatchers.Unconfined)
        dispatcher.started("practice-events", questions())
        val eventOwner = Any()
        dispatcher.answered("practice-events", "q1", eventOwner)
        dispatcher.completed("practice-events", eventOwner)
        yield()
        assertEquals(listOf("start:practice-events", "answer:q1", "complete:practice-events"), observed)
        assertTrue(bridge.isLatestCounted("practice-events"))
        scope.cancel(); yield()
        assertFalse(bridge.isLatestCounted("practice-events"))
    }

    @Test fun dispatcherAcceptsNewAttemptAfterAuthorizedAbandonment() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val candidates = mutableListOf<PracticeCompletion>()
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { candidates.add(it) })
        val observed = mutableListOf<String>()
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) { observed.add("start:$attemptId") }
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) { observed.add("complete:$attemptId") }
            override fun abandoned(attemptId: String, screenOwner: Any) { observed.add("abandon:$attemptId") }
        }
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { now }, Dispatchers.Unconfined)
        val old = Any(); val next = Any()
        dispatcher.environmentChanged(true, false)
        dispatcher.started("old", questions())
        dispatcher.visible("old", old)
        dispatcher.suspended("old", old)
        dispatcher.abandoned("old", old)
        dispatcher.started("new", questions())
        dispatcher.visible("new", next)
        now = 1
        questions().forEach { dispatcher.answered("new", it, next) }
        now = 60_000
        dispatcher.completed("new", next)
        assertEquals(listOf("start:old", "abandon:old", "start:new", "complete:new"), observed)
        assertEquals("new", candidates.single().attemptId)
        scope.cancel()
    }

    @Test fun practiceDispatcherCapturesTimeAtSubmissionEvenWhenConsumerRunsLater() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val candidates = mutableListOf<PracticeCompletion>()
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { candidates.add(it) })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        var now = 0L
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { now },
            coroutineContext[ContinuationInterceptor] as CoroutineDispatcher)
        dispatcher.environmentChanged(foreground = true, fullscreen = false)
        dispatcher.started("timed", questions())
        val screen = Any()
        dispatcher.visible("timed", screen)
        now = 1
        questions().forEach { dispatcher.answered("timed", it, screen) }
        now = 60_000
        dispatcher.completed("timed", screen)
        now = 1_000_000
        assertTrue(candidates.isEmpty())
        yield()
        assertEquals(60_000L, candidates.single().activeMillis)
        assertFalse(candidates.single().confirmed)
        scope.cancel()
    }

    @Test fun ambiguousCandidateWriteStopsDispatcherWithoutLosingOriginal() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        var fail = true
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { if (fail) error("write") })
        var completedEvents = 0
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) { completedEvents++ }
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { now }, Dispatchers.Unconfined)
        val screen = Any()
        dispatcher.environmentChanged(foreground = true, fullscreen = false)
        dispatcher.started("ambiguous-candidate", questions())
        dispatcher.visible("ambiguous-candidate", screen)
        now = 1
        questions().forEach { dispatcher.answered("ambiguous-candidate", it, screen) }
        now = 60_000
        dispatcher.completed("ambiguous-candidate", screen)
        dispatcher.awaitStopped()
        assertFalse(dispatcher.accountingReliable.value)
        assertEquals("ambiguous-candidate", tracker.pending()?.attemptId)
        assertEquals(0, completedEvents)
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        fail = false
        assertTrue(tracker.retryPending())
        assertNull(tracker.pending())
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        scope.cancel()
    }

    @Test fun invalidPracticeClockStopsAccountingWithoutThrowingIntoUi() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val tracker = PracticeAttemptTracker({ true }, PracticeCandidateSink { })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { -1 }, Dispatchers.Unconfined)
        dispatcher.started("bad-clock", questions())
        dispatcher.awaitStopped()
        assertFalse(dispatcher.accountingReliable.value)
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        scope.cancel()
    }

    @Test fun practiceEventOverflowSuppressesAccounting() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        var delivered = 0
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) { delivered++ }
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        val scope = CoroutineScope(coroutineContext + SupervisorJob())
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge,
            consumerDispatcher = coroutineContext[ContinuationInterceptor] as CoroutineDispatcher)
        repeat(65) { dispatcher.started("attempt-$it", questions()) }
        assertFalse(dispatcher.accountingReliable.value)
        dispatcher.awaitStopped()
        assertEquals(0, delivered)
        assertEquals(PolicyRecordResult.BLOCKED, bridge.deliverOldest())
        scope.cancel()
    }

    @Test fun dispatcherDoesNotForwardRetiredScreenAnswersOrCompletion() = runBlocking {
        val f = Fixture()
        val bridge = PracticeCompletionBridge(f.policy, object : PracticeCompletionProducer {
            override suspend fun oldest(): PendingPracticeCompletion? = null
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = false
        })
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { })
        var answers = 0
        var completions = 0
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) { answers++ }
            override fun completed(attemptId: String, screenOwner: Any) { completions++ }
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { now }, Dispatchers.Unconfined)
        val old = Any()
        val current = Any()
        dispatcher.environmentChanged(foreground = true, fullscreen = false)
        dispatcher.started("screen-owner", questions())
        dispatcher.visible("screen-owner", old)
        now = 1
        dispatcher.suspended("screen-owner", old)
        now = 2
        dispatcher.visible("screen-owner", current)
        now = 3
        dispatcher.answered("screen-owner", "q1", old)
        dispatcher.completed("screen-owner", old)
        assertEquals(0, answers)
        assertEquals(0, completions)
        questions().forEach { dispatcher.answered("screen-owner", it, current) }
        now = 60_002
        dispatcher.completed("screen-owner", current)
        yield()
        assertEquals(8, answers)
        assertEquals(1, completions)
        scope.cancel()
    }

    @Test fun practiceTimedCandidateFlowsThroughVerifiedProducerOnce() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        var pending: PendingPracticeCompletion? = null
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { sequence, disposition ->
            disposition == PracticeSequenceDisposition.COMPLETED && pending?.sequence == sequence
        }, interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        f.clock.advance(1_200_000)
        policy.lessonCompleted(CompletionResult.Completed("lesson-before-timed", 0))
        val producer = object : PracticeCompletionProducer {
            override suspend fun oldest() = pending
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean {
                if (pending != record) return false
                pending = null
                return true
            }
            override suspend fun stillAuthorized(record: PendingPracticeCompletion) = true
            override fun authorizationCurrent(record: PendingPracticeCompletion) = true
        }
        val bridge = PracticeCompletionBridge(policy, producer)
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { candidate ->
            // Test-only producer: its fake durable authority binds the exact original candidate.
            if (pending == null) pending = PendingPracticeCompletion(PracticeSequence(1, candidate.attemptId),
                candidate.copy(confirmed = true))
        })
        val delegate = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) = Unit
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) = Unit
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        var now = 0L
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val dispatcher = PracticeAttemptDispatcher(scope, delegate, bridge, tracker, PracticeEventClock { now }, Dispatchers.Unconfined)
        dispatcher.environmentChanged(foreground = true, fullscreen = false)
        dispatcher.started("timed-delivery", questions())
        val screen = Any()
        dispatcher.visible("timed-delivery", screen)
        now = 1
        questions().forEach { dispatcher.answered("timed-delivery", it, screen) }
        now = 60_000
        dispatcher.completed("timed-delivery", screen)
        yield()
        assertEquals(2, policy.snapshot()!!.validActivities)
        assertTrue(bridge.isLatestCounted("timed-delivery"))
        val access = LessonAccessService(FakeContentRepository(), MonetizationRepository(FakeContentRepository(),
            object : MonetizationStorage {
                override fun read(): String? = null
                override fun write(record: String) = Unit
            }))
        val learn = LearnCompletionBridge(access, policy, scope)
        val probe = PracticeProbe(LearnInvocation.STARTED)
        val presentationProducer = object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String): InterstitialPolicySequence? = null
            override suspend fun allocatePractice(attemptId: String) = InterstitialPolicySequence(1, "timed-presentation")
            override suspend fun abandon(sequence: InterstitialPolicySequence) = true
        }
        val owner = LearnInterstitialProcess(scope, access, learn, policy, probe, presentationProducer)
        val presentation = owner.continueFromPractice("timed-delivery", LearnRouteLease(), bridge)
        yield()
        assertNotNull(probe.terminal)
        assertFalse(presentation.isCompleted)
        assertFalse(requireNotNull(probe.capturedCheck).invoke())
        probe.terminal!!.invoke()
        assertEquals(LearnInterstitialResult.TERMINATED, presentation.await())
        assertNull(policy.snapshot()!!.unresolvedPresentation)
        dispatcher.completed("timed-delivery", screen)
        yield()
        assertEquals(0, policy.snapshot()!!.validActivities)
        assertTrue(bridge.isLatestCounted("timed-delivery"))
        assertEquals(LearnInterstitialResult.SKIPPED,
            owner.continueFromPractice("timed-delivery", LearnRouteLease(), bridge).await())
        assertEquals(1, probe.calls)
        scope.cancel()
    }

    @Test fun practiceUsesSharedOwnerAndExactTerminal() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true },
            interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        f.clock.advance(1_200_000)
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-practice-before", 0)))
        val record = PendingPracticeCompletion(PracticeSequence(1, "practice-owner"), attempt("practice-owner"))
        val practice = PracticeCompletionBridge(policy, object : PracticeCompletionProducer {
            override suspend fun oldest() = record
            override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult) = true
            override suspend fun stillAuthorized(record: PendingPracticeCompletion) = true
            override fun authorizationCurrent(record: PendingPracticeCompletion) = true
        })
        assertEquals(PolicyRecordResult.COUNTED, practice.deliverOldest())
        val content = FakeContentRepository()
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val learn = LearnCompletionBridge(access, policy, scope)
        var terminal: (() -> Unit)? = null
        val gateway = object : LearnInterstitialGateway {
            private val readyToken = Any()
            override fun ready() = true
            override fun supportsPractice() = true
            override fun practiceReadyToken(): Any = readyToken
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminalCallback: () -> Unit): LearnInvocation {
                terminal = terminalCallback
                return LearnInvocation.STARTED
            }
            override fun invokePracticeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
                current: () -> Boolean, terminal: () -> Unit): LearnInvocation =
                if (readyToken === this.readyToken && current()) invokeIfCurrent(permit, lease, terminal) else LearnInvocation.NEVER_INVOKED
        }
        val producer = object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String): InterstitialPolicySequence? = null
            override suspend fun allocatePractice(attemptId: String) = InterstitialPolicySequence(1, "practice-presentation")
            override suspend fun abandon(sequence: InterstitialPolicySequence) = true
        }
        val owner = LearnInterstitialProcess(scope, access, learn, policy, gateway, producer)
        val result = owner.continueFromPractice("practice-owner", LearnRouteLease(), practice)
        yield()
        assertNotNull(terminal)
        assertFalse(result.isCompleted)
        assertEquals(LearnInterstitialResult.BUSY,
            owner.continueFromPractice("practice-owner", LearnRouteLease(), practice).await())
        assertEquals(LearnInterstitialResult.BUSY, owner.continueFrom("lesson-other", null, LearnRouteLease()).await())
        assertFalse(owner.continueNavigationIfIdle { fail("navigation through fullscreen") })
        terminal!!.invoke(); terminal!!.invoke()
        assertEquals(LearnInterstitialResult.TERMINATED, result.await())
        assertTrue(f.foundation.fullscreen.isAvailable())
        scope.cancel()
    }

    @Test fun confirmedLessonBridgeAccountsOnlyActiveCanonicalSession() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val lesson = Lesson("lesson-bridge", "topic-bridge", "Bridge", 1, 10, "bridge.md")
        val content = FakeContentRepository(lessonMap = mapOf(lesson.id to lesson))
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val session = (LessonRouteAuthorizer(access).request(lesson.id) as LessonRouteResult.Opened).session
        val process = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = LearnCompletionBridge(access, f.policy, process)
        bridge.submit(session, CompletionResult.Completed(lesson.id, 10))
        bridge.submit(session, CompletionResult.Completed(lesson.id, 10))
        assertTrue(bridge.awaitPreviousEvents())
        assertEquals(1, f.policy.snapshot()!!.validActivities)
        access.close()
        bridge.submit(session, CompletionResult.Completed("lesson-another", 10))
        yield()
        assertEquals(1, f.policy.snapshot()!!.validActivities)
        process.cancel()
        assertFalse(bridge.accountingReliable.value)
        assertFalse(bridge.awaitPreviousEvents())
        val stoppedScope = CoroutineScope(Job().also { it.cancel() } + Dispatchers.Unconfined)
        val stoppedBridge = LearnCompletionBridge(access, f.policy, stoppedScope)
        assertFalse(stoppedBridge.accountingReliable.value)
    }

    @Test fun learnInterstitialWaitsForTerminalAndDoesNotRetainStaleNavigation() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-before-owner", 0)))
        val lesson = Lesson("lesson-owner", "topic-owner", "Owner", 1, 10, "owner.md")
        val content = FakeContentRepository(lessonMap = mapOf(lesson.id to lesson))
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val session = (LessonRouteAuthorizer(access).request(lesson.id) as LessonRouteResult.Opened).session
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = LearnCompletionBridge(access, policy, scope)
        bridge.submit(session, CompletionResult.Completed(lesson.id, 10)); yield()
        var callback: (() -> Unit)? = null
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = true
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation {
                assertTrue(lease.isCurrent)
                callback = terminal
                return LearnInvocation.STARTED
            }
        }
        val producer = object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String) = InterstitialPolicySequence(1, "owner-presentation")
            override suspend fun abandon(sequence: InterstitialPolicySequence) = true
        }
        val owner = LearnInterstitialProcess(scope, access, bridge, policy, gateway, producer)
        val otherFullscreen = requireNotNull(f.foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        assertFalse(owner.canContinueNavigation())
        var navigations = 0
        assertFalse(owner.continueNavigationIfIdle { navigations++ })
        assertEquals(0, navigations)
        assertTrue(f.foundation.fullscreen.release(otherFullscreen))
        assertTrue(owner.canContinueNavigation())
        assertTrue(owner.continueNavigationIfIdle { navigations++ })
        assertEquals(1, navigations)
        val lease = LearnRouteLease()
        val result = owner.continueFrom(lesson.id, null, lease)
        yield()
        assertNotNull(callback)
        assertFalse(f.foundation.fullscreen.isAvailable())
        assertFalse(result.isCompleted)
        val concurrent = owner.continueFrom(lesson.id, null, LearnRouteLease())
        assertEquals(LearnInterstitialResult.BUSY, concurrent.await())
        lease.invalidate()
        callback!!.invoke(); callback!!.invoke()
        assertEquals(LearnInterstitialResult.TERMINATED, result.await())
        assertFalse(lease.isCurrent)
        assertNull(policy.snapshot()!!.unresolvedPresentation)
        assertTrue(f.foundation.fullscreen.isAvailable())
        scope.cancel()
    }

    @Test fun cancelledInterstitialOwnerStillSettlesExactPermitOnRealTerminal() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-before-cancel", 0))
        val lesson = Lesson("lesson-cancel-owner", "topic-cancel", "Cancel", 1, 10, "cancel.md")
        val content = FakeContentRepository(lessonMap = mapOf(lesson.id to lesson))
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val session = (LessonRouteAuthorizer(access).request(lesson.id) as LessonRouteResult.Opened).session
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = LearnCompletionBridge(access, policy, scope)
        bridge.submit(session, CompletionResult.Completed(lesson.id, 10)); yield()
        var terminal: (() -> Unit)? = null
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = true
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminalCallback: () -> Unit): LearnInvocation {
                terminal = terminalCallback
                return LearnInvocation.STARTED
            }
        }
        val producer = object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String) = InterstitialPolicySequence(1, "cancel-owner-p")
            override suspend fun abandon(sequence: InterstitialPolicySequence) = true
        }
        val owner = LearnInterstitialProcess(scope, access, bridge, policy, gateway, producer)
        val result = owner.continueFrom(lesson.id, null, LearnRouteLease())
        yield(); assertNotNull(terminal)
        scope.cancel(); yield()
        assertTrue(result.isCancelled)
        assertFalse(f.foundation.fullscreen.isAvailable())
        assertEquals("cancel-owner-p", policy.snapshot()!!.unresolvedPresentation)
        assertEquals(LearnInterstitialResult.BUSY, owner.continueFrom(lesson.id, null, LearnRouteLease()).await())
        terminal!!.invoke(); terminal!!.invoke(); yield()
        assertTrue(f.foundation.fullscreen.isAvailable())
        assertNull(policy.snapshot()!!.unresolvedPresentation)
    }

    @Test fun cancellationAfterAllocationAbandonsOnlyProvenUncommittedSequence() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-before-allocation", 0))
        val lesson = Lesson("lesson-allocation", "topic-allocation", "Allocation", 1, 10, "allocation.md")
        val content = FakeContentRepository(lessonMap = mapOf(lesson.id to lesson))
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val session = (LessonRouteAuthorizer(access).request(lesson.id) as LessonRouteResult.Opened).session
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = LearnCompletionBridge(access, policy, scope)
        bridge.submit(session, CompletionResult.Completed(lesson.id, 10)); yield()
        var abandoned: InterstitialPolicySequence? = null
        val producer = object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String) = InterstitialPolicySequence(1, "allocation-p")
            override suspend fun abandon(sequence: InterstitialPolicySequence): Boolean { abandoned = sequence; return true }
        }
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = true
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation =
                error("Must not invoke")
        }
        f.entitlementBarrier = CompletableDeferred(); f.barrierAtCall = 2
        val owner = LearnInterstitialProcess(scope, access, bridge, policy, gateway, producer)
        val result = owner.continueFrom(lesson.id, null, LearnRouteLease())
        withTimeout(10_000) { f.entitlementEntered.await() }
        scope.cancel(); yield()
        assertTrue(result.isCancelled)
        assertEquals(InterstitialPolicySequence(1, "allocation-p"), abandoned)
        assertNull(policy.snapshot()!!.unresolvedPresentation)
        assertTrue(requireNotNull(f.store.record).contains("\"presentationWatermark\":1"))
        assertTrue(f.foundation.fullscreen.isAvailable())
    }

    @Test fun ambiguousCommitKeepsOriginalSequenceForRecoveryWithoutAbandonment() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-before-ambiguous", 0))
        val lesson = Lesson("lesson-ambiguous-owner", "topic-ambiguous", "Ambiguous", 1, 10, "ambiguous.md")
        val content = FakeContentRepository(lessonMap = mapOf(lesson.id to lesson))
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val access = LessonAccessService(content, MonetizationRepository(content, storage))
        val session = (LessonRouteAuthorizer(access).request(lesson.id) as LessonRouteResult.Opened).session
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val bridge = LearnCompletionBridge(access, policy, scope)
        bridge.submit(session, CompletionResult.Completed(lesson.id, 10)); yield()
        var abandoned = false
        val producer = object : LearnInterstitialSequenceProducer {
            override suspend fun allocate(lessonId: String): InterstitialPolicySequence {
                f.store.ambiguous = true
                return InterstitialPolicySequence(1, "ambiguous-owner-p")
            }
            override suspend fun abandon(sequence: InterstitialPolicySequence): Boolean { abandoned = true; return true }
        }
        val gateway = object : LearnInterstitialGateway {
            override fun ready() = true
            override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation =
                error("Must not invoke")
        }
        val owner = LearnInterstitialProcess(scope, access, bridge, policy, gateway, producer)
        assertEquals(LearnInterstitialResult.SKIPPED, owner.continueFrom(lesson.id, null, LearnRouteLease()).await())
        assertFalse(abandoned)
        assertTrue(f.foundation.fullscreen.isAvailable())
        val restored = Store().also { it.record = f.store.record }
        val restarted = f.create(backing = restored)
        assertEquals("ambiguous-owner-p", restarted.snapshot()!!.unresolvedPresentation)
        assertTrue(requireNotNull(restored.record).contains("\"presentationWatermark\":1"))
        scope.cancel()
    }

    @Test fun orderedPracticeSequencesSurviveLifetimeThresholdAndRejectGaps() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val authority = PracticeSequenceAuthority { sequence, _ -> sequence.attemptId == "seq-${sequence.number}" }
        val policy = f.create(practiceAuthority = authority); policy.foregroundChanged(true)
        for (number in 1L..4097L) {
            val id = "seq-$number"
            assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(PracticeSequence(number, id), attempt(id)))
            f.clock.advance(1_800_000)
        }
        assertTrue(requireNotNull(f.store.record).length < 10_000)
        assertEquals(PolicyRecordResult.BLOCKED, policy.practiceCompleted(PracticeSequence(4099, "seq-4099"), attempt("seq-4099")))
        assertEquals(PolicyRecordResult.COUNTED, policy.abandonPracticeSequence(PracticeSequence(4098, "seq-4098")))
        assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(PracticeSequence(4099, "seq-4099"), attempt("seq-4099")))
        assertEquals(PolicyRecordResult.BLOCKED, policy.practiceCompleted(PracticeSequence(1, "seq-1"), attempt("seq-1")))
        assertEquals(PolicyRecordResult.BLOCKED, policy.practiceCompleted(attempt("unsequenced-after-migration")))
        val restarted = f.create(practiceAuthority = authority); restarted.foregroundChanged(true)
        assertEquals(PolicyRecordResult.DUPLICATE, restarted.practiceCompleted(PracticeSequence(4099, "seq-4099"), attempt("seq-4099")))
        assertEquals(PolicyRecordResult.BLOCKED, restarted.practiceCompleted(PracticeSequence(4100, "wrong"), attempt("wrong")))
    }

    @Test fun orderedRewardedSequencesRetainOriginalIdentityAndRecoverPending() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val authority = RewardedSequenceAuthority { sequence, _ -> sequence.presentationId == "reward-seq-${sequence.number}" }
        val policy = f.create(rewardAuthority = authority); policy.foregroundChanged(true)
        for (number in 1L..4097L) {
            val sequence = RewardedPolicySequence(number, "reward-seq-$number")
            assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(sequence))
            assertEquals(PolicyRecordResult.COUNTED, policy.resolveRewardedSequence(sequence, RewardedSequenceFact.TERMINAL_FAILURE))
        }
        assertTrue(requireNotNull(f.store.record).length < 10_000)
        assertEquals(PolicyRecordResult.BLOCKED, policy.resolveRewardedSequence(RewardedPolicySequence(1, "reward-seq-1"), RewardedSequenceFact.TERMINAL_FAILURE))
        assertEquals(PolicyRecordResult.BLOCKED, policy.rewardedPresentationStarted(RewardedPolicySequence(4099, "reward-seq-4099")))
        val pending = RewardedPolicySequence(4098, "reward-seq-4098")
        assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(pending))
        val recreated = f.create(rewardAuthority = authority); recreated.foregroundChanged(true)
        assertEquals(1, recreated.snapshot()!!.unresolvedRewarded)
        assertEquals(PolicyRecordResult.BLOCKED, recreated.resolveRewardedSequence(RewardedPolicySequence(4098, "wrong"), RewardedSequenceFact.DISMISSED))
        assertEquals(PolicyRecordResult.COUNTED, recreated.resolveRewardedSequence(pending, RewardedSequenceFact.DISMISSED))
        assertEquals(PolicyRecordResult.DUPLICATE, recreated.resolveRewardedSequence(pending, RewardedSequenceFact.DISMISSED))
        assertEquals(0, recreated.snapshot()!!.unresolvedRewarded)
    }

    @Test fun orderedInterstitialSequencesSurviveLifetimeThresholdAndRetainRollbackReplayProtection() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val practiceAuthority = PracticeSequenceAuthority { sequence, _ -> sequence.attemptId == "practice-${sequence.number}" }
        val interstitialAuthority = InterstitialSequenceAuthority { sequence, _ -> sequence.presentationId == "presentation-${sequence.number}" }
        val policy = f.create(practiceAuthority = practiceAuthority, interstitialAuthority = interstitialAuthority)
        policy.foregroundChanged(true)
        for (number in 1L..4097L) {
            val first = number * 2 - 1; val second = number * 2
            assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(PracticeSequence(first, "practice-$first"), attempt("practice-$first")))
            assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(PracticeSequence(second, "practice-$second"), attempt("practice-$second", questions(20))))
            val handle = requireNotNull(policy.openTransition(InterstitialTransition("transition-$number", TransitionKind.PRACTICE_RESULTS_BACK, "practice-$second")))
            assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(handle))
            val sequence = InterstitialPolicySequence(number, "presentation-$number")
            val result = policy.commit(handle, sequence)
            assertIs<InterstitialCommitResult.Committed>(result)
            if (number == 1L) policy.closeTransition(handle)
            if (number == 4097L) {
                assertEquals(PolicyDecision.Eligible, policy.abortNeverInvoked(result.permit))
                assertEquals(InterstitialCommitResult.AlreadyCommitted, policy.commit(handle, sequence))
            } else assertEquals(PolicyDecision.Eligible, policy.presentationTerminated(result.permit))
            if (number != 4097L) {
                policy.foregroundChanged(false); f.clock.advance(86_400_000); policy.foregroundChanged(true)
                f.clock.advance(1_200_000)
            }
        }
        assertTrue(requireNotNull(f.store.record).length < 10_000)
        assertEquals(0, policy.retainedTransitionCount())
        val recreated = f.create(practiceAuthority = practiceAuthority, interstitialAuthority = interstitialAuthority)
        recreated.foregroundChanged(true)
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), recreated.commit(InterstitialTransitionHandle(
            InterstitialTransition("unused", TransitionKind.LESSON_CONTINUE, "unused"), Any(), 0, 0), InterstitialPolicySequence(1, "presentation-1")))
    }

    @Test fun rewardedResolutionDuplicatesRequireExactV6IdentityAndFact(): Unit = runBlocking {
        val f = Fixture()
        val authority = RewardedSequenceAuthority { _, _ -> true }
        val policy = f.create(rewardAuthority = authority)
        policy.foregroundChanged(true)
        val original = RewardedPolicySequence(1, "reward-original")
        assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(original))
        assertEquals(PolicyRecordResult.COUNTED, policy.resolveRewardedSequence(original, RewardedSequenceFact.DISMISSED))
        val restarted = f.create(rewardAuthority = authority)
        restarted.foregroundChanged(true)
        assertEquals(PolicyRecordResult.DUPLICATE, restarted.resolveRewardedSequence(original, RewardedSequenceFact.DISMISSED))
        assertEquals(PolicyRecordResult.BLOCKED, restarted.resolveRewardedSequence(original.copy(presentationId = "reward-other"), RewardedSequenceFact.DISMISSED))
        assertEquals(PolicyRecordResult.BLOCKED, restarted.resolveRewardedSequence(original, RewardedSequenceFact.TERMINAL_FAILURE))
        assertEquals(PolicyRecordResult.BLOCKED, restarted.resolveRewardedSequence(original.copy(number = 2), RewardedSequenceFact.DISMISSED))
    }

    @Test fun practiceRecoveryRequiresExactLastResolvedAttemptAndDisposition(): Unit = runBlocking {
        val f = Fixture()
        val policy = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        policy.foregroundChanged(true)
        val original = PracticeSequence(1, "practice-original")
        assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(original, attempt(original.attemptId)))
        val restarted = f.create(practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        assertTrue(restarted.isPracticeSequenceConsumed(original, PracticeSequenceDisposition.COMPLETED))
        assertFalse(restarted.isPracticeSequenceConsumed(original.copy(attemptId = "different-attempt"), PracticeSequenceDisposition.COMPLETED))
        assertFalse(restarted.isPracticeSequenceConsumed(original, PracticeSequenceDisposition.ABANDONED))
        assertEquals(PolicyRecordResult.DUPLICATE, restarted.practiceCompleted(original, attempt(original.attemptId)))
        assertEquals(PolicyRecordResult.BLOCKED, restarted.practiceCompleted(original.copy(attemptId = "different-attempt"), attempt("different-attempt")))
    }

    @Test fun sequenceMigrationRetainsLegacyIdentitiesAndRewardedGapRecovery() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("legacy-attempt")))
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedDismissed(RewardedDismissal("legacy-reward")))
        val practiceAuthority = PracticeSequenceAuthority { _, _ -> true }
        val rewardAuthority = RewardedSequenceAuthority { _, _ -> true }
        val policy = f.create(practiceAuthority = practiceAuthority, rewardAuthority = rewardAuthority)
        policy.foregroundChanged(true)
        assertEquals(PolicyRecordResult.BLOCKED, policy.practiceCompleted(PracticeSequence(1, "legacy-attempt"), attempt("legacy-attempt")))
        assertEquals(PolicyRecordResult.BLOCKED, policy.abandonPracticeSequence(PracticeSequence(1, "legacy-attempt")))
        assertEquals(PolicyRecordResult.COUNTED, policy.abandonPracticeSequence(PracticeSequence(1, "new-abandoned-attempt")))
        assertEquals(PolicyRecordResult.COUNTED, policy.practiceCompleted(PracticeSequence(2, "new-attempt"), attempt("new-attempt", questions(20))))
        assertEquals(PolicyRecordResult.DUPLICATE, policy.practiceCompleted(attempt("legacy-attempt")))
        assertEquals(PolicyRecordResult.BLOCKED, policy.rewardedPresentationStarted(RewardedPolicySequence(1, "legacy-reward")))
        assertEquals(PolicyRecordResult.BLOCKED, policy.resolveRewardedSequence(RewardedPolicySequence(1, "legacy-reward"), RewardedSequenceFact.NEVER_INVOKED))
        assertEquals(PolicyRecordResult.COUNTED, policy.resolveRewardedSequence(RewardedPolicySequence(1, "new-never-invoked"), RewardedSequenceFact.NEVER_INVOKED))
        val pending = RewardedPolicySequence(2, "new-reward")
        assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(pending))
        assertEquals(PolicyRecordResult.BLOCKED, policy.rewardedPresentationStarted(RewardedPolicySequence(3, "next-reward")))
        val restarted = f.create(practiceAuthority = practiceAuthority, rewardAuthority = rewardAuthority)
        restarted.foregroundChanged(true)
        assertEquals(1, restarted.snapshot()!!.unresolvedRewarded)
        assertEquals(PolicyRecordResult.COUNTED, restarted.resolveRewardedSequence(pending, RewardedSequenceFact.PREVIOUS_PROCESS_ENDED))
        assertEquals(PolicyRecordResult.COUNTED, restarted.rewardedPresentationStarted(RewardedPolicySequence(3, "next-reward")))
        assertEquals(PolicyRecordResult.COUNTED, restarted.resolveRewardedSequence(RewardedPolicySequence(3, "next-reward"), RewardedSequenceFact.TERMINAL_FAILURE))
    }

    @Test fun interstitialSequencePreservesAmbiguousCommitAndLegacyReplayOnRestart() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val legacy = f.committed(f.eligibleHandle("legacy-sequence"), "legacy-presentation")
        f.policy.presentationTerminated(legacy)
        val practiceAuthority = PracticeSequenceAuthority { _, _ -> true }
        val interstitialAuthority = InterstitialSequenceAuthority { _, _ -> true }
        val recovery = AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.INTERSTITIAL &&
            id == "sequenced-presentation" && proof == AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED }
        val policy = f.create(authority = recovery, practiceAuthority = practiceAuthority, interstitialAuthority = interstitialAuthority)
        policy.foregroundChanged(true); f.clock.advance(1_200_000)
        policy.practiceCompleted(PracticeSequence(1, "new-p1"), attempt("new-p1"))
        policy.practiceCompleted(PracticeSequence(2, "new-p2"), attempt("new-p2", questions(20)))
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("new-transition", TransitionKind.PRACTICE_RESULTS_BACK, "new-p2")))
        assertEquals(InterstitialCommitResult.AlreadyCommitted, policy.commit(handle, InterstitialPolicySequence(1, "legacy-presentation")))
        assertEquals(PolicyRecordResult.BLOCKED, policy.abandonInterstitialSequence(InterstitialPolicySequence(1, "legacy-presentation")))
        assertEquals(PolicyRecordResult.COUNTED, policy.abandonInterstitialSequence(InterstitialPolicySequence(1, "new-abandoned-presentation")))
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), policy.commit(handle, InterstitialPolicySequence(3, "gap-presentation")))
        f.store.ambiguous = true
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), policy.commit(handle, InterstitialPolicySequence(2, "sequenced-presentation")))
        val restoredStore = Store().also { it.record = f.store.record }
        f.clock.boot = "sequenced-presentation-reboot"; f.clock.elapsed = 100; f.clock.wall += 1000
        val restarted = f.create(backing = restoredStore, authority = recovery, practiceAuthority = practiceAuthority,
            interstitialAuthority = interstitialAuthority, clockAuthority = PolicyClockRecoveryAuthority { old, new -> old.bootId != new.bootId })
        assertEquals(PolicyDecision.Eligible, restarted.recoverClock())
        restarted.foregroundChanged(true)
        assertEquals("sequenced-presentation", restarted.snapshot()!!.unresolvedPresentation)
        assertEquals(2, restarted.snapshot()!!.dailyCount)
        assertEquals(InterstitialCommitResult.AlreadyCommitted, restarted.commit(handle, InterstitialPolicySequence(2, "sequenced-presentation")))
        assertEquals(PolicyDecision.Eligible, restarted.recoverSequencedAccounting(InterstitialPolicySequence(2, "sequenced-presentation"), AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertEquals(2, restarted.snapshot()!!.dailyCount)
        assertNull(restarted.snapshot()!!.unresolvedPresentation)
    }

    @Test fun sequenceExhaustionAndUnverifiedIdentityFailClosed() = runBlocking {
        val f = Fixture(); f.policy.foregroundChanged(true)
        assertEquals(PolicyRecordResult.BLOCKED, f.policy.practiceCompleted(PracticeSequence(1, "unknown"), attempt("unknown")))
        assertEquals(PolicyRecordResult.BLOCKED, f.policy.rewardedPresentationStarted(RewardedPolicySequence(1, "unknown")))
        val foreignHandle = InterstitialTransitionHandle(InterstitialTransition("foreign", TransitionKind.LESSON_CONTINUE, "foreign"), Any(), 0, 0)
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), f.policy.commit(foreignHandle, InterstitialPolicySequence(1, "unknown")))
        val unsupportedEpoch = requireNotNull(f.store.record).replace("\"version\":8", "\"version\":8,\"epoch\":\"retired\"")
        assertNull(f.create(backing = Store().also { it.record = unsupportedEpoch }).snapshot())
        val record = requireNotNull(f.store.record).replace("\"practiceWatermark\":0", "\"practiceWatermark\":9223372036854775807")
        val exhausted = f.create(backing = Store().also { it.record = record }, practiceAuthority = PracticeSequenceAuthority { _, _ -> true })
        assertEquals(PolicyRecordResult.BLOCKED, exhausted.practiceCompleted(PracticeSequence(Long.MAX_VALUE, "max"), attempt("max")))
        assertEquals(PolicyRecordResult.INVALID, exhausted.practiceCompleted(PracticeSequence(Long.MIN_VALUE, "wrapped"), attempt("wrapped")))
    }

    @Test fun pendingRewardedSequenceSurvivesRebootAndRestartsProtectiveCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val rewardAuthority = RewardedSequenceAuthority { _, _ -> true }
        val clockAuthority = PolicyClockRecoveryAuthority { old, new -> old.bootId != new.bootId }
        val policy = f.create(rewardAuthority = rewardAuthority, clockAuthority = clockAuthority)
        policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-seq-reboot-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-seq-reboot-b", 0))
        val pending = RewardedPolicySequence(1, "rewarded-before-reboot")
        assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(pending))
        f.clock.boot = "rewarded-reboot"; f.clock.elapsed = 100; f.clock.wall += 1_000
        val restarted = f.create(rewardAuthority = rewardAuthority, clockAuthority = clockAuthority)
        assertEquals(PolicyDecision.Eligible, restarted.recoverClock())
        assertEquals(1, restarted.snapshot()!!.unresolvedRewarded)
        assertEquals(PolicyRecordResult.COUNTED, restarted.resolveRewardedSequence(pending, RewardedSequenceFact.PREVIOUS_PROCESS_ENDED))
        restarted.foregroundChanged(true)
        restarted.lessonCompleted(CompletionResult.Completed("lesson-seq-reboot-c", 0))
        val handle = requireNotNull(restarted.openTransition(InterstitialTransition("rewarded-reboot-t", TransitionKind.LESSON_CONTINUE, "lesson-seq-reboot-c")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), restarted.evaluateSequenced(handle))
        f.clock.advance(599_999)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), restarted.evaluateSequenced(handle))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, restarted.evaluateSequenced(handle))
    }

    @Test fun actualSequencedRewardedDismissalProtectsFullCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val policy = f.create(rewardAuthority = RewardedSequenceAuthority { sequence, _ -> sequence.presentationId == "actual-dismissal" })
        policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-actual-reward-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-actual-reward-b", 0))
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("actual-reward-t", TransitionKind.LESSON_CONTINUE, "lesson-actual-reward-b")))
        val sequence = RewardedPolicySequence(1, "actual-dismissal")
        assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(sequence))
        assertEquals(PolicyRecordResult.COUNTED, policy.resolveRewardedSequence(sequence, RewardedSequenceFact.DISMISSED))
        f.clock.advance(599_999)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), policy.evaluateSequenced(handle))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(handle))
    }

    @Test fun sequencedCommitCancellationCanBeRecoveredWithoutReusingIdentity() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val authority = InterstitialSequenceAuthority { _, _ -> true }
        val recovery = AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.INTERSTITIAL &&
            id == "cancel-sequenced" && proof == AccountingRecoveryProof.ABANDONED_NEVER_INVOKED }
        val practiceAuthority = PracticeSequenceAuthority { _, _ -> true }
        val policy = f.create(authority = recovery, practiceAuthority = practiceAuthority, interstitialAuthority = authority)
        policy.foregroundChanged(true)
        policy.practiceCompleted(PracticeSequence(1, "cancel-seq-a"), attempt("cancel-seq-a"))
        policy.practiceCompleted(PracticeSequence(2, "cancel-seq-b"), attempt("cancel-seq-b", questions(20)))
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("cancel-seq-t", TransitionKind.PRACTICE_RESULTS_BACK, "cancel-seq-b")))
        val before = policy.snapshot()!!
        lateinit var job: Deferred<InterstitialCommitResult>
        f.store.afterWrite = { record -> if (record.contains("\"presentationId\":\"cancel-sequenced\"")) job.cancel() }
        val sequence = InterstitialPolicySequence(1, "cancel-sequenced")
        job = async(start = CoroutineStart.LAZY) { policy.commit(handle, sequence) }
        job.start(); job.join(); f.store.afterWrite = null
        assertTrue(job.isCancelled)
        assertEquals(PolicyDecision.Eligible, policy.recoverAbandonedPermit("cancel-sequenced"))
        assertEquals(before.dailyCount, policy.snapshot()!!.dailyCount)
        assertEquals(before.validActivities, policy.snapshot()!!.validActivities)
        assertEquals(InterstitialCommitResult.AlreadyCommitted, policy.commit(handle, sequence))
        assertEquals(PolicyRecordResult.COUNTED, policy.abandonInterstitialSequence(InterstitialPolicySequence(2, "never-presented")))
        assertEquals(InterstitialCommitResult.AlreadyCommitted, policy.commit(handle, InterstitialPolicySequence(2, "never-presented")))
        assertTrue(f.foundation.fullscreen.isAvailable())
    }

    @Test fun intervalBoundariesFirstSessionAndStableSampling() = runBlocking {
        for (threshold in listOf(1_200_000L, 1_800_000L)) {
            val f = Fixture(interval = threshold)
            f.policy.foregroundChanged(true); f.clock.advance(threshold)
            f.lesson("lesson-first-a"); f.lesson("lesson-first-b")
            val first = f.open("first", "lesson-first-b")
            assertEquals(PolicyDecision.Eligible, f.policy.evaluate(first))
            f.policy.closeTransition(first)
            f.policy.foregroundChanged(false); f.clock.advance(1_800_000); f.policy.foregroundChanged(true)
            f.lesson("lesson-next")
            val h = f.open("second", "lesson-next")
            assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
            assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
            f.ad = false
            assertEquals(PolicyDecision.Blocked(PolicyBlock.AD_UNAVAILABLE), f.policy.evaluate(h))
            assertEquals(0, f.samples)
        }
        val f = Fixture(); f.policy.foregroundChanged(true); f.policy.foregroundChanged(false)
        f.clock.advance(1_800_000); f.policy.foregroundChanged(true)
        f.clock.advance(899_999); val h = f.eligibleHandle("edge")
        assertEquals(PolicyDecision.Blocked(PolicyBlock.ACTIVE_TIME), f.policy.evaluate(h))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
        val invalid = Fixture(interval = 1_199_999)
        assertEquals(PolicyDecision.Eligible, invalid.policy.foregroundChanged(true))
        assertEquals(900_000L, invalid.policy.snapshot()!!.intervalMillis)
    }

    @Test fun backgroundFullscreenDuplicatesAndRecreationDoNotManufactureTime() = runBlocking {
        val f = Fixture(); f.policy.foregroundChanged(true); f.clock.advance(100_000)
        f.policy.foregroundChanged(true); f.policy.fullscreenChanged("consent", true)
        f.policy.fullscreenChanged("consent", true); f.clock.advance(500_000)
        f.policy.fullscreenChanged("ad", true); f.policy.fullscreenChanged("consent", false)
        f.clock.advance(300_000); f.policy.fullscreenChanged("ad", false)
        f.clock.advance(50_000); f.policy.foregroundChanged(false)
        f.clock.advance(1_799_999); f.policy.foregroundChanged(true)
        assertEquals(150_000, f.policy.snapshot()!!.activeMillis)
        assertEquals(1, f.policy.snapshot()!!.session)
        f.policy.foregroundChanged(false); f.clock.advance(1_800_000); f.policy.foregroundChanged(true)
        assertEquals(2, f.policy.snapshot()!!.session)
        val before = f.policy.snapshot()!!.activeMillis
        f.clock.advance(40_000) // No checkpoint before recreation: this unconfirmed span is discarded.
        val recreated = f.create(); recreated.foregroundChanged(true)
        assertEquals(before, recreated.snapshot()!!.activeMillis)
        f.clock.advance(12_000)
        assertEquals(before + 12_000, recreated.snapshot()!!.activeMillis)
        val above = Fixture(); above.policy.foregroundChanged(true); above.policy.foregroundChanged(false)
        above.clock.advance(1_800_001); above.policy.foregroundChanged(true)
        assertEquals(2, above.policy.snapshot()!!.session)
    }

    @Test fun confirmedLessonsAndPracticeDeduplicateWithoutTopicDoubleCount() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        assertEquals(PolicyRecordResult.UNCONFIRMED, f.policy.lessonCompleted(CompletionResult.Unconfirmed))
        assertEquals(PolicyRecordResult.UNCONFIRMED, f.policy.lessonCompleted(CompletionResult.AlreadyCompleted))
        assertEquals(PolicyRecordResult.INVALID, f.policy.lessonCompleted(CompletionResult.Completed("invalid", 0)))
        assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-topic-final"))
        assertEquals(PolicyRecordResult.DUPLICATE, f.lesson("lesson-topic-final"))
        assertEquals(1, f.policy.snapshot()!!.validActivities)
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("attempt-1")))
        assertEquals(2, f.policy.snapshot()!!.validActivities)
        val h = f.open("practice-transition", "attempt-1", TransitionKind.PRACTICE_RESULTS_BACK)
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
        val p = f.committed(h, "presentation-1")
        assertEquals(0, f.samples)
        assertEquals(0, f.policy.snapshot()!!.validActivities)
        assertEquals(0, f.policy.snapshot()!!.activeMillis)
        assertEquals(PolicyDecision.Eligible, f.policy.presentationTerminated(p))
        assertEquals(PolicyRecordResult.DUPLICATE, f.lesson("lesson-topic-final"))
        f.lesson("lesson-new-after-ad")
        val reusedTransition = f.open("practice-transition", "lesson-new-after-ad")
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DUPLICATE_TRANSITION), f.policy.evaluate(reusedTransition))
    }

    @Test fun practiceValidationAndStableAttemptIdentity() = runBlocking {
        val f = Fixture(); f.policy.foregroundChanged(true)
        val q = questions()
        val invalid = listOf(attempt("empty", emptyList()), attempt("dup", q.dropLast(1) + q.first()), attempt("negative", q, -1),
            attempt("incomplete", q, completed = false), attempt("unanswered", q, answered = q.dropLast(1)),
            attempt("unknown", q.dropLast(1) + "bad"))
        for (item in invalid) assertEquals(PolicyRecordResult.INVALID, f.policy.practiceCompleted(item))
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("five-short", questions(40).take(5), 1_000)))
        assertEquals(PolicyRecordResult.UNCONFIRMED, f.policy.practiceCompleted(attempt("unconfirmed", confirmed = false)))
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("valid"))) // Score is intentionally not requested.
        assertEquals(PolicyRecordResult.DUPLICATE, f.policy.practiceCompleted(attempt("valid")))
        f.clock.advance(1_799_999)
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("reordered", q.reversed())))
        f.clock.advance(1)
        assertEquals(PolicyRecordResult.DUPLICATE, f.policy.practiceCompleted(attempt("reordered", q)))
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("after", q.reversed())))
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("different", questions(20))))
        val recreated = f.create(); recreated.foregroundChanged(true)
        assertEquals(PolicyRecordResult.DUPLICATE, recreated.practiceCompleted(attempt("valid")))
    }

    @Test fun rewardedDismissalProtectionUsesRealElapsedAndDeduplicates() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("reward")
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedDismissed(RewardedDismissal("rewarded-1")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), f.policy.evaluate(h))
        f.clock.advance(599_999)
        assertEquals(PolicyRecordResult.DUPLICATE, f.policy.rewardedDismissed(RewardedDismissal("rewarded-1")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), f.policy.evaluate(h))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedDismissed(RewardedDismissal("rewarded-2")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), f.policy.evaluate(h))
        val recreated = f.create(); recreated.foregroundChanged(true)
        assertNull(recreated.openTransition(InterstitialTransition("restore", TransitionKind.LESSON_CONTINUE, "lesson-reward-b")))
        assertEquals(PolicyRecordResult.DUPLICATE, recreated.rewardedDismissed(RewardedDismissal("rewarded-2")))
    }

    @Test fun sessionAndDailyCapsPersistAcrossSessions() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        repeat(5) { n ->
            if (n > 0) f.clock.advance(1_200_000)
            val h = f.eligibleHandle("s$n"); val p = f.committed(h, "p$n")
            assertEquals(PolicyDecision.Eligible, f.policy.presentationTerminated(p))
        }
        f.clock.advance(1_200_000); val daily = f.eligibleHandle("daily")
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), f.policy.evaluate(daily))
        assertEquals(5, f.policy.snapshot()!!.dailyCount)
        assertEquals(5, f.policy.snapshot()!!.sessionCount)
        f.policy.closeTransition(daily)
        f.policy.foregroundChanged(false); f.clock.advance(1_800_000); f.policy.foregroundChanged(true)
        f.lesson("lesson-next-session")
        val nextSession = f.open("new-session-transition", "lesson-next-session")
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), f.policy.evaluate(nextSession))
        assertEquals(0, f.policy.snapshot()!!.sessionCount)
        val recreated = f.create(); recreated.foregroundChanged(true)
        assertEquals(5, recreated.snapshot()!!.dailyCount)
        assertEquals(0, recreated.snapshot()!!.sessionCount)
        assertEquals(PolicyRecordResult.DUPLICATE, recreated.lessonCompleted(CompletionResult.Completed("lesson-daily-a", 0)))
    }

    @Test fun clockRollbackForwardAndRebootFailClosedWithoutReset() = runBlocking {
        for (kind in 0..2) {
            val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("clock")
            val stored = f.store.record
            when (kind) { 0 -> f.clock.wall -= 10_000; 1 -> f.clock.wall += 10 * 86_400_000L; else -> f.clock.boot = "boot-2" }
            assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), f.policy.evaluate(h))
            assertEquals(stored, f.store.record)
        }
        val inconsistent = Fixture(); inconsistent.enterSecondSession(); val h = inconsistent.eligibleHandle("corrupt-day")
        inconsistent.store.record = requireNotNull(inconsistent.store.record).replace("\"day\":100", "\"day\":99")
        val corrupt = inconsistent.store.record
        assertEquals(PolicyDecision.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), inconsistent.policy.evaluate(h))
        assertEquals(corrupt, inconsistent.store.record)
        val negativeWall = Fixture(); negativeWall.clock.wall = -1
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), negativeWall.policy.foregroundChanged(true))
        assertNull(negativeWall.store.record)
        val negativeElapsed = Fixture(); negativeElapsed.clock.elapsed = -1
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), negativeElapsed.policy.foregroundChanged(true))
        assertNull(negativeElapsed.store.record)
    }

    @Test fun eligibilityGatesAndTransitionLifetime() = runBlocking {
        for (kind in 0..8) {
            val f = when (kind) { 0 -> Fixture(config = AdvertisingConfiguration.DISABLED); 1 -> Fixture(platform = AdvertisingPlatform.UNSUPPORTED); else -> Fixture() }
            f.enterSecondSession(); val h = f.eligibleHandle("g$kind")
            val reason = when (kind) {
                0 -> PolicyBlock.CONFIGURATION_DISABLED
                1 -> PolicyBlock.PLATFORM_UNSUPPORTED
                2 -> { f.foundation.requestPermission.update(AdvertisingConsent.UNKNOWN); PolicyBlock.CONSENT_UNAVAILABLE }
                3 -> { f.entitlement = CommercialEntitlement.UNKNOWN; PolicyBlock.ENTITLEMENT_UNVERIFIED }
                4 -> { f.entitlement = CommercialEntitlement.VERIFIED_PREMIUM; PolicyBlock.ENTITLEMENT_UNVERIFIED }
                5 -> { f.sdk = false; PolicyBlock.SDK_UNAVAILABLE }
                6 -> { f.host = false; PolicyBlock.HOST_UNAVAILABLE }
                7 -> { f.ad = false; PolicyBlock.AD_UNAVAILABLE }
                else -> { f.foundation.requestPermission.update(AdvertisingConsent.DENIED); PolicyBlock.CONSENT_UNAVAILABLE }
            }
            assertEquals(PolicyDecision.Blocked(reason), f.policy.evaluate(h))
            assertEquals(0, f.policy.snapshot()!!.sessionCount)
        }
        val f = Fixture(); f.enterSecondSession(); f.lesson("lesson-locked")
        assertNull(f.policy.openTransition(InterstitialTransition("locked", TransitionKind.LESSON_CONTINUE, "lesson-locked", true)))
        assertNull(f.policy.openTransition(InterstitialTransition("late", TransitionKind.LESSON_CONTINUE, "lesson-locked")))
        val h = f.eligibleHandle("close"); f.policy.closeTransition(h)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), f.policy.evaluate(h))
        assertIs<InterstitialCommitResult.Blocked>(f.policy.commit(h, "stale"))
        Unit
    }

    @Test fun commitAbortDuplicatesAndConcurrentRequestsAreConservative() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("commit")
        val before = f.policy.snapshot()!!
        val permit = f.committed(h, "presentation")
        assertFalse(f.foundation.fullscreen.isAvailable())
        assertEquals(PolicyDecision.Eligible, f.policy.revalidateBeforeInvocation(permit))
        assertEquals(InterstitialCommitResult.AlreadyCommitted, f.policy.commit(h, "presentation"))
        assertEquals(PolicyDecision.Eligible, f.policy.abortNeverInvoked(permit))
        assertTrue(f.foundation.fullscreen.isAvailable())
        val after = f.policy.snapshot()!!
        assertEquals(before.activeMillis, after.activeMillis); assertEquals(before.validActivities, after.validActivities)
        assertEquals(before.intervalMillis, after.intervalMillis); assertEquals(before.sessionCount, after.sessionCount)
        assertEquals(InterstitialCommitResult.AlreadyCommitted, f.policy.commit(h, "presentation"))

        val a = f.eligibleHandle("concurrent-a"); val b = f.eligibleHandle("concurrent-b")
        val results = listOf(async { f.policy.commit(a, "pa") }, async { f.policy.commit(b, "pb") }).awaitAll()
        assertEquals(1, results.count { it is InterstitialCommitResult.Committed })
        val winner = results.filterIsInstance<InterstitialCommitResult.Committed>().single().permit
        assertEquals(PolicyDecision.Eligible, f.policy.presentationTerminated(winner))
    }

    @Test fun ambiguousInvocationRetainsAccountingAndGateUntilTerminal() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val first = f.eligibleHandle("ambiguous-live-a")
        val permit = f.committed(first, "ambiguous-live-p")
        val second = f.eligibleHandle("ambiguous-live-b")
        f.clock.advance(600_000) // No SDK terminal fact is supplied during this span.
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), f.policy.evaluate(second))
        assertNull(f.foundation.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        assertEquals("ambiguous-live-p", f.policy.snapshot()!!.unresolvedPresentation)
        assertEquals(0, f.policy.snapshot()!!.activeMillis)
        assertEquals(1, f.policy.snapshot()!!.sessionCount)
        assertEquals(InterstitialCommitResult.AlreadyCommitted, f.policy.commit(first, "ambiguous-live-p"))
        assertEquals(PolicyDecision.Eligible, f.policy.presentationTerminated(permit))
        assertTrue(f.foundation.fullscreen.isAvailable())
        assertEquals(1, f.policy.snapshot()!!.dailyCount)
    }

    @Test fun unreadableCorruptAndAmbiguousStorageNeverResetAccounting() = runBlocking {
        val corrupt = Fixture(); corrupt.store.record = "{broken"
        assertEquals(PolicyDecision.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), corrupt.policy.foregroundChanged(true))
        assertEquals("{broken", corrupt.store.record)
        val unreadable = Fixture(); unreadable.store.failRead = true
        assertEquals(PolicyDecision.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), unreadable.policy.foregroundChanged(true))
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("ambiguous")
        f.store.ambiguous = true
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), f.policy.commit(h, "ambiguous-p"))
        assertTrue(f.foundation.fullscreen.isAvailable())
        f.store.ambiguous = false
        assertNull(f.policy.snapshot()) // Fail-stop in this process after an ambiguous write.
        assertNull(f.create().snapshot()) // Recreating an owner in this process does not clear fail-stop.
        val restartedStore = Store().also { it.record = f.store.record } // Simulated new process and durable read.
        val restarted = f.create(restartedStore); restarted.foregroundChanged(true)
        assertEquals("ambiguous-p", restarted.snapshot()!!.unresolvedPresentation)
        assertEquals(1, restarted.snapshot()!!.dailyCount)
        assertEquals(0, restarted.snapshot()!!.validActivities)
        assertEquals(0, restarted.snapshot()!!.activeMillis)
        assertEquals(InterstitialCommitResult.AlreadyCommitted, restarted.commit(h, "ambiguous-p"))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING),
            restarted.recoverAccounting("wrong", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING),
            restarted.recoverAccounting("ambiguous-p", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        val verified = f.create(restartedStore, AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.INTERSTITIAL && id == "ambiguous-p" && proof == AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED })
        verified.foregroundChanged(true)
        assertEquals(PolicyDecision.Eligible, verified.recoverAccounting("ambiguous-p", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertNull(verified.snapshot()!!.unresolvedPresentation)
        assertEquals(1, verified.snapshot()!!.dailyCount) // No impression is inferred and the commitment stays counted.
    }

    @Test fun newerActivitySupersedesOlderOpportunity() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        assertEquals(0, f.policy.snapshot()!!.validActivities)
        f.lesson("lesson-only")
        val h = f.open("one", "lesson-only")
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
        f.lesson("lesson-second")
        assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), f.policy.evaluate(h))
        assertEquals(2, f.policy.snapshot()!!.validActivities)
    }

    @Test fun gateOccupancyDoesNotConsumeOpportunity() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val h = f.eligibleHandle("gate")
        val token = requireNotNull(f.foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.FULLSCREEN_BUSY), f.policy.evaluate(h))
        assertFalse(f.foundation.fullscreen.isAvailable())
        assertTrue(f.foundation.fullscreen.release(token))
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
        assertEquals(0, f.policy.snapshot()!!.dailyCount)
    }

    @Test fun completionSupersedesDuringSuspendedEligibilityAndCommit() = runBlocking {
        for ((committing, barrierCall) in listOf(false to 1, true to 1, true to 2)) {
            val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("suspended")
            f.entitlementBarrier = CompletableDeferred()
            f.barrierAtCall = barrierCall
            val operation = async { if (committing) f.policy.commit(h, "superseded-p") else f.policy.evaluate(h) }
            f.entitlementEntered.await()
            assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-newer"))
            f.entitlementBarrier!!.complete(Unit)
            val result = operation.await()
            if (committing) assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.INVALID_TRANSITION), result)
            else assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), result)
            assertTrue(f.foundation.fullscreen.isAvailable())
        }
    }

    @Test fun startupClockRecoveryRequiresIndependentProofAndKeepsCounts() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val permit = f.committed(f.eligibleHandle("startup-clock"), "startup-clock-p")
        assertEquals(PolicyDecision.Eligible, f.policy.presentationTerminated(permit))
        val before = assertNotNull(f.policy.snapshot())
        f.clock.boot = "boot-2"; f.clock.elapsed = 100; f.clock.wall += 1_000
        val isolated = Store().also { it.record = f.store.record }
        assertEquals(PolicyDecision.Eligible, f.create(backing = isolated).recoverClockIfNeeded())
        val recovered = f.create(clockAuthority = PolicyClockRecoveryAuthority { old, now -> old.bootId != now.bootId })
        assertEquals(PolicyDecision.Eligible, recovered.recoverClockIfNeeded())
        assertEquals(PolicyDecision.Eligible, recovered.recoverClockIfNeeded())
        val after = assertNotNull(recovered.snapshot())
        assertEquals(before.dailyCount, after.dailyCount)
        assertEquals(before.sessionCount, after.sessionCount)
    }

    @Test fun rebootRecoveryRequiresProofAndCarriesAccountingAndCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("reboot")
        val permit = f.committed(h, "reboot-p"); f.policy.presentationTerminated(permit)
        f.clock.advance(1_200_000)
        f.policy.rewardedDismissed(RewardedDismissal("reward-before-reboot"))
        val before = f.policy.snapshot()!!
        f.clock.boot = "boot-2"; f.clock.elapsed = 50; f.clock.wall += 1000
        val isolated = Store().also { it.record = f.store.record }
        val denied = f.create(backing = isolated)
        assertEquals(PolicyDecision.Eligible, denied.recoverClock())
        val recovered = f.create(clockAuthority = PolicyClockRecoveryAuthority { old, new -> old.bootId != new.bootId })
        assertEquals(PolicyDecision.Eligible, recovered.recoverClock())
        val after = recovered.snapshot()!!
        assertEquals(before.session, after.session); assertEquals(before.sessionCount, after.sessionCount)
        assertEquals(before.dailyCount, after.dailyCount); assertEquals(before.activeMillis, after.activeMillis)
        assertEquals(before.validActivities, after.validActivities); assertEquals(before.intervalMillis, after.intervalMillis)
        assertEquals(PolicyDecision.Eligible, recovered.foregroundChanged(true))
        recovered.lessonCompleted(CompletionResult.Completed("lesson-recovery-a", 0))
        recovered.lessonCompleted(CompletionResult.Completed("lesson-recovery-b", 0))
        val newHandle = requireNotNull(recovered.openTransition(InterstitialTransition("recovery-t", TransitionKind.LESSON_CONTINUE, "lesson-recovery-b")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), recovered.evaluate(newHandle))
        f.clock.advance(1_200_000)
        assertEquals(PolicyDecision.Eligible, recovered.evaluate(newHandle))
        recovered.foregroundChanged(false)
        f.clock.boot = "boot-3"; f.clock.elapsed = 100; f.clock.wall += 1000
        val again = f.create(clockAuthority = PolicyClockRecoveryAuthority { old, new -> old.bootId != new.bootId })
        assertEquals(PolicyDecision.Eligible, again.recoverClock())
        assertEquals(before.dailyCount, again.snapshot()!!.dailyCount)
    }

    @Test fun currentRecoveryRecordRequiresItsFieldsAndLegacyRecordStillLoads() = runBlocking {
        val f = Fixture(); f.policy.foregroundChanged(true)
        val record = requireNotNull(f.store.record)
        assertTrue(record.contains("\"version\":8"))
        val withoutRecoveryFields = record.replace(",\"recoveryCooldown\":null,\"recoveryDay\":null,\"recoveryDayHoldUntil\":null", "")
        assertNotEquals(record, withoutRecoveryFields)
        val corrupt = f.create(backing = Store().also { it.record = withoutRecoveryFields })
        assertNull(corrupt.snapshot())
        val version6 = record.replace("\"version\":8", "\"version\":6")
            .replace(",\"lastResolvedPracticeSequence\":null", "")
            .replace(",\"lastResolvedInterstitialSequence\":null", "")
        assertNotNull(f.create(backing = Store().also { it.record = version6 }).snapshot())
        val legacy = f.create(backing = Store().also { it.record = withoutRecoveryFields.replace("\"version\":8", "\"version\":1") })
        assertNotNull(legacy.snapshot())
        val version4 = record.replace(",\"presentationSequenceMode\":false,\"presentationWatermark\":0", "").replace("\"version\":8", "\"version\":4")
        val version3 = version4.replace(",\"rewardSequenceMode\":false,\"rewardWatermark\":0,\"pendingRewardSequence\":null", "").replace("\"version\":4", "\"version\":3")
        val version2 = version3.replace(",\"practiceWatermark\":0,\"lastResolvedPracticeSequence\":null,\"sequencedQualifications\":0", "").replace("\"version\":3", "\"version\":2")
        for (oldRecord in listOf(version2, version3, version4)) {
            assertNotNull(f.create(backing = Store().also { it.record = oldRecord }).snapshot())
        }
        Unit
    }

    @Test fun rebootPreservesUnresolvedAccountingAndPracticeCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        assertEquals(PolicyRecordResult.COUNTED, f.policy.practiceCompleted(attempt("before-reboot")))
        f.lesson("lesson-pending-before-reboot")
        val h = f.open("pending-before-reboot-t", "lesson-pending-before-reboot")
        f.store.ambiguous = true
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), f.policy.commit(h, "pending-before-reboot-p"))
        val recoveredStore = Store().also { it.record = f.store.record }
        f.clock.boot = "boot-pending"; f.clock.elapsed = 100; f.clock.wall += 1000
        val authority = AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.INTERSTITIAL &&
            id == "pending-before-reboot-p" && proof == AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED }
        val recovered = f.create(backing = recoveredStore, authority = authority,
            clockAuthority = PolicyClockRecoveryAuthority { old, new -> old.bootId != new.bootId })
        assertEquals(PolicyDecision.Eligible, recovered.recoverClock())
        assertEquals("pending-before-reboot-p", recovered.snapshot()!!.unresolvedPresentation)
        assertEquals(1, recovered.snapshot()!!.dailyCount)
        assertEquals(PolicyRecordResult.COUNTED, recovered.practiceCompleted(attempt("cooldown-after-reboot")))
        assertEquals(PolicyDecision.Eligible, recovered.recoverAccounting("pending-before-reboot-p", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertEquals(1, recovered.snapshot()!!.dailyCount)
        f.clock.advance(1_800_000)
        assertEquals(PolicyRecordResult.COUNTED, recovered.practiceCompleted(attempt("practice-after-hold")))
        assertEquals(PolicyRecordResult.DUPLICATE, recovered.practiceCompleted(attempt("before-reboot")))
    }

    @Test fun repeatedRebootCannotResetDailyCountBeforeFullHold() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        val permit = f.committed(f.eligibleHandle("daily-reboot"), "daily-reboot-p")
        f.policy.presentationTerminated(permit)
        f.clock.wall = (f.clock.wall / 86_400_000 + 1) * 86_400_000 - 1000
        f.clock.boot = "boot-daily-2"; f.clock.elapsed = 100
        val authority = PolicyClockRecoveryAuthority { old, new -> old.bootId != new.bootId }
        val second = f.create(clockAuthority = authority)
        assertEquals(PolicyDecision.Eligible, second.recoverClock())
        f.clock.advance(1000)
        assertEquals(1, second.snapshot()!!.dailyCount)
        f.clock.boot = "boot-daily-3"; f.clock.elapsed = 50; f.clock.wall += 1
        val third = f.create(clockAuthority = authority)
        assertEquals(PolicyDecision.Eligible, third.recoverClock())
        f.clock.advance(86_400_000 - 1)
        assertEquals(1, third.snapshot()!!.dailyCount)
        f.clock.advance(1)
        assertEquals(0, third.snapshot()!!.dailyCount)
    }

    @Test fun closedAndBackgroundedHandlesAreNotRetained() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        repeat(100) { i ->
            f.lesson("lesson-cleanup-$i")
            val handle = f.open("cleanup-$i", "lesson-cleanup-$i")
            if (i % 2 == 0) f.policy.closeTransition(handle)
            else { f.policy.foregroundChanged(false); f.policy.foregroundChanged(true) }
            assertEquals(0, f.policy.retainedTransitionCount())
            assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), f.policy.evaluate(handle))
        }
        val permit = f.committed(f.eligibleHandle("retained"), "retained-p")
        assertEquals(1, f.policy.retainedTransitionCount())
        f.policy.closeTransition(permit.transition)
        assertEquals(PolicyDecision.Eligible, f.policy.presentationTerminated(permit))
        assertEquals(0, f.policy.retainedTransitionCount())
    }

    @Test fun backgroundCompletionSupersedesUnconsumedForegroundOpportunity() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        f.lesson("lesson-before-background")
        f.policy.foregroundChanged(false)
        assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-in-background"))
        f.policy.foregroundChanged(true)
        assertNull(f.policy.openTransition(InterstitialTransition("obsolete-t", TransitionKind.LESSON_CONTINUE, "lesson-before-background")))
    }

    @Test fun rewardedRecoveryRequiresExactProofAndRetainsConservativeCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); f.eligibleHandle("reward-recovery")
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedPresentationStarted("reward-pending"))
        val authority = AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.REWARDED &&
            id == "reward-pending" && proof == AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED }
        val restarted = f.create(authority = authority); restarted.foregroundChanged(true)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), restarted.recoverRewarded("wrong", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertEquals(PolicyDecision.Eligible, restarted.recoverRewarded("reward-pending", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertEquals(PolicyRecordResult.DUPLICATE, restarted.rewardedDismissed(RewardedDismissal("reward-pending")))
        restarted.lessonCompleted(CompletionResult.Completed("lesson-after-reward", 0))
        val h = requireNotNull(restarted.openTransition(InterstitialTransition("reward-recovery-t", TransitionKind.LESSON_CONTINUE, "lesson-after-reward")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), restarted.evaluate(h))
        f.clock.advance(1_200_000)
        assertEquals(PolicyDecision.Eligible, restarted.evaluate(h))
    }

    @Test fun verifiedRewardedFailureAndTrackingResolutionRequireDistinctProofs() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); f.eligibleHandle("reward-failure")
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedPresentationStarted("failed-reward"))
        assertEquals(PolicyRecordResult.INVALID, f.policy.rewardedPresentationStarted(""))
        val authority = AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.REWARDED &&
            ((id == "failed-reward" && proof == AccountingRecoveryProof.VERIFIED_REWARDED_FAILURE) ||
                (id == "tracking-proof" && proof == AccountingRecoveryProof.REWARDED_TRACKING_RESOLVED)) }
        val restarted = f.create(authority = authority); restarted.foregroundChanged(true)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), restarted.recoverRewarded("failed-reward", AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertEquals(PolicyDecision.Eligible, restarted.recoverRewarded("failed-reward", AccountingRecoveryProof.VERIFIED_REWARDED_FAILURE))
        assertTrue(restarted.snapshot()!!.rewardedTrackingUncertain)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), restarted.recoverRewarded("wrong", AccountingRecoveryProof.REWARDED_TRACKING_RESOLVED))
        assertEquals(PolicyDecision.Eligible, restarted.recoverRewarded("tracking-proof", AccountingRecoveryProof.REWARDED_TRACKING_RESOLVED))
        assertFalse(restarted.snapshot()!!.rewardedTrackingUncertain)
        assertEquals(PolicyRecordResult.DUPLICATE, restarted.rewardedDismissed(RewardedDismissal("failed-reward")))
        restarted.lessonCompleted(CompletionResult.Completed("lesson-post-uncertainty", 0))
        val h = requireNotNull(restarted.openTransition(InterstitialTransition("uncertainty-t", TransitionKind.LESSON_CONTINUE, "lesson-post-uncertainty")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), restarted.evaluate(h))
        f.clock.advance(1_200_000)
        assertEquals(PolicyDecision.Eligible, restarted.evaluate(h))
    }

    @Test fun utcMidnightResetsOnlyDailyCounterAfterGenuineElapsedTime() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("midnight")
        val p = f.committed(h, "before-midnight"); f.policy.presentationTerminated(p)
        f.clock.advance(500_000); f.lesson("lesson-before-midnight")
        val before = f.policy.snapshot()!!
        assertEquals(1, before.dailyCount); assertEquals(1, before.sessionCount); assertEquals(1, before.validActivities)
        f.clock.advance(86_400_000L - f.clock.wall % 86_400_000L)
        val after = f.policy.snapshot()!!
        assertEquals(before.utcDay + 1, after.utcDay)
        assertEquals(0, after.dailyCount)
        assertEquals(before.sessionCount, after.sessionCount)
        assertEquals(before.validActivities, after.validActivities)
        assertTrue(after.activeMillis >= before.activeMillis)
    }

    @Test fun smallWallClockSkewCannotAdvanceUtcDayEarly() = runBlocking {
        val f = Fixture()
        f.clock.wall = 101 * 86_400_000L - 3_000_500L
        f.enterSecondSession()
        assertEquals(100, f.policy.snapshot()!!.utcDay)
        f.clock.wall += 1_000 // Within permitted skew, but monotonic time has not reached midnight.
        assertEquals(100, f.policy.snapshot()!!.utcDay)
        f.clock.advance(500)
        assertEquals(101, f.policy.snapshot()!!.utcDay)
        val h = f.eligibleHandle("tiny-rollback")
        f.clock.wall-- // Even a small observed rollback fails closed.
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), f.policy.evaluate(h))
    }

    @Test fun cooldownUsesBackgroundElapsedAndSurvivesRecreation() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); f.eligibleHandle("old")
        f.policy.rewardedDismissed(RewardedDismissal("reward-x"))
        f.policy.foregroundChanged(false); f.clock.advance(599_999)
        val recreated = f.create(); recreated.foregroundChanged(true)
        recreated.lessonCompleted(CompletionResult.Completed("lesson-new", 0))
        val h = requireNotNull(recreated.openTransition(InterstitialTransition("new", TransitionKind.LESSON_CONTINUE, "lesson-new")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), recreated.evaluate(h))
        f.clock.advance(1)
        assertEquals(PolicyDecision.Eligible, recreated.evaluate(h))
        assertEquals(2, recreated.snapshot()!!.session)
    }

    @Test fun invalidIntervalAndTerminalWriteFailureLeaveLimitsConservative() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("interval")
        f.interval = 1_800_001 // The fixed interval no longer samples this source.
        val p = f.committed(h, "valid-p")
        f.store.failWrite = true
        assertEquals(PolicyDecision.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), f.policy.presentationTerminated(p))
        assertTrue(f.foundation.fullscreen.isAvailable())
        f.store.failWrite = false
        assertNull(f.create().snapshot())
        val restartedStore = Store().also { it.record = f.store.record }
        val restarted = f.create(restartedStore); restarted.foregroundChanged(true)
        assertEquals("valid-p", restarted.snapshot()!!.unresolvedPresentation)
        assertEquals(1, restarted.snapshot()!!.dailyCount)
    }

    @Test fun closedCommittedTransitionCannotInvokeAndAbortRestoresCounters() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("ended")
        val before = f.policy.snapshot()!!
        val p = f.committed(h, "ended-p")
        f.policy.closeTransition(h)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), f.policy.revalidateBeforeInvocation(p))
        assertEquals(PolicyDecision.Eligible, f.policy.abortNeverInvoked(p))
        assertEquals(before.activeMillis, f.policy.snapshot()!!.activeMillis)
        assertEquals(before.validActivities, f.policy.snapshot()!!.validActivities)
    }

    @Test fun transitionClosedDuringSuspendedEligibilityCannotCommit() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("race")
        f.entitlementBarrier = CompletableDeferred()
        val committing = async { f.policy.commit(h, "race-p") }
        withTimeout(10_000) { f.entitlementEntered.await() }
        f.policy.closeTransition(h)
        f.entitlementBarrier!!.complete(Unit)
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.INVALID_TRANSITION), committing.await())
        assertEquals(0, f.policy.snapshot()!!.dailyCount)
        assertTrue(f.foundation.fullscreen.isAvailable())
    }

    @Test fun cancellationBeforeDurableCommitReleasesGateAndPreservesCounts() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("cancel")
        f.entitlementBarrier = CompletableDeferred(); f.barrierAtCall = 2
        val committing = async { f.policy.commit(h, "cancel-p") }
        withTimeout(10_000) { f.entitlementEntered.await() }
        assertFalse(f.foundation.fullscreen.isAvailable())
        committing.cancelAndJoin()
        assertTrue(f.foundation.fullscreen.isAvailable())
        val state = f.policy.snapshot()!!
        assertEquals(0, state.dailyCount)
        assertEquals(2, state.validActivities)
        assertNull(state.unresolvedPresentation)
    }

    @Test fun cancellationDuringSuccessfulCommitDoesNotLosePermit() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        var proofGranted = false
        val authority = AccountingRecoveryAuthority { subject, id, proof -> proofGranted && subject == AccountingRecoverySubject.INTERSTITIAL &&
            id == "cancel-after-write-p" && proof == AccountingRecoveryProof.ABANDONED_NEVER_INVOKED }
        val policy = f.create(authority = authority); policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-cancel-after-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-cancel-after-b", 0))
        val h = requireNotNull(policy.openTransition(InterstitialTransition("cancel-after-t", TransitionKind.LESSON_CONTINUE, "lesson-cancel-after-b")))
        val before = policy.snapshot()!!
        lateinit var job: Deferred<InterstitialCommitResult>
        f.store.afterWrite = { record ->
            if (record.contains("\"presentationId\":\"cancel-after-write-p\"")) job.cancel()
        }
        job = async(start = CoroutineStart.LAZY) { policy.commit(h, "cancel-after-write-p") }
        job.start(); job.join()
        f.store.afterWrite = null
        assertTrue(job.isCancelled)
        assertFalse(f.foundation.fullscreen.isAvailable())
        assertEquals("cancel-after-write-p", policy.snapshot()!!.unresolvedPresentation)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), policy.recoverAbandonedPermit("cancel-after-write-p"))
        assertFalse(f.foundation.fullscreen.isAvailable())
        proofGranted = true
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), policy.recoverAbandonedPermit("wrong"))
        assertEquals(PolicyDecision.Eligible, policy.recoverAbandonedPermit("cancel-after-write-p"))
        assertTrue(f.foundation.fullscreen.isAvailable())
        val after = policy.snapshot()!!
        assertEquals(before.dailyCount, after.dailyCount)
        assertEquals(before.validActivities, after.validActivities)
        assertEquals(before.activeMillis, after.activeMillis)
        assertNull(after.unresolvedPresentation)
        assertEquals(InterstitialCommitResult.AlreadyCommitted, policy.commit(h, "cancel-after-write-p"))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), policy.recoverAbandonedPermit("cancel-after-write-p"))
    }

    @Test fun occupiedGateDiscardsUnobservableForegroundSpanAndCapacityFailsClosed() = runBlocking {
        val f = Fixture(); f.policy.foregroundChanged(true); f.clock.advance(100_000)
        val token = requireNotNull(f.foundation.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        f.clock.advance(300_000)
        assertEquals(0, f.policy.snapshot()!!.activeMillis)
        f.foundation.fullscreen.release(token); f.clock.advance(10_000)
        assertEquals(10_000, f.policy.snapshot()!!.activeMillis)

        val bounded = Fixture(); bounded.enterSecondSession(); val h = bounded.eligibleHandle("capacity")
        val ids = (0 until 4096).joinToString(",") { "\"p$it\"" }
        bounded.store.record = requireNotNull(bounded.store.record).replace("\"presentations\":[]", "\"presentations\":[$ids]")
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CAPACITY_EXHAUSTED), bounded.policy.evaluate(h))
    }

    @Test fun backgroundInvalidatesTransitionAndCannotCreateResumeOpportunity() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("background")
        f.policy.foregroundChanged(false); f.clock.advance(10_000); f.policy.foregroundChanged(true)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), f.policy.evaluate(h))
        assertIs<InterstitialCommitResult.Blocked>(f.policy.commit(h, "after-resume"))
        assertNull(f.policy.openTransition(InterstitialTransition("replayed", TransitionKind.LESSON_CONTINUE, "lesson-background-a")))
        assertEquals(0, f.policy.snapshot()!!.dailyCount)
        Unit
    }

    @Test fun explicitContinueAfterResumeCanUseAnUnconsumedLiveCompletion() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        f.lesson("lesson-still-a"); f.lesson("lesson-still-b")
        f.policy.foregroundChanged(false); f.clock.advance(10_000); f.policy.foregroundChanged(true)
        assertEquals(0, f.policy.snapshot()!!.dailyCount) // Resume itself never presents.
        val h = f.open("explicit-after-resume", "lesson-still-b")
        assertEquals(PolicyDecision.Eligible, f.policy.evaluate(h))
    }

    @Test fun provenNeverInvokedRecoveryRestoresPriorCounters() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("never")
        val before = f.policy.snapshot()!!
        f.store.ambiguous = true
        assertEquals(InterstitialCommitResult.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), f.policy.commit(h, "never-p"))
        val restartedStore = Store().also { it.record = f.store.record }
        val restarted = f.create(restartedStore, AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.INTERSTITIAL && id == "never-p" && proof == AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED }); restarted.foregroundChanged(true)
        assertEquals(PolicyDecision.Eligible, restarted.recoverAccounting("never-p", AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED))
        val after = restarted.snapshot()!!
        assertEquals(before.activeMillis, after.activeMillis)
        assertEquals(before.validActivities, after.validActivities)
        assertEquals(before.dailyCount, after.dailyCount)
        assertEquals(before.intervalMillis, after.intervalMillis)
    }

    @Test fun confirmedCompletionDuringUnresolvedAccountingIsNotLost() = runBlocking {
        for (abort in listOf(false, true)) {
            val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("pending-$abort")
            val before = f.policy.snapshot()!!
            val p = f.committed(h, "pending-p-$abort")
            assertEquals(PolicyRecordResult.COUNTED, f.lesson("lesson-during-$abort"))
            assertEquals(1, f.policy.snapshot()!!.validActivities)
            if (abort) f.policy.abortNeverInvoked(p) else f.policy.presentationTerminated(p)
            assertEquals(if (abort) before.validActivities + 1 else 1, f.policy.snapshot()!!.validActivities)
            assertEquals(PolicyRecordResult.DUPLICATE, f.lesson("lesson-during-$abort"))
        }
    }

    @Test fun failedLifecycleAndFullscreenStartNeverManufactureActiveTime() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("fault")
        val before = f.policy.snapshot()!!.activeMillis
        f.clock.advance(100_000); f.clock.wall += 5_000
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), f.policy.foregroundChanged(false))
        f.clock.wall -= 5_000; f.clock.advance(600_000)
        assertEquals(PolicyDecision.Eligible, f.policy.foregroundChanged(true))
        assertEquals(before, f.policy.snapshot()!!.activeMillis)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION), f.policy.evaluate(h))

        val g = Fixture(); g.policy.foregroundChanged(true); g.clock.advance(100_000); g.clock.wall += 5_000
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN), g.policy.fullscreenChanged("consent", true))
        g.clock.wall -= 5_000; g.clock.advance(500_000)
        assertEquals(PolicyDecision.Eligible, g.policy.fullscreenChanged("consent", false))
        assertEquals(0, g.policy.snapshot()!!.activeMillis)
        g.clock.advance(10_000); assertEquals(10_000, g.policy.snapshot()!!.activeMillis)

        val c = Fixture(); c.policy.foregroundChanged(true); c.clock.advance(100_000); c.clock.cancel = true
        assertFailsWith<CancellationException> { c.policy.foregroundChanged(false) }
        c.clock.cancel = false; c.clock.advance(600_000); c.policy.foregroundChanged(true)
        assertEquals(0, c.policy.snapshot()!!.activeMillis)
    }

    @Test fun rewardedPresentationMarkerSurvivesRecreationWithoutStartingCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("reward-marker")
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedPresentationStarted("rewarded-show"))
        assertEquals(PolicyRecordResult.DUPLICATE, f.policy.rewardedPresentationStarted("rewarded-show"))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_UNRESOLVED), f.policy.evaluate(h))
        assertEquals(1, f.policy.snapshot()!!.unresolvedRewarded)
        val recreated = f.create(); recreated.foregroundChanged(true)
        recreated.lessonCompleted(CompletionResult.Completed("lesson-after-recreate", 0))
        val next = requireNotNull(recreated.openTransition(InterstitialTransition("after-recreate", TransitionKind.LESSON_CONTINUE, "lesson-after-recreate")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_UNRESOLVED), recreated.evaluate(next))
        assertEquals(PolicyRecordResult.COUNTED, recreated.rewardedDismissed(RewardedDismissal("rewarded-show")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), recreated.evaluate(next))
        f.clock.advance(1_200_000)
        assertEquals(PolicyDecision.Eligible, recreated.evaluate(next))
    }

    @Test fun untrackableRewardedDismissalFailsClosed() = runBlocking {
        val f = Fixture(); f.enterSecondSession(); val h = f.eligibleHandle("invalid-reward")
        assertEquals(PolicyRecordResult.INVALID, f.policy.rewardedDismissed(RewardedDismissal("")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_UNRESOLVED), f.policy.evaluate(h))
        assertTrue(f.policy.snapshot()!!.rewardedTrackingUncertain)
        val recreated = f.create(); recreated.foregroundChanged(true)
        recreated.lessonCompleted(CompletionResult.Completed("lesson-after-invalid", 0))
        val next = requireNotNull(recreated.openTransition(InterstitialTransition("after-invalid", TransitionKind.LESSON_CONTINUE, "lesson-after-invalid")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_UNRESOLVED), recreated.evaluate(next))

        val g = Fixture(); g.enterSecondSession(); val before = g.eligibleHandle("clock-reward")
        g.clock.wall += 5_000
        assertEquals(PolicyRecordResult.BLOCKED, g.policy.rewardedDismissed(RewardedDismissal("reward-clock")))
        g.clock.wall -= 5_000
        assertEquals(PolicyDecision.Blocked(PolicyBlock.STORAGE_UNAVAILABLE), g.policy.evaluate(before))
        assertNull(g.create().snapshot())
    }

    @Test fun onlyVerifiedNeverInvokedRewardedMarkerCanClearWithoutCooldown() = runBlocking {
        val f = Fixture(); f.enterSecondSession()
        assertEquals(PolicyRecordResult.COUNTED, f.policy.rewardedPresentationStarted("not-shown"))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING), f.policy.rewardedNeverInvoked("not-shown"))
        val verified = f.create(f.store, AccountingRecoveryAuthority { subject, id, proof -> subject == AccountingRecoverySubject.REWARDED && id == "not-shown" && proof == AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED })
        verified.foregroundChanged(true)
        assertEquals(PolicyDecision.Eligible, verified.rewardedNeverInvoked("not-shown"))
        verified.lessonCompleted(CompletionResult.Completed("lesson-verified-a", 0))
        verified.lessonCompleted(CompletionResult.Completed("lesson-verified-b", 0))
        val h = requireNotNull(verified.openTransition(InterstitialTransition("verified", TransitionKind.LESSON_CONTINUE, "lesson-verified-b")))
        assertEquals(PolicyDecision.Eligible, verified.evaluate(h))
        assertEquals(PolicyRecordResult.DUPLICATE, verified.rewardedDismissed(RewardedDismissal("not-shown")))
    }
}
