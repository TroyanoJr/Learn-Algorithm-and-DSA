package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.data.repository.SettingsProgressRepository
import com.russhwolf.settings.MapSettings
import com.russhwolf.settings.Settings
import kotlin.test.*

class PracticeHistoryStoreTest {
    private fun ticket(store: PracticeHistoryStore, id: String, topic: String? = "arrays", total: Int = 5) =
        PracticeHistoryTicket(store.nextGeneration(), id, topic, total)
    private fun result(ticket: PracticeHistoryTicket, score: Int = 2, time: Long = 100L) =
        PracticeResult(ticket.attemptId, ticket.topicId, score, ticket.total, time)
    private fun record(store: PracticeHistoryStore, id: String, topic: String? = "arrays", score: Int = 2, total: Int = 5): PracticeResult {
        val t = ticket(store, id, topic, total)
        assertTrue(store.beginFresh(t))
        return result(t, score).also { assertTrue(store.complete(t, it)) }
    }

    @Test fun emptyInstallAndColdRestartRetainResultsWithoutDuplicates() {
        val settings = MapSettings()
        val store = PracticeHistoryStore(settings)
        assertEquals(PracticeHistorySnapshot(), store.snapshot())
        val t = ticket(store, "one")
        assertTrue(store.beginFresh(t))
        assertEquals(PracticeHistorySnapshot(), store.snapshot()) // start/abandon is not completion
        val r = result(t)
        assertTrue(store.complete(t, r))
        val restarted = PracticeHistoryStore(settings)
        assertTrue(restarted.complete(t, r))
        assertFalse(restarted.complete(t, r.copy(correct = 0)))
        assertFalse(restarted.beginFresh(t))
        assertEquals(listOf(r), restarted.snapshot().recent)
        assertEquals(mapOf("arrays" to r), restarted.snapshot().best)
    }

    @Test fun staleCompletionCannotReplaceNewAttemptOrReopenAfterReset() {
        val store = PracticeHistoryStore(MapSettings())
        val a = ticket(store, "a"); assertTrue(store.beginFresh(a))
        val b = ticket(store, "b", null); assertTrue(store.beginFresh(b))
        assertFalse(store.beginFresh(a)); assertFalse(store.complete(a, result(a)))
        assertTrue(store.complete(b, result(b)))
        store.reset()
        assertFalse(store.beginFresh(a)); assertFalse(store.beginFresh(b)); assertFalse(store.complete(b, result(b)))
        assertEquals(PracticeHistorySnapshot(), store.snapshot())
        val c = ticket(store, "c"); assertTrue(store.beginFresh(c)); assertTrue(store.complete(c, result(c)))
        assertEquals(listOf(result(c)), store.snapshot().recent)
    }

    @Test fun abandonmentAndUncommittedStartInvalidateTickets() {
        val store = PracticeHistoryStore(MapSettings())
        val a = ticket(store, "a"); assertTrue(store.beginFresh(a)); store.abandon(a)
        assertFalse(store.beginFresh(a)); assertFalse(store.complete(a, result(a)))
        val b = ticket(store, "b"); store.abandon(b) // reservation exists but begin did not write
        assertFalse(store.beginFresh(b)); assertFalse(store.complete(b, result(b)))
        assertEquals(PracticeHistorySnapshot(), store.snapshot())
    }

    @Test fun recentWindowDoesNotIncludeOlderBestAndQuickNeverCreatesTopicResult() {
        val store = PracticeHistoryStore(MapSettings())
        val best = record(store, "one", score = 4, total = 5)
        record(store, "two", score = 1, total = 2)
        val three = record(store, "three", null, total = 8)
        val four = record(store, "four", null, total = 8)
        assertEquals(listOf(four, three), store.snapshot().recent)
        assertEquals(mapOf("arrays" to best), store.snapshot().best)
    }

    @Test fun bindingRejectsWrongTopicAndDenominator() {
        val store = PracticeHistoryStore(MapSettings())
        val t = ticket(store, "one"); assertTrue(store.beginFresh(t))
        assertFails { store.complete(t, result(t).copy(topicId = "trees")) }
        assertFails { store.complete(t, result(t).copy(total = 8)) }
        assertEquals(PracticeHistorySnapshot(), store.snapshot())
        assertTrue(store.complete(t, result(t, 0)))
        assertEquals(0, store.snapshot().best.getValue("arrays").correct)
    }

    @Test fun uncertainCommittedWriteRecoversWithOriginalTicketAndDate() {
        val backing = MapSettings()
        var mode = 0
        var unreadable = false
        val settings = object : Settings by backing {
            override fun putString(key: String, value: String) {
                if (mode == 1) error("before write")
                backing.putString(key, value)
                if (mode == 2) error("committed then threw")
                if (mode == 3) { unreadable = true; error("uncertain") }
            }
            override fun getStringOrNull(key: String): String? {
                if (unreadable) error("read unavailable")
                return backing.getStringOrNull(key)
            }
        }
        val store = PracticeHistoryStore(settings)
        val t = ticket(store, "uncertain")
        mode = 2; assertTrue(store.beginFresh(t))
        val r = result(t, time = 1234L)
        mode = 3; assertFails { store.complete(t, r) }
        unreadable = false; mode = 0
        assertTrue(PracticeHistoryStore(settings).complete(t, r))
        assertEquals(listOf(r), store.snapshot().recent)
        val next = ticket(store, "before")
        mode = 1; assertFails { store.beginFresh(next) }
        mode = 0; assertTrue(store.beginFresh(next)); assertTrue(store.complete(next, result(next)))
        assertEquals(2, store.snapshot().recent.size)
    }

    @Test fun repositoryResetClearsHistoryAndKeepsCommercialAndPreferenceKeys() {
        val settings = MapSettings().apply { putString("purchase_entitlement", "keep"); putString("default_playback_speed", "1.5") }
        val repo = SettingsProgressRepository(settings)
        val store = repo.practiceHistory
        record(store, "completed")
        val active = ticket(store, "active"); assertTrue(store.beginFresh(active))
        repo.resetProgress()
        assertEquals(PracticeHistorySnapshot(), PracticeHistoryStore(settings).snapshot())
        assertFalse(store.complete(active, result(active))); assertFalse(store.beginFresh(active))
        assertEquals("keep", settings.getString("purchase_entitlement", ""))
        assertEquals("1.5", settings.getString("default_playback_speed", ""))
    }

    @Test fun corruptDataAndWriteFailuresDoNotFabricateEmptyHistory() {
        val backing = MapSettings().apply { putString("practice_history_v1", "broken") }
        val store = PracticeHistoryStore(backing)
        assertFails { store.snapshot() }; assertFails { store.reset() }
        assertEquals("broken", backing.getString("practice_history_v1", ""))
    }
}
