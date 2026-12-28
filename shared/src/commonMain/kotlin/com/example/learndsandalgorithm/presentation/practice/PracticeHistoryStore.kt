package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.data.repository.educationalWriteLock
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** A fresh, canonical quiz start issues a generation-bound ticket. Restoration never issues one. */
@Serializable
internal data class PracticeHistoryTicket(val generation: Long, val attemptId: String, val topicId: String?, val total: Int) {
    val valid: Boolean get() = generation > 0 && attemptId.isNotBlank() && attemptId == attemptId.trim() &&
        attemptId.length <= 128 && (topicId == null || (topicId.isNotBlank() && topicId == topicId.trim())) && total > 0
    fun matches(result: PracticeResult): Boolean = result.valid && result.attemptId == attemptId &&
        result.topicId == topicId && result.total == total
}

@Serializable
internal data class PracticeHistoryRecord(
    val version: Int = 1,
    val generation: Long = 0,
    val active: PracticeHistoryTicket? = null,
    val recent: List<PracticeResult> = emptyList(),
    val best: List<PracticeResult> = emptyList()
) {
    fun checked(): PracticeHistoryRecord {
        require(version == 1 && generation >= recent.size.toLong() && generation >= best.size.toLong() && recent.size <= 2 && best.size <= 64 &&
            recent.all { it.valid && it.attemptId.length <= 128 } && best.all { it.valid && it.attemptId.length <= 128 && it.topicId != null } &&
            recent.map { it.attemptId }.distinct().size == recent.size && best.map { it.topicId }.distinct().size == best.size &&
            best.map { it.attemptId }.distinct().size == best.size &&
            recent.all { r -> best.none { b -> b.attemptId == r.attemptId && b != r } } &&
            recent.filter { it.topicId != null }.all { r -> best.any { b -> b.topicId == r.topicId &&
                b.correct.toLong() * r.total >= r.correct.toLong() * b.total } } &&
            (active == null || (active.valid && active.generation == generation && recent.none { it.attemptId == active.attemptId } && best.none { it.attemptId == active.attemptId })))
        return this
    }
    fun begin(ticket: PracticeHistoryTicket): PracticeHistoryRecord? {
        require(ticket.valid)
        if (active == ticket) return this
        if (generation == Long.MAX_VALUE || ticket.generation != generation + 1 ||
            recent.any { it.attemptId == ticket.attemptId } || best.any { it.attemptId == ticket.attemptId }) return null
        return copy(generation = ticket.generation, active = ticket)
    }
    fun complete(ticket: PracticeHistoryTicket, result: PracticeResult): PracticeHistoryRecord? {
        require(ticket.valid && ticket.matches(result))
        if (generation != ticket.generation) return null
        if (active == null) return takeIf { recent.firstOrNull() == result }
        if (active != ticket) return null
        val nextBest = bestTopicResults(best + result).values.toList()
        check(nextBest.size <= 64) { "Practice history topic limit reached" }
        return copy(active = null, recent = (listOf(result) + recent).take(2), best = nextBest)
    }
    fun abandon(ticket: PracticeHistoryTicket): PracticeHistoryRecord {
        require(ticket.valid)
        // If a fresh begin failed before committing, invalidate its reserved generation too.
        return when {
            active == ticket -> copy(active = null, generation = nextGeneration())
            generation < Long.MAX_VALUE && ticket.generation == generation + 1 -> copy(active = null, generation = ticket.generation)
            else -> this
        }
    }
    fun reset(): PracticeHistoryRecord = PracticeHistoryRecord(generation = nextGeneration())
    fun nextGeneration(): Long { check(generation < Long.MAX_VALUE); return generation + 1 }
}

internal data class PracticeHistorySnapshot(val recent: List<PracticeResult> = emptyList(), val best: Map<String, PracticeResult> = emptyMap())

/** A bounded local summary, separate from advertising identities/accounting and lesson XP. */
class PracticeHistoryStore(private val settings: Settings = Settings()) {
    private val json = Json { encodeDefaults = true }
    private fun checkResetNotPending() {
        val key = "educational_progress_v2"
        val raw = settings.getStringOrNull(key) ?: run {
            check(key !in settings.keys) { "Educational progress is unreadable" }
            return
        }
        val root = json.parseToJsonElement(raw).jsonObject
        check(root["version"]?.jsonPrimitive?.intOrNull == 2) { "Unknown educational progress version" }
        val marker = requireNotNull(root["resetPending"]) { "Educational reset marker is missing" }
        check(marker.jsonPrimitive.booleanOrNull == false) { "Progress reset is pending" }
    }
    private fun read(): PracticeHistoryRecord {
        val raw = settings.getStringOrNull(KEY) ?: run {
            check(KEY !in settings.keys) { "Practice history is unreadable" }
            return PracticeHistoryRecord()
        }
        return json.decodeFromString<PracticeHistoryRecord>(raw).checked()
    }
    private fun write(value: PracticeHistoryRecord) {
        value.checked()
        try { settings.putString(KEY, json.encodeToString(value)) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val observed = try { read() } catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { null }
            if (observed == value) return
            throw e
        }
        check(read() == value) { "Practice history write could not be verified" }
    }
    internal fun snapshot(): PracticeHistorySnapshot = lock.withLock {
        checkResetNotPending()
        val value = read()
        PracticeHistorySnapshot(value.recent, bestTopicResults(value.best))
    }
    internal fun nextGeneration(): Long = lock.withLock { checkResetNotPending(); read().nextGeneration() }
    internal fun beginFresh(ticket: PracticeHistoryTicket): Boolean = lock.withLock {
        checkResetNotPending()
        val current = read()
        val next = current.begin(ticket) ?: return@withLock false
        if (next != current) write(next)
        true
    }
    internal fun complete(ticket: PracticeHistoryTicket, result: PracticeResult): Boolean = lock.withLock {
        checkResetNotPending()
        val current = read()
        val next = current.complete(ticket, result) ?: return@withLock false
        if (next != current) write(next)
        true
    }
    internal fun abandon(ticket: PracticeHistoryTicket) = lock.withLock {
        checkResetNotPending()
        val current = read()
        val next = current.abandon(ticket)
        if (next != current) write(next)
    }
    internal fun reset() = lock.withLock { write(read().reset()) }
    internal fun resetTo(generation: Long) = lock.withLock {
        val current = read()
        val empty = PracticeHistoryRecord(generation = generation)
        if (current == empty) return@withLock
        check(current.generation < Long.MAX_VALUE && generation == current.generation + 1) { "Practice reset generation conflict" }
        write(empty)
    }
    companion object {
        private const val KEY = "practice_history_v1"
        private val lock = educationalWriteLock
    }
}
