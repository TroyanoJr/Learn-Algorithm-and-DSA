package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.CancellationException

/** Reconciles already-authorized cutover records; this class does not establish provenance. */
class AdvertisingCutoverReconciliation(
    private val policy: InterstitialPolicy,
    private val practice: DurablePracticeCompletions,
    private val practiceBridge: PracticeCompletionBridge,
    private val rewarded: DurableRewardedSequences,
    private val interstitial: DurableInterstitialSequences,
    // Must recover recorded earned callbacks, including V4 history, as well as policy
    // sequence state and repository reservations; false keeps commercial admission closed.
    private val recoverRewarded: suspend () -> Boolean
) {
    /** Only explicitly identified missing prerequisites may be retried by the startup owner. */
    var retryablePrerequisite: Boolean = false
        private set
    fun allProducerRecordsMissing(): Boolean =
        practice.readCutoverSnapshot() is ProducerCutoverRead.Missing &&
            rewarded.readCutoverSnapshot() is ProducerCutoverRead.Missing &&
            interstitial.readCutoverSnapshot() is ProducerCutoverRead.Missing

    /** Missing journals may be initialized only after the caller verifies cutover provenance. */
    fun canUsePracticeBaseline(baseline: Long, allowMissing: Boolean): Boolean = when (val read = practice.readCutoverSnapshot()) {
        ProducerCutoverRead.Missing -> allowMissing
        ProducerCutoverRead.Invalid -> false
        is ProducerCutoverRead.Present -> !read.snapshot.legacy &&
            (read.snapshot.watermark == baseline || (baseline > 0 && read.snapshot.watermark == baseline - 1 &&
                read.snapshot.pendingSequence?.number == baseline))
    }

    fun canUseRewardedBaseline(baseline: Long, allowMissing: Boolean): Boolean = when (val read = rewarded.readCutoverSnapshot()) {
        ProducerCutoverRead.Missing -> allowMissing
        ProducerCutoverRead.Invalid -> false
        is ProducerCutoverRead.Present -> read.snapshot.watermark == baseline ||
            (baseline > 0 && read.snapshot.watermark == baseline - 1 && read.snapshot.pending?.sequence?.number == baseline)
    }

    fun canUseInterstitialBaseline(baseline: Long, allowMissing: Boolean): Boolean = when (val read = interstitial.readCutoverSnapshot()) {
        ProducerCutoverRead.Missing -> allowMissing
        ProducerCutoverRead.Invalid -> false
        is ProducerCutoverRead.Present -> read.snapshot.watermark == baseline ||
            (baseline > 0 && read.snapshot.watermark == baseline - 1 && read.snapshot.pending?.sequence?.number == baseline)
    }

    fun ensurePracticeBaseline(baseline: Long, allowMissing: Boolean): Boolean = when (practice.readCutoverSnapshot()) {
        ProducerCutoverRead.Missing -> allowMissing && practice.initializeCleanBaseline(baseline)
        ProducerCutoverRead.Invalid -> false
        is ProducerCutoverRead.Present -> canUsePracticeBaseline(baseline, false)
    }
    fun ensureRewardedBaseline(baseline: Long, allowMissing: Boolean): Boolean = when (rewarded.readCutoverSnapshot()) {
        ProducerCutoverRead.Missing -> allowMissing && rewarded.initializeCleanBaseline(baseline)
        ProducerCutoverRead.Invalid -> false
        is ProducerCutoverRead.Present -> canUseRewardedBaseline(baseline, false)
    }
    fun ensureInterstitialBaseline(baseline: Long, allowMissing: Boolean): Boolean = when (interstitial.readCutoverSnapshot()) {
        ProducerCutoverRead.Missing -> allowMissing && interstitial.initializeCleanBaseline(baseline)
        ProducerCutoverRead.Invalid -> false
        is ProducerCutoverRead.Present -> canUseInterstitialBaseline(baseline, false)
    }

    /** Call only from the process startup owner, before live advertising operations are admitted. */
    suspend fun reconcile(): Boolean {
        retryablePrerequisite = false
        return try {
        val initialPolicy = (policy.readCutoverSnapshot() as? PolicyCutoverRead.Present)?.snapshot ?: return false
        val clockResult = policy.recoverClockIfNeeded()
        if (clockResult != PolicyDecision.Eligible) {
            retryablePrerequisite = clockResult == PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN)
            return false
        }
        if (!practice.recoverPreviousAttempt() || !interstitial.recordPreviousProcessEnded(initialPolicy) || !rewarded.recordPreviousProcessEnded()) return false
        val initialPractice = (practice.readCutoverSnapshot() as? ProducerCutoverRead.Present)?.snapshot ?: return false
        val initialRewarded = (rewarded.readCutoverSnapshot() as? ProducerCutoverRead.Present)?.snapshot ?: return false
        val initialInterstitial = (interstitial.readCutoverSnapshot() as? ProducerCutoverRead.Present)?.snapshot ?: return false
        if (initialPolicy.legacyRewardUnresolved || initialPolicy.legacyPresentationUnresolved ||
            initialPractice.legacy || initialPractice.issuedUnbound || initialPractice.activeAttemptId != null ||
            initialPractice.watermark == Long.MAX_VALUE || initialRewarded.watermark == Long.MAX_VALUE ||
            initialInterstitial.watermark == Long.MAX_VALUE) return false

        if (initialPractice.pendingCompletion == null) {
            if (initialPractice.watermark != initialPolicy.practiceWatermark) return false
        } else if (initialPractice.watermark != initialPolicy.practiceWatermark &&
            (initialPractice.pendingSequence?.number != initialPolicy.practiceWatermark ||
                initialPractice.watermark + 1 != initialPolicy.practiceWatermark)) return false

        val rewardPending = initialRewarded.pending
        if (rewardPending == null) {
            if (initialPolicy.pendingReward != null || initialPolicy.rewardWatermark != initialRewarded.watermark) return false
        } else {
            if (rewardPending.fact == null || rewardPending.sequence.number != initialRewarded.watermark + 1) return false
            if (initialPolicy.rewardWatermark == initialRewarded.watermark) {
                if (initialPolicy.pendingReward != rewardPending.sequence &&
                    !(initialPolicy.pendingReward == null && !rewardPending.earnedObserved &&
                        rewardPending.fact in setOf(RewardedSequenceFact.NEVER_INVOKED, RewardedSequenceFact.PREVIOUS_PROCESS_ENDED))) return false
            } else if (initialPolicy.rewardWatermark != rewardPending.sequence.number || initialPolicy.pendingReward != null) return false
        }
        val interstitialPending = initialInterstitial.pending
        if (interstitialPending == null) {
            if (initialPolicy.pendingPresentationId != null || initialPolicy.interstitialWatermark != initialInterstitial.watermark) return false
        } else {
            if (interstitialPending.fact !in setOf("ABANDONED", "NEVER_INVOKED", "TERMINAL", "PROCESS_ENDED") ||
                interstitialPending.sequence.number != initialInterstitial.watermark + 1) return false
            if (initialPolicy.pendingPresentationId != null) {
                if (initialPolicy.pendingPresentationId != interstitialPending.sequence.presentationId ||
                    initialPolicy.pendingPresentationSequence != interstitialPending.sequence.number ||
                    initialPolicy.interstitialWatermark != interstitialPending.sequence.number) return false
            } else if (initialPolicy.interstitialWatermark != interstitialPending.sequence.number &&
                !(interstitialPending.fact in setOf("ABANDONED", "NEVER_INVOKED") &&
                    initialPolicy.interstitialWatermark == initialInterstitial.watermark)) return false
        }

        if (initialPractice.pendingCompletion != null) {
            val sequence = initialPractice.pendingSequence
            if (sequence != null && sequence.number != initialPolicy.practiceWatermark &&
                (initialPolicy.practiceWatermark == Long.MAX_VALUE || sequence.number != initialPolicy.practiceWatermark + 1)) return false
            val result = practiceBridge.deliverOldest(recovery = true)
            if (result == PolicyRecordResult.UNCONFIRMED) retryablePrerequisite = true
            if (result !in setOf(PolicyRecordResult.COUNTED, PolicyRecordResult.DUPLICATE, PolicyRecordResult.COOLDOWN)) return false
        } else if (initialPractice.watermark != initialPolicy.practiceWatermark) return false

        if (!recoverRewarded()) return false
        val afterReward = (policy.readCutoverSnapshot() as? PolicyCutoverRead.Present)?.snapshot ?: return false
        val rewardedState = (rewarded.readCutoverSnapshot() as? ProducerCutoverRead.Present)?.snapshot ?: return false
        if (rewardedState.pending != null || rewardedState.issuedUnbound || afterReward.pendingReward != null ||
            afterReward.legacyRewardUnresolved || rewardedState.watermark != afterReward.rewardWatermark) return false

        val pending = initialInterstitial.pending
        if (pending != null) {
            if (pending.fact !in setOf("ABANDONED", "NEVER_INVOKED", "TERMINAL", "PROCESS_ENDED")) return false
            val current = (policy.readCutoverSnapshot() as? PolicyCutoverRead.Present)?.snapshot ?: return false
            if (current.pendingPresentationId != null &&
                (current.pendingPresentationId != pending.sequence.presentationId ||
                    current.pendingPresentationSequence != pending.sequence.number)) return false
            val result = interstitial.recoverRecorded(policy)
            if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE) return false
        }

        val finalPolicy = (policy.readCutoverSnapshot() as? PolicyCutoverRead.Present)?.snapshot ?: return false
        val finalPractice = (practice.readCutoverSnapshot() as? ProducerCutoverRead.Present)?.snapshot ?: return false
        val finalInterstitial = (interstitial.readCutoverSnapshot() as? ProducerCutoverRead.Present)?.snapshot ?: return false
        finalPractice.pendingCompletion == null && !finalPractice.issuedUnbound && finalPractice.activeAttemptId == null &&
            finalPractice.watermark == finalPolicy.practiceWatermark && finalInterstitial.pending == null &&
            finalPolicy.pendingPresentationId == null && !finalPolicy.legacyPresentationUnresolved &&
            finalInterstitial.watermark == finalPolicy.interstitialWatermark
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { false }
    }
}
