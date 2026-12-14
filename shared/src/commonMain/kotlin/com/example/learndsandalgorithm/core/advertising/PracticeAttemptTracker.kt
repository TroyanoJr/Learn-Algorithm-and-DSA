package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.presentation.practice.PracticeActiveTime

/**
 * A candidate is not a durable completion or sequence-authority proof. Normal return must mean
 * the producer has durably accepted this exact candidate; a throw may be an ambiguous write.
 */
fun interface PracticeCandidateSink { fun submit(candidate: PracticeCompletion) }

/**
 * Process-owned evidence accumulator. Inputs must be serialized in observed order with timestamps
 * captured at the source, including every lifecycle and fullscreen boundary. On restoration the
 * open interval is discarded; a new process cannot reconstruct evidence from UI state. The sink
 * must durably verify and bind the exact candidate before setting confirmed=true for V5 delivery.
 * The validator must reject unknown, malformed or unauthorized canonical questions and reflect
 * revocations; accepting an ID based only on its shape is insufficient outside test fixtures.
 */
class PracticeAttemptTracker(
    private val questionValid: (String) -> Boolean,
    private val sink: PracticeCandidateSink
) {
    private data class Attempt(
        val id: String, val questions: List<String>, val answered: MutableSet<String>,
        val time: PracticeActiveTime, var visibleOwner: Any? = null,
        val retiredOwners: MutableList<Any> = mutableListOf(), var suspendedOwner: Any? = null,
        var pendingRestorationOwner: Any? = null, var pendingRestorationVisible: Boolean = false
    )
    private var attempt: Attempt? = null
    private var foreground = false
    private var fullscreen = true
    private var observationsReliable = false
    private var lastTimestamp: Long? = null
    private val implicitOwner = Any()
    private var pendingCandidate: PracticeCompletion? = null

    /** Copy only; a failed handoff never changes the identity or contents retained for retry. */
    fun pending(): PracticeCompletion? = pendingCandidate?.let {
        it.copy(questionIds = it.questionIds.toList(), answeredIds = it.answeredIds.toList())
    }

    /** Caller serializes retries with event delivery. A throw retains the exact original candidate. */
    fun retryPending(): Boolean {
        val candidate = pendingCandidate ?: return true
        sink.submit(candidate.copy(questionIds = candidate.questionIds.toList(), answeredIds = candidate.answeredIds.toList()))
        if (pendingCandidate === candidate) pendingCandidate = null
        return pendingCandidate == null
    }

    private fun ordered(now: Long): Boolean {
        val previous = lastTimestamp
        if (now < 0 || (previous != null && now < previous)) {
            loseObservation()
            attempt = null
            return false
        }
        lastTimestamp = now
        return true
    }

    private fun tick(now: Long, attempting: Boolean) {
        attempt?.let { it.time.boundary(now, foreground && observationsReliable, attempting && it.visibleOwner != null && it.pendingRestorationOwner == null, fullscreen) }
    }

    /** Call once the platform has established a complete boundary stream, and on every change. */
    fun environment(now: Long, foreground: Boolean, fullscreen: Boolean) {
        if (!ordered(now)) return
        tick(now, true)
        this.foreground = foreground
        this.fullscreen = fullscreen
        observationsReliable = true
        tick(now, true)
    }

    /** A missed or unordered boundary invalidates the open interval until a new verified boundary. */
    private fun loseObservation() {
        observationsReliable = false
        attempt?.time?.invalidateInterval()
    }

    fun observationLost(now: Long) {
        if (!ordered(now)) return
        loseObservation()
    }

    fun started(now: Long, id: String, questions: List<String>, replacesId: String? = null, replacementOwner: Any? = null): Boolean {
        if (pendingCandidate != null) return false
        if (id.isBlank() || id != id.trim() || id.length > MAX_ID_LENGTH || questions.isEmpty() || questions.toSet().size != questions.size ||
            questions.any { it.isBlank() || it != it.trim() || it.length > MAX_ID_LENGTH || !questionValid(it) }) return false
        val current = attempt
        if (current != null && current.id == id) {
            return false
        }
        if (current != null) {
            val owner = current.pendingRestorationOwner ?: current.visibleOwner ?: current.suspendedOwner
            if (replacesId != current.id || replacementOwner == null || owner !== replacementOwner) return false
        }
        if (now < 0 || (lastTimestamp != null && now < lastTimestamp!!)) { loseObservation(); return false }
        if (!ordered(now)) return false
        attempt?.time?.invalidateInterval()
        attempt = Attempt(id, questions.toList(), mutableSetOf(), PracticeActiveTime())
        tick(now, true)
        return true
    }

    /** Saved UI claims cannot recreate missing producer evidence or make a different attempt valid. */
    fun restored(now: Long, id: String, questions: List<String>, restorationOwner: Any? = null, previousOwner: Any? = null): Boolean {
        val current = attempt ?: return false
        if (current.id != id) return false
        if (current.visibleOwner != null) {
            if (previousOwner !== current.visibleOwner || restorationOwner == null || current.pendingRestorationOwner != null || current.questions != questions) return false
            if (!ordered(now)) return false
            current.time.invalidateInterval()
            current.pendingRestorationOwner = restorationOwner
            current.pendingRestorationVisible = false
            return true
        }
        if (current.pendingRestorationOwner != null || current.questions != questions ||
            (previousOwner != null && previousOwner !== current.suspendedOwner)) return false
        if (!ordered(now)) return false
        current.time.invalidateInterval()
        if (restorationOwner != null) {
            current.retiredOwners.removeAll { it === restorationOwner }
            current.suspendedOwner = restorationOwner
            current.pendingRestorationOwner = restorationOwner
            current.pendingRestorationVisible = false
        }
        return true
    }

    fun visible(now: Long, id: String, owner: Any = implicitOwner): Boolean {
        val current = attempt ?: return false
        if (current.id != id) return false
        val expected = current.pendingRestorationOwner
        if (expected != null && expected !== owner) return false
        if (current.retiredOwners.any { it === owner }) return false
        if (current.visibleOwner != null) {
            if (expected !== owner || current.pendingRestorationVisible) return false
            if (!ordered(now)) return false
            current.pendingRestorationVisible = true
            return true
        }
        if (!ordered(now)) return false
        current.visibleOwner = owner
        current.suspendedOwner = null
        current.pendingRestorationOwner = null
        current.pendingRestorationVisible = false
        tick(now, true)
        return true
    }

    fun suspended(now: Long, id: String, owner: Any = implicitOwner): Boolean {
        val current = attempt ?: return false
        if (current.id != id) return false
        if (current.visibleOwner !== owner) {
            if (current.pendingRestorationOwner !== owner || !current.pendingRestorationVisible) return false
            if (!ordered(now)) return false
            current.visibleOwner?.let { old -> if (current.retiredOwners.none { it === old }) current.retiredOwners.add(old) }
            current.time.invalidateInterval()
            current.visibleOwner = null
            current.suspendedOwner = owner
            current.pendingRestorationVisible = false
            if (current.retiredOwners.none { it === owner }) current.retiredOwners.add(owner)
            return true
        }
        if (!ordered(now)) return false
        if (current.retiredOwners.none { it === owner }) current.retiredOwners.add(owner)
        current.time.invalidateInterval(); current.visibleOwner = null
        val pending = current.pendingRestorationOwner
        current.suspendedOwner = pending ?: owner
        if (pending === owner) current.retiredOwners.removeAll { it === pending }
        if (pending != null && current.pendingRestorationVisible) {
            current.retiredOwners.removeAll { it === pending }
            current.visibleOwner = pending
            current.suspendedOwner = null
            current.pendingRestorationOwner = null
            current.pendingRestorationVisible = false
            tick(now, true)
        }
        return true
    }

    fun answered(now: Long, id: String, questionId: String, owner: Any = implicitOwner): Boolean {
        val current = attempt ?: return false
        val authorized = if (current.pendingRestorationOwner != null)
            current.pendingRestorationVisible && current.pendingRestorationOwner === owner else current.visibleOwner === owner
        if (!authorized || current.id != id || questionId !in current.questions || questionId in current.answered) return false
        if (!ordered(now)) return false
        return current.answered.add(questionId)
    }

    fun completed(now: Long, id: String, owner: Any = implicitOwner): Boolean {
        val current = attempt ?: return false
        val authorized = if (current.pendingRestorationOwner != null)
            current.pendingRestorationVisible && current.pendingRestorationOwner === owner else current.visibleOwner === owner
        if (current.id != id || !authorized) return false
        if (!ordered(now)) return false
        tick(now, false)
        val elapsed = current.time.freeze()
        attempt = null
        if (observationsReliable && foreground && !fullscreen && current.answered.size == current.questions.size && current.questions.all { questionValid(it) }) {
            pendingCandidate = PracticeCompletion(id, current.questions.toList(), current.questions.filter { it in current.answered },
                elapsed, completed = true, confirmed = false)
            retryPending()
        }
        return true
    }

    fun abandoned(now: Long, id: String, owner: Any = implicitOwner): Boolean {
        val current = attempt ?: return false
        val activeOwner = current.pendingRestorationOwner ?: current.visibleOwner ?: current.suspendedOwner
        if (current.id != id || activeOwner !== owner) return false
        if (!ordered(now)) return false
        current.time.invalidateInterval(); attempt = null
        return true
    }
}
