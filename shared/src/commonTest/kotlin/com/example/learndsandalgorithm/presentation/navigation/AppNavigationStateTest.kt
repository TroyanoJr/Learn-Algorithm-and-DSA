package com.example.learndsandalgorithm.presentation.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppNavigationStateTest {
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
