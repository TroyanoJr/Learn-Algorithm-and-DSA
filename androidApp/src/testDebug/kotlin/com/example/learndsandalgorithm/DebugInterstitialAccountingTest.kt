package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.CompletionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DebugInterstitialAccountingTest {
    private val verifier = object : AtomicPracticeEvidenceVerifier {
        override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
        override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
        override fun authorizationCurrent(candidate: PracticeCompletion) = false
        override fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit) = false
    }

    @Test fun isolatedPolicyKeepsRealSessionAndUtcDayLimits() = runBlocking {
        val day = 86_400_000L
        val clock = DebugInterstitialClock({ 0L }, day * 20_000)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L }, { "0123456789abcdef0123456789abcdef" })
        val policy = accounting.policy
        suspend fun opportunity(n: Int): InterstitialTransitionHandle {
            clock.advance(1_200_000L)
            assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-$n-a", 0)))
            assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-$n-b", 0)))
            return requireNotNull(policy.openTransition(InterstitialTransition("transition-$n", TransitionKind.LESSON_CONTINUE, "lesson-$n-b")))
        }
        suspend fun present(n: Int) {
            val handle = opportunity(n)
            assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(handle))
            val sequence = requireNotNull(accounting.interstitialSequences.allocate("lesson-$n-b"))
            val committed = policy.commit(handle, sequence) as InterstitialCommitResult.Committed
            assertTrue(accounting.interstitialSequences.prepareInvocation(sequence))
            assertTrue(accounting.interstitialSequences.recordTerminal(sequence))
            assertEquals(PolicyDecision.Eligible, policy.presentationTerminated(committed.permit))
            assertTrue(accounting.interstitialSequences.acknowledge(sequence))
        }
        policy.foregroundChanged(true)
        clock.advance(1_200_000L)
        policy.foregroundChanged(false)
        clock.advance(1_800_000L)
        policy.foregroundChanged(true)
        repeat(3) { present(it + 1) }
        val sessionBlocked = opportunity(4)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.SESSION_LIMIT), policy.evaluateSequenced(sessionBlocked))
        policy.closeTransition(sessionBlocked)
        policy.foregroundChanged(false)
        clock.advance(1_800_000L)
        policy.foregroundChanged(true)
        present(5); present(6)
        val dailyBlocked = opportunity(7)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.DAILY_LIMIT), policy.evaluateSequenced(dailyBlocked))
        policy.closeTransition(dailyBlocked)
        val before = requireNotNull(policy.snapshot())
        assertEquals(5, before.dailyCount)
        assertEquals(2, before.sessionCount)
        clock.advance(day - clock.sample().wallMillis % day)
        val rolled = requireNotNull(policy.snapshot())
        assertEquals(0, rolled.dailyCount)
        assertEquals(2, rolled.sessionCount)
        val next = opportunity(8)
        assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(next))
    }

    @Test fun isolatedPolicyUsesCurrentConsentEntitlementReadinessAndSharedGate() = runBlocking {
        val clock = DebugInterstitialClock({ 0L }, 86_400_000L * 20_000)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        var entitlement = CommercialEntitlement.VERIFIED_NON_PREMIUM
        var readiness = InterstitialReadiness(true, true, true)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { entitlement }, foundation.fullscreen, foundation.requestPermission)
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { readiness }, PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L })
        val policy = accounting.policy
        policy.foregroundChanged(true); clock.advance(1_200_000L); policy.foregroundChanged(false)
        clock.advance(1_800_000L); policy.foregroundChanged(true)
        policy.lessonCompleted(CompletionResult.Completed("lesson-a", 0))
        policy.lessonCompleted(CompletionResult.Completed("lesson-b", 0))
        assertEquals(PolicyDecision.Eligible, policy.diagnose())
        entitlement = CommercialEntitlement.VERIFIED_PREMIUM
        assertEquals(PolicyDecision.Blocked(PolicyBlock.ENTITLEMENT_UNVERIFIED), policy.diagnose())
        entitlement = CommercialEntitlement.UNKNOWN
        assertEquals(PolicyDecision.Blocked(PolicyBlock.ENTITLEMENT_UNVERIFIED), policy.diagnose())
        entitlement = CommercialEntitlement.VERIFIED_NON_PREMIUM
        foundation.requestPermission.update(AdvertisingConsent.DENIED)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.CONSENT_UNAVAILABLE), policy.diagnose())
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        readiness = InterstitialReadiness(false, true, true)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.SDK_UNAVAILABLE), policy.diagnose())
        readiness = InterstitialReadiness(true, false, true)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.HOST_UNAVAILABLE), policy.diagnose())
        readiness = InterstitialReadiness(true, true, false)
        assertEquals(PolicyDecision.Blocked(PolicyBlock.AD_UNAVAILABLE), policy.diagnose())
        readiness = InterstitialReadiness(true, true, true)
        val token = requireNotNull(foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.FULLSCREEN_BUSY), policy.diagnose())
        assertTrue(foundation.fullscreen.release(token))
        assertEquals(PolicyDecision.Eligible, policy.diagnose())
        assertNull(accounting.interstitialRecord.read())
        assertNull(accounting.practiceRecord.read())
    }

    @Test fun policyAndOrderedProducerUseOnlyTheirOwnRecords() = runBlocking {
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L }, { "0123456789abcdef0123456789abcdef" })
        val untouched = DebugAdvertisingRecord()
        val policy = accounting.policy
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        clock.advance(1_200_000L)
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-a", 0)))
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-b", 0)))
        val first = requireNotNull(policy.openTransition(InterstitialTransition("first", TransitionKind.LESSON_CONTINUE, "lesson-b")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.FIRST_SESSION), policy.evaluateSequenced(first))
        policy.closeTransition(first)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
        clock.advance(1_800_000L)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-c", 0)))
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("second", TransitionKind.LESSON_CONTINUE, "lesson-c")))
        assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(handle))
        val sequence = requireNotNull(accounting.interstitialSequences.allocate("lesson-c"))
        val result = policy.commit(handle, sequence)
        assertTrue(result is InterstitialCommitResult.Committed)
        val permit = (result as InterstitialCommitResult.Committed).permit
        assertTrue(accounting.interstitialSequences.prepareInvocation(sequence))
        assertTrue(accounting.interstitialSequences.recordTerminal(sequence))
        assertEquals(PolicyDecision.Eligible, policy.presentationTerminated(permit))
        assertTrue(accounting.interstitialSequences.acknowledge(sequence))
        assertEquals(1, requireNotNull(policy.snapshot()).sessionCount)
        assertNotNull(accounting.policyRecord.read())
        assertNotNull(accounting.interstitialRecord.read())
        assertNull(accounting.practiceRecord.read())
        assertNull(untouched.read())
    }

    @Test fun originalTestRewardedDismissalStartsRealPolicyCooldown() = runBlocking {
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L })
        val policy = accounting.policy
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        clock.advance(1_200_000L)
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-a", 0)))
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-b", 0)))
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(false))
        clock.advance(1_800_000L)
        assertEquals(PolicyDecision.Eligible, policy.foregroundChanged(true))
        val token = requireNotNull(foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        val ids = RewardedIds("test-session", "test-presentation", "test-event")
        assertTrue(accounting.rewardedTracking.beforeInvocation(ids))
        accounting.rewardedTracking.terminal(ids, PresentationTerminal.DISMISSED)
        assertTrue(foundation.fullscreen.release(token))
        assertEquals(1_200_000L, requireNotNull(policy.snapshot()).rewardedCooldownRemainingMillis)
        assertEquals(PolicyRecordResult.COUNTED, policy.lessonCompleted(CompletionResult.Completed("lesson-c", 0)))
        val handle = requireNotNull(policy.openTransition(InterstitialTransition("after-reward", TransitionKind.LESSON_CONTINUE, "lesson-c")))
        assertEquals(PolicyDecision.Blocked(PolicyBlock.REWARDED_COOLDOWN), policy.evaluateSequenced(handle))
        clock.advance(1_200_000L)
        assertEquals(PolicyDecision.Eligible, policy.evaluateSequenced(handle))
        assertEquals(0L, requireNotNull(policy.snapshot()).rewardedCooldownRemainingMillis)
        assertEquals(0, requireNotNull(policy.snapshot()).unresolvedRewarded)
    }

    @Test fun neverInvokedTestRewardUsesExactProofAfterTokenRelease() = runBlocking {
        val foundation = AdvertisingFoundation()
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L })
        accounting.policy.foregroundChanged(true)
        val ids = RewardedIds("test-session", "test-presentation", "test-event")
        val token = requireNotNull(foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        assertTrue(accounting.rewardedTracking.beforeInvocation(ids))
        try {
            accounting.rewardedTracking.neverInvoked(ids.copy(eventId = "other"))
            fail("Mismatched reward identity must not resolve tracking")
        } catch (_: IllegalStateException) { }
        assertEquals(1, requireNotNull(accounting.policy.snapshot()).unresolvedRewarded)
        assertTrue(foundation.fullscreen.release(token))
        accounting.rewardedTracking.neverInvoked(ids)
        assertEquals(0, requireNotNull(accounting.policy.snapshot()).unresolvedRewarded)
    }

    @Test fun definitiveTestFailureWaitsForExactFullscreenRelease() = runBlocking {
        val foundation = AdvertisingFoundation()
        val clock = DebugInterstitialClock({ 0L }, 1_700_000_000_000L)
        val ads = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
            AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            foundation.fullscreen, foundation.requestPermission)
        val accounting = DebugInterstitialAccounting(clock, ads, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(true, true, true) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true }, verifier,
            InterstitialIntervalSource { 1_200_000L })
        accounting.policy.foregroundChanged(true)
        val ids = RewardedIds("test-session", "test-presentation", "test-event")
        val token = requireNotNull(foundation.fullscreen.tryAcquire(FullscreenOperation.REWARDED))
        assertTrue(accounting.rewardedTracking.beforeInvocation(ids))
        try {
            accounting.rewardedTracking.terminal(ids, PresentationTerminal.FAILED)
            fail("Failure tracking cannot release fullscreen ownership")
        } catch (_: IllegalStateException) { }
        assertEquals(1, requireNotNull(accounting.policy.snapshot()).unresolvedRewarded)
        assertTrue(foundation.fullscreen.release(token))
        accounting.rewardedTracking.terminal(ids, PresentationTerminal.FAILED)
        val snapshot = requireNotNull(accounting.policy.snapshot())
        assertEquals(0, snapshot.unresolvedRewarded)
        assertEquals(0L, snapshot.rewardedCooldownRemainingMillis)
    }
}
