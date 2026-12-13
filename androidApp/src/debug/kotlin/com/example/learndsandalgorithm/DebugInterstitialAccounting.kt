package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import java.util.UUID

/** Each instance owns exactly one in-memory record; no platform preferences are used. */
internal class DebugAdvertisingRecord : InterstitialPolicyStorage, InterstitialSequenceStorage, PracticeCompletionStorage {
    override val coordinationKey: Any = this
    private var value: String? = null
    @Synchronized override fun read(): String? = value
    @Synchronized override fun write(record: String) { value = record }
}

/** Isolated accounting uses the same policy and ordered producers as the application graph. */
internal class DebugInterstitialAccounting(
    clock: InterstitialClock,
    advertising: AdvertisingCoordinator,
    gate: FullscreenGate,
    readiness: InterstitialReadinessSource,
    questions: PolicyQuestionValidator,
    lessons: PolicyLessonValidator,
    practiceVerifier: PracticeEvidenceVerifier,
    intervals: InterstitialIntervalSource = RandomInterstitialIntervalSource,
    newNamespace: () -> String = { UUID.randomUUID().toString().replace("-", "") }
) {
    internal val policyRecord = DebugAdvertisingRecord()
    internal val interstitialRecord = DebugAdvertisingRecord()
    internal val practiceRecord = DebugAdvertisingRecord()
    private val rewardedEvidence = DebugRewardedPolicyEvidence()
    val interstitialSequences = DurableInterstitialSequences(interstitialRecord, newNamespace = newNamespace)
    val practiceJournal = DurablePracticeCompletions(practiceRecord, practiceVerifier, newNamespace = newNamespace)
    val policy = InterstitialPolicy(policyRecord, clock, intervals, advertising, gate, readiness, questions, lessons,
        recoveryAuthority = AccountingRecoveryAuthority { subject, id, proof ->
            rewardedEvidence.verifies(subject, id, proof) || interstitialSequences.verifies(subject, id, proof)
        }, practiceSequenceAuthority = practiceJournal,
        interstitialSequenceAuthority = interstitialSequences)
    val rewardedTracking = DebugRewardedPolicyTracking(policy, rewardedEvidence)
}
