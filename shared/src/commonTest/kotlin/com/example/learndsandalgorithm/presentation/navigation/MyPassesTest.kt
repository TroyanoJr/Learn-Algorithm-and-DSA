package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.data.repository.AccessPassInfo
import com.example.learndsandalgorithm.domain.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.*

class MyPassesTest {
    private val lesson = PassTarget(PassKind.LESSON, "lesson")
    private fun view(now: Long = 1_000L, premium: Boolean? = false, storage: Boolean = true,
        passes: List<AccessPassInfo> = emptyList(), pending: List<MyPending> = emptyList()): MyPassesData =
        MyPassesData(premium, now, storage, passes, pending, if (storage) 2 else null)
    private fun pending(target: PassTarget, earned: Int, matches: Boolean = true): MyPending = MyPending(target, target.id,
        PendingTargetPreview(PassStatus(PassLifecycle.PARTIAL, AcquisitionEligibility.ELIGIBLE, earned, 1, null),
            emptyMap(), emptySet(), 0, matches))

    @Test fun pendingStatesDistinguishProgressAndVerifiedAvailability() {
        assertTrue(pendingDescription(pending(lesson, 0)).contains("Selected"))
        assertTrue(pendingDescription(pending(lesson, 1, false)).contains("Partial"))
        val fullyEarned = pending(lesson, 2)
        val unknown = pendingDescription(fullyEarned, verificationAvailable = false)
        assertTrue(unknown.contains("protected"))
        assertTrue(unknown.contains("unverified"))
        assertFalse(unknown.contains("Eligible for activation"))
        assertFalse(pendingDescription(fullyEarned).contains("Eligible for activation"))
        val ready = fullyEarned.copy(preview = fullyEarned.preview.copy(status = fullyEarned.preview.status.copy(
            eligibility = AcquisitionEligibility.READY_TO_ACTIVATE)))
        assertTrue(pendingDescription(ready).contains("Eligible for activation"))
        val exhausted = ready.copy(preview = ready.preview.copy(status = ready.preview.status.copy(
            eligibility = AcquisitionEligibility.EXHAUSTED)))
        assertTrue(pendingDescription(exhausted).contains("No activations remaining"))
        assertFalse(pendingDescription(exhausted).contains("Eligible for activation"))
    }

    @Test fun deferredRewardRetainsItsLessonAndConflictPreview() {
        val original = pending(lesson, 0).copy(deferred = 2,
            preview = pending(lesson, 0).preview.copy(conflictingProgress = mapOf("other" to 1)))
        val current = view(pending = listOf(original))
        assertEquals(2, current.pending.single().deferred)
        assertTrue(pendingDescription(current.pending.single()).contains("awaiting settlement"))
        assertEquals("lesson", current.pending.single().target.id)
        assertEquals(mapOf("other" to 1), current.pending.single().preview.conflictingProgress)
    }

