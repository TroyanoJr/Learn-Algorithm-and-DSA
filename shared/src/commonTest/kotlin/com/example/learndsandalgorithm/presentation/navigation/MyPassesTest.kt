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
    private val topic = PassTarget(PassKind.TOPIC, "topic")
    private fun view(now: Long = 1_000L, premium: Boolean? = false, storage: Boolean = true,
        passes: List<AccessPassInfo> = emptyList(), pending: List<MyPending> = emptyList()): MyPassesData =
        MyPassesData(premium, now, storage, passes, pending, if (storage) 2 else null, if (storage) 1 else null)
    private fun pending(target: PassTarget, earned: Int, matches: Boolean = true): MyPending = MyPending(target, target.id,
        PendingTargetPreview(PassStatus(PassLifecycle.PARTIAL, AcquisitionEligibility.ELIGIBLE, earned, 1, null),
            emptyMap(), emptySet(), 0, matches))

    @Test fun pendingStatesDistinguishProgressAndVerifiedAvailability() {
        assertTrue(pendingDescription(pending(lesson, 0)).contains("Selected"))
        assertTrue(pendingDescription(pending(lesson, 1, false)).contains("Partial"))
        val fullyEarned = pending(topic, 4)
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

    @Test fun topicDetailAlwaysUsesLatestVerifiedTarget() {
        val initial = view(pending = listOf(pending(topic, 1)))
        assertTrue(pendingTopicDetail(topic, initial, false, 1_000L).message.contains("1 / 4"))
        val updated = initial.copy(pending = listOf(pending(topic, 4)))
        assertTrue(pendingTopicDetail(topic, updated, false, 1_000L).message.contains("4 / 4"))
        assertTrue(pendingTopicDetail(topic, updated, false, 1_000L).message.contains("protected"))
        assertTrue(pendingTopicDetail(topic, updated, true, 1_000L).message.contains("unavailable"))
        assertTrue(pendingTopicDetail(topic, updated.copy(premium = null), false, 1_000L).message.contains("unavailable"))
        assertTrue(pendingTopicDetail(topic, updated.copy(storageAvailable = false), false, 1_000L).message.contains("unavailable"))
        assertTrue(pendingTopicDetail(topic, updated.copy(pending = emptyList()), false, 1_000L).message.contains("no longer available"))
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)
        assertTrue(pendingTopicDetail(topic, updated.copy(passes = listOf(pass)), false, 2_000L).message.contains("unavailable"))
        assertTrue(pendingTopicDetail(lesson, updated, false, 1_000L).message.contains("unavailable"))
    }

    @Test fun openTopicDetailTracksRefreshAndVerificationFailure(): Unit = runBlocking {
        var calls = 0
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = view(pending = listOf(pending(topic, 1)))
        val second = view(pending = listOf(pending(topic, 4)))
        var fail = false
        val state = MyPassesState(this, {
            calls++
            if (calls == 2) { entered.complete(Unit); release.await() }
            if (fail) error("verification failed")
            if (calls == 1) first else second
        }, { 1_000L })
        state.refresh()!!.join()
        assertTrue(pendingTopicDetail(topic, state.data, state.error || state.refreshing, 1_000L).message.contains("1 / 4"))
        val refresh = state.refresh()!!
        entered.await()
        assertTrue(pendingTopicDetail(topic, state.data, state.error || state.refreshing, 1_000L).message.contains("unavailable"))
        release.complete(Unit)
        refresh.join()
        assertTrue(pendingTopicDetail(topic, state.data, state.error || state.refreshing, 1_000L).message.contains("4 / 4"))
        fail = true
        state.refresh()!!.join()
        assertTrue(pendingTopicDetail(topic, state.data, state.error || state.refreshing, 1_000L).message.contains("unavailable"))
        state.close()
    }

    @Test fun actionsRequireCurrentExactTargetAndExpiry() {
        val pass = AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)
        val topicPass = AccessPassInfo(PassKind.TOPIC, topic.id, "Topic", 2_000L)
        val current = view(passes = listOf(pass, topicPass), pending = listOf(pending(topic, 4)))
        assertTrue(validMyPassAction(current, MyPassAction.OPEN_LESSON, lesson, 1_999L))
        assertTrue(validMyPassAction(current, MyPassAction.OPEN_TOPIC, topic, 1_999L))
        assertFalse(validMyPassAction(current, MyPassAction.OPEN_LESSON, lesson, 2_000L))
        assertFalse(validMyPassAction(current, MyPassAction.VIEW_TOPIC_UNLOCK, lesson, 1_000L))
        assertTrue(validMyPassAction(current, MyPassAction.VIEW_TOPIC_UNLOCK, topic, 1_000L))
        assertFalse(validMyPassAction(current.copy(premium = null), MyPassAction.OPEN_TOPIC, topic, 1_000L))
        assertFalse(validMyPassAction(current.copy(storageAvailable = false), MyPassAction.OPEN_TOPIC, topic, 1_000L))
        assertFalse(validMyPassAction(current.copy(premium = true), MyPassAction.PREMIUM, null, 1_000L))
        assertTrue(validMyPassAction(current, MyPassAction.PREMIUM, null, 1_000L))
    }

    @Test fun refreshFailureRecoveryAndExpiryAreDeterministic(): Unit = runBlocking {
        var now = 1_000L
        var failure = false
        var current = view(passes = listOf(AccessPassInfo(PassKind.LESSON, lesson.id, "Lesson", 2_000L)),
            pending = listOf(pending(topic, 0)))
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
