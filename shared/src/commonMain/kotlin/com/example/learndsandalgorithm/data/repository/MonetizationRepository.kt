package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.core.advertising.RewardEvidence
import com.example.learndsandalgorithm.core.advertising.RewardProvenance
import com.example.learndsandalgorithm.core.advertising.RewardedIds
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

fun interface MonetizationClock { fun nowMillis(): Long }

/** Local wall clock can be changed by the user; passes are not tamper-proof. */
@OptIn(ExperimentalTime::class)
object SystemMonetizationClock : MonetizationClock {
    override fun nowMillis(): Long = Clock.System.now().toEpochMilliseconds()
}

/** Replaces one complete record. A failed write must throw; outcomes can be ambiguous.
 * Production adapters stop reads and writes after a reported commit failure. Platform commit
 * confirmation is not a guarantee against every power-loss or OS persistence failure. */
class MonetizationStorageException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

interface MonetizationStorage {
    /** Instances backed by the same record must share this process-local key. */
    val coordinationKey: Any get() = this
    fun read(): String?
    fun write(record: String)
}

/** Versions 1–3 are decoded only for validation and migration; their topic fields are discarded. */
@Serializable
private data class LegacyStoredState(
    val version: Int,
    val lessonPasses: Map<String, Long>,
    val topicPasses: Map<String, Long>,
    val lessonProgress: Map<String, Int>,
    val topicProgress: Map<String, Int>,
    val rewardEvents: Set<String>,
    val lessonActivations: Int? = null,
    val topicActivations: Int? = null,
    val pendingLesson: String? = null,
    val pendingTopic: String? = null,
    val lessonInFlight: String? = null,
    val topicInFlight: String? = null,
    val usedSessionIds: Set<String> = emptySet()
)

@Serializable
private data class ClosedRewardAuthorization(
    val lessonId: String, val sessionId: String, val presentationId: String, val eventId: String,
    val evidence: RewardEvidence? = null
)

/** V4 keeps only lesson state. Legacy conflicts remain explicit until resolved by the user. */
@Serializable
private data class StoredState(
    val version: Int = 5,
    val lessonPasses: Map<String, Long> = emptyMap(),
    val lessonProgress: Map<String, Int> = emptyMap(),
    val rewardEvents: Set<String> = emptySet(),
    val lessonActivations: Int = 0,
    val pendingLesson: String? = null,
    val lessonInFlight: String? = null,
    val usedSessionIds: Set<String> = emptySet(),
    val legacyConflicts: Boolean = false,
    val authorizedPresentationId: String? = null,
    val authorizedEventId: String? = null,
    val pendingEvidence: RewardEvidence? = null,
    val appliedEvidence: Map<String, RewardEvidence> = emptyMap(),
    val closedRewards: Map<String, ClosedRewardAuthorization> = emptyMap()
)

enum class EvidenceResult { APPLIED, ALREADY_APPLIED, NOTHING_TO_RECONCILE, PERSISTED_AWAITING_RECONCILIATION, INVALID, INCONSISTENT }
enum class RewardBindingResult { BOUND, ALREADY_BOUND, INVALID, INCONSISTENT }

/** Read-only recovery view; a repository instance is not evidence of a new process. */
data class RewardRecoverySnapshot(val lessonId: String?, val sessionId: String?,
    val presentationId: String?, val eventId: String?, val pendingEvidence: RewardEvidence?,
    val hasUnconfirmedEvidence: Boolean)

/** Process-local identity of a new, empty target selected for one presentation attempt. */
internal class RewardedSelectionLease

/**
 * All instances in this process share a lock. Storage is read on every operation so recreated
 * repositories do not retain stale snapshots. Cross-process writers are not supported.
 * Device clock changes can alter expiration; app data deletion, reinstallation, or a modified
 * application can reset or bypass local limits. Reward-event and used-session histories grow
 * without bound and need a future retention strategy that preserves deduplication guarantees. On storage failure,
 * surface the error and do not offer rewards or authorize pass-based access until recovery;
 * never clear the record to recover. iOS persistence and synchronization require device validation.
 */
