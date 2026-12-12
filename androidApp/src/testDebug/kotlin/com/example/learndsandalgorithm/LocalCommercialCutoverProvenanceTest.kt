package com.example.learndsandalgorithm

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class LocalCommercialCutoverProvenanceTest {
    private class Store : AdvertisingCutoverPlanStorage {
        var state: AdvertisingCutoverStorage.ReadResult = AdvertisingCutoverStorage.ReadResult.Missing
        var rejectWrite = false
        var writes = 0
        override fun read() = state
        override fun write(record: String): Boolean {
            if (rejectWrite) return false
            writes++
            state = AdvertisingCutoverStorage.ReadResult.Present(record)
            return true
        }
    }
    private class Fixture {
        val marker = Store()
        val plans = Store()
        var missing = true
        var issued = 0
        fun owner() = LocalCommercialCutoverProvenance(marker, plans, { missing }) {
            issued++
            issued.toString(16).padStart(32, '0')
        }
        fun persist(plan: AdvertisingCutoverPlan) {
            assertTrue(plans.write(AdvertisingCutoverPlanCodec.encode(plan)))
        }
        suspend fun sealed(): AdvertisingCutoverPlan {
            val owner = owner()
            val plan = checkNotNull(owner.newVerifiedPlan())
            assertTrue(owner.verifies(plan))
            persist(plan)
            assertTrue(owner.verifies(plan))
            return plan
        }
    }
    @Test fun newEpochSealsOnlyAfterExactPlanPersists() = runBlocking {
        val f = Fixture(); val owner = f.owner()
        val plan = checkNotNull(owner.newVerifiedPlan())
        assertEquals(AdvertisingCutoverSource.LOCAL_COMMERCIAL_EPOCH, plan.source)
        assertEquals(0L, plan.practiceBaseline)
        assertTrue(owner.verifies(plan)); assertEquals(1, f.marker.writes)
        f.persist(plan); assertTrue(owner.verifies(plan)); assertEquals(2, f.marker.writes)
        assertTrue(owner.verifies(plan)); assertEquals(2, f.marker.writes)
    }
    @Test fun interruptionBeforePlanWriteReusesPreparedIdentity() = runBlocking {
        val f = Fixture(); val first = checkNotNull(f.owner().newVerifiedPlan())
        val restarted = f.owner(); val next = restarted.newVerifiedPlan()
        assertEquals(first, next); assertEquals(1, f.issued)
        assertTrue(restarted.verifies(first))
    }
    @Test fun interruptionAfterPlanWriteCanSeal() = runBlocking {
        val f = Fixture(); val plan = checkNotNull(f.owner().newVerifiedPlan()); f.persist(plan)
        assertTrue(f.owner().verifies(plan)); assertEquals(2, f.marker.writes)
    }
    @Test fun completedPlanReopensWithExistingAccounting() = runBlocking {
        val f = Fixture(); val initial = f.sealed(); f.missing = false
        val completed = initial.copy(stage = AdvertisingCutoverStage.COMPLETED)
        f.persist(completed); assertTrue(f.owner().verifies(completed))
        assertNull(f.owner().newVerifiedPlan()); assertEquals(2, f.marker.writes)
    }
    @Test fun sealedEpochCannotRecreateLostPlanEvenIfAccountingMissing() = runBlocking {
        val f = Fixture(); val plan = f.sealed()
        f.plans.state = AdvertisingCutoverStorage.ReadResult.Missing
        assertNull(f.owner().newVerifiedPlan()); assertFalse(f.owner().verifies(plan))
    }
    @Test fun missingOrInvalidMarkerCannotVerifyStoredPlan() = runBlocking {
        val f = Fixture(); val plan = f.sealed()
        f.marker.state = AdvertisingCutoverStorage.ReadResult.Missing
        assertFalse(f.owner().verifies(plan)); assertNull(f.owner().newVerifiedPlan())
        f.marker.state = AdvertisingCutoverStorage.ReadResult.Invalid
        assertFalse(f.owner().verifies(plan))
    }
    @Test fun existingOrInvalidAccountingCannotStartOrSealPreparedEpoch() = runBlocking {
        val f = Fixture(); f.missing = false
        assertNull(f.owner().newVerifiedPlan()); assertEquals(0, f.marker.writes)
        f.missing = true; val plan = checkNotNull(f.owner().newVerifiedPlan()); f.persist(plan)
        f.missing = false; assertFalse(f.owner().verifies(plan)); assertEquals(1, f.marker.writes)
    }
    @Test fun corruptMarkerAndInvalidPlanFailClosed() = runBlocking {
        val f = Fixture(); f.marker.state = AdvertisingCutoverStorage.ReadResult.Present("bad")
        assertNull(f.owner().newVerifiedPlan()); assertEquals(0, f.marker.writes)
        f.marker.state = AdvertisingCutoverStorage.ReadResult.Missing
        val plan = checkNotNull(f.owner().newVerifiedPlan())
        f.plans.state = AdvertisingCutoverStorage.ReadResult.Invalid
        assertFalse(f.owner().verifies(plan)); assertNull(f.owner().newVerifiedPlan())
    }
    @Test fun wrongSourceIdOrUnpersistedStageRejected() = runBlocking {
        val f = Fixture(); val plan = f.sealed(); val owner = f.owner()
        assertFalse(owner.verifies(plan.copy(source = AdvertisingCutoverSource.EXPLICIT_DEBUG_CLEAN)))
        assertFalse(owner.verifies(plan.copy(planId = "a".repeat(32))))
        assertFalse(owner.verifies(plan.copy(stage = AdvertisingCutoverStage.COMPLETED)))
    }
    @Test fun failedMarkerWritesNeverAuthorizeInitialization() = runBlocking {
        val f = Fixture(); f.marker.rejectWrite = true
        assertNull(f.owner().newVerifiedPlan()); f.marker.rejectWrite = false
        val plan = checkNotNull(f.owner().newVerifiedPlan()); f.persist(plan)
        f.marker.rejectWrite = true; assertFalse(f.owner().verifies(plan))
        f.marker.rejectWrite = false; assertTrue(f.owner().verifies(plan))
    }
}
