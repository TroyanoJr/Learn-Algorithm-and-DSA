package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.presentation.theme.AppOverlayAlertDialog

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.LearnRewardedAcquisition
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.access.formatRemainingTime
import com.example.learndsandalgorithm.presentation.access.accessRefreshDelay
import com.example.learndsandalgorithm.presentation.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PassPurple = Color(0xFFA78BFA)
private val PassOrange = Color(0xFFFA6E13)
private val PassBackground = Color(0xFF111115)

internal data class MyPending(val target: PassTarget, val title: String, val preview: PendingTargetPreview, val deferred: Int = 0)
internal data class MyPassesData(val premium: Boolean?, val evaluatedAt: Long,
    val storageAvailable: Boolean, val passes: List<AccessPassInfo>, val pending: List<MyPending>,
    val lessonRemaining: Int?)

/** Resolves stored IDs through the canonical catalog without changing the underlying record. */
internal suspend fun loadMyPasses(content: ContentRepository, repository: MonetizationRepository): MyPassesData {
    val raw = repository.myPassesSnapshot()
    val stored = raw.stored ?: return MyPassesData(raw.premium, raw.evaluatedAtMillis, false, emptyList(), emptyList(), null)
    val topics = content.getTopics().groupBy { it.id }.filterValues { it.size == 1 }.mapValues { it.value.single() }
    val lessons = topics.values.flatMap { topic ->
        content.getLessonsByTopic(topic.id).filter { it.topicId == topic.id }
    }.groupBy { it.id }.filterValues { it.size == 1 }.mapValues { it.value.single() }
    val validLessons = mutableMapOf<String, Lesson>()
    for ((id, lesson) in lessons) {
        if (id !in FreeLessonCatalog.lessonIds && content.getLessonById(id) == lesson) validLessons[id] = lesson
    }
    val passes = stored.lessonPasses.mapNotNull { (id, end) ->
        validLessons[id]?.let { AccessPassInfo(PassKind.LESSON, id, it.title, end) }
    }
    val pending = stored.lessonPending.mapNotNull { (id, preview) ->
        validLessons[id]?.let { MyPending(PassTarget(PassKind.LESSON, id), it.title, preview, stored.deferredRewards[id] ?: 0) }
    }
    return MyPassesData(raw.premium, raw.evaluatedAtMillis, true, passes, pending,
        stored.lessonRemaining)
}

internal fun pendingDescription(pending: MyPending, verificationAvailable: Boolean = true): String {
    val earned = pending.preview.status.earned
    val progress = when {
        pending.deferred > 0 -> "Earned rewards awaiting settlement"
        earned >= pending.target.kind.rewardsRequired -> "Fully earned; rewards protected"
        earned > 0 -> "Partial progress"
        pending.preview.matchesPendingTarget -> "Selected; no rewards earned"
        else -> "No rewards earned"
    }
    val availability = when {
        !verificationAvailable -> "Activation availability unverified"
        pending.preview.status.eligibility == AcquisitionEligibility.READY_TO_ACTIVATE -> "Eligible for activation"
        else -> disabledReason(pending.preview.status) ?: "Activation is not yet available"
    }
    return "$progress · $availability"
}

internal enum class MyPassAction { OPEN_LESSON, VIEW_LESSON_UNLOCK, PREMIUM }
internal fun validMyPassAction(data: MyPassesData, action: MyPassAction, target: PassTarget?, now: Long): Boolean {
    if (action == MyPassAction.PREMIUM) return data.premium == false
    if (!data.storageAvailable || target == null) return false
    return when (action) {
        MyPassAction.OPEN_LESSON -> data.passes.any {
            it.kind == target.kind && it.targetId == target.id && it.expiresAtMillis > now
        }
        MyPassAction.VIEW_LESSON_UNLOCK -> data.premium != null && data.pending.any {
            it.target == target
        }
        MyPassAction.PREMIUM -> false
    }
}

