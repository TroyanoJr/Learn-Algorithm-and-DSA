package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.core.platform.ReentrantMonitor
import com.example.learndsandalgorithm.core.platform.withMonitor

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.JsonNull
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
class DurableRewardedSequences(private val storage: RewardedSequenceStorage,
    private val processAuthority: AdvertisingProcessAuthority? = null, private val newNamespace: () -> String) :
    DurableRewardedPolicySequenceProducer, RewardedSequenceAuthority, RewardedIdSource {
    @Serializable
    private data class Entry(val number: Long, val session: String, val presentation: String,
        val event: String, val fact: RewardedSequenceFact? = null,
        val earnedObserved: Boolean = false, val earnedAtMillis: Long? = null,
        val earnedProvenance: RewardProvenance? = null, val owner: String? = null)

    @Serializable
    private data class State(val version: Int = 5, val watermark: Long = 0,
        val pending: Entry? = null, val lastAcknowledged: Entry? = null,
        val namespace: String? = null, val issued: Long = 0, val issuedUnbound: Boolean = false,
        val migrationBaseline: Long = 0, val history: List<Entry> = emptyList(), val issuedOwner: String? = null)

    data class Pending(val ids: RewardedIds, val sequence: RewardedPolicySequence, val fact: RewardedSequenceFact?)

    companion object {
        private val lock = ReentrantMonitor()
        private val failedKeys = mutableSetOf<Any>()
    }
    private val json = Json { encodeDefaults = true }

    private fun validId(value: String) = value.isNotBlank() && value == value.trim() && value.length <= MAX_ID_LENGTH
    private fun validEntry(entry: Entry) = entry.number > 0 && validId(entry.session) &&
        validId(entry.presentation) && validId(entry.event) && entry.fact != RewardedSequenceFact.START &&
        (entry.owner == null || validNamespace(entry.owner)) &&
        (entry.fact != RewardedSequenceFact.PREVIOUS_PROCESS_ENDED || entry.owner != null) &&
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
        require(state.version in 2..5 && state.watermark >= 0 && state.issued >= 0 && state.migrationBaseline in 0..state.watermark)
        if (state.version >= 3) require("migrationBaseline" in fields)
        if (state.version >= 4) {
            require("history" in fields)
            val objectFields = json.parseToJsonElement(raw).jsonObject
            val entries = objectFields.getValue("history").jsonArray +
                listOfNotNull(objectFields["pending"], objectFields["lastAcknowledged"]).filter { it !is JsonNull }
            require(entries.all { it.jsonObject.keys.containsAll(setOf("number", "session", "presentation", "event",
                "fact", "earnedObserved", "earnedAtMillis", "earnedProvenance")) &&
                (state.version < 5 || "owner" in it.jsonObject.keys) })
            if (state.version == 5) require("issuedOwner" in fields)
        }
        if (state.version < 4) require(state.history.isEmpty())
        if (state.version < 5) require(state.issuedOwner == null &&
            (state.history + listOfNotNull(state.pending, state.lastAcknowledged)).all { it.owner == null && it.fact != RewardedSequenceFact.PREVIOUS_PROCESS_ENDED })
        require(state.issuedOwner == null || validNamespace(state.issuedOwner))
        if (state.version == 2) require(state.migrationBaseline == 0L)
        require((state.issued == 0L) == (state.namespace == null))
        require(state.namespace == null || validNamespace(state.namespace))
        require(!state.issuedUnbound || (state.issued > 0 && state.pending == null))
        require((state.watermark == state.migrationBaseline) == (state.lastAcknowledged == null))
        require(state.pending == null || (validEntry(state.pending) && state.watermark < Long.MAX_VALUE &&
            state.pending.number == state.watermark + 1 && !state.issuedUnbound &&
            state.pending.owner == state.issuedOwner && state.pending.ids() == issuedIds(checkNotNull(state.namespace), state.issued)))
        require(state.lastAcknowledged == null || (validEntry(state.lastAcknowledged) &&
            state.lastAcknowledged.number == state.watermark &&
            state.lastAcknowledged.fact != null &&
            validAcknowledgedIdentity(state.lastAcknowledged, state)))
        require(state.history.all { validEntry(it) && it.fact != null &&
            it.number < state.watermark && validAcknowledgedIdentity(it, state) } &&
            state.history.map { it.number }.distinct().size == state.history.size &&
            state.history.map { it.ids() }.distinct().size == state.history.size)
        return state
    }
    private fun store(state: State) {
        try { storage.write(json.encodeToString(state.copy(version = 5))) }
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
    fun initializeCleanBaseline(watermark: Long): Boolean = withMonitor(lock) {
        check(storage.coordinationKey !in failedKeys) { "Rewarded producer storage is unavailable" }
        if (watermark < 0 || watermark == Long.MAX_VALUE) return@withMonitor false
        if (storage.read() != null) {
            val state = load()
            return@withMonitor state.migrationBaseline == watermark && state.watermark == watermark &&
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
    override fun next(): RewardedIds = withMonitor(lock) {
        val state = load()
        check(state.pending == null && !state.issuedUnbound) { "A Rewarded identity requires recovery" }
        check(state.issued < Long.MAX_VALUE && state.watermark < Long.MAX_VALUE) { "Rewarded identity sequence exhausted" }
        val owner = processAuthority?.currentIdentity
        check(processAuthority == null || (owner != null && validNamespace(owner))) { "Process ownership unavailable" }
        val namespace = state.namespace ?: newNamespace().also { require(validNamespace(it)) }
        val number = state.issued + 1
        val ids = issuedIds(namespace, number)
        store(state.copy(namespace = namespace, issued = number, issuedUnbound = true, issuedOwner = owner))
        ids
    }

    /** Recovery cannot free an unbound identity without independent exact no-reservation proof. */
    fun abandonUnbound(ids: RewardedIds, proof: RewardedUnboundIdentityProof): Boolean = withMonitor(lock) {
        val state = load()
        if (!state.issuedUnbound || state.namespace == null || ids != issuedIds(state.namespace, state.issued)) return@withMonitor false
        if (!proof.verifies(ids)) return@withMonitor false
        store(state.copy(issuedUnbound = false))
        true
    }

    fun unbound(): RewardedIds? = withMonitor(lock) {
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

    override suspend fun allocate(ids: RewardedIds): RewardedPolicySequence? = withMonitor(lock) {
        if (!validId(ids.sessionId) || !validId(ids.presentationId) || !validId(ids.eventId)) return@withMonitor null
        val state = load()
        state.pending?.let { current ->
            return@withMonitor if (current.ids() == ids && current.fact == null) current.sequence() else null
        }
        if (!state.issuedUnbound || state.namespace == null || ids != issuedIds(state.namespace, state.issued)) return@withMonitor null
        if (state.watermark == Long.MAX_VALUE || state.lastAcknowledged?.ids() == ids) return@withMonitor null
        val entry = Entry(state.watermark + 1, ids.sessionId, ids.presentationId, ids.eventId, owner = state.issuedOwner)
        store(state.copy(pending = entry, issuedUnbound = false))
        entry.sequence()
    }

    override suspend fun recordResolution(ids: RewardedIds, sequence: RewardedPolicySequence,
        fact: RewardedSequenceFact): Boolean = withMonitor(lock) {
        if (fact == RewardedSequenceFact.START || fact == RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) return@withMonitor false
        val state = load()
        val current = state.pending ?: return@withMonitor state.lastAcknowledged?.let {
            it.matches(ids, sequence) && it.fact == fact
        } == true
        if (!current.matches(ids, sequence) || (current.fact != null && current.fact != fact)) return@withMonitor false
        if (fact == RewardedSequenceFact.NEVER_INVOKED && current.earnedObserved) return@withMonitor false
        if (current.fact == null) store(state.copy(pending = current.copy(fact = fact)))
        true
    }

    override suspend fun acknowledgeResolution(ids: RewardedIds, sequence: RewardedPolicySequence,
        fact: RewardedSequenceFact): Boolean = withMonitor(lock) {
        val state = load()
        val current = state.pending ?: return@withMonitor state.lastAcknowledged?.let {
            it.matches(ids, sequence) && it.fact == fact
        } == true
        if (!current.matches(ids, sequence) || current.fact != fact || fact == RewardedSequenceFact.START) return@withMonitor false
        // Preserve every potentially presented identity. Only NEVER_INVOKED entries can be
        // compacted without an external proof that no callback is still possible.
        val history = state.history + listOfNotNull(state.lastAcknowledged?.takeIf {
            it.fact != RewardedSequenceFact.NEVER_INVOKED
        })
        store(state.copy(watermark = current.number, pending = null, lastAcknowledged = current, history = history))
        true
    }

    override suspend fun retainForRecovery(ids: RewardedIds, sequence: RewardedPolicySequence,
        result: PresentationTerminal): Boolean = recordResolution(ids, sequence,
        if (result == PresentationTerminal.DISMISSED) RewardedSequenceFact.DISMISSED else RewardedSequenceFact.TERMINAL_FAILURE)

    override fun verifies(sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean = withMonitor(lock) {
        val entry = load().pending ?: return@withMonitor false
        entry.sequence() == sequence && if (fact == RewardedSequenceFact.START) true else
            entry.fact == fact && (fact != RewardedSequenceFact.PREVIOUS_PROCESS_ENDED ||
                entry.owner?.let { processAuthority?.verifiesPreviousOwner(it) } == true)
    }

    /** A copy of the original pending identity and fact, never an invented terminal outcome. */
    fun pending(): Pending? = withMonitor(lock) { load().pending?.let { Pending(it.ids(), it.sequence(), it.fact) } }

    /** Record only process termination, never a guessed SDK outcome. */
    internal fun recordPreviousProcessEnded(): Boolean = withMonitor(lock) {
        val state = load()
        val entry = state.pending ?: return@withMonitor true
        if (entry.fact != null && entry.fact != RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) return@withMonitor true
        val owner = entry.owner ?: return@withMonitor false
        if (processAuthority?.verifiesPreviousOwner(owner) != true) return@withMonitor false
        if (entry.fact == null) store(state.copy(pending = entry.copy(fact = RewardedSequenceFact.PREVIOUS_PROCESS_ENDED)))
        true
    }

    internal fun previousUnbound(): RewardedIds? = withMonitor(lock) {
        val state = load()
        val owner = state.issuedOwner ?: return@withMonitor null
        if (!state.issuedUnbound || processAuthority?.verifiesPreviousOwner(owner) != true) return@withMonitor null
        issuedIds(checkNotNull(state.namespace), state.issued)
    }

    /** Only persisted terminal or never-invoked evidence, never a timeout, can archive a binding. */
    internal fun terminalWithoutEarned(ids: RewardedIds): Boolean = withMonitor(lock) {
        val state = load()
        (state.history + listOfNotNull(state.lastAcknowledged, state.pending)).any {
            it.ids() == ids && (it.fact == RewardedSequenceFact.NEVER_INVOKED || it.fact == RewardedSequenceFact.DISMISSED ||
                it.fact == RewardedSequenceFact.TERMINAL_FAILURE || it.fact == RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) && !it.earnedObserved
        }
    }

    internal fun hasEarnedWithoutTimestamp(): Boolean = withMonitor(lock) {
        val state = load()
        (state.history + listOfNotNull(state.lastAcknowledged, state.pending)).any {
            it.earnedObserved && it.earnedAtMillis == null
        }
    }

    /** Called only by the exact SDK earned callback owned by the coordinator. */
    internal fun recordEarned(
        ids: RewardedIds,
        earnedAtMillis: Long?,
        provenance: RewardProvenance
    ): Boolean = withMonitor(lock) {
        if (provenance != RewardProvenance.GOOGLE_REWARDED_SDK)
            return@withMonitor false
        if (earnedAtMillis != null && earnedAtMillis < 0) return@withMonitor false
        val state = load()
        val entry = state.pending?.takeIf { it.ids() == ids } ?: state.lastAcknowledged?.takeIf { it.ids() == ids }
            ?: state.history.singleOrNull { it.ids() == ids }
            ?: return@withMonitor false
        if (entry.fact == RewardedSequenceFact.NEVER_INVOKED) return@withMonitor false
        if (entry.earnedObserved)
            return@withMonitor entry.earnedAtMillis == earnedAtMillis &&
                entry.earnedProvenance == provenance
        val updated = entry.copy(
            earnedObserved = true,
            earnedAtMillis = earnedAtMillis,
            earnedProvenance = provenance
        )
        when {
            state.pending === entry -> store(state.copy(pending = updated))
            state.lastAcknowledged === entry -> store(state.copy(lastAcknowledged = updated))
            else -> store(state.copy(history = state.history.map { if (it.ids() == ids) updated else it }))
        }
        true
    }

    /** Replay every recorded callback against its original durable authorization. Evidence
     * that conflicts with current lesson progress remains in the repository until eligible. */
    internal suspend fun recoverEarned(repository: MonetizationRepository): Boolean {
        val entries = withMonitor(lock) {
            val state = load()
            (state.history + listOfNotNull(state.lastAcknowledged, state.pending)).filter {
                it.earnedObserved && it.earnedProvenance == RewardProvenance.GOOGLE_REWARDED_SDK &&
                    it.earnedAtMillis != null
            }
        }
        var recovered = false
        for (entry in entries) {
            val lesson = repository.rewardLessonFor(entry.ids())
            if (lesson == null) {
                check(repository.hasExactAppliedReward(entry.ids(), checkNotNull(entry.earnedAtMillis),
                    checkNotNull(entry.earnedProvenance))) { "Recorded Rewarded callback has no matching authorization" }
                continue
            }
            val evidence = RewardEvidence(entry.presentation, entry.session, entry.event, lesson,
                checkNotNull(entry.earnedAtMillis), checkNotNull(entry.earnedProvenance))
            when (repository.persistEarnedEvidence(evidence)) {
                com.example.learndsandalgorithm.data.repository.EvidenceResult.ALREADY_APPLIED -> recovered = true
                com.example.learndsandalgorithm.data.repository.EvidenceResult.PERSISTED_AWAITING_RECONCILIATION -> {
                    repository.reconcileAvailableEvidence()
                    recovered = true // Durably retained even when settlement must wait.
                }
                else -> error("Recorded Rewarded callback conflicts with repository authorization")
            }
        }
        // Last acknowledged remains available to policy recovery. Older entries are
        // removed only after the repository confirms the exact durable applied evidence.
        for (entry in entries) {
            if (!repository.compactSettledAuthorization(entry.ids(), checkNotNull(entry.earnedAtMillis),
                    checkNotNull(entry.earnedProvenance))) continue
            withMonitor(lock) {
                val state = load()
                if (state.history.any { it == entry })
                    store(state.copy(history = state.history.filterNot { it == entry }))
            }
        }
        return recovered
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
