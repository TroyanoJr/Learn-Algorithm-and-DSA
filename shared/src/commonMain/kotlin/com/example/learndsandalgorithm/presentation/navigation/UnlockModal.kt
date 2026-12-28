package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.presentation.theme.AppOverlayTheme

import com.example.learndsandalgorithm.presentation.theme.AppOverlayAlertDialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.access.formatRemainingTime
import com.example.learndsandalgorithm.presentation.access.accessRefreshDelay
import com.example.learndsandalgorithm.presentation.theme.*
import com.example.learndsandalgorithm.core.advertising.RewardedPresentationIntent
import com.example.learndsandalgorithm.core.advertising.LearnRewardedAcquisition
import com.example.learndsandalgorithm.core.advertising.RewardedPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope

private val UnlockBackground = Color(0xFF111115)
private val UnlockCard = Color(0xFF1A1A22)
private val UnlockOrange = Color(0xFFFA6E13)
private val UnlockPass = Color(0xFFA78BFA)

internal data class UnlockOption(val target: PassTarget, val preview: PendingTargetPreview)
internal data class UnlockData(val lesson: Lesson, val topic: Topic, val premium: Boolean,
    val options: Map<PassKind, UnlockOption>, val passes: List<AccessPassInfo>, val evaluatedAt: Long,
    val presentation: LessonAccessPresentation)
internal enum class UnlockChoice { LESSON, PREMIUM }
internal fun disabledReason(status: PassStatus): String? = when (status.eligibility) {
    AcquisitionEligibility.ELIGIBLE, AcquisitionEligibility.READY_TO_ACTIVATE -> null
    AcquisitionEligibility.EXHAUSTED -> "No activations remaining."
    AcquisitionEligibility.ANOTHER_LESSON_ACTIVE -> "Another Lesson Pass is active."
    AcquisitionEligibility.ACTIVE -> "This pass is already active."
    AcquisitionEligibility.PREMIUM -> "Already included in Premium."
    AcquisitionEligibility.FREE, AcquisitionEligibility.INVALID_TARGET -> "Invalid or permanently free target."
}
internal fun unlockAction(option: UnlockOption): String = when {
    option.preview.conflictingProgress.isNotEmpty() -> "Review pending unlock"
    option.preview.matchesPendingTarget || option.preview.status.earned > 0 -> "Resume unlock"
    else -> "Continue"
}

internal fun chooseUnlock(data: UnlockData, previous: UnlockChoice?): UnlockChoice? {
    fun available(choice: UnlockChoice): Boolean = when (choice) {
        UnlockChoice.PREMIUM -> !data.premium
        UnlockChoice.LESSON -> !data.premium && disabledReason(data.options.getValue(PassKind.LESSON).preview.status) == null
    }
    if (previous != null && available(previous)) return previous
    return UnlockChoice.LESSON.takeIf(::available) ?: UnlockChoice.PREMIUM.takeIf(::available)
}

internal suspend fun loadUnlockData(id: String, content: ContentRepository, repository: MonetizationRepository,
    access: LessonAccessService): UnlockData {
    val lesson = content.getLessonById(id) ?: error("Lesson unavailable")
    val topics = content.getTopics()
    val topic = topics.singleOrNull { it.id == lesson.topicId } ?: error("Topic unavailable")
    require(lesson.id == id && content.getLessonsByTopic(topic.id).any { it == lesson })
    require(lesson.id !in FreeLessonCatalog.lessonIds) { "This lesson is permanently free" }
    val targets = listOf(PassTarget(PassKind.LESSON, lesson.id))
    val snapshot = repository.unlockSnapshot(targets)
    val lessons = topics.flatMap { content.getLessonsByTopic(it.id).filter { lesson -> lesson.topicId == it.id } }
    val view = buildAccessPresentation(topics, lessons, snapshot.entitlement, access.enforcementEnabled)
    val options = targets.associate { it.kind to UnlockOption(it, snapshot.previews.getValue(it)) }
    return UnlockData(lesson, topic, view.premium, options, view.passes, view.evaluatedAtMillis, view)

}

