package com.example.learndsandalgorithm.core.advertising

import kotlinx.coroutines.runBlocking
import kotlin.test.*

class DurablePracticeCompletionsTest {
    private class Box(var record: String? = null)
    private class Storage(val box: Box = Box()) : PracticeCompletionStorage {
        var ambiguous = false
        override fun read(): String? = box.record
        override fun write(record: String) { box.record = record; if (ambiguous) error("ambiguous") }
    }
    private class Verifier : PracticeEvidenceVerifier {
        var verified = false
        var authorized = true
        override suspend fun verifiesOriginal(candidate: PracticeCompletion) = verified
        override suspend fun stillAuthorized(candidate: PracticeCompletion) = authorized
        override fun authorizationCurrent(candidate: PracticeCompletion) = authorized
    }
    private val questions = (1..8).map { "q$it" }
    private fun journal(storage: Storage, verifier: PracticeEvidenceVerifier) =
        DurablePracticeCompletions(storage, verifier) { "0123456789abcdef0123456789abcdef" }

    @Test fun unfinishedPracticeRequiresExactPreviousOwnerAndIsIdempotent(): Unit = runBlocking {
        val box = Box(); val verifier = Verifier()
        val firstId = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
        var ended = false
        val authority = object : AdvertisingProcessAuthority {
            override val currentIdentity = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            override fun verifiesPreviousOwner(identity: String) = ended && identity == firstId
        }
        val original = DurablePracticeCompletions(Storage(box), verifier, object : AdvertisingProcessAuthority {
            override val currentIdentity = firstId
            override fun verifiesPreviousOwner(identity: String) = false
        }) { "0123456789abcdef0123456789abcdef" }
        val id = assertNotNull(original.next())
        original.eventDelegate { true }.started(id, questions)
        val recreated = DurablePracticeCompletions(Storage(box), verifier, authority) { error("existing namespace") }
        assertFalse(recreated.recoverPreviousAttempt())
        assertNull(recreated.next())
        ended = true
        assertTrue(recreated.recoverPreviousAttempt())
        assertTrue(recreated.recoverPreviousAttempt())
        assertNotEquals(id, recreated.next())
    }

    @Test fun legacyUnownedAttemptIsNotAttributedToPreviousProcess(): Unit = runBlocking {
        val box = Box(); val first = journal(Storage(box), Verifier())
        val id = assertNotNull(first.next())
        first.eventDelegate { true }.started(id, questions)
        val replacement = DurablePracticeCompletions(Storage(box), Verifier(), object : AdvertisingProcessAuthority {
            override val currentIdentity = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
            override fun verifiesPreviousOwner(identity: String) = true
        }) { error("existing namespace") }
        assertFalse(replacement.recoverPreviousAttempt())
        assertNull(replacement.next())
    }

    @Test fun cleanBaselinePersistsAndDoesNotReuseSequence(): Unit = runBlocking {
        val storage = Storage()
        val verifier = Verifier().also { it.verified = true }
        assertTrue(journal(storage, verifier).initializeCleanBaseline(12))
        val restarted = journal(Storage(storage.box), verifier)
        assertTrue(restarted.initializeCleanBaseline(12))
        val id = assertNotNull(restarted.next())
        complete(restarted, id)
        val record = assertNotNull(restarted.oldest())
        assertEquals(13L, record.sequence.number)
        assertFalse(restarted.initializeCleanBaseline(12))
        assertEquals(record, restarted.oldest())
    }
    private fun complete(journal: DurablePracticeCompletions, id: String, beforeCompletion: () -> Unit = {}) {
        val tracker = journal.newTracker { it in questions }
        val owner = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        assertTrue(tracker.started(0, id, questions))
        journal.eventDelegate { it in questions }.started(id, questions)
        assertTrue(tracker.visible(0, id, owner))
        questions.forEach { assertTrue(tracker.answered(1, id, it, owner)) }
        beforeCompletion()
        assertTrue(tracker.completed(60_000, id, owner))
    }

    @Test fun unverifiedCandidateSurvivesRestartAndRequiresExactAcknowledgement(): Unit = runBlocking {
        val storage = Storage(); val verifier = Verifier()
        val first = journal(storage, verifier)
        val id = assertNotNull(first.next())
        complete(first, id)
        assertNull(first.oldest())
        assertFalse(first.noUnresolvedRecords())
        val restarted = journal(Storage(storage.box), verifier)
        verifier.verified = true
        val record = assertNotNull(restarted.oldest())
        assertEquals(PracticeSequence(1, id), record.sequence)
        assertTrue(record.completion.confirmed)
        assertTrue(restarted.verifies(record.sequence, PracticeSequenceDisposition.COMPLETED))
        assertFalse(restarted.verifies(record.sequence, PracticeSequenceDisposition.ABANDONED))
        assertFalse(restarted.acknowledge(record.copy(sequence = PracticeSequence(2, id)), PolicyRecordResult.COUNTED))
        assertTrue(restarted.acknowledge(record, PolicyRecordResult.COUNTED))
        assertTrue(restarted.acknowledge(record, PolicyRecordResult.DUPLICATE))
        assertTrue(restarted.noUnresolvedRecords())
        assertTrue(restarted.authorizationCurrent(record))
        assertFalse(restarted.runIfAuthorized(record) { fail("A snapshot-only verifier cannot authorize invocation") })
        verifier.authorized = false
        assertFalse(restarted.authorizationCurrent(record))
        assertFalse(restarted.stillAuthorized(record))
    }