internal class MyPassesState(private val scope: CoroutineScope, private val load: suspend () -> MyPassesData,
    private val now: () -> Long) {
    var data by mutableStateOf<MyPassesData?>(null); private set
    var error by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var message by mutableStateOf<String?>(null); private set
    var revision by mutableIntStateOf(0); private set
    private var generation = 0L
    private var job: Job? = null
    private var closed = false
    private var lastExpired = emptySet<Triple<PassKind, String, Long>>()
    fun close() { closed = true; generation++; job?.cancel() }
    fun clearMessage() { message = null }
    fun refresh(): Job? = request(null, null, {})
    fun act(action: MyPassAction, target: PassTarget?, callback: (MyPassesData) -> Unit): Job? {
        if (busy || error || data == null) return null
        busy = true
        return request(action, target, callback).also { if (it == null) busy = false }
    }
    private fun request(action: MyPassAction?, target: PassTarget?, callback: (MyPassesData) -> Unit): Job? {
        if (closed || (action == null && busy)) return null
        val token = ++generation
        job?.cancel()
        refreshing = true
        job = scope.launch {
            try {
                val fresh = load()
                if (closed || token != generation) return@launch
                val previous = data
                data = if (!fresh.storageAvailable && previous?.lessonRemaining != null)
                    fresh.copy(passes = previous.passes, pending = previous.pending,
                        lessonRemaining = previous.lessonRemaining)
                    else fresh
                error = false
                revision++
                if (action != null) {
                    if (validMyPassAction(fresh, action, target, now())) callback(fresh)
                    else message = "This option is no longer available or could not be verified."
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (!closed && token == generation) { error = true; revision++ } }
            finally {
                if (!closed && token == generation) {
                    refreshing = false
                    if (action != null) { busy = false; revision++ }
                }
            }
        }
        return job
    }
    fun nextDelay(): Long {
        val current = data ?: return 60_000L
        val time = now()
        val expired = current.passes.filter { it.expiresAtMillis > current.evaluatedAt && it.expiresAtMillis <= time }
            .map { Triple(it.kind, it.targetId, it.expiresAtMillis) }.toSet()
        if (expired.isNotEmpty()) return if (expired == lastExpired) 60_000L else 1L
        lastExpired = emptySet()
        return accessRefreshDelay(current.passes.filter { it.expiresAtMillis > time }, time)
    }
    fun timer(): Job? {
        if (busy) return null
        val current = data
        val time = now()
        lastExpired = if (current == null) emptySet() else current.passes
            .filter { it.expiresAtMillis > current.evaluatedAt && it.expiresAtMillis <= time }
            .map { Triple(it.kind, it.targetId, it.expiresAtMillis) }.toSet()
        return refresh()
    }
}

@Composable
internal fun MyPassesScreen(content: ContentRepository, repository: MonetizationRepository, access: LessonAccessService,
    onBack: () -> Unit, onLesson: (String) -> Unit, onPremium: () -> Unit,
    lessonRequestPending: Boolean = false,
    entitlementObservation: StateFlow<CommercialEntitlement>? = null, onRewardSettled: () -> Unit = {},
    rewarded: LearnRewardedAcquisition? = null) {
    val scope = rememberCoroutineScope()
    val state = remember(content, repository) { MyPassesState(scope, { loadMyPasses(content, repository) }, repository::currentTimeMillis) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    val observed = entitlementObservation?.collectAsState()?.value
    val rewardState = rewarded?.state?.collectAsState()?.value
    LaunchedEffect(rewardState?.ids, rewardState?.phase, rewardState?.evidenceAcknowledged, rewardState?.settlementConfirmed, rewardState?.rewardRevision, state.busy) {
        if (rewardState?.rewardRevision != null || rewardState?.evidenceAcknowledged == true || rewardState?.phase == com.example.learndsandalgorithm.core.advertising.RewardedPhase.IDLE) {
            state.refresh()
            if (rewardState?.settlementConfirmed == true) onRewardSettled()
        }
    }
    var lessonUnlock by remember { mutableStateOf<String?>(null) }
    var deferredChoice by remember { mutableStateOf<MyPending?>(null) }
    var resolvingDeferred by remember { mutableStateOf(false) }
    var deferredTitles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(deferredChoice) {
        deferredTitles = deferredChoice?.preview?.conflictingProgress?.keys?.associateWith { id ->
            content.getLessonById(id)?.takeIf { it.id == id }?.title ?: "Unavailable lesson"
        } ?: emptyMap()
    }
    var deferredMessage by remember { mutableStateOf<String?>(null) }
    DisposableEffect(state) { onDispose { state.close() } }
    LaunchedEffect(state, lifecycleState, observed, state.busy) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !state.busy) state.refresh()
    }
    LaunchedEffect(state, lifecycleState, state.revision) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && (state.data != null || state.error)) {
            delay(state.nextDelay()); state.timer()
        }
    }
    fun back() { state.close(); onBack() }
    val data = state.data?.let { snapshot ->
        if (observed == null) snapshot else snapshot.copy(premium = when (observed) {
            CommercialEntitlement.VERIFIED_PREMIUM -> true
            CommercialEntitlement.VERIFIED_NON_PREMIUM -> false
            CommercialEntitlement.UNKNOWN -> null
        })
    }
    val rewardBusy = rewardState?.let {
        it.phase !in setOf(com.example.learndsandalgorithm.core.advertising.RewardedPhase.IDLE,
            com.example.learndsandalgorithm.core.advertising.RewardedPhase.BLOCKED,
            com.example.learndsandalgorithm.core.advertising.RewardedPhase.COMPLETED) ||
            it.presentationActive || it.sessionUnresolved || it.progressPending
    } == true
    val passAvailable = data != null && !state.error && data.storageAvailable && !state.busy && !lessonRequestPending && !resolvingDeferred
    val available = passAvailable && data?.premium != null
    Column(Modifier.fillMaxSize().background(PassBackground).verticalScroll(rememberScrollState())
        .padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        TextButton(onClick = ::back, modifier = Modifier.heightIn(min = AppTouchTarget.minimum)) { Text("‹ Back", color = PassOrange) }
        Text("My Passes", color = Color.White, style = AppTypography.headerTitle)
        Text("Review your temporary access and saved unlock progress.", color = Color.LightGray, style = AppTypography.bodySecondary)
        if (data == null && !state.error) CircularProgressIndicator(color = PassOrange)
        if (state.error || data?.premium == null && data != null || data?.storageAvailable == false) {
            if (state.error || data?.premium == null) Text("Premium verification unavailable.", color = Color.White)
            if (state.error || data?.storageAvailable == false) Text("Temporary pass information unavailable.", color = Color.White)
            if (data != null && (state.error || !data.storageAvailable)) Text("Displayed pass information may be unverified.", color = Color.LightGray)
            TextButton(onClick = { state.refresh() }) { Text("Retry", color = PassOrange) }
        }
        if (data != null) {
            if (data.lessonRemaining != null) {
                PassSection("Pass availability") {
                    Text("Lesson Pass: ${data.lessonRemaining} / 2 activations remaining${if (data.lessonRemaining == 0) " · Exhausted" else ""}", color = Color.White)
                    Text("Expiration does not restore an activation opportunity.", color = Color.LightGray, style = AppTypography.caption)
                }
                val now = repository.currentTimeMillis()
                val active = data.passes.filter { it.expiresAtMillis > now }
                val expired = data.passes.filter { it.expiresAtMillis <= now }
                PassSection("Active passes") {
                    if (active.isEmpty()) Text("No active passes.", color = Color.LightGray)
                    active.forEach { pass ->
                        val target = PassTarget(pass.kind, pass.targetId)
                        val remaining = (pass.expiresAtMillis - now).coerceAtLeast(0L)
                        Text("Lesson Pass · ${pass.title}", color = PassPurple)
                        Text("Active · ${formatRemainingTime(pass.expiresAtMillis, now)} remaining", color = Color.White)
                        LinearProgressIndicator(progress = { (remaining.toFloat() / pass.kind.durationMillis).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${pass.title}, ${formatRemainingTime(pass.expiresAtMillis, now)} remaining" },
                            color = PassPurple, trackColor = Color(0xFF38343D))
                        TextButton(enabled = passAvailable, onClick = {
                            state.act(MyPassAction.OPEN_LESSON, target) {
                                onLesson(target.id)
                            }
                        }) { Text("Open lesson") }
                    }
                }
                PassSection("Pending unlocks") {
                    if (data.pending.isEmpty()) Text("No pending unlocks.", color = Color.LightGray)
                    data.pending.forEach { pending ->
                        val earned = pending.preview.status.earned
                        Text("Lesson Pass · ${pending.title}", color = PassPurple)
                        if (pending.deferred > 0) {
                            Text("${pending.deferred} earned reward(s) are waiting for settlement. A conflicting unlock or reward session may need to be resolved.", color = Color.LightGray)
                            TextButton(enabled = available && !resolvingDeferred && !rewardBusy, onClick = {
                                state.act(MyPassAction.VIEW_LESSON_UNLOCK, pending.target) { fresh ->
                                    deferredChoice = fresh.pending.firstOrNull { it.target == pending.target && it.deferred > 0 }
                                }
                            }) { Text("Review earned rewards") }
                        }
                        val description = pendingDescription(pending,
                            !state.error && data.storageAvailable && data.premium != null && !state.refreshing)
                        Text("$earned / ${pending.target.kind.rewardsRequired} rewards · $description", color = Color.White)
                        LinearProgressIndicator(progress = { (earned.toFloat() / pending.target.kind.rewardsRequired).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${pending.title}, $earned of ${pending.target.kind.rewardsRequired} rewards" },
                            color = PassPurple, trackColor = Color(0xFF38343D))
                        TextButton(enabled = available, onClick = {
                            state.act(MyPassAction.VIEW_LESSON_UNLOCK, pending.target) { fresh ->
                                val latest = fresh.pending.first { it.target == pending.target }
                                lessonUnlock = latest.target.id
                            }
                        }) { Text("View unlock") }
                    }
                }
                PassSection("Expired passes") {
                    if (expired.isEmpty()) Text("No retained expired passes.", color = Color.LightGray)
                    expired.forEach { Text("Lesson Pass · ${it.title} · Expired", color = Color.LightGray) }
                }
            }
            PassSection("Premium") {
                when (data.premium) {
                    true -> Text("Premium Lifetime · Active", color = PassOrange)
                    false -> { Text("Explore lifetime access to all lessons and visualizers.", color = Color.White)
                        TextButton(enabled = !state.error && !state.busy && !lessonRequestPending, onClick = { state.act(MyPassAction.PREMIUM, null) { onPremium() } }) { Text("Explore Premium") } }
                    null -> Text("Premium status unavailable.", color = Color.LightGray)
                }
            }
        }
    }
    deferredChoice?.let { pending ->
        AppOverlayAlertDialog(destructiveConfirm = pending.preview.conflictingProgress.isNotEmpty(), onDismissRequest = { if (!resolvingDeferred) deferredChoice = null },
            title = { Text("Settle earned rewards?") },
            text = { Column {
                Text("Add ${pending.deferred} earned reward(s) to ${pending.title}; no advertisement is needed.")
                pending.preview.conflictingProgress.forEach { (id, count) ->
                    Text("Switching will discard $count partial reward(s) for ${deferredTitles[id] ?: "Unavailable lesson"}.")
                }
                if (pending.preview.protectedTargets.isNotEmpty()) Text("Fully earned progress is protected and cannot be discarded.")
            } },
            confirmButton = { TextButton(enabled = !resolvingDeferred && !rewardBusy && pending.preview.protectedTargets.isEmpty(), onClick = {
                resolvingDeferred = true
                scope.launch {
                    try {
                        val result = repository.settleDeferredReward(pending.target, pending.preview.conflictingProgress, pending.preview.rewardEventCount, pending.deferred)
                        deferredChoice = null
                        deferredMessage = if (result == PendingSelectionResult.SELECTED) "Earned rewards were processed. Review your updated progress." else "Rewards remain saved. Refresh and try again when the conflicting unlock or active session is resolved."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { deferredChoice = null; deferredMessage = "Could not confirm settlement. Review your current progress." }
                    finally { resolvingDeferred = false; state.refresh(); onRewardSettled() }
                }
            }) { Text("Confirm") } },
            dismissButton = { TextButton(enabled = !resolvingDeferred, onClick = { deferredChoice = null }) { Text("Cancel") } })
    }
    deferredMessage?.let { message -> AppOverlayAlertDialog(onDismissRequest = { deferredMessage = null }, title = { Text("Earned rewards") },
        text = { Text(message) }, confirmButton = { TextButton(onClick = { deferredMessage = null }) { Text("Close") } }) }
    state.message?.let { message -> AppOverlayAlertDialog(onDismissRequest = { state.clearMessage() },
        title = { Text("Unavailable") }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { state.clearMessage() }) { Text("Close") } }) }
    lessonUnlock?.let { id -> UnlockModal(id, content, repository, access, onDismiss = { lessonUnlock = null },
        onPremium = { lessonUnlock = null; onPremium() }, rewarded = rewarded, onRewardSettled = { onRewardSettled(); state.refresh() }) }
}

@Composable private fun PassSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = Color.White, style = AppTypography.sectionTitle)
    Surface(color = Color(0xFF1A1A22), shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, Color(0xFF38343D)), modifier = Modifier.fillMaxWidth().semantics { contentDescription = title }) {
        Column(Modifier.padding(AppCardPadding.standard), verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall), content = content)
    }
}
