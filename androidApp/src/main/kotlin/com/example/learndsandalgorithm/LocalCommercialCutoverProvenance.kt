package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.AdvertisingCutoverReconciliation
import com.example.learndsandalgorithm.core.advertising.InterstitialPolicy
import com.example.learndsandalgorithm.core.advertising.PolicyCutoverRead
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** First commercial accounting epoch, explicitly local rather than installation attestation.
 * One process owner must run this before admitting any advertising producer or SDK operation.
 * Complete deletion/rollback of all local records is outside this protection model.
 * The independent no-backup marker is sealed only after the exact plan is durable,
 * and before any accounting record can be initialized by the startup coordinator.
 */
internal class LocalCommercialCutoverProvenance(
    private val marker: AdvertisingCutoverPlanStorage,
    private val plans: AdvertisingCutoverPlanStorage,
    private val allAccountingMissing: suspend () -> Boolean,
    private val newId: () -> String
) : AdvertisingCutoverProvenance {
    private val lock = Mutex()

    private enum class Phase { PREPARED, SEALED }
    private data class Epoch(val id: String, val phase: Phase) {
        fun encode() = "local-commercial-v1:${phase.name}:$id"
    }

    override suspend fun newVerifiedPlan(): AdvertisingCutoverPlan? = lock.withLock {
        if (plans.read() != AdvertisingCutoverStorage.ReadResult.Missing ||
            !allAccountingMissing()) return@withLock null
        val epoch = when (val stored = marker.read()) {
            AdvertisingCutoverStorage.ReadResult.Missing -> {
                val id = newId()
                if (!validId(id)) return@withLock null
                val prepared = Epoch(id, Phase.PREPARED)
                if (!writeVerified(prepared)) return@withLock null
                prepared
            }
            AdvertisingCutoverStorage.ReadResult.Invalid -> return@withLock null
            is AdvertisingCutoverStorage.ReadResult.Present ->
                decode(stored.record) ?: return@withLock null
        }
        if (epoch.phase != Phase.PREPARED) return@withLock null
        AdvertisingCutoverPlan(planId = epoch.id,
            source = AdvertisingCutoverSource.LOCAL_COMMERCIAL_EPOCH,
            practiceBaseline = 0L, rewardedBaseline = 0L, interstitialBaseline = 0L,
            policyFingerprint = null)
    }

    override suspend fun verifies(plan: AdvertisingCutoverPlan): Boolean = lock.withLock {
        if (plan.source != AdvertisingCutoverSource.LOCAL_COMMERCIAL_EPOCH) return@withLock false
        val storedMarker = marker.read() as? AdvertisingCutoverStorage.ReadResult.Present
            ?: return@withLock false
        val epoch = decode(storedMarker.record) ?: return@withLock false
        if (epoch.id != plan.planId) return@withLock false
        when (val storedPlan = plans.read()) {
            AdvertisingCutoverStorage.ReadResult.Invalid -> false
            AdvertisingCutoverStorage.ReadResult.Missing ->
                // Coordinator verifies a new proposal once BEFORE persisting it.
                epoch.phase == Phase.PREPARED && plan.stage == AdvertisingCutoverStage.PLANNED &&
                    allAccountingMissing()
            is AdvertisingCutoverStorage.ReadResult.Present -> {
                if (AdvertisingCutoverPlanCodec.decode(storedPlan.record) != plan) return@withLock false
                if (epoch.phase == Phase.SEALED) return@withLock true
                // The second verification follows durable plan creation. No producers may
                // have started yet. A sealed marker without its plan cannot authorize a new one.
                if (plan.stage != AdvertisingCutoverStage.PLANNED || !allAccountingMissing())
                    return@withLock false
                writeVerified(epoch.copy(phase = Phase.SEALED))
            }
        }
    }

    private fun writeVerified(epoch: Epoch): Boolean =
        marker.write(epoch.encode()) &&
            marker.read() == AdvertisingCutoverStorage.ReadResult.Present(epoch.encode())

    private fun decode(value: String): Epoch? {
        val parts = value.split(':')
        if (parts.size != 3 || parts[0] != "local-commercial-v1" || !validId(parts[2])) return null
        val phase = when (parts[1]) {
            "PREPARED" -> Phase.PREPARED
            "SEALED" -> Phase.SEALED
            else -> return null
        }
        return Epoch(parts[2], phase)
    }

    private fun validId(id: String) = id.length == 32 && id.all { it in '0'..'9' || it in 'a'..'f' }

    companion object {
        /** Call only from the future Release startup owner, using its exact plan store. */
        fun create(context: Context, plans: AdvertisingCutoverPlanStorage,
            policy: InterstitialPolicy, reconciliation: AdvertisingCutoverReconciliation
        ): LocalCommercialCutoverProvenance = LocalCommercialCutoverProvenance(
            AdvertisingCutoverStorage(context, "advertising_commercial_epoch_v1"),
            plans,
            { policy.readCutoverSnapshot() == PolicyCutoverRead.Missing &&
                reconciliation.allProducerRecordsMissing() },
            { UUID.randomUUID().toString().replace("-", "") }
        )
    }
}
