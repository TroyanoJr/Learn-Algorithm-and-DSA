package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AdvertisingStartupCutoverIntegrationTest {
    private class Marker : AdvertisingCutoverPlanStorage {
        var record: String? = null
        var failOn: String? = null
        override fun read(): AdvertisingCutoverStorage.ReadResult = record?.let {
            AdvertisingCutoverStorage.ReadResult.Present(it)
        } ?: AdvertisingCutoverStorage.ReadResult.Missing
        override fun write(record: String): Boolean {
            this.record = record
            return failOn?.let { !record.contains("\"stage\":\"$it\"") } ?: true
        }
    }
    private class PracticeStorage : PracticeCompletionStorage {
        var record: String? = null
        override fun read(): String? = record
        override fun write(record: String) { this.record = record }
    }
    private class RewardStorage : RewardedSequenceStorage {
        var record: String? = null
        override fun read(): String? = record
        override fun write(record: String) { this.record = record }
    }
    private class InterstitialStorage : InterstitialSequenceStorage {
        var record: String? = null
        override fun read(): String? = record
        override fun write(record: String) { this.record = record }
    }
    private class PolicyStorage : InterstitialPolicyStorage {
        var record: String? = null
        override fun read(): String? = record
        override fun write(record: String) { this.record = record }
    }
    private class Fixture {
        val marker = Marker()
        val practiceStorage = PracticeStorage()
        val rewardStorage = RewardStorage()
        val interstitialStorage = InterstitialStorage()
        val policyStorage = PolicyStorage()
        val practice = DurablePracticeCompletions(practiceStorage, object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = false
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = false
            override fun authorizationCurrent(candidate: PracticeCompletion) = false
        }) { "0123456789abcdef0123456789abcdef" }
        val reward = DurableRewardedSequences(rewardStorage) { "0123456789abcdef0123456789abcdef" }
        val interstitial = DurableInterstitialSequences(interstitialStorage) { "0123456789abcdef0123456789abcdef" }
        val foundation = AdvertisingFoundation()
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { PolicyTime(1_000, 1_000, "boot") },
            InterstitialIntervalSource { 1_200_000L }, foundation.coordinator, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(false, false, false) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true },
            practiceSequenceAuthority = practice, rewardedSequenceAuthority = reward,
            interstitialSequenceAuthority = interstitial)
        val bridge = PracticeCompletionBridge(policy, practice)
        val reconciliation = AdvertisingCutoverReconciliation(policy, practice, bridge, reward, interstitial) { true }
        val plan = AdvertisingCutoverPlan(planId = "0123456789abcdef0123456789abcdef",
            source = AdvertisingCutoverSource.VERIFIED_FRESH_INSTALL, practiceBaseline = 0,
            rewardedBaseline = 0, interstitialBaseline = 0, policyFingerprint = null)
        val provenance = object : AdvertisingCutoverProvenance {
            override suspend fun newVerifiedPlan() = plan
            override suspend fun verifies(plan: AdvertisingCutoverPlan) = plan.planId == this@Fixture.plan.planId &&
                (plan.source != AdvertisingCutoverSource.VERIFIED_LEGACY_POLICY || plan.policyFingerprint == "a".repeat(64))
        }
        fun coordinator(admission: AdvertisingStartupAdmission) =
            AdvertisingStartupCoordinator(marker, provenance, policy, reconciliation, admission)
    }

    @Test fun authorizedCleanInitializationAndCompletedRestart(): Unit = runBlocking {
        val f = Fixture()
        val first = AdvertisingStartupAdmission()
        assertTrue(f.coordinator(first).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, first.state())
        val restart = AdvertisingStartupAdmission()
        assertTrue(f.coordinator(restart).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, restart.state())
    }

    @Test fun explicitDebugAuthorizationRequiresEmptyRecordsAndSurvivesRestart(): Unit = runBlocking {
        val f = Fixture()
        val authorization = Marker()
        val source = DebugFreshCutoverProvenance(authorization, f.marker, f.policy, f.reconciliation) {
            "0123456789abcdef0123456789abcdef"
        }
        assertTrue(source.authorizeExplicitly())
        val plan = requireNotNull(source.newVerifiedPlan())
        assertEquals(AdvertisingCutoverSource.EXPLICIT_DEBUG_CLEAN, plan.source)
        assertTrue(source.verifies(plan))
        val restarted = DebugFreshCutoverProvenance(authorization, f.marker, f.policy, f.reconciliation) { error("no new ID") }
        assertTrue(restarted.verifies(plan))
        assertEquals(plan, restarted.newVerifiedPlan())
        val admission = AdvertisingStartupAdmission()
        assertTrue(AdvertisingStartupCoordinator(f.marker, source, f.policy, f.reconciliation, admission).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, admission.state())
        val restartAdmission = AdvertisingStartupAdmission()
        assertTrue(AdvertisingStartupCoordinator(f.marker, restarted, f.policy, f.reconciliation, restartAdmission).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, restartAdmission.state())
        val conflicting = Fixture()
        conflicting.practiceStorage.record = "ambiguous historical data"
        val rejected = DebugFreshCutoverProvenance(Marker(), conflicting.marker, conflicting.policy, conflicting.reconciliation) {
            "0123456789abcdef0123456789abcdef"
        }
        assertFalse(rejected.authorizeExplicitly())
        assertEquals("ambiguous historical data", conflicting.practiceStorage.record)
    }

    @Test fun interruptedStagesResumeFromDurableRecords(): Unit = runBlocking {
        for (stage in listOf("PLANNED", "PRACTICE_INITIALIZED", "REWARDED_INITIALIZED", "INTERSTITIAL_INITIALIZED", "COMPLETED")) {
            val f = Fixture()
            f.marker.failOn = stage
            val first = AdvertisingStartupAdmission()
            assertFalse(f.coordinator(first).initialize())
            f.marker.failOn = null
            val restart = AdvertisingStartupAdmission()
            assertTrue("restart after $stage", f.coordinator(restart).initialize())
            assertEquals(AdvertisingStartupAdmission.State.READY, restart.state())
        }
    }

    @Test fun explicitAuthorizationNeverOverwritesAnyExistingAdvertisingRecord(): Unit = runBlocking {
        for (recordKind in listOf("policy", "practice", "reward", "interstitial", "marker", "authorization")) {
            val f = Fixture()
            val authorization = Marker()
            when (recordKind) {
                "policy" -> f.policyStorage.record = "prior"
                "practice" -> f.practiceStorage.record = "prior"
                "reward" -> f.rewardStorage.record = "prior"
                "interstitial" -> f.interstitialStorage.record = "prior"
                "marker" -> f.marker.record = "prior"
                else -> authorization.record = "prior"
            }
            val source = DebugFreshCutoverProvenance(authorization, f.marker, f.policy, f.reconciliation) {
                "0123456789abcdef0123456789abcdef"
            }
            assertFalse(recordKind, source.authorizeExplicitly())
            val preserved = when (recordKind) {
                "policy" -> f.policyStorage.record
                "practice" -> f.practiceStorage.record
                "reward" -> f.rewardStorage.record
                "interstitial" -> f.interstitialStorage.record
                "marker" -> f.marker.record
                else -> authorization.record
            }
            assertEquals(recordKind, "prior", preserved)
        }
    }

    @Test fun completedMarkerWithMissingProducerBlocks(): Unit = runBlocking {
        for (missing in listOf("policy", "practice", "reward", "interstitial")) {
            val f = Fixture()
            assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
            when (missing) {
                "policy" -> f.policyStorage.record = null
                "practice" -> f.practiceStorage.record = null
                "reward" -> f.rewardStorage.record = null
                else -> f.interstitialStorage.record = null
            }
            val restart = AdvertisingStartupAdmission()
            assertFalse(missing, f.coordinator(restart).initialize())
            assertEquals(AdvertisingStartupAdmission.State.BLOCKED, restart.state())
        }
    }

    @Test fun independentlyVerifiedCompatibleLegacyRecordsArePreserved(): Unit = runBlocking {
        val f = Fixture()
        assertTrue(f.policy.initializeVerifiedFreshCutover())
        assertTrue(f.practice.initializeCleanBaseline(0))
        assertTrue(f.reward.initializeCleanBaseline(0))
        assertTrue(f.interstitial.initializeCleanBaseline(0))
        val originalPractice = f.practiceStorage.record
        val legacy = f.plan.copy(source = AdvertisingCutoverSource.VERIFIED_LEGACY_POLICY,
            policyFingerprint = "a".repeat(64))
        assertTrue(f.marker.write(AdvertisingCutoverPlanCodec.encode(legacy)))
        val admission = AdvertisingStartupAdmission()
        assertTrue(f.coordinator(admission).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, admission.state())
        assertEquals(originalPractice, f.practiceStorage.record)
    }
}
