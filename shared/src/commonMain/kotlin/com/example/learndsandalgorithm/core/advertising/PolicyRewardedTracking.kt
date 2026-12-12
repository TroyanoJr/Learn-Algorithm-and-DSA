package com.example.learndsandalgorithm.core.advertising

/** A platform producer must persist the allocation and its association with all original IDs
 * before returning it. Null means definitively no allocation was made; ambiguity must throw. */
fun interface RewardedPolicySequenceProducer {
    suspend fun allocate(ids: RewardedIds): RewardedPolicySequence?
    /** Confirm durable ownership of this exact unresolved invoked sequence for later F recovery. */
    suspend fun retainForRecovery(ids: RewardedIds, sequence: RewardedPolicySequence, result: PresentationTerminal): Boolean = false
}

/** A durable implementation records the exact verified fact before policy verification and
 * removes it only after policy acknowledgement. Both operations must be idempotent. */
interface DurableRewardedPolicySequenceProducer : RewardedPolicySequenceProducer {
    suspend fun recordResolution(ids: RewardedIds, sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean
    suspend fun acknowledgeResolution(ids: RewardedIds, sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean
}

/** Platform-provided durable protection when policy tracking is unavailable. A true result must
 * survive process death and keep interstitials blocked until a verified safe recovery. Resolution
 * methods must durably retain the exact IDs and fact before returning and be safe to retry after
 * an ambiguous failure; they never invent a terminal or never-invoked fact. */
interface DurableInterstitialSuppression {
    suspend fun begin(ids: RewardedIds): Boolean
    suspend fun neverInvoked(ids: RewardedIds)
    suspend fun terminal(ids: RewardedIds, result: PresentationTerminal)
}

/** Process-owned adapter between the existing Rewarded coordinator and interstitial policy.
 * The coordinator serializes its calls. This adapter never creates or changes RewardEvidence. */
class PolicyRewardedTracking(
    private val policy: InterstitialPolicy,
    private val producer: RewardedPolicySequenceProducer,
    private val suppression: DurableInterstitialSuppression? = null
) : RewardedTrackingBoundary {
    internal fun ownsProducer(candidate: RewardedPolicySequenceProducer): Boolean = producer === candidate
    private data class Active(val ids: RewardedIds, val sequence: RewardedPolicySequence?, val tracked: Boolean, val suppressed: Boolean,
        var suppressionResolved: Boolean = false, var terminalFact: PresentationTerminal? = null,
        val invalidAssociation: Boolean = false)
    private var active: Active? = null
    private var lastTerminal: Pair<RewardedIds, PresentationTerminal>? = null

    /** The process owner serializes recovery against live operations. Unknown facts remain pending. */
    internal suspend fun recoverDurable(): Boolean {
        if (active != null) return false
        val journal = producer as? DurableRewardedSequences ?: return true

        val producerRead = journal.readCutoverSnapshot()
        if (producerRead !is ProducerCutoverRead.Present) return false

        val policyRead = policy.readCutoverSnapshot()
        if (policyRead !is PolicyCutoverRead.Present) return false

        val stored = producerRead.snapshot
        val accounting = policyRead.snapshot

        if (accounting.legacyRewardUnresolved) return false

        val pending = stored.pending
        if (pending == null) {
            return accounting.pendingReward == null &&
                accounting.rewardWatermark == stored.watermark
        }

        val fact = pending.fact ?: return false

        if (stored.watermark == Long.MAX_VALUE ||
            pending.sequence.number != stored.watermark + 1L)
            return false

        if (accounting.rewardWatermark == stored.watermark) {
            val policyPending = accounting.pendingReward
            if (policyPending == null) {
                if (pending.earnedObserved || (fact != RewardedSequenceFact.NEVER_INVOKED && fact != RewardedSequenceFact.PREVIOUS_PROCESS_ENDED))
                    return false
            } else if (policyPending != pending.sequence) {
                return false
            }
        } else if (
            accounting.rewardWatermark != pending.sequence.number ||
            accounting.pendingReward != null
        ) {
            return false
        }

        when (journal.recoverRecorded(policy)) {
            PolicyRecordResult.COUNTED,
            PolicyRecordResult.DUPLICATE -> Unit
            else -> return false
        }

        val recoveredProducer = journal.readCutoverSnapshot()
        val recoveredPolicy = policy.readCutoverSnapshot()

        if (recoveredProducer !is ProducerCutoverRead.Present ||
            recoveredPolicy !is PolicyCutoverRead.Present)
            return false

        val finalProducer = recoveredProducer.snapshot
        val finalPolicy = recoveredPolicy.snapshot
        val acknowledged = finalProducer.lastAcknowledged

        return finalProducer.pending == null &&
            finalPolicy.pendingReward == null &&
            !finalPolicy.legacyRewardUnresolved &&
            finalProducer.watermark == pending.sequence.number &&
            finalPolicy.rewardWatermark == pending.sequence.number &&
            acknowledged?.sequence == pending.sequence &&
            acknowledged.ids == pending.ids &&
            acknowledged.fact == fact
    }

    override suspend fun beforeInvocation(ids: RewardedIds): Boolean {
        if (active != null) return false
        val sequence = producer.allocate(ids)
        if (sequence != null && sequence.presentationId != ids.presentationId) {
            // Keep the exact mismatch for producer recovery; never resolve another presentation.
            active = Active(ids, sequence, tracked = false, suppressed = false, invalidAssociation = true)
            return false
        }
        active = Active(ids, sequence, tracked = false, suppressed = false)
        if (sequence != null) {
            when (policy.rewardedPresentationStarted(sequence)) {
                PolicyRecordResult.COUNTED -> {
                    active = Active(ids, sequence, tracked = true, suppressed = false)
                    return true
                }
                PolicyRecordResult.DUPLICATE -> return false
                else -> Unit
            }
        }
        if (suppression?.begin(ids) == true) {
            active = Active(ids, sequence, tracked = false, suppressed = true)
            return true
        }
        return false
    }

    override suspend fun neverInvoked(ids: RewardedIds) {
        val current = active ?: return
        check(current.ids == ids) { "Rewarded tracking identity changed" }
        check(!current.invalidAssociation) { "Rewarded sequence association requires producer recovery" }
        check(current.terminalFact == null) { "Invoked presentation cannot be abandoned" }
        if (current.suppressed && !current.suppressionResolved) {
            checkNotNull(suppression).neverInvoked(ids)
            current.suppressionResolved = true
        }
        if (current.sequence != null) {
            if (producer is DurableRewardedPolicySequenceProducer)
                check(producer.recordResolution(ids, current.sequence, RewardedSequenceFact.NEVER_INVOKED)) { "Rewarded fact not durable" }
            val result = policy.resolveRewardedSequence(current.sequence, RewardedSequenceFact.NEVER_INVOKED)
            check(result == PolicyRecordResult.COUNTED || result == PolicyRecordResult.DUPLICATE) { "Rewarded sequence unresolved" }
            if (producer is DurableRewardedPolicySequenceProducer)
                check(producer.acknowledgeResolution(ids, current.sequence, RewardedSequenceFact.NEVER_INVOKED)) { "Rewarded acknowledgement unresolved" }
        }
        active = null
    }

    override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) {
        if (lastTerminal == (ids to result)) return
        val current = checkNotNull(active) { "Rewarded tracking not found" }
        check(current.ids == ids) { "Rewarded tracking identity changed" }
        check(current.terminalFact == null || current.terminalFact == result) { "Rewarded terminal fact changed" }
        current.terminalFact = result
        if (current.suppressed && !current.suppressionResolved) {
            checkNotNull(suppression).terminal(ids, result)
            current.suppressionResolved = true
        }
        if (current.tracked) {
            val fact = if (result == PresentationTerminal.DISMISSED) RewardedSequenceFact.DISMISSED else RewardedSequenceFact.TERMINAL_FAILURE
            val sequence = checkNotNull(current.sequence)
            if (producer is DurableRewardedPolicySequenceProducer)
                check(producer.recordResolution(ids, sequence, fact)) { "Rewarded fact not durable" }
            val recorded = policy.resolveRewardedSequence(sequence, fact)
            check(recorded == PolicyRecordResult.COUNTED || recorded == PolicyRecordResult.DUPLICATE) { "Rewarded terminal unresolved" }
            if (producer is DurableRewardedPolicySequenceProducer)
                check(producer.acknowledgeResolution(ids, sequence, fact)) { "Rewarded acknowledgement unresolved" }
        }
        if (!current.tracked && current.sequence != null)
            check(producer.retainForRecovery(ids, current.sequence, result)) { "Rewarded sequence recovery ownership unresolved" }
        lastTerminal = ids to result
        active = null
    }
}
