package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.navigation.UnlockChoice
import com.example.learndsandalgorithm.presentation.navigation.UnlockModalState
import com.example.learndsandalgorithm.presentation.navigation.loadUnlockData
import com.example.learndsandalgorithm.presentation.navigation.loadMyPasses
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlin.test.*

class MonetizationRepositoryTest {
    private val lessons = listOf(
        Lesson("lesson_arrays_1", "arrays", "Free", 1, 0, ""),
        Lesson("locked1", "arrays", "One", 2, 0, ""),
        Lesson("locked2", "arrays", "Two", 3, 0, ""),
        Lesson("other", "other", "Other", 1, 0, "")
    )
    private val content = object : ContentRepository by productionTestContentRepository() {
        override suspend fun getLessonById(id: String) = lessons.find { it.id == id }
        override suspend fun getTopics() = listOf("arrays", "other").mapIndexed { i, id ->
            Topic(id, id, TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, i)
        }
        override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
    }
    private class MemoryStorage : MonetizationStorage {
        var value: String? = null
        var fail = false
        var writes = 0
        var failAfterWrite = false
        override fun read() = value
        override fun write(record: String) {
            if (fail) error("write failed")
            writes++; value = record
            if (failAfterWrite) { failAfterWrite = false; error("ambiguous write") }
        }
    }
    private class MapStorage(private val settings: MapSettings) : MonetizationStorage {
        override fun read(): String? = settings.getStringOrNull("monetization.v1.state")
        override fun write(record: String) = settings.putString("monetization.v1.state", record)
    }
    private class FakeClock(var value: Long = 1_000_000L) : MonetizationClock {
        override fun nowMillis() = value
    }
    private val lesson = PassTarget(PassKind.LESSON, "locked1")

