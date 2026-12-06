package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DurableRewardedSequencesTest {
    private class Box(var record: String? = null)
    private class Storage(val box: Box = Box()) : RewardedSequenceStorage {
        var ambiguous = false
        override fun read(): String? = box.record
        override fun write(record: String) {
            box.record = record
            if (ambiguous) error("ambiguous write")
        }
    }
    private fun journal(storage: Storage) = DurableRewardedSequences(storage) { "0123456789abcdef0123456789abcdef" }

    @Test fun cleanBaselinePersistsAndDoesNotReuseSequence(): Unit = runBlocking {
        val storage = Storage()
        assertTrue(journal(storage).initializeCleanBaseline(12))
        val restarted = journal(Storage(storage.box))
        assertTrue(restarted.initializeCleanBaseline(12))
        val ids = restarted.next()
        val sequence = assertNotNull(restarted.allocate(ids))
        assertEquals(13L, sequence.number)
        assertFalse(restarted.initializeCleanBaseline(12))
        assertEquals(ids, restarted.pending()?.ids)
    }

    @Test fun originalIdentityAndFactSurviveRestartAndAcknowledgement(): Unit = runBlocking {
        val storage = Storage()
        val first = journal(storage)
        val ids = first.next()
        val sequence = assertNotNull(first.allocate(ids))
        assertEquals(1L, sequence.number)
        assertEquals(sequence, first.allocate(ids))
        assertNull(first.allocate(RewardedIds("other", "other", "other")))
        assertTrue(first.verifies(sequence, RewardedSequenceFact.START))
        assertFalse(first.verifies(sequence, RewardedSequenceFact.DISMISSED))
        assertTrue(first.recordResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        assertFalse(first.recordResolution(ids, sequence, RewardedSequenceFact.NEVER_INVOKED))
        val restarted = journal(Storage(storage.box))
        assertEquals(DurableRewardedSequences.Pending(ids, sequence, RewardedSequenceFact.DISMISSED), restarted.pending())
        assertTrue(restarted.verifies(sequence, RewardedSequenceFact.DISMISSED))
        assertTrue(restarted.acknowledgeResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        assertTrue(restarted.acknowledgeResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        assertNull(restarted.pending())
        assertNull(restarted.allocate(ids))
        val next = restarted.next()
        assertEquals(2L, assertNotNull(restarted.allocate(next)).number)
    }

    @Test fun ambiguousAllocationFailsStoppedAndRestartKeepsOriginal(): Unit = runBlocking {
        val storage = Storage()
        val first = journal(storage)
        val ids = first.next()
        storage.ambiguous = true
        assertFailsWith<IllegalStateException> { first.allocate(ids) }
        assertFailsWith<IllegalStateException> { first.pending() }
        val restarted = journal(Storage(storage.box))
        assertEquals(RewardedPolicySequence(1, ids.presentationId), restarted.pending()?.sequence)
        assertEquals(RewardedPolicySequence(1, ids.presentationId), restarted.allocate(ids))
    }

    @Test fun unboundIdentityRequiresExactProofBeforeAnotherCanBeIssued(): Unit {
        val storage = Storage()
        val first = journal(storage)
        val original = first.next()
        assertFailsWith<IllegalStateException> { first.next() }
        val restarted = journal(Storage(storage.box))
        assertEquals(original, restarted.unbound())
        assertFalse(restarted.abandonUnbound(original, RewardedUnboundIdentityProof { false }))
        assertFalse(restarted.abandonUnbound(original.copy(eventId = "different"), RewardedUnboundIdentityProof { true }))
        assertTrue(restarted.abandonUnbound(original, RewardedUnboundIdentityProof { it == original }))
        assertFalse(original == restarted.next())
    }

    @Test fun compactedOlderIdentityCannotReceiveANewSequence(): Unit = runBlocking {
        val journal = journal(Storage())
        val first = journal.next()
        val one = assertNotNull(journal.allocate(first))
        assertTrue(journal.recordResolution(first, one, RewardedSequenceFact.DISMISSED))
        assertTrue(journal.acknowledgeResolution(first, one, RewardedSequenceFact.DISMISSED))
        val second = journal.next()
        val two = assertNotNull(journal.allocate(second))
        assertTrue(journal.recordResolution(second, two, RewardedSequenceFact.DISMISSED))
        assertTrue(journal.acknowledgeResolution(second, two, RewardedSequenceFact.DISMISSED))
        val third = journal.next()
        assertNull(journal.allocate(first))
        assertEquals(3L, assertNotNull(journal.allocate(third)).number)
    }

    @Test fun ambiguousIdentityWriteRetainsTheOriginalForRecovery(): Unit {
        val storage = Storage()
        val first = journal(storage)
        storage.ambiguous = true
        assertFailsWith<IllegalStateException> { first.next() }
        assertFailsWith<IllegalStateException> { first.unbound() }
        val restarted = journal(Storage(storage.box))
        val original = assertNotNull(restarted.unbound())
        assertFailsWith<IllegalStateException> { restarted.next() }
        assertEquals("r-0123456789abcdef0123456789abcdef-1-p", original.presentationId)
    }

    @Test fun corruptAndExhaustedStorageNeverAllocates(): Unit = runBlocking {
        val corrupt = journal(Storage(Box("{broken")))
        assertFailsWith<Exception> { corrupt.next() }
        val exhausted = journal(Storage(Box("""{"version":2,"watermark":9223372036854775807,"pending":null,"lastAcknowledged":{"number":9223372036854775807,"session":"r-0123456789abcdef0123456789abcdef-9223372036854775807-s","presentation":"r-0123456789abcdef0123456789abcdef-9223372036854775807-p","event":"r-0123456789abcdef0123456789abcdef-9223372036854775807-e","fact":"NEVER_INVOKED"},"namespace":"0123456789abcdef0123456789abcdef","issued":9223372036854775807,"issuedUnbound":false}""")))
        assertTrue(exhausted.readCutoverSnapshot() is ProducerCutoverRead.Present)
        val invalidIdentity = journal(Storage(Box("""{"version":2,"watermark":1,"pending":null,"lastAcknowledged":{"number":1,"session":"r-ffffffffffffffffffffffffffffffff-1-s","presentation":"r-ffffffffffffffffffffffffffffffff-1-p","event":"r-ffffffffffffffffffffffffffffffff-1-e","fact":"NEVER_INVOKED"},"namespace":"0123456789abcdef0123456789abcdef","issued":1,"issuedUnbound":false}""")))
        assertTrue(invalidIdentity.readCutoverSnapshot() is ProducerCutoverRead.Invalid)
        assertFailsWith<IllegalArgumentException> { invalidIdentity.next() }
        assertFailsWith<IllegalStateException> { exhausted.next() }
    }
}
