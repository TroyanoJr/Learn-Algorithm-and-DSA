package com.example.learndsandalgorithm.presentation.navigation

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
import kotlinx.coroutines.CancellationException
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
internal enum class UnlockChoice { LESSON, TOPIC, PREMIUM }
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
        UnlockChoice.TOPIC -> !data.premium && disabledReason(data.options.getValue(PassKind.TOPIC).preview.status) == null
    }
    if (previous != null && available(previous)) return previous
    val choices = listOf(UnlockChoice.LESSON, UnlockChoice.TOPIC)
    fun option(choice: UnlockChoice) = data.options.getValue(
        if (choice == UnlockChoice.LESSON) PassKind.LESSON else PassKind.TOPIC)
    return choices.firstOrNull { available(it) && option(it).preview.matchesPendingTarget }
        ?: choices.firstOrNull { choice ->
        val kind = if (choice == UnlockChoice.LESSON) PassKind.LESSON else PassKind.TOPIC
        available(choice) && data.options.getValue(kind).preview.status.earned > 0
    } ?: choices.firstOrNull(::available) ?: UnlockChoice.PREMIUM.takeIf(::available)
}

internal suspend fun loadUnlockData(id: String, content: ContentRepository, repository: MonetizationRepository,
    access: LessonAccessService): UnlockData {
    val lesson = content.getLessonById(id) ?: error("Lesson unavailable")
    val topics = content.getTopics()
    val topic = topics.singleOrNull { it.id == lesson.topicId } ?: error("Topic unavailable")
    require(lesson.id == id && content.getLessonsByTopic(topic.id).any { it == lesson })
    require(lesson.id !in FreeLessonCatalog.lessonIds) { "This lesson is permanently free" }
    val targets = PassKind.entries.map { kind ->
        PassTarget(kind, if (kind == PassKind.LESSON) lesson.id else topic.id)
    }
    val snapshot = repository.unlockSnapshot(targets)
    val lessons = topics.flatMap { content.getLessonsByTopic(it.id).filter { lesson -> lesson.topicId == it.id } }
    val view = buildAccessPresentation(topics, lessons, snapshot.entitlement, access.enforcementEnabled)
    val options = targets.associate { it.kind to UnlockOption(it, snapshot.previews.getValue(it)) }
    return UnlockData(lesson, topic, view.premium, options, view.passes, view.evaluatedAtMillis, view)

}

internal enum class ContinuationOutcome { PREMIUM, UNAVAILABLE, OVERLAP, CONFLICT, DEFERRED }

