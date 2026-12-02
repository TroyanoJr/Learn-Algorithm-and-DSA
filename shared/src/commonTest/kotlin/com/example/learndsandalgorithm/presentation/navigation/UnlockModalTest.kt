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
        topicEligibility: AcquisitionEligibility = AcquisitionEligibility.ELIGIBLE,
        lessonPending: Boolean = false, topicPending: Boolean = false,
        lessonEarned: Int = 0, topicEarned: Int = 0, premium: Boolean = false): UnlockData {
        fun option(kind: PassKind, eligibility: AcquisitionEligibility, pending: Boolean, earned: Int): UnlockOption {
            val target = PassTarget(kind, if (kind == PassKind.LESSON) lesson.id else topic.id)
            return UnlockOption(target, PendingTargetPreview(PassStatus(PassLifecycle.NOT_STARTED,
                eligibility, earned, 1, null), emptyMap(), emptySet(), 0, pending))
        }
        val view = LessonAccessPresentation(premium, true, false, 1_000L, emptyMap(), emptyList(), emptyList())
        return UnlockData(lesson, topic, premium, mapOf(
            PassKind.LESSON to option(PassKind.LESSON, lessonEligibility, lessonPending, lessonEarned),
            PassKind.TOPIC to option(PassKind.TOPIC, topicEligibility, topicPending, topicEarned)),
            emptyList(), 1_000L, view)
    }

    @Test fun selectionPriorityAndExplicitIntent() {
        val exhausted = AcquisitionEligibility.EXHAUSTED
        assertEquals(UnlockChoice.LESSON, chooseUnlock(data(), null))
        assertEquals(UnlockChoice.TOPIC, chooseUnlock(data(lessonEligibility = exhausted), null))
        assertEquals(UnlockChoice.PREMIUM, chooseUnlock(data(exhausted, exhausted), null))
        assertNull(chooseUnlock(data(premium = true), null))
        assertEquals(UnlockChoice.LESSON, chooseUnlock(data(lessonPending = true), null))
        assertEquals(UnlockChoice.TOPIC, chooseUnlock(data(topicPending = true), null))
        assertEquals(UnlockChoice.TOPIC, chooseUnlock(data(topicPending = true, topicEarned = 1), null))
        assertEquals(UnlockChoice.TOPIC, chooseUnlock(data(topicEarned = 1), null))
        assertEquals(UnlockChoice.LESSON, chooseUnlock(data(lessonPending = true, topicPending = true), null))
        assertEquals(UnlockChoice.TOPIC, chooseUnlock(data(lessonPending = true), UnlockChoice.TOPIC))
        assertEquals(UnlockChoice.LESSON, chooseUnlock(data(topicEligibility = exhausted), UnlockChoice.TOPIC))
        assertEquals(UnlockChoice.TOPIC, chooseUnlock(data(topicPending = true), null))
        assertEquals("Resume unlock", unlockAction(data(topicPending = true).options.getValue(PassKind.TOPIC)))
    }

    @Test fun continuationRequiresFreshPremiumAndExactOverlap() {
        val free = data()
        assertEquals(ContinuationOutcome.PREMIUM, continuationOutcome(free, UnlockChoice.PREMIUM, null, null))
        assertEquals(ContinuationOutcome.UNAVAILABLE, continuationOutcome(data(premium = true), UnlockChoice.PREMIUM, null, null))
        val old = AccessPassInfo(PassKind.TOPIC, topic.id, topic.title, 2_000L)
        val replacement = old.copy(expiresAtMillis = 3_000L)
        assertEquals(ContinuationOutcome.OVERLAP, continuationOutcome(free, UnlockChoice.LESSON, replacement, old))
        assertEquals(ContinuationOutcome.DEFERRED, continuationOutcome(free, UnlockChoice.LESSON, old, old))
        val option = free.options.getValue(PassKind.LESSON)
        val protected = option.copy(preview = option.preview.copy(conflictingProgress = mapOf("other" to 2),
            protectedTargets = setOf("other")))
        val conflict = free.copy(options = free.options + (PassKind.LESSON to protected))
        assertEquals(ContinuationOutcome.CONFLICT, continuationOutcome(conflict, UnlockChoice.LESSON, null, null))
    }

    @Test fun refreshDelayTracksExpirationAndFailureRecovery() {
        val base = data()
        val pass = AccessPassInfo(PassKind.TOPIC, topic.id, topic.title, 11_000L)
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
        val pass = AccessPassInfo(PassKind.TOPIC, topic.id, topic.title, 11_000L)
        current = current.copy(passes = listOf(pass), presentation = current.presentation.copy(passes = listOf(pass)))
        val owner = UnlockModalState(this, load = {
            reads++
            if (fail) error("verification unavailable")
            current
        }, findOverlap = { _, _, _ -> null }, resolveTitles = { emptyMap() }, now = { clock }, onPremium = {})
        owner.onForeground()!!.join()
        assertEquals(1, reads)
        assertEquals(UnlockChoice.LESSON, owner.selection)
        owner.select(UnlockChoice.TOPIC)
        fail = true
        owner.onForeground()!!.join()
        assertNotNull(owner.error)
        assertEquals(UnlockChoice.TOPIC, owner.selection)
        assertNull(owner.continueChoice(UnlockChoice.TOPIC))
        assertEquals(60_000L, owner.nextRefreshDelay())
        fail = false
        var scheduled = 0L
        scheduleUnlockRefresh(owner) { scheduled = it }!!.join()
        assertEquals(60_000L, scheduled)
        assertNull(owner.error)
        assertEquals(UnlockChoice.TOPIC, owner.selection)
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
        assertEquals(UnlockChoice.TOPIC, owner.selection)
        assertEquals(60_000L, owner.nextRefreshDelay())
        scheduleUnlockRefresh(owner) { scheduled = it }!!.join()
        assertEquals(60_000L, scheduled)
        assertEquals(7, reads)
        owner.close()
    }

    @Test fun staleExpiredSnapshotRetriesOnceThenUsesPolicyDelay(): Unit = runBlocking {
        val pass = AccessPassInfo(PassKind.TOPIC, topic.id, topic.title, 1_000L)
        val base = data()
        val stale = base.copy(passes = listOf(pass), presentation = base.presentation.copy(passes = listOf(pass)))
        val owner = UnlockModalState(this, load = { stale }, findOverlap = { _, _, _ -> null },
            resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.refresh()!!.join()
        assertEquals(1L, owner.nextRefreshDelay())
        owner.onTimer()!!.join()
        assertEquals(60_000L, owner.nextRefreshDelay())
        owner.close()
    }

    @Test fun modalOwnerReevaluatesAutomaticAndUnavailableSelections(): Unit = runBlocking {
        var current = data()
        val owner = UnlockModalState(this, load = { current }, findOverlap = { _, _, _ -> null },
            resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        current = data(topicPending = true)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.TOPIC, owner.selection)
        owner.select(UnlockChoice.LESSON)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.LESSON, owner.selection)
        current = data(lessonEligibility = AcquisitionEligibility.EXHAUSTED, topicPending = true)
        owner.refresh()!!.join()
        assertEquals(UnlockChoice.TOPIC, owner.selection)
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
        }, findOverlap = { _, _, _ -> null }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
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
        val slowData = data(topicPending = true)
        val owner = UnlockModalState(this, load = {
            calls++
            when (calls) {
                1 -> data()
                2 -> { entered.complete(Unit); withContext(NonCancellable) { release.await() }; slowData }
                else -> data()
            }
        }, findOverlap = { _, _, _ -> null }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = {})
        owner.onForeground()!!.join()
        val obsolete = owner.refresh()!!
        entered.await()
        val continuation = owner.continueChoice(UnlockChoice.LESSON)!!
        assertNull(owner.continueChoice(UnlockChoice.TOPIC))
        owner.select(UnlockChoice.TOPIC)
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
        }, findOverlap = { _, _, _ -> null }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = { navigations++ })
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
        }, findOverlap = { _, _, _ -> null }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = { navigations++ })
        dismissed.onForeground()!!.join()
        val pending = dismissed.continueChoice(UnlockChoice.PREMIUM)!!
        ready.await()
        dismissed.close()
        val newContext = UnlockModalState(this, load = { data(topicPending = true) },
            findOverlap = { _, _, _ -> null }, resolveTitles = { emptyMap() }, now = { 1_000L }, onPremium = { navigations++ })
        newContext.onForeground()!!.join()
        finish.complete(Unit)
        pending.join()
        assertEquals(UnlockChoice.TOPIC, newContext.selection)
        assertNull(dismissed.continueChoice(UnlockChoice.PREMIUM))
        assertEquals(0, navigations)
        newContext.close()
        owner.close()
    }

    @Test fun modalOwnerRevalidatesPremiumAndOverlapAndProtectsConflict(): Unit = runBlocking {
        var current = data()
        var navigations = 0
        var existing: AccessPassInfo? = null
        val owner = UnlockModalState(this, load = { current }, findOverlap = { _, _, _ -> existing },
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
        val old = AccessPassInfo(PassKind.TOPIC, topic.id, topic.title, 2_000L)
        existing = old
        owner.continueChoice(UnlockChoice.LESSON)!!.join()
        assertEquals(old, owner.overlap?.second)
        owner.clearOverlap()
        existing = old.copy(expiresAtMillis = 3_000L)
        owner.continueChoice(UnlockChoice.LESSON, old)!!.join()
        assertEquals(existing, owner.overlap?.second)
        owner.clearOverlap()
        existing = null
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
}
