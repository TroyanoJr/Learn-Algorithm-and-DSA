package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

interface PracticeCompletionStorage {
    val coordinationKey: Any get() = this
    fun read(): String?
    fun write(record: String)
}

/** Must independently attest the original attempt and evidence, not just the shape of a UI claim.
 * Authorization revocations must be serialized with the final platform invocation boundary. */
interface PracticeEvidenceVerifier {
    suspend fun verifiesOriginal(candidate: PracticeCompletion): Boolean
    suspend fun stillAuthorized(candidate: PracticeCompletion): Boolean
    fun authorizationCurrent(candidate: PracticeCompletion): Boolean
}

interface AtomicPracticeEvidenceVerifier : PracticeEvidenceVerifier {
    fun runIfAuthorized(candidate: PracticeCompletion, action: () -> Unit): Boolean
}

fun interface PracticeAttemptIdentitySource { suspend fun next(): String? }

/** Drain ordered UI events and retry the original durable record before issuing another identity. */
class RecoveringPracticeAttemptIdentitySource(
    private val dispatcher: PracticeAttemptDispatcher,
    private val bridge: PracticeCompletionBridge,
    private val journal: DurablePracticeCompletions
) : PracticeAttemptIdentitySource {
    override suspend fun next(): String? {
        if (!dispatcher.awaitPreviousEvents()) return null
        val result = bridge.deliverOldest()

        if (result != PolicyRecordResult.COUNTED &&
            result != PolicyRecordResult.DUPLICATE &&
            result != PolicyRecordResult.COOLDOWN &&
            result != PolicyRecordResult.UNCONFIRMED
        ) return null

        return journal.next()
    }
}