internal enum class ContinuationOutcome { PREMIUM, UNAVAILABLE, CONFLICT, DEFERRED }

internal fun continuationOutcome(data: UnlockData, choice: UnlockChoice): ContinuationOutcome {
    if (choice == UnlockChoice.PREMIUM)
        return if (data.premium) ContinuationOutcome.UNAVAILABLE else ContinuationOutcome.PREMIUM
    val option = data.options.getValue(PassKind.LESSON)
    return when {
        data.premium || disabledReason(option.preview.status) != null -> ContinuationOutcome.UNAVAILABLE
        option.preview.conflictingProgress.isNotEmpty() -> ContinuationOutcome.CONFLICT
        else -> ContinuationOutcome.DEFERRED
    }
}

internal fun unlockRefreshDelay(data: UnlockData?, verificationFailed: Boolean, now: Long): Long =
    if (verificationFailed || data == null) 60_000L else accessRefreshDelay(data.presentation, now)

/** Serializes modal reads and rejects results after supersession or dismissal. */
internal class UnlockRequests(private val scope: CoroutineScope) {
    private var generation = 0L
    private var job: Job? = null
    private var closed = false
    fun start(block: suspend Long.() -> Unit): Job? {
        if (closed) return null
        val token = ++generation
        job?.cancel()
        job = scope.launch { block(token) }
        return job
    }
    fun isCurrent(token: Long): Boolean = !closed && generation == token
    fun cancelCurrent() { generation++; job?.cancel(); job = null }
    fun close() { closed = true; generation++; job?.cancel() }
}

internal fun rewardBlockedMessage(reason: String?): String =
    if (reason?.contains("cancel", ignoreCase = true) == true) "Advertisement cancelled."
    else "Advertisement unavailable. Please try again."

/** Holds only the current modal request; closing the modal retires that exact intent. */
internal class UnlockPresentationIntents {
    private var current: RewardedPresentationIntent? = null
    private var closed = false
    fun next(): RewardedPresentationIntent? {
        if (closed) return null
        current?.cancel()
        return RewardedPresentationIntent().also { current = it }
    }
    fun cancel() { current?.cancel() }
    fun close() { closed = true; cancel() }
}

