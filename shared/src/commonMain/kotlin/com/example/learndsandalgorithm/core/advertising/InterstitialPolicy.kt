package com.example.learndsandalgorithm.core.advertising

import com.example.learndsandalgorithm.data.repository.CompletionResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.random.Random

private const val MIN_INTERVAL = 1_200_000L
private const val MAX_INTERVAL = 1_800_000L
private const val SESSION_GAP = 1_800_000L
private const val SET_COOLDOWN = 1_800_000L
private const val REWARD_COOLDOWN = 1_200_000L
private const val DAY = 86_400_000L
private const val MAX_IDS = 4096
internal const val MAX_ID_LENGTH = 128
private const val CLOCK_TOLERANCE = 1_000L

/** One complete, separate policy record. Null means genuinely absent; corruption or unreadability
 * must throw. Failed writes may be ambiguous; adapters must fail-stop subsequent reads and writes
 * in this process if a failed write could change their read cache. */
interface InterstitialPolicyStorage {
    /** All adapters for the same underlying record must share this process-local identity. */
    val coordinationKey: Any get() = this
    fun read(): String?
    fun write(record: String)
}

/** elapsedMillis is monotonic within bootId; bootId must change on reboot and survive process recreation. */
data class PolicyTime(val wallMillis: Long, val elapsedMillis: Long, val bootId: String)
fun interface InterstitialClock { fun sample(): PolicyTime }
fun interface InterstitialIntervalSource { fun nextMillis(): Long }
object RandomInterstitialIntervalSource : InterstitialIntervalSource {
    override fun nextMillis(): Long = Random.nextLong(MIN_INTERVAL, MAX_INTERVAL + 1)
}
fun interface PolicyQuestionValidator { fun isValid(questionId: String): Boolean }
fun interface PolicyLessonValidator { fun isValid(lessonId: String): Boolean }
/** Stable producer allocation; numbers start at one and never wrap or repeat. */
data class PracticeSequence(val number: Long, val attemptId: String)
/** The owner must attest durable allocation, exact logical identity, and legacy separation. */
enum class PracticeSequenceDisposition { COMPLETED, ABANDONED }
fun interface PracticeSequenceAuthority { fun verifies(sequence: PracticeSequence, disposition: PracticeSequenceDisposition): Boolean }
data class RewardedPolicySequence(val number: Long, val presentationId: String)
@Serializable
enum class RewardedSequenceFact { START, DISMISSED, NEVER_INVOKED, TERMINAL_FAILURE, PREVIOUS_PROCESS_ENDED }
/** Attests durable allocation, original identity association, and the exact terminal fact. */
fun interface RewardedSequenceAuthority { fun verifies(sequence: RewardedPolicySequence, fact: RewardedSequenceFact): Boolean }
data class InterstitialPolicySequence(val number: Long, val presentationId: String)
/** Attests durable allocation and a stable, never-reused original presentation association. */
enum class InterstitialSequenceFact { COMMIT, ABANDONED, NEVER_INVOKED }
fun interface InterstitialSequenceAuthority { fun verifies(sequence: InterstitialPolicySequence, fact: InterstitialSequenceFact): Boolean }

enum class PolicyBlock {
    FIRST_SESSION, ACTIVE_TIME, EDUCATIONAL_ACTIVITIES, REWARDED_COOLDOWN, SESSION_LIMIT, DAILY_LIMIT,
    INVALID_TRANSITION, DUPLICATE_TRANSITION, CONFIGURATION_DISABLED, PLATFORM_UNSUPPORTED,
    CONSENT_UNAVAILABLE, ENTITLEMENT_UNVERIFIED, SDK_UNAVAILABLE, HOST_UNAVAILABLE, AD_UNAVAILABLE,
    FULLSCREEN_BUSY, STORAGE_UNAVAILABLE, CLOCK_UNCERTAIN, UNRESOLVED_ACCOUNTING, REWARDED_UNRESOLVED, CAPACITY_EXHAUSTED,
    INVALID_INTERVAL
}
sealed interface PolicyDecision {
    data object Eligible : PolicyDecision
    data class Blocked(val reason: PolicyBlock) : PolicyDecision
}
enum class PolicyRecordResult { COUNTED, DUPLICATE, INVALID, COOLDOWN, UNCONFIRMED, BLOCKED }
enum class TransitionKind { LESSON_CONTINUE, PRACTICE_RESULTS_BACK }
/** Supplied only by an integration that has established the stated fact, never by a timeout. */
enum class AccountingRecoveryProof { DEFINITELY_NEVER_INVOKED, CONFIRMED_TERMINAL, PREVIOUS_PROCESS_ENDED, VERIFIED_REWARDED_FAILURE, REWARDED_TRACKING_RESOLVED, ABANDONED_NEVER_INVOKED }
enum class AccountingRecoverySubject { INTERSTITIAL, REWARDED }
/** Platform-owned verifier; default policy configuration never accepts a claimed proof. */
fun interface AccountingRecoveryAuthority { fun verifies(subject: AccountingRecoverySubject, presentationId: String, proof: AccountingRecoveryProof): Boolean }
/** Attests the sampled wall time and boot identity independently, without trusting policy clock deltas. */
fun interface PolicyClockRecoveryAuthority { fun verifies(previous: PolicyTime, replacement: PolicyTime): Boolean }
data class InterstitialTransition(val id: String, val kind: TransitionKind, val activityId: String,
    val destinationRequiresUnlock: Boolean = false)
data class InterstitialReadiness(val sdkInitialized: Boolean, val foregroundHost: Boolean, val usableAd: Boolean)
fun interface InterstitialReadinessSource { fun current(): InterstitialReadiness }

/** All facts must come from a completed, validated attempt, not a results screen or a claim. */
data class PracticeCompletion(val attemptId: String, val questionIds: List<String>, val answeredIds: List<String>,
    val activeMillis: Long, val completed: Boolean, val confirmed: Boolean)

/** Only a real Rewarded dismissal should be submitted; eventId is stable across duplicate delivery. */
data class RewardedDismissal(val eventId: String)

@Serializable
private data class PendingPresentation(
    val presentationId: String, val transitionId: String,
    val priorActive: Long, val priorActivities: Int, val priorInterval: Long,
    val session: Long, val day: Long, val sequence: Long? = null
)

@Serializable
private data class PendingRewardSequence(val number: Long, val presentationId: String)

@Serializable
private data class ResolvedInterstitialSequence(val number: Long, val presentationId: String, val fact: String)

@Serializable
private data class ResolvedPracticeSequence(val number: Long, val attemptId: String, val disposition: String)

@Serializable
private data class ResolvedRewardSequence(
    val number: Long,
    val presentationId: String,
    val fact: RewardedSequenceFact
)



@Serializable
private data class StoredInterstitialPolicy(
    val version: Int = 1,
    val bootId: String,
    val anchorWall: Long,
    val anchorElapsed: Long,
    val lastElapsed: Long,
    val lastWall: Long,
    val session: Long = 1,
    val sessionCount: Int = 0,
    val day: Long,
    val dayCount: Int = 0,
    val backgroundSince: Long? = null,
    val activeMillis: Long = 0,
    val intervalMillis: Long,
    val activities: Int = 0,
    val lessonIds: Set<String> = emptySet(),
    val attemptIds: Set<String> = emptySet(),
    val qualifiedAttempts: Set<String> = emptySet(),
    val practiceWatermark: Long = 0,
    val lastResolvedPracticeSequence: ResolvedPracticeSequence? = null,
    val sequencedQualifications: Long = 0,
    val questionSets: Map<String, Long> = emptyMap(),
    val rewardedIds: Set<String> = emptySet(),
    val rewardedPending: Set<String> = emptySet(),
    val rewardedUncertain: Boolean = false,
    val rewardSequenceMode: Boolean = false,
    val rewardWatermark: Long = 0,
    val pendingRewardSequence: PendingRewardSequence? = null,
    val lastResolvedRewardSequence: ResolvedRewardSequence? = null,
    val lastRewardedDismissal: Long? = null,
    val recoveryCooldown: Long? = null,
    val recoveryDay: Long? = null,
    val recoveryDayHoldUntil: Long? = null,
    val monotonicFallback: Boolean = false,
    val rollingGuard: Boolean = false,
    val monotonicHoldUntil: Long? = null,
    val rollingCommits: List<Long> = emptyList(),
    val presentations: Set<String> = emptySet(),
    val transitions: Set<String> = emptySet(),
    val presentationSequenceMode: Boolean = false,
    val presentationWatermark: Long = 0,
    val lastResolvedInterstitialSequence: ResolvedInterstitialSequence? = null,
    val pending: PendingPresentation? = null
)

data class InterstitialPolicySnapshot(val session: Long, val sessionCount: Int, val utcDay: Long,
    val dailyCount: Int, val activeMillis: Long, val intervalMillis: Long, val validActivities: Int,
    val firstSession: Boolean, val unresolvedPresentation: String?, val unresolvedRewarded: Int,
    val rewardedTrackingUncertain: Boolean, val rewardedCooldownRemainingMillis: Long = 0)

/** Validated policy state for startup reconciliation; no clock checkpoint or write occurs. */
data class PolicyCutoverSnapshot(
    val practiceWatermark: Long, val rewardWatermark: Long,
    val pendingReward: RewardedPolicySequence?, val interstitialWatermark: Long,
    val pendingPresentationId: String?, val pendingPresentationSequence: Long?,
    val legacyRewardUnresolved: Boolean, val legacyPresentationUnresolved: Boolean
)

sealed interface PolicyCutoverRead {
    data object Missing : PolicyCutoverRead
    data object Invalid : PolicyCutoverRead
    data class Present(val snapshot: PolicyCutoverSnapshot) : PolicyCutoverRead
}