/** One unresolved tracker candidate is retained before independent verification and allocation. */
class DurablePracticeCompletions(private val storage: PracticeCompletionStorage,
    private val verifier: PracticeEvidenceVerifier, private val processAuthority: AdvertisingProcessAuthority? = null,
    private val newNamespace: () -> String) :
    AtomicPracticeCompletionProducer, PracticeSequenceAuthority, PracticeAttemptIdentitySource {
    @Serializable private data class Entry(val attempt: String, val questions: List<String>, val answers: List<String>,
        val activeMillis: Long, val sequence: Long? = null)
    @Serializable private data class Active(val attempt: String, val questions: List<String>)
    @Serializable private data class State(val version: Int = 5, val watermark: Long = 0,
        val pending: Entry? = null, val lastAcknowledged: Entry? = null, val active: Active? = null,
        val namespace: String? = null, val issued: Long = 0, val issuedUnbound: Boolean = false, val legacy: Boolean = false,
        val migrationBaseline: Long = 0, val issuedOwner: String? = null)
    companion object { private val lock = ReentrantMonitor(); private val failedKeys = mutableSetOf<Any>() }
    private val json = Json { encodeDefaults = true }
    private fun validNamespace(value: String) = value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' }
    private fun issuedId(namespace: String, number: Long) = "practice-$namespace-$number"
    private fun validId(id: String) = id.isNotBlank() && id == id.trim() && id.length <= MAX_ID_LENGTH
    private fun validEntry(entry: Entry) = validId(entry.attempt) && entry.activeMillis >= 0L &&
        entry.questions.isNotEmpty() && entry.questions.toSet().size == entry.questions.size && entry.questions.all(::validId) &&
        entry.answers.size == entry.questions.size && entry.answers.toSet() == entry.questions.toSet() && (entry.sequence == null || entry.sequence > 0)
    private fun Entry.completion(confirmed: Boolean) = PracticeCompletion(attempt, questions.toList(), answers.toList(),
        activeMillis, completed = true, confirmed = confirmed)
    private fun Entry.record(): PendingPracticeCompletion = PendingPracticeCompletion(
        PracticeSequence(checkNotNull(sequence), attempt), completion(confirmed = true))

    private fun load(): State {
        check(storage.coordinationKey !in failedKeys) { "Practice producer storage is unavailable" }
        return load(storage.read())
    }

    private fun load(rawRecord: String?): State {
        check(storage.coordinationKey !in failedKeys) { "Practice producer storage is unavailable" }
        val raw = rawRecord ?: return State()
        require(json.parseToJsonElement(raw).jsonObject.keys.containsAll(setOf("version", "watermark", "pending", "lastAcknowledged", "active")))
        val fields = json.parseToJsonElement(raw).jsonObject.keys
        val decoded = json.decodeFromString<State>(raw)
        val state = when (decoded.version) {
            2 -> decoded.copy(version = 3, legacy = decoded.watermark != 0L || decoded.pending != null || decoded.active != null || decoded.lastAcknowledged != null)
            3 -> { require(fields.containsAll(setOf("namespace", "issued", "issuedUnbound", "legacy"))); decoded }
            4 -> { require(fields.containsAll(setOf("namespace", "issued", "issuedUnbound", "legacy", "migrationBaseline"))); decoded }
            5 -> { require(fields.containsAll(setOf("namespace", "issued", "issuedUnbound", "legacy", "migrationBaseline", "issuedOwner"))); decoded }
            else -> error("Unsupported Practice producer version")
        }
        require(state.issuedOwner == null || validNamespace(state.issuedOwner))
        if (state.version < 5) require(state.issuedOwner == null)
        require(state.watermark >= 0 && state.issued >= 0 && state.migrationBaseline in 0..state.watermark)
        if (state.version < 4) require(state.migrationBaseline == 0L)
        require((state.issued == 0L) == (state.namespace == null))
        require(state.namespace == null || validNamespace(state.namespace))
        require(!state.issuedUnbound || (state.issued > 0 && state.active == null && state.pending == null))
        require((state.watermark == state.migrationBaseline) == (state.lastAcknowledged == null))
        require(state.pending == null || (validEntry(state.pending) && (state.pending.sequence == null ||
            (state.watermark < Long.MAX_VALUE && state.pending.sequence == state.watermark + 1))))
        require(state.lastAcknowledged == null || (validEntry(state.lastAcknowledged) && state.lastAcknowledged.sequence == state.watermark))
        require(state.active == null || (validId(state.active.attempt) && state.active.questions.isNotEmpty() &&
            state.active.questions.toSet().size == state.active.questions.size && state.active.questions.all(::validId) && state.pending == null))
        if (!state.legacy && (state.active != null || state.pending != null)) {
            val namespace = checkNotNull(state.namespace)
            require(state.issued > 0 && (state.active?.attempt ?: state.pending?.attempt) == issuedId(namespace, state.issued))
        }
        if (!state.legacy && state.lastAcknowledged != null) {
            val namespace = checkNotNull(state.namespace)
            val prefix = "practice-$namespace-"
            val id = state.lastAcknowledged.attempt
            val number = id.takeIf { it.startsWith(prefix) }?.removePrefix(prefix)?.toLongOrNull()
            require(number != null && number > 0 && number <= state.issued && id == issuedId(namespace, number))
        }
        return state
    }
    private fun store(state: State) {
        try { storage.write(json.encodeToString(state.copy(version = 5))) }
        catch (e: Exception) { failedKeys.add(storage.coordinationKey); throw e }
    }
    data class CutoverSnapshot(
        val version: Int,
        val watermark: Long,
        val migrationBaseline: Long,
        val namespace: String?,
        val issued: Long,
        val issuedUnbound: Boolean,
        val legacy: Boolean,
        val activeAttemptId: String?,
        val activeQuestionIds: List<String>,
        val pendingCompletion: PracticeCompletion?,
        val pendingSequence: PracticeSequence?,
        val lastAcknowledged: PendingPracticeCompletion?
    )

    internal fun readCutoverSnapshot():
            ProducerCutoverRead<CutoverSnapshot> = withMonitor(lock) {

        try {
            check(storage.coordinationKey !in failedKeys)

            val raw = storage.read()
                ?: return@withMonitor ProducerCutoverRead.Missing

            val state = load(raw)

            ProducerCutoverRead.Present(
                CutoverSnapshot(
                    version = state.version,
                    watermark = state.watermark,
                    migrationBaseline = state.migrationBaseline,
                    namespace = state.namespace,
                    issued = state.issued,
                    issuedUnbound = state.issuedUnbound,
                    legacy = state.legacy,
                    activeAttemptId = state.active?.attempt,
                    activeQuestionIds =
                        state.active?.questions?.toList().orEmpty(),
                    pendingCompletion = state.pending?.let {
                        it.completion(confirmed = it.sequence != null)
                    },
                    pendingSequence = state.pending?.let { entry ->
                        entry.sequence?.let { number ->
                            PracticeSequence(number, entry.attempt)
                        }
                    },
                    lastAcknowledged =
                        state.lastAcknowledged?.record()
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ProducerCutoverRead.Invalid
        }
    }


    /** Caller must independently establish that missing storage is a clean cutover. */
    fun initializeCleanBaseline(watermark: Long): Boolean = withMonitor(lock) {
        check(storage.coordinationKey !in failedKeys) { "Practice producer storage is unavailable" }
        if (watermark < 0 || watermark == Long.MAX_VALUE) return@withMonitor false
        if (storage.read() != null) {
            val state = load()
            return@withMonitor !state.legacy && state.migrationBaseline == watermark && state.watermark == watermark &&
                state.pending == null &&
                    state.active == null &&
                    state.lastAcknowledged == null &&
                    !state.issuedUnbound &&
                    state.issued == 0L &&
                    state.namespace == null
        }
        store(State(watermark = watermark, migrationBaseline = watermark))
        true
    }
    private fun capture(candidate: PracticeCompletion) = withMonitor(lock) {
        require(candidate.completed && !candidate.confirmed)
        val entry = Entry(candidate.attemptId, candidate.questionIds.toList(), candidate.answeredIds.toList(), candidate.activeMillis)
        require(validEntry(entry))
        val state = load()
        check(!state.legacy) { "Legacy Practice identity requires independent recovery" }
        val existing = state.pending
        if (existing != null) {
            check(existing.copy(sequence = null) == entry) { "An earlier Practice candidate remains unresolved" }
            return@withMonitor
        }
        val bound = state.active
        check(bound != null && bound.attempt == entry.attempt && bound.questions == entry.questions) { "Practice attempt identity was not durably bound" }
        check(state.lastAcknowledged?.attempt != entry.attempt) { "Practice attempt was already acknowledged" }
        store(state.copy(pending = entry, active = null))
    }

    /** Only this tracker receives the journal's sink; its ordered event stream remains process-owned. */
    fun newTracker(questionValid: (String) -> Boolean): PracticeAttemptTracker =
        PracticeAttemptTracker(questionValid, PracticeCandidateSink { capture(it) })

    override suspend fun next(): String? = withContext(Dispatchers.Default) { withMonitor(lock) {
        val state = load()
        if (state.legacy ||
            state.pending != null ||
            state.active != null ||
            state.issuedUnbound ||
            state.issued == Long.MAX_VALUE ||
            state.watermark == Long.MAX_VALUE
        )
            return@withMonitor null
        val owner = processAuthority?.currentIdentity
        if (processAuthority != null && (owner == null || !validNamespace(owner))) return@withMonitor null
        val namespace = state.namespace ?: newNamespace().also { require(validNamespace(it)) }
        val number = state.issued + 1
        store(state.copy(namespace = namespace, issued = number, issuedUnbound = true, issuedOwner = owner))
        issuedId(namespace, number)
    } }

    /** A prior process cannot continue its unfinished attempt. A qualifying durable
     * completion is never discarded here and is handled by the existing bridge. */
    internal fun recoverPreviousAttempt(): Boolean = withMonitor(lock) {
        val state = load()
        if (state.legacy) return@withMonitor false
        if (state.active == null && !state.issuedUnbound) return@withMonitor true
        val owner = state.issuedOwner ?: return@withMonitor false
        if (processAuthority?.verifiesPreviousOwner(owner) != true || state.pending != null) return@withMonitor false
        store(state.copy(active = null, issuedUnbound = false, issuedOwner = null))
        true
    }

    /** The dispatcher calls this only after its tracker accepts the corresponding event. */
    fun eventDelegate(questionValid: (String) -> Boolean): PracticeAttemptEvents = object : PracticeAttemptEvents, PracticeAttemptAdmission {
        override fun acceptsStart(attemptId: String, questionIds: List<String>): Boolean = withMonitor(lock) {
            val state = load()
            val active = Active(attemptId, questionIds.toList())
            if (state.legacy || state.pending != null || state.lastAcknowledged?.attempt == attemptId ||
                !validId(attemptId) || questionIds.isEmpty() || questionIds.toSet().size != questionIds.size ||
                !questionIds.all { validId(it) && questionValid(it) }) return@withMonitor false
            state.active == active || (state.active == null && state.issuedUnbound && state.namespace != null &&
                attemptId == issuedId(state.namespace, state.issued))
        }
        override fun acceptsRestore(
            attemptId: String,
            questionIds: List<String>
        ): Boolean = withMonitor(lock) {
            val state = load()

            !state.legacy &&
                state.pending == null &&
                state.active == Active(
                    attemptId,
                    questionIds.toList()
                ) &&
                questionIds.all {
                    validId(it) && questionValid(it)
                }
        }

        override fun started(attemptId: String, questionIds: List<String>) {
            val active = Active(attemptId, questionIds.toList())
            require(validId(active.attempt) && active.questions.isNotEmpty() && active.questions.toSet().size == active.questions.size &&
                active.questions.all { validId(it) && questionValid(it) })
            withMonitor(lock) {
                val state = load()
                check(!state.legacy && state.pending == null && state.lastAcknowledged?.attempt != attemptId)
                if (state.active == active) return@withMonitor
                check(state.active == null && state.issuedUnbound && state.namespace != null &&
                    attemptId == issuedId(state.namespace, state.issued)) { "Practice identity was not durably issued" }
                store(state.copy(active = active, issuedUnbound = false))
            }
        }
        override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) {
            withMonitor(lock) { check(load().active == Active(attemptId, questionIds)) }
        }
        override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
        override fun completed(attemptId: String, screenOwner: Any) {
            withMonitor(lock) {
                val state = load()
                check(!state.legacy)
                if (state.pending?.attempt == attemptId) return@withMonitor
                check(state.active?.attempt == attemptId) { "Completed Practice identity is unresolved" }
                // The tracker accepted completion but emitted no qualifying candidate.
                store(state.copy(active = null))
            }
        }
        override fun abandoned(attemptId: String, screenOwner: Any) {
            withMonitor(lock) {
                val state = load()
                check(!state.legacy && state.active?.attempt == attemptId)
                store(state.copy(active = null))
            }
        }
    }

    override suspend fun oldest(): PendingPracticeCompletion? {
        val original = withMonitor(lock) { load().pending } ?: return null
        if (withMonitor(lock) { load().legacy }) return null
        if (original.sequence != null) return original.record()
        val verified = try { verifier.verifiesOriginal(original.completion(false)) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return null
        return withMonitor(lock) {
            val state = load()
            if (state.pending != original || state.watermark == Long.MAX_VALUE) return@withMonitor null
            val assigned = original.copy(sequence = state.watermark + 1)
            store(state.copy(pending = assigned))
            assigned.record()
        }
    }

    override suspend fun acknowledge(record: PendingPracticeCompletion, result: PolicyRecordResult): Boolean = withMonitor(lock) {
        if (result !in setOf(PolicyRecordResult.COUNTED, PolicyRecordResult.DUPLICATE, PolicyRecordResult.COOLDOWN)) return@withMonitor false
        val state = load()
        if (state.legacy) return@withMonitor false
        val entry = state.pending ?: return@withMonitor state.lastAcknowledged?.record() == record
        if (entry.sequence == null || entry.record() != record) return@withMonitor false
        store(state.copy(watermark = entry.sequence, pending = null, lastAcknowledged = entry))
        true
    }
    override suspend fun noUnresolvedRecords(): Boolean = withMonitor(lock) { load().let { !it.legacy && !it.issuedUnbound && it.pending == null && it.active == null } }
    private fun matchesCurrent(state: State, record: PendingPracticeCompletion): Boolean {
        val acknowledged = state.lastAcknowledged ?: return false
        val namespace = state.namespace ?: return false
        return !state.legacy && !state.issuedUnbound && state.pending == null && state.active == null &&
            acknowledged.attempt == issuedId(namespace, state.issued) && acknowledged.record() == record
    }
    override suspend fun stillAuthorized(record: PendingPracticeCompletion): Boolean {
        val matches = withMonitor(lock) { matchesCurrent(load(), record) }
        if (!matches) return false
        return try { verifier.stillAuthorized(record.completion.copy(questionIds = record.completion.questionIds.toList(),
            answeredIds = record.completion.answeredIds.toList())) }
        catch (e: CancellationException) { throw e } catch (_: Exception) { false }
    }
    override fun authorizationCurrent(record: PendingPracticeCompletion): Boolean = withMonitor(lock) {
        if (!matchesCurrent(load(), record)) return@withMonitor false
        try { verifier.authorizationCurrent(record.completion.copy(questionIds = record.completion.questionIds.toList(),
            answeredIds = record.completion.answeredIds.toList())) } catch (_: Exception) { false }
    }
    override fun runIfAuthorized(record: PendingPracticeCompletion, action: () -> Unit): Boolean = withMonitor(lock) {
        if (!matchesCurrent(load(), record)) return@withMonitor false
        val atomic = verifier as? AtomicPracticeEvidenceVerifier ?: return@withMonitor false
        atomic.runIfAuthorized(record.completion.copy(questionIds = record.completion.questionIds.toList(),
            answeredIds = record.completion.answeredIds.toList()), action)
    }
    override fun verifies(sequence: PracticeSequence, disposition: PracticeSequenceDisposition): Boolean = withMonitor(lock) {
        val state = load()
        if (state.legacy) return@withMonitor false
        val entry = state.pending ?: return@withMonitor false
        disposition == PracticeSequenceDisposition.COMPLETED && entry.sequence == sequence.number && entry.attempt == sequence.attemptId
    }
}
