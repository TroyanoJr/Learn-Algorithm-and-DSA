package com.example.learndsandalgorithm.presentation.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnlockPresentationIntentsTest {
    @Test fun replacementCancelsOnlyPreviousRequestAndCloseInvalidatesCurrent() {
        val modal = UnlockPresentationIntents()
        val first = assertNotNull(modal.next())
        val second = assertNotNull(modal.next())
        assertFalse(first.isActive())
        assertTrue(second.isActive())
        modal.close()
        assertFalse(second.isActive())
        assertNull(modal.next())
    }

    @Test fun cancelAllowsExplicitFreshRequestButNeverReactivatesOldIntent() {
        val modal = UnlockPresentationIntents()
        val first = assertNotNull(modal.next())
        modal.cancel()
        val second = assertNotNull(modal.next())
        assertFalse(first.isActive())
        assertTrue(second.isActive())
    }
    @Test fun cancelledAndUnavailablePresentationsHaveDistinctFeedback() {
        assertEquals("Advertisement cancelled.", rewardBlockedMessage("Presentation cancelled"))
        assertEquals("Advertisement unavailable. Please try again.", rewardBlockedMessage("Ad unavailable"))
    }

}
