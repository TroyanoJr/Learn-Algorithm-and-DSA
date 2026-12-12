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

    @Test fun neverInvokedEvidenceSurvivesAcknowledgementAndRestart(): Unit = runBlocking {
        val storage = Storage()
        val first = journal(storage)
        val ids = first.next()
        val sequence = assertNotNull(first.allocate(ids))
        assertTrue(first.recordResolution(ids, sequence, RewardedSequenceFact.NEVER_INVOKED))
        assertTrue(first.terminalWithoutEarned(ids))
        assertTrue(first.acknowledgeResolution(ids, sequence, RewardedSequenceFact.NEVER_INVOKED))
        val restarted = journal(Storage(storage.box))
        assertTrue(restarted.terminalWithoutEarned(ids))
        assertTrue(restarted.terminalWithoutEarned(ids))
        assertFalse(restarted.terminalWithoutEarned(ids.copy(eventId = "different")))
        assertFalse(restarted.recordEarned(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
    }

    @Test fun previousOwnerPreservesEarnedFactAndExactRewardIdentity(): Unit = runBlocking {
        val storage = Storage(); val prior = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        var terminated = false
        val authority = object : AdvertisingProcessAuthority {
            override val currentIdentity = prior
            override fun verifiesPreviousOwner(identity: String) = terminated && identity == prior
        }
        val first = DurableRewardedSequences(storage, authority) { "0123456789abcdef0123456789abcdef" }
        val ids = first.next(); val sequence = assertNotNull(first.allocate(ids))
        assertTrue(first.recordEarned(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        val restarted = DurableRewardedSequences(Storage(storage.box), authority) { error("existing namespace") }
        assertFalse(restarted.recordPreviousProcessEnded())
        terminated = true
        assertTrue(restarted.recordPreviousProcessEnded())
        assertTrue(restarted.recordPreviousProcessEnded())
        assertEquals(ids, restarted.pending()?.ids)
        assertTrue(restarted.verifies(sequence, RewardedSequenceFact.PREVIOUS_PROCESS_ENDED))
        assertTrue(restarted.recordEarned(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(restarted.terminalWithoutEarned(ids))
    }

    @Test fun unownedRewardedOperationNeverGetsPreviousProcessProof(): Unit = runBlocking {
        val storage = Storage(); val first = journal(storage)
        val ids = first.next(); assertNotNull(first.allocate(ids))
        val authority = object : AdvertisingProcessAuthority {
            override val currentIdentity = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            override fun verifiesPreviousOwner(identity: String) = true
        }
        val restarted = DurableRewardedSequences(Storage(storage.box), authority) { error("existing namespace") }
        assertFalse(restarted.recordPreviousProcessEnded())
        assertEquals(ids, restarted.pending()?.ids)
    }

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

    @Test fun olderDismissedIdentitiesRetainLateCallbacksAcrossAcknowledgementsAndRecreation(): Unit = runBlocking {
        val storage = Storage()
        val first = journal(storage)
        val identities = mutableListOf<RewardedIds>()
        repeat(3) {
            val ids = first.next(); identities += ids
            val sequence = assertNotNull(first.allocate(ids))
            assertTrue(first.recordResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
            assertTrue(first.acknowledgeResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        }
        val restarted = journal(Storage(storage.box))
        assertTrue(restarted.recordEarned(identities[0], 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertTrue(restarted.recordEarned(identities[1], 124, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertTrue(restarted.recordEarned(identities[0], 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(restarted.recordEarned(identities[0], 999, RewardProvenance.GOOGLE_REWARDED_SDK))
        val again = journal(Storage(storage.box))
        assertTrue(again.recordEarned(identities[0], 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertTrue(again.recordEarned(identities[1], 124, RewardProvenance.GOOGLE_REWARDED_SDK))
    }

    @Test fun ambiguousLateCallbackWriteIsRecoverableWithExactIdentity(): Unit = runBlocking {
        val storage = Storage(); val first = journal(storage)
        val original = first.next(); val sequence = assertNotNull(first.allocate(original))
        assertTrue(first.recordResolution(original, sequence, RewardedSequenceFact.DISMISSED))
        assertTrue(first.acknowledgeResolution(original, sequence, RewardedSequenceFact.DISMISSED))
        val next = first.next(); val second = assertNotNull(first.allocate(next))
        assertTrue(first.recordResolution(next, second, RewardedSequenceFact.DISMISSED))
        assertTrue(first.acknowledgeResolution(next, second, RewardedSequenceFact.DISMISSED))
        storage.ambiguous = true
        assertFailsWith<IllegalStateException> { first.recordEarned(original, 42, RewardProvenance.GOOGLE_REWARDED_SDK) }
        val restarted = journal(Storage(storage.box))
        assertTrue(restarted.recordEarned(original, 42, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(restarted.recordEarned(original, 43, RewardProvenance.GOOGLE_REWARDED_SDK))
    }

    @Test fun failedTerminalRetainsExactIdentityAndCanReceiveLateReward(): Unit = runBlocking {
        val storage = Storage(); val first = journal(storage)
        val ids = first.next(); val seq = assertNotNull(first.allocate(ids))
        assertFalse(first.terminalWithoutEarned(ids))
        assertTrue(first.recordResolution(ids, seq, RewardedSequenceFact.TERMINAL_FAILURE))
        assertTrue(first.acknowledgeResolution(ids, seq, RewardedSequenceFact.TERMINAL_FAILURE))
        val restarted = journal(Storage(storage.box))
        assertTrue(restarted.terminalWithoutEarned(ids))
        assertTrue(restarted.recordEarned(ids, 123, RewardProvenance.GOOGLE_REWARDED_SDK))
        assertFalse(restarted.terminalWithoutEarned(ids))
    }

    @Test fun v4BaselineRemainsReadableWithoutInventingOwner(): Unit = runBlocking {
        val storage = Storage(); assertTrue(journal(storage).initializeCleanBaseline(0))
        val v4 = assertNotNull(storage.box.record).replace("\"version\":5", "\"version\":4").replace(",\"issuedOwner\":null", "")
        val legacy = journal(Storage(Box(v4)))
        val snapshot = legacy.readCutoverSnapshot()
        assertTrue(snapshot is ProducerCutoverRead.Present)
        assertEquals(4, snapshot.snapshot.version)
        assertNotNull(legacy.next())
    }

    @Test fun v5JournalIsReadableByStartupCutoverSnapshot(): Unit = runBlocking {
        val storage = Storage(); val journal = journal(storage)
        assertTrue(journal.initializeCleanBaseline(0))
        val ids = journal.next(); val sequence = assertNotNull(journal.allocate(ids))
        assertTrue(journal.recordResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        assertTrue(journal.acknowledgeResolution(ids, sequence, RewardedSequenceFact.DISMISSED))
        val read = journal(Storage(storage.box)).readCutoverSnapshot()
        assertTrue(read is ProducerCutoverRead.Present)
        assertEquals(5, read.snapshot.version)
        assertEquals(ids, read.snapshot.lastAcknowledged?.ids)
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
