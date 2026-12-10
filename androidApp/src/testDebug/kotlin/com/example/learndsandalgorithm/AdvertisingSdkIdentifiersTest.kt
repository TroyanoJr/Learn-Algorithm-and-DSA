package com.example.learndsandalgorithm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdvertisingSdkIdentifiersTest {
    private val valid = AdvertisingSdkIdentifiers(
        "ca-app-pub-1234567890123456~1234567890",
        "ca-app-pub-1234567890123456/1234567891",
        "ca-app-pub-1234567890123456/1234567892"
    )

    @Test fun acceptsConsistentDistinctIdentifiers() {
        assertEquals("ca-app-pub-1234567890123456~1234567890", valid.appId)
        assertEquals(valid, valid.copy())
    }

    @Test fun rejectsMalformedApplicationId() {
        assertThrows(IllegalArgumentException::class.java) { valid.copy(appId = valid.rewardedUnitId) }
    }

    @Test fun rejectsMalformedUnitIds() {
        assertThrows(IllegalArgumentException::class.java) { valid.copy(rewardedUnitId = valid.appId) }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(interstitialUnitId = "") }
    }

    @Test fun rejectsMixedPublishers() {
        assertThrows(IllegalArgumentException::class.java) { valid.copy(rewardedUnitId = "ca-app-pub-6543210987654321/1234567891") }
        assertThrows(IllegalArgumentException::class.java) { valid.copy(interstitialUnitId = "ca-app-pub-6543210987654321/1234567892") }
    }

    @Test fun rejectsDuplicateUnits() {
        assertThrows(IllegalArgumentException::class.java) { valid.copy(interstitialUnitId = valid.rewardedUnitId) }
    }

    @Test fun debugAdaptersRejectNonTestIdentifiers() {
        assertThrows(IllegalArgumentException::class.java) { GoogleRewardedBackend(valid) }
        assertThrows(IllegalArgumentException::class.java) { GoogleInterstitialBackend(valid) }
    }

    @Test fun debugUsesExactOfficialSampleIdentifiers() {
        val ids = DebugGoogleAdvertisingIds.value
        assertEquals("ca-app-pub-3940256099942544~3347511713", ids.appId)
        assertEquals("ca-app-pub-3940256099942544/5224354917", ids.rewardedUnitId)
        assertEquals("ca-app-pub-3940256099942544/1033173712", ids.interstitialUnitId)
    }
}
