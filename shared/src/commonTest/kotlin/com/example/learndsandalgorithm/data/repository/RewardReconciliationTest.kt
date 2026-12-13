package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.*
import kotlin.test.*

class RewardReconciliationTest {
    private val lesson = Lesson("locked", "arrays", "Locked", 1, 0, "")
    private var lookup: (String) -> Lesson? = { id -> if (id == lesson.id) lesson else null }
    private val content = object : ContentRepository by productionTestContentRepository() {
        override suspend fun getLessonById(id: String) = lookup(id)
    }
    private val target = PassTarget(PassKind.LESSON, "locked")
    private class Storage : MonetizationStorage {
        var record: String? = null
        var failRead = false
        var cancelRead = false
        var failWrite = false
        var writeThenFail = false
        override fun read(): String? { if (cancelRead) throw CancellationException("read cancelled"); check(!failRead); return record }
        override fun write(record: String) {
            if (writeThenFail) { this.record = record; error("ambiguous") }
            check(!failWrite)
            this.record = record
        }
    }
    private fun evidence(n: String) = RewardEvidence("presentation-$n", "session-$n", "event-$n", "locked", 123L, RewardProvenance.GOOGLE_REWARDED_SDK)
    private fun repository(s: Storage, premium: PremiumEntitlementProvider = PremiumEntitlementProvider { false }) =
        MonetizationRepository(content, s, MonetizationClock { 1_000_000L }, premium)
    private suspend fun start(repo: MonetizationRepository, n: String) {
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(target))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(target, "session-$n"))
        assertEquals(RewardBindingResult.BOUND, repo.bindRewardPresentation(target, "session-$n", "presentation-$n", "event-$n"))
    }

    @Test fun persistedEvidenceSurvivesRecreationAndAppliesExactlyOnce() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        val e = evidence("1")
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(e))
        assertEquals(RewardSessionResult.IN_FLIGHT, repo.cancelRewardSession(target, e.sessionId))
        val recreated = repository(s)
        assertEquals(EvidenceResult.APPLIED, recreated.reconcileEarnedEvidence())
        assertEquals(1, recreated.progress(target).earned)
        assertEquals(EvidenceResult.ALREADY_APPLIED, recreated.persistEarnedEvidence(e))
        assertEquals(EvidenceResult.NOTHING_TO_RECONCILE, recreated.reconcileEarnedEvidence())
        assertEquals(1, recreated.progress(target).earned)
        start(recreated, "2")
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, recreated.persistEarnedEvidence(evidence("2")))
        assertEquals(EvidenceResult.APPLIED, recreated.reconcileEarnedEvidence())
        assertEquals(44_200_000L, recreated.progress(target).expiresAtMillis)
        assertEquals(0, recreated.progress(target).earned)
        assertNull(recreated.rewardRecoverySnapshot().lessonId)
        assertTrue(recreated.myPassesSnapshot().stored!!.lessonPending.isEmpty())
        assertEquals(EvidenceResult.ALREADY_APPLIED, recreated.persistEarnedEvidence(evidence("2")))
    }

    @Test fun ambiguousAndFailedWritesRetainIdentityAndBlockCancellation() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1"); val e = evidence("1")
        s.writeThenFail = true
        assertFailsWith<MonetizationStorageException> { repo.persistEarnedEvidence(e) }
        s.writeThenFail = false
        assertEquals(RewardSessionResult.IN_FLIGHT, repo.cancelRewardSession(target, e.sessionId))
        assertEquals(EvidenceResult.APPLIED, repository(s).reconcileEarnedEvidence())
        assertEquals(EvidenceResult.ALREADY_APPLIED, repo.persistEarnedEvidence(e))
        assertEquals(1, repo.progress(target).earned)
    }

    @Test fun readAndPreCommitWriteFailuresRetainUnconfirmedEvidence() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1"); val e = evidence("1")
        s.failRead = true
        assertFailsWith<MonetizationStorageException> { repo.persistEarnedEvidence(e) }
        s.failRead = false
        s.failWrite = true
        assertFailsWith<MonetizationStorageException> { repo.reconcileEarnedEvidence() }
        s.failWrite = false
        assertEquals(RewardSessionResult.IN_FLIGHT, repo.beginRewardSession(target, "replacement"))
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        assertEquals(1, repo.progress(target).earned)
    }

    @Test fun explicitReadCancellationPropagatesAndRetainsEvidence() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        s.cancelRead = true
        assertFailsWith<CancellationException> { repo.persistEarnedEvidence(evidence("1")) }
        s.cancelRead = false
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        assertEquals(1, repo.progress(target).earned)
    }

    @Test fun ambiguousApplicationIsRecognizedAfterRecreation() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1"); val e = evidence("1")
        repo.persistEarnedEvidence(e)
        s.writeThenFail = true
        assertFailsWith<MonetizationStorageException> { repo.reconcileEarnedEvidence() }
        s.writeThenFail = false
        val recreated = repository(s)
        assertEquals(EvidenceResult.ALREADY_APPLIED, recreated.persistEarnedEvidence(e))
        assertEquals(EvidenceResult.NOTHING_TO_RECONCILE, recreated.reconcileEarnedEvidence())
        assertEquals(1, recreated.progress(target).earned)
    }

    @Test fun recreationDoesNotResolveAnOrphanedSessionOrInventReward() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        val recreated = repository(s)
        assertEquals(EvidenceResult.NOTHING_TO_RECONCILE, recreated.reconcileEarnedEvidence())
        assertEquals(0, recreated.progress(target).earned)
        assertEquals(RewardSessionResult.IN_FLIGHT, recreated.beginRewardSession(target, "new"))
    }

    @Test fun premiumFailureLeavesEvidenceDurableUntilRetry() = runBlocking {
        val s = Storage(); var fail = false
        val repo = repository(s, PremiumEntitlementProvider { if (fail) error("unavailable") else false })
        start(repo, "1"); repo.persistEarnedEvidence(evidence("1")); val before = s.record
        fail = true
        assertFailsWith<IllegalStateException> { repo.reconcileEarnedEvidence() }
        assertEquals(before, s.record)
        fail = false
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
    }

    @Test fun testAdsAndWrongAssociationsNeverGrant() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        assertEquals(EvidenceResult.INVALID, repo.persistEarnedEvidence(evidence("1").copy(provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD)))
        // An authorized binding, rather than a catalog lookup, decides this association.
        assertEquals(EvidenceResult.INCONSISTENT, repo.persistEarnedEvidence(evidence("1").copy(lessonId = "missing")))
        val before = s.record
        assertEquals(EvidenceResult.INCONSISTENT, repo.persistEarnedEvidence(evidence("wrong")))
        assertEquals(before, s.record)
        assertEquals(EvidenceResult.NOTHING_TO_RECONCILE, repo.reconcileEarnedEvidence())
        assertEquals(0, repo.progress(target).earned)
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(evidence("1")))
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
    }

    @Test fun inconsistentPersistedEvidenceIsNeverDiscarded() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(evidence("1")))
        s.record = requireNotNull(s.record).replace("\"sessionId\":\"session-1\"", "\"sessionId\":\"wrong\"")
        val before = s.record
        assertEquals(EvidenceResult.INCONSISTENT, repository(s).reconcileEarnedEvidence())
        assertEquals(before, s.record)
        assertEquals(RewardSessionResult.IN_FLIGHT, repo.cancelRewardSession(target, "session-1"))
    }

    @Test fun concurrentReconciliationIsIdempotent() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1"); repo.persistEarnedEvidence(evidence("1"))
        val results = (1..12).map { async(Dispatchers.Default) { repository(s).reconcileEarnedEvidence() } }.awaitAll()
        assertEquals(1, results.count { it == EvidenceResult.APPLIED })
        assertEquals(1, repo.progress(target).earned)
    }

    @Test fun bindingCannotBeReplacedAndDirectRewardCannotBypassIt() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        assertEquals(RewardBindingResult.ALREADY_BOUND, repo.bindRewardPresentation(target, "session-1", "presentation-1", "event-1"))
        assertEquals(RewardBindingResult.INCONSISTENT, repo.bindRewardPresentation(target, "session-1", "other", "event-1"))
        assertEquals(RewardResult.DEFERRED, repo.recordEarnedReward(target, "event-1", "session-1"))
        assertEquals(0, repo.progress(target).earned)
    }

    @Test fun authorizedEvidenceSurvivesMissingMismatchedAndFailingCatalog() = runBlocking {
        for (mode in 0..2) {
            val s = Storage(); val repo = repository(s); start(repo, "1"); val e = evidence("1")
            lookup = when (mode) {
                0 -> { _ -> null }
                1 -> { _ -> lesson.copy(id = "different") }
                else -> { _ -> error("catalog unavailable") }
            }
            assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(e))
            val persisted = s.record
            if (mode == 2) assertFailsWith<IllegalStateException> { repo.reconcileEarnedEvidence() }
            else assertEquals(EvidenceResult.INCONSISTENT, repo.reconcileEarnedEvidence())
            assertEquals(persisted, s.record)
            assertEquals(0, repo.progress(target).earned)
            lookup = { id -> if (id == lesson.id) lesson else null }
            assertEquals(EvidenceResult.APPLIED, repository(s).reconcileEarnedEvidence())
            assertEquals(EvidenceResult.ALREADY_APPLIED, repo.persistEarnedEvidence(e))
            assertEquals(1, repo.progress(target).earned)
        }
    }

    @Test fun historicalRetryDoesNotDisturbAnotherRetainedRewardOrDependOnCatalog() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1"); val a = evidence("1")
        repo.persistEarnedEvidence(a); assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        start(repo, "2"); val b = evidence("2")
        s.failWrite = true
        assertFailsWith<MonetizationStorageException> { repo.persistEarnedEvidence(b) }
        lookup = { _ -> null }
        s.failRead = true
        assertFailsWith<MonetizationStorageException> { repo.persistEarnedEvidence(a) }
        s.failRead = false
        assertEquals(EvidenceResult.ALREADY_APPLIED, repo.persistEarnedEvidence(a))
        assertEquals(EvidenceResult.INCONSISTENT, repo.persistEarnedEvidence(a.copy(presentationId = "other")))
        assertEquals(RewardSessionResult.IN_FLIGHT, repo.cancelRewardSession(target, b.sessionId))
        lookup = { id -> if (id == lesson.id) lesson else null }
        s.failWrite = false
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        assertEquals(EvidenceResult.ALREADY_APPLIED, repo.persistEarnedEvidence(b))
        assertEquals(44_200_000L, repo.progress(target).expiresAtMillis)
    }

    @Test fun unreadableUnassociatedCallbackIsRevalidatedWithoutPoisoningSession() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1")
        s.failRead = true
        assertFailsWith<MonetizationStorageException> { repo.persistEarnedEvidence(evidence("wrong")) }
        s.failRead = false
        assertEquals(EvidenceResult.INCONSISTENT, repo.reconcileEarnedEvidence())
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(evidence("1")))
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        assertEquals(1, repo.progress(target).earned)
    }

    @Test fun validatedAmbiguousEvidenceCannotBeReplacedByUnrelatedCallback() = runBlocking {
        val s = Storage(); val repo = repository(s); start(repo, "1"); val a = evidence("1")
        s.writeThenFail = true
        assertFailsWith<MonetizationStorageException> { repo.persistEarnedEvidence(a) }
        s.writeThenFail = false
        val saved = s.record
        assertEquals(EvidenceResult.INCONSISTENT, repo.persistEarnedEvidence(evidence("wrong")))
        assertEquals(saved, s.record)
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        assertEquals(1, repo.progress(target).earned)
    }

    @Test fun premiumAfterEarningPreservesProgressWithoutActivating() = runBlocking {
        val s = Storage(); var hasPremium = false
        val repo = repository(s, PremiumEntitlementProvider { hasPremium })
        start(repo, "1"); repo.persistEarnedEvidence(evidence("1")); repo.reconcileEarnedEvidence()
        start(repo, "2"); repo.persistEarnedEvidence(evidence("2"))
        hasPremium = true
        assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        assertEquals(2, repo.progress(target).earned)
        assertNull(repo.progress(target).expiresAtMillis)
    }

    @Test fun originalV4WithoutEvidenceFieldsLoadsRepeatedly() = runBlocking {
        val s = Storage()
        s.record = """{"version":4,"lessonPasses":{},"lessonProgress":{},"rewardEvents":[],"lessonActivations":0,"pendingLesson":null,"lessonInFlight":null,"usedSessionIds":[],"legacyConflicts":false}"""
        val original = s.record
        assertEquals(0, repository(s).progress(target).earned)
        assertEquals(0, repository(s).progress(target).earned)
        assertEquals(original, s.record)
    }
    @Test fun closedPresentationEvidenceActivationClearsConsumedPendingTarget() = runBlocking {
        val repo = repository(Storage())
        for (n in listOf("1", "2")) {
            start(repo, n)
            assertTrue(repo.closeRewardPresentation(target, RewardedIds("session-$n", "presentation-$n", "event-$n")))
            assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(evidence(n)))
            assertEquals(EvidenceResult.APPLIED, repo.reconcileEarnedEvidence())
        }
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertTrue(repo.myPassesSnapshot().stored!!.lessonPending.isEmpty())
        assertEquals(44_200_000L, repo.progress(target).expiresAtMillis)
        assertEquals(EvidenceResult.ALREADY_APPLIED, repo.persistEarnedEvidence(evidence("2")))
    }

    @Test fun deferredClosedEvidenceActivationConsumesTargetAfterConfirmedSwitch() = runBlocking {
        val otherLesson = Lesson("other", "arrays", "Other", 2, 0, "")
        lookup = { id -> when (id) { lesson.id -> lesson; otherLesson.id -> otherLesson; else -> null } }
        val repo = repository(Storage())
        for (n in listOf("1", "2")) {
            start(repo, n)
            assertTrue(repo.closeRewardPresentation(target, RewardedIds("session-$n", "presentation-$n", "event-$n")))
        }
        val other = PassTarget(PassKind.LESSON, otherLesson.id)
        val switch = repo.previewPendingTarget(other)
        assertEquals(PendingSelectionResult.SELECTED,
            repo.selectPendingTarget(other, switch.conflictingProgress, switch.rewardEventCount))
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(evidence("1")))
        assertEquals(EvidenceResult.PERSISTED_AWAITING_RECONCILIATION, repo.persistEarnedEvidence(evidence("2")))
        val preview = repo.previewPendingTarget(target)
        assertEquals(PendingSelectionResult.SELECTED,
            repo.settleDeferredReward(target, preview.conflictingProgress, preview.rewardEventCount, 2))
        assertEquals(44_200_000L, repo.progress(target).expiresAtMillis)
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertTrue(repo.myPassesSnapshot().stored!!.lessonPending.isEmpty())
    }

}
