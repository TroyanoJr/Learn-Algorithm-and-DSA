package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DebugInterstitialClockTest {
    private class Storage : InterstitialPolicyStorage {
        var record: String? = null
        override fun read(): String? = record
        override fun write(record: String) { this.record = record }
    }

    @Test fun advancesWallAndMonotonicTogetherAndRejectsRegressions() {
        var real = 100L
        val clock = DebugInterstitialClock({ real }, 1_700_000_000_000L, "debug-boot")
        assertEquals(PolicyTime(1_700_000_000_000L, 0, "debug-boot"), clock.sample())
        real += 20
        clock.advance(30)
        assertEquals(PolicyTime(1_700_000_000_050L, 50, "debug-boot"), clock.sample())
        real--
        try { clock.sample(); fail("Monotonic regression must fail") } catch (_: IllegalStateException) { }
    }

    @Test fun preparationAdvancesOnlyIsolatedTimeWithoutCreatingCompletionOrImpression(): Unit = runBlocking {
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val record = Storage()
        val commercial = Storage()
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val policy = InterstitialPolicy(record, clock, InterstitialIntervalSource { 900_000L }, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, false) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true })
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        clock.advance(300_000L)
        var loads = 0
        assertTrue(prepareDebugInterstitial(policy, { amount -> clock.advance(amount); true }, { loads++ }))
        val after = requireNotNull(policy.snapshot())
        assertEquals(900_000L, after.activeMillis)
        assertEquals(0, after.validActivities)
        assertEquals(0, after.sessionCount)
        assertEquals(0, after.dailyCount)
        assertNull(after.unresolvedPresentation)
        assertEquals(1, loads)
        assertNull(commercial.record)
        assertFalse(prepareDebugInterstitial(policy, { false }, { loads++ }))
        assertEquals(1, loads)
    }

    @Test fun rejectsInvalidAdvancementWithoutChangingTheTimeline() {
        val clock = DebugInterstitialClock({ 0L }, Long.MAX_VALUE - 10L)
        try { clock.advance(-1); fail("Negative advancement must fail") } catch (_: IllegalArgumentException) { }
        try { clock.advance(11); fail("Overflow must fail") } catch (_: IllegalArgumentException) { }
        assertEquals(PolicyTime(Long.MAX_VALUE - 10L, 0, "isolated-debug-policy"), clock.sample())
        clock.advance(10)
        assertEquals(Long.MAX_VALUE, clock.sample().wallMillis)
    }

    @Test fun realPolicyCountsForegroundTimeAndSeparatesBackgroundSession() = runBlocking {
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val foundation = AdvertisingFoundation()
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val policy = InterstitialPolicy(Storage(), clock, InterstitialIntervalSource { 1_200_000L },
            ads, foundation.fullscreen, InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true })
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        clock.advance(60_000L)
        assertEquals(60_000L, requireNotNull(policy.snapshot()).activeMillis)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
        clock.advance(1_799_999L)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        assertEquals(1L, requireNotNull(policy.snapshot()).session)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
        clock.advance(1_800_000L)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        val snapshot = requireNotNull(policy.snapshot())
        assertEquals(2L, snapshot.session)
        assertEquals(60_000L, snapshot.activeMillis)
        assertFalse(snapshot.firstSession)
    }

    @Test fun dayRolloverUsesTheSameElapsedAndWallTimeline() = runBlocking {
        val day = 86_400_000L
        val clock = DebugInterstitialClock({ 0L }, day * 20 + day - 1)
        val foundation = AdvertisingFoundation()
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val policy = InterstitialPolicy(Storage(), clock, InterstitialIntervalSource { 1_200_000L },
            ads, foundation.fullscreen, InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true })
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        assertEquals(20L, requireNotNull(policy.snapshot()).utcDay)
        clock.advance(1)
        assertEquals(21L, requireNotNull(policy.snapshot()).utcDay)
        assertEquals(1L, requireNotNull(policy.snapshot()).activeMillis)
    }

    @Test fun fullscreenTimeDoesNotCountAsActiveUsage() = runBlocking {
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val foundation = AdvertisingFoundation()
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val policy = InterstitialPolicy(Storage(), clock, InterstitialIntervalSource { 1_200_000L },
            ads, foundation.fullscreen, InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true })
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        clock.advance(60_000L)
        assertEquals(PolicyDecision.Eligible, policy.fullscreenChanged("test-presentation", true))
        clock.advance(60_000L)
        assertEquals(PolicyDecision.Eligible, policy.fullscreenChanged("test-presentation", false))
        clock.advance(60_000L)
        assertEquals(120_000L, requireNotNull(policy.snapshot()).activeMillis)
    }
}
