package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.data.mock.mockProgress
import com.example.learndsandalgorithm.domain.model.Progress
import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.Required
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class StoredProgress(val version: Int, val completed: Set<String>, val totalXp: Int)

@Serializable
private data class EducationalProgressV2(
    @Required val version: Int = 2,
    @Required val completed: Set<String> = emptySet(),
    @Required val totalXp: Int = 0,
    @Required val streak: StudyStreakRecord? = null,
    @Required val resetGeneration: Long = 0,
    @Required val quizSequence: Long = 0,
    @Required val activeQuiz: QuizStudyTicket? = null,
    @Required val lastQuiz: QuizStudyTicket? = null,
    @Required val resetPending: Boolean = false,
    @Required val historyResetGeneration: Long? = null
)

/** An unconfirmed event is recoverable in this process only. The authoritative record itself
 * is the durable commit, not a second key that could disagree with the XP/streak transaction. */
private class CapturedStudy(val millis: Long, val day: Long, val localDayAt: (Long) -> Long) {
    fun apply(previous: StudyStreakRecord?): StudyStreakRecord? {
        val event = StudyStreakEvent(millis, day, previous, previous?.let { localDayAt(it.lastMillis) })
        return when (val result = applyStudyStreakEvent(previous, event)) {
            is StudyStreakTransition.Accepted -> result.streak
            StudyStreakTransition.Rejected -> previous
            StudyStreakTransition.Conflict -> error("Study event predecessor could not be reconciled")
        }
    }
}

private data class LiveQuizReservation(val storage: Any, val ticket: QuizStudyTicket)
private sealed class PendingStudy(val storage: Any, val generation: Long?, val capture: CapturedStudy) {
    class Lesson(storage: Any, generation: Long?, capture: CapturedStudy, val id: String, val xp: Int) :
        PendingStudy(storage, generation, capture)
    class Quiz(storage: Any, capture: CapturedStudy, val ticket: QuizStudyTicket) :
        PendingStudy(storage, ticket.resetGeneration, capture)
}

