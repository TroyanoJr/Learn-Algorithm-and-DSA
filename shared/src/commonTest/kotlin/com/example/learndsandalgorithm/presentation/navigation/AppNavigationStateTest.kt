package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertNull
import kotlin.test.assertIs

class AppNavigationStateTest {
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
    @Test fun restoredSettingsRouteWinsConflictsAndBackReturnsHome() {
        val restored = SettingsRouteSnapshot(true, "lesson", "topic", "Topic", true, AppDestination.PRACTICE.name)
        val normalized = normalizeSettingsRoute(restored)
        assertEquals(SettingsRouteSnapshot(true, null, null, "", false, AppDestination.HOME.name), normalized)
        assertEquals(SettingsRouteSnapshot(false, null, null, "", false, AppDestination.HOME.name), closeSettingsRoute(restored))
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
        assertEquals(AppDestination.HOME.name, restored.destination)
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
