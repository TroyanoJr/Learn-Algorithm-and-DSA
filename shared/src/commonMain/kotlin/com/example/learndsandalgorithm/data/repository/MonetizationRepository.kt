package com.example.learndsandalgorithm.data.repository

import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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

/** One complete record is replaced atomically. A failed write must throw and subsequent reads
 * must not return an uncommitted value. Production adapters use a synchronous platform commit.
 */
class MonetizationStorageException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

interface MonetizationStorage {
    fun read(): String?
    fun write(record: String)
}

@Serializable
private data class StoredState(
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
    companion object { private val lock = Mutex() }
    private val json = Json { encodeDefaults = true }

    private fun storageRead(): String? = try { storage.read() }
    catch (e: CancellationException) { throw e }
    catch (e: Exception) { throw MonetizationStorageException("Monetization storage read failed", e) }

    private fun storageWrite(record: String) {
        try { storage.write(record) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { throw MonetizationStorageException("Monetization storage write failed", e) }
    }

    private fun load(validationTime: Long? = null): StoredState {
        val raw = storageRead() ?: return StoredState(3, emptyMap(), emptyMap(), emptyMap(), emptyMap(), emptySet(), 0, 0)
        val state = try {
            val parsed = json.parseToJsonElement(raw)
            val decoded = json.decodeFromString<StoredState>(raw)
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
                (state.version != 1 || it.value < PassKind.TOPIC.rewardsRequired) } &&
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
        // earlier expirations, so retain all data and conservatively exhaust both pools.
        if (state.version != 1) return state
        val emptyHistory = state.lessonPasses.isEmpty() && state.topicPasses.isEmpty() &&
            state.lessonProgress.isEmpty() && state.topicProgress.isEmpty() && state.rewardEvents.isEmpty() &&
            state.pendingLesson == null && state.pendingTopic == null &&
            state.lessonInFlight == null && state.topicInFlight == null && state.usedSessionIds.isEmpty() &&
            state.lessonActivations == null && state.topicActivations == null
        return state.copy(version = 2, lessonActivations = if (emptyHistory) 0 else 2,
            topicActivations = if (emptyHistory) 0 else 1)
    }

    private fun now(): Long = clock.nowMillis().also { require(it >= 0) { "Invalid wall clock" } }

    fun currentTimeMillis(): Long = now()

    /** Legacy conflicts remain in V2 until the user resolves each kind explicitly. Legacy pass
     * histories that exceed V3 limits stay readable in V2; they are never silently truncated. */
    private fun upgradeIfConsistent(state: StoredState, time: Long): StoredState {
        if (state.version == 3) return state
        val consistent = state.lessonPasses.size <= state.lessonActivations!! &&
            state.topicPasses.size <= state.topicActivations!! &&
            state.lessonProgress.size <= 1 && state.topicProgress.size <= 1 &&
            (state.lessonProgress.isEmpty() || (state.pendingLesson != null && state.lessonProgress.keys.all { it == state.pendingLesson })) &&
            (state.topicProgress.isEmpty() || (state.pendingTopic != null && state.topicProgress.keys.all { it == state.pendingTopic })) &&
            state.lessonPasses.values.count { it > time } <= 1
        return if (consistent) state.copy(version = 3) else state
    }

    private fun lessonAccess(lesson: Lesson, hasPremium: Boolean, topicPass: Boolean, lessonPass: Boolean): LessonAccess = when {
        lesson.id in FreeLessonCatalog.lessonIds -> LessonAccess.FREE
        hasPremium -> LessonAccess.PREMIUM
        topicPass -> LessonAccess.TOPIC_PASS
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
        val activeTopicPasses: Map<String, Long>,
        val pendingLessonProgress: Map<String, Int>,
        val pendingTopicProgress: Map<String, Int>
    ) {
        fun hasTopicPass(topicId: String): Boolean = topicId in activeTopicPasses
        fun access(lesson: Lesson): LessonAccess = lessonAccess(lesson, premium,
            lesson.topicId in activeTopicPasses, lesson.id in activeLessonPasses)
    }

    /** Read once per eligibility operation; no persisted state is changed. */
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
                    state.topicPasses.filterValues { it > time }.toMap(), state.lessonProgress.toMap(), state.topicProgress.toMap())
            } catch (e: MonetizationStorageException) {
                EntitlementSnapshot(hasPremium, verified != null, false, now(), emptyMap(), emptyMap(), emptyMap(), emptyMap())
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
        val progress = if (target.kind == PassKind.LESSON) state.lessonProgress else state.topicProgress
        val passes = if (target.kind == PassKind.LESSON) state.lessonPasses else state.topicPasses
        RewardProgress(progress[target.id] ?: 0, target.kind.rewardsRequired, passes[target.id])
    } }

    /**
     * Lists all stored progress in stable ID order. Legacy records can contain more than one
     * target per kind; callers must resolve that conflict explicitly rather than discarding it.
     */
    suspend fun pendingProgress(kind: PassKind): Map<String, Int> = withContext(Dispatchers.Default) {
        lock.withLock {
            val state = load()
            val progress = if (kind == PassKind.LESSON) state.lessonProgress else state.topicProgress
            progress.entries.sortedBy { it.key }.associate { it.key to it.value }
        }
    }

    private suspend fun validTarget(target: PassTarget): Boolean = when (target.kind) {
        PassKind.LESSON -> content.getLessonById(target.id) != null
        PassKind.TOPIC -> content.getTopics().any { it.id == target.id }
    }

    private suspend fun isPermanentlyFree(target: PassTarget): Boolean = when (target.kind) {
        PassKind.LESSON -> target.id in FreeLessonCatalog.lessonIds
        PassKind.TOPIC -> content.getLessonsByTopic(target.id).all { it.id in FreeLessonCatalog.lessonIds }
    }

    private fun statusFromState(target: PassTarget, state: StoredState, time: Long,
        hasPremium: Boolean, isFree: Boolean): PassStatus {
        val lessons = target.kind == PassKind.LESSON
        val passes = if (lessons) state.lessonPasses else state.topicPasses
        val progress = if (lessons) state.lessonProgress else state.topicProgress
        val earned = progress[target.id] ?: 0
        val expires = passes[target.id]
        val remaining = if (lessons) 2 - state.lessonActivations!! else 1 - state.topicActivations!!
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
            lessons && state.lessonPasses.values.any { it > time } -> AcquisitionEligibility.ANOTHER_LESSON_ACTIVE
            earned >= target.kind.rewardsRequired -> AcquisitionEligibility.READY_TO_ACTIVATE
            else -> AcquisitionEligibility.ELIGIBLE
        }
        return PassStatus(lifecycle, eligibility, earned, remaining, expires)
    }

    private fun previewFromState(target: PassTarget, state: StoredState, time: Long,
        hasPremium: Boolean, isFree: Boolean): PendingTargetPreview {
        val lesson = target.kind == PassKind.LESSON
        val progress = if (lesson) state.lessonProgress else state.topicProgress
        val selected = if (lesson) state.pendingLesson else state.pendingTopic
        val conflicts = (progress.keys + listOfNotNull(selected)).filter { it != target.id }
            .sorted().associateWith { progress[it] ?: 0 }
        return PendingTargetPreview(statusFromState(target, state, time, hasPremium, isFree), conflicts,
            conflicts.filterValues { it >= target.kind.rewardsRequired }.keys, state.rewardEvents.size,
            selected == target.id)
    }

    /** Retained records and counters from one storage read; null storage means unavailable. */
    internal data class MyPassesStored(
        val lessonPasses: Map<String, Long>, val topicPasses: Map<String, Long>,
        val lessonPending: Map<String, PendingTargetPreview>, val topicPending: Map<String, PendingTargetPreview>,
        val lessonRemaining: Int, val topicRemaining: Int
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
                MyPassesStored(record.lessonPasses.toMap(), record.topicPasses.toMap(),
                    pending(PassKind.LESSON, record.lessonProgress, record.pendingLesson),
                    pending(PassKind.TOPIC, record.topicProgress, record.pendingTopic),
                    2 - record.lessonActivations!!, 1 - record.topicActivations!!)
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
                state.lessonPasses.filterValues { it > time }.toMap(),
                state.topicPasses.filterValues { it > time }.toMap(),
                state.lessonProgress.toMap(), state.topicProgress.toMap())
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
    suspend fun selectPendingTarget(target: PassTarget, confirmedDiscard: Map<String, Int>? = null, confirmedEventCount: Int? = null): PendingSelectionResult {
        if (target.id.isBlank() || !validTarget(target)) return PendingSelectionResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            val unnecessary = isFree || premium.hasVerifiedLifetimePremium()
            val lesson = target.kind == PassKind.LESSON
            val current = if (lesson) state.pendingLesson else state.pendingTopic
            val flight = if (lesson) state.lessonInFlight else state.topicInFlight
            val progress = if (lesson) state.lessonProgress else state.topicProgress
            val time = now()
            val passes = if (lesson) state.lessonPasses else state.topicPasses
            val remaining = if (lesson) 2 - state.lessonActivations!! else 1 - state.topicActivations!!
            if (unnecessary || remaining == 0 || (passes[target.id] ?: 0L) > time ||
                (lesson && state.lessonPasses.values.any { it > time })) return@withLock PendingSelectionResult.INELIGIBLE
            val conflicts = (progress.keys + listOfNotNull(current)).filter { it != target.id }.toSet()
            if (flight != null && (current != target.id || conflicts.isNotEmpty()))
                return@withLock PendingSelectionResult.IN_FLIGHT
            if (conflicts.any { (progress[it] ?: 0) >= target.kind.rewardsRequired }) return@withLock PendingSelectionResult.PROTECTED
            if (conflicts.isNotEmpty() && (confirmedDiscard != conflicts.associateWith { progress[it] ?: 0 } ||
                confirmedEventCount != state.rewardEvents.size)) return@withLock PendingSelectionResult.CONFLICT
            val retained = progress.filterKeys { it !in conflicts }
            val selected = if (lesson) state.copy(pendingLesson = target.id, lessonProgress = retained)
                else state.copy(pendingTopic = target.id, topicProgress = retained)
            val updated = upgradeIfConsistent(selected, time)
            if (updated != state) storageWrite(json.encodeToString(updated))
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
            if (isFree || state.version == 3) return@withLock PendingSelectionResult.INELIGIBLE
            val lesson = target.kind == PassKind.LESSON
            val progress = if (lesson) state.lessonProgress else state.topicProgress
            val flight = if (lesson) state.lessonInFlight else state.topicInFlight
            if (flight != null) return@withLock PendingSelectionResult.IN_FLIGHT
            if (target.id !in progress) return@withLock PendingSelectionResult.INELIGIBLE
            val current = if (lesson) state.pendingLesson else state.pendingTopic
            val conflicts = (progress.keys + listOfNotNull(current)).filter { it != target.id }.toSet()
            if (conflicts.associateWith { progress[it] ?: 0 } != confirmedDiscard || confirmedEventCount != state.rewardEvents.size) return@withLock PendingSelectionResult.CONFLICT
            if (conflicts.any { (progress[it] ?: 0) >= target.kind.rewardsRequired }) return@withLock PendingSelectionResult.PROTECTED
            val time = now()
            val passes = if (lesson) state.lessonPasses else state.topicPasses
            val remaining = if (lesson) 2 - state.lessonActivations!! else 1 - state.topicActivations!!
            if (conflicts.isNotEmpty() && (premium.hasVerifiedLifetimePremium() || remaining == 0 ||
                (passes[target.id] ?: 0L) > time || (lesson && state.lessonPasses.values.any { it > time })))
                return@withLock PendingSelectionResult.INELIGIBLE
            val kept = progress.filterKeys { it == target.id }
            val selected = if (lesson) state.copy(pendingLesson = target.id, lessonProgress = kept)
                else state.copy(pendingTopic = target.id, topicProgress = kept)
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
            if (isFree || state.version == 3) return@withLock PendingSelectionResult.INELIGIBLE
            val lesson = target.kind == PassKind.LESSON
            val progress = if (lesson) state.lessonProgress else state.topicProgress
            val flight = if (lesson) state.lessonInFlight else state.topicInFlight
            val current = if (lesson) state.pendingLesson else state.pendingTopic
            if (flight != null) return@withLock PendingSelectionResult.IN_FLIGHT
            if ((progress[target.id] ?: 0) <= 0) return@withLock PendingSelectionResult.INELIGIBLE
            if (current != null && current != target.id &&
                (confirmedCurrent != current || confirmedEventCount != state.rewardEvents.size)) return@withLock PendingSelectionResult.CONFLICT
            val updated = if (lesson) state.copy(pendingLesson = target.id) else state.copy(pendingTopic = target.id)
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
    suspend fun beginRewardSession(target: PassTarget, sessionId: String): RewardSessionResult {
        if (target.id.isBlank() || sessionId.isBlank() || !validTarget(target)) return RewardSessionResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            val unnecessary = isFree || premium.hasVerifiedLifetimePremium()
            val lesson = target.kind == PassKind.LESSON
            val pending = if (lesson) state.pendingLesson else state.pendingTopic
            val flight = if (lesson) state.lessonInFlight else state.topicInFlight
            val progress = if (lesson) state.lessonProgress else state.topicProgress
            val passes = if (lesson) state.lessonPasses else state.topicPasses
            val remaining = if (lesson) 2 - state.lessonActivations!! else 1 - state.topicActivations!!
            val time = now()
            if (sessionId in state.usedSessionIds) return@withLock RewardSessionResult.REUSED_ID
            if (flight != null) return@withLock RewardSessionResult.IN_FLIGHT
            if (pending != target.id || unnecessary || remaining == 0 ||
                progress.keys.any { it != target.id } ||
                (progress[target.id] ?: 0) >= target.kind.rewardsRequired || (passes[target.id] ?: 0) > time ||
                (lesson && state.lessonPasses.values.any { it > time })) return@withLock RewardSessionResult.INELIGIBLE
            val updated = if (lesson) state.copy(lessonInFlight = sessionId, usedSessionIds = state.usedSessionIds + sessionId)
                else state.copy(topicInFlight = sessionId, usedSessionIds = state.usedSessionIds + sessionId)
            storageWrite(json.encodeToString(updated))
            RewardSessionResult.STARTED
        } }
    }

    /** Cancel only after the SDK definitively reports no reward and guarantees that no earned
     * callback can still arrive. Otherwise retain the reservation for reconciliation. */
    suspend fun cancelRewardSession(target: PassTarget, sessionId: String): RewardSessionResult =
        withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            val lesson = target.kind == PassKind.LESSON
            val pending = if (lesson) state.pendingLesson else state.pendingTopic
            val flight = if (lesson) state.lessonInFlight else state.topicInFlight
            if (sessionId.isBlank() || pending != target.id || flight != sessionId) return@withLock RewardSessionResult.STALE_SESSION
            val updated = if (lesson) state.copy(lessonInFlight = null) else state.copy(topicInFlight = null)
            storageWrite(json.encodeToString(updated))
            RewardSessionResult.CANCELLED
        } }

    /** Activates previously earned rewards without requesting another ad. */
    suspend fun activateEarned(target: PassTarget): RewardResult {
        if (target.id.isBlank() || !validTarget(target)) return RewardResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            val lessons = target.kind == PassKind.LESSON
            val progress = if (lessons) state.lessonProgress else state.topicProgress
            val passes = if (lessons) state.lessonPasses else state.topicPasses
            val pending = if (lessons) state.pendingLesson else state.pendingTopic
            val flight = if (lessons) state.lessonInFlight else state.topicInFlight
            val time = now()
            val remaining = if (lessons) 2 - state.lessonActivations!! else 1 - state.topicActivations!!
            if (premium.hasVerifiedLifetimePremium() || isFree) return@withLock RewardResult.UNNECESSARY
            if (pending != target.id || flight != null) return@withLock RewardResult.DEFERRED
            if ((progress[target.id] ?: 0) < target.kind.rewardsRequired || remaining == 0 ||
                (passes[target.id] ?: 0) > time || (lessons && state.lessonPasses.values.any { it > time }))
                return@withLock RewardResult.DEFERRED
            require(time <= Long.MAX_VALUE - target.kind.durationMillis) { "Expiration overflow" }
            val nextPasses = passes + (target.id to time + target.kind.durationMillis)
            val left = progress.getValue(target.id) - target.kind.rewardsRequired
            val nextProgress = if (left == 0) progress - target.id else progress + (target.id to left)
            val updated = if (lessons) state.copy(lessonPasses = nextPasses, lessonProgress = nextProgress,
                lessonActivations = state.lessonActivations!! + 1)
            else state.copy(topicPasses = nextPasses, topicProgress = nextProgress,
                topicActivations = state.topicActivations!! + 1)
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
        val valid = when (target.kind) {
            PassKind.LESSON -> content.getLessonById(target.id) != null
            PassKind.TOPIC -> content.getTopics().any { it.id == target.id }
        }
        if (!valid) return RewardResult.INVALID_TARGET
        val isFree = isPermanentlyFree(target)
        return withContext(Dispatchers.Default) { lock.withLock {
            val state = load()
            if (eventId in state.rewardEvents) return@withLock RewardResult.DUPLICATE
            val pending = if (target.kind == PassKind.LESSON) state.pendingLesson else state.pendingTopic
            val flight = if (target.kind == PassKind.LESSON) state.lessonInFlight else state.topicInFlight
            if (pending != null && (pending != target.id || sessionId.isBlank() || flight != sessionId))
                return@withLock RewardResult.STALE_TARGET
            if (pending == null) return@withLock RewardResult.STALE_TARGET
            val time = now()
            val passes = if (target.kind == PassKind.LESSON) state.lessonPasses else state.topicPasses
            val progress = if (target.kind == PassKind.LESSON) state.lessonProgress else state.topicProgress
            val previous = progress[target.id] ?: 0
            require(previous < Int.MAX_VALUE) { "Reward progress overflow" }
            val count = previous + 1
            val remaining = if (target.kind == PassKind.LESSON) 2 - state.lessonActivations!! else 1 - state.topicActivations!!
            val anotherActive = target.kind == PassKind.LESSON && state.lessonPasses.values.any { it > time }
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
            val updated = if (target.kind == PassKind.LESSON) {
                state.copy(lessonPasses = updatedPasses, lessonProgress = updatedProgress, rewardEvents = state.rewardEvents + eventId,
                    lessonActivations = state.lessonActivations!! + if (activated) 1 else 0, lessonInFlight = null)
            } else {
                state.copy(topicPasses = updatedPasses, topicProgress = updatedProgress, rewardEvents = state.rewardEvents + eventId,
                    topicActivations = state.topicActivations!! + if (activated) 1 else 0, topicInFlight = null)
            }
            storageWrite(json.encodeToString(updated))
            if (activated) RewardResult.ACTIVATED else if (count >= target.kind.rewardsRequired) RewardResult.DEFERRED else RewardResult.PROGRESS
        } }
    }
}
