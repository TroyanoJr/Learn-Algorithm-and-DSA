package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class AdvertisingStartupCoordinatorTest {
    @Test fun missingMarkerWithHistoricalRecordsRemainsBlockedAndPreserved(): Unit = runBlocking {
        val policyStorage = object : InterstitialPolicyStorage {
            var record: String? = "historical-policy"
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val practiceStorage = object : PracticeCompletionStorage {
            var record: String? = "historical-practice"
            override fun read(): String? = record
            override fun write(record: String) { this.record = record }
        }
        val rewardStorage = object : RewardedSequenceStorage {
            override fun read(): String? = "historical-reward"
            override fun write(record: String) = error("unexpected write")
        }
        val interstitialStorage = object : InterstitialSequenceStorage {
            override fun read(): String? = "historical-interstitial"
            override fun write(record: String) = error("unexpected write")
        }
        val verifier = object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }
        val practice = DurablePracticeCompletions(practiceStorage, verifier) { "0123456789abcdef0123456789abcdef" }
        val reward = DurableRewardedSequences(rewardStorage) { "0123456789abcdef0123456789abcdef" }
        val interstitial = DurableInterstitialSequences(interstitialStorage) { "0123456789abcdef0123456789abcdef" }
        val foundation = AdvertisingFoundation()
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(1_000, 1_000, "boot") },
            InterstitialIntervalSource { 1_200_000 }, foundation.coordinator, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(false, false, false) },
            PolicyQuestionValidator { false }, PolicyLessonValidator { false })
        val bridge = PracticeCompletionBridge(policy, practice)
        val reconciliation = AdvertisingCutoverReconciliation(policy, practice, bridge, reward, interstitial) { false }
        val marker = object : AdvertisingCutoverPlanStorage {
            var writes = 0
            override fun read() = AdvertisingCutoverStorage.ReadResult.Missing
            override fun write(record: String): Boolean { writes++; return true }
        }
        val provenance = object : AdvertisingCutoverProvenance {
            override suspend fun newVerifiedPlan(): AdvertisingCutoverPlan? = null
            override suspend fun verifies(plan: AdvertisingCutoverPlan) = false
        }
        val admission = AdvertisingStartupAdmission()
        val startup = AdvertisingStartupCoordinator(marker, provenance, policy, reconciliation, admission)
        assertFalse(startup.initialize())
        assertEquals(AdvertisingStartupAdmission.State.BLOCKED, admission.state())
        assertEquals(0, marker.writes)
        assertEquals("historical-policy", policyStorage.record)
        assertEquals("historical-practice", practiceStorage.record)
    }
}
