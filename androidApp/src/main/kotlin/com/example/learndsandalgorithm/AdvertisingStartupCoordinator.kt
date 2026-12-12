package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Establishes the explicitly selected cutover provenance. Local commercial epochs
 * authorize initialization under a local-storage threat model, not OS installation attestation. */
internal interface AdvertisingCutoverProvenance {
    suspend fun newVerifiedPlan(): AdvertisingCutoverPlan?
    suspend fun verifies(plan: AdvertisingCutoverPlan): Boolean
}

/** One process-owned startup operation. Missing evidence always leaves admission blocked. */
internal class AdvertisingStartupCoordinator(
    private val storage: AdvertisingCutoverPlanStorage,
    private val provenance: AdvertisingCutoverProvenance,
    private val policy: InterstitialPolicy,
    private val reconciliation: AdvertisingCutoverReconciliation,
    private val admission: AdvertisingStartupAdmission,
    private val activateLifecycle: suspend () -> LifecycleActivation = { LifecycleActivation.READY },
    private val recoverEarnedEvidence: suspend () -> Boolean = { true }
) {
    private val lock = Mutex()
    private var retryable = false

    suspend fun initialize(explicitAuthorization: (suspend () -> Boolean)? = null): Boolean = lock.withLock {
        if (admission.state() == AdvertisingStartupAdmission.State.READY) return@withLock true
        if (explicitAuthorization != null) {
            if (admission.state() != AdvertisingStartupAdmission.State.BLOCKED ||
                !explicitAuthorization() || !admission.retryAfterExplicitDebugAuthorization()) return@withLock false
            retryable = false
        }
        // This replay is independently authorized by the journal and repository. Its
        // failure does not authorize advertising and does not erase policy accounting.
        if (!recoverEarnedEvidence()) return@withLock blocked()
        if (admission.state() == AdvertisingStartupAdmission.State.BLOCKED) {
            if (!retryable || !admission.retryPrerequisite()) return@withLock false
        }
        retryable = false
        try {
            var plan = when (val stored = storage.read()) {
                AdvertisingCutoverStorage.ReadResult.Missing -> {
                    val proposed = provenance.newVerifiedPlan() ?: return@withLock blocked()
                    if (proposed.stage != AdvertisingCutoverStage.PLANNED || !provenance.verifies(proposed)) return@withLock blocked()
                    if (!storage.write(AdvertisingCutoverPlanCodec.encode(proposed))) return@withLock blocked()
                    proposed
                }
                AdvertisingCutoverStorage.ReadResult.Invalid -> return@withLock blocked()
                is AdvertisingCutoverStorage.ReadResult.Present ->
                    AdvertisingCutoverPlanCodec.decode(stored.record) ?: return@withLock blocked()
            }
            if (!provenance.verifies(plan)) return@withLock blocked()

            var policyState = policy.readCutoverSnapshot()
            if (policyState is PolicyCutoverRead.Missing &&
                plan.source in setOf(AdvertisingCutoverSource.VERIFIED_FRESH_INSTALL,
                    AdvertisingCutoverSource.EXPLICIT_DEBUG_CLEAN, AdvertisingCutoverSource.LOCAL_COMMERCIAL_EPOCH) &&
                plan.stage == AdvertisingCutoverStage.PLANNED) {
                // Policy is created before any producer during the local commercial epoch.
                // A missing policy alongside any producer record is not a clean interruption.
                if (plan.source == AdvertisingCutoverSource.LOCAL_COMMERCIAL_EPOCH &&
                    !reconciliation.allProducerRecordsMissing()) return@withLock blocked()
                if (!reconciliation.canUsePracticeBaseline(plan.practiceBaseline, true) ||
                    !reconciliation.canUseRewardedBaseline(plan.rewardedBaseline, true) ||
                    !reconciliation.canUseInterstitialBaseline(plan.interstitialBaseline, true)) return@withLock blocked()
                if (!policy.initializeVerifiedFreshCutover()) return@withLock blocked()
                policyState = policy.readCutoverSnapshot()
            }
            val snapshot = (policyState as? PolicyCutoverRead.Present)?.snapshot ?: return@withLock blocked()
            if (plan.stage.ordinal < AdvertisingCutoverStage.INTERSTITIAL_INITIALIZED.ordinal &&
                (snapshot.practiceWatermark != plan.practiceBaseline || snapshot.rewardWatermark != plan.rewardedBaseline ||
                    snapshot.interstitialWatermark != plan.interstitialBaseline ||
                    snapshot.legacyRewardUnresolved || snapshot.legacyPresentationUnresolved))
                return@withLock blocked()

            if (plan.stage.ordinal < AdvertisingCutoverStage.INTERSTITIAL_INITIALIZED.ordinal) {
                val mayCreatePractice = plan.stage == AdvertisingCutoverStage.PLANNED
                val mayCreateRewarded = plan.stage.ordinal <= AdvertisingCutoverStage.PRACTICE_INITIALIZED.ordinal && snapshot.pendingReward == null
                val mayCreateInterstitial = plan.stage.ordinal <= AdvertisingCutoverStage.REWARDED_INITIALIZED.ordinal && snapshot.pendingPresentationId == null
                if (!reconciliation.canUsePracticeBaseline(plan.practiceBaseline, mayCreatePractice) ||
                    !reconciliation.canUseRewardedBaseline(plan.rewardedBaseline, mayCreateRewarded) ||
                    !reconciliation.canUseInterstitialBaseline(plan.interstitialBaseline, mayCreateInterstitial)) return@withLock blocked()
                if (!reconciliation.ensurePracticeBaseline(plan.practiceBaseline, mayCreatePractice)) return@withLock blocked()
                if (plan.stage == AdvertisingCutoverStage.PLANNED)
                    plan = advance(plan, AdvertisingCutoverStage.PRACTICE_INITIALIZED) ?: return@withLock blocked()
                if (!reconciliation.ensureRewardedBaseline(plan.rewardedBaseline, mayCreateRewarded)) return@withLock blocked()
                if (plan.stage == AdvertisingCutoverStage.PRACTICE_INITIALIZED)
                    plan = advance(plan, AdvertisingCutoverStage.REWARDED_INITIALIZED) ?: return@withLock blocked()
                if (!reconciliation.ensureInterstitialBaseline(plan.interstitialBaseline, mayCreateInterstitial)) return@withLock blocked()
                if (plan.stage == AdvertisingCutoverStage.REWARDED_INITIALIZED)
                    plan = advance(plan, AdvertisingCutoverStage.INTERSTITIAL_INITIALIZED) ?: return@withLock blocked()
            }
            when (plan.stage) {
                AdvertisingCutoverStage.INTERSTITIAL_INITIALIZED -> {
                    if (!reconciliation.reconcile()) {
                        retryable = reconciliation.retryablePrerequisite
                        return@withLock blocked()
                    }
                    plan = advance(plan, AdvertisingCutoverStage.COMPLETED) ?: return@withLock blocked()
                }
                AdvertisingCutoverStage.COMPLETED -> {
                    if (!reconciliation.reconcile()) {
                        retryable = reconciliation.retryablePrerequisite
                        return@withLock blocked()
                    }
                }
                else -> return@withLock blocked()
            }
            when (activateLifecycle()) {
                LifecycleActivation.WAITING -> { retryable = true; return@withLock blocked() }
                LifecycleActivation.LOST -> return@withLock blocked()
                LifecycleActivation.READY -> Unit
            }
            admission.ready()
        } catch (e: CancellationException) { admission.block(); throw e }
          catch (_: Exception) { blocked() }
    }

    private fun advance(plan: AdvertisingCutoverPlan, stage: AdvertisingCutoverStage): AdvertisingCutoverPlan? {
        val next = plan.advance(stage)
        return next.takeIf { storage.write(AdvertisingCutoverPlanCodec.encode(it)) }
    }

    /** Explicit replay remains available without repeating policy startup while ready. */
    suspend fun replayEarnedEvidence(): Boolean = lock.withLock { recoverEarnedEvidence() }

    suspend fun observationLost() = lock.withLock { retryable = false; admission.block() }

    private fun blocked(): Boolean { admission.block(); return false }
}
