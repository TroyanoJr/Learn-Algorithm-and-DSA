package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*

/** Process-local proof of exact test-ad outcomes; it never attests commercial provenance. */
internal class DebugRewardedPolicyEvidence : AccountingRecoveryAuthority {
    private data class Entry(val ids: RewardedIds, val proof: AccountingRecoveryProof? = null)
    private val entries = mutableMapOf<String, Entry>()

    @Synchronized fun begin(ids: RewardedIds) {
        check(ids.presentationId !in entries)
        entries[ids.presentationId] = Entry(ids)
    }
    @Synchronized fun record(ids: RewardedIds, proof: AccountingRecoveryProof) {
        val prior = checkNotNull(entries[ids.presentationId])
        check(prior.ids == ids && (prior.proof == null || prior.proof == proof))
        entries[ids.presentationId] = prior.copy(proof = proof)
    }
    @Synchronized fun requireCurrent(ids: RewardedIds) {
        check(entries[ids.presentationId]?.ids == ids)
    }
    @Synchronized fun resolve(ids: RewardedIds) {
        check(entries[ids.presentationId]?.ids == ids)
        entries.remove(ids.presentationId)
    }
    @Synchronized override fun verifies(subject: AccountingRecoverySubject, presentationId: String,
        proof: AccountingRecoveryProof): Boolean = subject == AccountingRecoverySubject.REWARDED &&
        entries[presentationId]?.proof == proof
}

/** Only real invocation outcomes supplied by the Debug Rewarded owner are recorded here. */
internal class DebugRewardedPolicyTracking(
    private val policy: InterstitialPolicy,
    private val evidence: DebugRewardedPolicyEvidence
) : RewardedTrackingBoundary {
    override suspend fun beforeInvocation(ids: RewardedIds): Boolean {
        evidence.begin(ids)
        return policy.rewardedPresentationStarted(ids.presentationId) == PolicyRecordResult.COUNTED
    }

    override suspend fun neverInvoked(ids: RewardedIds) {
        evidence.record(ids, AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED)
        check(policy.rewardedNeverInvoked(ids.presentationId) == PolicyDecision.Eligible)
        evidence.resolve(ids)
    }

    override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) {
        evidence.requireCurrent(ids)
        if (result == PresentationTerminal.DISMISSED) {
            val recorded = policy.rewardedDismissed(RewardedDismissal(ids.presentationId))
            check(recorded == PolicyRecordResult.COUNTED || recorded == PolicyRecordResult.DUPLICATE)
        } else {
            evidence.record(ids, AccountingRecoveryProof.VERIFIED_REWARDED_FAILURE)
            check(policy.recoverRewarded(ids.presentationId, AccountingRecoveryProof.VERIFIED_REWARDED_FAILURE) == PolicyDecision.Eligible)
        }
        evidence.resolve(ids)
    }
}
