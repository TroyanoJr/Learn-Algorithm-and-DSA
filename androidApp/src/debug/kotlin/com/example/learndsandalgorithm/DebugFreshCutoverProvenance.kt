package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.AdvertisingCutoverReconciliation
import com.example.learndsandalgorithm.core.advertising.InterstitialPolicy
import com.example.learndsandalgorithm.core.advertising.PolicyCutoverRead
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Explicit Debug authorization is local and is not proof against coordinated local rollback. */
internal class DebugFreshCutoverProvenance(
    private val authorization: AdvertisingCutoverPlanStorage,
    private val marker: AdvertisingCutoverPlanStorage,
    private val policy: InterstitialPolicy,
    private val reconciliation: AdvertisingCutoverReconciliation,
    private val newId: () -> String
) : AdvertisingCutoverProvenance {
    private val lock = Mutex()

    suspend fun authorizeExplicitly(): Boolean = lock.withLock {
        if (authorization.read() != AdvertisingCutoverStorage.ReadResult.Missing ||
            marker.read() != AdvertisingCutoverStorage.ReadResult.Missing ||
            policy.readCutoverSnapshot() != PolicyCutoverRead.Missing || !reconciliation.allProducerRecordsMissing())
            return@withLock false
        val id = newId()
        if (!validId(id)) return@withLock false
        authorization.write(id)
    }

    override suspend fun newVerifiedPlan(): AdvertisingCutoverPlan? = lock.withLock {
        val id = (authorization.read() as? AdvertisingCutoverStorage.ReadResult.Present)?.record ?: return@withLock null
        if (!validId(id) || marker.read() != AdvertisingCutoverStorage.ReadResult.Missing ||
            policy.readCutoverSnapshot() != PolicyCutoverRead.Missing || !reconciliation.allProducerRecordsMissing())
            return@withLock null
        AdvertisingCutoverPlan(planId = id, source = AdvertisingCutoverSource.EXPLICIT_DEBUG_CLEAN,
            practiceBaseline = 0, rewardedBaseline = 0, interstitialBaseline = 0, policyFingerprint = null)
    }

    override suspend fun verifies(plan: AdvertisingCutoverPlan): Boolean = lock.withLock {
        val id = (authorization.read() as? AdvertisingCutoverStorage.ReadResult.Present)?.record ?: return@withLock false
        validId(id) && plan.source == AdvertisingCutoverSource.EXPLICIT_DEBUG_CLEAN && plan.planId == id
    }

    private fun validId(id: String) = id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' }
}
