package com.example.learndsandalgorithm.core.advertising

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import com.example.learndsandalgorithm.data.repository.MonetizationRepository

/** A dedicated record. Failed writes may be ambiguous and must fail-stop the adapter. */
interface RewardedSequenceStorage {
    val coordinationKey: Any get() = this
    fun read(): String?
    fun write(record: String)
}

/** Proof that the exact issued identity never acquired a reservation or presentation. */
fun interface RewardedUnboundIdentityProof { fun verifies(ids: RewardedIds): Boolean }

/** One durable unresolved presentation bounds storage and prevents gaps in the Rewarded stream.
 * This journal verifies facts recorded by its process-owned coordinator; it cannot recover an SDK
 * callback that was never recorded. It is not an entitlement or earned-reward authority. */
class DurableRewardedSequences(private val storage: RewardedSequenceStorage, private val newNamespace: () -> String) :
    DurableRewardedPolicySequenceProducer, RewardedSequenceAuthority, RewardedIdSource {
    @Serializable
    private data class Entry(val number: Long, val session: String, val presentation: String,
        val event: String, val fact: RewardedSequenceFact? = null,
        val earnedObserved: Boolean = false, val earnedAtMillis: Long? = null,
        val earnedProvenance: RewardProvenance? = null)

    @Serializable
    private data class State(val version: Int = 3, val watermark: Long = 0,
        val pending: Entry? = null, val lastAcknowledged: Entry? = null,
        val namespace: String? = null, val issued: Long = 0, val issuedUnbound: Boolean = false,
        val migrationBaseline: Long = 0)

    data class Pending(val ids: RewardedIds, val sequence: RewardedPolicySequence, val fact: RewardedSequenceFact?)

    companion object {
        private val lock = Any()
        private val failedKeys = mutableSetOf<Any>()
    }
    private val json = Json { encodeDefaults = true }

    private fun validId(value: String) = value.isNotBlank() && value == value.trim() && value.length <= MAX_ID_LENGTH
    private fun validEntry(entry: Entry) = entry.number > 0 && validId(entry.session) &&
        validId(entry.presentation) && validId(entry.event) && entry.fact != RewardedSequenceFact.START &&
        entry.fact != RewardedSequenceFact.PREVIOUS_PROCESS_ENDED &&
        !(entry.fact == RewardedSequenceFact.NEVER_INVOKED && entry.earnedObserved) &&
        (entry.earnedProvenance == null ||
            (entry.earnedObserved && entry.earnedProvenance == RewardProvenance.GOOGLE_REWARDED_SDK)) &&
        (entry.earnedAtMillis == null || (entry.earnedObserved && entry.earnedAtMillis >= 0))
    private fun load(): State {
        check(storage.coordinationKey !in failedKeys) { "Rewarded producer storage is unavailable" }
        return load(storage.read())
    }

    private fun load(rawRecord: String?): State {
        check(storage.coordinationKey !in failedKeys) { "Rewarded producer storage is unavailable" }
        val raw = rawRecord ?: return State()
        val fields = json.parseToJsonElement(raw).jsonObject.keys
        require(fields.containsAll(setOf("version", "watermark", "pending", "lastAcknowledged", "namespace", "issued", "issuedUnbound"))) { "Incomplete Rewarded producer state" }
        val state = json.decodeFromString<State>(raw)
        require(state.version in 2..3 && state.watermark >= 0 && state.issued >= 0 && state.migrationBaseline in 0..state.watermark)
        if (state.version == 3) require("migrationBaseline" in fields)
        if (state.version == 2) require(state.migrationBaseline == 0L)
        require((state.issued == 0L) == (state.namespace == null))
        require(state.namespace == null || validNamespace(state.namespace))
        require(!state.issuedUnbound || (state.issued > 0 && state.pending == null))
        require((state.watermark == state.migrationBaseline) == (state.lastAcknowledged == null))
        require(state.pending == null || (validEntry(state.pending) && state.watermark < Long.MAX_VALUE &&
            state.pending.number == state.watermark + 1 && !state.issuedUnbound &&
            state.pending.ids() == issuedIds(checkNotNull(state.namespace), state.issued)))
        require(state.lastAcknowledged == null || (validEntry(state.lastAcknowledged) &&
            state.lastAcknowledged.number == state.watermark &&
            state.lastAcknowledged.fact != null &&
            validAcknowledgedIdentity(state.lastAcknowledged, state)))
        return state
    }
    private fun store(state: State) {
        try { storage.write(json.encodeToString(state)) }
        catch (e: Exception) { failedKeys.add(storage.coordinationKey); throw e }
    }
    data class CutoverEntry(
        val ids: RewardedIds,
        val sequence: RewardedPolicySequence,
        val fact: RewardedSequenceFact?,
        val earnedObserved: Boolean,
        val earnedAtMillis: Long?,
        val earnedProvenance: RewardProvenance? = null
    )

    data class CutoverSnapshot(
        val version: Int,
        val watermark: Long,
        val migrationBaseline: Long,
        val namespace: String?,
        val issued: Long,
        val issuedUnbound: Boolean,
        val unboundIds: RewardedIds?,
        val pending: CutoverEntry?,
        val lastAcknowledged: CutoverEntry?
    )

    private fun Entry.cutoverEntry() = CutoverEntry(
        ids = ids(),
        sequence = sequence(),
        fact = fact,
        earnedObserved = earnedObserved,
        earnedAtMillis = earnedAtMillis,
        earnedProvenance = earnedProvenance
    )

    internal fun readCutoverSnapshot():
            ProducerCutoverRead<CutoverSnapshot> = synchronized(lock) {

        try {
            check(storage.coordinationKey !in failedKeys)

            val raw = storage.read()
                ?: return@synchronized ProducerCutoverRead.Missing

            val state = load(raw)

            ProducerCutoverRead.Present(
                CutoverSnapshot(
                    version = state.version,
                    watermark = state.watermark,
                    migrationBaseline = state.migrationBaseline,
                    namespace = state.namespace,
                    issued = state.issued,
                    issuedUnbound = state.issuedUnbound,
                    unboundIds = if (state.issuedUnbound) {
                        issuedIds(
                            checkNotNull(state.namespace),
                            state.issued
                        )
                    } else null,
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
    fun initializeCleanBaseline(watermark: Long): Boolean = synchronized(lock) {
        check(storage.coordinationKey !in failedKeys) { "Rewarded producer storage is unavailable" }
        if (watermark < 0 || watermark == Long.MAX_VALUE) return@synchronized false
        if (storage.read() != null) {
            val state = load()
            return@synchronized state.migrationBaseline == watermark && state.watermark == watermark &&
                state.pending == null && state.lastAcknowledged == null && !state.issuedUnbound && state.issued == 0L && state.namespace == null
        }
        store(State(watermark = watermark, migrationBaseline = watermark))
        true
    }
    private fun Entry.matches(ids: RewardedIds, sequence: RewardedPolicySequence) =
        number == sequence.number && presentation == sequence.presentationId && session == ids.sessionId &&
            presentation == ids.presentationId && event == ids.eventId
    private fun validAcknowledgedIdentity(entry: Entry, state: State): Boolean {
        val namespace = state.namespace ?: return false
        val prefix = "r-$namespace-"
        if (!entry.session.startsWith(prefix) || !entry.session.endsWith("-s"))
            return false
        val issuedNumber = entry.session.removePrefix(prefix)
            .removeSuffix("-s").toLongOrNull() ?: return false
        if (issuedNumber !in 1L..state.issued) return false
        if ((state.pending != null || state.issuedUnbound) && issuedNumber >= state.issued)
            return false
        return entry.ids() == issuedIds(namespace, issuedNumber)
    }

    private fun Entry.ids() = RewardedIds(session, presentation, event)
    private fun Entry.sequence() = RewardedPolicySequence(number, presentation)
    private fun validNamespace(value: String) = value.length == 32 && value.all { it in '0'..'9' || it in 'a'..'f' }
    private fun issuedIds(namespace: String, number: Long): RewardedIds {
        val base = "r-$namespace-$number"
        return RewardedIds("$base-s", "$base-p", "$base-e")
    }

    /** One durable identity is issued before the repository reservation and before sequence allocation. */
    override fun next(): RewardedIds = synchronized(lock) {
        val state = load()
        check(state.pending == null && !state.issuedUnbound) { "A Rewarded identity requires recovery" }
        check(state.issued < Long.MAX_VALUE && state.watermark < Long.MAX_VALUE) { "Rewarded identity sequence exhausted" }
        val namespace = state.namespace ?: newNamespace().also { require(validNamespace(it)) }
        val number = state.issued + 1
        val ids = issuedIds(namespace, number)
        store(state.copy(namespace = namespace, issued = number, issuedUnbound = true))
        ids
    }

    /** Recovery cannot free an unbound identity without independent exact no-reservation proof. */
    fun abandonUnbound(ids: RewardedIds, proof: RewardedUnboundIdentityProof): Boolean = synchronized(lock) {
        val state = load()
        if (!state.issuedUnbound || state.namespace == null || ids != issuedIds(state.namespace, state.issued)) return@synchronized false
        if (!proof.verifies(ids)) return@synchronized false
        store(state.copy(issuedUnbound = false))
        true
    }

    fun unbound(): RewardedIds? = synchronized(lock) {
        val state = load()
        if (state.issuedUnbound) issuedIds(checkNotNull(state.namespace), state.issued) else null
    }

    /** Valid only when this journal is the coordinator's mandatory tracking producer. */
    internal suspend fun recoverUnbound(repository: MonetizationRepository): Boolean {
        val original = unbound() ?: return true
        return repository.ifNoRewardReservation {
            abandonUnbound(original, RewardedUnboundIdentityProof { it == original })
        }
    }

    override suspend fun allocate(ids: RewardedIds): RewardedPolicySequence? = synchronized(lock) {
        if (!validId(ids.sessionId) || !validId(ids.presentationId) || !validId(ids.eventId)) return@synchronized null
        val state = load()
        state.pending?.let { current ->
            return@synchronized if (current.ids() == ids && current.fact == null) current.sequence() else null
        }
        if (!state.issuedUnbound || state.namespace == null || ids != issuedIds(state.namespace, state.issued)) return@synchronized null
        if (state.watermark == Long.MAX_VALUE || state.lastAcknowledged?.ids() == ids) return@synchronized null
        val entry = Entry(state.watermark + 1, ids.sessionId, ids.presentationId, ids.eventId)
        store(state.copy(pending = entry, issuedUnbound = false))
        entry.sequence()
    }

    override suspend fun recordResolution(ids: RewardedIds, sequence: RewardedPolicySequence,
        fact: RewardedSequenceFact): Boolean = synchronized(lock) {
        if (fact == RewardedSequenceFact.START || fact == RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) return@synchronized false
        val state = load()
        val current = state.pending ?: return@synchronized state.lastAcknowledged?.let {
            it.matches(ids, sequence) && it.fact == fact
        } == true
        if (!current.matches(ids, sequence) || (current.fact != null && current.fact != fact)) return@synchronized false
        if (fact == RewardedSequenceFact.NEVER_INVOKED && current.earnedObserved) return@synchronized false
        if (current.fact == null) store(state.copy(pending = current.copy(fact = fact)))
        true
    }

    override suspend fun acknowledgeResolution(ids: RewardedIds, sequence: RewardedPolicySequence,
        fact: RewardedSequenceFact): Boolean = synchronized(lock) {
        val state = load()
        val current = state.pending ?: return@synchronized state.lastAcknowledged?.let {
            it.matches(ids, sequence) && it.fact == fact
        } == true
        if (!current.matches(ids, sequence) || current.fact != fact || fact == RewardedSequenceFact.START) return@synchronized false
        store(state.copy(watermark = current.number, pending = null, lastAcknowledged = current))
        true
    }

    override suspend fun retainForRecovery(ids: RewardedIds, sequence: RewardedPolicySequence,
        result: PresentationTerminal): Boolean = recordResolution(ids, sequence,
        if (result == PresentationTerminal.DISMISSED) RewardedSequenceFact.DISMISSED else RewardedSequenceFact.TERMINAL_FAILURE)

    override fun verifies(sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean = synchronized(lock) {
        val entry = load().pending ?: return@synchronized false
        entry.sequence() == sequence && if (fact == RewardedSequenceFact.START) true else entry.fact == fact
    }

    /** A copy of the original pending identity and fact, never an invented terminal outcome. */
    fun pending(): Pending? = synchronized(lock) { load().pending?.let { Pending(it.ids(), it.sequence(), it.fact) } }

    /** Called only by the exact SDK earned callback owned by the coordinator. */
    internal fun recordEarned(
        ids: RewardedIds,
        earnedAtMillis: Long?,
        provenance: RewardProvenance
    ): Boolean = synchronized(lock) {
        if (provenance != RewardProvenance.GOOGLE_REWARDED_SDK)
            return@synchronized false
        if (earnedAtMillis != null && earnedAtMillis < 0) return@synchronized false
        val state = load()
        val entry = state.pending?.takeIf { it.ids() == ids } ?: state.lastAcknowledged?.takeIf { it.ids() == ids }
            ?: return@synchronized false
        if (entry.fact == RewardedSequenceFact.NEVER_INVOKED) return@synchronized false
        if (entry.earnedObserved)
            return@synchronized entry.earnedAtMillis == earnedAtMillis &&
                entry.earnedProvenance == provenance
        val updated = entry.copy(
            earnedObserved = true,
            earnedAtMillis = earnedAtMillis,
            earnedProvenance = provenance
        )
        if (state.pending === entry) store(state.copy(pending = updated)) else store(state.copy(lastAcknowledged = updated))
        true
    }

    /** Only an exact repository binding can turn an already recorded callback into reward evidence. */
    internal suspend fun recoverEarned(repository: MonetizationRepository): Boolean {
        val snapshot = repository.rewardRecoverySnapshot()
        val entry = synchronized(lock) {
            val state = load()
            listOfNotNull(state.pending, state.lastAcknowledged).singleOrNull {
                it.earnedObserved &&
                    it.earnedProvenance == RewardProvenance.GOOGLE_REWARDED_SDK &&
                    it.earnedAtMillis != null &&
                    it.session == snapshot.sessionId &&
                    it.presentation == snapshot.presentationId &&
                    it.event == snapshot.eventId
            }
        } ?: return false
        val lesson = snapshot.lessonId ?: return false
        val evidence = RewardEvidence(entry.presentation, entry.session, entry.event, lesson,
            checkNotNull(entry.earnedAtMillis), checkNotNull(entry.earnedProvenance))
        val result = repository.persistEarnedEvidence(evidence)
        if (result == com.example.learndsandalgorithm.data.repository.EvidenceResult.ALREADY_APPLIED) return true
        if (result != com.example.learndsandalgorithm.data.repository.EvidenceResult.PERSISTED_AWAITING_RECONCILIATION) return false
        repository.reconcileEarnedEvidence()
        return repository.persistEarnedEvidence(evidence) == com.example.learndsandalgorithm.data.repository.EvidenceResult.ALREADY_APPLIED
    }

    /** Recovery owner serializes this with live tracking. No fact means no recoverable outcome. */
    suspend fun recoverRecorded(policy: InterstitialPolicy): PolicyRecordResult {
        val original = pending() ?: return PolicyRecordResult.UNCONFIRMED
        val fact = original.fact ?: return PolicyRecordResult.UNCONFIRMED
        // Recovery must not recreate a missing presentation start.
        // Resolve only against existing policy state and recorded facts.
        val result = policy.resolveRewardedSequence(original.sequence, fact)
        if (result != PolicyRecordResult.COUNTED && result != PolicyRecordResult.DUPLICATE) return result
        return if (acknowledgeResolution(original.ids, original.sequence, fact)) result else PolicyRecordResult.BLOCKED
    }
}