    @Test fun failedInitialSelectionRetiresAbsentOrExistingPreviousRecordWithoutWriting() = runBlocking {
        for (existing in listOf(false, true)) {
            val storage = MemoryStorage()
            val repo = MonetizationRepository(content, storage, FakeClock())
            if (existing) {
                assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
                assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "previous-session"))
                assertEquals(RewardSessionResult.CANCELLED, repo.cancelRewardSession(lesson, "previous-session"))
                // An existing empty record with no pending target is produced by exact cleanup.
                assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
                val raw = requireNotNull(storage.value)
                storage.value = raw.replace("\"pendingLesson\":\"locked1\"", "\"pendingLesson\":null")
            }
            val before = storage.value
            val writes = storage.writes
            val lease = RewardedSelectionLease()
            storage.fail = true
            assertFailsWith<MonetizationStorageException> { repo.selectPendingTargetForPresentation(lesson, lease) }
            storage.fail = false
            repo.resolvePresentationSelection(lease)
            assertEquals(before, storage.value)
            assertEquals(writes, storage.writes)
            assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(PassTarget(PassKind.LESSON, "locked2")))
        }
    }

    @Test fun failedInitialSelectionProtectsUnexpectedRecordAndSupersedingLease() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val old = RewardedSelectionLease()
        storage.failAfterWrite = true
        assertFailsWith<MonetizationStorageException> { repo.selectPendingTargetForPresentation(lesson, old) }
        val selected = storage.value
        storage.value = "unexpected third record"
        assertFalse(repo.clearPresentationSelection(old))
        assertEquals("unexpected third record", storage.value)
        storage.value = selected
        assertTrue(repo.clearPresentationSelection(old))
        val replacement = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, replacement))
        assertFalse(repo.clearPresentationSelection(old))
        assertTrue(repo.previewPendingTarget(lesson).matchesPendingTarget)
        assertTrue(repo.clearPresentationSelection(replacement))
    }

    @Test fun lessonPassExpiresAtTwelveHourBoundary(): Unit = runBlocking {
        val clock = FakeClock()
        val repository = MonetizationRepository(content, MemoryStorage(), clock)
        val activatedAt = clock.value
        assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repository.beginRewardSession(lesson, "boundary-session-1"))
        assertEquals(RewardResult.PROGRESS, repository.recordEarnedReward(lesson, "boundary-event-1", "boundary-session-1"))
        assertEquals(LessonAccess.LOCKED, repository.access(lesson.id))
        assertEquals(RewardSessionResult.STARTED, repository.beginRewardSession(lesson, "boundary-session-2"))
        assertEquals(RewardResult.ACTIVATED, repository.recordEarnedReward(lesson, "boundary-event-2", "boundary-session-2"))
        assertEquals(activatedAt + 43_200_000L, repository.progress(lesson).expiresAtMillis)
        clock.value = activatedAt + 43_200_000L - 1
        assertEquals(LessonAccess.LESSON_PASS, repository.access(lesson.id))
        assertEquals(LessonAccess.LOCKED, repository.access("locked2"))
        clock.value++
        assertEquals(LessonAccess.LOCKED, repository.access(lesson.id))
        clock.value++
        assertEquals(LessonAccess.LOCKED, repository.access(lesson.id))
    }

    @Test fun unlockSnapshotReadsPendingIdentityAndEligibilityTogether(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        var premiumReads = 0
        val repo = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider {
            premiumReads++
            false
        })
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        val record = storage.value
        val before = premiumReads
        val snapshot = repo.unlockSnapshot(listOf(lesson))
        assertEquals(before + 1, premiumReads)
        assertEquals(clock.value, snapshot.entitlement.evaluatedAtMillis)
        for (target in listOf(lesson)) {
            val preview = snapshot.previews.getValue(target)
            assertTrue(preview.matchesPendingTarget)
            assertEquals(0, preview.status.earned)
            assertEquals(AcquisitionEligibility.ELIGIBLE, preview.status.eligibility)
            assertTrue(preview.conflictingProgress.isEmpty())
        }
        assertEquals(record, storage.value)
    }

    @Test fun unlockSnapshotRecoversVerificationAndUsesOneExpirationTime(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        var unavailable = false
        val repo = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider {
            if (unavailable) error("verification unavailable")
            false
        })
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        repeat(2) { i ->
            val session = "unlock-snapshot-$i"
            assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, session))
            repo.recordEarnedReward(lesson, "unlock-snapshot-event-$i", session)
        }
        val record = storage.value
        val active = repo.unlockSnapshot(listOf(lesson))
        assertEquals(AcquisitionEligibility.ACTIVE, active.previews.getValue(lesson).status.eligibility)
        assertTrue(lesson.id in active.entitlement.activeLessonPasses)
        clock.value += PassKind.LESSON.durationMillis
        unavailable = true
        assertFailsWith<IllegalStateException> { repo.unlockSnapshot(listOf(lesson)) }
        unavailable = false
        val expired = repo.unlockSnapshot(listOf(lesson))
        assertFalse(lesson.id in expired.entitlement.activeLessonPasses)
        assertEquals(PassLifecycle.EXPIRED, expired.previews.getValue(lesson).status.lifecycle)
        assertEquals(AcquisitionEligibility.ELIGIBLE, expired.previews.getValue(lesson).status.eligibility)
        assertEquals(record, storage.value)
    }

    @Test fun modalReadsAndDeferredContinuationsDoNotMutateMonetization(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        var premium = false
        val repository = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider { premium })
        val access = LessonAccessService(content, repository)
        assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(lesson))
        val before = storage.value
        val writesBefore = storage.writes
        var navigations = 0
        val state = UnlockModalState(this, load = { loadUnlockData("locked1", content, repository, access) },
            resolveTitles = { emptyMap() }, now = { clock.value },
            onPremium = { navigations++ })
        state.onForeground()!!.join()
        storage.value = "invalid"
        state.refresh()!!.join()
        assertNotNull(state.error)
        assertNotNull(state.data)
        assertNull(state.continueChoice(UnlockChoice.LESSON))
        storage.value = before
        state.refresh()!!.join()
        assertNull(state.error)
        state.continueChoice(UnlockChoice.LESSON)!!.join()
        assertNotNull(state.notice)
        state.clearNotice()
        premium = true
        state.continueChoice(UnlockChoice.PREMIUM)!!.join()
        assertEquals(0, navigations)
        assertEquals(before, storage.value)
        assertEquals(writesBefore, storage.writes)
        assertTrue(premium)
        state.close()
    }

    @Test fun myPassesReadsRetainedHistoryCountersAndLegacyProgressWithoutMutation(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":2,"lessonPasses":{"locked1":1000001,"lesson_arrays_1":1000002,"missing":1000002},"topicPasses":{"arrays":1000001},"lessonProgress":{"locked1":2,"locked2":1,"missing":1},"topicProgress":{"arrays":4},"rewardEvents":["old"],"lessonActivations":2,"topicActivations":1}"""
        val clock = FakeClock()
        var premium = true
        val repository = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider { premium })
        val current = loadMyPasses(content, repository)
        assertEquals(true, current.premium)
        assertEquals(0, current.lessonRemaining)
        assertEquals(setOf("locked1"), current.passes.map { it.targetId }.toSet())
        assertEquals(setOf("locked1", "locked2"), current.pending.map { it.target.id }.toSet())
        assertEquals(2, current.pending.first { it.target.id == "locked1" }.preview.status.earned)
        clock.value = 1_000_001L
        val expired = loadMyPasses(content, repository)
        assertTrue(expired.passes.all { it.expiresAtMillis <= clock.value })
        assertEquals(current.passes, expired.passes)
        assertEquals(1, storage.writes)
        premium = false
    }

    @Test fun myPassesZeroPendingAndUnavailableStatesAreDistinct(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        var verify = true
        val repository = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider {
            if (!verify) error("unavailable")
            false
        })
        val empty = loadMyPasses(content, repository)
        assertTrue(empty.storageAvailable)
        assertTrue(empty.pending.isEmpty())
        assertEquals(2, empty.lessonRemaining)
        assertEquals(PendingSelectionResult.SELECTED, repository.selectPendingTarget(lesson))
        val pending = loadMyPasses(content, repository).pending
        assertEquals(setOf(lesson), pending.map { it.target }.toSet())
        assertTrue(pending.all { it.preview.matchesPendingTarget && it.preview.status.earned == 0 })
        val before = storage.value
        verify = false
        val verificationFailure = loadMyPasses(content, repository)
        assertNull(verificationFailure.premium)
        assertTrue(verificationFailure.storageAvailable)
        assertEquals(1, verificationFailure.pending.size)
        verify = true
        storage.value = "invalid"
        val storageFailure = loadMyPasses(content, repository)
        assertFalse(storageFailure.storageAvailable)
        assertNull(storageFailure.lessonRemaining)
        storage.value = before
        assertEquals(1, loadMyPasses(content, repository).pending.size)
    }

    @Test fun entitlementSnapshotIsReadOnlyFreshAndUsesLessonPrecedence(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        var isPremium = false
        var premiumReads = 0
        val repo = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider {
            premiumReads++
            isPremium
        })
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        repeat(2) { i ->
            val session = "snapshot-lesson-$i"
            assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, session))
            repo.recordEarnedReward(lesson, "snapshot-lesson-event-$i", session)
        }
        val lessonOnly = repo.entitlementSnapshot()
        assertEquals(LessonAccess.LESSON_PASS, lessonOnly.access(lessons[1]))
        val record = storage.value
        val priorPremiumReads = premiumReads
        val snapshot = repo.entitlementSnapshot()
        assertEquals(priorPremiumReads + 1, premiumReads)
        assertEquals(LessonAccess.FREE, snapshot.access(lessons[0]))
        assertEquals(LessonAccess.LESSON_PASS, snapshot.access(lessons[1]))
        assertEquals(record, storage.value)
        clock.value += PassKind.LESSON.durationMillis
        val afterLessonExpiry = repo.entitlementSnapshot()
        assertEquals(LessonAccess.LOCKED, afterLessonExpiry.access(lessons[1]))
        val expired = repo.entitlementSnapshot()
        assertEquals(LessonAccess.LOCKED, expired.access(lessons[1]))
        assertEquals(LessonAccess.LESSON_PASS, snapshot.access(lessons[1]))
        isPremium = true
        val premiumSnapshot = repo.entitlementSnapshot()
        assertEquals(LessonAccess.PREMIUM, premiumSnapshot.access(lessons[1]))
        assertEquals(LessonAccess.FREE, premiumSnapshot.access(lessons[0]))
        assertEquals(record, storage.value)
        storage.value = "invalid"
        val degraded = repo.entitlementSnapshot()
        assertFalse(degraded.temporaryPassesAvailable)
        assertEquals(LessonAccess.PREMIUM, degraded.access(lessons[1]))
        isPremium = false
        val freeOnly = repo.entitlementSnapshot()
        assertEquals(LessonAccess.FREE, freeOnly.access(lessons[0]))
        assertEquals(LessonAccess.LOCKED, freeOnly.access(lessons[1]))
        assertFailsWith<MonetizationStorageException> { repo.selectPendingTarget(lesson) }
        assertEquals("invalid", storage.value)
    }

    @Test fun slowPremiumVerificationDoesNotHoldStorageMutex(): Unit = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock(), PremiumEntitlementProvider {
            started.complete(Unit)
            release.await()
            false
        })
        val snapshot = async { repo.entitlementSnapshot() }
        try {
            withTimeout(10_000) { started.await() }
            val progress = withTimeout(10_000) { repo.progress(lesson) }
            assertEquals(0, progress.earned)
        } finally {
            release.complete(Unit)
        }
        assertTrue(snapshot.await().premiumVerificationAvailable)
    }

    @Test fun snapshotPropagatesCancellationAndReportsPremiumProviderErrors(): Unit = runBlocking {
        val cancelStorage = object : MonetizationStorage {
            override fun read(): String? = throw CancellationException("cancelled")
            override fun write(record: String) = Unit
        }
        val cancelled = MonetizationRepository(content, cancelStorage, FakeClock())
        assertFailsWith<CancellationException> { cancelled.entitlementSnapshot() }
        val brokenProvider = MonetizationRepository(content, MemoryStorage(), FakeClock(),
            PremiumEntitlementProvider { throw IllegalStateException("provider bug") })
        assertFalse(brokenProvider.entitlementSnapshot().premiumVerificationAvailable)
        val cancelledProvider = MonetizationRepository(content, MemoryStorage(), FakeClock(),
            PremiumEntitlementProvider { throw CancellationException("cancelled") })
        assertFailsWith<CancellationException> { cancelledProvider.entitlementSnapshot() }
    }

    @Test fun catalogMatchesRealCurriculum(): Unit = runBlocking {
        val repo = productionTestContentRepository()
        val topics = repo.getTopics()
        val all = topics.flatMap { repo.getLessonsByTopic(it.id) }
        assertEquals(19, topics.size)
        assertEquals(94, all.size)
        assertEquals(94, all.map { it.id }.toSet().size)
        val approved = """
            lesson_introduction_ds_1 lesson_introduction_ds_2 lesson_arrays_1 lesson_arrays_2 lesson_arrays_3
            lesson_linked_list_1 lesson_linked_list_2 lesson_stack_1 lesson_stack_2 lesson_queues_1 lesson_queues_2
            lesson_hash_tables_1 lesson_hash_tables_2 lesson_trees_1 lesson_trees_2 lesson_heap_1
            lesson_graphs_1 lesson_graphs_2 lesson_graphs_3 lesson_introduction_algo_1 lesson_introduction_algo_2 lesson_introduction_algo_3
            searching_1 searching_2 searching_3 sorting_1 sorting_4 lesson_brute_force_1
            lesson_iteration_recursion_1 lesson_iteration_recursion_3 lesson_divide_conquer_1 lesson_divide_conquer_3
            lesson_greedy_1 lesson_backtracking_1 lesson_dynamic_programming_1 lesson_dynamic_programming_2 lesson_branch_bound_1
        """.trim().split(Regex("\\s+")).toSet()
        assertEquals(37, approved.size)
        assertEquals(approved, FreeLessonCatalog.lessonIds)
        assertEquals(37, FreeLessonCatalog.lessonIds.size)
        assertTrue(all.map { it.id }.toSet().containsAll(FreeLessonCatalog.lessonIds))
        assertEquals(57, all.count { it.id !in FreeLessonCatalog.lessonIds })
        assertTrue(topics.all { topic -> all.any { it.topicId == topic.id && it.id in FreeLessonCatalog.lessonIds } })
        val questionCount = topics.sumOf { repo.getQuestionsByTopic(it.id).size } +
            all.sumOf { repo.getQuestionsByLessonId(it.id).size }
        assertEquals(446, questionCount)
    }

    @Test fun accessScopesPrecedenceAndExpiration(): Unit = runBlocking {
        val clock = FakeClock()
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, clock)
        assertEquals(LessonAccess.FREE, repo.access("lesson_arrays_1"))
        assertEquals(LessonAccess.LOCKED, repo.access("missing"))
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        val premium = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider { true })
        assertEquals(LessonAccess.PREMIUM, premium.access("locked1"))
        assertEquals(LessonAccess.FREE, premium.access("lesson_arrays_1"))
        assertEquals(LessonAccess.LOCKED, premium.access("missing"))
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "ls1"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "l1", "ls1"))
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "ls2"))
        assertEquals(RewardResult.ACTIVATED, repo.recordEarnedReward(lesson, "l2", "ls2"))
        val expiry = clock.value + 43_200_000L
        assertEquals(expiry, repo.progress(lesson).expiresAtMillis)
        assertEquals(LessonAccess.LESSON_PASS, repo.access("locked1"))
        assertEquals(LessonAccess.LOCKED, repo.access("locked2"))
        assertEquals(LessonAccess.LOCKED, repo.access("other"))
        clock.value = expiry
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        assertEquals(LessonAccess.LOCKED, repo.access("locked2"))
    }

    @Test fun persistenceDeduplicationRenewalAndIndependentTargets(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        fun repo() = MonetizationRepository(content, storage, clock)
        val other = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "sa"))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "a", "sa"))
        assertEquals(RewardResult.DUPLICATE, repo().recordEarnedReward(lesson, "a", "sa"))
        assertEquals(1, repo().progress(lesson).earned)
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "sc"))
        assertEquals(RewardResult.ACTIVATED, repo().recordEarnedReward(lesson, "c", "sc"))
        val expiry = repo().progress(lesson).expiresAtMillis!!
        assertEquals(RewardResult.DUPLICATE, repo().recordEarnedReward(lesson, "c", "sc"))
        clock.value = expiry
        assertEquals(LessonAccess.LOCKED, repo().access("locked1"))
        assertNull(repo().rewardRecoverySnapshot().lessonId)
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "sd"))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "d", "sd"))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "se"))
        assertEquals(RewardResult.ACTIVATED, repo().recordEarnedReward(lesson, "e", "se"))
        assertEquals(expiry + PassKind.LESSON.durationMillis, repo().progress(lesson).expiresAtMillis)
        assertEquals(RewardResult.INVALID_TARGET, repo().recordEarnedReward(PassTarget(PassKind.LESSON, "missing"), "g", "sg"))
        assertEquals(AcquisitionEligibility.FREE, repo().status(PassTarget(PassKind.LESSON, "lesson_arrays_1")).eligibility)
        val premium = MonetizationRepository(content, storage, clock, PremiumEntitlementProvider { true })
        assertEquals(AcquisitionEligibility.PREMIUM, premium.status(other).eligibility)
    }

    @Test fun concurrencyAndFailedWrites(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        val repo = MonetizationRepository(content, storage, clock)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "same-session"))
        val results = (1..30).map { async(Dispatchers.Default) { repo.recordEarnedReward(lesson, "same", "same-session") } }.awaitAll()
        assertEquals(1, results.count { it == RewardResult.PROGRESS })
        assertEquals(29, results.count { it == RewardResult.DUPLICATE })
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "final-session"))
        val finalResults = (1..20).map { async(Dispatchers.Default) { MonetizationRepository(content, storage, clock).recordEarnedReward(lesson, "final", "final-session") } }.awaitAll()
        assertEquals(1, finalResults.count { it == RewardResult.ACTIVATED })
        assertEquals(19, finalResults.count { it == RewardResult.DUPLICATE })
        val failing = MemoryStorage().also { it.fail = true }
        val failureRepo = MonetizationRepository(content, failing, clock)
        assertFailsWith<MonetizationStorageException> { failureRepo.selectPendingTarget(lesson) }
        assertNull(failing.value)
        assertEquals(LessonAccess.LOCKED, failureRepo.access("locked1"))
        failing.fail = false
        assertEquals(PendingSelectionResult.SELECTED, failureRepo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, failureRepo.beginRewardSession(lesson, "first-session"))
        assertEquals(RewardResult.PROGRESS, failureRepo.recordEarnedReward(lesson, "first", "first-session"))
        assertEquals(RewardSessionResult.STARTED, failureRepo.beginRewardSession(lesson, "last-session"))
        failing.fail = true
        assertFailsWith<MonetizationStorageException> { failureRepo.recordEarnedReward(lesson, "last", "last-session") }
        assertEquals(1, failureRepo.progress(lesson).earned)
        assertEquals(2, failureRepo.status(lesson).remainingOpportunities)
        assertEquals(LessonAccess.LOCKED, failureRepo.access("locked1"))
        failing.fail = false
        assertEquals(RewardResult.ACTIVATED, failureRepo.recordEarnedReward(lesson, "last", "last-session"))
        assertEquals(1, failureRepo.status(lesson).remainingOpportunities)
        failing.value = "not json"
        assertFailsWith<IllegalStateException> { failureRepo.access("locked1") }
        failing.value = "{}"
        assertFailsWith<IllegalStateException> { failureRepo.recordEarnedReward(lesson, "failure", "session") }
        failing.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[]}"""
        assertFailsWith<IllegalStateException> { failureRepo.recordEarnedReward(lesson, "failure", "session") }
        failing.value = """{"version":2,"lessonPasses":{"locked1":123},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0}"""
        assertFailsWith<MonetizationStorageException> { failureRepo.status(lesson) }
        failing.value = """{"version":1,"lessonPasses":{"locked1":-1},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[]}"""
        assertFailsWith<IllegalStateException> { failureRepo.access("locked1") }
        failing.value = """{"version":1,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":2},"topicProgress":{},"rewardEvents":[]}"""
        assertFailsWith<MonetizationStorageException> { failureRepo.status(lesson) }
        Unit
    }

    @Test fun twoLessonsUseTwoOpportunitiesSequentially(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        fun repo() = MonetizationRepository(content, storage, clock)
        val second = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(2, repo().status(lesson).remainingOpportunities)
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "s1"))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "one", "s1"))
        assertEquals(2, repo().status(lesson).remainingOpportunities)
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "s2"))
        assertEquals(RewardResult.ACTIVATED, repo().recordEarnedReward(lesson, "two", "s2"))
        assertEquals(AcquisitionEligibility.ANOTHER_LESSON_ACTIVE, repo().status(second).eligibility)
        assertEquals(PendingSelectionResult.INELIGIBLE, repo().selectPendingTarget(second, mapOf("locked1" to 0)))
        clock.value = repo().progress(lesson).expiresAtMillis!!
        assertEquals(PassLifecycle.EXPIRED, repo().status(lesson).lifecycle)
        assertTrue(repo().previewPendingTarget(second).conflictingProgress.isEmpty())
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(second))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(second, "s3"))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(second, "three", "s3"))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(second, "s4"))
        assertEquals(RewardResult.ACTIVATED, repo().recordEarnedReward(second, "four", "s4"))
        assertEquals(0, repo().status(lesson).remainingOpportunities)
        assertEquals(AcquisitionEligibility.EXHAUSTED, repo().status(lesson).eligibility)
        assertEquals(RewardResult.DUPLICATE, repo().recordEarnedReward(second, "four", "s4"))
        clock.value = repo().progress(second).expiresAtMillis!!
        assertEquals(LessonAccess.LOCKED, repo().access("locked2"))
    }

    @Test fun conflictingLegacyProgressRemainsVisibleInStableOrder(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":1,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked2":1,"locked1":1},"topicProgress":{"arrays":1},"rewardEvents":["old"]}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertEquals(listOf("locked1", "locked2"), repo.pendingProgress(PassKind.LESSON).keys.toList())
        assertEquals(RewardResult.DUPLICATE, repo.recordEarnedReward(lesson, "old", "legacy-session"))
    }

    @Test fun targetPreviewDoesNotAlterLegacyProgress(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":2},"topicProgress":{"arrays":1},"rewardEvents":["old"],"lessonActivations":0,"topicActivations":0}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        repo.pendingProgress(PassKind.LESSON)
        val original = storage.value
        val preview = repo.previewPendingTarget(PassTarget(PassKind.LESSON, "locked2"))
        assertEquals(mapOf("locked1" to 2), preview.conflictingProgress)
        assertEquals(setOf("locked1"), preview.protectedTargets)
        assertEquals(original, storage.value)
    }

    @Test fun legacyConflictsCanBeResolvedWithoutRestoringOpportunities(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":1,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":1,"locked2":1},"topicProgress":{"arrays":1},"rewardEvents":["old"]}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        repo.pendingProgress(PassKind.LESSON)
        val original = storage.value
        assertEquals(PendingSelectionResult.CONFLICT, repo.resolveLegacyProgress(lesson, emptyMap(), 0))
        assertEquals(original, storage.value)
        assertEquals(PendingSelectionResult.INELIGIBLE, repo.resolveLegacyProgress(lesson, mapOf("locked2" to 1), repo.previewPendingTarget(lesson).rewardEventCount))
        assertEquals(original, storage.value)
        assertEquals(PendingSelectionResult.SELECTED, repo.prioritizeLegacyEarned(lesson))
        assertEquals(mapOf("locked1" to 1, "locked2" to 1), repo.pendingProgress(PassKind.LESSON))
        assertEquals(0, repo.status(lesson).remainingOpportunities)
        assertEquals(RewardResult.DUPLICATE, repo.recordEarnedReward(lesson, "old", "legacy-session"))
    }

    @Test fun emptyLegacyStateRetainsOpportunities(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":1,"lessonPasses":{},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[]}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertEquals(2, repo.status(lesson).remainingOpportunities)
    }

    @Test fun legacyRecordWithUnexpectedHistoryIsNotTreatedAsEmpty(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":1,"lessonPasses":{},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"usedSessionIds":["old-session"]}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertEquals(0, repo.status(lesson).remainingOpportunities)
    }

    @Test fun legacyMigrationKeepsPassAndConservativelyExhaustsOpportunities(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        val expiry = clock.value + 5000
        storage.value = """{"version":1,"lessonPasses":{"locked1":$expiry},"topicPasses":{},"lessonProgress":{"locked2":1},"topicProgress":{},"rewardEvents":["old"]}"""
        val repo = MonetizationRepository(content, storage, clock)
        assertEquals(LessonAccess.LESSON_PASS, repo.access("locked1"))
        assertEquals(1, repo.progress(PassTarget(PassKind.LESSON, "locked2")).earned)
        assertEquals(0, repo.status(lesson).remainingOpportunities)
        assertEquals(RewardResult.DUPLICATE, repo.recordEarnedReward(lesson, "old", "legacy-session"))
        assertEquals(PendingSelectionResult.SELECTED, repo.resolveLegacyProgress(PassTarget(PassKind.LESSON, "locked2"), emptyMap(), 1))
        val recreated = MonetizationRepository(content, storage, clock)
        assertEquals(0, recreated.status(lesson).remainingOpportunities)
        assertEquals(LessonAccess.LESSON_PASS, recreated.access("locked1"))
        assertEquals(1, recreated.progress(PassTarget(PassKind.LESSON, "locked2")).earned)
        assertEquals(RewardResult.DUPLICATE, recreated.recordEarnedReward(lesson, "old", "legacy-session"))
    }

    @Test fun sameLessonCanBeActivatedTwiceAndNotThrice(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        fun repo() = MonetizationRepository(content, storage, clock)
        repeat(2) { n ->
            assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
            assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "start-session-$n"))
            assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "start-$n", "start-session-$n"))
            assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "finish-session-$n"))
            assertEquals(RewardResult.ACTIVATED, repo().recordEarnedReward(lesson, "finish-$n", "finish-session-$n"))
            assertEquals(clock.value + 43_200_000L, repo().progress(lesson).expiresAtMillis)
            clock.value = repo().progress(lesson).expiresAtMillis!!
        }
        assertEquals(AcquisitionEligibility.EXHAUSTED, repo().status(lesson).eligibility)
        assertEquals(0, repo().status(lesson).remainingOpportunities)
        assertEquals(PendingSelectionResult.INELIGIBLE, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.INELIGIBLE, repo().beginRewardSession(lesson, "third-session"))
        assertEquals(LessonAccess.LOCKED, repo().access("locked1"))
    }

    @Test fun lessonPassExpiresWithoutUnlockingOtherTopics(): Unit = runBlocking {
        val clock = FakeClock()
        val repo = MonetizationRepository(content, MemoryStorage(), clock)
        suspend fun earn(target: PassTarget, event: String): RewardResult {
            assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(target, "session-$event"))
            return repo.recordEarnedReward(target, event, "session-$event")
        }
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardResult.PROGRESS, earn(lesson, "l1"))
        assertEquals(RewardResult.ACTIVATED, earn(lesson, "l2"))
        val lessonExpiry = repo.progress(lesson).expiresAtMillis!!
        assertEquals(LessonAccess.LESSON_PASS, repo.access("locked1"))
        assertEquals(LessonAccess.LOCKED, repo.access("other"))
        clock.value = lessonExpiry
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        assertEquals(LessonAccess.LOCKED, repo.access("other"))
    }

    @Test fun concurrentSwitchAndRewardCannotLoseEarnedProgress(): Unit = runBlocking {
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock())
        val second = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "session"))
        val reward = async(Dispatchers.Default) { repo.recordEarnedReward(lesson, "event", "session") }
        val switch = async(Dispatchers.Default) { repo.selectPendingTarget(second, mapOf("locked1" to 0), 0) }
        assertEquals(RewardResult.PROGRESS, reward.await())
        assertTrue(switch.await() in setOf(PendingSelectionResult.IN_FLIGHT, PendingSelectionResult.CONFLICT))
        assertEquals(1, repo.progress(lesson).earned)
        assertEquals(0, repo.progress(second).earned)
        assertEquals(2, repo.status(lesson).remainingOpportunities)
    }

    @Test fun storageCancellationIsNotConvertedToFailure(): Unit = runBlocking {
        val cancelledStorage = object : MonetizationStorage {
            override fun read(): String? = throw CancellationException("cancelled")
            override fun write(record: String) = Unit
        }
        val repo = MonetizationRepository(content, cancelledStorage, FakeClock())
        assertFailsWith<CancellationException> { repo.status(lesson) }
        Unit
    }

    @Test fun fullyEarnedDeferredProgressCannotBeDiscarded(): Unit = runBlocking {
        val storage = MemoryStorage()
        var premium = false
        val repo = MonetizationRepository(content, storage, FakeClock(), PremiumEntitlementProvider { premium })
        val other = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "s1"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "r1", "s1"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "s2"))
        premium = true
        assertEquals(RewardResult.DEFERRED, repo.recordEarnedReward(lesson, "r2", "s2"))
        premium = false
        val before = storage.value
        assertEquals(PendingSelectionResult.PROTECTED, repo.selectPendingTarget(other, mapOf("locked1" to 2)))
        assertEquals(before, storage.value)
        assertEquals(2, repo.progress(lesson).earned)
        assertEquals(RewardResult.ACTIVATED, repo.activateEarned(lesson))
    }

    @Test fun earnedRewardSurvivesPremiumChangeDuringAdvertisement(): Unit = runBlocking {
        val storage = MemoryStorage()
        var verified = false
        val provider = PremiumEntitlementProvider { verified }
        fun repo() = MonetizationRepository(content, storage, FakeClock(), provider)
        assertEquals(AcquisitionEligibility.ELIGIBLE, repo().status(lesson).eligibility)
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "ad-session-1"))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "ad-1", "ad-session-1"))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "ad-session-2"))
        verified = true
        assertEquals(RewardResult.DEFERRED, repo().recordEarnedReward(lesson, "ad-2", "ad-session-2"))
        assertEquals(2, repo().progress(lesson).earned)
        assertEquals(2, repo().status(lesson).remainingOpportunities)
        assertEquals(AcquisitionEligibility.PREMIUM, repo().status(lesson).eligibility)
        verified = false
        assertEquals(AcquisitionEligibility.READY_TO_ACTIVATE, repo().status(lesson).eligibility)
        assertEquals(RewardResult.ACTIVATED, repo().activateEarned(lesson))
        assertEquals(1, repo().status(lesson).remainingOpportunities)
    }

    @Test fun statusReportsLifecycleAndStorageErrors(): Unit = runBlocking {
        val clock = FakeClock()
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, clock)
        assertEquals(AcquisitionEligibility.INVALID_TARGET, repo.status(PassTarget(PassKind.LESSON, "missing")).eligibility)
        assertEquals(PassLifecycle.NOT_STARTED, repo.status(lesson).lifecycle)
        assertEquals(AcquisitionEligibility.ELIGIBLE, repo.status(lesson).eligibility)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "first-session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "first", "first-session"))
        assertEquals(PassLifecycle.PARTIAL, repo.status(lesson).lifecycle)
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "second-session"))
        assertEquals(RewardResult.ACTIVATED, repo.recordEarnedReward(lesson, "second", "second-session"))
        assertEquals(PassLifecycle.ACTIVE, repo.status(lesson).lifecycle)
        assertEquals(AcquisitionEligibility.ACTIVE, repo.status(lesson).eligibility)
        clock.value = repo.progress(lesson).expiresAtMillis!!
        assertEquals(PassLifecycle.EXPIRED, repo.status(lesson).lifecycle)
        storage.value = "malformed"
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        Unit
    }

    @Test fun lessonPassCanBeAcquiredAndExpires(): Unit = runBlocking {
        val clock = FakeClock()
        val repo = MonetizationRepository(content, MemoryStorage(), clock)
        suspend fun earn(target: PassTarget, event: String): RewardResult {
            assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(target, "session-$event"))
            return repo.recordEarnedReward(target, event, "session-$event")
        }
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        assertEquals(AcquisitionEligibility.ELIGIBLE, repo.status(lesson).eligibility)
        clock.value += 1000
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardResult.PROGRESS, earn(lesson, "lesson-1"))
        assertEquals(RewardResult.ACTIVATED, earn(lesson, "lesson-2"))
        val lessonExpiry = clock.value + 43_200_000L
        assertEquals(lessonExpiry, repo.progress(lesson).expiresAtMillis)
        clock.value = lessonExpiry
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
    }

    @Test fun confirmedLessonSwitchRejectsLateCallbacksAndReusedSessions(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        fun repo() = MonetizationRepository(content, storage, clock)
        val second = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "lesson-session"))
        assertEquals(PendingSelectionResult.IN_FLIGHT, repo().selectPendingTarget(second, mapOf("locked1" to 1)))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "lesson-event", "lesson-session"))
        val before = storage.value
        assertEquals(PendingSelectionResult.CONFLICT, repo().selectPendingTarget(second))
        assertEquals(before, storage.value)
        assertEquals(PendingSelectionResult.INVALID_TARGET, repo().selectPendingTarget(PassTarget(PassKind.LESSON, "missing"), mapOf("locked1" to 1)))
        assertEquals(before, storage.value)
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(second, mapOf("locked1" to 1), repo().previewPendingTarget(second).rewardEventCount))
        assertEquals(0, repo().progress(lesson).earned)
        assertEquals(2, repo().status(second).remainingOpportunities)
        assertEquals(RewardResult.DUPLICATE, repo().recordEarnedReward(lesson, "lesson-event", "lesson-session"))
        assertEquals(RewardResult.STALE_TARGET, repo().recordEarnedReward(lesson, "late", "lesson-session"))
        assertEquals(PendingSelectionResult.CONFLICT, repo().selectPendingTarget(lesson))
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson, mapOf("locked2" to 0), repo().previewPendingTarget(lesson).rewardEventCount))
        assertEquals(RewardResult.STALE_TARGET, repo().recordEarnedReward(lesson, "late-again", "lesson-session"))
        assertEquals(RewardSessionResult.REUSED_ID, repo().beginRewardSession(lesson, "lesson-session"))
    }

    @Test fun cancelledSessionAndFailedSwitchPreserveProgress(): Unit = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val second = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "one"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "reward", "one"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "two"))
        assertEquals(RewardSessionResult.CANCELLED, repo.cancelRewardSession(lesson, "two"))
        assertEquals(RewardResult.STALE_TARGET, repo.recordEarnedReward(lesson, "late", "two"))
        val before = storage.value
        storage.fail = true
        assertFailsWith<MonetizationStorageException> { repo.selectPendingTarget(second, mapOf("locked1" to 1), 1) }
        assertEquals(before, storage.value)
        assertEquals(1, repo.progress(lesson).earned)
        Unit
    }

    @Test fun invalidPendingAndSessionStateIsRejected(): Unit = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        storage.value = """{"version":3,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked2":1},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0,"pendingLesson":"locked1","pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        storage.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0,"lessonInFlight":"session"}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        Unit
    }

    @Test fun currentSchemaRejectsConflictingPassesAndPendingProgress(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        val repo = MonetizationRepository(content, storage, clock)
        storage.value = """{"version":3,"lessonPasses":{"locked1":2000000,"locked2":2000000},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":2,"topicActivations":0,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        storage.value = """{"version":3,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":1,"locked2":1},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        storage.value = """{"version":3,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":1},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        storage.value = """{"version":3,"lessonPasses":{"locked1":10,"locked2":20},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":1,"topicActivations":0,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        storage.value = """{"version":3,"lessonPasses":{},"topicPasses":{"arrays":10,"other":20},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":1,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        storage.value = """{"version":3,"lessonPasses":{"locked1":10},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":2,"topicActivations":0,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null,"usedSessionIds":[]}"""
        assertEquals(0, repo.status(lesson).remainingOpportunities)
        Unit
    }

    @Test fun unboundLegacyRewardCannotRestoreDiscardedProgress(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":1},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        repo.pendingProgress(PassKind.LESSON)
        val original = storage.value
        assertEquals(RewardResult.STALE_TARGET, repo.recordEarnedReward(lesson, "unbound", ""))
        assertEquals(original, storage.value)
        assertEquals(1, repo.progress(lesson).earned)
    }

    @Test fun staleSwitchConfirmationCannotDiscardNewlyEarnedReward(): Unit = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val other = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        val preview = repo.previewPendingTarget(other)
        assertEquals(mapOf("locked1" to 0), preview.conflictingProgress)
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "session"))
        assertEquals(PendingSelectionResult.IN_FLIGHT, repo.selectPendingTarget(other, preview.conflictingProgress, preview.rewardEventCount))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "earned", "session"))
        assertEquals(PendingSelectionResult.CONFLICT, repo.selectPendingTarget(other, preview.conflictingProgress, preview.rewardEventCount))
        assertEquals(1, repo.progress(lesson).earned)
    }

    @Test fun legacyEarnedProgressNeedsExplicitResolutionBeforeActivation(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":2,"locked2":1},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertEquals(RewardResult.DEFERRED, repo.activateEarned(lesson))
        assertEquals(2, repo.progress(lesson).earned)
        assertEquals(PendingSelectionResult.SELECTED, repo.resolveLegacyProgress(lesson, mapOf("locked2" to 1), repo.previewPendingTarget(lesson).rewardEventCount))
        assertEquals(RewardResult.ACTIVATED, repo.activateEarned(lesson))
        assertEquals(LessonAccess.LESSON_PASS, repo.access("locked1"))
    }

    @Test fun invalidAndFreeDestinationsPreservePendingReward(): Unit = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "reward", "session"))
        val before = storage.value
        assertEquals(PendingSelectionResult.INVALID_TARGET, repo.selectPendingTarget(PassTarget(PassKind.LESSON, "missing"), mapOf("locked1" to 1)))
        assertEquals(PendingSelectionResult.INELIGIBLE, repo.selectPendingTarget(PassTarget(PassKind.LESSON, "lesson_arrays_1"), mapOf("locked1" to 1)))
        assertEquals(before, storage.value)
        assertEquals(1, repo.progress(lesson).earned)
        assertEquals(2, repo.status(lesson).remainingOpportunities)
    }

    @Test fun inFlightSessionSurvivesRepositoryRecreation(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        fun repo() = MonetizationRepository(content, storage, clock)
        val other = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo().selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo().beginRewardSession(lesson, "session"))
        assertEquals(PendingSelectionResult.IN_FLIGHT, repo().selectPendingTarget(other, mapOf("locked1" to 0)))
        assertEquals(RewardResult.PROGRESS, repo().recordEarnedReward(lesson, "reward", "session"))
        assertEquals(1, repo().progress(lesson).earned)
        assertEquals(RewardResult.DUPLICATE, repo().recordEarnedReward(lesson, "reward", "session"))
        assertEquals(RewardSessionResult.REUSED_ID, repo().beginRewardSession(lesson, "session"))
    }

    @Test fun switchingLessonTargetKeepsRemainingOpportunities(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock()
        val repo = MonetizationRepository(content, storage, clock)
        val otherLesson = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "lesson-session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "lesson-event", "lesson-session"))
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(otherLesson, mapOf("locked1" to 1), repo.previewPendingTarget(otherLesson).rewardEventCount))
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        assertEquals(2, repo.status(otherLesson).remainingOpportunities)
    }

    @Test fun multipleFullyEarnedLegacyTargetsArePreservedAndPrioritized(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":2,"locked2":2},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0}"""
        val clock = FakeClock()
        val repo = MonetizationRepository(content, storage, clock)
        val other = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.PROTECTED, repo.resolveLegacyProgress(lesson, mapOf("locked2" to 2), 0))
        assertEquals(PendingSelectionResult.SELECTED, repo.prioritizeLegacyEarned(lesson))
        assertEquals(RewardResult.ACTIVATED, repo.activateEarned(lesson))
        assertEquals(2, repo.progress(other).earned)
        clock.value = repo.progress(lesson).expiresAtMillis!!
        assertEquals(PendingSelectionResult.CONFLICT, repo.prioritizeLegacyEarned(other))
        val before = storage.value
        assertEquals(PendingSelectionResult.CONFLICT, repo.prioritizeLegacyEarned(other, "locked1", -1))
        assertEquals(before, storage.value)
        assertEquals(2, repo.progress(other).earned)
        assertEquals(PendingSelectionResult.SELECTED, repo.prioritizeLegacyEarned(other, "locked1", repo.previewPendingTarget(other).rewardEventCount))
        assertEquals(RewardResult.ACTIVATED, repo.activateEarned(other))
        assertEquals(0, repo.status(other).remainingOpportunities)
    }

    @Test fun legacyLessonResolutionRestoresStrictValidationAfterTopicRemoval(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":2,"lessonPasses":{},"topicPasses":{},"lessonProgress":{"locked1":1},"topicProgress":{"arrays":1},"rewardEvents":[],"lessonActivations":0,"topicActivations":0,"pendingTopic":"other"}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertEquals(PendingSelectionResult.SELECTED, repo.resolveLegacyProgress(lesson, emptyMap(), 0))
        assertTrue(storage.value.orEmpty().contains("\"version\":5"))
        assertTrue(storage.value.orEmpty().contains("\"legacyConflicts\":false"))
        assertEquals(1, repo.progress(lesson).earned)
    }

    @Test fun oldConfirmationCannotDiscardReplacementRewardWithSameCount(): Unit = runBlocking {
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock())
        val other = PassTarget(PassKind.LESSON, "locked2")
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "first-session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "first-event", "first-session"))
        val old = repo.previewPendingTarget(other)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(other, old.conflictingProgress, old.rewardEventCount))
        val back = repo.previewPendingTarget(lesson)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson, back.conflictingProgress, back.rewardEventCount))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "second-session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "second-event", "second-session"))
        assertEquals(old.conflictingProgress, repo.previewPendingTarget(other).conflictingProgress)
        assertEquals(PendingSelectionResult.CONFLICT, repo.selectPendingTarget(other, old.conflictingProgress, old.rewardEventCount))
        assertEquals(1, repo.progress(lesson).earned)
    }

    @Test fun currentSchemaRejectsMissingSessionHistory(): Unit = runBlocking {
        val storage = MemoryStorage()
        storage.value = """{"version":3,"lessonPasses":{},"topicPasses":{},"lessonProgress":{},"topicProgress":{},"rewardEvents":[],"lessonActivations":0,"topicActivations":0,"pendingLesson":null,"pendingTopic":null,"lessonInFlight":null,"topicInFlight":null}"""
        val repo = MonetizationRepository(content, storage, FakeClock())
        assertFailsWith<MonetizationStorageException> { repo.status(lesson) }
        Unit
    }

    @Test fun invalidTimeAndOverflowDoNotGrant(): Unit = runBlocking {
        val storage = MemoryStorage()
        val clock = FakeClock(-1)
        val repo = MonetizationRepository(content, storage, clock)
        assertFailsWith<IllegalArgumentException> { repo.selectPendingTarget(lesson) }
        clock.value = Long.MAX_VALUE - PassKind.LESSON.durationMillis + 1
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "a-session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "a", "a-session"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "b-session"))
        assertFailsWith<IllegalArgumentException> { repo.recordEarnedReward(lesson, "b", "b-session") }
        assertEquals(1, repo.progress(lesson).earned)
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
    }

    @Test fun learningResetPreservesMonetizationAndPreferences(): Unit = runBlocking {
        val settings = MapSettings()
        val progress = SettingsProgressRepository(settings)
        val playback = PlaybackPreferencesRepository(settings)
        val repo = MonetizationRepository(content, MapStorage(settings), FakeClock())
        progress.markLessonCompleted("locked1", 50)
        progress.saveQuestionAnswer("locked1", "q", 2)
        playback.setDefaultSpeed(1.5f)
        settings.putString("unrelated", "keep")
        assertEquals(LessonAccess.LOCKED, repo.access("locked1"))
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "session-one"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "one", "session-one"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "session-two"))
        assertEquals(RewardResult.ACTIVATED, repo.recordEarnedReward(lesson, "two", "session-two"))
        assertEquals(50, progress.getTotalXp())
        assertEquals(setOf("locked1"), progress.getCompletedLessonIds())
        assertEquals(mapOf("q" to 2), progress.getQuestionAnswers("locked1"))
        assertEquals(LessonAccess.LESSON_PASS, repo.access("locked1"))
        progress.resetProgress()
        assertEquals(0, progress.getTotalXp())
        assertTrue(progress.getCompletedLessonIds().isEmpty())
        assertTrue(progress.getQuestionAnswers("locked1").isEmpty())
        assertEquals(1.5f, playback.getDefaultSpeed())
        assertEquals("keep", settings.getString("unrelated", ""))
        assertEquals(LessonAccess.LESSON_PASS, repo.access("locked1"))
        assertEquals(RewardResult.DUPLICATE, repo.recordEarnedReward(lesson, "two", "session-two"))
    }
    @Test fun presentationSelectionLeaseClearsOnlyItsUnchangedNewSelection() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        assertFalse(repo.clearPresentationSelection(RewardedSelectionLease()))
        assertTrue(repo.previewPendingTarget(lesson).matchesPendingTarget)
        assertTrue(repo.clearPresentationSelection(lease))
        assertFalse(repo.previewPendingTarget(lesson).matchesPendingTarget)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(PassTarget(PassKind.LESSON, "locked2")))
    }

    @Test fun presentationSelectionLeasePreservesPreexistingOrSupersededSelectionsAndReservations() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val original = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, original))
        // A second request selecting the same target transfers intent even if JSON is unchanged.
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertFalse(repo.clearPresentationSelection(original))
        val later = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, later))
        assertFalse(repo.clearPresentationSelection(later))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "protected-session"))
        assertFalse(repo.clearPresentationSelection(original))
        assertEquals("protected-session", repo.rewardRecoverySnapshot().sessionId)
    }

    @Test fun ownedNeverInvokedReservationCanReleaseOnlyItsNewSelection() = runBlocking {
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSessionForPresentation(lesson, "owned-session", lease))
        assertEquals(RewardBindingResult.BOUND, repo.bindRewardPresentation(lesson, "owned-session", "owned-presentation", "owned-event"))
        assertFalse(repo.clearPresentationSelection(lease))
        assertEquals(RewardSessionResult.CANCELLED, repo.cancelRewardSession(lesson, "owned-session"))
        assertTrue(repo.clearPresentationSelection(lease))
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.REUSED_ID, repo.beginRewardSession(lesson, "owned-session"))
    }

    @Test fun unownedReservationCannotRebaseAnotherRequestsSelectionLease() = runBlocking {
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "other-session"))
        assertEquals(RewardSessionResult.CANCELLED, repo.cancelRewardSession(lesson, "other-session"))
        assertFalse(repo.clearPresentationSelection(lease))
        assertTrue(repo.previewPendingTarget(lesson).matchesPendingTarget)
    }

    @Test fun ambiguousReservationWriteNeverClearsPendingOrUnresolvedSession() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        storage.failAfterWrite = true
        assertFailsWith<MonetizationStorageException> {
            repo.beginRewardSessionForPresentation(lesson, "ambiguous-lease-session", lease)
        }
        assertFalse(repo.clearPresentationSelection(lease))
        val snapshot = repo.rewardRecoverySnapshot()
        assertEquals(lesson.id, snapshot.lessonId)
        assertEquals("ambiguous-lease-session", snapshot.sessionId)
        assertEquals(RewardSessionResult.CANCELLED, repo.cancelRewardSession(lesson, "ambiguous-lease-session"))
        assertTrue(repo.clearPresentationSelection(lease))
        assertNull(repo.rewardRecoverySnapshot().lessonId)
    }

    @Test fun exactLeaseSurvivesAmbiguousBindingAndCancellationWrites() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSessionForPresentation(lesson, "lease-s", lease))
        storage.failAfterWrite = true
        assertFailsWith<MonetizationStorageException> { repo.bindRewardPresentation(lesson, "lease-s", "lease-p", "lease-e") }
        assertFalse(repo.clearPresentationSelection(lease))
        storage.failAfterWrite = true
        assertFailsWith<MonetizationStorageException> { repo.cancelRewardSession(lesson, "lease-s") }
        assertNull(repo.rewardRecoverySnapshot().sessionId)
        assertTrue(repo.clearPresentationSelection(lease))
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.REUSED_ID, repo.beginRewardSession(lesson, "lease-s"))
    }

    @Test fun exactLeaseCanRecoverSelectionWriteReportedAsFailed() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val lease = RewardedSelectionLease()
        storage.failAfterWrite = true
        assertFailsWith<MonetizationStorageException> { repo.selectPendingTargetForPresentation(lesson, lease) }
        assertTrue(repo.clearPresentationSelection(lease))
        assertNull(repo.rewardRecoverySnapshot().lessonId)
    }

    @Test fun ambiguousSelectionCleanupCanRetryWithoutChangingOtherState() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        storage.failAfterWrite = true
        assertFailsWith<MonetizationStorageException> { repo.clearPresentationSelection(lease) }
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertTrue(repo.clearPresentationSelection(lease))
        assertFalse(repo.clearPresentationSelection(lease))
    }

    @Test fun dismissedModalClearsOnlyItsRealNewSelectionBeforeHandoff() = runBlocking {
        val clock = FakeClock()
        val repo = MonetizationRepository(content, MemoryStorage(), clock)
        val access = LessonAccessService(content, repo, true)
        val selected = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var requests = 0
        val modal = UnlockModalState(this, load = { loadUnlockData(lesson.id, content, repo, access) },
            resolveTitles = { emptyMap() }, now = { clock.value }, onPremium = {},
            rewardAvailable = { true },
            selectOwnedTarget = { target, lease ->
                val result = repo.selectPendingTargetForPresentation(target, lease)
                selected.complete(Unit)
                withContext(NonCancellable) { release.await() }
                result
            },
            clearOwnedTarget = { lease -> repo.clearPresentationSelection(lease); Unit },
            requestReward = { requests++; true })
        modal.refresh()!!.join()
        val job = requireNotNull(modal.continueChoice(UnlockChoice.LESSON))
        selected.await()
        assertTrue(repo.previewPendingTarget(lesson).matchesPendingTarget)
        modal.close()
        release.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(0, requests)
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(PassTarget(PassKind.LESSON, "locked2")))
        access.close()
    }

    @Test fun ownedSelectionWithUnresolvedSessionRequiresCleanupRetry() = runBlocking {
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSessionForPresentation(lesson, "retry-session", lease))
        assertFailsWith<IllegalStateException> { repo.resolvePresentationSelection(lease) }
        assertEquals("retry-session", repo.rewardRecoverySnapshot().sessionId)
        assertEquals(RewardSessionResult.CANCELLED, repo.cancelRewardSession(lesson, "retry-session"))
        repo.resolvePresentationSelection(lease)
        assertNull(repo.rewardRecoverySnapshot().lessonId)
    }

    @Test fun abandonedPreHandoffSelectionCanRecoverAfterModalIsGone() = runBlocking {
        val storage = MemoryStorage()
        val repo = MonetizationRepository(content, storage, FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        storage.fail = true
        assertFailsWith<MonetizationStorageException> { repo.abandonPresentationSelection(lease) }
        assertTrue(repo.previewPendingTarget(lesson).matchesPendingTarget)
        storage.fail = false
        val reopened = MonetizationRepository(content, storage, FakeClock())
        reopened.recoverAbandonedPresentationSelection()
        assertNull(reopened.rewardRecoverySnapshot().lessonId)
        assertEquals(PendingSelectionResult.SELECTED,
            reopened.selectPendingTarget(PassTarget(PassKind.LESSON, "locked2")))
    }

    @Test fun recoveryDoesNotClearAnActiveUnabandonedPresentationSelection() = runBlocking {
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock())
        val lease = RewardedSelectionLease()
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTargetForPresentation(lesson, lease))
        repo.recoverAbandonedPresentationSelection()
        assertTrue(repo.previewPendingTarget(lesson).matchesPendingTarget)
    }

    @Test fun automaticPassActivationConsumesPendingTargetAndExpiryDoesNotRestoreIt() = runBlocking {
        val clock = FakeClock()
        val repo = MonetizationRepository(content, MemoryStorage(), clock)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "first-session"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "first-event", "first-session"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "second-session"))
        assertEquals(RewardResult.ACTIVATED, repo.recordEarnedReward(lesson, "second-event", "second-session"))
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertTrue(repo.myPassesSnapshot().stored!!.lessonPending.isEmpty())
        clock.value += PassKind.LESSON.durationMillis
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertTrue(repo.myPassesSnapshot().stored!!.lessonPending.isEmpty())
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(PassTarget(PassKind.LESSON, "locked2")))
        assertEquals(RewardResult.DUPLICATE, repo.recordEarnedReward(lesson, "second-event", "second-session"))
    }

    @Test fun explicitlyActivatedEarnedPassConsumesPendingTarget() = runBlocking {
        var premium = false
        val repo = MonetizationRepository(content, MemoryStorage(), FakeClock(), PremiumEntitlementProvider { premium })
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "explicit-1"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "explicit-event-1", "explicit-1"))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "explicit-2"))
        premium = true
        assertEquals(RewardResult.DEFERRED, repo.recordEarnedReward(lesson, "explicit-event-2", "explicit-2"))
        premium = false
        assertEquals(RewardResult.ACTIVATED, repo.activateEarned(lesson))
        assertNull(repo.rewardRecoverySnapshot().lessonId)
        assertTrue(repo.myPassesSnapshot().stored!!.lessonPending.isEmpty())
        assertEquals(1, repo.status(lesson).remainingOpportunities)
    }

    @Test fun expiredLessonCanBeSelectedAndEarnedAgain() = runBlocking {
        val clock = FakeClock()
        val repo = MonetizationRepository(content, MemoryStorage(), clock)
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        for (n in 1..2) {
            assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "original-$n"))
            repo.recordEarnedReward(lesson, "original-event-$n", "original-$n")
        }
        clock.value += PassKind.LESSON.durationMillis
        assertEquals(PendingSelectionResult.SELECTED, repo.selectPendingTarget(lesson))
        assertEquals(RewardSessionResult.STARTED, repo.beginRewardSession(lesson, "renewal-1"))
        assertEquals(RewardResult.PROGRESS, repo.recordEarnedReward(lesson, "renewal-event-1", "renewal-1"))
        assertEquals(1, repo.progress(lesson).earned)
        assertEquals(lesson.id, repo.rewardRecoverySnapshot().lessonId)
        assertEquals(1, repo.status(lesson).remainingOpportunities)
    }

}
