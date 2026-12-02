package com.example.learndsandalgorithm.presentation.navigation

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

internal data class MyPending(val target: PassTarget, val title: String, val preview: PendingTargetPreview)
internal data class MyPassesData(val premium: Boolean?, val evaluatedAt: Long,
    val storageAvailable: Boolean, val passes: List<AccessPassInfo>, val pending: List<MyPending>,
    val lessonRemaining: Int?, val topicRemaining: Int?)

/** Resolves stored IDs through the canonical catalog without changing the underlying record. */
internal suspend fun loadMyPasses(content: ContentRepository, repository: MonetizationRepository): MyPassesData {
    val raw = repository.myPassesSnapshot()
    val stored = raw.stored ?: return MyPassesData(raw.premium, raw.evaluatedAtMillis, false, emptyList(), emptyList(), null, null)
    val topics = content.getTopics().groupBy { it.id }.filterValues { it.size == 1 }.mapValues { it.value.single() }
    val lessons = topics.values.flatMap { topic ->
        content.getLessonsByTopic(topic.id).filter { it.topicId == topic.id }
    }.groupBy { it.id }.filterValues { it.size == 1 }.mapValues { it.value.single() }
    val validLessons = mutableMapOf<String, Lesson>()
    for ((id, lesson) in lessons) {
        if (id !in FreeLessonCatalog.lessonIds && content.getLessonById(id) == lesson) validLessons[id] = lesson
    }
    val validTopics = validLessons.values.map { it.topicId }.toSet()
    val passes = stored.lessonPasses.mapNotNull { (id, end) ->
        validLessons[id]?.let { AccessPassInfo(PassKind.LESSON, id, it.title, end) }
    } + stored.topicPasses.mapNotNull { (id, end) ->
        topics[id]?.takeIf { id in validTopics }?.let { AccessPassInfo(PassKind.TOPIC, id, it.title, end) }
    }
    val pending = stored.lessonPending.mapNotNull { (id, preview) ->
        validLessons[id]?.let { MyPending(PassTarget(PassKind.LESSON, id), it.title, preview) }
    } + stored.topicPending.mapNotNull { (id, preview) ->
        topics[id]?.takeIf { id in validTopics }?.let { MyPending(PassTarget(PassKind.TOPIC, id), it.title, preview) }
    }
    return MyPassesData(raw.premium, raw.evaluatedAtMillis, true, passes, pending,
        stored.lessonRemaining, stored.topicRemaining)
}