class SettingsProgressRepository(
    private val settings: Settings = defaultSettings,
    private val studyClock: StudyClock = SystemStudyClock,
    // Distinct adapters over one backing store must explicitly share this identity.
    private val storageIdentity: Any = settings
) : ProgressRepository {
    override val practiceHistory = com.example.learndsandalgorithm.presentation.practice.PracticeHistoryStore(settings)
    override val supportsDurableQuizStudy: Boolean get() = true

    override fun resetProgress() {
        progressWriteLock.withLock {
            // Never replace unreadable or corrupt progress with an empty record.
            val current = readEducational()
            check(current.resetGeneration < Long.MAX_VALUE) { "Progress reset generation exhausted" }
            // The marker revokes study tickets before any separate-key cleanup. Readers must
            // complete the interrupted reset before exposing educational data again.
            val pending = current.copy(resetGeneration = current.resetGeneration + 1,
                quizSequence = 0, activeQuiz = null, lastQuiz = null, resetPending = true,
                historyResetGeneration = practiceHistory.nextGeneration())
            writeEducational(pending)
            // Do not discard per-session generation bindings: a stale retry must not mint a new event.
            finishPendingReset(pending)
        }
    }

    companion object {
        private const val KEY_PROGRESS_RECORD = "lesson_progress_v1"
        private const val KEY_EDUCATIONAL = "educational_progress_v2"
        private const val KEY_STREAK = "study_streak_v1"
        private const val KEY_COMPLETED_LESSON_IDS = "completed_lesson_ids"
        private const val KEY_TOTAL_XP = "total_xp"
        private const val KEY_PREFIX_LESSON_ANSWERS = "lesson_answers_"
        private val progressWriteLock = educationalWriteLock
        private val defaultSettings by lazy { Settings() }
        // Only unresolved captures are retained globally. All access uses educationalWriteLock.
        private val pendingStudies = mutableListOf<PendingStudy>()
        private val liveQuizReservations = mutableListOf<LiveQuizReservation>()
        private val pendingQuizAbandons = mutableListOf<LiveQuizReservation>()
        private const val MAX_PENDING_PER_STORE = 128
        private const val MAX_PENDING_PROCESS = 512
    }

    override fun getProgress(): Progress {
        val completedCount = getCompletedLessonIds().size
        return mockProgress.copy(
            overallProgress = completedCount
        )
    }

    override fun updateLessonProgress(lessonId: String, isCompleted: Boolean) {
        if (isCompleted && lessonId.isNotBlank()) {
            check(markLessonCompleted(lessonId, 0) != CompletionResult.Unconfirmed) { "Progress completion was not confirmed" }
        }
    }

    private val json = Json { encodeDefaults = true }
    private var lastObservedGeneration: Long? = null
    // Per-session bindings survive a reset until a fresh authorized lesson is installed.
    private val lessonGenerations = mutableMapOf<String, Long?>()
    private val uncapturedLessons = mutableSetOf<String>()
    private var uncapturedQuiz: QuizStudyTicket? = null

    override fun prepareLessonStudy(lessonId: String) = progressWriteLock.withLock {
        // The authorized loader just read completed IDs and answers. No extra storage I/O here.
        val generation = lastObservedGeneration
        uncapturedLessons.remove(lessonId)
        lessonGenerations[lessonId] = generation
        Unit
    }

    private fun captureStudy(): CapturedStudy {
        val now = studyClock.nowMillis()
        val localDayAt = studyClock.snapshotLocalDay()
        return CapturedStudy(now, localDayAt(now), localDayAt)
    }

    private fun enqueue(pending: PendingStudy) {
        check(pendingStudies.size < MAX_PENDING_PROCESS &&
            pendingStudies.count { it.storage === storageIdentity } < MAX_PENDING_PER_STORE) {
            "Unconfirmed study queue is full"
        }
        pendingStudies.add(pending)
    }

    private fun liveReservation(): QuizStudyTicket? = liveQuizReservations.firstOrNull { it.storage === storageIdentity }?.ticket
    private fun clearReservation() { liveQuizReservations.removeAll { it.storage === storageIdentity } }
    private fun rememberReservation(ticket: QuizStudyTicket) {
        clearReservation()
        check(liveQuizReservations.size < MAX_PENDING_PROCESS) { "Live study reservation limit reached" }
        liveQuizReservations.add(LiveQuizReservation(storageIdentity, ticket))
    }
    private fun reconcileAbandonment(record: EducationalProgressV2): EducationalProgressV2 {
        var current = record
        while (true) {
            val revoked = pendingQuizAbandons.firstOrNull { it.storage === storageIdentity } ?: return current
            if (current.activeQuiz == revoked.ticket) {
                val next = current.copy(activeQuiz = null)
                writeEducational(next)
                current = next
            }
            pendingQuizAbandons.remove(revoked)
        }
    }

    private data class Reconciled(val record: EducationalProgressV2, val lessonResult: CompletionResult? = null)

    /** Drain in capture order before any later study mutation. Exact persisted identities
     * resolve uncertain writes; a reset generation change discards stale intents. */
    private fun reconcilePending(target: PendingStudy? = null): Reconciled {
        var current = reconcileAbandonment(readEducational())
        var targetResult: CompletionResult? = null
        while (true) {
            val pending = pendingStudies.firstOrNull { it.storage === storageIdentity } ?: break
            val generation = pending.generation
            // An unknown generation can only be safely bound to the initial generation. A
            // reset observed before recovery makes such an event unprovable and it is rejected.
            if ((generation ?: 0L) != current.resetGeneration) {
                pendingStudies.remove(pending)
                if (pending === target) return Reconciled(current, CompletionResult.Unconfirmed)
                continue
            }
            when (pending) {
                is PendingStudy.Lesson -> {
                    if (pending.id in current.completed) {
                        if (pending === target) targetResult = CompletionResult.AlreadyCompleted
                    } else {
                        val total = (current.totalXp.toLong() + pending.xp.coerceAtLeast(0))
                            .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        val next = current.copy(completed = current.completed + pending.id,
                            totalXp = total, streak = pending.capture.apply(current.streak))
                        writeEducational(next)
                        if (pending === target) targetResult = CompletionResult.Completed(pending.id, total - current.totalXp)
                        current = next
                    }
                }
                is PendingStudy.Quiz -> {
                    val ticket = pending.ticket
                    val live = liveReservation() == ticket
                    // If the fresh start write was never confirmed, the live reservation can
                    // finish it only while its exact next sequence and generation still match.
                    val validLive = live && current.quizSequence < Long.MAX_VALUE &&
                        current.quizSequence + 1 == ticket.sequence
                    if (current.lastQuiz != ticket && (current.activeQuiz == ticket || validLive)) {
                        val next = current.copy(streak = pending.capture.apply(current.streak),
                            quizSequence = ticket.sequence, activeQuiz = null, lastQuiz = ticket)
                        writeEducational(next)
                        current = next
                    }
                    if (live) clearReservation()
                }
            }
            pendingStudies.remove(pending)
            if (pending === target) break
        }
        return Reconciled(current, targetResult)
    }

    override fun recoverPendingStudy(): Boolean = progressWriteLock.withLock {
        try { reconcilePending(); true }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { false }
    }

    override fun currentStudyStreak(): Int = progressWriteLock.withLock {
        val record = readEducational().streak ?: return@withLock 0
        val now = studyClock.nowMillis()
        val today = studyClock.localDay(now)
        if (now < record.lastMillis || today < record.lastDay ||
            (today > record.lastDay && today != record.lastDay + 1)) 0 else record.count
    }

    override fun recordStudyDay() = progressWriteLock.withLock {
        val capture = captureStudy()
        val current = reconcilePending().record
        val next = capture.apply(current.streak)
        if (next == current.streak) {
            val previous = current.streak ?: return@withLock false
            return@withLock capture.millis >= previous.lastMillis && capture.day == previous.lastDay
        }
        writeEducational(current.copy(streak = next))
        true
    }

    private fun readStreak(): StudyStreakRecord? {
        val raw = settings.getStringOrNull(KEY_STREAK) ?: run {
            check(KEY_STREAK !in settings.keys) { "Study streak is unreadable" }
            return null
        }
        return json.decodeFromString<StudyStreakRecord>(raw).also { require(it.count > 0) }
    }

    private fun decode(raw: String): StoredProgress {
        val record = json.decodeFromString<StoredProgress>(raw)
        require(record.version == 1 && record.totalXp >= 0 && record.completed.none { it.isBlank() || it != it.trim() }) {
            "Invalid stored progress"
        }
        return record
    }

    private fun readProgress(): StoredProgress {
        val record = readEducational()
        return StoredProgress(1, record.completed, record.totalXp)
    }

    private fun checkedEducational(raw: String): EducationalProgressV2 =
        json.decodeFromString<EducationalProgressV2>(raw).also { record ->
            require(record.version == 2 && record.totalXp >= 0 && record.resetGeneration >= 0 &&
                record.quizSequence >= 0 && record.completed.none { it.isBlank() || it != it.trim() } &&
                listOfNotNull(record.activeQuiz, record.lastQuiz).all {
                    it.resetGeneration == record.resetGeneration && it.sequence in 1..record.quizSequence && it.valid
                } &&
                (record.activeQuiz == null || record.activeQuiz.sequence == record.quizSequence) &&
                (record.lastQuiz == null || record.activeQuiz == null || record.lastQuiz.sequence < record.activeQuiz.sequence) &&
                (record.streak == null || record.streak.count > 0) &&
                (record.resetPending == (record.historyResetGeneration != null)) &&
                (!record.resetPending || (record.activeQuiz == null && record.lastQuiz == null && record.quizSequence == 0L &&
                    record.resetGeneration > 0 && (record.historyResetGeneration ?: 0L) > 0))) { "Invalid educational progress" }
        }

    private fun writeEducational(record: EducationalProgressV2) {
        val encoded = json.encodeToString(record)
        checkedEducational(encoded)
        try { settings.putString(KEY_EDUCATIONAL, encoded) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            val confirmed = try { settings.getStringOrNull(KEY_EDUCATIONAL)?.let(::checkedEducational) == record }
                catch (cancel: CancellationException) { throw cancel } catch (_: Exception) { false }
            if (!confirmed) throw e
            return
        }
        check(settings.getStringOrNull(KEY_EDUCATIONAL)?.let(::checkedEducational) == record) {
            "Educational progress write could not be verified"
        }
    }

    private fun readEducational(): EducationalProgressV2 {
        val current = settings.getStringOrNull(KEY_EDUCATIONAL)
        if (current != null) {
            val record = checkedEducational(current)
            val resolved = if (record.resetPending) finishPendingReset(record) else record
            lastObservedGeneration = resolved.resetGeneration
            return resolved
        }
        check(KEY_EDUCATIONAL !in settings.keys) { "Educational progress is unreadable" }
        val existing = settings.getStringOrNull(KEY_PROGRESS_RECORD)
        val old = if (existing != null) decode(existing) else {
            check(KEY_PROGRESS_RECORD !in settings.keys) { "Stored progress exists but is unreadable" }
            val rawIds = settings.getStringOrNull(KEY_COMPLETED_LESSON_IDS)
            check(rawIds != null || KEY_COMPLETED_LESSON_IDS !in settings.keys) { "Legacy progress is unreadable" }
            val rawXp = settings.getIntOrNull(KEY_TOTAL_XP)
            check(rawXp != null || KEY_TOTAL_XP !in settings.keys) { "Legacy XP is unreadable" }
            StoredProgress(1, rawIds.orEmpty().split(",").map(String::trim).filter { it.isNotBlank() }.toSet(),
                (rawXp ?: 0).coerceAtLeast(0))
        }
        val record = EducationalProgressV2(completed = old.completed, totalXp = old.totalXp, streak = readStreak())
        writeEducational(record)
        lastObservedGeneration = record.resetGeneration
        return record
    }

    private fun finishPendingReset(record: EducationalProgressV2): EducationalProgressV2 {
        check(record.resetPending)
        practiceHistory.resetTo(requireNotNull(record.historyResetGeneration))
        val keys = settings.keys.filter { it == KEY_PROGRESS_RECORD || it == KEY_STREAK || it == KEY_COMPLETED_LESSON_IDS ||
            it == KEY_TOTAL_XP || it.startsWith(KEY_PREFIX_LESSON_ANSWERS) }
        keys.forEach { settings.remove(it) }
        check(settings.keys.none { it == KEY_PROGRESS_RECORD || it == KEY_STREAK || it == KEY_COMPLETED_LESSON_IDS ||
            it == KEY_TOTAL_XP || it.startsWith(KEY_PREFIX_LESSON_ANSWERS) }) { "Progress reset cleanup could not be verified" }
        val empty = EducationalProgressV2(resetGeneration = record.resetGeneration)
        writeEducational(empty)
        lastObservedGeneration = empty.resetGeneration
        pendingStudies.removeAll { it.storage === storageIdentity && it.generation != empty.resetGeneration }
        clearReservation()
        pendingQuizAbandons.removeAll { it.storage === storageIdentity }
        return empty
    }

    override fun completeLessonStudy(lessonId: String, xp: Int): CompletionResult {
        if (lessonId.isBlank() || lessonId != lessonId.trim()) return CompletionResult.Unconfirmed
        return progressWriteLock.withLock {
            try {
                if (lessonId in uncapturedLessons) return@withLock CompletionResult.Unconfirmed
                val hadBinding = lessonGenerations.containsKey(lessonId)
                val generation = if (hadBinding) lessonGenerations[lessonId] else lastObservedGeneration
                val existing = pendingStudies.filterIsInstance<PendingStudy.Lesson>().firstOrNull {
                    it.storage === storageIdentity && it.id == lessonId && it.generation == generation
                }
                val pending = existing ?: run {
                    // Capture before the first potentially failing read. Do not retry the date.
                    val capture = try { captureStudy() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { uncapturedLessons.add(lessonId); throw e }
                    // If no generation has previously been observed, attempt to bind the event
                    // now. A read failure preserves the original capture with an unknown binding.
                    val bound = if (hadBinding) generation ?: 0L else generation ?: try { readEducational().resetGeneration }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { 0L }
                    lessonGenerations[lessonId] = bound
                    val event = PendingStudy.Lesson(storageIdentity, bound, capture, lessonId, xp)
                    try { enqueue(event) } catch (e: Exception) { uncapturedLessons.add(lessonId); throw e }
                    event
                }
                if (pending.xp != xp) return@withLock CompletionResult.Unconfirmed
                val reconciled = reconcilePending(pending)
                val result = reconciled.lessonResult ?: if (lessonId in reconciled.record.completed &&
                    (pending.generation ?: 0L) == reconciled.record.resetGeneration) CompletionResult.AlreadyCompleted
                    else CompletionResult.Unconfirmed
                if (result != CompletionResult.Unconfirmed) lessonGenerations.remove(lessonId)
                result
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { CompletionResult.Unconfirmed }
        }
    }

    override fun beginQuizStudy(attemptId: String, binding: List<String>): QuizStudyTicket? {
        if (!QuizStudyTicket.validIdentity(attemptId, binding)) return null
        return progressWriteLock.withLock {
            val current = reconcilePending().record
            val active = current.activeQuiz
            if (active != null && active.attemptId == attemptId) return@withLock active.takeIf { it.binding == binding }
            if (current.lastQuiz?.attemptId == attemptId || current.quizSequence == Long.MAX_VALUE) return@withLock null
            val ticket = QuizStudyTicket(current.resetGeneration, current.quizSequence + 1, attemptId, binding.toList())
            // Preserve a fresh, authorized start in this process even when its write is uncertain.
            // A saved UI ticket alone never recreates this live proof after process death.
            rememberReservation(ticket)
            uncapturedQuiz = null
            try {
                writeEducational(current.copy(quizSequence = ticket.sequence, activeQuiz = ticket))
                clearReservation()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* Exact reservation remains available for a genuine live final transition. */ }
            ticket
        }
    }

    override fun abandonQuizStudy(ticket: QuizStudyTicket) = progressWriteLock.withLock {
        // Only an unfinished question flow calls this. Never discard an observed finalization.
        if (pendingStudies.any { it is PendingStudy.Quiz && it.storage === storageIdentity && it.ticket == ticket }) return@withLock
        if (liveReservation() == ticket) clearReservation()
        if (!ticket.valid) return@withLock
        if (pendingQuizAbandons.none { it.storage === storageIdentity && it.ticket == ticket }) {
            check(pendingQuizAbandons.size < MAX_PENDING_PROCESS) { "Study revocation limit reached" }
            pendingQuizAbandons.add(LiveQuizReservation(storageIdentity, ticket))
        }
        reconcileAbandonment(readEducational())
        Unit
    }

    override fun isQuizStudyConfirmed(ticket: QuizStudyTicket): Boolean = progressWriteLock.withLock {
        readEducational().lastQuiz == ticket
    }

    override fun hasPendingQuizStudy(ticket: QuizStudyTicket): Boolean = progressWriteLock.withLock {
        pendingStudies.any { it is PendingStudy.Quiz && it.storage === storageIdentity && it.ticket == ticket }
    }

    override fun retryQuizStudy(ticket: QuizStudyTicket): Boolean = progressWriteLock.withLock {
        val pending = pendingStudies.filterIsInstance<PendingStudy.Quiz>().firstOrNull {
            it.storage === storageIdentity && it.ticket == ticket
        }
        if (pending == null) readEducational().lastQuiz == ticket
        else reconcilePending(pending).record.lastQuiz == ticket
    }

    override fun finishQuizStudy(ticket: QuizStudyTicket): Boolean = progressWriteLock.withLock {
        if (!ticket.valid || ticket == uncapturedQuiz ||
            pendingQuizAbandons.any { it.storage === storageIdentity && it.ticket == ticket }) return@withLock false
        val existing = pendingStudies.filterIsInstance<PendingStudy.Quiz>().firstOrNull {
            it.storage === storageIdentity && it.ticket == ticket
        }
        val pending = existing ?: run {
            val capture = try { captureStudy() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { uncapturedQuiz = ticket; throw e }
            val event = PendingStudy.Quiz(storageIdentity, capture, ticket)
            try { enqueue(event) } catch (e: Exception) { uncapturedQuiz = ticket; throw e }
            event
        }
        reconcilePending(pending).record.lastQuiz == ticket
    }

    override fun getCompletedLessonIds(): Set<String> = progressWriteLock.withLock { readProgress().completed }
    override fun getTotalXp(): Int = progressWriteLock.withLock { readProgress().totalXp }

    override fun markLessonCompleted(lessonId: String, xp: Int): CompletionResult {
        if (lessonId.isBlank() || lessonId != lessonId.trim()) return CompletionResult.Unconfirmed
        return progressWriteLock.withLock {
            try {
                val current = reconcilePending().record
                if (lessonId in current.completed) CompletionResult.AlreadyCompleted
                else {
                    val updatedXp = (current.totalXp.toLong() + xp.coerceAtLeast(0).toLong())
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    val updated = current.copy(completed = current.completed + lessonId, totalXp = updatedXp)
                    writeEducational(updated)
                    CompletionResult.Completed(lessonId, updatedXp - current.totalXp)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { CompletionResult.Unconfirmed }
        }
    }

    override fun saveQuestionAnswer(lessonId: String, questionId: String, originalOptionIndex: Int) {
        if (lessonId.isBlank() || questionId.isBlank() || originalOptionIndex < 0) return
        progressWriteLock.withLock {
            val key = KEY_PREFIX_LESSON_ANSWERS + lessonId
            val currentAnswers = getQuestionAnswers(lessonId).toMutableMap()
            currentAnswers[questionId] = originalOptionIndex
            val serialized = currentAnswers.entries.joinToString(",") { "${it.key}:${it.value}" }
            settings.putString(key, serialized)
        }
    }

    override fun getQuestionAnswers(lessonId: String): Map<String, Int> = progressWriteLock.withLock {
        if (lessonId.isBlank()) return@withLock emptyMap()
        readEducational() // Complete an interrupted reset before exposing saved answers.
        val key = KEY_PREFIX_LESSON_ANSWERS + lessonId
        val rawString = settings.getString(key, "")
        if (rawString.isBlank()) return@withLock emptyMap()

        val result = mutableMapOf<String, Int>()
        rawString.split(",").forEach { pairStr ->
            val parts = pairStr.split(":")
            if (parts.size == 2) {
                val qId = parts[0].trim()
                val optIdx = parts[1].trim().toIntOrNull()
                if (qId.isNotBlank() && optIdx != null && optIdx >= 0) {
                    result[qId] = optIdx
                }
            }
        }
        result
    }
}
