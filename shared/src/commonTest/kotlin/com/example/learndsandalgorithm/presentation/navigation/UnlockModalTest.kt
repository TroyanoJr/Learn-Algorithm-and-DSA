package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.data.repository.LessonAccessPresentation
import com.example.learndsandalgorithm.data.repository.AccessPassInfo
import com.example.learndsandalgorithm.domain.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.*

class UnlockModalTest {
    private val lesson = Lesson("locked", "topic", "Lesson", 1, 0, "")
    private val topic = Topic("topic", "Topic", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 0)
    private fun data(lessonEligibility: AcquisitionEligibility = AcquisitionEligibility.ELIGIBLE,
        lessonPending: Boolean = false,
        lessonEarned: Int = 0, premium: Boolean = false): UnlockData {
        fun option(kind: PassKind, eligibility: AcquisitionEligibility, pending: Boolean, earned: Int): UnlockOption {
            val target = PassTarget(kind, if (kind == PassKind.LESSON) lesson.id else topic.id)
            return UnlockOption(target, PendingTargetPreview(PassStatus(PassLifecycle.NOT_STARTED,
                eligibility, earned, 1, null), emptyMap(), emptySet(), 0, pending))
        }
        val view = LessonAccessPresentation(premium, true, false, 1_000L, emptyMap(), emptyList(), emptyList())
        return UnlockData(lesson, topic, premium, mapOf(
            PassKind.LESSON to option(PassKind.LESSON, lessonEligibility, lessonPending, lessonEarned)),
            emptyList(), 1_000L, view)
    }

    @Test fun selectionPriorityAndExplicitIntent() {
        val exhausted = AcquisitionEligibility.EXHAUSTED
        assertEquals(UnlockChoice.LESSON, chooseUnlock(data(), null))
        assertEquals(UnlockChoice.PREMIUM, chooseUnlock(data(lessonEligibility = exhausted), null))
        assertNull(chooseUnlock(data(premium = true), null))
        assertEquals(UnlockChoice.LESSON, chooseUnlock(data(lessonPending = true), null))
        assertEquals(UnlockChoice.PREMIUM, chooseUnlock(data(lessonPending = true), UnlockChoice.PREMIUM))
        assertEquals("Resume unlock", unlockAction(data(lessonPending = true).options.getValue(PassKind.LESSON)))
    }