    @Test fun refreshShowsSettlementProgressAndNewPass(): Unit = runBlocking {
        var current = view(pending = listOf(pending(lesson, 0).copy(deferred = 2)))
        val state = MyPassesState(this, { current }, { 1_000L })
        try {
            state.refresh()!!.join()
            assertEquals(2, state.data!!.pending.single().deferred)
            current = view(passes = listOf(AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)))
            state.refresh()!!.join()
            assertTrue(state.data!!.pending.isEmpty())
            assertTrue(validMyPassAction(state.data!!, MyPassAction.OPEN_LESSON, lesson, 1_000L))
        } finally { state.close() }
    }

    @Test fun actionsRequireCurrentExactTargetAndExpiry() {
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)
        val current = view(passes = listOf(pass), pending = listOf(pending(lesson, 2)))
        assertTrue(validMyPassAction(current, MyPassAction.OPEN_LESSON, lesson, 1_999L))
        assertFalse(validMyPassAction(current, MyPassAction.OPEN_LESSON, lesson, 2_000L))
        assertTrue(validMyPassAction(current, MyPassAction.VIEW_LESSON_UNLOCK, lesson, 1_000L))
        // A verified, unexpired pass is independent of commercial entitlement availability.
        val unknown = current.copy(premium = null)
        assertTrue(validMyPassAction(unknown, MyPassAction.OPEN_LESSON, lesson, 1_000L))
        assertFalse(validMyPassAction(unknown, MyPassAction.OPEN_LESSON, lesson, 2_000L))
        assertFalse(validMyPassAction(unknown, MyPassAction.OPEN_LESSON, PassTarget(PassKind.LESSON, "other"), 1_000L))
        assertFalse(validMyPassAction(unknown.copy(storageAvailable = false), MyPassAction.OPEN_LESSON, lesson, 1_000L))
        assertFalse(validMyPassAction(unknown, MyPassAction.VIEW_LESSON_UNLOCK, lesson, 1_000L))
        assertFalse(validMyPassAction(unknown, MyPassAction.PREMIUM, null, 1_000L))
        assertFalse(validMyPassAction(current.copy(storageAvailable = false), MyPassAction.OPEN_LESSON, lesson, 1_000L))
        assertFalse(validMyPassAction(current.copy(premium = true), MyPassAction.PREMIUM, null, 1_000L))
        assertTrue(validMyPassAction(current, MyPassAction.PREMIUM, null, 1_000L))
    }

    @Test fun validPassOpensAfterFreshUnknownEntitlementButNotAfterExpiry(): Unit = runBlocking {
        var now = 1_000L
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)
        var fresh = view(passes = listOf(pass))
        val state = MyPassesState(this, { fresh }, { now })
        try {
            state.refresh()!!.join()
            fresh = fresh.copy(premium = null)
            var opened = 0
            state.act(MyPassAction.OPEN_LESSON, lesson) { opened++ }!!.join()
            assertEquals(1, opened)
            assertNull(state.data?.premium)
            now = 2_000L
            fresh = fresh.copy(evaluatedAt = now)
            state.act(MyPassAction.OPEN_LESSON, lesson) { opened++ }!!.join()
            assertEquals(1, opened)
            assertNotNull(state.message)
        } finally { state.close() }
    }

    @Test fun refreshFailureRecoveryAndExpiryAreDeterministic(): Unit = runBlocking {
        var now = 1_000L
        var failure = false
        var current = view(passes = listOf(AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)),
            pending = listOf(pending(lesson, 0)))
        val state = MyPassesState(this, { if (failure) error("offline") else current }, { now })
        state.refresh()!!.join()
        assertEquals(1_000L, state.nextDelay())
        failure = true
        state.refresh()!!.join()
        assertTrue(state.error)
        assertNotNull(state.data)
        assertNull(state.act(MyPassAction.OPEN_LESSON, lesson) {})
        assertEquals(1_000L, state.nextDelay())
        failure = false
        state.timer()!!.join()
        assertFalse(state.error)
        now = 2_000L
        assertEquals(1L, state.nextDelay())
        current = current.copy(evaluatedAt = now)
        state.timer()!!.join()
        assertEquals(60_000L, state.nextDelay())
        assertFalse(validMyPassAction(state.data!!, MyPassAction.OPEN_LESSON, lesson, now))
        state.close()
    }

    @Test fun obsoleteRefreshDismissalAndNavigationRevalidation(): Unit = runBlocking {
        var calls = 0
        var now = 1_000L
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)
        val state = MyPassesState(this, {
            calls++
            if (calls == 2) { entered.complete(Unit); withContext(NonCancellable) { release.await() }; view(premium = true) }
            else view(passes = listOf(pass))
        }, { now })
        state.refresh()!!.join()
        val old = state.refresh()!!
        entered.await()
        var navigated = false
        now = 2_000L
        state.act(MyPassAction.OPEN_LESSON, lesson) { navigated = true }!!.join()
        release.complete(Unit)
        old.join()
        assertFalse(navigated)
        assertNotNull(state.message)
        assertEquals(false, state.data?.premium)
        state.close()
        assertNull(state.refresh())
    }

    @Test fun obsoleteFailureCannotReplaceRecoveredState(): Unit = runBlocking {
        var calls = 0
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val state = MyPassesState(this, {
            calls++
            if (calls == 2) {
                entered.complete(Unit)
                withContext(NonCancellable) { release.await() }
                error("obsolete failure")
            }
            view()
        }, { 1_000L })
        state.refresh()!!.join()
        val old = state.refresh()!!
        entered.await()
        state.refresh()!!.join()
        release.complete(Unit)
        old.join()
        assertFalse(state.error)
        assertEquals(false, state.data?.premium)
        state.close()
    }

    @Test fun dismissalDuringRefreshCannotPublish(): Unit = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val state = MyPassesState(this, {
            entered.complete(Unit)
            withContext(NonCancellable) { release.await() }
            view()
        }, { 1_000L })
        val request = state.refresh()!!
        entered.await()
        state.close()
        release.complete(Unit)
        request.join()
        assertNull(state.data)
    }

    @Test fun dismissalInvalidatesOutstandingCallback(): Unit = runBlocking {
        var calls = 0
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val state = MyPassesState(this, {
            calls++
            if (calls > 1) { entered.complete(Unit); withContext(NonCancellable) { release.await() } }
            view()
        }, { 1_000L })
        state.refresh()!!.join()
        var navigated = false
        val action = state.act(MyPassAction.PREMIUM, null) { navigated = true }!!
        entered.await()
        state.close()
        release.complete(Unit)
        action.join()
        assertFalse(navigated)
    }
}
