package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlin.test.*

class RewardedCoordinatorTest {
    private val lesson = Lesson("locked", "arrays", "Locked", 1, 0, "")
    private val other = Lesson("other", "arrays", "Other", 2, 0, "")
    private class Storage : MonetizationStorage {
        var value: String? = null
        var failRead = false
        var failWrite = false
        var writeThenFail = false
        var writeCount = 0
        var failOnWrite: Int? = null
        var failProgressAfterApplication = false
        private var readsUntilFailure: Int? = null
        override fun read(): String? {
            readsUntilFailure?.let { remaining ->
                if (remaining == 0) { failRead = true; readsUntilFailure = null }
                else readsUntilFailure = remaining - 1
            }
            check(!failRead)
            return value
        }
        override fun write(record: String) {
            writeCount++
            if (writeThenFail || failOnWrite == writeCount) { value = record; error("ambiguous") }
            check(!failWrite)
            value = record
            if (failProgressAfterApplication && record.contains("\"rewardEvents\":[\"event-1\"]")) {
                failProgressAfterApplication = false
                // Exact history confirmation succeeds; the following progress read fails.
                readsUntilFailure = 1
            }
        }
    }
    private class Gateway : RewardedPresentationGateway<Any, Any> {
        override var commercial = true
        override var provenance = RewardProvenance.GOOGLE_REWARDED_SDK
        var ready = true
        var available = true
        var valid = true
        var throwShow = false
        var throwLoad = false
        var onLoad: suspend () -> Unit = {}
        var loadBarrier: CompletableDeferred<Unit>? = null
        val callbacks = mutableListOf<Pair<() -> Unit, (PresentationTerminal) -> Unit>>()
        val presentations = Channel<Unit>(Channel.UNLIMITED)
        override fun initialized() = ready
        override suspend fun load(): Any? { loadBarrier?.await(); onLoad(); if (throwLoad) error("load failed"); return if (available) Any() else null }
        override fun usable(ad: Any) = valid
        override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) {
            callbacks += earned to terminal
            check(presentations.trySend(Unit).isSuccess)
            if (throwShow) error("ambiguous show")
        }
    }
    private class AtomicGateway(private val delegate: Gateway) : AtomicRewardedPresentationGateway<Any, Any> {
        var beforeFinalCheck: () -> Unit = {}
        var capturedCheck: (() -> Boolean)? = null
        override val commercial get() = delegate.commercial
        override val provenance get() = delegate.provenance
        override fun initialized() = delegate.initialized()
        override suspend fun load() = delegate.load()
        override fun usable(ad: Any) = delegate.usable(ad)
        override fun show(ad: Any, host: Any, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) = delegate.show(ad, host, earned, terminal)
        override fun showIfCurrent(ad: Any, host: Any, ids: RewardedIds, current: () -> Boolean,
            earned: () -> Unit, terminal: (PresentationTerminal) -> Unit): RewardedInvocation {
            capturedCheck = current
            beforeFinalCheck()
            if (!current()) return RewardedInvocation.NEVER_INVOKED
            delegate.show(ad, host, earned, terminal)
            return RewardedInvocation.STARTED
        }
    }
    private inner class Fixture(
        config: AdvertisingConfiguration = AdvertisingConfiguration.ENABLED,
        platform: AdvertisingPlatform = AdvertisingPlatform.SUPPORTED,
        tracking: RewardedTrackingBoundary? = null
    ) {
        val storage = Storage()
        var catalogAvailable = true
        val content = object : ContentRepository {
            override suspend fun getLessonById(id: String) = if (catalogAvailable) listOf(lesson, other).find { it.id == id } else null
            override suspend fun getTopics() = emptyList<Topic>()
            override suspend fun getLessonsByTopic(topicId: String) = emptyList<Lesson>()
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = emptyList<Question>()
            override suspend fun getQuestionsByLessonId(lessonId: String) = emptyList<Question>()
        }
        var premium = false
        var premiumFailure = false
        var onPremiumCheck: () -> Unit = {}
        val repo = MonetizationRepository(content, storage, MonetizationClock { 1_000_000L },
            PremiumEntitlementProvider { onPremiumCheck(); if (premiumFailure) error("premium unavailable") else premium })
        val graph = AdvertisingFoundation()
        var entitlement = CommercialEntitlement.VERIFIED_NON_PREMIUM
        var entitlementCalls = 0
        var entitlementBarrier: CompletableDeferred<Unit>? = null
        val eligibilityEntered = CompletableDeferred<Unit>()
        val ads = AdvertisingCoordinator(config, platform, AdvertisingConsent.UNKNOWN,
            CommercialEntitlementProvider { entitlementCalls++; if (entitlementCalls > 1) entitlementBarrier?.let { eligibilityEntered.complete(Unit); it.await() }; entitlement }, graph.fullscreen, graph.requestPermission)
        val gateway = Gateway()
        var currentHost: Any? = Any()
        var sequence = 0
        var timestamp = 123L
        var timestampReads = 0
        val target = PassTarget(PassKind.LESSON, "locked")
        val owner = RewardedProcessOwner(ads, graph.fullscreen, repo, content, gateway, { currentHost },
            RewardedIdSource { val n = ++sequence; RewardedIds("session-$n", "presentation-$n", "event-$n") },
            MonetizationClock { timestampReads++; timestamp }, Dispatchers.Unconfined, tracking)
        val coordinator = owner.coordinator
        init { graph.requestPermission.update(AdvertisingConsent.GRANTED) }
        suspend fun prepare() { assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(target)) }
        suspend fun waitFor(predicate: (RewardedState) -> Boolean) = withTimeout(10_000) { coordinator.state.first(predicate) }
    }

    @Test fun commercialPreloadDoesNotReserveAndIsReused(): Unit = runBlocking {
        val f = Fixture()
        f.prepare()
        var loads = 0
        f.gateway.onLoad = { loads++ }
        f.coordinator.prepareAd()
        assertEquals(1, loads)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(0, f.repo.progress(f.target).earned)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target).phase)
        assertEquals(1, loads)
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        withTimeout(10_000) { while (loads < 2) yield() }
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(0, f.repo.progress(f.target).earned)
    }

    @Test fun authorizesAndBindsBeforeShowAndSettlesTwoRewards() = runBlocking {
        val f = Fixture(); f.prepare()
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target).phase)
        val binding = f.repo.rewardRecoverySnapshot()
        assertEquals("session-1", binding.sessionId); assertEquals("presentation-1", binding.presentationId); assertEquals("event-1", binding.eventId)
        f.gateway.callbacks[0].first(); f.waitFor { it.settlementConfirmed }
        f.gateway.callbacks[0].second(PresentationTerminal.DISMISSED); f.waitFor { it.phase == RewardedPhase.COMPLETED }
        assertEquals(1, f.repo.progress(f.target).earned)
        f.coordinator.acquire(f.target)
        assertEquals(RewardedIds("session-2", "presentation-2", "event-2"), f.coordinator.state.value.ids)
        f.gateway.callbacks[1].second(PresentationTerminal.DISMISSED); f.waitFor { it.phase == RewardedPhase.IDLE }
        f.gateway.callbacks[1].first()
        withTimeout(10_000) { while (f.repo.progress(f.target).expiresAtMillis == null) yield() }
        assertEquals(44_200_000L, f.repo.progress(f.target).expiresAtMillis)
        assertEquals(0, f.repo.progress(f.target).earned)
    }

    @Test fun activationBeforeDismissalRetainsOriginalSettlementIdentity() = runBlocking {
        val f = Fixture(); f.prepare()
        f.coordinator.acquire(f.target)
        f.gateway.callbacks[0].first(); f.waitFor { it.settlementConfirmed }
        f.gateway.callbacks[0].second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }

        f.coordinator.acquire(f.target)
        f.gateway.callbacks[1].first(); f.waitFor { it.settlementConfirmed }
        assertNull(f.repo.rewardRecoverySnapshot().lessonId)
        assertEquals(44_200_000L, f.repo.progress(f.target).expiresAtMillis)
        f.gateway.callbacks[1].second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }
        f.gateway.callbacks[1].first()
        assertEquals(0, f.repo.progress(f.target).earned)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(RewardedPhase.COMPLETED, f.coordinator.state.value.phase)
    }

    @Test fun trackingReceivesExactIdsBeforeShowAndDismissalBeforeGateRelease() = runBlocking {
        val calls = mutableListOf<String>()
        lateinit var f: Fixture
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds): Boolean {
                assertTrue(f.gateway.callbacks.isEmpty())
                assertEquals("presentation-1", f.repo.rewardRecoverySnapshot().presentationId)
                calls += "start:${ids.sessionId}:${ids.presentationId}:${ids.eventId}"
                return true
            }
            override suspend fun neverInvoked(ids: RewardedIds) { calls += "never:${ids.presentationId}" }
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) {
                assertFalse(f.graph.fullscreen.isAvailable())
                calls += "terminal:${ids.presentationId}:$result"
            }
        }
        f = Fixture(tracking = tracking); f.prepare()
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target).phase)
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.IDLE }
        assertEquals(listOf("start:session-1:presentation-1:event-1", "terminal:presentation-1:DISMISSED"), calls)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun unavailableTrackingDoesNotInvokeAndResolvesNeverInvokedAfterGateRelease() = runBlocking {
        lateinit var f: Fixture
        val calls = mutableListOf<String>()
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds): Boolean { calls += "start:${ids.presentationId}"; return false }
            override suspend fun neverInvoked(ids: RewardedIds) {
                assertTrue(f.graph.fullscreen.isAvailable())
                calls += "never:${ids.presentationId}"
            }
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) { fail("No presentation occurred") }
        }
        f = Fixture(tracking = tracking); f.prepare()
        assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertEquals(listOf("start:presentation-1", "never:presentation-1"), calls)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun changedReservationDuringTrackingCannotInvoke() = runBlocking {
        lateinit var f: Fixture
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds): Boolean {
                assertEquals(RewardSessionResult.CANCELLED, f.repo.cancelRewardSession(f.target, ids.sessionId))
                return true
            }
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) { fail("No presentation occurred") }
        }
        f = Fixture(tracking = tracking); f.prepare()
        assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun failedTerminalTrackingRemainsRecoverableAfterRewardSettlement() = runBlocking {
        var failTracking = true
        var terminalCalls = 0
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) {
                terminalCalls++
                if (failTracking) error("tracking storage unavailable")
            }
        }
        val f = Fixture(tracking = tracking); f.prepare()
        f.coordinator.acquire(f.target)
        f.gateway.callbacks.single().first()
        f.waitFor { it.settlementConfirmed }
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED && it.sessionUnresolved }
        assertTrue(f.graph.fullscreen.isAvailable())
        assertEquals(1, f.repo.progress(f.target).earned)
        failTracking = false
        assertEquals(RewardedPhase.COMPLETED, f.coordinator.recover().phase)
        assertEquals(2, terminalCalls)
        assertEquals(1, f.repo.progress(f.target).earned)
        assertEquals(1, f.gateway.callbacks.size)
    }

    @Test fun suppressedRewardedSequenceKeepsExactRecoveryOwnershipAcrossPartialSuccess() = runBlocking {
        val f = Fixture()
        val storage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(storage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true })
        var handoffAllowed = false
        var handoffs = 0
        var terminalRecords = 0
        val ids = RewardedIds("session-original", "presentation-original", "event-original")
        val sequence = RewardedPolicySequence(1, ids.presentationId)
        val producer = object : RewardedPolicySequenceProducer {
            override suspend fun allocate(ids: RewardedIds) = sequence
            override suspend fun retainForRecovery(ids: RewardedIds, sequence: RewardedPolicySequence, result: PresentationTerminal): Boolean {
                assertEquals(RewardedIds("session-original", "presentation-original", "event-original"), ids)
                assertEquals(RewardedPolicySequence(1, "presentation-original"), sequence)
                assertEquals(PresentationTerminal.DISMISSED, result)
                handoffs++
                return handoffAllowed
            }
        }
        val suppression = object : DurableInterstitialSuppression {
            override suspend fun begin(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) { fail("Already invoked") }
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) { terminalRecords++ }
        }
        val tracking = PolicyRewardedTracking(policy, producer, suppression)
        assertTrue(tracking.beforeInvocation(ids))
        assertFailsWith<IllegalStateException> { tracking.terminal(ids, PresentationTerminal.DISMISSED) }
        assertFailsWith<IllegalStateException> { tracking.neverInvoked(ids) }
        assertEquals(1, terminalRecords); assertEquals(1, handoffs)
        handoffAllowed = true
        tracking.terminal(ids, PresentationTerminal.DISMISSED)
        assertEquals(1, terminalRecords); assertEquals(2, handoffs)
        tracking.terminal(ids, PresentationTerminal.DISMISSED)
        assertEquals(1, terminalRecords); assertEquals(2, handoffs)
    }

    @Test fun acknowledgedNeverInvokedReleasesOriginalReservationAfterRestart(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val storage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(1_000, 1_000, "boot") },
            InterstitialIntervalSource { 1_200_000 }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
        assertTrue(policy.initializeVerifiedFreshCutover())
        val ids = journal.next()
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
        assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
        val sequence = assertNotNull(journal.allocate(ids))
        assertTrue(journal.recordResolution(ids, sequence, RewardedSequenceFact.NEVER_INVOKED))
        assertEquals(PolicyRecordResult.COUNTED, policy.resolveRewardedSequence(sequence, RewardedSequenceFact.NEVER_INVOKED))
        assertTrue(journal.acknowledgeResolution(ids, sequence, RewardedSequenceFact.NEVER_INVOKED))
        val restored = DurableRewardedSequences(storage) { error("existing namespace") }
        val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, AtomicGateway(f.gateway),
            { f.currentHost }, restored, MonetizationClock { 123 }, Dispatchers.Unconfined, PolicyRewardedTracking(policy, restored)).coordinator
        assertEquals(RewardedPhase.IDLE, coordinator.recover().phase)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(RewardedPhase.IDLE, coordinator.recover().phase)
        assertEquals(0, f.repo.progress(f.target).earned)
    }

    @Test fun earnedReplayDoesNotRequireAdvertisingAdmissionOrPolicyRecovery(): Unit = runBlocking {
        val f = Fixture(config = AdvertisingConfiguration.DISABLED); f.prepare()
        val storage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val policyStorage = object : InterstitialPolicyStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { error("clock unavailable") },
            InterstitialIntervalSource { 1_200_000 }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(false, false, false) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
        val ids = journal.next()
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
        assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
        assertNotNull(journal.allocate(ids))
        assertTrue(journal.recordEarned(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, AtomicGateway(f.gateway),
            { f.currentHost }, journal, MonetizationClock { 123 }, Dispatchers.Unconfined, PolicyRewardedTracking(policy, journal)).coordinator
        assertTrue(coordinator.recoverEarnedEvidence())
        assertTrue(coordinator.recoverEarnedEvidence())
        assertEquals(1, f.repo.progress(f.target).earned)
        assertTrue(f.gateway.callbacks.isEmpty())
    }

    @Test fun recordedEarnedCallbackRecoversOnlyItsOriginalRepositoryBinding(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val storage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val ids = journal.next()
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
        assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
        assertNotNull(journal.allocate(ids))
        assertFalse(journal.recordEarned(ids.copy(eventId = "unrelated"), 123L, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(journal.recordEarned(ids, 123L, RewardProvenance.GOOGLE_OFFICIAL_TEST_AD))
        assertTrue(journal.recordEarned(ids, 123L, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(journal.recordEarned(ids, 123L, RewardProvenance.GOOGLE_OFFICIAL_TEST_AD))
        assertTrue(journal.recoverEarned(f.repo))
        assertEquals(1, f.repo.progress(f.target).earned)
        assertFalse(journal.recoverEarned(f.repo))
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun olderRecordedCallbackReplaysAfterProducerAndRepositoryRecreation(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val storage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val originals = mutableListOf<RewardedIds>()
        repeat(2) {
            val ids = journal.next(); originals += ids
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
            assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
            val seq = assertNotNull(journal.allocate(ids))
            assertTrue(journal.recordResolution(ids, seq, RewardedSequenceFact.DISMISSED))
            assertTrue(journal.acknowledgeResolution(ids, seq, RewardedSequenceFact.DISMISSED))
            assertTrue(f.repo.closeRewardPresentation(f.target, ids))
        }
        assertTrue(journal.recordEarned(originals[0], 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        val restored = DurableRewardedSequences(storage) { error("existing namespace must be retained") }
        val repo = MonetizationRepository(f.content, f.storage, MonetizationClock { 1_000_000L }, PremiumEntitlementProvider { false })
        assertTrue(restored.recoverEarned(repo))
        assertEquals(1, repo.progress(f.target).earned)
        assertFalse(restored.recoverEarned(repo)) // Settled historical producer entry was compacted.
        assertFalse(restored.recordEarned(originals[0], 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertTrue(restored.recordEarned(originals[1], 124, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertEquals(1, repo.progress(f.target).earned)
    }

    @Test fun missingEarnedTimestampRemainsUnresolvedWithoutGrant(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val storage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val ids = journal.next()
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
        assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
        assertNotNull(journal.allocate(ids))
        assertTrue(journal.recordEarned(ids, null, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(journal.recoverEarned(f.repo))
        assertEquals(0, f.repo.progress(f.target).earned)
        assertEquals(ids.sessionId, f.repo.rewardRecoverySnapshot().sessionId)
    }

    @Test fun priorUnallocatedRewardReservationRecoversWithoutInventingReward() = runBlocking {
        for (bound in listOf(false, true)) {
            val f = Fixture(); f.prepare()
            val storage = object : RewardedSequenceStorage {
                var record: String? = null
                override fun read() = record
                override fun write(record: String) { this.record = record }
            }
            val prior = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"; var current = prior
            val authority = object : AdvertisingProcessAuthority {
                override val currentIdentity get() = current
                override fun verifiesPreviousOwner(identity: String) = identity == prior && current != prior
            }
            val journal = DurableRewardedSequences(storage, authority) { "0123456789abcdef0123456789abcdef" }
            val policyStorage = object : InterstitialPolicyStorage {
                var record: String? = null
                override fun read() = record
                override fun write(record: String) { this.record = record }
            }
            val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000, "boot") },
                InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
                InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
                PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
            assertTrue(policy.initializeVerifiedFreshCutover()); assertTrue(journal.initializeCleanBaseline(0))
            val ids = journal.next()
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
            if (bound) assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
            val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, AtomicGateway(f.gateway),
                { f.currentHost }, journal, MonetizationClock { 123 }, Dispatchers.Unconfined, PolicyRewardedTracking(policy, journal)).coordinator
            assertEquals(RewardedPhase.RECOVERY_REQUIRED, coordinator.recover().phase)
            current = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            assertEquals(RewardedPhase.IDLE, coordinator.recover().phase)
            assertNull(journal.unbound()); assertNull(f.repo.rewardRecoverySnapshot().sessionId)
            assertEquals(0, f.repo.progress(f.target).earned)
        }
    }

    @Test fun priorProcessRewardRecoveryReplaysOnlyRecordedEarnedEvidence() = runBlocking {
        for (earned in listOf(false, true)) {
            val f = Fixture(); f.prepare()
            val storage = object : RewardedSequenceStorage {
                var record: String? = null
                override fun read() = record
                override fun write(record: String) { this.record = record }
            }
            val prior = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
            var current = prior
            val authority = object : AdvertisingProcessAuthority {
                override val currentIdentity get() = current
                override fun verifiesPreviousOwner(identity: String) = identity == prior && current != prior
            }
            val journal = DurableRewardedSequences(storage, authority) { "0123456789abcdef0123456789abcdef" }
            val policyStorage = object : InterstitialPolicyStorage {
                var record: String? = null
                override fun read() = record
                override fun write(record: String) { this.record = record }
            }
            val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000, "boot") },
                InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
                InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
                PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
            assertTrue(policy.initializeVerifiedFreshCutover()); assertTrue(journal.initializeCleanBaseline(0))
            val ids = journal.next()
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
            assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
            val sequence = assertNotNull(journal.allocate(ids))
            assertEquals(PolicyRecordResult.COUNTED, policy.rewardedPresentationStarted(sequence))
            if (earned) assertTrue(journal.recordEarned(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
            assertFalse(journal.recordPreviousProcessEnded())
            current = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            assertTrue(journal.recordPreviousProcessEnded())
            val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, AtomicGateway(f.gateway),
                { f.currentHost }, journal, MonetizationClock { 123 }, Dispatchers.Unconfined,
                PolicyRewardedTracking(policy, journal)).coordinator
            assertEquals(RewardedPhase.IDLE, coordinator.recover().phase)
            assertEquals(if (earned) 1 else 0, f.repo.progress(f.target).earned)
            assertNull(f.repo.rewardRecoverySnapshot().sessionId)
            assertEquals(RewardedPhase.IDLE, coordinator.recover().phase)
            assertEquals(if (earned) 1 else 0, f.repo.progress(f.target).earned)
        }
    }

    @Test fun atomicRewardedGatewayRejectsAdRevokedAtInvocation(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val producerStorage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
            PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
        assertTrue(policy.initializeVerifiedFreshCutover())
        assertTrue(journal.initializeCleanBaseline(0))
        val gateway = AtomicGateway(f.gateway)
        gateway.beforeFinalCheck = { f.gateway.valid = false }
        val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, gateway,
            { f.currentHost }, journal, MonetizationClock { 123L }, Dispatchers.Unconfined,
            PolicyRewardedTracking(policy, journal)).coordinator
        assertEquals(RewardedPhase.BLOCKED, coordinator.acquire(f.target).phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertFalse(assertNotNull(gateway.capturedCheck).invoke())
        assertNull(journal.pending())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun durableIdentityCanRecoverAfterVerifiedPreInvocationAbort(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val producerStorage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
            PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
        assertTrue(policy.initializeVerifiedFreshCutover())
        assertTrue(journal.initializeCleanBaseline(0))
        val tracking = PolicyRewardedTracking(policy, journal)
        val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, AtomicGateway(f.gateway),
            { f.currentHost }, journal, MonetizationClock { 123L }, Dispatchers.Unconfined, tracking).coordinator
        f.gateway.onLoad = { f.currentHost = Any() }
        assertEquals(RewardedPhase.BLOCKED, coordinator.acquire(f.target).phase)
        assertNull(journal.unbound())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        f.gateway.onLoad = { }
        assertEquals(RewardedPhase.PRESENTING, coordinator.acquire(f.target).phase)
        assertTrue(assertNotNull(coordinator.state.value.ids).presentationId.contains("-2-p"))
    }

    @Test fun durableRewardedCoordinatorUsesOriginalIdsAcrossPolicyAndProgress(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val producerStorage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
            PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
        assertTrue(policy.initializeVerifiedFreshCutover())
        assertTrue(journal.initializeCleanBaseline(0))
        val tracking = PolicyRewardedTracking(policy, journal)
        val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, AtomicGateway(f.gateway),
            { f.currentHost }, journal, MonetizationClock { 123L }, Dispatchers.Unconfined, tracking).coordinator
        val started = coordinator.acquire(f.target)
        assertEquals(RewardedPhase.PRESENTING, started.phase)
        val original = assertNotNull(started.ids)
        assertEquals(original, journal.pending()?.ids)
        f.gateway.callbacks.single().first()
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        withTimeout(10_000) { coordinator.state.first { it.phase == RewardedPhase.COMPLETED } }
        assertNull(journal.pending())
        assertEquals(1, f.repo.progress(f.target).earned)
        assertEquals(0, policy.snapshot()!!.unresolvedRewarded)
    }

    @Test fun issuedIdentityRecoveryCannotCrossARewardReservation(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        val storage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        val original = journal.next()
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, original.sessionId))
        assertFalse(journal.recoverUnbound(f.repo))
        assertEquals(original, journal.unbound())
        assertEquals(RewardSessionResult.CANCELLED, f.repo.cancelRewardSession(f.target, original.sessionId))
        assertTrue(journal.recoverUnbound(f.repo))
        assertNull(journal.unbound())
        assertNotEquals(original, journal.next())
    }

    @Test fun durableRewardedIdentityRequiresItsMatchingTrackingProducer(): Unit {
        val f = Fixture()
        val storage = object : RewardedSequenceStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        }
        val journal = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }
        assertFailsWith<IllegalArgumentException> {
            RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, f.gateway, { f.currentHost },
                journal, MonetizationClock { 123L }, Dispatchers.Unconfined)
        }
    }

    @Test fun recordedRewardedFactRecoversOriginalSequenceAfterRestart(): Unit = runBlocking {
        val f = Fixture()
        val producerStorage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        fun policy(authority: RewardedSequenceAuthority) = InterstitialPolicy(policyStorage,
            InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") }, InterstitialIntervalSource { 1_200_000L },
            f.ads, f.graph.fullscreen, InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, rewardedSequenceAuthority = authority)
        val first = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        val ids = first.next()
        val sequence = assertNotNull(first.allocate(ids))
        assertEquals(PolicyRecordResult.COUNTED, policy(first).rewardedPresentationStarted(sequence))
        val unknown = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        assertFalse(PolicyRewardedTracking(policy(unknown), unknown).recoverDurable())
        assertNull(unknown.pending()?.fact)
        assertTrue(first.recordResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        val recovered = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        val recoveredPolicy = policy(recovered)
        assertTrue(PolicyRewardedTracking(recoveredPolicy, recovered).recoverDurable())
        assertNull(recovered.pending())
        assertEquals(PolicyRecordResult.UNCONFIRMED, recovered.recoverRecorded(recoveredPolicy))
        assertEquals(0, recoveredPolicy.snapshot()!!.unresolvedRewarded)
    }

    @Test fun journaledRewardedTrackingResolvesOriginalSequence(): Unit = runBlocking {
        val f = Fixture()
        val producerStorage = object : RewardedSequenceStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val journal = DurableRewardedSequences(producerStorage) { "0123456789abcdef0123456789abcdef" }
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
            PolicyLessonValidator { true }, rewardedSequenceAuthority = journal)
        val tracking = PolicyRewardedTracking(policy, journal)
        val ids = journal.next()
        assertTrue(tracking.beforeInvocation(ids))
        assertEquals(ids, journal.pending()?.ids)
        tracking.terminal(ids, PresentationTerminal.DISMISSED)
        assertNull(journal.pending())
        assertEquals(0, policy.snapshot()!!.unresolvedRewarded)
        assertEquals(2L, journal.allocate(journal.next())?.number)
    }

    @Test fun durableRewardedFactPrecedesPolicyAndSurvivesFailedAcknowledgement(): Unit = runBlocking {
        val f = Fixture()
        val storage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val ids = RewardedIds("durable-session", "durable-presentation", "durable-event")
        val sequence = RewardedPolicySequence(1, ids.presentationId)
        var recordedFact: RewardedSequenceFact? = null
        var allowAck = false
        var acknowledgements = 0
        val producer = object : DurableRewardedPolicySequenceProducer {
            override suspend fun allocate(ids: RewardedIds): RewardedPolicySequence? = sequence.takeIf { ids == RewardedIds("durable-session", "durable-presentation", "durable-event") }
            override suspend fun recordResolution(ids: RewardedIds, sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean {
                if (ids != RewardedIds("durable-session", "durable-presentation", "durable-event") || sequence != RewardedPolicySequence(1, ids.presentationId)) return false
                if (recordedFact != null && recordedFact != fact) return false
                recordedFact = fact
                return true
            }
            override suspend fun acknowledgeResolution(ids: RewardedIds, sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean {
                acknowledgements++
                return allowAck && ids.presentationId == sequence.presentationId && recordedFact == fact
            }
        }
        val policy = InterstitialPolicy(storage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) }, PolicyQuestionValidator { true },
            PolicyLessonValidator { true }, rewardedSequenceAuthority = RewardedSequenceAuthority { actual, observed ->
                actual == sequence && (observed == RewardedSequenceFact.START || recordedFact == observed)
            })
        val tracking = PolicyRewardedTracking(policy, producer)
        assertTrue(tracking.beforeInvocation(ids))
        assertFailsWith<IllegalStateException> { tracking.terminal(ids, PresentationTerminal.DISMISSED) }
        assertEquals(RewardedSequenceFact.DISMISSED, recordedFact)
        assertEquals(0, policy.snapshot()!!.unresolvedRewarded)
        allowAck = true
        tracking.terminal(ids, PresentationTerminal.DISMISSED)
        assertEquals(2, acknowledgements)
    }

    @Test fun policyTrackingUsesOriginalPresentationAndRecordsOnlyActualDismissal() = runBlocking {
        val f = Fixture(); f.prepare()
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        }
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(8_640_000_000L, 10_000L, "boot") },
            InterstitialIntervalSource { 1_200_000L }, f.ads, f.graph.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true },
            rewardedSequenceAuthority = RewardedSequenceAuthority { sequence, _ -> sequence.number == 1L && sequence.presentationId == "presentation-1" })
        val tracking = PolicyRewardedTracking(policy, RewardedPolicySequenceProducer { ids -> RewardedPolicySequence(1, ids.presentationId) })
        val coordinator = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, f.gateway, { f.currentHost },
            RewardedIdSource { RewardedIds("session-1", "presentation-1", "event-1") }, MonetizationClock { 123L },
            Dispatchers.Unconfined, tracking).coordinator
        assertEquals(RewardedPhase.PRESENTING, coordinator.acquire(f.target).phase)
        assertEquals(1, policy.snapshot()!!.unresolvedRewarded)
        assertTrue(requireNotNull(policyStorage.record).contains("presentation-1"))
        assertTrue(requireNotNull(policyStorage.record).contains("\"lastRewardedDismissal\":null"))
        f.gateway.callbacks.single().first()
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        withTimeout(10_000) { coordinator.state.first { it.phase == RewardedPhase.COMPLETED } }
        assertEquals(0, policy.snapshot()!!.unresolvedRewarded)
        assertTrue(requireNotNull(policyStorage.record).contains("\"lastRewardedDismissal\":10000"))
        assertEquals(1, f.repo.progress(f.target).earned)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun learnRewardedOwnerRejectsConcurrentTargetsAndOutlivesModalScope() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking); f.prepare()
        val process = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val modal = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val learn = LearnRewardedProcess(f.owner, process)
        modal.launch { assertTrue(learn.request(f.target.id)) }.join()
        assertEquals("locked", learn.targetLessonId.value)
        f.waitFor { it.phase == RewardedPhase.PRESENTING }
        withTimeout(10_000) {
            f.gateway.presentations.receive()
        }
        assertEquals(RewardedPhase.PRESENTING, learn.state.value.phase)
        assertFalse(learn.request("other"))
        modal.cancel()
        f.gateway.callbacks.single().first()
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }
        assertEquals(1, f.repo.progress(f.target).earned)
        assertEquals("locked", learn.targetLessonId.value)
        assertTrue(learn.request("locked")) // A separate explicit action starts the second ad.
        f.waitFor { it.phase == RewardedPhase.PRESENTING }
        withTimeout(10_000) {
            f.gateway.presentations.receive()
        }
        assertEquals(2, f.gateway.callbacks.size)
        f.gateway.callbacks[1].first()
        f.gateway.callbacks[1].second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }
        assertEquals(44_200_000L, f.repo.progress(f.target).expiresAtMillis)
        process.cancel()
    }

    @Test fun learnRewardedOwnerRejectsOfficialTestGatewayBeforeSelectionOrLoad() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking)
        f.gateway.provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
        val process = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val learn = LearnRewardedProcess(f.owner, process)
        assertFalse(learn.canRequest(f.target.id))
        assertFalse(learn.request(f.target.id))
        assertEquals(0, f.storage.writeCount)
        assertTrue(f.gateway.callbacks.isEmpty())
        process.cancel()
    }

    @Test fun disabledAdvertisingFailsPreflightBeforeTargetSelection() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(config = AdvertisingConfiguration.DISABLED, tracking = tracking)
        val process = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val learn = LearnRewardedProcess(f.owner, process)
        assertFalse(learn.verifyAvailability(f.target.id))
        assertEquals(0, f.storage.writeCount)
        assertTrue(f.gateway.callbacks.isEmpty())
        process.cancel()
    }

    @Test fun eligibilityAndHostFailuresNeverPresent() = runBlocking {
        for (kind in 0..8) {
            val f = when (kind) { 0 -> Fixture(config = AdvertisingConfiguration.DISABLED); 1 -> Fixture(platform = AdvertisingPlatform.UNSUPPORTED); else -> Fixture() }
            f.prepare()
            when (kind) {
                2 -> f.graph.requestPermission.update(AdvertisingConsent.DENIED)
                3 -> f.entitlement = CommercialEntitlement.UNKNOWN
                4 -> f.entitlement = CommercialEntitlement.VERIFIED_PREMIUM
                5 -> f.gateway.ready = false
                6 -> f.currentHost = null
                7 -> f.gateway.commercial = false
                8 -> f.gateway.provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
            }
            assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
            assertTrue(f.gateway.callbacks.isEmpty())
        }
    }

    @Test fun unavailableExpiredAndBusyDoNotPresent() = runBlocking {
        for (kind in 0..2) {
            val f = Fixture(); f.prepare()
            var token: FullscreenGate.Token? = null
            when (kind) { 0 -> f.gateway.available = false; 1 -> f.gateway.valid = false; else -> token = f.graph.fullscreen.tryAcquire(FullscreenOperation.CONSENT) }
            assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
            assertTrue(f.gateway.callbacks.isEmpty())
            token?.let { f.graph.fullscreen.release(it) }
        }
    }

    @Test fun dismissalArchivesAuthorizationAndDuplicateCallbacksCannotReleaseOtherOwner() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        val callbacks = f.gateway.callbacks.single()
        callbacks.second(PresentationTerminal.DISMISSED); f.waitFor { it.phase == RewardedPhase.IDLE }
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(0, f.repo.progress(f.target).earned)
        val token = requireNotNull(f.graph.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        callbacks.second(PresentationTerminal.DISMISSED)
        callbacks.first(); callbacks.first()
        withTimeout(10_000) { while (f.repo.progress(f.target).earned != 1) yield() }
        assertFalse(f.graph.fullscreen.isAvailable())
        assertTrue(f.graph.fullscreen.release(token))
        assertEquals(1, f.repo.progress(f.target).earned)
        val settled = f.waitFor { it.settlementConfirmed && it.lessonId == "locked" }
        assertEquals("locked", settled.lessonId)
    }

    @Test fun lateCallbackWaitsForNewerReservationAndKeepsOriginalIdentity() = runBlocking {
        val f = Fixture(); f.prepare()
        f.coordinator.acquire(f.target)
        val old = f.gateway.callbacks.single()
        old.second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.IDLE }
        f.coordinator.acquire(f.target)
        val current = f.gateway.callbacks[1]
        val revision = f.coordinator.state.value.rewardRevision
        old.first(); old.first()
        f.waitFor { it.rewardRevision > revision }
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.state.value.phase)
        assertEquals("session-2", f.coordinator.state.value.ids?.sessionId)
        withTimeout(10_000) { while (!f.storage.value.orEmpty().contains("\"earnedAtMillis\":123")) yield() }
        assertEquals("session-2", f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(0, f.repo.progress(f.target).earned)
        current.first()
        f.waitFor { it.settlementConfirmed }
        current.second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }
        assertEquals(44_200_000L, f.repo.progress(f.target).expiresAtMillis)
        assertEquals(0, f.repo.progress(f.target).earned)
    }

    @Test fun v4BindingMigratesWhenDismissalIsArchived() = runBlocking {
        val f = Fixture()
        f.storage.value = """{"version":4,"lessonPasses":{},"lessonProgress":{},"rewardEvents":[],"lessonActivations":0,"pendingLesson":"locked","lessonInFlight":"old-s","usedSessionIds":["old-s"],"legacyConflicts":false,"authorizedPresentationId":"old-p","authorizedEventId":"old-e"}"""
        val ids = RewardedIds("old-s", "old-p", "old-e")
        assertTrue(f.repo.closeRewardPresentation(f.target, ids))
        assertTrue(f.storage.value.orEmpty().contains("\"version\":5"))
        val evidence = RewardEvidence("old-p", "old-s", "old-e", "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, f.repo.persistEarnedEvidence(evidence))
        assertEquals(EvidenceResult.APPLIED, f.repo.reconcileEarnedEvidence())
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun multipleClosedRewardsSurviveRecreationAndRespectAnotherLesson() = runBlocking {
        val f = Fixture(); f.prepare()
        val originals = (1..2).map { n -> RewardedIds("old-$n", "old-p-$n", "old-e-$n") }
        for (ids in originals) {
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
            assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
            assertTrue(f.repo.closeRewardPresentation(f.target, ids))
        }
        val otherTarget = PassTarget(PassKind.LESSON, "other")
        assertEquals(PendingSelectionResult.CONFLICT, f.repo.selectPendingTarget(otherTarget))
        val preview = f.repo.previewPendingTarget(otherTarget)
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTarget(otherTarget, preview.conflictingProgress, preview.rewardEventCount))
        val recreated = MonetizationRepository(f.content, f.storage, MonetizationClock { 1_000_000L }, PremiumEntitlementProvider { false })
        for (ids in originals) {
            val evidence = RewardEvidence(ids.presentationId, ids.sessionId, ids.eventId, "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
            assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, recreated.persistEarnedEvidence(evidence))
        }
        assertEquals(EvidenceResult.NOTHING_TO_RECONCILE, recreated.reconcileEarnedEvidence())
        assertEquals(0, recreated.progress(f.target).earned)
        val switch = recreated.previewPendingTarget(f.target)
        assertEquals(2, switch.deferredRewards)
        assertEquals(PendingSelectionResult.CONFLICT, recreated.settleDeferredReward(f.target, switch.conflictingProgress, switch.rewardEventCount, 1))
        assertEquals(PendingSelectionResult.SELECTED, recreated.settleDeferredReward(f.target, switch.conflictingProgress, switch.rewardEventCount, 2))
        assertEquals(44_200_000L, recreated.progress(f.target).expiresAtMillis)
        assertEquals(LessonAccess.LESSON_PASS, recreated.access(f.target.id))
        val one = originals.first()
        assertEquals(EvidenceResult.ALREADY_APPLIED, recreated.persistEarnedEvidence(RewardEvidence(one.presentationId, one.sessionId, one.eventId, "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)))
    }

    @Test fun zeroProgressSwitchRejectsReplayedConfirmation() = runBlocking {
        val f = Fixture(); f.prepare()
        val other = PassTarget(PassKind.LESSON, "other")
        val preview = f.repo.previewPendingTarget(other)
        assertEquals(mapOf("locked" to 0), preview.conflictingProgress)
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTarget(other, preview.conflictingProgress, preview.rewardEventCount))
        assertEquals(PendingSelectionResult.CONFLICT, f.repo.selectPendingTarget(other, preview.conflictingProgress, preview.rewardEventCount))
        assertTrue(f.repo.previewPendingTarget(other).matchesPendingTarget)
    }

    @Test fun deferredSwitchAndCreditsCommitTogetherOnFailedOrAmbiguousWrite() = runBlocking {
        for (ambiguous in listOf(false, true)) {
            val f = Fixture(); f.prepare()
            val ids = RewardedIds("late-s", "late-p", "late-e")
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
            assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
            assertTrue(f.repo.closeRewardPresentation(f.target, ids))
            val other = PassTarget(PassKind.LESSON, "other")
            val initial = f.repo.previewPendingTarget(other)
            assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTarget(other, initial.conflictingProgress, initial.rewardEventCount))
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(other, "other-session"))
            assertEquals(RewardResult.PROGRESS, f.repo.recordEarnedReward(other, "other-event", "other-session"))
            val evidence = RewardEvidence(ids.presentationId, ids.sessionId, ids.eventId, "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
            assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, f.repo.persistEarnedEvidence(evidence))
            val preview = f.repo.previewPendingTarget(f.target)
            val before = f.storage.value
            val writesBefore = f.storage.writeCount
            if (ambiguous) f.storage.writeThenFail = true else f.storage.failWrite = true
            assertFailsWith<MonetizationStorageException> {
                f.repo.settleDeferredReward(f.target, preview.conflictingProgress, preview.rewardEventCount, 1)
            }
            f.storage.writeThenFail = false; f.storage.failWrite = false
            assertEquals(writesBefore + 1, f.storage.writeCount)
            if (ambiguous) {
                assertEquals(0, f.repo.progress(other).earned)
                assertEquals(1, f.repo.progress(f.target).earned)
                assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(evidence))
            } else {
                assertEquals(before, f.storage.value)
                assertEquals(1, f.repo.progress(other).earned)
                assertEquals(0, f.repo.progress(f.target).earned)
                assertEquals(1, f.repo.previewPendingTarget(f.target).deferredRewards)
            }
        }
    }

    @Test fun deferredSettlementRequiresExactConfirmationAndKeepsDeduplication() = runBlocking {
        val f = Fixture(); f.prepare()
        val ids = RewardedIds("late-s", "late-p", "late-e")
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, ids.sessionId))
        assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, ids.sessionId, ids.presentationId, ids.eventId))
        assertTrue(f.repo.closeRewardPresentation(f.target, ids))
        val other = PassTarget(PassKind.LESSON, "other")
        val switch = f.repo.previewPendingTarget(other)
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTarget(other, switch.conflictingProgress, switch.rewardEventCount))
        val evidence = RewardEvidence(ids.presentationId, ids.sessionId, ids.eventId, "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, f.repo.persistEarnedEvidence(evidence))
        assertFalse(f.repo.compactSettledAuthorization(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        val preview = f.repo.previewPendingTarget(f.target)
        assertEquals(1, preview.deferredRewards)
        assertEquals(PendingSelectionResult.CONFLICT, f.repo.settleDeferredReward(f.target, emptyMap(), preview.rewardEventCount))
        assertEquals(PendingSelectionResult.SELECTED, f.repo.settleDeferredReward(f.target, preview.conflictingProgress, preview.rewardEventCount))
        assertEquals(1, f.repo.progress(f.target).earned)
        assertEquals(0, f.repo.previewPendingTarget(f.target).deferredRewards)
        assertTrue(f.repo.compactSettledAuthorization(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertNull(f.repo.rewardLessonFor(ids))
        assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(evidence))
        assertEquals(EvidenceResult.INCONSISTENT, f.repo.persistEarnedEvidence(evidence.copy(lessonId = "other")))
    }

    @Test fun deferredSettlementProtectsFullyEarnedOtherLesson() = runBlocking {
        val f = Fixture()
        f.storage.value = """{"version":5,"lessonPasses":{},"lessonProgress":{"other":2},"rewardEvents":[],"lessonActivations":0,"pendingLesson":"other","lessonInFlight":null,"usedSessionIds":["late-s"],"legacyConflicts":false,"authorizedPresentationId":null,"authorizedEventId":null,"pendingEvidence":null,"appliedEvidence":{},"closedRewards":{"late-e":{"lessonId":"locked","sessionId":"late-s","presentationId":"late-p","eventId":"late-e","evidence":{"presentationId":"late-p","sessionId":"late-s","eventId":"late-e","lessonId":"locked","earnedAtMillis":123,"provenance":"GOOGLE_REWARDED_SDK"}}}}"""
        val preview = f.repo.previewPendingTarget(f.target)
        assertEquals(setOf("other"), preview.protectedTargets)
        assertEquals(PendingSelectionResult.PROTECTED, f.repo.settleDeferredReward(f.target, preview.conflictingProgress, preview.rewardEventCount, 1))
        assertEquals(2, f.repo.progress(PassTarget(PassKind.LESSON, "other")).earned)
        assertEquals(1, f.repo.previewPendingTarget(f.target).deferredRewards)
    }

    @Test fun ambiguousCloseCanBeRetriedWithoutReleasingAnUnarchivedBinding() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        f.storage.writeThenFail = true
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        f.storage.writeThenFail = false
        assertEquals(RewardedPhase.IDLE, f.coordinator.recover().phase)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        f.gateway.callbacks.single().first()
        withTimeout(10_000) { while (f.repo.progress(f.target).earned != 1) yield() }
    }

    @Test fun lateCallbackSurvivesRepositoryWriteFailureWithoutASecondCallback(): Unit = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        val callback = f.gateway.callbacks.single()
        callback.second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.IDLE }
        f.storage.failWrite = true
        callback.first()
        f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        f.storage.failWrite = false
        assertEquals(RewardedPhase.IDLE, f.coordinator.recover().phase)
        assertEquals(1, f.repo.progress(f.target).earned)
        callback.first()
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun evidenceSurvivesReadFailureAndRetriesWithOriginalIdentity() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        f.storage.failRead = true
        f.gateway.callbacks.single().first()
        f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        f.timestamp = 999L
        f.gateway.callbacks.single().first()
        assertEquals(1, f.timestampReads)
        f.storage.failRead = false
        f.coordinator.recover()
        f.waitFor { it.settlementConfirmed }
        val exact = RewardEvidence("presentation-1", "session-1", "event-1", "locked", 123L, RewardProvenance.GOOGLE_REWARDED_SDK)
        assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(exact))
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun ambiguousShowKeepsGateAndDismissalNeverCreatesReward() = runBlocking {
        val f = Fixture(); f.prepare(); f.gateway.throwShow = true
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, f.coordinator.acquire(f.target).phase)
        assertFalse(f.graph.fullscreen.isAvailable())
        f.gateway.callbacks.single().second(PresentationTerminal.FAILED)
        f.waitFor { it.phase == RewardedPhase.IDLE }
        assertTrue(f.graph.fullscreen.isAvailable()); assertEquals(0, f.repo.progress(f.target).earned)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(RewardedPhase.IDLE, f.coordinator.recover().phase)
        f.gateway.throwShow = false
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target).phase)
        val current = f.gateway.callbacks.last()
        f.gateway.callbacks.first().first()
        current.first(); current.second(PresentationTerminal.DISMISSED)
        withTimeout(10_000) { while (f.repo.progress(f.target).expiresAtMillis == null) yield() }
        assertEquals(44_200_000L, f.repo.progress(f.target).expiresAtMillis)
    }

    @Test fun callerCancellationBeforeShowAndConcurrentRequestsAreSafe() = runBlocking {
        val f = Fixture(); f.prepare(); f.gateway.loadBarrier = CompletableDeferred()
        val job = async { f.coordinator.acquire(f.target) }
        yield(); job.cancelAndJoin()
        assertTrue(f.gateway.callbacks.isEmpty())
        f.gateway.loadBarrier = null
        val results = listOf(async { f.coordinator.acquire(f.target) }, async { f.coordinator.acquire(f.target) }).awaitAll()
        assertTrue(results.all { it.phase == RewardedPhase.PRESENTING })
        assertEquals(1, f.gateway.callbacks.size)
    }

    @Test fun recreationAndPendingConflictNeverInventRewards() = runBlocking {
        val f = Fixture(); f.prepare()
        assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, "orphan"))
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, f.coordinator.recover().phase)
        assertTrue(f.coordinator.state.value.sessionUnresolved)
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, f.coordinator.acquire(f.target).phase)
        assertEquals(0, f.repo.progress(f.target).earned)
        assertEquals(RewardSessionResult.CANCELLED, f.repo.cancelRewardSession(f.target, "orphan"))
        assertEquals(RewardedPhase.IDLE, f.coordinator.recover().phase)
        assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(PassTarget(PassKind.LESSON, "other")).phase)
    }

    @Test fun occupiedRepositoryRecoverySlotCannotLoseLegitimateCallback() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        f.storage.failRead = true
        val unrelated = RewardEvidence("other-p", "other-s", "other-e", "other", 20, RewardProvenance.GOOGLE_REWARDED_SDK)
        assertFailsWith<MonetizationStorageException> { f.repo.persistEarnedEvidence(unrelated) }
        f.gateway.callbacks.single().first(); f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        f.storage.failRead = false
        f.coordinator.recover(); f.waitFor { it.settlementConfirmed }
        val expected = RewardEvidence("presentation-1", "session-1", "event-1", "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
        assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(expected))
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun ambiguousAuthorizationAndBindingNeverInvokeShow() = runBlocking {
        for (step in 1..2) {
            val f = Fixture(); f.prepare(); f.storage.failOnWrite = f.storage.writeCount + step
            val result = f.coordinator.acquire(f.target)
            assertEquals(RewardedPhase.RECOVERY_REQUIRED, result.phase)
            assertTrue(f.gateway.callbacks.isEmpty())
            assertNotNull(result.ids)
            f.storage.failOnWrite = null
            assertEquals(RewardedPhase.BLOCKED, f.coordinator.recover().phase)
            assertNull(f.repo.rewardRecoverySnapshot().sessionId)
            assertEquals(0, f.repo.progress(f.target).earned)
        }
    }

    @Test fun replacedHostAndRevokedConsentAbortConfirmedUnusedReservation() = runBlocking {
        for (kind in 0..2) {
            val f = Fixture(); f.prepare()
            f.gateway.onLoad = { when (kind) {
                0 -> f.currentHost = Any()
                1 -> f.graph.requestPermission.update(AdvertisingConsent.DENIED)
                else -> f.gateway.valid = false
            } }
            assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
            assertTrue(f.gateway.callbacks.isEmpty())
            assertNull(f.repo.rewardRecoverySnapshot().sessionId)
            assertTrue(f.graph.fullscreen.isAvailable())
        }
    }

    @Test fun cancellationAfterBindingCancelsOnlyNeverInvokedSession() = runBlocking {
        val f = Fixture(); f.prepare(); f.entitlementBarrier = CompletableDeferred()
        val caller = async { f.coordinator.acquire(f.target) }
        withTimeout(10_000) { f.eligibilityEntered.await() }
        assertNotNull(f.repo.rewardRecoverySnapshot().presentationId)
        caller.cancelAndJoin()
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun removedBindingBeforeCommitCannotPresent() = runBlocking {
        val f = Fixture(); f.prepare(); f.entitlementBarrier = CompletableDeferred()
        val caller = async { f.coordinator.acquire(f.target) }
        withTimeout(10_000) { f.eligibilityEntered.await() }
        assertEquals(RewardSessionResult.CANCELLED, f.repo.cancelRewardSession(f.target, "session-1"))
        f.entitlementBarrier!!.complete(Unit)
        assertEquals(RewardedPhase.BLOCKED, caller.await().phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun catalogAndPremiumFailureAfterEarnedRemainRecoverable() = runBlocking {
        for (catalog in listOf(true, false)) {
            val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
            if (catalog) f.catalogAvailable = false else f.premiumFailure = true
            f.gateway.callbacks.single().first()
            f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
            assertNotNull(f.repo.rewardRecoverySnapshot().pendingEvidence)
            f.catalogAvailable = true; f.premiumFailure = false
            f.graph.requestPermission.update(AdvertisingConsent.DENIED)
            f.coordinator.recover(); f.waitFor { it.settlementConfirmed }
            assertEquals(1, f.repo.progress(f.target).earned)
        }
    }

    @Test fun staleCallbacksCannotChangeNewPresentation() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        val old = f.gateway.callbacks[0]
        old.first(); f.waitFor { it.settlementConfirmed }; old.second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }
        f.coordinator.acquire(f.target)
        val newIds = f.coordinator.state.value.ids
        old.first(); old.second(PresentationTerminal.DISMISSED)
        assertEquals(newIds, f.coordinator.state.value.ids)
        assertFalse(f.graph.fullscreen.isAvailable())
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun ambiguousEvidenceAndApplicationWritesUseExactRetry() = runBlocking {
        for (step in 1..2) {
            val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
            f.storage.failOnWrite = f.storage.writeCount + step
            f.gateway.callbacks.single().first(); f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
            f.storage.failOnWrite = null
            f.timestamp = 999
            f.coordinator.recover(); f.waitFor { it.settlementConfirmed }
            val evidence = RewardEvidence("presentation-1", "session-1", "event-1", "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
            assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(evidence))
            assertEquals(1, f.repo.progress(f.target).earned)
        }
    }

    @Test fun authorizationAndBindingRejectionNeverInvokeShow() = runBlocking {
        val a = Fixture(); a.prepare()
        lateinit var externalToken: FullscreenGate.Token
        var externalRecord: String? = null
        a.gateway.onLoad = {
            assertEquals(RewardSessionResult.STARTED, a.repo.beginRewardSession(a.target, "external"))
            externalRecord = a.storage.value
            externalToken = requireNotNull(a.graph.fullscreen.tryAcquire(FullscreenOperation.CONSENT))
        }
        val external = a.coordinator.acquire(a.target)
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, external.phase)
        assertTrue(external.sessionUnresolved)
        assertNull(external.ids)
        assertTrue(a.gateway.callbacks.isEmpty())
        assertEquals(externalRecord, a.storage.value)
        assertEquals("external", a.repo.rewardRecoverySnapshot().sessionId)
        assertFalse(a.graph.fullscreen.isAvailable())
        assertTrue(a.graph.fullscreen.release(externalToken))
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, a.coordinator.recover().phase)

        val b = Fixture(); b.prepare()
        assertEquals(RewardSessionResult.STARTED, b.repo.beginRewardSession(b.target, "old"))
        assertEquals(RewardResult.PROGRESS, b.repo.recordEarnedReward(b.target, "event-1", "old"))
        assertEquals(RewardedPhase.BLOCKED, b.coordinator.acquire(b.target).phase)
        assertTrue(b.gateway.callbacks.isEmpty())
        assertNull(b.repo.rewardRecoverySnapshot().sessionId)
    }

    @Test fun callerDisposalAfterShowDoesNotStopEarnedDelivery() = runBlocking {
        val f = Fixture(); f.prepare()
        val showing = CompletableDeferred<Unit>()
        val caller = launch { f.coordinator.acquire(f.target); showing.complete(Unit); awaitCancellation() }
        showing.await(); caller.cancelAndJoin()
        f.gateway.callbacks.single().first(); f.waitFor { it.settlementConfirmed }
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun consentRevokedDuringFinalRepositoryCheckPreventsShow() = runBlocking {
        val f = Fixture(); f.prepare(); var checks = 0
        f.onPremiumCheck = { checks++; if (checks == 3) f.graph.requestPermission.update(AdvertisingConsent.DENIED) }
        assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun testGatewayCannotAcquireButCanRecoverAuthorizedCommercialEvidence() = runBlocking {
        for (officialProvenance in listOf(false, true)) {
            val f = Fixture(); f.prepare()
            assertEquals(RewardSessionResult.STARTED, f.repo.beginRewardSession(f.target, "outside"))
            assertEquals(RewardBindingResult.BOUND, f.repo.bindRewardPresentation(f.target, "outside", "outside-p", "outside-e"))
            val e = RewardEvidence("outside-p", "outside", "outside-e", "locked", 5, RewardProvenance.GOOGLE_REWARDED_SDK)
            assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, f.repo.persistEarnedEvidence(e))
            val before = f.storage.value
            if (officialProvenance) f.gateway.provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD else f.gateway.commercial = false
            assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
            assertEquals(before, f.storage.value)
            assertEquals(0, f.repo.progress(f.target).earned)
            assertTrue(f.gateway.callbacks.isEmpty())

            assertEquals(RewardedPhase.IDLE, f.coordinator.recover().phase)
            assertEquals(1, f.repo.progress(f.target).earned)
            assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(e))

            val recovered = f.storage.value
            assertEquals(RewardedPhase.IDLE, f.coordinator.recover().phase)
            assertEquals(1, f.repo.progress(f.target).earned)
            assertEquals(recovered, f.storage.value)

            assertEquals(RewardedPhase.BLOCKED, f.coordinator.acquire(f.target).phase)
            assertEquals(recovered, f.storage.value)
            assertEquals(1, f.repo.progress(f.target).earned)
            assertTrue(f.gateway.callbacks.isEmpty())
        }
    }

    @Test fun authorizedEvidenceRecoversAfterGatewayAndConsentChange() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        f.storage.failRead = true
        f.gateway.callbacks.single().first(); f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        f.gateway.commercial = false
        f.gateway.provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
        f.gateway.ready = false
        f.graph.requestPermission.update(AdvertisingConsent.DENIED)
        f.storage.failRead = false
        f.coordinator.recover(); f.waitFor { it.settlementConfirmed }
        val original = RewardEvidence("presentation-1", "session-1", "event-1", "locked", 123, RewardProvenance.GOOGLE_REWARDED_SDK)
        assertEquals(EvidenceResult.ALREADY_APPLIED, f.repo.persistEarnedEvidence(original))
        assertEquals(1, f.repo.progress(f.target).earned)
    }

    @Test fun confirmedSettlementWaitsForProgressWithoutReapplyingReward() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        f.storage.failProgressAfterApplication = true
        val callbacks = f.gateway.callbacks.single()
        callbacks.first()
        val waiting = f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED && it.progressPending }
        assertTrue(waiting.presentationActive)
        assertFalse(waiting.sessionUnresolved)
        assertTrue(waiting.evidenceAcknowledged)
        assertTrue(waiting.settlementConfirmed)
        assertNull(waiting.progress)
        val writesAfterApplication = f.storage.writeCount
        val recordAfterApplication = f.storage.value
        callbacks.second(PresentationTerminal.DISMISSED)
        val ended = f.waitFor { !it.presentationActive && it.progressPending }
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, ended.phase)
        assertTrue(ended.evidenceAcknowledged)
        assertTrue(ended.settlementConfirmed)
        assertTrue(f.graph.fullscreen.isAvailable())
        callbacks.first(); callbacks.second(PresentationTerminal.DISMISSED)
        assertEquals(recordAfterApplication, f.storage.value)
        assertEquals(writesAfterApplication, f.storage.writeCount)
        f.storage.failRead = false
        val completed = f.coordinator.recover()
        assertEquals(RewardedPhase.COMPLETED, completed.phase)
        assertFalse(completed.progressPending)
        assertTrue(completed.settlementConfirmed)
        assertEquals(1, completed.progress?.earned)
        assertEquals(writesAfterApplication, f.storage.writeCount)
        assertEquals(recordAfterApplication, f.storage.value)
        assertEquals(1, f.repo.progress(f.target).earned)
        val next = f.coordinator.acquire(f.target)
        assertEquals(RewardedPhase.PRESENTING, next.phase)
        assertNull(next.progress)
        assertFalse(next.progressPending)
        assertFalse(next.settlementConfirmed)
    }

    @Test fun availableProgressSurvivesRecoveryAndTerminalStateTransitions() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        val callbacks = f.gateway.callbacks.single()
        callbacks.first()
        val settled = f.waitFor { it.settlementConfirmed && it.progress != null }
        val writes = f.storage.writeCount
        assertEquals(settled.progress, f.coordinator.recover().progress)
        callbacks.second(PresentationTerminal.DISMISSED)
        val completed = f.waitFor { it.phase == RewardedPhase.COMPLETED }
        assertEquals(settled.progress, completed.progress)
        assertFalse(completed.progressPending)
        assertEquals(writes, f.storage.writeCount)
    }

    @Test fun ownerRejectsAnUnrelatedFullscreenGate() {
        val f = Fixture()
        assertFailsWith<IllegalArgumentException> {
            RewardedProcessOwner(f.ads, FullscreenGate(), f.repo, f.content, f.gateway, { f.currentHost },
                RewardedIdSource { RewardedIds("s", "p", "e") }, MonetizationClock { 1 }, Dispatchers.Unconfined)
        }
    }

    @Test fun recreatedRepositoryAndCoordinatorDoNotCancelAnExistingPresentation() = runBlocking {
        val f = Fixture(); f.prepare(); f.coordinator.acquire(f.target)
        val recreatedRepo = MonetizationRepository(f.content, f.storage, MonetizationClock { 1_000_000L }, PremiumEntitlementProvider { false })
        val recreated = RewardedProcessOwner(f.ads, f.graph.fullscreen, recreatedRepo, f.content, f.gateway,
            { f.currentHost }, RewardedIdSource { RewardedIds("new-s", "new-p", "new-e") },
            MonetizationClock { 123L }, Dispatchers.Unconfined).coordinator
        assertEquals(RewardedPhase.RECOVERY_REQUIRED, recreated.recover().phase)
        assertEquals("session-1", recreatedRepo.rewardRecoverySnapshot().sessionId)
        f.gateway.callbacks.single().first(); f.waitFor { it.settlementConfirmed }
        assertEquals(1, recreatedRepo.progress(f.target).earned)
    }
    @Test fun cancelledPresentationIntentDuringLoadNeverReservesOrShows() = runBlocking {
        val f = Fixture(); f.prepare()
        val load = CompletableDeferred<Unit>()
        f.gateway.loadBarrier = load
        val intent = RewardedPresentationIntent()
        val request = async { f.coordinator.acquire(f.target, intent::isActive) }
        f.waitFor { it.phase == RewardedPhase.LOADING }
        intent.cancel()
        load.complete(Unit)
        assertEquals(RewardedPhase.BLOCKED, request.await().phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
        assertEquals(0, f.repo.progress(f.target).earned)
    }

    @Test fun cancellationAtAtomicInvocationReleasesExactReservation() = runBlocking {
        val f = Fixture(); f.prepare()
        val intent = RewardedPresentationIntent()
        val gateway = AtomicGateway(f.gateway)
        gateway.beforeFinalCheck = { intent.cancel() }
        val owner = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, gateway,
            { f.currentHost }, RewardedIdSource { RewardedIds("intent-session", "intent-presentation", "intent-event") },
            MonetizationClock { 123L }, Dispatchers.Unconfined)
        val result = owner.coordinator.acquire(f.target, intent::isActive, intent)
        assertEquals(RewardedPhase.BLOCKED, result.phase)
        assertEquals("Presentation cancelled", result.reason)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
        assertEquals(0, f.repo.progress(f.target).earned)
    }

    @Test fun cancellingIntentAfterInvocationDoesNotCancelEarnedSettlement() = runBlocking {
        val f = Fixture(); f.prepare()
        val intent = RewardedPresentationIntent()
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target, intent::isActive).phase)
        intent.cancel()
        f.gateway.callbacks.single().first()
        f.waitFor { it.settlementConfirmed }
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.COMPLETED }
        assertEquals(1, f.repo.progress(f.target).earned)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun cancelledIntentStopsPendingLoadWithoutWaitingForSdkCallback() = runBlocking {
        val f = Fixture(); f.prepare()
        val load = CompletableDeferred<Unit>()
        f.gateway.loadBarrier = load
        val intent = RewardedPresentationIntent()
        val request = async { f.coordinator.acquire(f.target, intent::isActive, intent) }
        f.waitFor { it.phase == RewardedPhase.LOADING }
        intent.cancel()
        assertEquals(RewardedPhase.BLOCKED, withTimeout(10_000) { request.await() }.phase)
        assertFalse(load.isCompleted)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
        f.gateway.loadBarrier = null
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target).phase)
        assertEquals(1, f.gateway.callbacks.size)
    }

    @Test fun cancellationDuringEligibilityDoesNotStartSdkLoad() = runBlocking {
        val f = Fixture(); f.prepare()
        val intent = RewardedPresentationIntent()
        var loads = 0
        f.gateway.onLoad = { loads++ }
        f.onPremiumCheck = { intent.cancel() }
        val result = f.coordinator.acquire(f.target, intent::isActive, intent)
        assertEquals(RewardedPhase.BLOCKED, result.phase)
        assertEquals(0, loads)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun cancelledAtInvocationCanClearExactOwnedSelectionAfterReservationCleanup() = runBlocking {
        val f = Fixture()
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTargetForPresentation(f.target, lease))
        val intent = RewardedPresentationIntent()
        intent.selectionLease = lease
        val gateway = AtomicGateway(f.gateway)
        gateway.beforeFinalCheck = { intent.cancel() }
        val owner = RewardedProcessOwner(f.ads, f.graph.fullscreen, f.repo, f.content, gateway,
            { f.currentHost }, RewardedIdSource { RewardedIds("lease-session", "lease-presentation", "lease-event") },
            MonetizationClock { 123L }, Dispatchers.Unconfined)
        assertEquals(RewardedPhase.BLOCKED, owner.coordinator.acquire(f.target, intent::isActive, intent).phase)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.repo.clearPresentationSelection(lease))
        assertNull(f.repo.rewardRecoverySnapshot().lessonId)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun processRetriesAmbiguousNeverInvokedReservationBeforeClearingItsSelection() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking)
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTargetForPresentation(f.target, lease))
        val intent = RewardedPresentationIntent()
        intent.selectionLease = lease
        intent.setNeverInvokedCleanup { f.repo.clearPresentationSelection(lease); Unit }
        f.storage.failOnWrite = f.storage.writeCount + 1
        val process = LearnRewardedProcess(f.owner, this)
        assertTrue(process.request(f.target.id, intent))
        f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED }
        assertEquals("session-1", f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(f.target.id, f.repo.rewardRecoverySnapshot().lessonId)
        assertTrue(f.gateway.callbacks.isEmpty())
        withTimeout(10_000) { while (!process.recover()) yield() }
        withTimeout(10_000) { while (f.repo.rewardRecoverySnapshot().lessonId != null) yield() }
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(0, f.repo.progress(f.target).earned)
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun processCancelledDuringLoadClearsOnlyItsOwnedEmptyTarget() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking)
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTargetForPresentation(f.target, lease))
        val load = CompletableDeferred<Unit>()
        f.gateway.loadBarrier = load
        val intent = RewardedPresentationIntent()
        intent.selectionLease = lease
        intent.setNeverInvokedCleanup { f.repo.clearPresentationSelection(lease); Unit }
        val process = LearnRewardedProcess(f.owner, this)
        assertTrue(process.request(f.target.id, intent))
        f.waitFor { it.phase == RewardedPhase.LOADING }
        intent.cancel()
        f.waitFor { it.phase == RewardedPhase.BLOCKED && it.rewardRevision > 0 }
        withTimeout(10_000) { while (f.repo.rewardRecoverySnapshot().lessonId != null) yield() }
        assertFalse(load.isCompleted)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertEquals(0, f.repo.progress(f.target).earned)
        assertTrue(f.graph.fullscreen.isAvailable())
        assertEquals(PendingSelectionResult.SELECTED,
            f.repo.selectPendingTarget(PassTarget(PassKind.LESSON, "other")))
    }

    @Test fun processScopeCancellationDuringLoadStillCleansItsOwnedSelection() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking)
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTargetForPresentation(f.target, lease))
        val intent = RewardedPresentationIntent()
        intent.selectionLease = lease
        intent.setNeverInvokedCleanup { f.repo.clearPresentationSelection(lease); Unit }
        f.gateway.loadBarrier = CompletableDeferred()
        val processJob = SupervisorJob()
        val process = LearnRewardedProcess(f.owner, CoroutineScope(coroutineContext + processJob))
        assertTrue(process.request(f.target.id, intent))
        f.waitFor { it.phase == RewardedPhase.LOADING }
        processJob.cancelAndJoin()
        assertNull(f.repo.rewardRecoverySnapshot().lessonId)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun failedSelectionCleanupRemainsRetryableWithoutStartingAnotherAd() = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking)
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, f.repo.selectPendingTargetForPresentation(f.target, lease))
        val intent = RewardedPresentationIntent()
        intent.selectionLease = lease
        var attempts = 0
        intent.setNeverInvokedCleanup {
            attempts++
            if (attempts == 1) error("temporary cleanup failure")
            f.repo.resolvePresentationSelection(lease)
        }
        f.gateway.available = false
        val process = LearnRewardedProcess(f.owner, this)
        assertTrue(process.request(f.target.id, intent))
        f.waitFor { it.phase == RewardedPhase.RECOVERY_REQUIRED && it.sessionUnresolved }
        assertEquals(1, attempts)
        assertEquals(f.target.id, f.repo.rewardRecoverySnapshot().lessonId)
        assertFalse(process.canRequest(f.target.id))
        withTimeout(10_000) { while (!process.recover()) yield() }
        f.waitFor { it.phase == RewardedPhase.BLOCKED && !it.sessionUnresolved && it.rewardRevision > 0 }
        assertEquals(2, attempts)
        assertNull(f.repo.rewardRecoverySnapshot().lessonId)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertTrue(f.graph.fullscreen.isAvailable())
    }

    @Test fun loadExceptionDoesNotCreateReservationAndAllowsRetry(): Unit = runBlocking {
        val f = Fixture(); f.prepare()
        f.gateway.throwLoad = true
        val firstIntent = RewardedPresentationIntent()
        val failed = f.coordinator.acquire(f.target, firstIntent::isActive, firstIntent)
        assertEquals(RewardedPhase.BLOCKED, failed.phase)
        assertFalse(failed.sessionUnresolved)
        assertNull(f.repo.rewardRecoverySnapshot().sessionId)
        assertTrue(f.gateway.callbacks.isEmpty())
        assertTrue(f.graph.fullscreen.isAvailable())
        firstIntent.cancel()
        f.gateway.throwLoad = false
        val retryIntent = RewardedPresentationIntent()
        assertEquals(RewardedPhase.PRESENTING,
            f.coordinator.acquire(f.target, retryIntent::isActive, retryIntent).phase)
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.IDLE || it.phase == RewardedPhase.COMPLETED }
    }

    @Test fun lateSelectionCleanupCannotOverwriteNewPresentationState(): Unit = runBlocking {
        val tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = true
            override suspend fun neverInvoked(ids: RewardedIds) = Unit
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) = Unit
        }
        val f = Fixture(tracking = tracking); f.prepare()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val intent = RewardedPresentationIntent()
        intent.setNeverInvokedCleanup { entered.complete(Unit); release.await() }
        f.gateway.available = false
        val process = LearnRewardedProcess(f.owner, this)
        assertTrue(process.request(f.target.id, intent))
        entered.await()
        f.gateway.available = true
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.acquire(f.target).phase)
        release.complete(Unit)
        withTimeout(10_000) { f.coordinator.state.first { it.rewardRevision > 0 } }
        assertEquals(RewardedPhase.PRESENTING, f.coordinator.state.value.phase)
        assertTrue(f.coordinator.state.value.presentationActive)
        f.gateway.callbacks.single().second(PresentationTerminal.DISMISSED)
        f.waitFor { it.phase == RewardedPhase.IDLE || it.phase == RewardedPhase.COMPLETED }
    }

}