internal fun continuationOutcome(data: UnlockData, choice: UnlockChoice,
    overlap: AccessPassInfo?, confirmedPass: AccessPassInfo?): ContinuationOutcome {
    if (choice == UnlockChoice.PREMIUM)
        return if (data.premium) ContinuationOutcome.UNAVAILABLE else ContinuationOutcome.PREMIUM
    val kind = if (choice == UnlockChoice.LESSON) PassKind.LESSON else PassKind.TOPIC
    val option = data.options.getValue(kind)
    return when {
        data.premium || disabledReason(option.preview.status) != null -> ContinuationOutcome.UNAVAILABLE
        overlap != null && overlap != confirmedPass -> ContinuationOutcome.OVERLAP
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
    fun close() { closed = true; generation++; job?.cancel() }
}

/** Owns the modal's read-only presentation and coordinates every asynchronous request. */
internal class UnlockModalState(
    scope: CoroutineScope,
    private val load: suspend () -> UnlockData,
    private val findOverlap: suspend (UnlockData, UnlockChoice, AccessPassInfo?) -> AccessPassInfo?,
    private val resolveTitles: suspend (UnlockOption) -> Map<String, String>,
    private val now: () -> Long,
    private val onPremium: () -> Unit
) {
    private val requests = UnlockRequests(scope)
    var data by mutableStateOf<UnlockData?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var selection by mutableStateOf<UnlockChoice?>(null); private set
    private var explicitSelection: UnlockChoice? = null
    private var lastExpiredPasses: Set<Triple<PassKind, String, Long>> = emptySet()
    var busy by mutableStateOf(false); private set
    var refreshRevision by mutableIntStateOf(0); private set
    var conflict by mutableStateOf<UnlockOption?>(null); private set
    var conflictTitles by mutableStateOf<Map<String, String>>(emptyMap()); private set
    var overlap by mutableStateOf<Pair<UnlockOption, AccessPassInfo>?>(null); private set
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
        overlap = null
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
                    overlap = null
                    conflict = null
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (requests.isCurrent(this)) verificationFailed() }
        }
    }

    fun continueChoice(choice: UnlockChoice, confirmedPass: AccessPassInfo? = null): Job? {
        if (busy || error != null || data == null) return null
        busy = true
        return requests.start {
            try {
                val fresh = load()
                if (!requests.isCurrent(this)) return@start
                applyData(fresh)
                if (choice == UnlockChoice.PREMIUM) {
                    if (continuationOutcome(fresh, choice, null, null) == ContinuationOutcome.PREMIUM) onPremium()
                    else notice = "Already included in Premium."
                } else {
                    val kind = if (choice == UnlockChoice.LESSON) PassKind.LESSON else PassKind.TOPIC
                    val current = fresh.options.getValue(kind)
                    if (continuationOutcome(fresh, choice, null, null) == ContinuationOutcome.UNAVAILABLE) {
                        notice = disabledReason(current.preview.status) ?: "Already included in Premium."
                    } else {
                        val existing = findOverlap(fresh, choice, confirmedPass)
                        if (!requests.isCurrent(this)) return@start
                        when (continuationOutcome(fresh, choice, existing, confirmedPass)) {
                            ContinuationOutcome.OVERLAP -> overlap = current to requireNotNull(existing)
                            ContinuationOutcome.CONFLICT -> {
                                val titles = resolveTitles(current)
                                if (!requests.isCurrent(this)) return@start
                                conflictTitles = titles
                                conflict = current
                            }
                            else -> notice = "Reward Progress is not available yet. Your progress has not changed."
                        }
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (requests.isCurrent(this)) verificationFailed() }
            finally {
                if (requests.isCurrent(this)) {
                    busy = false
                    // A timer may have fired while continuation held the request slot.
                    refreshRevision++
                }
            }
        }.also { if (it == null) busy = false }
    }

    fun clearOverlap() { overlap = null }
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
    access: LessonAccessService, onDismiss: () -> Unit, onPremium: () -> Unit) {
    val scope = rememberCoroutineScope()
    val latestPremium by rememberUpdatedState(onPremium)
    val state = remember(lessonId, content, repository, access) {
        UnlockModalState(scope,
            load = { loadUnlockData(lessonId, content, repository, access) },
            findOverlap = { fresh, choice, confirmed ->
                val overlapping = fresh.passes.filter { pass ->
                    pass.expiresAtMillis > access.currentTimeMillis() &&
                        ((choice == UnlockChoice.LESSON && pass.kind == PassKind.TOPIC && pass.targetId == fresh.topic.id) ||
                         (choice == UnlockChoice.TOPIC && pass.kind == PassKind.LESSON &&
                            content.getLessonById(pass.targetId)?.topicId == fresh.topic.id))
                }
                overlapping.firstOrNull { it != confirmed } ?: overlapping.firstOrNull()
            },
            resolveTitles = { option ->
                option.preview.conflictingProgress.keys.associateWith { id ->
                    if (option.target.kind == PassKind.LESSON) content.getLessonById(id)?.title ?: id
                    else content.getTopics().firstOrNull { it.id == id }?.title ?: id
                }
            },
            now = access::currentTimeMillis,
            onPremium = { latestPremium() })
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    DisposableEffect(state) { onDispose { state.close() } }
    LaunchedEffect(state, lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) state.onForeground()
    }
    LaunchedEffect(state, lifecycleState, state.refreshRevision) {
        if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED) || (state.data == null && state.error == null)) return@LaunchedEffect
        scheduleUnlockRefresh(state)
    }
    fun dismiss() { state.close(); onDismiss() }
    Dialog(onDismissRequest = ::dismiss) {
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
                    for (kind in PassKind.entries) {
                        val option = current.options.getValue(kind)
                        val selected = state.selection == if (kind == PassKind.LESSON) UnlockChoice.LESSON else UnlockChoice.TOPIC
                        val reason = disabledReason(option.preview.status)
                        UnlockOptionCard(if (kind == PassKind.LESSON) "Lesson Pass" else "Topic Pass",
                            if (kind == PassKind.LESSON) "Unlock this lesson for 24 hours" else "Unlock all ${current.topic.title} lessons for 24 hours",
                            "${option.preview.status.earned} / ${kind.rewardsRequired} rewards · ${option.preview.status.remainingOpportunities} activations remaining" +
                                (reason?.let { "\n$it" } ?: ""), selected, state.error == null && !state.busy && reason == null && !current.premium) {
                            state.select(if (kind == PassKind.LESSON) UnlockChoice.LESSON else UnlockChoice.TOPIC)
                        }
                    }
                    UnlockOptionCard("Premium Lifetime", "All lessons. All visualizers. No ads.",
                        if (current.premium) "Already included in Premium." else "One-time purchase",
                        state.selection == UnlockChoice.PREMIUM, state.error == null && !state.busy && !current.premium) { state.select(UnlockChoice.PREMIUM) }
                    val option = when (state.selection) { UnlockChoice.LESSON -> current.options[PassKind.LESSON]; UnlockChoice.TOPIC -> current.options[PassKind.TOPIC]; else -> null }
                    Button(onClick = { state.selection?.let { state.continueChoice(it) } },
                        enabled = state.error == null && !state.busy && !current.premium && (state.selection == UnlockChoice.PREMIUM || option?.let { disabledReason(it.preview.status) == null } == true),
                        modifier = Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum),
                        colors = ButtonDefaults.buttonColors(containerColor = UnlockOrange, contentColor = UnlockBackground)) {
                        Text(if (state.selection == UnlockChoice.PREMIUM) "Explore Premium" else option?.let(::unlockAction) ?: "Unavailable")
                    }
                }
                TextButton(onClick = ::dismiss, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = AppTouchTarget.minimum)) { Text("Not now", color = Color.White) }
            }
        }
    }
    state.overlap?.let { (option, pass) ->
        AlertDialog(onDismissRequest = { state.clearOverlap() }, title = { Text("You already have access") },
            text = { Text("${if (pass.kind == PassKind.LESSON) "Lesson Pass" else "Topic Pass"} · ${formatRemainingTime(pass.expiresAtMillis, access.currentTimeMillis())} remaining. The new ${if (option.target.kind == PassKind.LESSON) "Lesson" else "Topic"} Pass requires its own rewards. Both passes expire independently.") },
            confirmButton = { TextButton(onClick = { state.clearOverlap(); state.continueChoice(if (option.target.kind == PassKind.LESSON) UnlockChoice.LESSON else UnlockChoice.TOPIC, pass) }) { Text("Continue with ${if (option.target.kind == PassKind.LESSON) "Lesson" else "Topic"} Pass") } },
            dismissButton = { TextButton(onClick = { state.clearOverlap() }) { Text("Cancel") } })
    }
    state.conflict?.let { option ->
        AlertDialog(onDismissRequest = { state.clearConflict() }, title = { Text("Switch pending unlock?") },
            text = { Column { option.preview.conflictingProgress.forEach { (id, earned) ->
                Text("${state.conflictTitles[id] ?: id}: $earned / ${option.target.kind.rewardsRequired} rewards")
            }; Text("New target: ${if (option.target.kind == PassKind.LESSON) state.data?.lesson?.title else state.data?.topic?.title} · ${option.preview.status.earned} / ${option.target.kind.rewardsRequired} rewards")
                Text("Switching pending unlocks is not available yet. Your progress remains unchanged.")
                if (option.preview.protectedTargets.isNotEmpty()) Text("Fully earned rewards are protected.") } },
            confirmButton = { TextButton(onClick = { state.clearConflict() }) { Text("Keep current progress") } })
    }

    state.notice?.let { message -> AlertDialog(onDismissRequest = { state.clearNotice() }, title = { Text("Unavailable") }, text = { Text(message) },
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
