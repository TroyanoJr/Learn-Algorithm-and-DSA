package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.runBlocking
import kotlin.test.*

class DurableInterstitialSequencesTest {
    private class Box(var record: String? = null)
    private class Storage(val box: Box = Box()) : InterstitialSequenceStorage {
        var ambiguous = false
        override fun read(): String? = box.record
        override fun write(record: String) { box.record = record; if (ambiguous) error("ambiguous") }
    }
    private fun journal(storage: Storage) = DurableInterstitialSequences(storage) { "0123456789abcdef0123456789abcdef" }

    @Test fun preparedPresentationNeedsExactDeadOwnerAndKeepsProcessEndedFact(): Unit = runBlocking {
        val storage = Storage(); val originalOwner = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        var ended = false
        val authority = object : AdvertisingProcessAuthority {
            override val currentIdentity = originalOwner
            override fun verifiesPreviousOwner(identity: String) = ended && identity == originalOwner
        }
        val first = DurableInterstitialSequences(storage, authority) { "0123456789abcdef0123456789abcdef" }
        val sequence = assertNotNull(first.allocate("lesson"))
        assertTrue(first.prepareInvocation(sequence))
        val snapshot = PolicyCutoverSnapshot(0, 0, null, sequence.number, sequence.presentationId, sequence.number, false, false)
        val restarted = DurableInterstitialSequences(Storage(storage.box), authority) { error("existing namespace") }
        assertFalse(restarted.recordPreviousProcessEnded(snapshot))
        assertFalse(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        ended = true
        assertTrue(restarted.recordPreviousProcessEnded(snapshot))
        assertTrue(restarted.recordPreviousProcessEnded(snapshot))
        assertEquals("PROCESS_ENDED", restarted.pending()?.fact)
        assertTrue(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
        assertFalse(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.CONFIRMED_TERMINAL))
    }

    @Test fun priorUncommittedAllocationIsAbandonedWithoutInventedSdkOutcome(): Unit = runBlocking {
        val storage = Storage(); val prior = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"; var current = prior
        val authority = object : AdvertisingProcessAuthority {
            override val currentIdentity get() = current
            override fun verifiesPreviousOwner(identity: String) = identity == prior && current != prior
        }
        val first = DurableInterstitialSequences(storage, authority) { "0123456789abcdef0123456789abcdef" }
        val sequence = assertNotNull(first.allocate("lesson"))
        current = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
        val restarted = DurableInterstitialSequences(Storage(storage.box), authority) { error("existing namespace") }
        assertTrue(restarted.recordPreviousProcessEnded(PolicyCutoverSnapshot(0, 0, null, 0, null, null, false, false)))
        assertEquals("ABANDONED", restarted.pending()?.fact)
        assertFalse(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.CONFIRMED_TERMINAL))
        assertFalse(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED))
    }

    @Test fun legacyPreparedPresentationCannotAcquireAnInventedOwner(): Unit = runBlocking {
        val storage = Storage(); val first = journal(storage)
        val sequence = assertNotNull(first.allocate("lesson")); assertTrue(first.prepareInvocation(sequence))
        val authority = object : AdvertisingProcessAuthority {
            override val currentIdentity = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            override fun verifiesPreviousOwner(identity: String) = true
        }
        val restarted = DurableInterstitialSequences(Storage(storage.box), authority) { error("existing namespace") }
        assertFalse(restarted.recordPreviousProcessEnded(PolicyCutoverSnapshot(0, 0, null, 1, sequence.presentationId, 1, false, false)))
        assertEquals("PREPARED", restarted.pending()?.fact)
    }

    @Test fun cleanBaselinePersistsAndDoesNotReuseSequence(): Unit = runBlocking {
        val storage = Storage()
        assertTrue(journal(storage).initializeCleanBaseline(12))
        val restarted = journal(Storage(storage.box))
        assertTrue(restarted.initializeCleanBaseline(12))
        val sequence = assertNotNull(restarted.allocate("lesson"))
        assertEquals(13L, sequence.number)
        assertFalse(restarted.initializeCleanBaseline(12))
        assertEquals(sequence, restarted.pending()?.sequence)
    }

    @Test fun originalSequenceAndTerminalFactSurviveRestart(): Unit = runBlocking {
        val storage = Storage()
        val first = journal(storage)
        val sequence = assertNotNull(first.allocatePractice("attempt"))
        assertEquals(1L, sequence.number)
        assertTrue(first.verifies(sequence, InterstitialSequenceFact.COMMIT))
        assertNull(first.allocate("lesson"))
        assertTrue(first.prepareInvocation(sequence))
        assertFalse(first.prepareInvocation(sequence))
        assertFalse(first.abandon(sequence))
        assertTrue(first.recordTerminal(sequence))
        assertFalse(first.recordNeverInvoked(sequence))
        val restarted = journal(Storage(storage.box))
        assertEquals(DurableInterstitialSequences.Pending(sequence, "attempt", TransitionKind.PRACTICE_RESULTS_BACK, "TERMINAL"), restarted.pending())
        assertTrue(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.CONFIRMED_TERMINAL))
        assertFalse(restarted.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED))
        assertTrue(restarted.acknowledge(sequence))
        assertTrue(restarted.acknowledge(sequence))
        assertEquals(2L, assertNotNull(restarted.allocate("lesson")).number)
    }

    @Test fun abandonedAndNeverInvokedFactsRequireExactSequence(): Unit = runBlocking {
        val first = journal(Storage())
        val sequence = assertNotNull(first.allocate("lesson"))
        val other = sequence.copy(presentationId = "unrelated")
        assertFalse(first.abandon(other))
        assertTrue(first.abandon(sequence))
        assertTrue(first.verifies(sequence, InterstitialSequenceFact.ABANDONED))
        assertFalse(first.verifies(sequence, InterstitialSequenceFact.COMMIT))
        assertTrue(first.acknowledge(sequence))
        val next = assertNotNull(first.allocate("lesson"))
        assertTrue(first.prepareInvocation(next))
        assertTrue(first.recordNeverInvoked(next))
        assertTrue(first.verifies(AccountingRecoverySubject.INTERSTITIAL, next.presentationId, AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED))
        assertFalse(first.verifies(AccountingRecoverySubject.INTERSTITIAL, next.presentationId, AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
    }

    @Test fun ambiguousWriteAndCorruptionDoNotCreateReplacement(): Unit = runBlocking {
        val storage = Storage()
        val first = journal(storage)
        storage.ambiguous = true
        assertFailsWith<IllegalStateException> { first.allocate("lesson") }
        assertFailsWith<IllegalStateException> { first.pending() }
        val restarted = journal(Storage(storage.box))
        val original = assertNotNull(restarted.pending())
        assertEquals(1L, original.sequence.number)
        assertNull(restarted.allocate("other"))
        assertFailsWith<Exception> { journal(Storage(Box("{broken"))).pending() }
    }

    @Test fun exhaustedSequenceCannotWrapOrAllocate(): Unit = runBlocking {
        val namespace = "0123456789abcdef0123456789abcdef"
        val record = """{"version":1,"namespace":"$namespace","watermark":9223372036854775807,"pending":null,"lastAcknowledged":{"number":9223372036854775807,"presentation":"i-$namespace-9223372036854775807","activity":"lesson","kind":"LESSON_CONTINUE","phase":"NEVER_INVOKED"}}"""
        assertNull(journal(Storage(Box(record))).allocate("lesson"))
    }
}
