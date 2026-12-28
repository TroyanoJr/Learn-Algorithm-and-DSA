package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.core.advertising.LearnInterstitialResult
import com.example.learndsandalgorithm.core.advertising.LearnRouteLease
import com.example.learndsandalgorithm.core.advertising.FullscreenGate
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.AdvertisingEligibility
import com.example.learndsandalgorithm.core.advertising.FullscreenOperation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlin.test.assertIs

class AppNavigationStateTest {
    @Test fun resultsWaitForQueuedCompletionBeforeContinuing(): Unit = runBlocking {
        val accounting = CompletableDeferred<Boolean>()
        val entered = CompletableDeferred<Unit>()
        val ready = async { awaitPracticeCompletionAccounting { entered.complete(Unit); accounting.await() } }
        entered.await()
        assertFalse(ready.isCompleted)
        accounting.complete(true)
        assertTrue(ready.await())
        assertFalse(awaitPracticeCompletionAccounting { false })
    }
    @Test fun timedOutAccountingCannotStartALatePresentation(): Unit = runBlocking {
        val accounting = CompletableDeferred<Boolean>()
        var presentations = 0
        val confirmed = awaitPracticeCompletionAccounting { accounting.await() }
        if (confirmed) presentations++
        assertFalse(confirmed)
        accounting.complete(true)
        yield()
        assertEquals(0, presentations)
    }
    @Test fun onlyValidPracticeOriginResultsHaveAPresentationTarget() {
        assertEquals("attempt", practiceResultsTarget(AppDestination.PRACTICE.name, "attempt"))
        assertNull(practiceResultsTarget(AppDestination.HOME.name, "attempt"))
        assertNull(practiceResultsTarget(AppDestination.LEARN.name, "attempt"))
        assertNull(practiceResultsTarget(null, "attempt"))
        assertNull(practiceResultsTarget("invalid-saved-origin", "attempt"))
        assertNull(practiceResultsTarget(AppDestination.PRACTICE.name, null))
        assertNull(practiceResultsTarget(AppDestination.PRACTICE.name, "  "))
        assertNull(practiceResultsTarget(AppDestination.PRACTICE.name, " attempt "))
    }
    @Test fun practiceNavigationWithoutOwnerCommitsOnlyWhileSharedGateIsFree() = runBlocking {
        val gate = FullscreenGate()
        val token = requireNotNull(gate.tryAcquire(FullscreenOperation.REWARDED))
        var navigations = 0
        assertFalse(commitPracticeNavigation(null, gate) { navigations++ })
        assertEquals(0, navigations)
        assertTrue(gate.release(token))
        assertTrue(commitPracticeNavigation(null, gate) { navigations++ })
        assertEquals(1, navigations)
    }
    @Test fun blockedAdvertisingWithoutAnOwnerStillAllowsPracticeNavigation() = runBlocking {
        val foundation = AdvertisingFoundation()
        assertEquals(AdvertisingEligibility.CONFIGURATION_DISABLED, foundation.coordinator.eligibility())
        var navigations = 0
        assertTrue(commitPracticeNavigation(null, foundation.fullscreen) { navigations++ })
        assertEquals(1, navigations)
        val token = requireNotNull(foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        assertFalse(commitPracticeNavigation(null, foundation.fullscreen) { navigations++ })
        assertEquals(1, navigations)
        assertTrue(foundation.fullscreen.release(token))
    }
    @Test fun practiceRouteMutationExcludesConcurrentFullscreenAcquisition() = runBlocking {
        val gate = FullscreenGate()
        val attempted = CompletableDeferred<FullscreenGate.Token?>()
        assertTrue(commitPracticeNavigation(null, gate) {
            launch(start = CoroutineStart.UNDISPATCHED) {
                attempted.complete(gate.tryAcquire(FullscreenOperation.CONSENT))
            }
            assertFalse(attempted.isCompleted)
        })
        val token = requireNotNull(attempted.await())
        assertTrue(gate.release(token))
    }
    @Test fun failedCelebrationContinuationClearsOnlyItsOwnLeaseAndAllowsRetry() = runBlocking {
        val first = LearnRouteLease()
        var current: LearnRouteLease? = first
        val failed = CompletableDeferred<LearnInterstitialResult>().also { it.completeExceptionally(IllegalStateException("failed")) }
        assertFalse(finishCelebrationLease(first, failed, { current }, { true }, clear = { current = null }))
        assertNull(current); assertFalse(first.isCurrent)
        val retry = LearnRouteLease(); current = retry
        assertTrue(finishCelebrationLease(retry, CompletableDeferred(LearnInterstitialResult.SKIPPED), { current }, { true }, clear = { current = null }))
        assertNull(current); assertFalse(retry.isCurrent)
        val occupied = LearnRouteLease(); current = occupied
        assertFalse(finishCelebrationLease(occupied, CompletableDeferred(LearnInterstitialResult.SKIPPED), { current }, { true },
            clear = { current = null }, fullscreenAvailable = { false }))
        assertNull(current)
    }

    @Test fun oldOrCancelledContinuationCannotClearANewerLease() = runBlocking {
        val old = LearnRouteLease(); val newer = LearnRouteLease()
        var current: LearnRouteLease? = old
        val pending = CompletableDeferred<LearnInterstitialResult>()
        val waiter = async { finishCelebrationLease(old, pending, { current }, { true }, clear = { current = null }) }
        yield(); current = newer
        waiter.cancelAndJoin()
        assertTrue(waiter.isCancelled)
        assertFalse(old.isCurrent)
        assertTrue(current === newer); assertTrue(newer.isCurrent)
        val busy = CompletableDeferred(LearnInterstitialResult.BUSY)
        assertFalse(finishCelebrationLease(newer, busy, { current }, { true }, clear = { current = null }))
        assertNull(current); assertFalse(newer.isCurrent)
    }

    @Test fun coordinatedLessonSlideKeepsBothPresentationsAdjacent() {
        assertEquals(320, LESSON_TRANSITION_DURATION_MILLIS)
        for (fraction in listOf(0f, .25f, .5f, .75f, 1f)) {
            val (outgoing, incoming) = lessonSlideOffsets(400f, fraction)
            assertEquals(-400f * fraction, outgoing)
            assertEquals(outgoing + 400f, incoming)
        }
        assertEquals(-0f to 400f, lessonSlideOffsets(400f, -1f))
        assertEquals(-400f to 0f, lessonSlideOffsets(400f, 2f))
    }
    @Test fun repeatedPendingLessonRequestsAreIgnored() {
        assertTrue(shouldStartLessonRequest(null, "next"))
        assertFalse(shouldStartLessonRequest("next", "next"))
        assertTrue(shouldStartLessonRequest("next", "different"))
    }

    @Test fun speedLabelsMatchSupportedChoices() {
        assertEquals(listOf("0.5x", "1x", "1.5x", "2x"), listOf(0.5f, 1f, 1.5f, 2f).map(::formatPlaybackSpeed))
    }
    @Test fun restoredSettingsRouteWinsConflictsAndBackReturnsOrigin() {
        val restored = SettingsRouteSnapshot(true, "lesson", "topic", "Topic", true, AppDestination.PRACTICE.name)
        val normalized = normalizeSettingsRoute(restored)
        assertEquals(SettingsRouteSnapshot(true, null, null, "", false, AppDestination.PRACTICE.name), normalized)
        assertEquals(SettingsRouteSnapshot(false, null, null, "", false, AppDestination.PRACTICE.name), closeSettingsRoute(restored))
        assertEquals(restored.copy(settingsOpen = false), normalizeSettingsRoute(restored.copy(settingsOpen = false)))
    }
    @Test fun settingsAndOtherSecondaryRoutesHideBottomNavigation() {
        assertTrue(shouldShowBottomNavigation(false, null, null, false))
        assertFalse(shouldShowBottomNavigation(true, null, null, false))
        assertFalse(shouldShowBottomNavigation(false, "lesson", null, false))
        assertFalse(shouldShowBottomNavigation(false, null, "topic", false))
        assertFalse(shouldShowBottomNavigation(false, null, null, true))
    }
    @Test fun accessNoticesAreScopedToTheirOriginAndOnlyDenialOffersUnlock() {
        val home = LessonNavigationContext(AppDestination.HOME.name, null, null, false, false, false)
        val topic = home.copy(destination = AppDestination.LEARN.name, topicId = "arrays")
        val denied = assertIs<AccessNotice.Restricted>(accessNoticeFor(LessonRouteResult.Denied("lesson_arrays_4"), topic))
        assertEquals(denied, noticeInContext(denied, topic))
        val afterLeaving = noticeInContext(denied, home)
        assertNull(afterLeaving)
        assertNull(noticeInContext(afterLeaving, topic))
        val failure = assertIs<AccessNotice.Unavailable>(accessNoticeFor(LessonRouteResult.Unavailable, home))
        assertTrue(failure.message.contains("try again"))
        assertIs<AccessNotice.Unavailable>(accessNoticeFor(LessonRouteResult.Invalid, home))
        assertNull(accessNoticeFor(LessonRouteResult.Stale, home))
        val passes = home.copy(myPassesOpen = true)
        val passNotice = assertIs<AccessNotice.Restricted>(accessNoticeFor(LessonRouteResult.Denied("lesson_arrays_4"), passes))
        assertEquals(passNotice, noticeInContext(passNotice, passes))
        assertNull(noticeInContext(passNotice, home))
        assertEquals(PremiumOrigin.MY_PASSES, premiumOriginForUnlock(passes))
        assertEquals(PremiumOrigin.UNLOCK, premiumOriginForUnlock(home))
        assertEquals(LessonRequestDisposition.IGNORE, lessonRequestDisposition(LessonRouteResult.Invalid, passes, home))
        assertFalse(closePassesForLesson(LessonRouteResult.Stale, passes, passes))
    }

    @Test fun premiumRouteNormalizesConflictsAndReturnsToSettings() {
        val conflicting = SettingsRouteSnapshot(false, "lesson", "topic", "Topic", true,
            AppDestination.PRACTICE.name, premiumOpen = true, premiumOrigin = "obsolete")
        val restored = normalizeSettingsRoute(conflicting)
        assertTrue(restored.premiumOpen)
        assertTrue(restored.settingsOpen)
        assertEquals(PremiumOrigin.SETTINGS.name, restored.premiumOrigin)
        assertEquals(null, restored.lessonId)
        assertEquals(null, restored.topicId)
        assertFalse(restored.quizActive)
        assertEquals(AppDestination.PRACTICE.name, restored.destination)
        assertFalse(shouldShowBottomNavigation(false, null, null, false, premiumOpen = true))
        val closed = closePremiumRoute(restored)
        assertFalse(closed.premiumOpen)
        assertTrue(closed.settingsOpen)
        assertFalse(shouldShowBottomNavigation(closed.settingsOpen, null, null, false))
        assertFalse(closeSettingsRoute(closed).settingsOpen)
        val reopened = openPremiumRoute(closed, PremiumOrigin.SETTINGS)
        assertTrue(reopened.premiumOpen)
        assertEquals(PremiumOrigin.SETTINGS.name, reopened.premiumOrigin)
        assertEquals(closed, closePremiumRoute(reopened))
    }

    @Test fun premiumOpenedFromHomeReturnsToHome() {
        val home = SettingsRouteSnapshot(false, null, null, "", false, AppDestination.HOME.name)
        val opened = openPremiumRoute(home, PremiumOrigin.HOME)
        assertTrue(opened.premiumOpen)
        assertFalse(opened.settingsOpen)
        assertEquals(PremiumOrigin.HOME.name, opened.premiumOrigin)
        assertFalse(shouldShowBottomNavigation(opened.settingsOpen, null, null, false, opened.premiumOpen))
        val closed = closePremiumRoute(opened)
        assertFalse(closed.premiumOpen)
        assertFalse(closed.settingsOpen)
        assertEquals(AppDestination.HOME.name, closed.destination)
        assertTrue(shouldShowBottomNavigation(closed.settingsOpen, null, null, false, closed.premiumOpen))
    }

    @Test fun myPassesRoutesRememberOriginAndPremiumReturn() {
        val home = SettingsRouteSnapshot(false, null, null, "", false, AppDestination.HOME.name)
        for (origin in MyPassesOrigin.entries) {
            val opened = openMyPassesRoute(home, origin)
            assertTrue(opened.myPassesOpen)
            assertFalse(shouldShowBottomNavigation(false, null, null, false, myPassesOpen = true))
            val premium = openPremiumRoute(opened, PremiumOrigin.MY_PASSES)
            assertTrue(premium.premiumOpen)
            assertFalse(premium.myPassesOpen)
            val restored = normalizeSettingsRoute(premium.copy(settingsOpen = true, myPassesOpen = true))
            assertFalse(restored.settingsOpen)
            assertFalse(restored.myPassesOpen)
            val back = closePremiumRoute(restored)
            assertTrue(back.myPassesOpen)
            assertEquals(origin.name, back.myPassesOrigin)
            val closed = closeMyPassesRoute(back)
            assertEquals(origin == MyPassesOrigin.SETTINGS, closed.settingsOpen)
            assertFalse(closed.myPassesOpen)
        }
    }

    @Test fun restoredSecondaryRoutesCannotCompete() {
        val conflicting = SettingsRouteSnapshot(true, "lesson", "topic", "Topic", true,
            AppDestination.PRACTICE.name, myPassesOpen = true, myPassesOrigin = MyPassesOrigin.SETTINGS.name)
        val passes = normalizeSettingsRoute(conflicting)
        assertTrue(passes.myPassesOpen)
        assertFalse(passes.settingsOpen)
        assertNull(passes.lessonId)
        assertNull(passes.topicId)
        assertFalse(passes.quizActive)
        val unlockPremium = normalizeSettingsRoute(conflicting.copy(premiumOpen = true, premiumOrigin = PremiumOrigin.UNLOCK.name))
        assertTrue(unlockPremium.premiumOpen)
        assertFalse(unlockPremium.settingsOpen)
        assertFalse(unlockPremium.myPassesOpen)
        val returned = closePremiumRoute(unlockPremium)
        assertFalse(returned.premiumOpen)
        assertFalse(returned.myPassesOpen)
    }

    @Test fun settingsAndNestedChildrenPreserveEveryRootTab() {
        for (tab in AppDestination.entries) {
            val root = SettingsRouteSnapshot(false, null, null, "", false, tab.name)
            val settings = openSettingsRoute(root)
            assertTrue(settings.settingsOpen)
            assertEquals(tab.name, settings.destination)
            val premium = openPremiumRoute(settings, PremiumOrigin.SETTINGS)
            assertEquals(tab.name, normalizeSettingsRoute(premium).destination)
            assertEquals(settings, closePremiumRoute(normalizeSettingsRoute(premium)))
            val passes = openMyPassesRoute(settings, MyPassesOrigin.SETTINGS)
            assertEquals(tab.name, normalizeSettingsRoute(passes).destination)
            val passPremium = normalizeSettingsRoute(openPremiumRoute(passes, PremiumOrigin.MY_PASSES))
            assertEquals(tab.name, passPremium.destination)
            assertEquals(passes.copy(premiumOrigin = PremiumOrigin.MY_PASSES.name), closePremiumRoute(passPremium))
            val returned = closeMyPassesRoute(closePremiumRoute(passPremium))
            assertTrue(returned.settingsOpen)
            assertEquals(tab.name, closeSettingsRoute(returned).destination)
            assertFalse(closeSettingsRoute(returned).settingsOpen)
        }
    }

    @Test fun invalidSettingsOriginFallsBackAndDirectHomeRoutesStayHome() {
        val invalid = SettingsRouteSnapshot(false, null, null, "", false, "obsolete")
        assertEquals(AppDestination.HOME.name, openSettingsRoute(invalid).destination)
        for (tab in AppDestination.entries) {
            val root = invalid.copy(destination = tab.name)
            assertEquals(AppDestination.HOME.name, openPremiumRoute(root, PremiumOrigin.HOME).destination)
            val passes = openMyPassesRoute(root, MyPassesOrigin.HOME)
            assertEquals(AppDestination.HOME.name, passes.destination)
            assertFalse(closeMyPassesRoute(passes).settingsOpen)
        }
    }

    @Test
    fun restoresKnownSavedDestination() {
        assertEquals(AppDestination.LEARN, appDestinationFromSavedName("LEARN", AppDestination.HOME))
    }

    @Test
    fun invalidSavedDestinationFallsBackSafely() {
        assertEquals(AppDestination.PRACTICE, appDestinationFromSavedName("REMOVED_ROUTE", AppDestination.PRACTICE))
        assertEquals(AppDestination.HOME, appDestinationFromSavedName(null, AppDestination.HOME))
    }
}
