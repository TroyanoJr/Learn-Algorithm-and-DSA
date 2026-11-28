package com.example.learndsandalgorithm.presentation.navigation

import kotlin.test.Test
import kotlin.test.assertEquals

class AppNavigationStateTest {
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