/** Owns the modal's read-only presentation and coordinates every asynchronous request. */
internal class UnlockModalState(
    scope: CoroutineScope,
    private val load: suspend () -> UnlockData,
    private val resolveTitles: suspend (UnlockOption) -> Map<String, String>,
    private val now: () -> Long,
    private val onPremium: () -> Unit,
    private val rewardAvailable: suspend (String) -> Boolean = { false },
    private val selectTarget: suspend (PassTarget) -> PendingSelectionResult = { PendingSelectionResult.INELIGIBLE },
    private val confirmTarget: suspend (PassTarget, Map<String, Int>, Int) -> PendingSelectionResult = { _, _, _ -> PendingSelectionResult.INELIGIBLE },
    private val requestReward: (String) -> Boolean = { false },
    private val activateEarned: suspend (PassTarget) -> RewardResult = { RewardResult.DEFERRED },
    private val selectOwnedTarget: (suspend (PassTarget, RewardedSelectionLease) -> PendingSelectionResult)? = null,
    private val clearOwnedTarget: suspend (RewardedSelectionLease) -> Unit = { },
    private val requestOwnedReward: ((String, RewardedSelectionLease) -> Boolean)? = null
) {
    private val requests = UnlockRequests(scope)
    var data by mutableStateOf<UnlockData?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var selection by mutableStateOf<UnlockChoice?>(null); private set
    private var explicitSelection: UnlockChoice? = null
    private var lastExpiredPasses: Set<Triple<PassKind, String, Long>> = emptySet()
    var busy by mutableStateOf(false); private set
    var checkingRewardAvailability by mutableStateOf(false); private set
    var refreshRevision by mutableIntStateOf(0); private set
    var conflict by mutableStateOf<UnlockOption?>(null); private set
    var conflictTitles by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var notice by mutableStateOf<String?>(null); private set

    private fun applyData(fresh: UnlockData) {
        selection = chooseUnlock(fresh, explicitSelection)
        if (explicitSelection != selection) explicitSelection = null
        data = fresh
        error = null
        refreshRevision++
    }

    private fun verificationFailed() {
        error = "Unable to verify availability. Please try again."
        conflict = null
        refreshRevision++
    }

    fun select(choice: UnlockChoice) {
        val current = data ?: return
        if (busy || error != null || chooseUnlock(current, choice) != choice) return
        selection = choice
        explicitSelection = choice
    }

    fun onForeground(): Job? = refresh()
    fun onTimer(): Job? {
        if (busy) return null
        lastExpiredPasses = expiredPasses(data, now())
        return refresh()
    }
    private fun expiredPasses(current: UnlockData?, time: Long): Set<Triple<PassKind, String, Long>> =
        current?.passes?.filter { it.expiresAtMillis <= time }
            ?.map { Triple(it.kind, it.targetId, it.expiresAtMillis) }?.toSet() ?: emptySet()

    fun nextRefreshDelay(): Long {
        val current = data
        val time = now()
        if (error != null || current == null) return unlockRefreshDelay(current, error != null, time)
        val expired = expiredPasses(current, time)
        if (expired.isEmpty()) {
            lastExpiredPasses = emptySet()
            return unlockRefreshDelay(current, false, time)
        }
        return if (expired == lastExpiredPasses) 60_000L else 1L
    }

    fun refresh(): Job? {
        if (busy) return null
        return requests.start {
            try {
                val fresh = load()
                if (requests.isCurrent(this)) {
                    applyData(fresh)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (requests.isCurrent(this)) verificationFailed() }
        }
    }

    fun cancelRewardAvailabilityCheck() {
        if (!checkingRewardAvailability) return
        requests.cancelCurrent()
        checkingRewardAvailability = false
        busy = false
        refreshRevision++
    }

    fun continueChoice(choice: UnlockChoice): Job? {
        if (busy || error != null || data == null) return null
        busy = true
        checkingRewardAvailability = choice == UnlockChoice.LESSON
        return requests.start {
            val lease = RewardedSelectionLease()
            var selectionAttempted = false
            var handedOff = false
            try {
                val fresh = load()
                if (!requests.isCurrent(this)) return@start
                applyData(fresh)
                if (choice == UnlockChoice.PREMIUM) {
                    if (continuationOutcome(fresh, choice) == ContinuationOutcome.PREMIUM) onPremium()
                    else notice = "Already included in Premium."
                } else {
                    val current = fresh.options.getValue(PassKind.LESSON)
                    if (continuationOutcome(fresh, choice) == ContinuationOutcome.UNAVAILABLE) {
                        notice = disabledReason(current.preview.status) ?: "Already included in Premium."
                    } else {
                        when (continuationOutcome(fresh, choice)) {
                            ContinuationOutcome.CONFLICT -> {
                                val titles = resolveTitles(current)
                                if (!requests.isCurrent(this)) return@start
                                conflictTitles = titles
                                conflict = current
                            }
                            else -> {
                                if (current.preview.status.eligibility == AcquisitionEligibility.READY_TO_ACTIVATE) {
                                    checkingRewardAvailability = false
                                    val result = activateEarned(current.target)
                                    if (!requests.isCurrent(this)) return@start
                                    applyData(load())
                                    if (result != RewardResult.ACTIVATED && result != RewardResult.ALREADY_ACTIVE)
                                        notice = "Unable to activate the earned pass yet. Your progress remains protected."
                                } else {
                                    checkingRewardAvailability = true
                                    val available = try { rewardAvailable(current.target.id) }
                                        finally { if (requests.isCurrent(this)) checkingRewardAvailability = false }
                                    if (!requests.isCurrent(this)) return@start
                                    if (!available) {
                                        notice = "Reward Progress is not available yet. Your progress has not changed."
                                        return@start
                                    }
                                    selectionAttempted = true
                                    val selected = selectOwnedTarget?.invoke(current.target, lease) ?: selectTarget(current.target)
                                    if (!requests.isCurrent(this)) return@start
                                    if (selected != PendingSelectionResult.SELECTED)
                                        notice = "Unable to start this unlock. Your progress remains unchanged."
                                    else {
                                        handedOff = requestOwnedReward?.invoke(current.target.id, lease) ?: requestReward(current.target.id)
                                        if (!handedOff) notice = "Reward Progress is not available yet. Your progress has not changed."
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (requests.isCurrent(this)) verificationFailed() }
            finally {
                if (selectionAttempted && !handedOff) {
                    try { withContext(NonCancellable) { clearOwnedTarget(lease) } }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { if (requests.isCurrent(this)) verificationFailed() }
                }
                if (requests.isCurrent(this)) {
                    checkingRewardAvailability = false
                    busy = false
                    // A timer may have fired while continuation held the request slot.
                    refreshRevision++
                }
            }
        }.also { if (it == null) { busy = false; checkingRewardAvailability = false } }
    }

    fun confirmConflict(): Job? {
        val original = conflict ?: return null
        if (busy || original.preview.protectedTargets.isNotEmpty()) return null
        busy = true
        conflict = null
        return requests.start {
            try {
                val result = confirmTarget(original.target, original.preview.conflictingProgress, original.preview.rewardEventCount)
                if (!requests.isCurrent(this)) return@start
                applyData(load())
                notice = if (result == PendingSelectionResult.SELECTED)
                    "Pending unlock selected. Continue when you are ready."
                else "The pending unlock changed or could not be selected. Review the current progress."
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                if (requests.isCurrent(this)) {
                    try { applyData(load()) } catch (e: CancellationException) { throw e } catch (_: Exception) { verificationFailed() }
                    notice = "Could not confirm the switch. Review the current progress."
                }
            } finally { if (requests.isCurrent(this)) { busy = false; refreshRevision++ } }
        }.also { if (it == null) busy = false }
    }

    fun clearConflict() { conflict = null }
    fun clearNotice() { notice = null }
    fun close() { requests.close() }
}

internal suspend fun scheduleUnlockRefresh(state: UnlockModalState,
    wait: suspend (Long) -> Unit = { delay(it) }): Job? {
    wait(state.nextRefreshDelay())
    return state.onTimer()
}

@Composable
internal fun UnlockModal(lessonId: String, content: ContentRepository, repository: MonetizationRepository,
    access: LessonAccessService, onDismiss: () -> Unit, onPremium: () -> Unit,
    rewarded: LearnRewardedAcquisition? = null, onRewardSettled: () -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val latestPremium by rememberUpdatedState(onPremium)
    val latestRewarded by rememberUpdatedState(rewarded)
    val presentationIntents = remember(lessonId, content, repository, access) { UnlockPresentationIntents() }
    val state = remember(lessonId, content, repository, access) {
        UnlockModalState(scope,
            load = {
                repository.recoverAbandonedPresentationSelection()
                loadUnlockData(lessonId, content, repository, access)
            },
            resolveTitles = { option ->
                option.preview.conflictingProgress.keys.associateWith { id ->
                    content.getLessonById(id)?.takeIf { it.id == id }?.title ?: "Unavailable lesson"
                }
            },
            now = access::currentTimeMillis,
            onPremium = { latestPremium() },
            rewardAvailable = { target -> latestRewarded?.verifyAvailability(target) == true },
            selectTarget = { target -> repository.selectPendingTarget(target) },
            confirmTarget = { target, discard, events -> repository.selectPendingTarget(target, discard, events) },
            requestReward = { target ->
                val intent = presentationIntents.next()
                intent != null && latestRewarded?.request(target, intent) == true
            },
            activateEarned = { target -> repository.activateEarned(target) },
            selectOwnedTarget = { target, lease -> repository.selectPendingTargetForPresentation(target, lease) },
            clearOwnedTarget = { lease -> repository.abandonPresentationSelection(lease) },
            requestOwnedReward = { target, lease ->
                val intent = presentationIntents.next()
                intent?.selectionLease = lease
                intent?.setNeverInvokedCleanup { repository.resolvePresentationSelection(lease) }
                intent != null && latestRewarded?.request(target, intent) == true
            })
    }
    var deferredPreview by remember(lessonId) { mutableStateOf<PendingTargetPreview?>(null) }
    var settlingDeferred by remember(lessonId) { mutableStateOf(false) }
    var deferredTitles by remember(lessonId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(deferredPreview) {
        deferredTitles = deferredPreview?.conflictingProgress?.keys?.associateWith { id ->
            content.getLessonById(id)?.takeIf { it.id == id }?.title ?: "Unavailable lesson"
        } ?: emptyMap()
    }
    var deferredNotice by remember(lessonId) { mutableStateOf<String?>(null) }
    val rewardState = rewarded?.state?.collectAsState()?.value
    val rewardTarget = rewarded?.targetLessonId?.collectAsState()?.value
    LaunchedEffect(rewarded, lessonId, state.data, rewardState?.phase, rewardState?.sessionUnresolved) {
        val option = state.data?.options?.get(PassKind.LESSON)
        if (option != null && option.preview.conflictingProgress.isEmpty() &&
            option.preview.status.eligibility == AcquisitionEligibility.ELIGIBLE) rewarded?.prepare(lessonId)
    }
    val rewardBusy = rewardState?.let { it.phase !in setOf(RewardedPhase.IDLE, RewardedPhase.BLOCKED, RewardedPhase.COMPLETED) ||
        it.presentationActive || it.sessionUnresolved || it.progressPending } == true
    LaunchedEffect(state, rewardState?.phase, rewardState?.settlementConfirmed, rewardState?.progressPending, rewardState?.evidenceAcknowledged, rewardState?.lessonId, rewardState?.rewardRevision, rewardTarget, state.busy) {
        if (!state.busy && (rewardState?.rewardRevision != null ||
                (rewardState?.lessonId ?: rewardTarget) == lessonId && rewardState?.evidenceAcknowledged == true ||
                rewardState?.phase == RewardedPhase.IDLE)) {
            state.refresh()
            if (rewardState?.settlementConfirmed == true) onRewardSettled()
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    DisposableEffect(state) { onDispose { presentationIntents.close(); state.close() } }
    LaunchedEffect(state, lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) state.onForeground()
    }
    LaunchedEffect(state, lifecycleState, state.refreshRevision) {
        if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED) || (state.data == null && state.error == null)) return@LaunchedEffect
        scheduleUnlockRefresh(state)
    }
    fun dismiss() { presentationIntents.close(); state.close(); onDismiss() }
    Dialog(onDismissRequest = ::dismiss) {
        AppOverlayTheme {
            Surface(color = UnlockBackground, shape = RoundedCornerShape(AppCornerRadius.cardLarge),
                border = BorderStroke(1.dp, Color(0xFF38343D)), modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(AppSpacing.large),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Text("Unlock this lesson", color = Color.White, style = AppTypography.headerTitle)
                    val current = state.data
                    if (current == null && state.error == null) CircularProgressIndicator(color = UnlockOrange)
                    state.error?.let { Text(it, color = Color.White); TextButton(onClick = { state.refresh() }) { Text("Retry") } }
                    if (current != null) {
                        if (state.error != null) Text("Showing last verified information; availability may have changed.", color = Color.Gray)
                        Text(current.lesson.title, color = Color.White, style = AppTypography.bodyPrimary)
                        run {
                            val kind = PassKind.LESSON
                            val option = current.options.getValue(kind)
                            val selected = state.selection == UnlockChoice.LESSON
                            val reason = disabledReason(option.preview.status)
                            UnlockOptionCard("Lesson Pass", "Unlock this lesson for ${kind.durationMillis / 3_600_000L} hours",
                                "${option.preview.status.earned} / ${kind.rewardsRequired} rewards · ${option.preview.status.remainingOpportunities} activations remaining" +
                                    (reason?.let { "\n$it" } ?: ""), selected, state.error == null && !state.busy && reason == null && !current.premium) {
                                state.select(UnlockChoice.LESSON)
                            }
                        }
                        val deferredOption = current.options.getValue(PassKind.LESSON)
                        if (deferredOption.preview.deferredRewards > 0) {
                            Text("${deferredOption.preview.deferredRewards} earned reward(s) are waiting for this lesson. A conflicting unlock or reward session may need to be resolved.", color = Color.LightGray)
                            TextButton(enabled = state.error == null && !state.busy && !settlingDeferred && !rewardBusy,
                                onClick = { deferredPreview = deferredOption.preview }) { Text("Review earned rewards") }
                        }
                        UnlockOptionCard("Premium Lifetime", "All lessons. All visualizers. No ads.",
                            if (current.premium) "Already included in Premium." else "One-time purchase",
                            state.selection == UnlockChoice.PREMIUM, state.error == null && !state.busy && !current.premium) { state.select(UnlockChoice.PREMIUM) }
                        val option = if (state.selection == UnlockChoice.LESSON) current.options[PassKind.LESSON] else null
                        if (state.busy && state.selection == UnlockChoice.LESSON) {
                            Text("Checking availability...", color = Color.White)
                            if (state.checkingRewardAvailability) {
                                TextButton(onClick = { state.cancelRewardAvailabilityCheck() }) { Text("Cancel") }
                            }
                        }
                        if (rewardTarget == lessonId && rewardState?.phase == RewardedPhase.PRESENTING) {
                            Text("Advertisement in progress.", color = Color.White)
                        }
                        if (rewardTarget == lessonId && rewardState?.phase in setOf(RewardedPhase.PERSISTING, RewardedPhase.AWAITING_REWARD)) {
                            Text("Checking reward progress...", color = Color.White)
                        }
                        if (rewardTarget == lessonId && rewardState?.phase in setOf(RewardedPhase.CHECKING, RewardedPhase.LOADING, RewardedPhase.READY, RewardedPhase.AUTHORIZING, RewardedPhase.RECONCILING)) {
                            Text("Loading advertisement...", color = Color.White)
                            TextButton(onClick = { presentationIntents.cancel() }) { Text("Cancel") }
                        }
                        if (rewardTarget == lessonId && rewardState?.phase == RewardedPhase.BLOCKED && rewardState.reason != null) {
                            Text(rewardBlockedMessage(rewardState.reason), color = Color.LightGray)
                        }
                        if (rewardTarget == lessonId && rewardState?.phase == RewardedPhase.RECOVERY_REQUIRED) {
                            Text("Reward recovery is pending. Your progress remains protected.", color = Color.LightGray)
                            TextButton(onClick = { rewarded?.recover() }) { Text("Retry recovery") }
                        }
                        Button(onClick = { state.selection?.let { state.continueChoice(it) } },
                            enabled = state.error == null && !state.busy && !settlingDeferred && !current.premium &&
                                (state.selection == UnlockChoice.PREMIUM || (!rewardBusy && option?.let { disabledReason(it.preview.status) == null } == true)),
                            modifier = Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum),
                            colors = ButtonDefaults.buttonColors(containerColor = UnlockOrange, contentColor = UnlockBackground)) {
                            Text(when {
                                state.selection == UnlockChoice.PREMIUM -> "Explore Premium"
                                option == null -> "Unavailable"
                                option.preview.conflictingProgress.isNotEmpty() -> unlockAction(option)
                                option.preview.status.eligibility == AcquisitionEligibility.READY_TO_ACTIVATE -> "Activate pass"
                                rewarded != null -> "Watch Rewarded ad"
                                else -> unlockAction(option)
                            })
                        }
                    }
                    TextButton(onClick = ::dismiss, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = AppTouchTarget.minimum)) { Text("Not now", color = Color.White) }
                }
            }
        }
    }
    deferredPreview?.let { preview ->
        AppOverlayAlertDialog(destructiveConfirm = preview.conflictingProgress.isNotEmpty(), onDismissRequest = { if (!settlingDeferred) deferredPreview = null },
            title = { Text("Settle earned rewards?") },
            text = { Column {
                Text("Add ${preview.deferredRewards} earned reward(s) to this lesson without watching another ad.")
                preview.conflictingProgress.forEach { (id, count) -> Text("Switching will discard $count partial reward(s) for ${deferredTitles[id] ?: "Unavailable lesson"}.") }
                if (preview.protectedTargets.isNotEmpty()) Text("Fully earned progress is protected and cannot be discarded.")
            } },
            confirmButton = { TextButton(enabled = !settlingDeferred && !rewardBusy && preview.protectedTargets.isEmpty(), onClick = {
                settlingDeferred = true
                scope.launch {
                    try {
                        val result = repository.settleDeferredReward(PassTarget(PassKind.LESSON, lessonId),
                            preview.conflictingProgress, preview.rewardEventCount, preview.deferredRewards)
                        deferredPreview = null
                        if (result == PendingSelectionResult.SELECTED) {
                            deferredNotice = "Earned rewards were processed."
                        } else deferredNotice = "Rewards remain saved. Refresh and review the current unlock before retrying."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { deferredPreview = null; deferredNotice = "Could not confirm settlement. Review your current progress." }
                    finally { settlingDeferred = false; state.refresh(); onRewardSettled() }
                }
            }) { Text("Confirm") } },
            dismissButton = { TextButton(enabled = !settlingDeferred, onClick = { deferredPreview = null }) { Text("Cancel") } })
    }
    deferredNotice?.let { message -> AppOverlayAlertDialog(onDismissRequest = { deferredNotice = null },
        title = { Text("Earned rewards") }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { deferredNotice = null }) { Text("Close") } }) }

    state.conflict?.let { option ->
        AppOverlayAlertDialog(destructiveConfirm = true, onDismissRequest = { state.clearConflict() }, title = { Text("Switch pending unlock?") },
            text = { Column { option.preview.conflictingProgress.forEach { (id, earned) ->
                Text("${state.conflictTitles[id] ?: "Unavailable lesson"}: $earned / ${option.target.kind.rewardsRequired} rewards")
            }; Text("New target: ${state.data?.lesson?.title} · ${option.preview.status.earned} / ${option.target.kind.rewardsRequired} rewards")
                Text("Switching discards the partial progress shown above. You can request an ad separately after switching.")
                if (option.preview.protectedTargets.isNotEmpty()) Text("Fully earned rewards are protected.") } },
            confirmButton = { TextButton(enabled = !state.busy && !rewardBusy && option.preview.protectedTargets.isEmpty(), onClick = { state.confirmConflict() }) { Text("Confirm switch") } },
            dismissButton = { TextButton(onClick = { state.clearConflict() }) { Text("Keep current progress") } })
    }

    state.notice?.let { message -> AppOverlayAlertDialog(onDismissRequest = { state.clearNotice() }, title = { Text("Unavailable") }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { state.clearNotice() }) { Text("Close") } }) }
}

@Composable
private fun UnlockOptionCard(title: String, subtitle: String, detail: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Surface(color = UnlockCard, shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(if (selected && enabled) 2.dp else 1.dp, if (selected && enabled) UnlockOrange else Color(0xFF38343D)),
        modifier = Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum)
            .semantics { contentDescription = "$title. $subtitle. $detail" }.clickable(enabled = enabled, onClick = onClick)) {
        Column(Modifier.padding(AppCardPadding.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
            Text(title, color = if (enabled) Color.White else Color.Gray, style = AppTypography.cardTitle)
            Text(subtitle, color = if (enabled) Color.White else Color.Gray, style = AppTypography.bodySecondary)
            Text(detail, color = if (enabled) UnlockPass else Color.Gray, style = AppTypography.caption)
        }
    }
}
