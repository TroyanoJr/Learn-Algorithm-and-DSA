package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

interface InterstitialSequenceStorage {
    val coordinationKey: Any get() = this
    fun read(): String?
    fun write(record: String)
}

/** Single unresolved allocation: no later presentation can skip an uncertain original sequence. */
class DurableInterstitialSequences(private val storage: InterstitialSequenceStorage,
    private val processAuthority: AdvertisingProcessAuthority? = null, private val newNamespace: () -> String) :
    DurableInterstitialSequenceProducer, InterstitialSequenceAuthority, AccountingRecoveryAuthority {
    @Serializable private enum class Phase { ALLOCATED, PREPARED, ABANDONED, NEVER_INVOKED, TERMINAL, PROCESS_ENDED }
    @Serializable private data class Entry(val number: Long, val presentation: String, val activity: String,
        val kind: String, val phase: Phase, val owner: String? = null)
    @Serializable private data class State(val version: Int = 3, val namespace: String? = null,
        val watermark: Long = 0, val pending: Entry? = null, val lastAcknowledged: Entry? = null,
        val migrationBaseline: Long = 0)

    data class Pending(val sequence: InterstitialPolicySequence, val activityId: String,
        val kind: TransitionKind, val fact: String)
    companion object { private val lock = ReentrantMonitor(); private val failedKeys = mutableSetOf<Any>() }
    private val json = Json { encodeDefaults = true }
    private fun validId(id: String) = id.isNotBlank() && id == id.trim() && id.length <= MAX_ID_LENGTH
    private fun validNamespace(value: String) = value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' }
    private fun presentation(namespace: String, number: Long) = "i-$namespace-$number"
    private fun Entry.sequence() = InterstitialPolicySequence(number, presentation)
    private fun validEntry(entry: Entry, namespace: String): Boolean = entry.number > 0 && validId(entry.activity) &&
        entry.presentation == presentation(namespace, entry.number) &&
        (entry.kind == TransitionKind.LESSON_CONTINUE.name || entry.kind == TransitionKind.PRACTICE_RESULTS_BACK.name) &&
        (entry.owner == null || validNamespace(entry.owner)) &&
        (entry.phase != Phase.PROCESS_ENDED || entry.owner != null)

    private fun load(): State {
        check(storage.coordinationKey !in failedKeys) { "Interstitial producer storage is unavailable" }
        return load(storage.read())
    }

    private fun load(rawRecord: String?): State {
        check(storage.coordinationKey !in failedKeys) { "Interstitial producer storage is unavailable" }
        val raw = rawRecord ?: return State()
        require(json.parseToJsonElement(raw).jsonObject.keys.containsAll(setOf("version", "namespace", "watermark", "pending", "lastAcknowledged")))
        val state = json.decodeFromString<State>(raw)
        require(state.version in 1..3 && state.watermark >= 0 && state.migrationBaseline in 0..state.watermark)
        if (state.version >= 2) require("migrationBaseline" in json.parseToJsonElement(raw).jsonObject.keys)
        if (state.version == 1) require(state.migrationBaseline == 0L)
        if (state.version < 3) require(state.pending?.owner == null && state.lastAcknowledged?.owner == null &&
            state.pending?.phase != Phase.PROCESS_ENDED && state.lastAcknowledged?.phase != Phase.PROCESS_ENDED)
        if (state.version == 3) {
            val fields = json.parseToJsonElement(raw).jsonObject
            for (key in listOf("pending", "lastAcknowledged")) {
                val value = fields[key]
                if (value != null && value !is kotlinx.serialization.json.JsonNull) require("owner" in value.jsonObject.keys)
            }
        }
        require(state.namespace != null || (state.pending == null && state.lastAcknowledged == null))
        require(state.namespace == null || state.pending != null || state.lastAcknowledged != null)
        require((state.watermark == state.migrationBaseline) == (state.lastAcknowledged == null))
        val namespace = state.namespace
        require(namespace == null || validNamespace(namespace))
        require(state.pending == null || (namespace != null && state.watermark < Long.MAX_VALUE &&
            validEntry(state.pending, namespace) && state.pending.number == state.watermark + 1))
        require(state.lastAcknowledged == null || (namespace != null && validEntry(state.lastAcknowledged, namespace) &&
            state.lastAcknowledged.number == state.watermark && state.lastAcknowledged.phase in setOf(Phase.ABANDONED, Phase.NEVER_INVOKED, Phase.TERMINAL, Phase.PROCESS_ENDED)))
        return state
    }
    private fun store(state: State) {
        try { storage.write(json.encodeToString(state.copy(version = 3))) }
        catch (e: Exception) { failedKeys.add(storage.coordinationKey); throw e }
    }
    data class CutoverSnapshot(
        val version: Int,
        val watermark: Long,
        val migrationBaseline: Long,
        val namespace: String?,
        val pending: Pending?,
        val lastAcknowledged: Pending?
    )

    private fun Entry.cutoverEntry(): Pending = Pending(
        sequence = this.sequence(),
        activityId = this.activity,
        kind = TransitionKind.valueOf(this.kind),
        fact = this.phase.name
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
                    pending = state.pending?.cutoverEntry(),
                    lastAcknowledged =
                        state.lastAcknowledged?.cutoverEntry()
                )
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            ProducerCutoverRead.Invalid
        }
    }


    /** Caller must independently establish that missing storage is a clean cutover. */
    fun initializeCleanBaseline(watermark: Long): Boolean = withMonitor(lock) {
        check(storage.coordinationKey !in failedKeys) { "Interstitial producer storage is unavailable" }
        if (watermark < 0 || watermark == Long.MAX_VALUE) return@withMonitor false
        if (storage.read() != null) {
            val state = load()
            return@withMonitor state.migrationBaseline == watermark && state.watermark == watermark &&
                state.pending == null && state.lastAcknowledged == null
        }
        store(State(watermark = watermark, migrationBaseline = watermark))
        true
    }
    private fun allocate(activityId: String, kind: TransitionKind): InterstitialPolicySequence? = withMonitor(lock) {
        if (!validId(activityId)) return@withMonitor null
        val state = load()
        if (state.pending != null || state.watermark == Long.MAX_VALUE) return@withMonitor null
        val owner = processAuthority?.currentIdentity
        if (processAuthority != null && (owner == null || !validNamespace(owner))) return@withMonitor null
        val namespace = state.namespace ?: newNamespace().also { require(validNamespace(it)) }
        val number = state.watermark + 1
        val entry = Entry(number, presentation(namespace, number), activityId, kind.name, Phase.ALLOCATED, owner)
        store(state.copy(namespace = namespace, pending = entry))
        entry.sequence()
    }
    override suspend fun allocate(lessonId: String) = allocate(lessonId, TransitionKind.LESSON_CONTINUE)
    override suspend fun allocatePractice(attemptId: String) = allocate(attemptId, TransitionKind.PRACTICE_RESULTS_BACK)

    private fun transition(sequence: InterstitialPolicySequence, from: Set<Phase>, to: Phase, repeat: Boolean = true): Boolean = withMonitor(lock) {
        val state = load()
        val entry = state.pending ?: return@withMonitor state.lastAcknowledged?.let { repeat && it.sequence() == sequence && it.phase == to } == true
        if (entry.sequence() != sequence) return@withMonitor false
        if (entry.phase == to) return@withMonitor repeat
        if (entry.phase !in from) return@withMonitor false
        store(state.copy(pending = entry.copy(phase = to)))
        true
    }
    override suspend fun abandon(sequence: InterstitialPolicySequence) = transition(sequence, setOf(Phase.ALLOCATED), Phase.ABANDONED)
    override suspend fun prepareInvocation(sequence: InterstitialPolicySequence) = transition(sequence, setOf(Phase.ALLOCATED), Phase.PREPARED, repeat = false)
    override suspend fun recordNeverInvoked(sequence: InterstitialPolicySequence) =
        transition(sequence, setOf(Phase.ALLOCATED, Phase.PREPARED), Phase.NEVER_INVOKED)
    override suspend fun recordTerminal(sequence: InterstitialPolicySequence) = transition(sequence, setOf(Phase.PREPARED), Phase.TERMINAL)
    override suspend fun acknowledge(sequence: InterstitialPolicySequence): Boolean = withMonitor(lock) {
        val state = load()
        val entry = state.pending ?: return@withMonitor state.lastAcknowledged?.sequence() == sequence
        if (entry.sequence() != sequence || entry.phase !in setOf(Phase.ABANDONED, Phase.NEVER_INVOKED, Phase.TERMINAL, Phase.PROCESS_ENDED)) return@withMonitor false
        store(state.copy(watermark = entry.number, pending = null, lastAcknowledged = entry))
        true
    }
    override fun verifies(sequence: InterstitialPolicySequence, fact: InterstitialSequenceFact): Boolean = withMonitor(lock) {
        val entry = load().pending ?: return@withMonitor false
        entry.sequence() == sequence && when (fact) {
            InterstitialSequenceFact.COMMIT -> entry.phase == Phase.ALLOCATED
            InterstitialSequenceFact.ABANDONED -> entry.phase == Phase.ABANDONED
            InterstitialSequenceFact.NEVER_INVOKED -> entry.phase == Phase.NEVER_INVOKED
        }
    }
    override fun verifies(subject: AccountingRecoverySubject, presentationId: String, proof: AccountingRecoveryProof): Boolean = withMonitor(lock) {
        val entry = load().pending ?: return@withMonitor false
        subject == AccountingRecoverySubject.INTERSTITIAL && entry.presentation == presentationId && when (proof) {
            AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED -> entry.phase == Phase.NEVER_INVOKED
            AccountingRecoveryProof.CONFIRMED_TERMINAL -> entry.phase == Phase.TERMINAL
            AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED -> entry.phase == Phase.PROCESS_ENDED &&
                entry.owner?.let { processAuthority?.verifiesPreviousOwner(it) } == true
            else -> false
        }
    }
    fun pending(): Pending? = withMonitor(lock) { load().pending?.let {
        Pending(it.sequence(), it.activity, TransitionKind.valueOf(it.kind), it.phase.name)
    } }

    /** A prepared invocation remains counted; termination is not a terminal callback. */
    internal fun recordPreviousProcessEnded(policy: PolicyCutoverSnapshot): Boolean = withMonitor(lock) {
        val state = load()
        val entry = state.pending ?: return@withMonitor true
        if (entry.phase == Phase.PROCESS_ENDED) return@withMonitor entry.owner?.let { processAuthority?.verifiesPreviousOwner(it) } == true
        if (entry.phase != Phase.PREPARED && entry.phase != Phase.ALLOCATED) return@withMonitor true
        val owner = entry.owner ?: return@withMonitor false
        if (processAuthority?.verifiesPreviousOwner(owner) != true) return@withMonitor false
        val phase = if (entry.phase == Phase.ALLOCATED && policy.pendingPresentationId == null &&
            policy.interstitialWatermark == state.watermark) Phase.ABANDONED else Phase.PROCESS_ENDED
        if (phase == Phase.PROCESS_ENDED && (policy.pendingPresentationId != entry.presentation ||
                policy.pendingPresentationSequence != entry.number || policy.interstitialWatermark != entry.number)) return@withMonitor false
        store(state.copy(pending = entry.copy(phase = phase)))
        true
    }

    /** Called by one process recovery owner, never concurrently with a live opportunity. */
    suspend fun recoverRecorded(policy: InterstitialPolicy): PolicyRecordResult {
        val original = pending() ?: return PolicyRecordResult.UNCONFIRMED
        if (original.fact == Phase.ABANDONED.name) {
            val result = policy.abandonInterstitialSequence(original.sequence)
            if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE) return result
            return if (acknowledge(original.sequence)) result else PolicyRecordResult.BLOCKED
        }
        if (original.fact == Phase.NEVER_INVOKED.name) {
            val snapshot = (policy.readCutoverSnapshot() as? PolicyCutoverRead.Present)?.snapshot
                ?: return PolicyRecordResult.BLOCKED
            if (snapshot.pendingPresentationId == null) {
                val result = policy.recordNeverInvokedInterstitialSequence(original.sequence)
                if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE) return result
                return if (acknowledge(original.sequence)) result else PolicyRecordResult.BLOCKED
            }
        }
        val proof = when (original.fact) {
            Phase.NEVER_INVOKED.name -> AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED
            Phase.TERMINAL.name -> AccountingRecoveryProof.CONFIRMED_TERMINAL
            Phase.PROCESS_ENDED.name -> AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED
            else -> return PolicyRecordResult.UNCONFIRMED
        }
        val result = policy.recoverSequencedAccounting(original.sequence, proof)
        if (result != PolicyDecision.Eligible && !policy.isResolvedSequence(original.sequence, proof)) return PolicyRecordResult.BLOCKED
        return if (acknowledge(original.sequence)) PolicyRecordResult.COUNTED else PolicyRecordResult.BLOCKED
    }
}