class MonetizationRepository(
    private val content: ContentRepository,
    private val storage: MonetizationStorage,
    private val clock: MonetizationClock = SystemMonetizationClock,
    private val premium: PremiumEntitlementProvider = PremiumEntitlementProvider { false }
) {
    companion object {
        private val lock = Mutex()
        // Kept until a confirmed write or explicit invalid-association result; never survives process death.
        private data class RetainedEvidence(val evidence: RewardEvidence, val associated: Boolean)
        private val unconfirmedEvidence = mutableMapOf<Any, RetainedEvidence>()
        private data class InitialSelectionWrite(val previous: String?)
        private data class TemporarySelection(val lease: RewardedSelectionLease, val record: String,
            val sessionId: String? = null, val pendingRecord: String? = null, val pendingSessionId: String? = null,
            val abandoned: Boolean = false, val initialWrite: InitialSelectionWrite? = null)
        private val temporarySelections = mutableMapOf<Any, TemporarySelection>()
        private fun validEvidenceShape(e: RewardEvidence) = e.presentationId.isNotBlank() &&
            e.sessionId.isNotBlank() && e.eventId.isNotBlank() && !e.lessonId.isNullOrBlank() &&
            e.earnedAtMillis >= 0 && e.provenance == RewardProvenance.GOOGLE_REWARDED_SDK
    }
    private val json = Json { encodeDefaults = true }

    /** Called under the repository lock. Only an exact retained before/after record can resolve a failed write. */
    private fun resolveTemporarySelection(key: Any): TemporarySelection? {
        val claim = temporarySelections[key] ?: return null
        claim.initialWrite?.let { initial ->
            val observed = storageRead()
            if (observed == claim.record) {
                val resolved = claim.copy(initialWrite = null)
                temporarySelections[key] = resolved
                return resolved
            }
            if (observed == initial.previous) {
                temporarySelections.remove(key)
                return null
            }
            return claim
        }
        val pending = claim.pendingRecord ?: return claim
        val observed = storageRead()
        val resolved = when (observed) {
            pending -> claim.copy(record = pending, sessionId = claim.pendingSessionId,
                pendingRecord = null, pendingSessionId = null)
            claim.record -> claim.copy(pendingRecord = null, pendingSessionId = null)
            else -> return claim
        }
        temporarySelections[key] = resolved
        return resolved
    }

    suspend fun rewardRecoverySnapshot(): RewardRecoverySnapshot = withContext(Dispatchers.Default) { lock.withLock {
        val state = load()
        RewardRecoverySnapshot(state.pendingLesson, state.lessonInFlight, state.authorizedPresentationId,
            state.authorizedEventId, state.pendingEvidence, unconfirmedEvidence.containsKey(storage.coordinationKey))
    } }

    /** Recovery-only boundary: a new reservation cannot race the non-suspending action. */
    internal suspend fun ifNoRewardReservation(action: () -> Boolean): Boolean = withContext(Dispatchers.Default) { lock.withLock {
        val state = load()
        if (state.lessonInFlight != null || state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey))
            false else action()
    } }

    /** Holds the existing repository lock only for the short non-suspending SDK invocation. */
    internal suspend fun ifExactRewardBinding(target: PassTarget, ids: RewardedIds, action: () -> Unit): Boolean = lock.withLock {
        val state = load()
        if (state.pendingLesson != target.id || state.lessonInFlight != ids.sessionId ||
            state.authorizedPresentationId != ids.presentationId || state.authorizedEventId != ids.eventId ||
            state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) false
        else { action(); true }
    }

    private fun storageRead(): String? = try { storage.read() }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { throw MonetizationStorageException("Monetization storage read failed", e) }

    private fun storageWrite(record: String) {
        try { storage.write(record) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { throw MonetizationStorageException("Monetization storage write failed", e) }
    }

    private fun load(validationTime: Long? = null): StoredState {
        val raw = storageRead() ?: return StoredState()
        val state = try {
            val parsed = json.parseToJsonElement(raw)
            val version = parsed.jsonObject["version"]?.toString()?.toIntOrNull()
                ?: error("Missing version")
            if (version == 4 || version == 5) {
                val required = setOf("version", "lessonPasses", "lessonProgress", "rewardEvents", "lessonActivations", "pendingLesson", "lessonInFlight", "usedSessionIds", "legacyConflicts")
                require(parsed.jsonObject.keys.containsAll(required)) { "Incomplete V4 state" }
                if (version == 5) {
                    require(parsed.jsonObject.keys.containsAll(setOf("closedRewards", "appliedEvidence",
                        "pendingEvidence", "authorizedPresentationId", "authorizedEventId")))
                    require(parsed.jsonObject.getValue("closedRewards").jsonObject.values.all {
                        it.jsonObject.keys.containsAll(setOf("lessonId", "sessionId", "presentationId", "eventId", "evidence"))
                    })
                }
                val current = json.decodeFromString<StoredState>(raw)
                if (version == 4) require(current.closedRewards.isEmpty())
                require(current.lessonPasses.all { it.key.isNotBlank() && it.value > 0 } &&
                    current.lessonProgress.all { it.key.isNotBlank() && it.value > 0 } &&
                    current.rewardEvents.none { it.isBlank() } && current.usedSessionIds.none { it.isBlank() } &&
                    current.lessonActivations in 0..2 &&
                    (current.lessonPasses.isEmpty() || current.lessonActivations > 0) &&
                    (current.pendingLesson == null || current.pendingLesson.isNotBlank()) &&
                    (current.lessonInFlight == null || (current.pendingLesson != null && current.lessonInFlight in current.usedSessionIds)) &&
                    current.closedRewards.all { (id, closed) ->
                        id == closed.eventId && id.isNotBlank() && closed.lessonId.isNotBlank() &&
                        closed.sessionId in current.usedSessionIds && closed.presentationId.isNotBlank() &&
                        closed.sessionId != current.lessonInFlight &&
                        (closed.evidence == null || (validEvidenceShape(closed.evidence) &&
                            closed.evidence.eventId == id && closed.evidence.sessionId == closed.sessionId &&
                            closed.evidence.presentationId == closed.presentationId && closed.evidence.lessonId == closed.lessonId)) &&
                        (id !in current.rewardEvents || (closed.evidence != null && current.appliedEvidence[id] == closed.evidence)) &&
                        closed.presentationId != current.authorizedPresentationId && id != current.authorizedEventId
                    } && current.closedRewards.values.map { it.sessionId }.distinct().size == current.closedRewards.size &&
                    current.closedRewards.values.map { it.presentationId }.distinct().size == current.closedRewards.size &&
                    current.appliedEvidence.all { (id, evidence) -> id == evidence.eventId && id in current.rewardEvents && validEvidenceShape(evidence) } &&
                    ((current.authorizedPresentationId == null && current.authorizedEventId == null) ||
                        (!current.authorizedPresentationId.isNullOrBlank() && !current.authorizedEventId.isNullOrBlank() && current.lessonInFlight != null)) &&
                    (current.pendingEvidence == null || validEvidenceShape(current.pendingEvidence)) &&
                    (current.legacyConflicts || (current.lessonPasses.size <= current.lessonActivations &&
                        current.lessonProgress.size <= 1 &&
                        (current.lessonProgress.isEmpty() || current.pendingLesson != null) &&
                        (current.pendingLesson == null || current.lessonProgress.keys.all { it == current.pendingLesson }) &&
                        current.lessonPasses.values.count { it > (validationTime ?: now()) } <= 1))) { "Invalid V4 state" }
                return if (version == 4) current.copy(version = 5) else current
            }
            val decoded = json.decodeFromString<LegacyStoredState>(raw)
            if (decoded.version == 3) {
                val required = setOf("pendingLesson", "pendingTopic", "lessonInFlight", "topicInFlight", "usedSessionIds")
                require(parsed.jsonObject.keys.containsAll(required)) { "Incomplete V3 session state" }
            }
            decoded
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { throw MonetizationStorageException("Invalid monetization state", e) }
        if (!((state.version in 1..3) &&
            state.lessonPasses.all { it.key.isNotBlank() && it.value > 0 } &&
            state.topicPasses.all { it.key.isNotBlank() && it.value > 0 } &&
            state.lessonProgress.all { it.key.isNotBlank() && it.value > 0 &&
                (state.version != 1 || it.value < PassKind.LESSON.rewardsRequired) } &&
            state.topicProgress.all { it.key.isNotBlank() && it.value > 0 &&
                (state.version != 1 || it.value < 4) } &&
            state.rewardEvents.none { it.isBlank() } &&
            state.usedSessionIds.none { it.isBlank() } &&
            (state.pendingLesson == null || state.pendingLesson.isNotBlank()) &&
            (state.pendingTopic == null || state.pendingTopic.isNotBlank()) &&
            (state.version != 3 || state.pendingLesson == null || state.lessonProgress.keys.all { it == state.pendingLesson }) &&
            (state.version != 3 || state.pendingTopic == null || state.topicProgress.keys.all { it == state.pendingTopic }) &&
            (state.lessonInFlight == null || (state.pendingLesson != null && state.lessonInFlight in state.usedSessionIds)) &&
            (state.topicInFlight == null || (state.pendingTopic != null && state.topicInFlight in state.usedSessionIds)) &&
            (state.lessonInFlight == null || state.lessonInFlight != state.topicInFlight) &&
            (state.version == 1 || (state.lessonActivations != null && state.lessonActivations in 0..2 &&
                state.topicActivations != null && state.topicActivations in 0..1 &&
                (state.lessonPasses.isEmpty() || state.lessonActivations > 0) &&
                (state.topicPasses.isEmpty() || state.topicActivations > 0))) &&
            (state.version != 3 || (state.lessonPasses.size <= state.lessonActivations!! &&
                state.topicPasses.size <= state.topicActivations!! &&
                state.lessonProgress.size <= 1 && state.topicProgress.size <= 1 &&
                (state.lessonProgress.isEmpty() || state.pendingLesson != null) &&
                (state.topicProgress.isEmpty() || state.pendingTopic != null) &&
                state.lessonPasses.values.count { it > (validationTime ?: now()) } <= 1)))) throw MonetizationStorageException("Unsupported or invalid monetization state")
        // A truly empty V1 record has no history. Otherwise renewals may have overwritten
        // earlier expirations, so conservatively exhaust the lesson pool when any history exists.
        val migratedLegacy = if (state.version != 1) state else {
            val emptyHistory = state.lessonPasses.isEmpty() && state.topicPasses.isEmpty() &&
                state.lessonProgress.isEmpty() && state.topicProgress.isEmpty() && state.rewardEvents.isEmpty() &&
                state.pendingLesson == null && state.pendingTopic == null &&
                state.lessonInFlight == null && state.topicInFlight == null && state.usedSessionIds.isEmpty() &&
                state.lessonActivations == null && state.topicActivations == null
            state.copy(version = 2, lessonActivations = if (emptyHistory) 0 else 2,
                topicActivations = if (emptyHistory) 0 else 1)
        }
        val migrated = StoredState(
            lessonPasses = migratedLegacy.lessonPasses,
            lessonProgress = migratedLegacy.lessonProgress,
            rewardEvents = migratedLegacy.rewardEvents,
            lessonActivations = migratedLegacy.lessonActivations!!,
            pendingLesson = migratedLegacy.pendingLesson,
            lessonInFlight = migratedLegacy.lessonInFlight,
            usedSessionIds = migratedLegacy.usedSessionIds,
            legacyConflicts = migratedLegacy.version != 3
        )
        storageWrite(json.encodeToString(migrated))
        return migrated
    }

    private fun now(): Long = clock.nowMillis().also { require(it >= 0) { "Invalid wall clock" } }

    fun currentTimeMillis(): Long = now()

    /** Preserve legacy lesson conflicts and histories until they satisfy current constraints. */
    private fun upgradeIfConsistent(state: StoredState, time: Long): StoredState {
        if (!state.legacyConflicts) return state
        val consistent = state.lessonPasses.size <= state.lessonActivations &&
            state.lessonProgress.size <= 1 &&
            (state.lessonProgress.isEmpty() || (state.pendingLesson != null && state.lessonProgress.keys.all { it == state.pendingLesson })) &&
            state.lessonPasses.values.count { it > time } <= 1
        return if (consistent) state.copy(legacyConflicts = false) else state
    }

    private fun lessonAccess(lesson: Lesson, hasPremium: Boolean, lessonPass: Boolean): LessonAccess = when {
        lesson.id in FreeLessonCatalog.lessonIds -> LessonAccess.FREE
        hasPremium -> LessonAccess.PREMIUM
        lessonPass -> LessonAccess.LESSON_PASS
        else -> LessonAccess.LOCKED
    }

    /** An operation-scoped view. The caller must supply a canonical, valid lesson. */
    inner class EntitlementSnapshot internal constructor(
        val premium: Boolean,
        val premiumVerificationAvailable: Boolean,
        val temporaryPassesAvailable: Boolean,
        val evaluatedAtMillis: Long,
        val activeLessonPasses: Map<String, Long>,
        val pendingLessonProgress: Map<String, Int>
    ) {
        fun access(lesson: Lesson): LessonAccess = lessonAccess(lesson, premium,
            lesson.id in activeLessonPasses)
    }

    /** Read once per eligibility operation; the first read may persist a legacy migration. */
    suspend fun entitlementSnapshot(): EntitlementSnapshot = withContext(Dispatchers.Default) {
        val verified = try { premium.hasVerifiedLifetimePremium() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { null }
        lock.withLock {
            val hasPremium = verified == true
            try {
                val state = load()
                val time = now()
                EntitlementSnapshot(hasPremium, verified != null, true, time, state.lessonPasses.filterValues { it > time }.toMap(),
                    state.lessonProgress.toMap())
            } catch (e: MonetizationStorageException) {
                EntitlementSnapshot(hasPremium, verified != null, false, now(), emptyMap(), emptyMap())
            }
        }
    }

    suspend fun access(lessonId: String): LessonAccess {
        val lesson = content.getLessonById(lessonId) ?: return LessonAccess.LOCKED
        if (lesson.id in FreeLessonCatalog.lessonIds) return LessonAccess.FREE
        val snapshot = entitlementSnapshot()
        val access = snapshot.access(lesson)
        if (access != LessonAccess.LOCKED) return access
        if (!snapshot.temporaryPassesAvailable) throw MonetizationStorageException("Monetization storage unavailable")
        if (!snapshot.premiumVerificationAvailable) throw IllegalStateException("Premium verification unavailable")
        return LessonAccess.LOCKED
    }

    suspend fun progress(target: PassTarget): RewardProgress = withContext(Dispatchers.Default) { lock.withLock {
        val state = load()
        val progress = state.lessonProgress
        val passes = state.lessonPasses
        RewardProgress(progress[target.id] ?: 0, target.kind.rewardsRequired, passes[target.id])
    } }

    /**
     * Lists all stored progress in stable ID order. Legacy records can contain more than one
     * target per kind; callers must resolve that conflict explicitly rather than discarding it.
     */
    suspend fun pendingProgress(kind: PassKind): Map<String, Int> = withContext(Dispatchers.Default) {
        lock.withLock {
            val state = load()
            val progress = state.lessonProgress
            progress.entries.sortedBy { it.key }.associate { it.key to it.value }
        }
    }

    private suspend fun validTarget(target: PassTarget): Boolean = content.getLessonById(target.id) != null

    private fun isPermanentlyFree(target: PassTarget): Boolean = target.id in FreeLessonCatalog.lessonIds

    private fun statusFromState(target: PassTarget, state: StoredState, time: Long,
        hasPremium: Boolean, isFree: Boolean): PassStatus {
        val passes = state.lessonPasses
        val progress = state.lessonProgress
        val earned = progress[target.id] ?: 0
        val expires = passes[target.id]
        val remaining = 2 - state.lessonActivations
        val active = expires != null && expires > time
        val lifecycle = when {
            active -> PassLifecycle.ACTIVE
            earned >= target.kind.rewardsRequired -> PassLifecycle.READY
            earned > 0 -> PassLifecycle.PARTIAL
            expires != null -> PassLifecycle.EXPIRED
            else -> PassLifecycle.NOT_STARTED
        }
        val eligibility = when {
            isFree -> AcquisitionEligibility.FREE
            hasPremium -> AcquisitionEligibility.PREMIUM
            active -> AcquisitionEligibility.ACTIVE
            remaining == 0 -> AcquisitionEligibility.EXHAUSTED
            state.lessonPasses.values.any { it > time } -> AcquisitionEligibility.ANOTHER_LESSON_ACTIVE
            earned >= target.kind.rewardsRequired -> AcquisitionEligibility.READY_TO_ACTIVATE
            else -> AcquisitionEligibility.ELIGIBLE
        }
        return PassStatus(lifecycle, eligibility, earned, remaining, expires)
    }

    private fun previewFromState(target: PassTarget, state: StoredState, time: Long,
        hasPremium: Boolean, isFree: Boolean): PendingTargetPreview {
        val progress = state.lessonProgress
        val selected = state.pendingLesson
        val conflicts = (progress.keys + listOfNotNull(selected)).filter { it != target.id }
            .sorted().associateWith { progress[it] ?: 0 }
        return PendingTargetPreview(statusFromState(target, state, time, hasPremium, isFree), conflicts,
            conflicts.filterValues { it >= target.kind.rewardsRequired }.keys, state.rewardEvents.size,
            selected == target.id, state.closedRewards.values.count {
                it.lessonId == target.id && it.evidence != null && it.eventId !in state.rewardEvents
            })
    }

    /** Retained records and counters from one storage read; null storage means unavailable. */
    internal data class MyPassesStored(
        val lessonPasses: Map<String, Long>,
        val lessonPending: Map<String, PendingTargetPreview>,
        val deferredRewards: Map<String, Int>,
        val lessonRemaining: Int
    )
    internal data class MyPassesSnapshot(val premium: Boolean?, val evaluatedAtMillis: Long,
        val stored: MyPassesStored?)

    internal suspend fun myPassesSnapshot(): MyPassesSnapshot {
        val verified = try { premium.hasVerifiedLifetimePremium() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { null }
        return withContext(Dispatchers.Default) { lock.withLock {
            val time = now()
            val state = try { load(time) } catch (e: MonetizationStorageException) { null }
            val stored = state?.let { record ->
                fun pending(kind: PassKind, progress: Map<String, Int>, selected: String?): Map<String, PendingTargetPreview> =
                    (progress.keys + listOfNotNull(selected)).sorted().associateWith { id ->
                        previewFromState(PassTarget(kind, id), record, time, verified == true, false)
                    }
                val deferred = record.closedRewards.values.filter {
                    it.evidence != null && it.eventId !in record.rewardEvents
                }.groupingBy { it.lessonId }.eachCount()
                val pending = pending(PassKind.LESSON, record.lessonProgress, record.pendingLesson).toMutableMap()
                deferred.keys.forEach { id ->
                    if (id !in pending) pending[id] = previewFromState(PassTarget(PassKind.LESSON, id), record, time, verified == true, false)
                }
                MyPassesStored(record.lessonPasses.toMap(), pending, deferred, 2 - record.lessonActivations)
            }
            MyPassesSnapshot(verified, time, stored)
        } }
    }

    /** A verified, operation-scoped read for the unlock modal. */
    internal data class UnlockSnapshot(val entitlement: EntitlementSnapshot,
        val previews: Map<PassTarget, PendingTargetPreview>)

    internal suspend fun unlockSnapshot(targets: List<PassTarget>): UnlockSnapshot {
        val free = targets.associateWith { target ->
            require(target.id.isNotBlank() && validTarget(target)) { "Invalid target" }
            isPermanentlyFree(target)
        }
        val verified = premium.hasVerifiedLifetimePremium()
        return withContext(Dispatchers.Default) { lock.withLock {
            val time = now()
            val state = load(time)
            val entitlement = EntitlementSnapshot(verified, true, true, time,
                state.lessonPasses.filterValues { it > time }.toMap(), state.lessonProgress.toMap())
            UnlockSnapshot(entitlement, targets.associateWith {
                previewFromState(it, state, time, verified, free.getValue(it))
            })
        } }
    }

    /** Storage and premium verification errors propagate. */
    suspend fun status(target: PassTarget): PassStatus {
        if (target.id.isBlank() || !validTarget(target))
            return PassStatus(null, AcquisitionEligibility.INVALID_TARGET, 0, 0, null)
        return unlockSnapshot(listOf(target)).previews.getValue(target).status
    }

    suspend fun previewPendingTarget(target: PassTarget): PendingTargetPreview {
        if (target.id.isBlank() || !validTarget(target))
            return PendingTargetPreview(PassStatus(null, AcquisitionEligibility.INVALID_TARGET, 0, 0, null),
                emptyMap(), emptySet(), 0)
        return unlockSnapshot(listOf(target)).previews.getValue(target)
    }

    /**
     * Confirm with both the exact old targets/counts and the rewardEventCount from the preview;
     * a stale snapshot returns CONFLICT. Completed rewards are never discarded. Batch 4.3 must register and finish
     * ad sessions before allowing target changes.
     */
    suspend fun selectPendingTarget(target: PassTarget, confirmedDiscard: Map<String, Int>? = null, confirmedEventCount: Int? = null): PendingSelectionResult =
        selectPendingTargetInternal(target, confirmedDiscard, confirmedEventCount, null)

    internal suspend fun selectPendingTargetForPresentation(target: PassTarget, lease: RewardedSelectionLease): PendingSelectionResult =
        selectPendingTargetInternal(target, null, null, lease)

    private suspend fun selectPendingTargetInternal(target: PassTarget, confirmedDiscard: Map<String, Int>?,
        confirmedEventCount: Int?, lease: RewardedSelectionLease?): PendingSelectionResult {
        if (target.id.isBlank() || !validTarget(target)) return PendingSelectionResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock PendingSelectionResult.IN_FLIGHT
            val unnecessary = isFree || premium.hasVerifiedLifetimePremium()
            val current = state.pendingLesson
            val flight = state.lessonInFlight
            val progress = state.lessonProgress
            val time = now()
            val passes = state.lessonPasses
            val remaining = 2 - state.lessonActivations
            if (unnecessary || remaining == 0 || (passes[target.id] ?: 0L) > time ||
                state.lessonPasses.values.any { it > time }) return@withLock PendingSelectionResult.INELIGIBLE
            val conflicts = (progress.keys + listOfNotNull(current)).filter { it != target.id }.toSet()
            if (flight != null && (current != target.id || conflicts.isNotEmpty()))
                return@withLock PendingSelectionResult.IN_FLIGHT
            if (conflicts.any { (progress[it] ?: 0) >= target.kind.rewardsRequired }) return@withLock PendingSelectionResult.PROTECTED
            if ((conflicts.isNotEmpty() || confirmedDiscard != null || confirmedEventCount != null) &&
                (confirmedDiscard != conflicts.associateWith { progress[it] ?: 0 } ||
                    confirmedEventCount != state.rewardEvents.size)) return@withLock PendingSelectionResult.CONFLICT
            val retained = progress.filterKeys { it !in conflicts }
            val selected = state.copy(pendingLesson = target.id, lessonProgress = retained)
            val updated = upgradeIfConsistent(selected, time)
            // Another successful selection, even of the same target, supersedes an old claim.
            temporarySelections.remove(storage.coordinationKey)
            if (updated != state) {
                val record = json.encodeToString(updated)
                if (lease != null && state.pendingLesson == null && state.lessonProgress.isEmpty() &&
                    state.lessonInFlight == null && state.closedRewards.values.none { it.evidence != null && it.eventId !in state.rewardEvents }) {
                    // Retain the exact candidate before an ambiguous write can throw.
                    temporarySelections[storage.coordinationKey] = TemporarySelection(lease, record,
                        initialWrite = InitialSelectionWrite(storageRead()))
                }
                storageWrite(record)
                temporarySelections[storage.coordinationKey]?.takeIf { it.lease === lease && it.initialWrite != null }?.let {
                    temporarySelections[storage.coordinationKey] = it.copy(initialWrite = null)
                }
            }
            PendingSelectionResult.SELECTED
        } }
    }

    /** Clear only the unchanged empty selection written by this exact process-local request. */
    internal suspend fun clearPresentationSelection(lease: RewardedSelectionLease): Boolean =
        withContext(Dispatchers.Default + NonCancellable) { lock.withLock {
            val key = storage.coordinationKey
            val claim = resolveTemporarySelection(key) ?: return@withLock false
            if (claim.lease !== lease || claim.pendingRecord != null || claim.initialWrite != null) return@withLock false
            val record = storageRead()
            // A mismatch can be an ambiguous or in-flight write. Keep the exact claim;
            // a later explicit selection still supersedes it under the same repository lock.
            if (record != claim.record) return@withLock false
            val state = load()
            if (state.pendingLesson == null) {
                // An earlier clear may have committed before reporting failure.
                temporarySelections.remove(key)
                return@withLock true
            }
            if (state.lessonProgress.isNotEmpty() || state.lessonInFlight != null ||
                state.pendingEvidence != null || unconfirmedEvidence.containsKey(key) ||
                state.closedRewards.values.any { it.evidence != null && it.eventId !in state.rewardEvents }) return@withLock false
            val cleared = json.encodeToString(state.copy(pendingLesson = null))
            temporarySelections[key] = claim.copy(pendingRecord = cleared, pendingSessionId = null)
            storageWrite(cleared)
            temporarySelections.remove(key)
            true
        } }

    /** A superseded or pre-existing selection needs no cleanup. A still-owned claim that
     * cannot be cleared remains unresolved and must stay available for an explicit retry. */
    internal suspend fun resolvePresentationSelection(lease: RewardedSelectionLease) {
        if (clearPresentationSelection(lease)) return
        val stillOwned = withContext(Dispatchers.Default) { lock.withLock {
            temporarySelections[storage.coordinationKey]?.lease === lease
        } }
        check(!stillOwned) { "Presentation selection cleanup is unresolved" }
    }

    /** Mark only a request that ended before ownership was handed to a process owner. */
    internal suspend fun abandonPresentationSelection(lease: RewardedSelectionLease) {
        withContext(Dispatchers.Default + NonCancellable) { lock.withLock {
            val key = storage.coordinationKey
            val claim = temporarySelections[key]
            if (claim?.lease === lease) temporarySelections[key] = claim.copy(abandoned = true)
        } }
        resolvePresentationSelection(lease)
    }

    /** An explicit later unlock can retry a failed pre-handoff cleanup in this process. */
    internal suspend fun recoverAbandonedPresentationSelection() {
        val lease = withContext(Dispatchers.Default) { lock.withLock {
            temporarySelections[storage.coordinationKey]?.takeIf { it.abandoned }?.lease
        } } ?: return
        resolvePresentationSelection(lease)
    }

    /** Select the original lesson for a reward already earned. Unlike new acquisitions,
     * this does not require an available activation: the credit must remain recoverable even
     * when a pass or Premium became active after the original advertisement. */
    internal suspend fun settleDeferredReward(target: PassTarget, confirmedDiscard: Map<String, Int>,
        confirmedEventCount: Int, expectedDeferredCount: Int? = null): PendingSelectionResult {
        if (target.id.isBlank() || !validTarget(target)) return PendingSelectionResult.INVALID_TARGET
        return withContext(Dispatchers.Default + NonCancellable) { lock.withLock {
            val state = load()
            if (state.lessonInFlight != null || state.pendingEvidence != null ||
                unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock PendingSelectionResult.IN_FLIGHT
            val deferred = state.closedRewards.values.filter {
                it.lessonId == target.id && it.evidence != null && it.eventId !in state.rewardEvents
            }
            if (deferred.isEmpty()) return@withLock PendingSelectionResult.INELIGIBLE
            if (expectedDeferredCount != null && expectedDeferredCount != deferred.size) return@withLock PendingSelectionResult.CONFLICT
            val conflicts = (state.lessonProgress.keys + listOfNotNull(state.pendingLesson)).filter { it != target.id }.toSet()
            if (conflicts.any { (state.lessonProgress[it] ?: 0) >= target.kind.rewardsRequired }) return@withLock PendingSelectionResult.PROTECTED
            if (confirmedEventCount != state.rewardEvents.size || confirmedDiscard != conflicts.associateWith { state.lessonProgress[it] ?: 0 })
                return@withLock PendingSelectionResult.CONFLICT
            check(content.getLessonById(target.id)?.id == target.id) { "Original lesson unavailable" }
            val time = now()
            val unnecessary = premium.hasVerifiedLifetimePremium() || isPermanentlyFree(target)
            var next = upgradeIfConsistent(state.copy(pendingLesson = target.id,
                lessonProgress = state.lessonProgress.filterKeys { it !in conflicts }), time)
            for (closed in deferred) next = applyClosedEvidence(next, closed, time, unnecessary)
            storageWrite(json.encodeToString(next))
            PendingSelectionResult.SELECTED
        } }
    }

    /**
     * Resolves only pre-V3 conflicts by retaining an existing progress target. This is not a
     * new acquisition, but discarding conflicts requires the retained target to be eligible.
     * The caller must display all progress and explicitly confirm the exact
     * targets/counts and rewardEventCount from a preview. Completed rewards, passes and event
     * history are never discarded.
     */
    suspend fun resolveLegacyProgress(target: PassTarget, confirmedDiscard: Map<String, Int>, confirmedEventCount: Int): PendingSelectionResult {
        if (target.id.isBlank() || !validTarget(target)) return PendingSelectionResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock PendingSelectionResult.IN_FLIGHT
            if (isFree || !state.legacyConflicts) return@withLock PendingSelectionResult.INELIGIBLE
            val progress = state.lessonProgress
            val flight = state.lessonInFlight
            if (flight != null) return@withLock PendingSelectionResult.IN_FLIGHT
            if (target.id !in progress) return@withLock PendingSelectionResult.INELIGIBLE
            val current = state.pendingLesson
            val conflicts = (progress.keys + listOfNotNull(current)).filter { it != target.id }.toSet()
            if (conflicts.associateWith { progress[it] ?: 0 } != confirmedDiscard || confirmedEventCount != state.rewardEvents.size) return@withLock PendingSelectionResult.CONFLICT
            if (conflicts.any { (progress[it] ?: 0) >= target.kind.rewardsRequired }) return@withLock PendingSelectionResult.PROTECTED
            val time = now()
            val passes = state.lessonPasses
            val remaining = 2 - state.lessonActivations
            if (conflicts.isNotEmpty() && (premium.hasVerifiedLifetimePremium() || remaining == 0 ||
                (passes[target.id] ?: 0L) > time || state.lessonPasses.values.any { it > time }))
                return@withLock PendingSelectionResult.INELIGIBLE
            val kept = progress.filterKeys { it == target.id }
            val selected = state.copy(pendingLesson = target.id, lessonProgress = kept)
            val updated = upgradeIfConsistent(selected, time)
            if (updated != state) storageWrite(json.encodeToString(updated))
            PendingSelectionResult.SELECTED
        } }
    }

    /** Prioritize an existing legacy target without discarding any other legacy rewards.
     * Resolve partial conflicts before earning further rewards; fully earned progress may be
     * activated when pass rules permit. No ad may start
     * while other legacy targets of that kind remain unresolved. */
    suspend fun prioritizeLegacyEarned(target: PassTarget, confirmedCurrent: String? = null, confirmedEventCount: Int? = null): PendingSelectionResult {
        if (target.id.isBlank() || !validTarget(target)) return PendingSelectionResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock PendingSelectionResult.IN_FLIGHT
            if (isFree || !state.legacyConflicts) return@withLock PendingSelectionResult.INELIGIBLE
            val progress = state.lessonProgress
            val flight = state.lessonInFlight
            val current = state.pendingLesson
            if (flight != null) return@withLock PendingSelectionResult.IN_FLIGHT
            if ((progress[target.id] ?: 0) <= 0) return@withLock PendingSelectionResult.INELIGIBLE
            if (current != null && current != target.id &&
                (confirmedCurrent != current || confirmedEventCount != state.rewardEvents.size)) return@withLock PendingSelectionResult.CONFLICT
            val updated = state.copy(pendingLesson = target.id)
            if (updated != state) storageWrite(json.encodeToString(updated))
            PendingSelectionResult.SELECTED
        } }
    }

    /**
     * Batch 4.3 must select the target, reserve a globally unique session ID before showing
     * an ad, and retain its target and ID through callback delivery and process recreation.
     * Only a confirmed earned callback may be recorded. Retry a failed storage operation with
     * the same session and event IDs; never start a replacement session to retry that reward.
     */
    suspend fun beginRewardSession(target: PassTarget, sessionId: String): RewardSessionResult =
        beginRewardSessionInternal(target, sessionId, null)

    internal suspend fun beginRewardSessionForPresentation(target: PassTarget, sessionId: String,
        lease: RewardedSelectionLease?): RewardSessionResult = beginRewardSessionInternal(target, sessionId, lease)

    private suspend fun beginRewardSessionInternal(target: PassTarget, sessionId: String,
        lease: RewardedSelectionLease?): RewardSessionResult {
        if (target.id.isBlank() || sessionId.isBlank() || !validTarget(target)) return RewardSessionResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock RewardSessionResult.IN_FLIGHT
            val unnecessary = isFree || premium.hasVerifiedLifetimePremium()
            val pending = state.pendingLesson
            val flight = state.lessonInFlight
            val progress = state.lessonProgress
            val passes = state.lessonPasses
            val remaining = 2 - state.lessonActivations
            val time = now()
            if (sessionId in state.usedSessionIds) return@withLock RewardSessionResult.REUSED_ID
            if (flight != null) return@withLock RewardSessionResult.IN_FLIGHT
            if (pending != target.id || unnecessary || remaining == 0 ||
                progress.keys.any { it != target.id } ||
                (progress[target.id] ?: 0) >= target.kind.rewardsRequired || (passes[target.id] ?: 0) > time ||
                state.lessonPasses.values.any { it > time }) return@withLock RewardSessionResult.INELIGIBLE
            val key = storage.coordinationKey
            val claim = resolveTemporarySelection(key)?.takeIf {
                lease != null && it.lease === lease && it.sessionId == null && it.pendingRecord == null && storageRead() == it.record
            }
            val updated = state.copy(lessonInFlight = sessionId, usedSessionIds = state.usedSessionIds + sessionId)
            val record = json.encodeToString(updated)
            if (claim != null) temporarySelections[key] = claim.copy(pendingRecord = record, pendingSessionId = sessionId)
            storageWrite(record)
            if (claim != null) temporarySelections[key] = claim.copy(record = record, sessionId = sessionId)
            RewardSessionResult.STARTED
        } }
    }

    /** Cancel only after the SDK definitively reports no reward and guarantees that no earned
     * callback can still arrive. Otherwise retain the reservation for reconciliation. */
    suspend fun cancelRewardSession(target: PassTarget, sessionId: String): RewardSessionResult =
        withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock RewardSessionResult.IN_FLIGHT
            val pending = state.pendingLesson
            val flight = state.lessonInFlight
            if (sessionId.isBlank() || pending != target.id || flight != sessionId) return@withLock RewardSessionResult.STALE_SESSION
            val key = storage.coordinationKey
            val claim = resolveTemporarySelection(key)?.takeIf { it.sessionId == sessionId && it.pendingRecord == null && storageRead() == it.record }
            val updated = state.copy(lessonInFlight = null, authorizedPresentationId = null, authorizedEventId = null)
            val record = json.encodeToString(updated)
            if (claim != null) temporarySelections[key] = claim.copy(pendingRecord = record, pendingSessionId = null)
            storageWrite(record)
            if (claim != null) temporarySelections[key] = claim.copy(record = record, sessionId = null)
            RewardSessionResult.CANCELLED
        } }

    /** A consumed selection is no longer pending unless earned progress or unapplied
     * evidence still needs that lesson. Closed authorizations themselves remain intact. */
    private fun pendingAfterActivation(state: StoredState, lessonId: String,
        progress: Map<String, Int>, applyingEvent: String? = null): String? {
        // Legacy multi-target conflicts retain their explicit resolution context.
        if (progress.isNotEmpty()) return lessonId
        val remainingEvidence = state.closedRewards.values.any {
            it.lessonId == lessonId && it.eventId != applyingEvent && it.evidence != null && it.eventId !in state.rewardEvents
        }
        return if (remainingEvidence) lessonId else null
    }

    /** Activates previously earned rewards without requesting another ad. */
    suspend fun activateEarned(target: PassTarget): RewardResult {
        if (target.id.isBlank() || !validTarget(target)) return RewardResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock RewardResult.DEFERRED
            val progress = state.lessonProgress
            val passes = state.lessonPasses
            val pending = state.pendingLesson
            val flight = state.lessonInFlight
            val time = now()
            val remaining = 2 - state.lessonActivations
            if (premium.hasVerifiedLifetimePremium() || isFree) return@withLock RewardResult.UNNECESSARY
            if (pending != target.id || flight != null) return@withLock RewardResult.DEFERRED
            if ((progress[target.id] ?: 0) < target.kind.rewardsRequired || remaining == 0 ||
                (passes[target.id] ?: 0) > time || state.lessonPasses.values.any { it > time })
                return@withLock RewardResult.DEFERRED
            require(time <= Long.MAX_VALUE - target.kind.durationMillis) { "Expiration overflow" }
            val nextPasses = passes + (target.id to time + target.kind.durationMillis)
            val left = progress.getValue(target.id) - target.kind.rewardsRequired
            val nextProgress = if (left == 0) progress - target.id else progress + (target.id to left)
            val updated = state.copy(lessonPasses = nextPasses, lessonProgress = nextProgress,
                pendingLesson = pendingAfterActivation(state, target.id, nextProgress),
                lessonActivations = state.lessonActivations + 1)
            storageWrite(json.encodeToString(updated))
            RewardResult.ACTIVATED
        } }
    }

    /**
     * Batch 4.3 must authorize each ad session using status before showing it, bind the
     * authorization to its target, and invoke this only for a verified earned callback with
     * a globally stable event ID. Eligibility is deliberately not rechecked here: an ad may
     * finish after entitlement state changes. A callback cannot itself prove authorization.
     */
    suspend fun recordEarnedReward(target: PassTarget, eventId: String, sessionId: String): RewardResult {
        if (target.id.isBlank() || eventId.isBlank()) return RewardResult.INVALID_TARGET
        val valid = validTarget(target)
        if (!valid) return RewardResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.authorizedPresentationId != null || state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock RewardResult.DEFERRED
            if (eventId in state.rewardEvents) return@withLock RewardResult.DUPLICATE
            if (eventId in state.closedRewards) return@withLock RewardResult.DEFERRED
            val pending = state.pendingLesson
            val flight = state.lessonInFlight
            if (pending != null && (pending != target.id || sessionId.isBlank() || flight != sessionId))
                return@withLock RewardResult.STALE_TARGET
            if (pending == null) return@withLock RewardResult.STALE_TARGET
            val time = now()
            val passes = state.lessonPasses
            val progress = state.lessonProgress
            val previous = progress[target.id] ?: 0
            require(previous < Int.MAX_VALUE) { "Reward progress overflow" }
            val count = previous + 1
            val remaining = 2 - state.lessonActivations
            val anotherActive = state.lessonPasses.values.any { it > time }
            val active = (passes[target.id] ?: 0) > time
            // Earned events remain recorded even if another activation or premium intervenes.
            val unnecessary = premium.hasVerifiedLifetimePremium() || isFree
            val activated = count >= target.kind.rewardsRequired && remaining > 0 && !anotherActive && !active && !unnecessary
            val left = if (activated) count - target.kind.rewardsRequired else count
            val updatedProgress = if (left == 0) progress - target.id else progress + (target.id to left)
            val updatedPasses = if (activated) {
                require(time <= Long.MAX_VALUE - target.kind.durationMillis) { "Expiration overflow" }
                passes + (target.id to time + target.kind.durationMillis)
            } else passes
            val updated = state.copy(lessonPasses = updatedPasses, lessonProgress = updatedProgress, rewardEvents = state.rewardEvents + eventId,
                pendingLesson = if (activated) pendingAfterActivation(state, target.id, updatedProgress, eventId) else state.pendingLesson,
                lessonActivations = state.lessonActivations + if (activated) 1 else 0, lessonInFlight = null,
                authorizedPresentationId = null, authorizedEventId = null)
            storageWrite(json.encodeToString(updated))
            if (activated) RewardResult.ACTIVATED else if (count >= target.kind.rewardsRequired) RewardResult.DEFERRED else RewardResult.PROGRESS
        } }
    }

    /** Bind unique identities after session authorization and before invoking the SDK. */
    suspend fun bindRewardPresentation(target: PassTarget, sessionId: String, presentationId: String, eventId: String): RewardBindingResult {
        if (target.id.isBlank() || sessionId.isBlank() || presentationId.isBlank() || eventId.isBlank() ||
            content.getLessonById(target.id)?.id != target.id) return RewardBindingResult.INVALID
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey) ||
                state.pendingLesson != target.id || state.lessonInFlight != sessionId || eventId in state.rewardEvents ||
                state.appliedEvidence.values.any { it.presentationId == presentationId || it.sessionId == sessionId } ||
                state.closedRewards.values.any { it.presentationId == presentationId || it.sessionId == sessionId || it.eventId == eventId })
                return@withLock RewardBindingResult.INCONSISTENT
            if (state.authorizedPresentationId != null || state.authorizedEventId != null) {
                return@withLock if (state.authorizedPresentationId == presentationId && state.authorizedEventId == eventId)
                    RewardBindingResult.ALREADY_BOUND else RewardBindingResult.INCONSISTENT
            }
            val key = storage.coordinationKey
            val claim = resolveTemporarySelection(key)?.takeIf { it.sessionId == sessionId && it.pendingRecord == null && storageRead() == it.record }
            val record = json.encodeToString(state.copy(authorizedPresentationId = presentationId, authorizedEventId = eventId))
            if (claim != null) temporarySelections[key] = claim.copy(pendingRecord = record, pendingSessionId = sessionId)
            storageWrite(record)
            if (claim != null) temporarySelections[key] = claim.copy(record = record)
            RewardBindingResult.BOUND
        } }
    }

    /** Atomically archive the exact authorization before releasing its active reservation.
     * Dismissal is not evidence that an earned callback cannot arrive later. */
    internal suspend fun closeRewardPresentation(target: PassTarget, ids: RewardedIds): Boolean =
        withContext(Dispatchers.Default + NonCancellable) { lock.withLock {
            val state = load()
            val existing = state.closedRewards[ids.eventId]
            if (existing != null) return@withLock existing.lessonId == target.id &&
                existing.sessionId == ids.sessionId && existing.presentationId == ids.presentationId
            if (state.pendingLesson != target.id || state.lessonInFlight != ids.sessionId ||
                state.authorizedPresentationId != ids.presentationId || state.authorizedEventId != ids.eventId ||
                state.pendingEvidence != null || unconfirmedEvidence.containsKey(storage.coordinationKey)) return@withLock false
            val closed = ClosedRewardAuthorization(target.id, ids.sessionId, ids.presentationId, ids.eventId)
            storageWrite(json.encodeToString(state.copy(lessonInFlight = null, authorizedPresentationId = null,
                authorizedEventId = null, closedRewards = state.closedRewards + (ids.eventId to closed))))
            true
        } }

    internal suspend fun rewardLessonFor(ids: RewardedIds): String? = lock.withLock {
        val state = load()
        val closed = state.closedRewards[ids.eventId]
        when {
            closed != null && closed.sessionId == ids.sessionId && closed.presentationId == ids.presentationId -> closed.lessonId
            state.lessonInFlight == ids.sessionId && state.authorizedPresentationId == ids.presentationId &&
                state.authorizedEventId == ids.eventId -> state.pendingLesson
            else -> null
        }
    }

    internal suspend fun hasExactAppliedReward(ids: RewardedIds, earnedAt: Long,
        provenance: RewardProvenance): Boolean = lock.withLock {
        val applied = load().appliedEvidence[ids.eventId] ?: return@withLock false
        applied.sessionId == ids.sessionId && applied.presentationId == ids.presentationId &&
            applied.earnedAtMillis == earnedAt && applied.provenance == provenance
    }

    /** Compact only after the exact applied evidence is durably present in the same record. */
    internal suspend fun compactSettledAuthorization(ids: RewardedIds, earnedAt: Long,
        provenance: RewardProvenance): Boolean = lock.withLock {
        val state = load()
        val applied = state.appliedEvidence[ids.eventId] ?: return@withLock false
        if (applied.sessionId != ids.sessionId || applied.presentationId != ids.presentationId ||
            applied.earnedAtMillis != earnedAt || applied.provenance != provenance || ids.eventId !in state.rewardEvents)
            return@withLock false
        val closed = state.closedRewards[ids.eventId]
        if (closed != null) {
            if (closed.evidence != applied) return@withLock false
            storageWrite(json.encodeToString(state.copy(closedRewards = state.closedRewards - ids.eventId)))
        }
        true
    }

    /** Caller must have authorized this exact session before showing a commercial ad. Test ads
     * are rejected. Evidence remains in memory across read/write failures in this process. */
    private fun matchesBinding(state: StoredState, evidence: RewardEvidence): Boolean =
        state.pendingLesson == evidence.lessonId && state.lessonInFlight == evidence.sessionId &&
            state.authorizedPresentationId == evidence.presentationId && state.authorizedEventId == evidence.eventId &&
            evidence.eventId !in state.rewardEvents && state.appliedEvidence.values.none {
                it.sessionId == evidence.sessionId || it.presentationId == evidence.presentationId
            }

    private fun matchesClosedBinding(state: StoredState, evidence: RewardEvidence): Boolean =
        state.closedRewards[evidence.eventId]?.let {
            it.sessionId == evidence.sessionId && it.presentationId == evidence.presentationId &&
                it.lessonId == evidence.lessonId && (it.evidence == null || it.evidence == evidence)
        } == true

    suspend fun persistEarnedEvidence(evidence: RewardEvidence): EvidenceResult {
        if (!validEvidenceShape(evidence)) return EvidenceResult.INVALID
        return withContext(Dispatchers.Default + NonCancellable) { lock.withLock {
            val key = storage.coordinationKey
            val state = try { load() } catch (e: Exception) {
                // An unreadable record cannot establish association. Never replace an existing slot.
                if (unconfirmedEvidence[key] == null) unconfirmedEvidence[key] = RetainedEvidence(evidence, false)
                throw e
            }
            val prior = state.appliedEvidence[evidence.eventId]
            if (prior != null) {
                if (prior != evidence) {
                    val retained = unconfirmedEvidence[key]
                    if (retained?.evidence == evidence && !retained.associated && state.pendingEvidence != evidence)
                        unconfirmedEvidence.remove(key)
                    return@withLock EvidenceResult.INCONSISTENT
                }
                if (unconfirmedEvidence[key]?.evidence == evidence) unconfirmedEvidence.remove(key)
                return@withLock EvidenceResult.ALREADY_APPLIED
            }
            val closed = state.closedRewards[evidence.eventId]
            if (closed != null) {
                if (closed.sessionId != evidence.sessionId || closed.presentationId != evidence.presentationId ||
                    closed.lessonId != evidence.lessonId || (closed.evidence != null && closed.evidence != evidence))
                    return@withLock EvidenceResult.INCONSISTENT
                if (closed.evidence == null) {
                    if (unconfirmedEvidence[key] == null || unconfirmedEvidence[key]?.evidence == evidence)
                        unconfirmedEvidence[key] = RetainedEvidence(evidence, true)
                    storageWrite(json.encodeToString(state.copy(
                        closedRewards = state.closedRewards + (closed.eventId to closed.copy(evidence = evidence)))))
                }
                if (unconfirmedEvidence[key]?.evidence == evidence) unconfirmedEvidence.remove(key)
                return@withLock EvidenceResult.PERSISTED_AWAITING_RECONCILIATION
            }
            val retained = unconfirmedEvidence[key]
            if (retained != null && retained.evidence != evidence) {
                // A slot populated only during a failed read can be rejected after a reliable read.
                if (!retained.associated && !matchesBinding(state, retained.evidence) &&
                    state.pendingEvidence != retained.evidence && state.appliedEvidence[retained.evidence.eventId] != retained.evidence &&
                    !matchesClosedBinding(state, retained.evidence))
                    unconfirmedEvidence.remove(key)
                else return@withLock EvidenceResult.INCONSISTENT
            }
            if (!matchesBinding(state, evidence) || (state.pendingEvidence != null && state.pendingEvidence != evidence)) {
                val current = unconfirmedEvidence[key]
                if (current?.evidence == evidence && !current.associated && !matchesBinding(state, evidence) &&
                    state.pendingEvidence != evidence) unconfirmedEvidence.remove(key)
                return@withLock EvidenceResult.INCONSISTENT
            }
            // Mark association before a potentially ambiguous write; do not depend on the catalog here.
            unconfirmedEvidence[key] = RetainedEvidence(evidence, true)
            if (state.pendingEvidence == null) storageWrite(json.encodeToString(state.copy(pendingEvidence = evidence)))
            unconfirmedEvidence.remove(key)
            EvidenceResult.PERSISTED_AWAITING_RECONCILIATION
        } }
    }

    /** Drain all currently compatible evidence. Conflicting closed rewards stay durable. */
    internal suspend fun reconcileAvailableEvidence(): EvidenceResult {
        var applied = false
        while (true) {
            when (val result = reconcileEarnedEvidence()) {
                EvidenceResult.APPLIED -> applied = true
                // Exact evidence was already committed; the retained memory slot was cleared.
                EvidenceResult.ALREADY_APPLIED -> continue
                EvidenceResult.NOTHING_TO_RECONCILE -> return if (applied) EvidenceResult.APPLIED else result
                else -> return result
            }
        }
    }

    /** Build a single-record settlement from the exact archived authorization. */
    private fun applyClosedEvidence(state: StoredState, closed: ClosedRewardAuthorization,
        time: Long, unnecessary: Boolean): StoredState {
        val evidence = checkNotNull(closed.evidence)
        check(matchesClosedBinding(state, evidence) && (state.pendingLesson == null || closed.lessonId == state.pendingLesson) &&
            evidence.eventId !in state.rewardEvents && evidence.eventId !in state.appliedEvidence &&
            state.appliedEvidence.values.none { it.sessionId == evidence.sessionId || it.presentationId == evidence.presentationId })
        val previous = state.lessonProgress[closed.lessonId] ?: 0
        require(previous < Int.MAX_VALUE) { "Reward progress overflow" }
        val count = previous + 1
        val activated = count >= PassKind.LESSON.rewardsRequired && state.lessonActivations < 2 &&
            state.lessonPasses.values.none { it > time } && !unnecessary
        val left = if (activated) count - PassKind.LESSON.rewardsRequired else count
        val progress = if (left == 0) state.lessonProgress - closed.lessonId else state.lessonProgress + (closed.lessonId to left)
        val passes = if (activated) {
            require(time <= Long.MAX_VALUE - PassKind.LESSON.durationMillis) { "Expiration overflow" }
            state.lessonPasses + (closed.lessonId to time + PassKind.LESSON.durationMillis)
        } else state.lessonPasses
        return state.copy(pendingLesson = if (activated) pendingAfterActivation(state, closed.lessonId, progress, evidence.eventId) else closed.lessonId,
            lessonProgress = progress, lessonPasses = passes,
            lessonActivations = state.lessonActivations + if (activated) 1 else 0,
            rewardEvents = state.rewardEvents + evidence.eventId,
            appliedEvidence = state.appliedEvidence + (evidence.eventId to evidence),
            closedRewards = state.closedRewards - evidence.eventId)
    }

    /** No SDK operations are started. A pending entry is applied and removed in one record write. */
    suspend fun reconcileEarnedEvidence(): EvidenceResult = withContext(Dispatchers.Default) { lock.withLock {
        val key = storage.coordinationKey
        var state = load()
        val retained = unconfirmedEvidence[key]
        if (retained != null) {
            val memory = retained.evidence
            val prior = state.appliedEvidence[memory.eventId]
            if (prior != null) {
                if (prior != memory) {
                    if (!retained.associated && state.pendingEvidence != memory) unconfirmedEvidence.remove(key)
                    return@withLock EvidenceResult.INCONSISTENT
                }
                unconfirmedEvidence.remove(key)
                return@withLock EvidenceResult.ALREADY_APPLIED
            }
            if (matchesClosedBinding(state, memory)) {
                val closed = state.closedRewards.getValue(memory.eventId)
                if (closed.evidence == null) {
                    state = state.copy(closedRewards = state.closedRewards + (closed.eventId to closed.copy(evidence = memory)))
                    storageWrite(json.encodeToString(state))
                }
                unconfirmedEvidence.remove(key)
            } else {
            if (!matchesBinding(state, memory) || (state.pendingEvidence != null && state.pendingEvidence != memory)) {
                if (!retained.associated && !matchesBinding(state, memory) && state.pendingEvidence != memory)
                    unconfirmedEvidence.remove(key)
                return@withLock EvidenceResult.INCONSISTENT
            }
            unconfirmedEvidence[key] = RetainedEvidence(memory, true)
            if (state.pendingEvidence == null) {
                state = state.copy(pendingEvidence = memory)
                storageWrite(json.encodeToString(state))
            }
            unconfirmedEvidence.remove(key)
            }
        }
        if (state.pendingEvidence == null && state.lessonInFlight == null) {
            val closed = state.closedRewards.values.firstOrNull {
                it.evidence != null && it.eventId !in state.rewardEvents &&
                    (state.pendingLesson == null || state.pendingLesson == it.lessonId) &&
                    state.lessonProgress.keys.all { lesson -> lesson == it.lessonId }
            }
            if (closed != null) {
                val lesson = content.getLessonById(closed.lessonId)
                if (lesson?.id != closed.lessonId) return@withLock EvidenceResult.INCONSISTENT
                val time = now()
                val unnecessary = premium.hasVerifiedLifetimePremium() || isPermanentlyFree(PassTarget(PassKind.LESSON, closed.lessonId))
                storageWrite(json.encodeToString(applyClosedEvidence(state, closed, time, unnecessary)))
                return@withLock EvidenceResult.APPLIED
            }
        }
        val evidence = state.pendingEvidence ?: return@withLock EvidenceResult.NOTHING_TO_RECONCILE
        val lesson = content.getLessonById(evidence.lessonId!!)
        if (lesson == null || lesson.id != evidence.lessonId || state.pendingLesson != evidence.lessonId ||
            state.lessonInFlight != evidence.sessionId || state.authorizedPresentationId != evidence.presentationId ||
            state.authorizedEventId != evidence.eventId || evidence.eventId in state.rewardEvents ||
            evidence.eventId in state.appliedEvidence || state.appliedEvidence.values.any {
                it.sessionId == evidence.sessionId || it.presentationId == evidence.presentationId }) return@withLock EvidenceResult.INCONSISTENT
        val time = now()
        val previous = state.lessonProgress[evidence.lessonId] ?: 0
        require(previous < Int.MAX_VALUE) { "Reward progress overflow" }
        val count = previous + 1
        // Failure leaves the durable evidence in place for a later retry.
        val unnecessary = premium.hasVerifiedLifetimePremium() || isPermanentlyFree(PassTarget(PassKind.LESSON, evidence.lessonId))
        val activated = count >= PassKind.LESSON.rewardsRequired && state.lessonActivations < 2 &&
            state.lessonPasses.values.none { it > time } && !unnecessary
        val left = if (activated) count - PassKind.LESSON.rewardsRequired else count
        val progress = if (left == 0) state.lessonProgress - evidence.lessonId else state.lessonProgress + (evidence.lessonId to left)
        val passes = if (activated) {
            require(time <= Long.MAX_VALUE - PassKind.LESSON.durationMillis) { "Expiration overflow" }
            state.lessonPasses + (evidence.lessonId to time + PassKind.LESSON.durationMillis)
        } else state.lessonPasses
        val updated = state.copy(lessonPasses = passes, lessonProgress = progress,
            pendingLesson = if (activated) pendingAfterActivation(state, evidence.lessonId, progress, evidence.eventId) else state.pendingLesson,
            lessonActivations = state.lessonActivations + if (activated) 1 else 0,
            rewardEvents = state.rewardEvents + evidence.eventId, lessonInFlight = null,
            pendingEvidence = null, authorizedPresentationId = null, authorizedEventId = null,
            appliedEvidence = state.appliedEvidence + (evidence.eventId to evidence))
        storageWrite(json.encodeToString(updated))
        EvidenceResult.APPLIED
    } }
}