    @Test fun atomicVerifierControlsTheFinalInvocation(): Unit = runBlocking {
        var authorized = true
        val verifier = object : AtomicPracticeEvidenceVerifier {
            override suspend fun verifiesOriginal(candidate: PracticeCompletion) = true
            override suspend fun stillAuthorized(candidate: PracticeCompletion) = authorized
            override fun authorizationCurrent(candidate: PracticeCompletion) = authorized
            override fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit): Boolean {
                if (!authorized) return false
                action(); return true
            }
        }
        val journal = journal(Storage(), verifier)
        complete(journal, assertNotNull(journal.next()))
        val record = assertNotNull(journal.oldest())
        assertTrue(journal.acknowledge(record, PolicyRecordResult.COUNTED))
        var calls = 0
        assertTrue(journal.runIfAuthorized(record) { calls++ })
        authorized = false
        assertFalse(journal.runIfAuthorized(record) { calls++ })
        assertEquals(1, calls)
    }

    @Test fun ambiguousCapturePreservesOriginalAndBlocksReplacement(): Unit = runBlocking {
        val storage = Storage(); val verifier = Verifier()
        val first = journal(storage, verifier)
        val original = assertNotNull(first.next())
        assertFailsWith<IllegalStateException> { complete(first, original) { storage.ambiguous = true } }
        assertFailsWith<IllegalStateException> { first.noUnresolvedRecords() }
        val restarted = journal(Storage(storage.box), verifier)
        assertNull(restarted.next())
        verifier.verified = true
        assertEquals(original, assertNotNull(restarted.oldest()).sequence.attemptId)
    }

    @Test fun malformedStoredCandidateCannotBePromoted(): Unit = runBlocking {
        val verifier = Verifier().also { it.verified = true }
        val malformed = listOf(
            """{"version":2,"watermark":0,"pending":{"attempt":"a","questions":["q1","q1"],"answers":["q1","q1"],"activeMillis":1,"sequence":null},"lastAcknowledged":null,"active":null}""",
            """{"version":2,"watermark":0,"pending":{"attempt":"a","questions":["q1","q2"],"answers":["q1"],"activeMillis":1,"sequence":null},"lastAcknowledged":null,"active":null}"""
        )
        for (record in malformed) {
            assertFailsWith<IllegalArgumentException> { journal(Storage(Box(record)), verifier).oldest() }
        }
    }

    @Test fun legacyUnverifiedIdentityIsRetainedWithoutReallocation(): Unit = runBlocking {
        val questionsJson = questions.joinToString(",") { "\"$it\"" }
        val raw = """{"version":2,"watermark":0,"pending":null,"lastAcknowledged":null,"active":{"attempt":"legacy-attempt","questions":[$questionsJson]}}"""
        val box = Box(raw)
        val journal = journal(Storage(box), Verifier())
        assertNull(journal.next())
        assertFalse(journal.noUnresolvedRecords())
        assertEquals(raw, box.record)
    }

    @Test fun authorizedAbandonmentAllowsTheNextBoundAttempt(): Unit = runBlocking {
        val journal = journal(Storage(), Verifier())
        val tracker = journal.newTracker { it in questions }
        val delegate = journal.eventDelegate { it in questions }
        val owner = Any()
        val old = assertNotNull(journal.next())
        tracker.environment(0, true, false)
        assertTrue(tracker.started(0, old, questions))
        delegate.started(old, questions)
        assertTrue(tracker.visible(0, old, owner))
        assertTrue(tracker.suspended(1, old, owner))
        assertTrue(tracker.abandoned(2, old, owner))
        delegate.abandoned(old, owner)
        val next = assertNotNull(journal.next())
        assertTrue(tracker.started(3, next, questions))
        delegate.started(next, questions)
    }

    @Test fun newNonqualifyingAttemptCannotRevivePriorOpportunity(): Unit = runBlocking {
        val verifier = Verifier().also { it.verified = true }
        val journal = journal(Storage(), verifier)
        complete(journal, assertNotNull(journal.next()))
        val first = assertNotNull(journal.oldest())
        assertTrue(journal.acknowledge(first, PolicyRecordResult.COUNTED))
        assertTrue(journal.authorizationCurrent(first))
        val next = assertNotNull(journal.next())
        val tracker = journal.newTracker { it in questions }
        val delegate = journal.eventDelegate { it in questions }
        val owner = Any()
        tracker.environment(0, true, false)
        tracker.started(0, next, questions)
        delegate.started(next, questions)
        tracker.visible(0, next, owner)
        assertTrue(tracker.completed(1, next, owner))
        delegate.completed(next, owner)
        assertFalse(journal.authorizationCurrent(first))
    }
}
