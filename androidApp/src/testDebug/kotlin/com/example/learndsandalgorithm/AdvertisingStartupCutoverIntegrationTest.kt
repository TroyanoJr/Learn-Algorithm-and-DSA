package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import org.junit.Assert.*
import org.junit.Test

class AdvertisingStartupCutoverIntegrationTest {
    @Test fun waitingLifecycleAndConcurrentRetriesPublishOnlyCoordinatedReadiness(): Unit = runBlocking {
        val f = Fixture()
        var lifecycle = LifecycleActivation.WAITING
        var replays = 0
        val admission = AdvertisingStartupAdmission()
        val startup = AdvertisingStartupCoordinator(f.marker, f.provenance, f.policy, f.reconciliation, admission,
            activateLifecycle = { lifecycle }, recoverEarnedEvidence = { replays++; true })
        assertFalse(startup.initialize())
        assertFalse(admission.readyState.value)
        lifecycle = LifecycleActivation.READY
        val a = async { startup.initialize() }
        val b = async { startup.initialize() }
        assertTrue(a.await())
        assertTrue(b.await())
        assertEquals(2, replays)
        assertTrue(admission.readyState.value)
        assertTrue(startup.initialize())
        assertEquals(2, replays)
        startup.observationLost()
        assertFalse(admission.readyState.value)
        assertFalse(admission.runIfReady { fail("Lost observation admitted advertising") })
        assertFalse(startup.initialize())
    }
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
        var processId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        val previousOwners = mutableSetOf<String>()
        var practiceVerified = false
        val processAuthority = object : AdvertisingProcessAuthority {
            override val currentIdentity get() = processId
            override fun verifiesPreviousOwner(identity: String) = identity != processId && identity in previousOwners
        }
        val practice = DurablePracticeCompletions(practiceStorage, object : PracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = practiceVerified
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = practiceVerified
            override fun authorizationCurrent(candidate: PracticeCompletion) = practiceVerified
        }, processAuthority) { "0123456789abcdef0123456789abcdef" }
        val reward = DurableRewardedSequences(rewardStorage, processAuthority) { "0123456789abcdef0123456789abcdef" }
        val interstitial = DurableInterstitialSequences(interstitialStorage, processAuthority) { "0123456789abcdef0123456789abcdef" }
        val foundation = AdvertisingFoundation()
        var now = PolicyTime(1_000, 1_000, "boot")
        var clockVerified = false
        val policy = InterstitialPolicy(policyStorage, InterstitialClock { now },
            InterstitialIntervalSource { 1_200_000L }, foundation.coordinator, foundation.fullscreen,
            InterstitialReadinessSource { InterstitialReadiness(false, false, false) },
            PolicyQuestionValidator { true }, PolicyLessonValidator { true },
            practiceSequenceAuthority = practice, rewardedSequenceAuthority = reward,
            interstitialSequenceAuthority = interstitial,
            clockRecoveryAuthority = PolicyClockRecoveryAuthority { _, _ -> clockVerified })
        val bridge = PracticeCompletionBridge(policy, practice)
        var rewardRecoveryAllowed = true
        var rewardRecoveryCalls = 0
        val reconciliation = AdvertisingCutoverReconciliation(policy, practice, bridge, reward, interstitial) {
            rewardRecoveryCalls++
            rewardRecoveryAllowed
        }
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

    @Test fun pendingPracticeIsRetriedOnlyAfterItsVerificationBecomesAvailable(): Unit = runBlocking {
        val f = Fixture()
        assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
        val id = requireNotNull(f.practice.next())
        val questions = (1..8).map { "q$it" }
        val tracker = f.practice.newTracker { it in questions }
        val owner = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        assertTrue(tracker.started(0, id, questions))
        f.practice.eventDelegate { it in questions }.started(id, questions)
        assertTrue(tracker.visible(0, id, owner))
        questions.forEach { assertTrue(tracker.answered(1, id, it, owner)) }
        assertTrue(tracker.completed(60_000, id, owner))
        val admission = AdvertisingStartupAdmission()
        val startup = f.coordinator(admission)
        assertFalse(startup.initialize())
        assertFalse(f.practice.noUnresolvedRecords())
        f.practiceVerified = true
        assertTrue(startup.initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, admission.state())
        assertTrue(f.practice.noUnresolvedRecords())
    }

    @Test fun unavailableClockCanRetryOnTheSameStartupOwner(): Unit = runBlocking {
        val f = Fixture()
        assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
        f.now = PolicyTime(12_000, 1_000, "boot")
        val admission = AdvertisingStartupAdmission()
        val startup = f.coordinator(admission)
        assertFalse(startup.initialize())
        assertEquals(AdvertisingStartupAdmission.State.BLOCKED, admission.state())
        f.clockVerified = true
        assertTrue(startup.initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, admission.state())
    }

    @Test fun earnedReplayIsCalledEvenWhenProducerRecordsBlockAdmission(): Unit = runBlocking {
        val f = Fixture()
        assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
        f.interstitialStorage.record = "invalid"
        var calls = 0
        val admission = AdvertisingStartupAdmission()
        val startup = AdvertisingStartupCoordinator(f.marker, f.provenance, f.policy, f.reconciliation, admission) {
            calls++; true
        }
        assertFalse(startup.initialize())
        assertEquals(1, calls)
        assertEquals(AdvertisingStartupAdmission.State.BLOCKED, admission.state())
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

    @Test fun rewardedV5BaselineSurvivesStartupAndIncompleteHistoryFailsClosed(): Unit = runBlocking {
        val f = Fixture()
        assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
        val record = requireNotNull(f.rewardStorage.record)
        assertTrue(record.contains("\"version\":5"))
        assertTrue(record.contains("\"history\":[]"))
        assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
        f.rewardStorage.record = record.replace(",\"history\":[]", "")
        assertFalse(f.coordinator(AdvertisingStartupAdmission()).initialize())
    }

    @Test fun activityRecreationCannotRecoverPracticeButVerifiedNewProcessCan(): Unit = runBlocking {
        val f = Fixture()
        assertTrue(f.coordinator(AdvertisingStartupAdmission()).initialize())
        val id = requireNotNull(f.practice.next())
        f.practice.eventDelegate { true }.started(id, (1..8).map { "q$it" })
        val sameProcess = AdvertisingStartupAdmission()
        assertFalse(f.coordinator(sameProcess).initialize())
        assertEquals(AdvertisingStartupAdmission.State.BLOCKED, sameProcess.state())
        assertNull(f.practice.next())
        f.previousOwners.add(f.processId)
        f.processId = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val newProcess = AdvertisingStartupAdmission()
        assertTrue(f.coordinator(newProcess).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, newProcess.state())
        assertNotNull(f.practice.next())
    }

    @Test fun unresolvedRewardRecoveryBlocksAdmissionUntilExactRecoverySucceeds(): Unit = runBlocking {
        val f = Fixture()
        f.rewardRecoveryAllowed = false
        val first = AdvertisingStartupAdmission()
        assertFalse(f.coordinator(first).initialize())
        assertEquals(AdvertisingStartupAdmission.State.BLOCKED, first.state())
        assertTrue(f.foundation.fullscreen.isAvailable())
        assertTrue(f.rewardRecoveryCalls > 0)
        f.rewardRecoveryAllowed = true
        val restarted = AdvertisingStartupAdmission()
        assertTrue(f.coordinator(restarted).initialize())
        assertEquals(AdvertisingStartupAdmission.State.READY, restarted.state())
        assertTrue(f.rewardRecoveryCalls >= 2)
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