/** A transition is valid only while this process-owned handle remains open. */
class InterstitialTransitionHandle internal constructor(internal val context: InterstitialTransition, internal val owner: Any,
    internal val generation: Long, internal val opportunity: Long, internal val sequencedPractice: Boolean = false) {
    internal val mutex = Mutex()
    internal var open = true
    internal var ended = false
}
class InterstitialPermit internal constructor(internal val presentationId: String, internal val token: FullscreenGate.Token,
    internal val transition: InterstitialTransitionHandle)
sealed interface InterstitialCommitResult {
    data class Committed(val permit: InterstitialPermit) : InterstitialCommitResult
    data class Blocked(val reason: PolicyBlock) : InterstitialCommitResult
    data object AlreadyCommitted : InterstitialCommitResult
}

/** One instance must be owned for the process lifetime. No SDK, UI, or platform lifecycle is started here. */
class InterstitialPolicy(
    private val storage: InterstitialPolicyStorage,
    private val clock: InterstitialClock,
    private val intervals: InterstitialIntervalSource,
    private val advertising: AdvertisingCoordinator,
    private val gate: FullscreenGate,
    private val readiness: InterstitialReadinessSource,
    private val questions: PolicyQuestionValidator,
    private val lessons: PolicyLessonValidator,
    private val recoveryAuthority: AccountingRecoveryAuthority = AccountingRecoveryAuthority { _, _, _ -> false },
    private val clockRecoveryAuthority: PolicyClockRecoveryAuthority = PolicyClockRecoveryAuthority { _, _ -> false },
    private val practiceSequenceAuthority: PracticeSequenceAuthority = PracticeSequenceAuthority { _, _ -> false },
    private val rewardedSequenceAuthority: RewardedSequenceAuthority = RewardedSequenceAuthority { _, _ -> false },
    private val interstitialSequenceAuthority: InterstitialSequenceAuthority = InterstitialSequenceAuthority { _, _ -> false }
) {
    init { require(advertising.sharesFullscreenGate(gate)) }
    /** Read-only process integration check; ownership and release remain with the gate. */
    internal suspend fun fullscreenAvailable(): Boolean = gate.isAvailable()
    internal fun sharesFullscreenGate(candidate: FullscreenGate): Boolean = gate === candidate
    internal suspend fun runIfFullscreenAvailable(action: () -> Unit): Boolean = gate.runIfAvailable(action)
    companion object {
        private val lock = Mutex()
        private val failedStorageKeys = mutableSetOf<Any>()
    }
    private val json = Json { encodeDefaults = true }
    private var foreground = false
    private var accountingSuspended = false
    private val fullscreen = mutableSetOf<String>()
    private var fullscreenUncertain = false
    private var transitionGeneration = 0L
    private var opportunityGeneration = 0L
    private val owner = Any()
    private var lastTick: Long? = null
    private data class BoundaryRevision(val all: Long = 0, val foreground: Long = 0, val overflow: Boolean = false)
    private val boundaryRevision = MutableStateFlow(BoundaryRevision())
    private var settledBoundary = 0L
    private var settledForeground = 0L
    private var poisoned = false
    private var livePermit: InterstitialPermit? = null
    private val invokingPermit = MutableStateFlow<InterstitialPermit?>(null)
    // A restored UI cannot recreate an opportunity from old persisted completion IDs.
    private val freshActivities = mutableSetOf<String>()

    private fun validId(id: String) = id.isNotBlank() && id == id.trim() && id.length <= MAX_ID_LENGTH
    private class PolicyFailure(val reason: PolicyBlock) : Exception()
    private fun fail(reason: PolicyBlock): Nothing = throw PolicyFailure(reason)
    private fun nextInterval(): Long = try { intervals.nextMillis().also { if (it !in MIN_INTERVAL..MAX_INTERVAL) fail(PolicyBlock.INVALID_INTERVAL) } }
        catch (e: CancellationException) { throw e } catch (e: PolicyFailure) { throw e } catch (_: Exception) { fail(PolicyBlock.INVALID_INTERVAL) }
    private fun sample(): PolicyTime = try { clock.sample().also {
        if (it.wallMillis < 0 || it.elapsedMillis < 0 || !validId(it.bootId)) fail(PolicyBlock.CLOCK_UNCERTAIN)
    } } catch (e: CancellationException) { throw e } catch (e: PolicyFailure) { throw e } catch (_: Exception) { fail(PolicyBlock.CLOCK_UNCERTAIN) }
    private fun write(state: StoredInterstitialPolicy) {
        if (poisoned || storage.coordinationKey in failedStorageKeys) fail(PolicyBlock.STORAGE_UNAVAILABLE)
        try { storage.write(json.encodeToString(state.copy(version = 8))) }
        catch (e: CancellationException) { poisoned = true; failedStorageKeys.add(storage.coordinationKey); throw e }
        catch (_: Exception) { poisoned = true; failedStorageKeys.add(storage.coordinationKey); fail(PolicyBlock.STORAGE_UNAVAILABLE) }
    }
    private fun read(now: PolicyTime, requireExisting: Boolean = false): StoredInterstitialPolicy {
        if (poisoned || storage.coordinationKey in failedStorageKeys) fail(PolicyBlock.STORAGE_UNAVAILABLE)
        val raw = try { storage.read() } catch (e: CancellationException) { throw e } catch (_: Exception) { fail(PolicyBlock.STORAGE_UNAVAILABLE) }
        if (raw == null) {
            if (requireExisting) fail(PolicyBlock.STORAGE_UNAVAILABLE)
            val initial = StoredInterstitialPolicy(bootId = now.bootId, anchorWall = now.wallMillis,
                anchorElapsed = now.elapsedMillis, lastElapsed = now.elapsedMillis, lastWall = now.wallMillis, day = now.wallMillis / DAY,
                intervalMillis = nextInterval())
            write(initial)
            return initial
        }
        val state = try {
            val fields = json.parseToJsonElement(raw).jsonObject.keys
            val required = setOf("version", "bootId", "anchorWall", "anchorElapsed", "lastElapsed", "lastWall", "session", "sessionCount",
                "day", "dayCount", "backgroundSince", "activeMillis", "intervalMillis", "activities", "lessonIds",
                "attemptIds", "qualifiedAttempts", "questionSets", "rewardedIds", "rewardedPending", "rewardedUncertain",
                "lastRewardedDismissal", "presentations", "transitions", "pending")
            if (!fields.containsAll(required)) fail(PolicyBlock.STORAGE_UNAVAILABLE)
            json.decodeFromString<StoredInterstitialPolicy>(raw).also {
                if (it.version >= 2 && !fields.containsAll(setOf("recoveryCooldown", "recoveryDay", "recoveryDayHoldUntil")))
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 3 && !fields.containsAll(setOf("practiceWatermark", "sequencedQualifications")))
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 4 && !fields.containsAll(setOf("rewardSequenceMode", "rewardWatermark", "pendingRewardSequence")))
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 5 && !fields.containsAll(setOf("presentationSequenceMode", "presentationWatermark")))
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 6 && "lastResolvedRewardSequence" !in fields)
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version < 6 && it.lastResolvedRewardSequence != null)
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 7 && "lastResolvedInterstitialSequence" !in fields)
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 7 && "lastResolvedPracticeSequence" !in fields)
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version < 7 && it.lastResolvedInterstitialSequence != null)
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version < 7 && it.lastResolvedPracticeSequence != null)
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version >= 8 && !fields.containsAll(setOf("monotonicFallback", "rollingGuard", "monotonicHoldUntil", "rollingCommits")))
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
                if (it.version < 8 && (it.monotonicFallback || it.rollingGuard || it.monotonicHoldUntil != null || it.rollingCommits.isNotEmpty()))
                    fail(PolicyBlock.STORAGE_UNAVAILABLE)
            }
        } catch (e: PolicyFailure) { throw e } catch (_: Exception) { fail(PolicyBlock.STORAGE_UNAVAILABLE) }
        if (state.version !in 1..8 || state.practiceWatermark < 0 || state.sequencedQualifications !in 0..state.practiceWatermark || state.rewardWatermark < 0 || state.presentationWatermark < 0 ||
            (state.monotonicFallback && !state.rollingGuard) ||
            (state.monotonicHoldUntil != null && (!state.rollingGuard || state.monotonicHoldUntil < 0)) ||
            state.rollingCommits.size > 10 || state.rollingCommits.zipWithNext().any { it.first > it.second } ||
            state.rollingCommits.any { it !in 0..state.lastElapsed } ||
            (state.lastResolvedPracticeSequence != null &&
                (state.lastResolvedPracticeSequence.number != state.practiceWatermark ||
                    state.lastResolvedPracticeSequence.number <= 0 || !validId(state.lastResolvedPracticeSequence.attemptId) ||
                    state.lastResolvedPracticeSequence.attemptId in state.attemptIds ||
                    state.lastResolvedPracticeSequence.disposition !in setOf("COMPLETED", "ABANDONED"))) ||
            (state.lastResolvedInterstitialSequence != null &&
                (!state.presentationSequenceMode || state.lastResolvedInterstitialSequence.number <= 0 ||
                    state.lastResolvedInterstitialSequence.number > state.presentationWatermark ||
                    !validId(state.lastResolvedInterstitialSequence.presentationId) ||
                    state.lastResolvedInterstitialSequence.fact !in setOf("ABANDONED", "NEVER_INVOKED", "TERMINAL", "PROCESS_ENDED"))) ||
            (state.lastResolvedRewardSequence != null &&
                (!state.rewardSequenceMode ||
                    state.lastResolvedRewardSequence.number <= 0 ||
                    state.lastResolvedRewardSequence.number != state.rewardWatermark ||
                    !validId(state.lastResolvedRewardSequence.presentationId) ||
                    state.lastResolvedRewardSequence.fact == RewardedSequenceFact.START ||
                    state.lastResolvedRewardSequence.presentationId in state.rewardedIds ||
                    state.lastResolvedRewardSequence.presentationId in state.rewardedPending ||
                    state.lastResolvedRewardSequence.presentationId == state.pendingRewardSequence?.presentationId)) ||
            (!state.presentationSequenceMode && state.presentationWatermark != 0L) ||
            (state.presentationSequenceMode && state.presentationWatermark == 0L) ||
            (!state.rewardSequenceMode && (state.rewardWatermark != 0L || state.pendingRewardSequence != null)) ||
            (state.rewardSequenceMode && (state.rewardedPending.isNotEmpty() || (state.rewardWatermark == 0L && state.pendingRewardSequence == null))) ||
            (state.pendingRewardSequence != null && (state.rewardWatermark == Long.MAX_VALUE || state.pendingRewardSequence.number != state.rewardWatermark + 1 ||
                !validId(state.pendingRewardSequence.presentationId) || state.pendingRewardSequence.presentationId in state.rewardedIds || state.pendingRewardSequence.presentationId in state.rewardedPending)) ||
            !validId(state.bootId) || state.anchorWall < 0 || state.anchorElapsed < 0 || state.lastWall < 0 ||
            state.lastElapsed < state.anchorElapsed || state.session < 1 || state.sessionCount !in 0..3 ||
            state.day < 0 || state.dayCount !in 0..5 || state.activeMillis < 0 || state.activities < 0 ||
            state.intervalMillis !in MIN_INTERVAL..MAX_INTERVAL ||
            listOf(state.lessonIds, state.attemptIds, state.qualifiedAttempts, state.rewardedIds, state.rewardedPending, state.presentations, state.transitions).any { it.size > MAX_IDS || it.any { id -> !validId(id) } } ||
            state.rewardedPending.any { it in state.rewardedIds } ||
            !state.attemptIds.containsAll(state.qualifiedAttempts) || state.activities.toLong() > state.lessonIds.size.toLong() + state.qualifiedAttempts.size + minOf(state.sequencedQualifications, Int.MAX_VALUE.toLong()) ||
            state.questionSets.size > MAX_IDS || state.questionSets.any { it.key.isBlank() || it.key.length > 8 * (MAX_ID_LENGTH + 4) || it.value < state.anchorElapsed || it.value > state.lastElapsed } ||
            (state.backgroundSince != null && state.backgroundSince !in state.anchorElapsed..state.lastElapsed) ||
            (state.lastRewardedDismissal != null && state.lastRewardedDismissal !in state.anchorElapsed..state.lastElapsed) ||
            (state.recoveryCooldown != null && state.recoveryCooldown !in state.anchorElapsed..state.lastElapsed) ||
            ((state.recoveryDay == null) != (state.recoveryDayHoldUntil == null)) ||
            (state.recoveryDay != null && (state.recoveryDay < 0 || state.recoveryDay > state.day || state.recoveryDayHoldUntil!! < state.anchorElapsed)) ||
            (state.pending != null && (!validId(state.pending.presentationId) || !validId(state.pending.transitionId) ||
                (if (state.pending.sequence == null) state.pending.presentationId !in state.presentations || state.pending.transitionId !in state.transitions
                 else !state.presentationSequenceMode || state.pending.sequence != state.presentationWatermark || state.pending.sequence <= 0) ||
                state.pending.priorActive < 0 || state.pending.priorActivities < 0 ||
                state.pending.priorActivities.toLong() > state.lessonIds.size.toLong() + state.qualifiedAttempts.size + minOf(state.sequencedQualifications, Int.MAX_VALUE.toLong()) - state.activities ||
                state.activeMillis != 0L || state.pending.priorInterval !in MIN_INTERVAL..MAX_INTERVAL ||
                state.pending.session > state.session || state.pending.day > state.day ||
                (state.pending.session == state.session && state.sessionCount == 0) ||
                (state.pending.day == state.day && state.dayCount == 0)))) fail(PolicyBlock.STORAGE_UNAVAILABLE)
        val recordedElapsed = state.lastElapsed - state.anchorElapsed
        if (recordedElapsed > Long.MAX_VALUE - state.anchorWall) fail(PolicyBlock.STORAGE_UNAVAILABLE)
        val recordedLogical = state.anchorWall + recordedElapsed
        val recordedDifference = if (state.lastWall >= recordedLogical) state.lastWall - recordedLogical else recordedLogical - state.lastWall
        if (recordedDifference > CLOCK_TOLERANCE || minOf(recordedLogical, state.lastWall) / DAY != state.day)
            fail(PolicyBlock.STORAGE_UNAVAILABLE)
        return state
    }

    suspend fun readCutoverSnapshot(): PolicyCutoverRead = guarded({ PolicyCutoverRead.Invalid }) {
        if (poisoned || storage.coordinationKey in failedStorageKeys) fail(PolicyBlock.STORAGE_UNAVAILABLE)
        if (storage.read() == null) return@guarded PolicyCutoverRead.Missing
        val state = read(sample(), requireExisting = true)
        PolicyCutoverRead.Present(PolicyCutoverSnapshot(
            state.practiceWatermark, state.rewardWatermark,
            state.pendingRewardSequence?.let { RewardedPolicySequence(it.number, it.presentationId) },
            state.presentationWatermark, state.pending?.presentationId, state.pending?.sequence,
            state.rewardedUncertain || state.rewardedPending.isNotEmpty(),
            state.pending != null && state.pending.sequence == null
        ))
    }

    /** Only a startup owner holding fresh-install proof or explicit isolated Debug authorization may call this. */
    suspend fun initializeVerifiedFreshCutover(): Boolean = guarded({ false }) {
        if (storage.read() != null) return@guarded false
        read(sample())
        true
    }
    /** Validates wall time against one fixed boot anchor, so repeated clock adjustments cannot accumulate. */
    private fun advance(state: StoredInterstitialPolicy, now: PolicyTime, gateAvailable: Boolean): StoredInterstitialPolicy {
        if (now.bootId != state.bootId || now.elapsedMillis < state.lastElapsed || now.elapsedMillis < state.anchorElapsed || (!state.monotonicFallback && now.wallMillis < state.lastWall))
            fail(PolicyBlock.CLOCK_UNCERTAIN)
        val elapsed = now.elapsedMillis - state.anchorElapsed
        if (elapsed > Long.MAX_VALUE - state.anchorWall) fail(PolicyBlock.CLOCK_UNCERTAIN)
        val logicalWall = state.anchorWall + elapsed
        val wall = if (state.monotonicFallback) logicalWall else now.wallMillis
        val difference = if (wall >= logicalWall) wall - logicalWall else logicalWall - wall
        if (difference > CLOCK_TOLERANCE) fail(PolicyBlock.CLOCK_UNCERTAIN)
        val newDay = minOf(logicalWall, wall) / DAY
        if (newDay < state.day) fail(PolicyBlock.CLOCK_UNCERTAIN)
        val tick = lastTick
        val delta = if (!accountingSuspended && tick != null && foreground && fullscreen.isEmpty() && !fullscreenUncertain && gateAvailable && state.pending == null) now.elapsedMillis - tick else 0L
        if (delta < 0 || delta > Long.MAX_VALUE - state.activeMillis) fail(PolicyBlock.CLOCK_UNCERTAIN)
        val recoveryFinished = state.recoveryDay != null && newDay > state.recoveryDay && now.elapsedMillis >= state.recoveryDayHoldUntil!!
        val resetDay = if (state.recoveryDay != null) recoveryFinished else newDay != state.day
        return state.copy(lastElapsed = now.elapsedMillis, lastWall = wall, day = newDay,
            dayCount = if (resetDay) 0 else state.dayCount, activeMillis = state.activeMillis + delta,
            rollingCommits = state.rollingCommits.filter { now.elapsedMillis - it < DAY },
            recoveryDay = if (recoveryFinished) null else state.recoveryDay,
            recoveryDayHoldUntil = if (recoveryFinished) null else state.recoveryDayHoldUntil)
    }
    private suspend fun checkpoint(now: PolicyTime, requireExisting: Boolean = false): StoredInterstitialPolicy {
        val revision = boundaryRevision.value
        if (revision.overflow || revision.all != settledBoundary) lastTick = null
        val old = read(now, requireExisting = requireExisting)
        val current = advance(old, now, gate.isAvailable())
        if (current != old) write(current)
        lastTick = if (accountingSuspended) null else now.elapsedMillis
        return current
    }

    /** Called synchronously at a source boundary before any queued lifecycle processing. */
    internal fun noteUnsettledBoundary(foregroundChanged: Boolean = false): Long {
        while (true) {
            val previous = boundaryRevision.value
            if (previous.all == Long.MAX_VALUE) {
                if (boundaryRevision.compareAndSet(previous, previous.copy(overflow = true))) return previous.all
            } else {
                val next = previous.all + 1
                val revision = BoundaryRevision(next, if (foregroundChanged) next else previous.foreground, previous.overflow)
                if (boundaryRevision.compareAndSet(previous, revision)) return next
            }
        }
    }

    /** Establishes a fresh anchor only after the latest observed boundary has been processed. */
    internal suspend fun settleObservedBoundary(generation: Long, suspendAccounting: Boolean? = null): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (suspendAccounting == true) { accountingSuspended = true; lastTick = null }
        val now = sample()
        checkpoint(now)
        val revision = boundaryRevision.value
        if (!revision.overflow && revision.all == generation) {
            settledBoundary = generation
            settledForeground = revision.foreground
            if (suspendAccounting == false) { accountingSuspended = false; lastTick = now.elapsedMillis }
        }
        PolicyDecision.Eligible
    }
    private fun failure(e: Exception): PolicyBlock = if (e is PolicyFailure) e.reason else PolicyBlock.STORAGE_UNAVAILABLE
    private suspend fun <T> guarded(onError: (PolicyBlock) -> T, block: suspend () -> T): T = lock.withLock {
        try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { onError(failure(e)) }
    }

    /** Validate the existing anchor before recovery tries to replay any sequence. */
    internal suspend fun recoverClockIfNeeded(): PolicyDecision {
        val check = guarded({ PolicyDecision.Blocked(it) }) {
            val now = sample()
            advance(read(now, requireExisting = true), now, gate.isAvailable())
            PolicyDecision.Eligible
        }
        if (check == PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN)) return recoverClock()
        if (check == PolicyDecision.Eligible) {
            val fallback = guarded({ false }) { read(sample(), requireExisting = true).monotonicFallback }
            if (fallback) recoverClock() // An unavailable verifier leaves the monotonic mode intact.
        }
        return check
    }

    /** Recovery carries counts forward and conservatively restarts cooldowns; proof is platform-owned. */
    suspend fun recoverClock(): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (foreground || livePermit != null || fullscreen.isNotEmpty() || fullscreenUncertain || !gate.isAvailable())
            return@guarded PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN)
        val now = sample(); val state = read(now)
        if (now.elapsedMillis > Long.MAX_VALUE - DAY)
            return@guarded PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN)
        val verified = try { clockRecoveryAuthority.verifies(PolicyTime(state.lastWall, state.lastElapsed, state.bootId), now) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) {
            // Only a distinct OS boot permits a new local monotonic epoch. Same-boot wall
            // adjustments and unavailable boot identity remain fail-closed.
            if (now.bootId == state.bootId) return@guarded PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN)
            write(state.copy(bootId = now.bootId, anchorWall = state.lastWall, anchorElapsed = now.elapsedMillis,
                lastElapsed = now.elapsedMillis, backgroundSince = null,
                lastRewardedDismissal = state.lastRewardedDismissal?.let { now.elapsedMillis },
                recoveryCooldown = state.recoveryCooldown?.let { now.elapsedMillis },
                questionSets = state.questionSets.mapValues { now.elapsedMillis },
                recoveryDay = state.day, recoveryDayHoldUntil = now.elapsedMillis + DAY,
                monotonicFallback = true, rollingGuard = true, monotonicHoldUntil = now.elapsedMillis + DAY,
                rollingCommits = emptyList()))
            transitionGeneration++; opportunityGeneration++; freshActivities.clear(); lastTick = null
            return@guarded PolicyDecision.Eligible
        }
        if (now.wallMillis < state.lastWall) return@guarded PolicyDecision.Blocked(PolicyBlock.CLOCK_UNCERTAIN)
        val newDay = now.wallMillis / DAY
        val pending = state.pending?.let { it.copy(day = if (it.day == state.day) newDay else minOf(it.day, newDay)) }
        write(state.copy(bootId = now.bootId, anchorWall = now.wallMillis, anchorElapsed = now.elapsedMillis,
            lastWall = now.wallMillis, lastElapsed = now.elapsedMillis, day = newDay, backgroundSince = null,
            lastRewardedDismissal = state.lastRewardedDismissal?.let { now.elapsedMillis },
            recoveryCooldown = state.recoveryCooldown?.let { now.elapsedMillis },
            questionSets = state.questionSets.mapValues { now.elapsedMillis },
            recoveryDay = newDay, recoveryDayHoldUntil = now.elapsedMillis + DAY, pending = pending,
            monotonicFallback = false,
            rollingGuard = state.rollingGuard,
            monotonicHoldUntil = if (state.bootId == now.bootId) state.monotonicHoldUntil else if (state.rollingGuard) now.elapsedMillis + DAY else null,
            rollingCommits = if (state.bootId == now.bootId) state.rollingCommits else emptyList()))
        transitionGeneration++; opportunityGeneration++; freshActivities.clear(); lastTick = null
        PolicyDecision.Eligible
    }

    private fun failClosedBackground() {
        foreground = false
        lastTick = null
        transitionGeneration++
    }

    private fun failClosedFullscreenStart(id: String) {
        lastTick = null
        if (validId(id) && (id in fullscreen || fullscreen.size < MAX_IDS)) fullscreen.add(id)
        else fullscreenUncertain = true
    }

    /** Call only at an actual process foreground/background boundary; duplicates are harmless. */
    suspend fun foregroundChanged(value: Boolean): PolicyDecision = foregroundChangedAt(value, null)

    /** The platform supplies the time captured at the actual boundary, not worker delivery time. */
    internal suspend fun foregroundChangedAt(value: Boolean, observed: PolicyTime?): PolicyDecision = try { guarded({ reason ->
        if (!value) failClosedBackground()
        PolicyDecision.Blocked(reason)
    }) {
        val now = observed ?: sample()
        if (now.wallMillis < 0 || now.elapsedMillis < 0 || !validId(now.bootId)) fail(PolicyBlock.CLOCK_UNCERTAIN)
        var state = checkpoint(now)
        if (value != foreground) {
            if (value) {
                val since = state.backgroundSince
                if (since != null && now.elapsedMillis - since >= SESSION_GAP) {
                    if (state.session == Long.MAX_VALUE) fail(PolicyBlock.CLOCK_UNCERTAIN)
                    state = state.copy(session = state.session + 1, sessionCount = 0)
                }
                state = state.copy(backgroundSince = null)
            } else if (state.backgroundSince == null) state = state.copy(backgroundSince = now.elapsedMillis)
            write(state)
            foreground = value
            lastTick = if (accountingSuspended) null else now.elapsedMillis
            if (!value) {
                transitionGeneration++
            }
        }
        PolicyDecision.Eligible
    } } catch (e: CancellationException) {
        if (!value) withContext(NonCancellable) { lock.withLock { failClosedBackground() } }
        throw e
    }

    /** Notify before fullscreen begins and after it ends, using a stable ID for overlapping owners. */
    suspend fun fullscreenChanged(id: String, showing: Boolean): PolicyDecision = try { guarded({ reason ->
        if (showing) failClosedFullscreenStart(id)
        PolicyDecision.Blocked(reason)
    }) {
        if (!validId(id)) {
            if (showing) failClosedFullscreenStart(id)
            return@guarded PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION)
        }
        val now = sample(); checkpoint(now)
        if (showing && id !in fullscreen && fullscreen.size >= MAX_IDS) {
            failClosedFullscreenStart(id)
            return@guarded PolicyDecision.Blocked(PolicyBlock.CAPACITY_EXHAUSTED)
        }
        if (showing) fullscreen.add(id) else fullscreen.remove(id)
        lastTick = if (accountingSuspended) null else now.elapsedMillis
        PolicyDecision.Eligible
    } } catch (e: CancellationException) {
        if (showing) withContext(NonCancellable) { lock.withLock { failClosedFullscreenStart(id) } }
        throw e
    }

    suspend fun lessonCompleted(result: CompletionResult): PolicyRecordResult = guarded({ PolicyRecordResult.BLOCKED }) {
        if (result !is CompletionResult.Completed) return@guarded PolicyRecordResult.UNCONFIRMED
        if (!validId(result.lessonId) || !lessons.isValid(result.lessonId)) return@guarded PolicyRecordResult.INVALID
        val now = sample(); val state = checkpoint(now)
        if (result.lessonId in state.lessonIds) return@guarded PolicyRecordResult.DUPLICATE
        if (state.lessonIds.size >= MAX_IDS || state.activities == Int.MAX_VALUE) return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(lessonIds = state.lessonIds + result.lessonId, activities = state.activities + 1))
        opportunityGeneration++
        freshActivities.clear()
        if (foreground) freshActivities.add("lesson:${result.lessonId}")
        PolicyRecordResult.COUNTED
    }

    suspend fun practiceCompleted(attempt: PracticeCompletion): PolicyRecordResult = guarded({ PolicyRecordResult.BLOCKED }) {
        if (!attempt.confirmed) return@guarded PolicyRecordResult.UNCONFIRMED
        if (!validId(attempt.attemptId) || !attempt.completed || attempt.activeMillis < 60_000L ||
            attempt.questionIds.size != 8 || attempt.questionIds.toSet().size != 8 ||
            attempt.answeredIds.size != 8 || attempt.answeredIds.toSet() != attempt.questionIds.toSet() ||
            attempt.questionIds.any { !validId(it) || !questions.isValid(it) }) return@guarded PolicyRecordResult.INVALID
        val now = sample(); val state = checkpoint(now)
        if (attempt.attemptId in state.attemptIds) return@guarded PolicyRecordResult.DUPLICATE
        if (state.practiceWatermark != 0L) return@guarded PolicyRecordResult.BLOCKED
        if (state.attemptIds.size >= MAX_IDS || state.activities == Int.MAX_VALUE) return@guarded PolicyRecordResult.BLOCKED
        // Length-prefixing prevents collisions without storing answers or correctness.
        val key = attempt.questionIds.sorted().joinToString("") { "${it.length}:$it" }
        val recent = state.questionSets.filterValues { now.elapsedMillis - it < SET_COOLDOWN }
        val prior = recent[key]
        if (prior != null) {
            write(state.copy(attemptIds = state.attemptIds + attempt.attemptId, questionSets = recent))
            return@guarded PolicyRecordResult.COOLDOWN
        }
        if (recent.size >= MAX_IDS) return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(attemptIds = state.attemptIds + attempt.attemptId,
            qualifiedAttempts = state.qualifiedAttempts + attempt.attemptId,
            questionSets = recent + (key to now.elapsedMillis), activities = state.activities + 1))
        opportunityGeneration++
        freshActivities.clear()
        if (foreground) freshActivities.add("practice:${attempt.attemptId}")
        PolicyRecordResult.COUNTED
    }

    /** Strictly ordered stream: a gap is deferred, never implicitly skipped. */
    suspend fun practiceCompleted(sequence: PracticeSequence, attempt: PracticeCompletion, createOpportunity: Boolean = true): PolicyRecordResult = guarded({ PolicyRecordResult.BLOCKED }) {
        if (!attempt.confirmed) return@guarded PolicyRecordResult.UNCONFIRMED
        if (sequence.number <= 0 || sequence.attemptId != attempt.attemptId || !validId(attempt.attemptId) ||
            !attempt.completed || attempt.activeMillis < 60_000L || attempt.questionIds.size != 8 ||
            attempt.questionIds.toSet().size != 8 || attempt.answeredIds.size != 8 ||
            attempt.answeredIds.toSet() != attempt.questionIds.toSet() ||
            attempt.questionIds.any { !validId(it) || !questions.isValid(it) }) return@guarded PolicyRecordResult.INVALID
        val verified = try { practiceSequenceAuthority.verifies(sequence, PracticeSequenceDisposition.COMPLETED) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyRecordResult.BLOCKED
        val now = sample(); val state = checkpoint(now)
        if (sequence.attemptId in state.attemptIds)
            return@guarded PolicyRecordResult.BLOCKED
        if (sequence.number <= state.practiceWatermark) {
            val resolved = state.lastResolvedPracticeSequence
            return@guarded if (sequence.number == state.practiceWatermark && resolved?.number == sequence.number &&
                resolved.attemptId == sequence.attemptId && resolved.disposition == "COMPLETED")
                PolicyRecordResult.DUPLICATE else PolicyRecordResult.BLOCKED
        }
        if (sequence.attemptId == state.lastResolvedPracticeSequence?.attemptId)
            return@guarded PolicyRecordResult.BLOCKED
        if (state.practiceWatermark == Long.MAX_VALUE || sequence.number != state.practiceWatermark + 1 || state.activities == Int.MAX_VALUE)
            return@guarded PolicyRecordResult.BLOCKED
        val key = attempt.questionIds.sorted().joinToString("") { "${it.length}:$it" }
        val recent = state.questionSets.filterValues { now.elapsedMillis - it < SET_COOLDOWN }
        if (key in recent) {
            write(state.copy(practiceWatermark = sequence.number, questionSets = recent,
                lastResolvedPracticeSequence = ResolvedPracticeSequence(sequence.number, sequence.attemptId, "COMPLETED")))
            return@guarded PolicyRecordResult.COOLDOWN
        }
        if (recent.size >= MAX_IDS || state.sequencedQualifications == Long.MAX_VALUE) return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(practiceWatermark = sequence.number, sequencedQualifications = state.sequencedQualifications + 1,
            lastResolvedPracticeSequence = ResolvedPracticeSequence(sequence.number, sequence.attemptId, "COMPLETED"),
            questionSets = recent + (key to now.elapsedMillis), activities = state.activities + 1))
        opportunityGeneration++
        freshActivities.clear()
        if (foreground && createOpportunity)
            freshActivities.add("practice-seq:${attempt.attemptId}")
        PolicyRecordResult.COUNTED
    }

    /** Only the producer can prove an allocation permanently abandoned. */
    internal suspend fun isPracticeSequenceConsumed(
        sequence: PracticeSequence,
        disposition: PracticeSequenceDisposition
    ): Boolean = guarded({ false }) {
        if (sequence.number <= 0 || !validId(sequence.attemptId))
            return@guarded false

        if (!practiceSequenceAuthority.verifies(sequence, disposition))
            return@guarded false

        val state = read(sample(), requireExisting = true)

        val resolved = state.lastResolvedPracticeSequence
        state.practiceWatermark == sequence.number && resolved?.number == sequence.number &&
            resolved.attemptId == sequence.attemptId && resolved.disposition == disposition.name
    }

    suspend fun abandonPracticeSequence(sequence: PracticeSequence): PolicyRecordResult = guarded({ PolicyRecordResult.BLOCKED }) {
        if (sequence.number <= 0 || !validId(sequence.attemptId)) return@guarded PolicyRecordResult.INVALID
        val verified = try { practiceSequenceAuthority.verifies(sequence, PracticeSequenceDisposition.ABANDONED) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyRecordResult.BLOCKED
        val state = checkpoint(sample())
        if (sequence.attemptId in state.attemptIds) return@guarded PolicyRecordResult.BLOCKED
        if (sequence.number <= state.practiceWatermark) {
            val resolved = state.lastResolvedPracticeSequence
            return@guarded if (sequence.number == state.practiceWatermark && resolved?.number == sequence.number &&
                resolved.attemptId == sequence.attemptId && resolved.disposition == "ABANDONED")
                PolicyRecordResult.DUPLICATE else PolicyRecordResult.BLOCKED
        }
        if (sequence.attemptId == state.lastResolvedPracticeSequence?.attemptId)
            return@guarded PolicyRecordResult.BLOCKED
        if (state.practiceWatermark == Long.MAX_VALUE || sequence.number != state.practiceWatermark + 1) return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(practiceWatermark = sequence.number,
            lastResolvedPracticeSequence = ResolvedPracticeSequence(sequence.number, sequence.attemptId, "ABANDONED")))
        PolicyRecordResult.COUNTED
    }

    private fun failStopRewardedTracking() {
        poisoned = true
        failedStorageKeys.add(storage.coordinationKey)
        lastTick = null
    }

    /** Ordered policy-only identity; the original Rewarded presentation ID is not replaced. */
    suspend fun rewardedPresentationStarted(sequence: RewardedPolicySequence): PolicyRecordResult = try { guarded({
        failStopRewardedTracking(); PolicyRecordResult.BLOCKED
    }) {
        if (sequence.number <= 0 || !validId(sequence.presentationId)) return@guarded PolicyRecordResult.INVALID
        val verified = try { rewardedSequenceAuthority.verifies(sequence, RewardedSequenceFact.START) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyRecordResult.BLOCKED
        val state = checkpoint(sample())
        if (sequence.presentationId in state.rewardedIds || sequence.presentationId in state.rewardedPending)
            return@guarded PolicyRecordResult.BLOCKED
        if (sequence.number <= state.rewardWatermark)
            return@guarded PolicyRecordResult.DUPLICATE
        if (sequence.presentationId == state.lastResolvedRewardSequence?.presentationId)
            return@guarded PolicyRecordResult.BLOCKED
        val pending = state.pendingRewardSequence
        if (pending != null) return@guarded if (pending.number == sequence.number && pending.presentationId == sequence.presentationId)
            PolicyRecordResult.DUPLICATE else PolicyRecordResult.BLOCKED
        if (state.rewardedUncertain || state.rewardedPending.isNotEmpty() || state.rewardWatermark == Long.MAX_VALUE || sequence.number != state.rewardWatermark + 1)
            return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(rewardSequenceMode = true, pendingRewardSequence = PendingRewardSequence(sequence.number, sequence.presentationId)))
        PolicyRecordResult.COUNTED
    } } catch (e: CancellationException) {
        withContext(NonCancellable) { lock.withLock { failStopRewardedTracking() } }
        throw e
    }

    /** The exact terminal fact must be verified; no timeout or assumed dismissal is accepted. */
    suspend fun resolveRewardedSequence(sequence: RewardedPolicySequence, fact: RewardedSequenceFact): PolicyRecordResult = try { guarded({
        failStopRewardedTracking(); PolicyRecordResult.BLOCKED
    }) {
        if (sequence.number <= 0 || !validId(sequence.presentationId) || fact == RewardedSequenceFact.START)
            return@guarded PolicyRecordResult.INVALID
        val verified = try { rewardedSequenceAuthority.verifies(sequence, fact) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyRecordResult.BLOCKED
        if (fact != RewardedSequenceFact.DISMISSED && !gate.isAvailable()) return@guarded PolicyRecordResult.BLOCKED
        val now = sample(); val state = checkpoint(now, requireExisting = true)
        if (sequence.number <= state.rewardWatermark) {
            val resolved = state.lastResolvedRewardSequence
            return@guarded if (
                sequence.number == state.rewardWatermark &&
                resolved?.number == sequence.number &&
                resolved.presentationId == sequence.presentationId &&
                resolved.fact == fact
            ) PolicyRecordResult.DUPLICATE else PolicyRecordResult.BLOCKED
        }
        if (sequence.presentationId in state.rewardedIds ||
            sequence.presentationId in state.rewardedPending ||
            sequence.presentationId == state.lastResolvedRewardSequence?.presentationId)
            return@guarded PolicyRecordResult.BLOCKED
        val pending = state.pendingRewardSequence
        if (pending == null && fact in setOf(RewardedSequenceFact.NEVER_INVOKED, RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) && !state.rewardedUncertain && state.rewardedPending.isEmpty() &&
            state.rewardWatermark != Long.MAX_VALUE && sequence.number == state.rewardWatermark + 1) {
            write(state.copy(
                rewardSequenceMode = true,
                rewardWatermark = sequence.number,
                recoveryCooldown = if (fact == RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) now.elapsedMillis else state.recoveryCooldown,
                lastResolvedRewardSequence = ResolvedRewardSequence(
                    sequence.number, sequence.presentationId, fact
                )
            ))
            return@guarded PolicyRecordResult.COUNTED
        }
        if (pending == null || pending.number != sequence.number || pending.presentationId != sequence.presentationId)
            return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(rewardWatermark = sequence.number, pendingRewardSequence = null,
            lastResolvedRewardSequence = ResolvedRewardSequence(
                sequence.number, sequence.presentationId, fact
            ),
            lastRewardedDismissal = if (fact == RewardedSequenceFact.DISMISSED) now.elapsedMillis else state.lastRewardedDismissal,
            recoveryCooldown = if (fact == RewardedSequenceFact.PREVIOUS_PROCESS_ENDED) now.elapsedMillis else state.recoveryCooldown))
        PolicyRecordResult.COUNTED
    } } catch (e: CancellationException) {
        withContext(NonCancellable) { lock.withLock { failStopRewardedTracking() } }
        throw e
    }

    /** Persist before Rewarded invocation; this blocks interstitials, not the voluntary Rewarded ad. */
    suspend fun rewardedPresentationStarted(eventId: String): PolicyRecordResult = try { guarded({
        failStopRewardedTracking(); PolicyRecordResult.BLOCKED
    }) {
        val now = sample(); val state = checkpoint(now)
        if (!validId(eventId)) {
            write(state.copy(rewardedUncertain = true)); return@guarded PolicyRecordResult.INVALID
        }
        if (state.rewardSequenceMode) {
            if (eventId in state.rewardedIds) return@guarded PolicyRecordResult.DUPLICATE
            write(state.copy(rewardedUncertain = true)); return@guarded PolicyRecordResult.BLOCKED
        }
        if (state.rewardedUncertain) return@guarded PolicyRecordResult.BLOCKED
        if (eventId in state.rewardedIds || eventId in state.rewardedPending) return@guarded PolicyRecordResult.DUPLICATE
        if (state.rewardedPending.size >= MAX_IDS || state.rewardedIds.size >= MAX_IDS) {
            write(state.copy(rewardedUncertain = true)); return@guarded PolicyRecordResult.BLOCKED
        }
        write(state.copy(rewardedPending = state.rewardedPending + eventId))
        PolicyRecordResult.COUNTED
    } } catch (e: CancellationException) {
        withContext(NonCancellable) { lock.withLock { failStopRewardedTracking() } }
        throw e
    }

    suspend fun rewardedDismissed(event: RewardedDismissal): PolicyRecordResult = try { guarded({
        failStopRewardedTracking(); PolicyRecordResult.BLOCKED
    }) {
        val now = sample(); val state = checkpoint(now)
        if (!validId(event.eventId)) {
            write(state.copy(rewardedUncertain = true)); return@guarded PolicyRecordResult.INVALID
        }
        if (event.eventId in state.rewardedIds) return@guarded PolicyRecordResult.DUPLICATE
        if (state.rewardSequenceMode) {
            write(state.copy(rewardedUncertain = true)); return@guarded PolicyRecordResult.BLOCKED
        }
        if (state.rewardedUncertain || state.rewardedIds.size >= MAX_IDS) {
            if (!state.rewardedUncertain) write(state.copy(rewardedUncertain = true))
            return@guarded PolicyRecordResult.BLOCKED
        }
        write(state.copy(rewardedIds = state.rewardedIds + event.eventId,
            rewardedPending = state.rewardedPending - event.eventId, lastRewardedDismissal = now.elapsedMillis))
        PolicyRecordResult.COUNTED
    } } catch (e: CancellationException) {
        withContext(NonCancellable) { lock.withLock { failStopRewardedTracking() } }
        throw e
    }

    /** A marker may be cleared without cooldown only for a verified never-invoked presentation. */
    suspend fun rewardedNeverInvoked(eventId: String): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (!validId(eventId) || !gate.isAvailable()) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val now = sample(); val state = checkpoint(now)
        if (eventId !in state.rewardedPending || state.rewardedIds.size >= MAX_IDS)
            return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val verified = try { recoveryAuthority.verifies(AccountingRecoverySubject.REWARDED, eventId, AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        write(state.copy(rewardedPending = state.rewardedPending - eventId, rewardedIds = state.rewardedIds + eventId))
        PolicyDecision.Eligible
    }

    /** Authority must establish identity and that no later callback can contradict the proof. */
    suspend fun recoverRewarded(eventId: String, proof: AccountingRecoveryProof): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (!validId(eventId) || !gate.isAvailable() || proof !in setOf(AccountingRecoveryProof.VERIFIED_REWARDED_FAILURE,
                AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED, AccountingRecoveryProof.REWARDED_TRACKING_RESOLVED))
            return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val now = sample(); val state = checkpoint(now)
        val tracking = proof == AccountingRecoveryProof.REWARDED_TRACKING_RESOLVED
        if (if (tracking) !state.rewardedUncertain else eventId !in state.rewardedPending || state.rewardedIds.size >= MAX_IDS)
            return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val verified = try { recoveryAuthority.verifies(AccountingRecoverySubject.REWARDED, eventId, proof) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        write(if (tracking) state.copy(rewardedUncertain = false, recoveryCooldown = now.elapsedMillis)
            else state.copy(rewardedPending = state.rewardedPending - eventId, rewardedIds = state.rewardedIds + eventId,
                recoveryCooldown = if (proof == AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED) now.elapsedMillis else state.recoveryCooldown))
        PolicyDecision.Eligible
    }

    suspend fun openTransition(context: InterstitialTransition): InterstitialTransitionHandle? = lock.withLock {
        if (!validId(context.id) || !validId(context.activityId)) return@withLock null
        val activity = when (context.kind) { TransitionKind.LESSON_CONTINUE -> "lesson:${context.activityId}"; TransitionKind.PRACTICE_RESULTS_BACK -> "practice:${context.activityId}" }
        val sequential = context.kind == TransitionKind.PRACTICE_RESULTS_BACK && freshActivities.remove("practice-seq:${context.activityId}")
        if (!(sequential || freshActivities.remove(activity)) || !foreground || context.destinationRequiresUnlock) null
        else InterstitialTransitionHandle(context, owner, transitionGeneration, opportunityGeneration, sequential)
    }
    suspend fun closeTransition(handle: InterstitialTransitionHandle) {
        if (handle.owner === owner) handle.mutex.withLock { handle.open = false; handle.ended = true }
    }
    internal suspend fun retainedTransitionCount(): Int = lock.withLock { if (livePermit == null) 0 else 1 }
    suspend fun expireActivityOpportunity(kind: TransitionKind, activityId: String) = lock.withLock {
        val prefix = if (kind == TransitionKind.LESSON_CONTINUE) "lesson:" else "practice:"
        freshActivities.remove(prefix + activityId) || (kind == TransitionKind.PRACTICE_RESULTS_BACK && freshActivities.remove("practice-seq:$activityId"))
    }

    private fun rewardedCooldownRemaining(state: StoredInterstitialPolicy, now: PolicyTime): Long {
        fun remaining(since: Long?): Long = since?.let {
            (REWARD_COOLDOWN - (now.elapsedMillis - it)).coerceIn(0L, REWARD_COOLDOWN)
        } ?: 0L
        return maxOf(remaining(state.lastRewardedDismissal), remaining(state.recoveryCooldown))
    }

    private suspend fun block(state: StoredInterstitialPolicy, now: PolicyTime, handle: InterstitialTransitionHandle, sequenced: Boolean = false): PolicyBlock? {
        val c = handle.context
        if (handle.owner !== owner || handle.generation != transitionGeneration || handle.opportunity != opportunityGeneration || !handle.mutex.withLock { handle.open } || c.destinationRequiresUnlock) return PolicyBlock.INVALID_TRANSITION
        if (c.id in state.transitions) return PolicyBlock.DUPLICATE_TRANSITION
        if (when (c.kind) { TransitionKind.LESSON_CONTINUE -> c.activityId !in state.lessonIds; TransitionKind.PRACTICE_RESULTS_BACK -> !handle.sequencedPractice && c.activityId !in state.qualifiedAttempts }) return PolicyBlock.INVALID_TRANSITION
        return generalBlock(state, now, sequenced)
    }

    private fun generalBlock(state: StoredInterstitialPolicy, now: PolicyTime, sequenced: Boolean): PolicyBlock? {
        if (accountingSuspended) return PolicyBlock.HOST_UNAVAILABLE
        if (state.pending != null) return PolicyBlock.UNRESOLVED_ACCOUNTING
        if (state.rewardedUncertain || state.rewardedPending.isNotEmpty() || state.pendingRewardSequence != null) return PolicyBlock.REWARDED_UNRESOLVED
        if (fullscreen.isNotEmpty() || fullscreenUncertain) return PolicyBlock.FULLSCREEN_BUSY
        if (!sequenced && (state.presentations.size >= MAX_IDS || state.transitions.size >= MAX_IDS)) return PolicyBlock.CAPACITY_EXHAUSTED
        if (state.session == 1L) return PolicyBlock.FIRST_SESSION
        if (state.activeMillis < state.intervalMillis) return PolicyBlock.ACTIVE_TIME
        if (state.activities < 2) return PolicyBlock.EDUCATIONAL_ACTIVITIES
        if (rewardedCooldownRemaining(state, now) > 0) return PolicyBlock.REWARDED_COOLDOWN
        if (state.sessionCount >= 3) return PolicyBlock.SESSION_LIMIT
        if (state.monotonicHoldUntil?.let { now.elapsedMillis < it } == true ||
            (state.rollingGuard && state.rollingCommits.size >= 5)) return PolicyBlock.DAILY_LIMIT
        if (state.dayCount >= 5) return PolicyBlock.DAILY_LIMIT
        return null
    }

    private suspend fun advertisingBlock(token: FullscreenGate.Token? = null): PolicyBlock? {
        return when (advertising.eligibility(token)) {
            AdvertisingEligibility.CONFIGURATION_DISABLED -> PolicyBlock.CONFIGURATION_DISABLED
            AdvertisingEligibility.PLATFORM_UNSUPPORTED -> PolicyBlock.PLATFORM_UNSUPPORTED
            AdvertisingEligibility.CONSENT_NOT_GRANTED -> PolicyBlock.CONSENT_UNAVAILABLE
            AdvertisingEligibility.ENTITLEMENT_UNVERIFIED -> PolicyBlock.ENTITLEMENT_UNVERIFIED
            AdvertisingEligibility.FULLSCREEN_BUSY -> PolicyBlock.FULLSCREEN_BUSY
            AdvertisingEligibility.PERMITTED -> null
        }
    }
    private fun readinessBlock(): PolicyBlock? {
        val revision = boundaryRevision.value
        if (revision.overflow || revision.foreground != settledForeground) return PolicyBlock.CLOCK_UNCERTAIN
        val r = readiness.current()
        return when { !r.sdkInitialized -> PolicyBlock.SDK_UNAVAILABLE; !r.foregroundHost || !foreground -> PolicyBlock.HOST_UNAVAILABLE;
            !r.usableAd -> PolicyBlock.AD_UNAVAILABLE; else -> null }
    }
    suspend fun evaluate(handle: InterstitialTransitionHandle): PolicyDecision = evaluateInternal(handle, false)
    suspend fun evaluateSequenced(handle: InterstitialTransitionHandle): PolicyDecision = evaluateInternal(handle, true)
    /** Read-only diagnostic of general policy and advertising admission. It creates no transition
     * and is never presentation authorization; a real opportunity must still pass evaluate. */
    suspend fun diagnose(): PolicyDecision {
        val initial = guarded({ PolicyDecision.Blocked(it) }) {
            val now = sample(); val state = checkpoint(now)
            generalBlock(state, now, true)?.let { PolicyDecision.Blocked(it) } ?: PolicyDecision.Eligible
        }
        if (initial is PolicyDecision.Blocked) return initial
        val advertisingReason = try { advertisingBlock() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { PolicyBlock.STORAGE_UNAVAILABLE }
        return guarded({ PolicyDecision.Blocked(it) }) {
            val now = sample(); val state = checkpoint(now)
            val reason = generalBlock(state, now, true) ?: advertisingReason ?: readinessBlock()
            if (reason == null) PolicyDecision.Eligible else PolicyDecision.Blocked(reason)
        }
    }
    private suspend fun evaluateInternal(handle: InterstitialTransitionHandle, sequenced: Boolean): PolicyDecision {
        val initial = guarded({ PolicyDecision.Blocked(it) }) {
            val now = sample(); val state = checkpoint(now)
            block(state, now, handle, sequenced)?.let { PolicyDecision.Blocked(it) } ?: PolicyDecision.Eligible
        }
        if (initial is PolicyDecision.Blocked) return initial
        val advertisingReason = try { advertisingBlock() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { PolicyBlock.STORAGE_UNAVAILABLE }
        return guarded({ PolicyDecision.Blocked(it) }) {
        val now = sample(); val state = checkpoint(now)
        val reason = block(state, now, handle, sequenced) ?: advertisingReason ?: readinessBlock()
        if (reason == null) PolicyDecision.Eligible else PolicyDecision.Blocked(reason)
        }
    }

    /** Commit is durable accounting immediately before invocation, not an impression. */
    suspend fun commit(handle: InterstitialTransitionHandle, presentationId: String): InterstitialCommitResult = commitInternal(handle, presentationId, null)
    suspend fun commit(handle: InterstitialTransitionHandle, sequence: InterstitialPolicySequence): InterstitialCommitResult {
        if (sequence.number <= 0 || !validId(sequence.presentationId)) return InterstitialCommitResult.Blocked(PolicyBlock.INVALID_TRANSITION)
        val verified = try { interstitialSequenceAuthority.verifies(sequence, InterstitialSequenceFact.COMMIT) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        return commitInternal(handle, sequence.presentationId, sequence)
    }
    suspend fun abandonInterstitialSequence(sequence: InterstitialPolicySequence): PolicyRecordResult = guarded({ PolicyRecordResult.BLOCKED }) {
        if (sequence.number <= 0 || !validId(sequence.presentationId)) return@guarded PolicyRecordResult.INVALID
        val verified = try { interstitialSequenceAuthority.verifies(sequence, InterstitialSequenceFact.ABANDONED) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyRecordResult.BLOCKED
        val state = checkpoint(sample())
        if (sequence.presentationId in state.presentations) return@guarded PolicyRecordResult.BLOCKED
        if (sequence.number <= state.presentationWatermark) {
            val resolved = state.lastResolvedInterstitialSequence
            return@guarded if (sequence.number == state.presentationWatermark && resolved?.number == sequence.number &&
                resolved.presentationId == sequence.presentationId && resolved.fact == "ABANDONED")
                PolicyRecordResult.DUPLICATE else PolicyRecordResult.BLOCKED
        }
        if (sequence.presentationId == state.lastResolvedInterstitialSequence?.presentationId)
            return@guarded PolicyRecordResult.BLOCKED
        if (state.pending != null || state.presentationWatermark == Long.MAX_VALUE || sequence.number != state.presentationWatermark + 1)
            return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(presentationSequenceMode = true, presentationWatermark = sequence.number,
            lastResolvedInterstitialSequence = ResolvedInterstitialSequence(sequence.number, sequence.presentationId, "ABANDONED")))
        PolicyRecordResult.COUNTED
    }

    /** Consume an allocated sequence only when its producer durably proves it was never invoked. */
    internal suspend fun recordNeverInvokedInterstitialSequence(sequence: InterstitialPolicySequence): PolicyRecordResult = guarded({ PolicyRecordResult.BLOCKED }) {
        if (sequence.number <= 0 || !validId(sequence.presentationId)) return@guarded PolicyRecordResult.INVALID
        if (!interstitialSequenceAuthority.verifies(sequence, InterstitialSequenceFact.NEVER_INVOKED)) return@guarded PolicyRecordResult.BLOCKED
        val state = checkpoint(sample(), requireExisting = true)
        if (sequence.presentationId in state.presentations) return@guarded PolicyRecordResult.BLOCKED
        if (sequence.number <= state.presentationWatermark) {
            val resolved = state.lastResolvedInterstitialSequence
            return@guarded if (sequence.number == state.presentationWatermark && resolved?.number == sequence.number &&
                resolved.presentationId == sequence.presentationId && resolved.fact == "NEVER_INVOKED")
                PolicyRecordResult.DUPLICATE else PolicyRecordResult.BLOCKED
        }
        if (state.pending != null || state.presentationWatermark == Long.MAX_VALUE || sequence.number != state.presentationWatermark + 1 ||
            sequence.presentationId == state.lastResolvedInterstitialSequence?.presentationId) return@guarded PolicyRecordResult.BLOCKED
        write(state.copy(presentationSequenceMode = true, presentationWatermark = sequence.number,
            lastResolvedInterstitialSequence = ResolvedInterstitialSequence(sequence.number, sequence.presentationId, "NEVER_INVOKED")))
        PolicyRecordResult.COUNTED
    }
    private suspend fun commitInternal(handle: InterstitialTransitionHandle, presentationId: String, sequence: InterstitialPolicySequence?): InterstitialCommitResult {
        val initial = guarded({ InterstitialCommitResult.Blocked(it) }) {
        if (!validId(presentationId)) return@guarded InterstitialCommitResult.Blocked(PolicyBlock.INVALID_TRANSITION)
        val now = sample(); val state = checkpoint(now)
        if (presentationId in state.presentations) return@guarded InterstitialCommitResult.AlreadyCommitted
        if (sequence == null && state.presentationSequenceMode) return@guarded InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        if (sequence != null && sequence.number <= state.presentationWatermark)
            return@guarded priorInterstitialSequence(state, sequence)
        if (sequence != null && sequence.presentationId == state.lastResolvedInterstitialSequence?.presentationId)
            return@guarded InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        if (sequence != null && (state.presentationWatermark == Long.MAX_VALUE || sequence.number != state.presentationWatermark + 1))
            return@guarded InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val first = block(state, now, handle, sequence != null)
        if (first != null) InterstitialCommitResult.Blocked(first) else null
        }
        if (initial != null) return initial
        val firstAdvertising = try { advertisingBlock() } catch (e: CancellationException) { throw e }
            catch (_: Exception) { PolicyBlock.STORAGE_UNAVAILABLE }
        if (firstAdvertising != null) return InterstitialCommitResult.Blocked(firstAdvertising)
        var token: FullscreenGate.Token? = null
        try {
            withContext(NonCancellable) { token = gate.tryAcquire(FullscreenOperation.INTERSTITIAL) }
            val owned = token ?: return InterstitialCommitResult.Blocked(PolicyBlock.FULLSCREEN_BUSY)
            val finalAdvertising = try { advertisingBlock(owned) } catch (e: CancellationException) { throw e }
                catch (_: Exception) { PolicyBlock.STORAGE_UNAVAILABLE }
            return guarded({ InterstitialCommitResult.Blocked(it) }) {
            val latest = sample(); val state = checkpoint(latest)
            if (presentationId in state.presentations) return@guarded InterstitialCommitResult.AlreadyCommitted
            if (sequence == null && state.presentationSequenceMode) return@guarded InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
            if (sequence != null && sequence.number <= state.presentationWatermark)
                return@guarded priorInterstitialSequence(state, sequence)
            if (sequence != null && sequence.presentationId == state.lastResolvedInterstitialSequence?.presentationId)
                return@guarded InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
            if (sequence != null && (state.presentationWatermark == Long.MAX_VALUE || sequence.number != state.presentationWatermark + 1))
                return@guarded InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
            val final = block(state, latest, handle, sequence != null) ?: finalAdvertising ?: readinessBlock()
            if (final != null) return@guarded InterstitialCommitResult.Blocked(final)
            handle.mutex.withLock {
                if (!handle.open || handle.generation != transitionGeneration || handle.opportunity != opportunityGeneration) return@withLock InterstitialCommitResult.Blocked(PolicyBlock.INVALID_TRANSITION)
                currentCoroutineContext().ensureActive()
                val next = nextInterval()
                val pending = PendingPresentation(presentationId, handle.context.id, state.activeMillis,
                    state.activities, state.intervalMillis, state.session, state.day, sequence?.number)
                write(state.copy(sessionCount = state.sessionCount + 1, dayCount = state.dayCount + 1,
                    rollingCommits = if (state.rollingGuard) state.rollingCommits + latest.elapsedMillis else state.rollingCommits,
                    activeMillis = 0, activities = 0, intervalMillis = next,
                    presentations = if (sequence == null) state.presentations + presentationId else state.presentations,
                    transitions = if (sequence == null) state.transitions + handle.context.id else state.transitions,
                    presentationSequenceMode = state.presentationSequenceMode || sequence != null,
                    presentationWatermark = sequence?.number ?: state.presentationWatermark, pending = pending))
                handle.open = false
                val permit = InterstitialPermit(presentationId, owned, handle)
                livePermit = permit
                token = null
                InterstitialCommitResult.Committed(permit)
            }
            }
        } finally {
            withContext(NonCancellable) { token?.let { gate.release(it) } }
        }
    }

    private fun priorInterstitialSequence(state: StoredInterstitialPolicy, sequence: InterstitialPolicySequence): InterstitialCommitResult {
        val pending = state.pending
        val resolved = state.lastResolvedInterstitialSequence
        return if ((pending?.sequence == sequence.number && pending.presentationId == sequence.presentationId) ||
            (resolved?.number == sequence.number && resolved.presentationId == sequence.presentationId))
            InterstitialCommitResult.AlreadyCommitted
        else InterstitialCommitResult.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
    }

    /** Revalidate immediately before invoking the SDK; never use a permit after its transition ends. */
    suspend fun revalidateBeforeInvocation(permit: InterstitialPermit): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (livePermit !== permit) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val now = sample(); val state = checkpoint(now)
        if (state.pending?.presentationId != permit.presentationId) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        if (permit.transition.generation != transitionGeneration || permit.transition.mutex.withLock { permit.transition.ended }) return@guarded PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION)
        if (fullscreen.isNotEmpty() || fullscreenUncertain) return@guarded PolicyDecision.Blocked(PolicyBlock.FULLSCREEN_BUSY)
        if (!gate.isAvailableTo(permit.token)) return@guarded PolicyDecision.Blocked(PolicyBlock.FULLSCREEN_BUSY)
        val reason = advertisingBlock(permit.token) ?: readinessBlock()
        if (reason != null) return@guarded PolicyDecision.Blocked(reason)
        if (permit.transition.generation != transitionGeneration || permit.transition.mutex.withLock { permit.transition.ended }) PolicyDecision.Blocked(PolicyBlock.INVALID_TRANSITION)
        else PolicyDecision.Eligible
    }

    /** Executes only while this exact permit, transition and gate token remain current. Never
     * suspends or waits: a concurrent policy operation makes this opportunity unavailable. */
    internal fun tryInvokePermit(permit: InterstitialPermit, invoke: () -> Unit): Boolean {
        if (!lock.tryLock()) return false
        try {
            val revision = boundaryRevision.value
            if (accountingSuspended || livePermit !== permit || !foreground || revision.overflow || revision.foreground != settledForeground ||
                permit.transition.generation != transitionGeneration ||
                permit.transition.opportunity != opportunityGeneration ||
                !permit.transition.mutex.tryLock()) return false
            try {
                if (permit.transition.ended) return false
                return gate.tryRunIfOwned(permit.token) {
                    invokingPermit.value = permit
                    try { invoke() } finally { invokingPermit.value = null }
                }
            } finally { permit.transition.mutex.unlock() }
        } finally { lock.unlock() }
    }

    /** A platform adapter may inspect this only inside the synchronous invocation window. */
    fun ownsInvocation(permit: InterstitialPermit): Boolean = invokingPermit.value === permit

    /** Definite pre-invocation abort restores counters; committed IDs remain consumed to prevent replay. */
    suspend fun abortNeverInvoked(permit: InterstitialPermit): PolicyDecision = finish(permit, true)
    /** Terminal callback only; absence of a terminal callback retains the gate and accounting. */
    suspend fun presentationTerminated(permit: InterstitialPermit): PolicyDecision = finish(permit, false)

    /** Recover an undelivered permit only after the authority proves its requester ended and can
     * never invoke it, and that SDK invocation did not occur. The integration must serialize that
     * proof with invocation. This releases only this policy's exact gate token. */
    suspend fun recoverAbandonedPermit(presentationId: String): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        val permit = livePermit
        if (!validId(presentationId) || permit == null || permit.presentationId != presentationId || !gate.isAvailableTo(permit.token))
            return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val verified = try { recoveryAuthority.verifies(AccountingRecoverySubject.INTERSTITIAL, presentationId, AccountingRecoveryProof.ABANDONED_NEVER_INVOKED) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        try {
            val now = sample(); val state = checkpoint(now); val pending = state.pending
            if (pending == null || pending.presentationId != presentationId)
                return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
            write(state.copy(
                sessionCount = if (state.session == pending.session) state.sessionCount - 1 else state.sessionCount,
                dayCount = if (state.day == pending.day) state.dayCount - 1 else state.dayCount,
                activeMillis = pending.priorActive, activities = pending.priorActivities + state.activities,
                intervalMillis = pending.priorInterval, pending = null,
                lastResolvedInterstitialSequence = pending.sequence?.let { ResolvedInterstitialSequence(it, pending.presentationId, "NEVER_INVOKED") }
                    ?: state.lastResolvedInterstitialSequence))
            lastTick = if (accountingSuspended) null else now.elapsedMillis
            PolicyDecision.Eligible
        } finally {
            withContext(NonCancellable) { gate.release(permit.token) }
            livePermit = null
            if (poisoned) lastTick = null
        }
    }

    private suspend fun finish(permit: InterstitialPermit, abort: Boolean): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (livePermit !== permit) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        try {
            val now = sample(); val state = checkpoint(now)
            val pending = state.pending
            if (pending == null || pending.presentationId != permit.presentationId) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
            val updated = if (abort) state.copy(
                sessionCount = if (state.session == pending.session) state.sessionCount - 1 else state.sessionCount,
                dayCount = if (state.day == pending.day) state.dayCount - 1 else state.dayCount,
                activeMillis = pending.priorActive, activities = pending.priorActivities + state.activities,
                intervalMillis = pending.priorInterval, pending = null) else state.copy(pending = null)
            write(updated.copy(lastResolvedInterstitialSequence = pending.sequence?.let {
                ResolvedInterstitialSequence(it, pending.presentationId, if (abort) "NEVER_INVOKED" else "TERMINAL")
            } ?: state.lastResolvedInterstitialSequence))
            lastTick = if (accountingSuspended) null else now.elapsedMillis
            PolicyDecision.Eligible
        } finally {
            // A confirmed terminal or never-invoked abort releases its own token even if storage fails.
            withContext(NonCancellable) { gate.release(permit.token) }
            livePermit = null
            if (poisoned) lastTick = null
        }
    }

    /** Resolve a previously committed record only on explicit proof and with no live fullscreen owner.
     * A previous-process outcome remains counted; this is never evidence of an impression. */
    suspend fun recoverAccounting(presentationId: String, proof: AccountingRecoveryProof): PolicyDecision =
        recoverAccountingInternal(presentationId, proof, null)

    internal suspend fun recoverSequencedAccounting(sequence: InterstitialPolicySequence, proof: AccountingRecoveryProof): PolicyDecision =
        recoverAccountingInternal(sequence.presentationId, proof, sequence.number)

    private suspend fun recoverAccountingInternal(presentationId: String, proof: AccountingRecoveryProof,
        expectedSequence: Long?): PolicyDecision = guarded({ PolicyDecision.Blocked(it) }) {
        if (!validId(presentationId) || livePermit != null || !gate.isAvailable() || proof !in setOf(
                AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED, AccountingRecoveryProof.CONFIRMED_TERMINAL,
                AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED))
            return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val now = sample(); val state = checkpoint(now)
        val pending = state.pending
        if (pending == null || pending.presentationId != presentationId ||
            pending.sequence != expectedSequence)
            return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val verified = try { recoveryAuthority.verifies(AccountingRecoverySubject.INTERSTITIAL, presentationId, proof) }
            catch (e: CancellationException) { throw e } catch (_: Exception) { false }
        if (!verified) return@guarded PolicyDecision.Blocked(PolicyBlock.UNRESOLVED_ACCOUNTING)
        val updated = if (proof == AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED) state.copy(
            sessionCount = if (state.session == pending.session) state.sessionCount - 1 else state.sessionCount,
            dayCount = if (state.day == pending.day) state.dayCount - 1 else state.dayCount,
            activeMillis = pending.priorActive, activities = pending.priorActivities + state.activities,
            intervalMillis = pending.priorInterval, pending = null) else state.copy(pending = null)
        write(updated.copy(lastResolvedInterstitialSequence = pending.sequence?.let {
            ResolvedInterstitialSequence(it, pending.presentationId, when (proof) {
                AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED -> "NEVER_INVOKED"
                AccountingRecoveryProof.CONFIRMED_TERMINAL -> "TERMINAL"
                else -> "PROCESS_ENDED"
            })
        } ?: state.lastResolvedInterstitialSequence))
        PolicyDecision.Eligible
    }

    /** Confirms an already settled sequence after an ambiguous producer acknowledgement. */
    internal suspend fun isResolvedSequence(sequence: InterstitialPolicySequence, proof: AccountingRecoveryProof): Boolean = guarded({ false }) {
        if (livePermit != null || !gate.isAvailable() || proof !in setOf(
                AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED, AccountingRecoveryProof.CONFIRMED_TERMINAL,
                AccountingRecoveryProof.PREVIOUS_PROCESS_ENDED)) return@guarded false
        if (!recoveryAuthority.verifies(AccountingRecoverySubject.INTERSTITIAL, sequence.presentationId, proof)) return@guarded false
        val state = checkpoint(sample())
        val resolved = state.lastResolvedInterstitialSequence
        state.presentationSequenceMode && state.presentationWatermark == sequence.number && state.pending == null &&
            resolved?.number == sequence.number && resolved.presentationId == sequence.presentationId &&
            resolved.fact == when (proof) {
                AccountingRecoveryProof.DEFINITELY_NEVER_INVOKED -> "NEVER_INVOKED"
                AccountingRecoveryProof.CONFIRMED_TERMINAL -> "TERMINAL"
                else -> "PROCESS_ENDED"
            }
    }

    suspend fun snapshot(): InterstitialPolicySnapshot? = guarded({ null }) {
        val now = sample(); val s = checkpoint(now)
        InterstitialPolicySnapshot(s.session, s.sessionCount, s.day, s.dayCount, s.activeMillis,
            s.intervalMillis, s.activities, s.session == 1L, s.pending?.presentationId,
            s.rewardedPending.size + if (s.pendingRewardSequence != null) 1 else 0, s.rewardedUncertain,
            rewardedCooldownRemaining(s, now))
    }
}