internal fun pendingDescription(pending: MyPending, verificationAvailable: Boolean = true): String {
    val earned = pending.preview.status.earned
    val progress = when {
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

internal data class PendingTopicDetail(val title: String, val message: String)
internal fun pendingTopicDetail(target: PassTarget, data: MyPassesData?, unavailable: Boolean, now: Long): PendingTopicDetail {
    if (target.kind != PassKind.TOPIC || unavailable || data == null || !data.storageAvailable || data.premium == null)
        return PendingTopicDetail("Topic unlock", "Unlock information is unavailable. Your saved progress has not changed.")
    if (data.passes.any { it.expiresAtMillis > data.evaluatedAt && it.expiresAtMillis <= now })
        return PendingTopicDetail("Topic unlock", "Unlock information is unavailable while access is refreshed. Your saved progress has not changed.")
    val pending = data.pending.singleOrNull { it.target == target }
        ?: return PendingTopicDetail("Topic unlock", "This pending unlock is no longer available. Your saved progress has not been changed here.")
    return PendingTopicDetail(pending.title,
        "${pending.preview.status.earned} / ${target.kind.rewardsRequired} rewards · ${pendingDescription(pending)}. Reward Progress is not available yet; your saved progress remains unchanged.")
}

internal enum class MyPassAction { OPEN_LESSON, OPEN_TOPIC, VIEW_LESSON_UNLOCK, VIEW_TOPIC_UNLOCK, PREMIUM }
internal fun validMyPassAction(data: MyPassesData, action: MyPassAction, target: PassTarget?, now: Long): Boolean {
    if (action == MyPassAction.PREMIUM) return data.premium == false
    if (data.premium == null || !data.storageAvailable || target == null) return false
    return when (action) {
        MyPassAction.OPEN_LESSON, MyPassAction.OPEN_TOPIC -> data.passes.any {
            it.kind == target.kind && it.targetId == target.id && it.expiresAtMillis > now &&
                ((action == MyPassAction.OPEN_LESSON && it.kind == PassKind.LESSON) ||
                 (action == MyPassAction.OPEN_TOPIC && it.kind == PassKind.TOPIC))
        }
        MyPassAction.VIEW_LESSON_UNLOCK, MyPassAction.VIEW_TOPIC_UNLOCK -> data.pending.any {
            it.target == target && ((action == MyPassAction.VIEW_LESSON_UNLOCK && target.kind == PassKind.LESSON) ||
                (action == MyPassAction.VIEW_TOPIC_UNLOCK && target.kind == PassKind.TOPIC))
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
                        lessonRemaining = previous.lessonRemaining, topicRemaining = previous.topicRemaining)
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
    onBack: () -> Unit, onLesson: (String) -> Unit, onTopic: (String, String) -> Unit, onPremium: () -> Unit,
    lessonRequestPending: Boolean = false) {
    val scope = rememberCoroutineScope()
    val state = remember(content, repository) { MyPassesState(scope, { loadMyPasses(content, repository) }, repository::currentTimeMillis) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    var lessonUnlock by remember { mutableStateOf<String?>(null) }
    var topicDetail by remember { mutableStateOf<PassTarget?>(null) }
    DisposableEffect(state) { onDispose { state.close() } }
    LaunchedEffect(state, lifecycleState) { if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) state.refresh() }
    LaunchedEffect(state, lifecycleState, state.revision) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && (state.data != null || state.error)) {
            delay(state.nextDelay()); state.timer()
        }
    }
    fun back() { state.close(); onBack() }
    val data = state.data
    val available = data != null && !state.error && data.storageAvailable && data.premium != null && !state.busy && !lessonRequestPending
    Column(Modifier.fillMaxSize().background(PassBackground).verticalScroll(rememberScrollState())
        .padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        TextButton(onClick = ::back, modifier = Modifier.heightIn(min = AppTouchTarget.minimum)) { Text("‹ Back", color = PassOrange) }
        Text("My Passes", color = Color.White, style = AppTypography.headerTitle)
        Text("Review your temporary access and saved unlock progress.", color = Color.LightGray, style = AppTypography.bodySecondary)
        if (data == null && !state.error) CircularProgressIndicator(color = PassOrange)
        if (state.error || data?.premium == null && data != null || data?.storageAvailable == false) {
            if (state.error || data?.premium == null) Text("Premium verification unavailable.", color = Color.White)
            if (state.error || data?.storageAvailable == false) Text("Temporary pass information unavailable.", color = Color.White)
            if (data != null) Text("Displayed information may be unverified.", color = Color.LightGray)
            TextButton(onClick = { state.refresh() }) { Text("Retry", color = PassOrange) }
        }
        if (data != null) {
            if (data.lessonRemaining != null) {
                PassSection("Pass availability") {
                    Text("Lesson Pass: ${data.lessonRemaining} / 2 activations remaining${if (data.lessonRemaining == 0) " · Exhausted" else ""}", color = Color.White)
                    Text("Topic Pass: ${data.topicRemaining} / 1 activations remaining${if (data.topicRemaining == 0) " · Exhausted" else ""}", color = Color.White)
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
                        Text("${passKindName(pass.kind)} · ${pass.title}", color = PassPurple)
                        Text("Active · ${formatRemainingTime(pass.expiresAtMillis, now)} remaining", color = Color.White)
                        LinearProgressIndicator(progress = { (remaining.toFloat() / pass.kind.durationMillis).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${pass.title}, ${formatRemainingTime(pass.expiresAtMillis, now)} remaining" },
                            color = PassPurple, trackColor = Color(0xFF38343D))
                        TextButton(enabled = available, onClick = {
                            val action = if (pass.kind == PassKind.LESSON) MyPassAction.OPEN_LESSON else MyPassAction.OPEN_TOPIC
                            state.act(action, target) { fresh ->
                                val verified = fresh.passes.first { it.kind == target.kind && it.targetId == target.id }
                                if (target.kind == PassKind.LESSON) onLesson(target.id) else onTopic(target.id, verified.title)
                            }
                        }) { Text(if (pass.kind == PassKind.LESSON) "Open lesson" else "Open topic") }
                    }
                }
                PassSection("Pending unlocks") {
                    if (data.pending.isEmpty()) Text("No pending unlocks.", color = Color.LightGray)
                    data.pending.forEach { pending ->
                        val earned = pending.preview.status.earned
                        Text("${passKindName(pending.target.kind)} · ${pending.title}", color = PassPurple)
                        val description = pendingDescription(pending,
                            !state.error && data.storageAvailable && data.premium != null && !state.refreshing)
                        Text("$earned / ${pending.target.kind.rewardsRequired} rewards · $description", color = Color.White)
                        LinearProgressIndicator(progress = { (earned.toFloat() / pending.target.kind.rewardsRequired).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "${pending.title}, $earned of ${pending.target.kind.rewardsRequired} rewards" },
                            color = PassPurple, trackColor = Color(0xFF38343D))
                        TextButton(enabled = available, onClick = {
                            val action = if (pending.target.kind == PassKind.LESSON) MyPassAction.VIEW_LESSON_UNLOCK else MyPassAction.VIEW_TOPIC_UNLOCK
                            state.act(action, pending.target) { fresh ->
                                val latest = fresh.pending.first { it.target == pending.target }
                                if (latest.target.kind == PassKind.LESSON) lessonUnlock = latest.target.id else topicDetail = latest.target
                            }
                        }) { Text("View unlock") }
                    }
                }
                PassSection("Expired passes") {
                    if (expired.isEmpty()) Text("No retained expired passes.", color = Color.LightGray)
                    expired.forEach { Text("${passKindName(it.kind)} · ${it.title} · Expired", color = Color.LightGray) }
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
    state.message?.let { message -> AlertDialog(onDismissRequest = { state.clearMessage() },
        title = { Text("Unavailable") }, text = { Text(message) },
        confirmButton = { TextButton(onClick = { state.clearMessage() }) { Text("Close") } }) }
    lessonUnlock?.let { id -> UnlockModal(id, content, repository, access, onDismiss = { lessonUnlock = null },
        onPremium = { lessonUnlock = null; onPremium() }) }
    topicDetail?.let { target ->
        val detail = pendingTopicDetail(target, state.data, state.error || state.refreshing || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED), repository.currentTimeMillis())
        AlertDialog(onDismissRequest = { topicDetail = null }, title = { Text(detail.title) },
            text = { Text(detail.message) },
            confirmButton = { TextButton(onClick = { topicDetail = null }) { Text("Close") } })
    }
}

private fun passKindName(kind: PassKind) = if (kind == PassKind.LESSON) "Lesson Pass" else "Topic Pass"

@Composable private fun PassSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = Color.White, style = AppTypography.sectionTitle)
    Surface(color = Color(0xFF1A1A22), shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, Color(0xFF38343D)), modifier = Modifier.fillMaxWidth().semantics { contentDescription = title }) {
        Column(Modifier.padding(AppCardPadding.standard), verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall), content = content)
    }
}