    @Test fun continuationRequiresFreshPremiumAndExactOverlap() {
        val free = data()
        assertEquals(ContinuationOutcome.PREMIUM, continuationOutcome(free, UnlockChoice.PREMIUM))
        assertEquals(ContinuationOutcome.UNAVAILABLE, continuationOutcome(data(premium = true), UnlockChoice.PREMIUM))
        assertEquals(ContinuationOutcome.DEFERRED, continuationOutcome(free, UnlockChoice.LESSON))
        val option = free.options.getValue(PassKind.LESSON)
        val protected = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 2),
            protectedTargets = setOf("other")))
        val conflict = free.copy(options = free.options + (PassKind.LESSON to protected))
        assertEquals(ContinuationOutcome.CONFLICT, continuationOutcome(conflict, UnlockChoice.LESSON))
    }

    @Test fun confirmedSwitchRequiresSeparateRewardActionAndChecksExactSnapshot() = runBlocking {
        var current = data()
        val option = current.options.getValue(PassKind.LESSON)
        val conflicting = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 0), rewardEventCount = 7))
        current = current.copy(options = current.options + (PassKind.LESSON to conflicting))
        var requests = 0
        val owner = UnlockModalState(this, load = { current }, resolveTitles = { mapOf("other" to "Other lesson") },
            now = { 1_000L }, onPremium = {}, confirmTarget = { target, discard, events ->
                assertEquals(option.target, target); assertEquals(mapOf("other" to 0), discard); assertEquals(7, events)
                current = data(lessonPending = true)
                PendingSelectionResult.SELECTED
            }, requestReward = { requests++; true })
        owner.refresh()!!.join()
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertEquals("Other lesson", owner.conflictTitles["other"])
        owner.confirmConflict()!!.join()
        assertEquals(0, requests)
        assertTrue(owner.data!!.options.getValue(PassKind.LESSON).preview.matchesPendingTarget)
        owner.close()
    }

    @Test fun firstSwitchConfirmationSurvivesRefreshWithoutAdReadiness(): Unit = runBlocking {
        val base = data()
        val option = base.options.getValue(PassKind.LESSON)
        val conflicting = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 1), rewardEventCount = 7))
        var current = base.copy(options = base.options + (PassKind.LESSON to conflicting))
        var availabilityChecks = 0
        var confirmations = 0
        val owner = UnlockModalState(this, load = { current }, resolveTitles = { mapOf("other" to "Other lesson") },
            now = { 1_000L }, onPremium = {}, rewardAvailable = { availabilityChecks++; false },
            confirmTarget = { _, discard, events ->
                assertEquals(mapOf("other" to 1), discard)
                assertEquals(7, events)
                confirmations++
                current = data(lessonPending = true)
                PendingSelectionResult.SELECTED
            })
        owner.refresh()!!.join()
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertNotNull(owner.conflict)
        owner.refresh()!!.join()
        assertNotNull(owner.conflict)
        assertEquals(0, availabilityChecks)
        owner.clearConflict()
        assertEquals(mapOf("other" to 1), current.options.getValue(PassKind.LESSON).preview.conflictingProgress)
        assertEquals(0, confirmations)
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        owner.confirmConflict()!!.join()
        assertEquals(1, confirmations)
        assertTrue(current.options.getValue(PassKind.LESSON).preview.matchesPendingTarget)
        assertEquals(0, availabilityChecks)
        owner.close()
    }

    @Test fun staleSwitchConfirmationRefreshesWithoutRequestingReward() = runBlocking {
        val base = data(); val option = base.options.getValue(PassKind.LESSON)
        val conflict = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 1)))
        var reads = 0; var requests = 0
        val owner = UnlockModalState(this, load = { reads++; base.copy(options = base.options + (PassKind.LESSON to conflict)) },
            resolveTitles = { mapOf("other" to "Other lesson") }, now = { 1_000L }, onPremium = {},
            confirmTarget = { _, _, _ -> PendingSelectionResult.CONFLICT }, requestReward = { requests++; true })
        owner.refresh()!!.join(); owner.continueChoice(UnlockChoice.LESSON)!!.join()
        val priorReads = reads
        owner.confirmConflict()!!.join()
        assertTrue(reads > priorReads); assertNotNull(owner.notice); assertEquals(0, requests); assertNull(owner.conflict)
        owner.close()
    }

    @Test fun refreshedConflictStillConfirmsOriginalSnapshot(): Unit = runBlocking {
        val base = data()
        val option = base.options.getValue(PassKind.LESSON)
        fun withConflict(count: Int, events: Int): UnlockData {
            val updated = option.copy(preview = option.preview.copy(
                conflictingProgress = mapOf("other" to count), rewardEventCount = events))
            return base.copy(options = base.options + (PassKind.LESSON to updated))
        }
        var current = withConflict(1, 7)
        var requested = 0
        val owner = UnlockModalState(this, load = { current }, resolveTitles = { emptyMap() },
            now = { 1_000L }, onPremium = {}, confirmTarget = { _, discard, events ->
                assertEquals(mapOf("other" to 1), discard)
                assertEquals(7, events)
                PendingSelectionResult.CONFLICT
            }, requestReward = { requested++; true })
        owner.refresh()!!.join()
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        current = withConflict(2, 8)
        owner.refresh()!!.join()
        owner.confirmConflict()!!.join()
        assertNotNull(owner.notice)
        assertEquals(mapOf("other" to 2), owner.data!!.options.getValue(PassKind.LESSON).preview.conflictingProgress)
        assertEquals(0, requested)
        owner.close()
    }

    @Test fun protectedConflictCannotBeConfirmed() = runBlocking {
        val base = data(); val option = base.options.getValue(PassKind.LESSON)
        val protected = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 2), protectedTargets = setOf("other")))
        val owner = UnlockModalState(this, load = { base.copy(options = base.options + (PassKind.LESSON to protected)) },
            resolveTitles = { mapOf("other" to "Other lesson") }, now = { 1_000L }, onPremium = {})
        owner.refresh()!!.join(); owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertNull(owner.confirmConflict())
        owner.close()
    }

    @Test fun explicitRewardRequestUsesExactTargetAndRejectsConcurrentClicks() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val requested = mutableListOf<String>()
        val owner = UnlockModalState(this, load = { data() }, resolveTitles = { emptyMap() }, now = { 1_000L },
            onPremium = {}, rewardAvailable = { true }, selectTarget = { target ->
                assertEquals(PassTarget(PassKind.LESSON, "locked"), target)
                entered.complete(Unit); release.await(); PendingSelectionResult.SELECTED
            }, requestReward = { id -> requested += id; true })
        owner.refresh()!!.join()
        val first = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        entered.await()
        assertNull(owner.continueChoice(UnlockChoice.LESSON))
        assertTrue(requested.isEmpty())
        release.complete(Unit); first.join()
        assertEquals(listOf("locked"), requested)
        owner.close()
    }

    @Test fun readyEarnedPassActivatesWithoutRequestingAnotherAd() = runBlocking {
        var requested = 0
        var activated = 0
        val owner = UnlockModalState(this, load = { data(lessonEligibility = AcquisitionEligibility.READY_TO_ACTIVATE, lessonEarned = 2) },
            resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {}, rewardAvailable = { true },
            requestReward = { requested++; true }, activateEarned = { target ->
                assertEquals(PassTarget(PassKind.LESSON, "locked"), target)
                activated++; RewardResult.ACTIVATED
            })
        owner.refresh()!!.join()
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertEquals(1, activated)
        assertEquals(0, requested)
        owner.close()
    }

    @Test fun refreshDelayTracksExpirationAndFailureRecovery() {
        val base = data()
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, lesson.title, 11_000L)
        val withPass = base.copy(passes = listOf(pass), presentation = base.presentation.copy(passes = listOf(pass)))
        assertEquals(10_000L, unlockRefreshDelay(withPass, false, 1_000L))
        assertEquals(1L, unlockRefreshDelay(withPass, false, 11_000L))
        assertEquals(60_000L, unlockRefreshDelay(withPass, true, 11_000L))
        assertEquals(60_000L, unlockRefreshDelay(base, false, 1_000L))
        assertEquals(60_000L, unlockRefreshDelay(null, true, 1_000L))
    }

    @Test fun modalOwnerRefreshesOnForegroundExpiryAndPolicyAndRecovers(): Unit = runBlocking {
        var clock = 1_000L
        var reads = 0
        var fail = false
        var current = data()
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, lesson.title, 11_000L)
        current = current.copy(passes = listOf(pass), presentation = current.presentation.copy(passes = listOf(pass)))
        val owner = UnlockModalState(this, load = {
            reads++
            if (fail) error("verification unavailable")
            current
        }, resolveTitles = { emptyMap() }, now = { clock }, onPremium = {})
        owner.onForeground()!!.join()
        assertEquals(1, reads)
        assertEquals(UnlockChoice.LESSON, owner.selection)
        owner.select(UnlockChoice.PREMIUM)
        fail = true
        owner.onForeground()!!.join()
        assertNotNull(owner.error)
        assertEquals(UnlockChoice.PREMIUM, owner.selection)
        assertNull(owner.continueChoice(UnlockChoice.PREMIUM))
        assertEquals(60_000L, owner.nextRefreshDelay())
        fail = false
        var scheduled = 0L
        scheduleUnlockRefresh(owner) { scheduled = it }!!.join()
        assertEquals(60_000L, scheduled)
        assertNull(owner.error)
        assertEquals(UnlockChoice.PREMIUM, owner.selection)
        fail = true
        owner.refresh()!!.join()
        assertNotNull(owner.error)
        fail = false
        owner.refresh()!!.join()
        assertNull(owner.error)
        clock = 1_000L
        scheduleUnlockRefresh(owner) {
            scheduled = it
            clock += it
            current = data(lessonEligibility = AcquisitionEligibility.EXHAUSTED)
        }!!.join()
        assertEquals(10_000L, scheduled)
        assertEquals(11_000L, clock)
        assertEquals(UnlockChoice.PREMIUM, owner.selection)
        assertEquals(60_000L, owner.nextRefreshDelay())
        scheduleUnlockRefresh(owner) { scheduled = it }!!.join()
        assertEquals(60_000L, scheduled)
        assertEquals(7, reads)
        owner.close()
    }

    @Test fun staleExpiredSnapshotRetriesOnceThenUsesPolicyDelay(): Unit = runBlocking {
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, lesson.title, 1_000L)
        val base = data()
        val stale = base.copy(passes = listOf(pass), presentation = base.presentation.copy(passes = listOf(pass)))
        val owner = UnlockModalState(this, load = { stale },
            resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.refresh()!!.join()
        assertEquals(1L, owner.nextRefreshDelay())
        owner.onTimer()!!.join()
        assertEquals(60_000L, owner.nextRefreshDelay())
        owner.close()
    }

    @Test fun modalOwnerReevaluatesAutomaticAndUnavailableSelections(): Unit = runBlocking {
        var current = data()
        val owner = UnlockModalState(this, load = { current },
            resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        current = data(lessonPending = true)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        owner.select(UnlockChoice.LESSON)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        current = data(lessonEligibility = AcquisitionEligibility.EXHAUSTED)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.PREMIUM, owner.selection)
        current = data(lessonPending = true)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        owner.close()
    }

    @Test fun cancellationPropagatesWithoutBecomingVerificationFailure(): Unit = runBlocking {
        var cancel = false
        val owner = UnlockModalState(this, load = {
            if (cancel) throw CancellationException("cancelled")
            data()
        }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.refresh()!!.join()
        val saved = owner.data
        cancel = true
        val cancelled = owner.refresh()!!
        cancelled.join()
        assertTrue(cancelled.isCancelled)
        assertEquals(saved, owner.data)
        assertNull(owner.error)
        owner.close()
    }

    @Test fun modalOwnerSupersedesRefreshAndCapturesContinuation(): Unit = runBlocking {
        var calls = 0
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val slowData = data(lessonPending = true)
        val owner = UnlockModalState(this, load = {
            calls++
            when (calls) {
                1 -> data()
                2 -> { entered.complete(Unit); withContext(NonCancellable) { release.await() }; slowData }
                else -> data()
            }
        }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.onForeground()!!.join()
        val obsolete = owner.refresh()!!
        entered.await()
        val continuation = owner.continueChoice(UnlockChoice.LESSON)!!
        assertNull(owner.continueChoice(UnlockChoice.PREMIUM))
        owner.select(UnlockChoice.PREMIUM)
        assertEquals(UnlockChoice.LESSON, owner.selection)
        assertNull(owner.onTimer())
        continuation.join()
        release.complete(Unit)
        obsolete.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        assertNull(owner.error)
        assertNotNull(owner.notice)
        assertFalse(owner.busy)
        owner.close()
    }

    @Test fun modalOwnerIgnoresObsoleteFailureAndDismissedPremium(): Unit = runBlocking {
        var calls = 0
        var navigations = 0
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val owner = UnlockModalState(this, load = {
            calls++
            if (calls == 2) {
                entered.complete(Unit)
                withContext(NonCancellable) { release.await() }
                error("obsolete failure")
            }
            data()
        }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = { navigations++ })
        owner.refresh()!!.join()
        val old = owner.refresh()!!
        entered.await()
        owner.refresh()!!.join()
        release.complete(Unit)
        old.join()
        assertNull(owner.error)
        val ready = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var dismissedLoads = 0
        val dismissed = UnlockModalState(this, load = {
            dismissedLoads++
            if (dismissedLoads > 1) {
                ready.complete(Unit)
                withContext(NonCancellable) { finish.await() }
            }
            data()
        }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = { navigations++ })
        dismissed.onForeground()!!.join()
        val pending = dismissed.continueChoice(UnlockChoice.PREMIUM)!!
        ready.await()
        dismissed.close()
        val newContext = UnlockModalState(this, load = { data(lessonPending = true) },
            resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = { navigations++ })
        newContext.onForeground()!!.join()
        finish.complete(Unit)
        pending.join()
        assertEquals(UnlockChoice.LESSON, newContext.selection)
        assertNull(dismissed.continueChoice(UnlockChoice.PREMIUM))
        assertEquals(0, navigations)
        newContext.close()
        owner.close()
    }

    @Test fun modalOwnerRevalidatesPremiumAndOverlapAndProtectsConflict(): Unit = runBlocking {
        var current = data()
        var navigations = 0
        val owner = UnlockModalState(this, load = { current },
            resolveTitles = { option -> option.preview.conflictingProgress.keys.associateWith { it } },
            now = { 1_000L }, onPremium = { navigations++ })
        owner.refresh()!!.join()
        owner.select(UnlockChoice.PREMIUM)
        current = data(premium = true)
        owner.continueChoice(UnlockChoice.PREMIUM)!!.join()
        assertEquals(0, navigations)
        assertNotNull(owner.notice)
        owner.clearNotice()
        current = data()
        owner.refresh()!!.join()
        owner.select(UnlockChoice.PREMIUM)
        owner.continueChoice(UnlockChoice.PREMIUM)!!.join()
        assertEquals(1, navigations)
        val option = current.options.getValue(PassKind.LESSON)
        val protected = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 2),
            protectedTargets = setOf("other")))
        current = current.copy(options = current.options + (PassKind.LESSON to protected))
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertEquals(setOf("other"), owner.conflict?.preview?.protectedTargets)
        owner.clearConflict()
        assertNull(owner.conflict)
        assertEquals(1, navigations)
        owner.close()
    }

    @Test fun obsoleteFailureCannotReplaceContinuationOrNewContext(): Unit = runBlocking {
        val owner = UnlockRequests(this)
        val ready = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var visible = "initial"
        val old = owner.start {
            ready.complete(Unit)
            withContext(NonCancellable) { release.await() }
            if (owner.isCurrent(this)) visible = "failure"
        }!!
        ready.await()
        val continuation = owner.start { if (owner.isCurrent(this)) visible = "continuation" }!!
        continuation.join()
        release.complete(Unit)
        old.join()
        assertEquals("continuation", visible)
        owner.close()
        val newContext = UnlockRequests(this)
        newContext.start { if (newContext.isCurrent(this)) visible = "new lesson" }!!.join()
        assertEquals("new lesson", visible)
        newContext.close()
    }

    @Test fun obsoleteAndDismissedRequestsCannotPublish(): Unit = runBlocking {
        val requests = UnlockRequests(this)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val published = mutableListOf<String>()
        requests.start {
            entered.complete(Unit)
            withContext(NonCancellable) { release.await() }
            if (requests.isCurrent(this)) published += "obsolete"
        }
        entered.await()
        requests.start { if (requests.isCurrent(this)) published += "new" }
        yield()
        release.complete(Unit)
        yield()
        assertEquals(listOf("new"), published)
        val tokenReady = CompletableDeferred<Long>()
        val wait = CompletableDeferred<Unit>()
        requests.start { tokenReady.complete(this); withContext(NonCancellable) { wait.await() } }
        val token = tokenReady.await()
        requests.close()
        assertFalse(requests.isCurrent(token))
        wait.complete(Unit)
        assertNull(requests.start { published += "closed" })
    }
    @Test fun cancellingAvailabilityCheckDoesNotSelectOrRequestAndAllowsRetry() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var checks = 0
        var selections = 0
        var presentations = 0
        val owner = UnlockModalState(this, load = { data() }, resolveTitles = { emptyMap() },
            now = { 1_000L }, onPremium = {}, rewardAvailable = {
                checks++
                if (checks == 1) {
                    entered.complete(Unit)
                    withContext(NonCancellable) { release.await() }
                }
                true
            }, selectTarget = { selections++; PendingSelectionResult.SELECTED },
            requestReward = { presentations++; true })
        owner.refresh()!!.join()
        val original = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        entered.await()
        assertTrue(owner.checkingRewardAvailability)
        owner.cancelRewardAvailabilityCheck()
        assertFalse(owner.busy)
        assertFalse(owner.checkingRewardAvailability)
        val retry = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        retry.join()
        release.complete(Unit)
        original.join()
        assertTrue(original.isCancelled)
        assertEquals(2, checks)
        assertEquals(1, selections)
        assertEquals(1, presentations)
        owner.close()
    }

    @Test fun dismissDuringAvailabilityCheckCannotSelectOrPresent() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var selections = 0
        var presentations = 0
        val owner = UnlockModalState(this, load = { data() }, resolveTitles = { emptyMap() },
            now = { 1_000L }, onPremium = {}, rewardAvailable = {
                entered.complete(Unit)
                withContext(NonCancellable) { release.await() }
                true
            }, selectTarget = { selections++; PendingSelectionResult.SELECTED },
            requestReward = { presentations++; true })
        owner.refresh()!!.join()
        val request = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        entered.await()
        owner.close()
        release.complete(Unit)
        request.join()
        assertTrue(request.isCancelled)
        assertEquals(0, selections)
        assertEquals(0, presentations)
        assertNull(owner.continueChoice(UnlockChoice.LESSON))
    }

    @Test fun refusedRewardRequestCleansOnlyItsOwnSelectionLease() = runBlocking {
        var selectedLease: Any? = null
        var clearedLease: Any? = null
        val owner = UnlockModalState(this, load = { data() }, resolveTitles = { emptyMap() },
            now = { 1_000L }, onPremium = {}, rewardAvailable = { true },
            selectOwnedTarget = { _, lease -> selectedLease = lease; PendingSelectionResult.SELECTED },
            clearOwnedTarget = { lease -> clearedLease = lease }, requestReward = { false })
        owner.refresh()!!.join()
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertNotNull(selectedLease)
        assertSame(selectedLease, clearedLease)
        assertNotNull(owner.notice)
        owner.close()
    }

    @Test fun dismissalDuringSelectionCleansOriginalLeaseEvenWhenSelectionReturnsLate() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var selectedLease: Any? = null
        var clearedLease: Any? = null
        var presentations = 0
        val owner = UnlockModalState(this, load = { data() }, resolveTitles = { emptyMap() },
            now = { 1_000L }, onPremium = {}, rewardAvailable = { true },
            selectOwnedTarget = { _, lease ->
                selectedLease = lease
                entered.complete(Unit)
                withContext(NonCancellable) { release.await() }
                PendingSelectionResult.SELECTED
            }, clearOwnedTarget = { lease -> clearedLease = lease },
            requestReward = { presentations++; true })
        owner.refresh()!!.join()
        val job = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        entered.await()
        owner.close()
        release.complete(Unit)
        job.join()
        assertTrue(job.isCancelled)
        assertNotNull(selectedLease)
        assertSame(selectedLease, clearedLease)
        assertEquals(0, presentations)
    }

    @Test fun cancellationDuringInitialFreshReadPreventsSelectionAndAllowsRetry() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        var reads = 0
        var selections = 0
        var requests = 0
        val owner = UnlockModalState(this, load = {
            reads++
            if (reads == 2) {
                entered.complete(Unit)
                withContext(NonCancellable) { release.await() }
            }
            data()
        }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {},
            rewardAvailable = { true }, selectTarget = { selections++; PendingSelectionResult.SELECTED },
            requestReward = { requests++; true })
        owner.refresh()!!.join()
        val first = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        entered.await()
        assertTrue(owner.checkingRewardAvailability)
        owner.cancelRewardAvailabilityCheck()
        val retry = requireNotNull(owner.continueChoice(UnlockChoice.LESSON))
        retry.join()
        release.complete(Unit)
        first.join()
        assertTrue(first.isCancelled)
        assertEquals(1, selections)
        assertEquals(1, requests)
        owner.close()
    }

}
