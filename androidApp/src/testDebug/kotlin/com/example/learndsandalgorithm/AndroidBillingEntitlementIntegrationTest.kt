package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.MonetizationClock
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.core.billing.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AndroidBillingEntitlementIntegrationTest {
    private class Storage : PurchaseStorage {
        override val coordinationKey = Any()
        var raw: String? = null
        override suspend fun read() = raw?.let(PurchaseStorageRead::Present) ?: PurchaseStorageRead.Missing
        override suspend fun write(record: String) { raw = record }
    }
    private class Authority : PurchaseEntitlementAuthority {
        val proof = CommercialPurchaseProof("test-only", "test-signature")
        var decision = CommercialPurchaseDecision(CommercialEntitlement.VERIFIED_PREMIUM, "token", 100L, 200L)
        var fetches = 0
        var beforeFetch: suspend () -> Unit = {}
        var online = true
        override suspend fun fetch(): CommercialPurchaseProof? {
            fetches++
            beforeFetch()
            return if (online) proof else null
        }
        override suspend fun verify(proof: CommercialPurchaseProof) = if (proof == this.proof) decision else null
    }
    private class Connection : BillingConnectionManager {
        override val snapshot = MutableStateFlow(BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null))
        override suspend fun connect() = BillingConnectionResult.FAILED
        override suspend fun disconnect() = Unit
    }
    private class Fixture(parent: CoroutineScope, configured: Boolean = true) {
        val scope = CoroutineScope(parent.coroutineContext + SupervisorJob())
        var now = 100L
        val clock = PurchaseClock { now }
        val authority = Authority()
        val storage = Storage()
        val source = ReactiveBillingEntitlementSource()
        val repository = DurablePurchaseRepository(storage, PurchaseVerifier { PurchaseVerificationResult.VALID }, clock)
        val coordinator = PurchaseEntitlementCoordinator(repository,
            if (configured) authority else UnconfiguredCommercialAuthority, clock, source)
        val timer = Channel<Pair<Long, CompletableDeferred<Unit>>>(Channel.UNLIMITED)
        val owner = AndroidBillingEntitlementOwner(coordinator, clock, scope) { duration ->
            val wake = CompletableDeferred<Unit>()
            timer.send(duration to wake)
            wake.await()
        }
        suspend fun awaitPremium() = withTimeout(2_000L) {
            source.state.first { it == CommercialEntitlement.VERIFIED_PREMIUM }
        }
        suspend fun awaitTimer(): Pair<Long, CompletableDeferred<Unit>> = withTimeout(2_000L) { timer.receive() }
        fun close() { scope.cancel() }
    }

    @Test fun foregroundEvaluatesDespiteFailedBillingConnection(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            val graph = AndroidBillingGraph(Connection(), f.source, entitlementOwner = f.owner)
            val graphOwner = BillingGraphOwner { graph }
            assertSame(graph, graphOwner.get())
            assertEquals(BillingConnectionResult.FAILED, graph.connectForForeground())
            f.awaitPremium()
            assertEquals(1, f.authority.fetches)
        } finally { f.close() }
    }

    @Test fun authenticatedOfflineProofSurvivesUnavailableFetch(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            f.authority.online = false
            f.owner.onForeground()
            f.awaitTimer()
            assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, f.source.state.value)
        } finally { f.close() }
    }

    @Test fun observedExpiryInvalidatesWithoutAnotherForeground(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            f.authority.online = false
            // Suspend the fetch until the offline timer has actually started. Otherwise
            // the immediate fake fetch can replace that lazy timer before it ever runs.
            val releaseFetch = CompletableDeferred<Unit>()
            f.authority.beforeFetch = { releaseFetch.await() }
            f.owner.onForeground()
            val (offlineDuration, _) = f.awaitTimer()
            assertEquals(100L, offlineDuration)
            releaseFetch.complete(Unit)
            val (duration, wake) = f.awaitTimer()
            assertEquals(100L, duration)
            f.now = 200L
            wake.complete(Unit)
            withTimeout(2_000L) { f.source.state.first { it == CommercialEntitlement.UNKNOWN } }
        } finally { f.close() }
    }

    @Test fun purchaseRecoveryInvalidatesBeforeAwaitingReconciliation(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val gateway = object : LifetimePurchaseReconciliationGateway {
                override suspend fun queryOwnedPurchases(): LifetimeOwnedPurchaseQueryResult {
                    entered.complete(Unit); release.await()
                    return LifetimeOwnedPurchaseQueryResult.Observed(emptyList())
                }
                override suspend fun acknowledgePurchase(operation: PurchaseAcknowledgementOperation): LifetimeAcknowledgementResult = error("No purchase")
            }
            val connection = object : BillingConnectionManager {
                override val snapshot = MutableStateFlow(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null))
                override suspend fun connect() = BillingConnectionResult.ALREADY_CONNECTED
                override suspend fun disconnect() = Unit
            }
            val recovery = AndroidPurchaseRecoveryOwner(PurchaseReconciliationCoordinator(f.repository, connection, gateway), f.scope, entitlementOwner = f.owner)
            val graph = AndroidBillingGraph(connection, f.source, recoveryOwner = recovery, entitlementOwner = f.owner)
            graph.requestRestoration()
            assertEquals(CommercialEntitlement.UNKNOWN, f.source.state.value)
            withTimeout(2_000L) { entered.await() }
            release.complete(Unit)
            f.awaitPremium()
        } finally { f.close() }
    }

    @Test fun pendingRecoverySupersedesSlowCommercialFetch(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            f.authority.beforeFetch = { entered.complete(Unit); release.await() }
            f.owner.onForeground()
            withTimeout(2_000L) { entered.await() }
            f.owner.onRecoveryRequired()
            release.complete(Unit)
            assertEquals(CommercialEntitlement.UNKNOWN, f.source.state.value)
            f.authority.beforeFetch = {}
            f.owner.onRecoverySettled()
            f.awaitPremium()
        } finally { f.close() }
    }

    @Test fun boundaryReevaluatesExpiredProofRatherThanUsingPublishedPremium(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            assertEquals(CommercialEntitlement.VERIFIED_PREMIUM, f.owner.entitlement())
            f.now = 200L
            assertEquals(CommercialEntitlement.UNKNOWN, f.owner.entitlement())
            f.now = 199L
            assertEquals(CommercialEntitlement.UNKNOWN, f.owner.entitlement())
            assertEquals(CommercialEntitlement.UNKNOWN, f.source.state.value)
        } finally { f.close() }
    }

    @Test fun recoveryPendingRefusesFreshBoundaryEvenWithPersistedProof(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            f.owner.onRecoveryRequired()
            assertEquals(CommercialEntitlement.UNKNOWN, f.owner.entitlement())
            val failure = runCatching { f.owner.hasVerifiedLifetimePremium() }.exceptionOrNull()
            assertEquals(EntitlementVerificationUnavailableException::class, failure?.let { it::class })
        } finally { f.close() }
    }

    @Test fun negativeFinalInvocationCheckRejectsExpiryAndRecovery(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.authority.decision = CommercialPurchaseDecision(CommercialEntitlement.VERIFIED_NON_PREMIUM, null, 100L, 200L)
            f.coordinator.refresh()
            assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, f.owner.entitlement())
            assertEquals(false, f.owner.hasVerifiedLifetimePremium())
            assertEquals(true, f.owner.isVerifiedNonPremiumNow())
            f.now = 200L
            assertEquals(false, f.owner.isVerifiedNonPremiumNow())
            f.now = 150L
            assertEquals(CommercialEntitlement.UNKNOWN, f.owner.entitlement())
            f.owner.onRecoveryRequired()
            assertEquals(false, f.owner.isVerifiedNonPremiumNow())
        } finally { f.close() }
    }

    @Test fun timerObservationCannotBeUndoneByClockRollback(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            f.authority.online = false
            val releaseFetch = CompletableDeferred<Unit>()
            f.authority.beforeFetch = { releaseFetch.await() }
            f.owner.onForeground()
            f.awaitTimer()
            releaseFetch.complete(Unit)
            val (_, firstWake) = f.awaitTimer()
            f.now = 150L
            firstWake.complete(Unit)
            val (remaining, secondWake) = f.awaitTimer()
            assertEquals(50L, remaining)
            f.now = 120L
            secondWake.complete(Unit)
            withTimeout(2_000L) { f.source.state.first { it == CommercialEntitlement.UNKNOWN } }
            assertEquals(CommercialEntitlement.UNKNOWN, f.owner.entitlement())
            // The re-evaluation persists 150, not the rolled-back 120.
            val recreated = PurchaseEntitlementCoordinator(f.repository, f.authority, f.clock, ReactiveBillingEntitlementSource())
            assertEquals(CommercialEntitlement.UNKNOWN, recreated.evaluateOffline())
        } finally { f.close() }
    }

    @Test fun refreshObservingExpiryCannotRestoreProofAfterRollback(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.coordinator.refresh()
            f.now = 200L
            assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator.refresh())
            f.now = 199L
            val recreated = PurchaseEntitlementCoordinator(f.repository, f.authority, f.clock, ReactiveBillingEntitlementSource())
            assertEquals(CommercialEntitlement.UNKNOWN, recreated.evaluateOffline())
        } finally { f.close() }
    }

    @Test fun boundAdvertisingAuthorityCannotBeOverriddenByTestState(): Unit = runBlocking {
        val f = Fixture(this, configured = false)
        try {
            val foundation = AdvertisingFoundation()
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            val host = Any()
            val gate = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host }, { true },
                verifiedProvider = f.owner, verifiedNonPremiumNow = f.owner::isVerifiedNonPremiumNow)
            gate.updateVerifiedEntitlement(CommercialEntitlement.VERIFIED_NON_PREMIUM)
            assertEquals(CommercialEntitlement.UNKNOWN, gate.entitlementProvider.entitlement())
            assertEquals(false, gate.runRewarded(host, { true }) { error("Unauthorized SDK invocation") })
        } finally { f.close() }
    }

    @Test fun boundAdvertisingAuthorityChecksExpiryBeforeSdkInvocation(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.authority.decision = CommercialPurchaseDecision(CommercialEntitlement.VERIFIED_NON_PREMIUM, null, 100L, 200L)
            f.coordinator.refresh()
            val foundation = AdvertisingFoundation()
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            val host = Any()
            val gate = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host }, { true },
                verifiedProvider = f.owner, verifiedNonPremiumNow = f.owner::isVerifiedNonPremiumNow)
            val advertising = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
                AdvertisingConsent.UNKNOWN, gate.entitlementProvider, foundation.fullscreen, foundation.requestPermission)
            assertEquals(AdvertisingEligibility.PERMITTED, advertising.eligibility())
            var calls = 0
            assertEquals(true, gate.runRewarded(host, { true }) { calls++ })
            f.now = 200L
            assertEquals(false, gate.runRewarded(host, { true }) { calls++ })
            assertEquals(AdvertisingEligibility.ENTITLEMENT_UNVERIFIED, advertising.eligibility())
            assertEquals(1, calls)
        } finally { f.close() }
    }

    @Test fun boundAdvertisingAuthorityRefusesRecoveryAndWrongDispatcher(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.authority.decision = CommercialPurchaseDecision(CommercialEntitlement.VERIFIED_NON_PREMIUM, null, 100L, 200L)
            f.coordinator.refresh()
            val foundation = AdvertisingFoundation()
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            val host = Any()
            var onOwner = true
            val gate = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host }, { onOwner },
                verifiedProvider = f.owner, verifiedNonPremiumNow = f.owner::isVerifiedNonPremiumNow)
            assertEquals(CommercialEntitlement.VERIFIED_NON_PREMIUM, gate.entitlementProvider.entitlement())
            onOwner = false
            assertEquals(false, gate.runPractice({ true }) { error("Wrong dispatcher") })
            onOwner = true
            f.owner.onRecoveryRequired()
            assertEquals(false, gate.runRewarded(host, { true }) { error("Recovery pending") })
            assertEquals(CommercialEntitlement.UNKNOWN, gate.entitlementProvider.entitlement())
        } finally { f.close() }
    }

    @Test fun wiredPremiumProviderPreservesFreeAndPassAccessWhenUnavailable(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            val lessons = listOf(Lesson("lesson_arrays_1", "arrays", "Free", 1, 0, ""),
                Lesson("lesson_arrays_4", "arrays", "Pass", 4, 0, ""),
                Lesson("lesson_arrays_5", "arrays", "Restricted", 5, 0, ""))
            val content = object : ContentRepository by ContentRepositoryImpl() {
                override suspend fun getLessonById(id: String) = lessons.firstOrNull { it.id == id }
                override suspend fun getTopics() = listOf(Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 0))
                override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
            }
            val storage = object : MonetizationStorage {
                private var record: String? = null
                override fun read() = record
                override fun write(record: String) { this.record = record }
            }
            val clock = MonetizationClock { f.now }
            // Seed an existing pass in isolated test storage; no SDK or real reward is involved.
            val seed = MonetizationRepository(content, storage, clock)
            val target = PassTarget(PassKind.LESSON, lessons[1].id)
            assertEquals(PendingSelectionResult.SELECTED, seed.selectPendingTarget(target))
            repeat(2) { index ->
                val session = "seed-session-$index"
                assertEquals(RewardSessionResult.STARTED, seed.beginRewardSession(target, session))
                assertEquals(if (index == 0) RewardResult.PROGRESS else RewardResult.ACTIVATED,
                    seed.recordEarnedReward(target, "seed-event-$index", session))
            }
            val repo = MonetizationRepository(content, storage, clock, f.owner)
            val service = LessonAccessService(content, repo, enforcementEnabled = true)
            f.coordinator.refresh()
            assertEquals(LessonAccess.PREMIUM, service.authorize(lessons[2].id)?.access)
            f.now = 200L
            assertEquals(LessonAccess.FREE, service.authorize(lessons[0].id)?.access)
            assertEquals(LessonAccess.LESSON_PASS, service.authorize(lessons[1].id)?.access)
            assertEquals(null, service.authorize(lessons[2].id))
            assertEquals(false, repo.entitlementSnapshot().premiumVerificationAvailable)
        } finally { f.close() }
    }

    @Test fun practiceWorkerVerifiesOriginalAndMainInvokesWithSameAuthority(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.authority.decision = CommercialPurchaseDecision(CommercialEntitlement.VERIFIED_NON_PREMIUM, null, 100L, 200L)
            f.coordinator.refresh()
            val foundation = AdvertisingFoundation()
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            val ownerThread = Thread.currentThread()
            val host = Any()
            val gate = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host },
                { Thread.currentThread() === ownerThread }, verifiedProvider = f.owner,
                verifiedNonPremiumNow = f.owner::isVerifiedNonPremiumNow)
            val questions = (1..8).map { "question-$it" }
            val verifier = AndroidPracticeEvidenceVerifier(gate) { it in questions }
            val candidate = PracticeCompletion("attempt", questions, questions, 60_000L, completed = true, confirmed = false)
            val confirmed = candidate.copy(confirmed = true)
            withContext(Dispatchers.Default) {
                assertEquals(false, Thread.currentThread() === ownerThread)
                assertEquals(true, verifier.verifiesOriginal(candidate))
                assertEquals(true, verifier.stillAuthorized(confirmed))
                assertEquals(false, verifier.authorizationCurrent(confirmed))
                assertEquals(false, verifier.runIfAuthorized(confirmed) { error("Worker must never invoke SDK") })
            }
            assertEquals(true, verifier.authorizationCurrent(confirmed))
            var invocations = 0
            assertEquals(true, verifier.runIfAuthorized(confirmed) { invocations++ })
            assertEquals(1, invocations)
        } finally { f.close() }
    }

    @Test fun practiceWorkerAndMainRefuseExpiredOrInvalidatedAuthorization(): Unit = runBlocking {
        val f = Fixture(this)
        try {
            f.authority.decision = CommercialPurchaseDecision(CommercialEntitlement.VERIFIED_NON_PREMIUM, null, 100L, 200L)
            f.coordinator.refresh()
            val foundation = AdvertisingFoundation()
            foundation.requestPermission.update(AdvertisingConsent.GRANTED)
            val ownerThread = Thread.currentThread()
            val host = Any()
            val gate = AndroidAdInvocationAuthority(foundation, { null }, { true }, { host },
                { Thread.currentThread() === ownerThread }, verifiedProvider = f.owner,
                verifiedNonPremiumNow = f.owner::isVerifiedNonPremiumNow)
            val questions = (1..8).map { "question-$it" }
            val verifier = AndroidPracticeEvidenceVerifier(gate) { it in questions }
            val candidate = PracticeCompletion("attempt", questions, questions, 60_000L, completed = true, confirmed = false)
            val confirmed = candidate.copy(confirmed = true)
            withContext(Dispatchers.Default) {
                assertEquals(true, verifier.verifiesOriginal(candidate))
                assertEquals(false, verifier.verifiesOriginal(candidate.copy(activeMillis = 59_999L)))
            }
            f.now = 200L
            assertEquals(false, verifier.runIfAuthorized(confirmed) { error("Expired authorization") })
            withContext(Dispatchers.Default) {
                assertEquals(false, verifier.verifiesOriginal(candidate))
                assertEquals(false, verifier.stillAuthorized(confirmed))
            }
            f.owner.onRecoveryRequired()
            assertEquals(false, verifier.authorizationCurrent(confirmed))
            assertEquals(false, verifier.runIfAuthorized(confirmed) { error("Recovery pending") })
            withContext(Dispatchers.Default) {
                assertEquals(false, verifier.verifiesOriginal(candidate))
                assertEquals(false, verifier.stillAuthorized(confirmed))
            }
        } finally { f.close() }
    }

    @Test fun unconfiguredAuthorityCannotGrantEitherCommercialState(): Unit = runBlocking {
        val f = Fixture(this, configured = false)
        try {
            assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator.refresh())
            assertEquals(CommercialEntitlement.UNKNOWN, f.coordinator.evaluateOffline())
            assertEquals(CommercialEntitlement.UNKNOWN, f.source.state.value)
        } finally { f.close() }
    }
}
