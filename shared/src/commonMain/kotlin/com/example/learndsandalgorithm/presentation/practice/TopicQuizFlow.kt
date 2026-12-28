package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.presentation.theme.AppOverlayAlertDialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.data.repository.QuizStudyTicket
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptEvents
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptIdentitySource
import com.example.learndsandalgorithm.domain.model.QuestionType
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.components.MarkdownContent
import com.example.learndsandalgorithm.presentation.components.quizViewportPolicy
import com.example.learndsandalgorithm.presentation.components.TopicIcon
import com.example.learndsandalgorithm.presentation.theme.AppCardPadding
import com.example.learndsandalgorithm.presentation.theme.AppCornerRadius
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppSpacing
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.random.Random

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF181820)
private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
private val PurpleAccent = Color(0xFF9E66FF)
private val GreenAccent = Color(0xFF10B981)
private val RedAccent = Color(0xFFEF4444)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

private fun buildVectorIcon(name: String, block: PathBuilder.() -> Unit): ImageVector {
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).path(
        fill = SolidColor(Color.White),
        pathBuilder = block
    ).build()
}

private val IconChevronLeft = buildVectorIcon("ChevronLeft") {
    moveTo(15.41f, 7.41f)
    lineTo(14f, 6f)
    lineTo(8f, 12f)
    lineTo(14f, 18f)
    lineTo(15.41f, 16.59f)
    lineTo(10.83f, 12f)
    close()
}

private val IconChevronRight = buildVectorIcon("ChevronRight") {
    moveTo(10f, 6f)
    lineTo(8.59f, 7.41f)
    lineTo(13.17f, 12f)
    lineTo(8.59f, 16.59f)
    lineTo(10f, 18f)
    lineTo(16f, 12f)
    close()
}

private val IconCheck = buildVectorIcon("Check") {
    moveTo(9f, 16.17f)
    lineTo(4.83f, 12f)
    lineTo(3.41f, 13.41f)
    lineTo(9f, 19f)
    lineTo(21f, 7f)
    lineTo(19.59f, 5.59f)
    close()
}

private val IconClose = buildVectorIcon("Close") {
    moveTo(19f, 6.41f)
    lineTo(17.59f, 5f)
    lineTo(12f, 10.59f)
    lineTo(6.41f, 5f)
    lineTo(5f, 6.41f)
    lineTo(10.59f, 12f)
    lineTo(5f, 17.59f)
    lineTo(6.41f, 19f)
    lineTo(12f, 13.41f)
    lineTo(17.59f, 19f)
    lineTo(19f, 17.59f)
    lineTo(13.41f, 12f)
    close()
}

internal data class QuizQuestionState(
    val id: String,
    val statement: String,
    val options: List<String>,
    val correctOptionIndex: Int,
    val explanation: String,
    val type: QuestionType
)

private data class QuizTopicState(
    val id: String,
    val title: String,
    val category: String,
    val questionCount: Int,
    val questions: List<QuizQuestionState>
)

private enum class QuizFlowState {
    TOPIC_SELECTION,
    QUESTION,
    QUIZ_RESULT,
    QUIZ_REVIEW
}

/** A retained Results callback must not act after retry, review, loading, or attempt replacement. */
internal fun isCurrentQuizResults(stateName: String, loading: Boolean, error: String?,
    currentAttemptId: String?, expectedAttemptId: String?, currentOwner: Any? = null, expectedOwner: Any? = null): Boolean =
    stateName == QuizFlowState.QUIZ_RESULT.name && !loading && error == null && currentAttemptId == expectedAttemptId && currentOwner === expectedOwner

internal data class QuizNavigationSnapshot(val attemptId: String?, val owner: Any, val state: String, val loading: Boolean, val generation: Int)
internal class QuizScreenIdentity { val owner = Any() }
internal fun sameQuizNavigation(expected: QuizNavigationSnapshot, current: QuizNavigationSnapshot): Boolean =
    expected.attemptId == current.attemptId && expected.owner === current.owner && expected.state == current.state &&
        expected.loading == current.loading && expected.generation == current.generation
internal fun isCurrentQuizExit(expected: QuizNavigationSnapshot, current: QuizNavigationSnapshot, expectedIndex: Int, currentIndex: Int): Boolean =
    sameQuizNavigation(expected, current) && expected.state == QuizFlowState.QUESTION.name && !current.loading && expectedIndex == currentIndex

internal fun dispatchCompletedQuizExit(attemptId: String?, current: () -> Boolean, pending: () -> Boolean,
    request: (String?, () -> Unit) -> Unit, navigate: () -> Unit) {
    if (!pending() && current()) request(attemptId) { if (current()) navigate() }
}

internal fun newPracticeAttemptId(previous: String?, random: Random = Random.Default): String {
    var id: String
    do { id = "practice-${random.nextLong().toString(16)}-${random.nextLong().toString(16)}" } while (id == previous)
    return id
}

internal suspend fun choosePracticeAttemptId(source: PracticeAttemptIdentitySource?, previous: String?, eligible: Boolean): String {
    val issued = if (eligible && source != null) {
        try { source.next() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
    } else null
    return issued?.takeIf { it.isNotBlank() && it == it.trim() && it.length <= 128 && it != previous }
        ?: newPracticeAttemptId(previous)
}

internal fun prepareQuizQuestions(rawQuestions: List<Question>): List<QuizQuestionState> {
    return rawQuestions.map { q ->
        if (q.type == QuestionType.TRUE_FALSE) {
            require(q.options == listOf("True", "False")) {
                "True/False question '${q.id}' must have options [True, False] in that order."
            }
        }
        val indexedOptions = q.options.mapIndexed { index, text -> index to text }
        val shuffled = if (q.type == QuestionType.TRUE_FALSE) indexedOptions else indexedOptions.shuffled()
        val newCorrectIndex = shuffled.indexOfFirst { it.first == q.correctOptionIndex }

        QuizQuestionState(
            id = q.id,
            statement = q.statement,
            options = shuffled.map { it.second },
            correctOptionIndex = if (newCorrectIndex != -1) newCorrectIndex else q.correctOptionIndex,
            explanation = q.explanation,
            type = q.type
        )
    }
}

internal fun shuffleQuizQuestionOrder(
    questions: List<QuizQuestionState>,
    shuffleQuestionOrder: (List<QuizQuestionState>) -> List<QuizQuestionState> = { it.shuffled() }
): List<QuizQuestionState> = shuffleQuestionOrder(questions)

internal fun isValidQuickQuestion(question: Question): Boolean =
    question.id.isNotBlank() && question.topicId.isNotBlank() && question.statement.isNotBlank() &&
        question.explanation.isNotBlank() && question.options.size >= 2 && question.options.all { it.isNotBlank() } &&
        question.correctOptionIndex in question.options.indices &&
        (question.type != QuestionType.TRUE_FALSE || question.options == listOf("True", "False"))

internal fun selectQuickQuizQuestions(pool: List<Question>, random: Random = Random.Default): List<Question> {
    val unique = pool.filter(::isValidQuickQuestion).distinctBy { it.id }
    require(unique.size >= 8) { "At least eight unique questions are required." }
    return unique.shuffled(random).take(8)
}

internal suspend fun loadQuickQuizPool(repository: ContentRepository, topics: List<com.example.learndsandalgorithm.domain.model.Topic>): List<Question> =
    topics.flatMap { topic ->
        repository.getQuestionsByTopic(topic.id) + repository.getLessonsByTopic(topic.id)
            .flatMap { repository.getQuestionsByLessonId(it.id) }
    }

internal fun recordQuizAnswer(answers: Map<String, Int>, question: QuizQuestionState, choice: Int): Map<String, Int> {
    if (question.id in answers || choice !in question.options.indices) return answers
    return answers + (question.id to choice)
}

/** Navigation must agree with the accepted answer, not just a UI selection. */
internal fun canAdvanceQuizQuestion(question: QuizQuestionState, answers: Map<String, Int>, selected: Int?): Boolean =
    selected != null && selected in question.options.indices && answers[question.id] == selected

internal fun quizCorrectCount(questions: List<QuizQuestionState>, answers: Map<String, Int>): Int =
    questions.count { answers[it.id] == it.correctOptionIndex }

/* Strings are used deliberately: they are saveable on Android and keep this shared UI
 * independent of Android Parcelable APIs. Control separators cannot occur in catalog JSON. */
private const val SnapshotField = '\u001f'
private const val SnapshotOption = '\u001e'
/** Restore only contiguous, valid answers from the saved presentation state. */
internal fun restoreQuizAnswerProgress(
    questions: List<QuizQuestionState>, entries: List<String>, stateName: String, index: Int
): Map<String, Int> {
    require(index in questions.indices) { "The saved quiz progress is invalid." }
    val answers = mutableMapOf<String, Int>()
    val byId = questions.associateBy { it.id }
    for (entry in entries) {
        val splitAt = entry.lastIndexOf(SnapshotField)
        require(splitAt > 0) { "The saved quiz answer is invalid." }
        val id = entry.substring(0, splitAt)
        val choice = entry.substring(splitAt + 1).toIntOrNull()
        val question = byId[id]
        require(question != null && choice != null && choice in question.options.indices && id !in answers) {
            "The saved quiz answer is invalid."
        }
        answers[id] = choice
    }
    val expected = when (stateName) {
        QuizFlowState.QUESTION.name -> questions.take(index + if (questions[index].id in answers) 1 else 0)
        QuizFlowState.QUIZ_RESULT.name, QuizFlowState.QUIZ_REVIEW.name -> questions
        else -> error("The saved quiz progress is invalid.")
    }
    require(answers.keys == expected.map { it.id }.toSet()) { "The saved quiz progress is incomplete or inconsistent." }
    return answers.toMap()
}

internal fun QuizQuestionState.toSnapshot() = listOf(id, statement, options.joinToString(SnapshotOption.toString()), correctOptionIndex.toString(), explanation, type.name).joinToString(SnapshotField.toString())
internal fun String.fromSnapshot(): QuizQuestionState? = runCatching {
    val parts = split(SnapshotField)
    require(parts.size == 6)
    QuizQuestionState(parts[0], parts[1], parts[2].split(SnapshotOption), parts[3].toInt(), parts[4], QuestionType.valueOf(parts[5]))
}.getOrNull()

internal fun restoreQuickQuizQuestions(snapshots: List<String>): List<QuizQuestionState> {
    val questions = snapshots.mapNotNull { it.fromSnapshot() }
    require(questions.size == 8 && questions.map { it.id }.toSet().size == 8 && questions.all {
        it.id.isNotBlank() && it.statement.isNotBlank() && it.explanation.isNotBlank() &&
            it.options.size >= 2 && it.options.all { option -> option.isNotBlank() } &&
            it.correctOptionIndex in it.options.indices &&
            (it.type != QuestionType.TRUE_FALSE || it.options == listOf("True", "False"))
    }) {
        "The saved quiz session could not be restored."
    }
    return questions
}

internal fun prepareRetriedQuestions(snapshots: List<String>, quick: Boolean, canonical: List<Question>): List<QuizQuestionState> {
    val restored = if (quick) restoreQuickQuizQuestions(snapshots) else snapshots.mapNotNull { it.fromSnapshot() }.also {
        require(it.isNotEmpty() && it.size == snapshots.size && it.map { question -> question.id }.toSet().size == it.size)
    }
    require(matchesCanonicalSnapshot(restored, canonical)) { "This quiz is no longer available. Please start a new attempt." }
    return restored
}

@Composable
private fun QuizLoadErrorScreen(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().background(DarkBgColor).padding(AppSpacing.large),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            Text("Unable to Load Quiz", style = AppTypography.sectionTitle, color = OrangeAccent)
            Text(message, style = AppTypography.bodySecondary, color = TextSecondary, textAlign = TextAlign.Center)
            Surface(color = OrangeAccent, shape = RoundedCornerShape(AppCornerRadius.compact), modifier = Modifier.heightIn(min = AppTouchTarget.minimum).clickable { onRetry() }) {
                Text("Retry", color = DarkBgColor, style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold), modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small))
            }
            Surface(color = DarkCardBgColor, shape = RoundedCornerShape(AppCornerRadius.compact), modifier = Modifier.heightIn(min = AppTouchTarget.minimum).clickable { onBack() }) {
                Text("Back to Practice", color = TextPrimary, style = AppTypography.bodyPrimary, modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small))
            }
        }
    }
}

@Composable
fun TopicQuizFlow(
    contentRepository: ContentRepository,
    quizAvailability: QuizAvailability,
    initialTopicId: String? = null,
    quickQuiz: Boolean = false,
    practiceAttemptEvents: PracticeAttemptEvents? = null,
    practiceAttemptIdentitySource: PracticeAttemptIdentitySource? = null,
    onStudyCompleted: () -> Unit = {},
    onBackHandlerChanged: ((() -> Unit)?) -> Unit = {},
    onBackToPractice: () -> Unit,
    onResultsBackToPractice: (String?, () -> Unit) -> Unit = { _, navigate -> navigate() },
    onResultsInvalidated: () -> Unit = {},
    onResultsGenericBack: (() -> Unit) -> Unit = { navigate -> navigate() },
    isResultsNavigationPending: () -> Boolean = { false },
    recommendedTopicId: String? = null,
    practiceHistory: PracticeHistoryStore? = null,
    accessRefresh: Long = 0,
    studyRepository: ProgressRepository? = null
) {
    var topics by remember { mutableStateOf<List<QuizTopicState>>(emptyList()) }
    var isLoading by rememberSaveable { mutableStateOf(true) }
    var loadError by rememberSaveable { mutableStateOf<String?>(null) }
    var reloadGeneration by rememberSaveable { mutableStateOf(0) }
    var requestedTopic by remember { mutableStateOf<String?>(null) }
    var autoStart by rememberSaveable { mutableStateOf(true) }
    var retryRequested by rememberSaveable { mutableStateOf(false) }
    var invalidRestoredProgress by rememberSaveable { mutableStateOf(false) }

    var selectedTopicId by rememberSaveable { mutableStateOf("arrays") }
    var recommendationConsumed by rememberSaveable { mutableStateOf(false) }
    var historySnapshot by remember(practiceHistory) { mutableStateOf<PracticeHistorySnapshot?>(null) }
    var historyUnavailable by remember(practiceHistory) { mutableStateOf(false) }
    var lastSelectionAccessRefresh by remember { mutableStateOf(accessRefresh) }
    var activeTopic by remember { mutableStateOf<QuizTopicState?>(null) }

    var activeAttemptQuestions by remember { mutableStateOf<List<QuizQuestionState>>(emptyList()) }
    var activeAttemptSelectedAnswers by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    var savedAttemptQuestions by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var savedAttemptAnswers by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    // UI identity only: a future durable producer must bind and attest this exact value before
    // policy delivery. It is never regenerated during restoration or failed accounting.
    var savedAttemptId by rememberSaveable { mutableStateOf<String?>(null) }
    // These are history-only metadata, not advertising authorization or a substitute for it.
    var savedHistoryGeneration by rememberSaveable { mutableStateOf<Long?>(null) }
    var savedHistoryCompletedMillis by rememberSaveable { mutableStateOf<Long?>(null) }
    var historySaveFailed by rememberSaveable { mutableStateOf(false) }
    // Deliberately not saveable: only the current live fresh start may retry an uncommitted begin.
    var liveFreshHistoryTicket by remember { mutableStateOf<PracticeHistoryTicket?>(null) }
    var studyResetGeneration by rememberSaveable { mutableStateOf<Long?>(null) }
    var studySequence by rememberSaveable { mutableStateOf<Long?>(null) }
    var studySaveFailed by rememberSaveable { mutableStateOf(false) }

    var flowStateName by rememberSaveable { mutableStateOf(QuizFlowState.TOPIC_SELECTION.name) }
    var flowState = runCatching { QuizFlowState.valueOf(flowStateName) }.getOrDefault(QuizFlowState.TOPIC_SELECTION)
    var currentQuestionIndex by rememberSaveable { mutableStateOf(0) }
    var selectedOptionIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var correctCount by rememberSaveable { mutableStateOf(0) }
    var incorrectCount by rememberSaveable { mutableStateOf(0) }
    var attemptStartedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var completedDuration by rememberSaveable { mutableStateOf<Long?>(null) }
    val visibleAttempt = savedAttemptId?.takeIf {
        !isLoading && loadError == null && activeTopic != null && flowStateName == QuizFlowState.QUESTION.name
    }
    val screenOwner = remember { QuizScreenIdentity() }.owner
    val navigationOwner = remember(visibleAttempt, practiceAttemptEvents, flowStateName) { Any() }
    val latestScreenOwner by rememberUpdatedState(navigationOwner)

    fun notifyAttempt(block: (PracticeAttemptEvents) -> Unit) {
        try { practiceAttemptEvents?.let(block) }
        catch (_: Exception) { /* Advertising observation never blocks the quiz. */ }
    }

    fun historyTicket(): PracticeHistoryTicket? {
        val id = savedAttemptId ?: return null
        val generation = savedHistoryGeneration ?: return null
        val count = savedAttemptQuestions.size
        if (count <= 0) return null
        return PracticeHistoryTicket(generation, id, if (quickQuiz) null else selectedTopicId, count)
    }

    fun studyBinding(): List<String> = listOf("${if (quickQuiz) "quick" else "topic"}:$selectedTopicId:${quizAvailability.enforcementEnabled}") + savedAttemptQuestions

    fun studyTicket(): QuizStudyTicket? {
        val id = savedAttemptId ?: return null
        return QuizStudyTicket(studyResetGeneration ?: return null, studySequence ?: return null, id, studyBinding())
    }

    fun beginStudy() {
        val repository = studyRepository ?: return
        val id = savedAttemptId ?: return
        try {
            val ticket = repository.beginQuizStudy(id, studyBinding())
            studyResetGeneration = ticket?.resetGeneration
            studySequence = ticket?.sequence
            studySaveFailed = ticket == null
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { studySaveFailed = true }
    }

    fun retryStudy() {
        val repository = studyRepository ?: return
        val ticket = studyTicket() ?: return
        try {
            studySaveFailed = !repository.retryQuizStudy(ticket)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { studySaveFailed = true }
    }

    fun beginFreshHistory() {
        val store = practiceHistory ?: return
        if (savedAttemptId == null) return
        try {
            // Save the generation before the write, so an uncertain successful write can be
            // reconciled by the same ticket. Never issue a new ticket during restoration.
            savedHistoryGeneration = store.nextGeneration()
            val ticket = requireNotNull(historyTicket())
            liveFreshHistoryTicket = ticket
            historySaveFailed = !store.beginFresh(ticket)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { historySaveFailed = true }
    }

    fun persistCompletedHistory() {
        val store = practiceHistory ?: return
        val ticket = historyTicket()
        val stamp = savedHistoryCompletedMillis
        if (ticket == null || stamp == null || stamp <= 0) { historySaveFailed = true; return }
        val questions = activeAttemptQuestions
        if (questions.isEmpty() || ticket.total != questions.size || questions.map { it.id }.toSet().size != questions.size ||
            activeAttemptSelectedAnswers.keys != questions.map { it.id }.toSet() ||
            questions.any { q -> activeAttemptSelectedAnswers[q.id]?.let { it in q.options.indices } != true }) {
            historySaveFailed = true; return
        }
        try {
            val result = PracticeResult(ticket.attemptId, ticket.topicId,
                quizCorrectCount(questions, activeAttemptSelectedAnswers), ticket.total, stamp)
            val confirmed = store.complete(ticket, result) ||
                (liveFreshHistoryTicket == ticket && store.beginFresh(ticket) && store.complete(ticket, result))
            historySaveFailed = !confirmed
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { historySaveFailed = true }
    }

    fun resetAttempt() {
        if (flowStateName == QuizFlowState.QUESTION.name) {
            studyTicket()?.let { ticket ->
                try { studyRepository?.abandonQuizStudy(ticket) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* A fresh attempt/reset supersedes an unconfirmed abandonment. */ }
            }
        }
        if (flowStateName == QuizFlowState.QUESTION.name) savedAttemptId?.let { id ->
            val owner = if (visibleAttempt == id) screenOwner else AuthorizedQuizAttempt.lastOwner(id)
            if (owner != null) notifyAttempt { it.abandoned(id, owner) }
        }
        historyTicket()?.let { ticket ->
            try { practiceHistory?.abandon(ticket) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* New generation or reset still prevents stale history completion. */ }
        }
        AuthorizedQuizAttempt.clear()
        activeTopic = null
        activeAttemptQuestions = emptyList()
        activeAttemptSelectedAnswers = emptyMap()
        savedAttemptQuestions = emptyList()
        savedAttemptAnswers = emptyList()
        savedAttemptId = null
        savedHistoryGeneration = null
        savedHistoryCompletedMillis = null
        studyResetGeneration = null
        studySequence = null
        studySaveFailed = false
        liveFreshHistoryTicket = null
        historySaveFailed = false
        currentQuestionIndex = 0
        selectedOptionIndex = null
        correctCount = 0
        incorrectCount = 0
        attemptStartedAt = null
        completedDuration = null
        retryRequested = false
        invalidRestoredProgress = false
    }

    fun navigationSnapshot(owner: Any = latestScreenOwner) = QuizNavigationSnapshot(savedAttemptId, owner, flowStateName, isLoading, reloadGeneration)

    fun handleBack() {
        if (isResultsNavigationPending()) return
        onResultsInvalidated()
        val original = navigationSnapshot(navigationOwner)
        onResultsGenericBack {
            if (sameQuizNavigation(original, navigationSnapshot())) {
                when (runCatching { QuizFlowState.valueOf(flowStateName) }.getOrDefault(QuizFlowState.TOPIC_SELECTION)) {
                    QuizFlowState.TOPIC_SELECTION -> { resetAttempt(); onBackToPractice() }
                    QuizFlowState.QUESTION, QuizFlowState.QUIZ_RESULT -> {
                        resetAttempt()
                        if (quickQuiz) onBackToPractice() else {
                            requestedTopic = null
                            flowStateName = QuizFlowState.TOPIC_SELECTION.name
                            isLoading = true
                            reloadGeneration++
                        }
                    }
                    QuizFlowState.QUIZ_REVIEW -> flowStateName = QuizFlowState.QUIZ_RESULT.name
                }
            }
        }
    }
    var exitConfirmation by remember { mutableStateOf<Pair<QuizNavigationSnapshot, Int>?>(null) }
    fun requestBack() {
        if (flowStateName == QuizFlowState.QUESTION.name && !isLoading && !isResultsNavigationPending()) {
            exitConfirmation = navigationSnapshot(navigationOwner) to currentQuestionIndex
        } else handleBack()
    }
    exitConfirmation?.let { original ->
        AppOverlayAlertDialog(
            destructiveConfirm = true,
            onDismissRequest = { exitConfirmation = null },
            title = { Text("Leave quiz?") },
            text = { Text("Your current quiz progress will be lost.") },
            confirmButton = { TextButton(onClick = {
                exitConfirmation = null
                if (isCurrentQuizExit(original.first, navigationSnapshot(), original.second, currentQuestionIndex) && !isResultsNavigationPending()) handleBack()
            }) { Text("Leave") } },
            dismissButton = { TextButton(onClick = { exitConfirmation = null }) { Text("Stay") } }
        )
    }
    val currentBack by rememberUpdatedState { requestBack() }
    DisposableEffect(onBackHandlerChanged) {
        onBackHandlerChanged { currentBack() }
        onDispose { onBackHandlerChanged(null) }
    }
    val invalidateResults by rememberUpdatedState(onResultsInvalidated)
    DisposableEffect(Unit) { onDispose { invalidateResults() } }
    DisposableEffect(visibleAttempt, practiceAttemptEvents) {
        val id = visibleAttempt
        if (id != null) {
            AuthorizedQuizAttempt.bindOwner(id, screenOwner)
            try { practiceAttemptEvents?.visible(id, screenOwner) } catch (_: Exception) { }
        }
        onDispose {
            if (id != null) try { practiceAttemptEvents?.suspended(id, screenOwner) } catch (_: Exception) { }
        }
    }

    fun requestStart(topicId: String) {
        if (isLoading) return
        recommendationConsumed = true
        requestedTopic = topicId
        isLoading = true
        reloadGeneration++
    }

    fun returnWithoutOpportunity() {
        onResultsInvalidated()
        val original = navigationSnapshot(navigationOwner)
        onResultsGenericBack {
            if (sameQuizNavigation(original, navigationSnapshot())) { resetAttempt(); retryRequested = false; onBackToPractice() }
        }
    }

    // Entitlement changes refresh only the topic-selection screen. Existing quiz start,
    // retry, and restore preflights remain the sole authority for question access.
    LaunchedEffect(accessRefresh, flowStateName, isLoading, loadError) {
        if (lastSelectionAccessRefresh != accessRefresh && flowStateName == QuizFlowState.TOPIC_SELECTION.name &&
            !isLoading && loadError == null && requestedTopic == null) {
            lastSelectionAccessRefresh = accessRefresh
            isLoading = true
            reloadGeneration++
        }
    }

    LaunchedEffect(initialTopicId, reloadGeneration) {
        isLoading = true
        loadError = null
        try {
            val allTopics = contentRepository.getTopics()
            val pools = quizAvailability.generalQuestions(allTopics)
            currentCoroutineContext().ensureActive()
            val loadedTopics = allTopics.map { topic ->
                val questions = pools[topic.id].orEmpty()
                QuizTopicState(
                    topic.id, topic.title,
                    if (topic.category == TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms",
                    questions.size, prepareQuizQuestions(questions)
                )
            }
            topics = loadedTopics
            historySnapshot = try { (practiceHistory?.snapshot() ?: PracticeHistorySnapshot()).also { historyUnavailable = false } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { historyUnavailable = true; null }
            val restoring = requestedTopic == null && savedAttemptQuestions.isNotEmpty()
            if (retryRequested) {
                val previousId = savedAttemptId
                val originalSnapshots = savedAttemptQuestions.toList()
                val retryId = if (quickQuiz) "quick" else selectedTopicId
                val canonical = if (quickQuiz) quizAvailability.quickQuestions(allTopics) else pools[retryId].orEmpty()
                currentCoroutineContext().ensureActive()
                val restored = prepareRetriedQuestions(originalSnapshots, quickQuiz, canonical)
                val metadata = if (quickQuiz) QuizTopicState("quick", "Quick Quiz", "Practice", restored.size, restored)
                    else allTopics.firstOrNull { it.id == retryId }?.let { topic ->
                        QuizTopicState(topic.id, topic.title, if (topic.category == TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms", restored.size, restored)
                    } ?: error("The quiz topic is unavailable.")
                val nextId = choosePracticeAttemptId(practiceAttemptIdentitySource, previousId,
                    practiceAttemptEvents != null && restored.isNotEmpty() && restored.map { it.id }.toSet().size == restored.size)
                currentCoroutineContext().ensureActive()
                resetAttempt()
                selectedTopicId = retryId
                activeTopic = metadata
                activeAttemptQuestions = restored
                savedAttemptId = nextId
                savedAttemptQuestions = originalSnapshots
                AuthorizedQuizAttempt.record(retryId, quickQuiz, originalSnapshots, quizAvailability.enforcementEnabled)
                savedAttemptId?.let { id -> notifyAttempt { it.started(id, restored.map { question -> question.id }) } }
                attemptStartedAt = QuizMonotonicClock.nowMillis()
                beginFreshHistory()
                beginStudy()
                flowStateName = QuizFlowState.QUESTION.name
                requestedTopic = null
                retryRequested = false
                autoStart = false
            } else if (restoring) {
                val restoredId = if (quickQuiz) "quick" else selectedTopicId
                val restoredQuestions = if (quickQuiz) restoreQuickQuizQuestions(savedAttemptQuestions)
                    else savedAttemptQuestions.mapNotNull { it.fromSnapshot() }.also {
                        require(it.isNotEmpty() && it.size == savedAttemptQuestions.size && it.map { q -> q.id }.toSet().size == it.size)
                    }
                if (!AuthorizedQuizAttempt.matches(restoredId, quickQuiz, savedAttemptQuestions, quizAvailability.enforcementEnabled)) {
                    require(!quizAvailability.enforcementEnabled) {
                        "This saved quiz can no longer be verified. Please start a new attempt."
                    }
                    val canonical = if (quickQuiz) quizAvailability.quickQuestions(allTopics)
                        else quizAvailability.generalQuestions(allTopics)[restoredId].orEmpty()
                    currentCoroutineContext().ensureActive()
                    require(matchesCanonicalSnapshot(restoredQuestions, canonical)) {
                        "This saved quiz could not be verified. Please start a new attempt."
                    }
                    AuthorizedQuizAttempt.record(restoredId, quickQuiz, savedAttemptQuestions, quizAvailability.enforcementEnabled)
                }
                val metadata = if (quickQuiz) QuizTopicState("quick", "Quick Quiz", "Practice", 8, restoredQuestions)
                    else allTopics.firstOrNull { it.id == selectedTopicId }?.let { topic ->
                        QuizTopicState(topic.id, topic.title,
                            if (topic.category == TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms",
                            restoredQuestions.size, restoredQuestions)
                    } ?: error("The saved quiz topic is unavailable.")
                val restoredAnswers = try {
                    restoreQuizAnswerProgress(restoredQuestions, savedAttemptAnswers, flowStateName, currentQuestionIndex)
                } catch (e: Exception) {
                    invalidRestoredProgress = true
                    throw e
                }
                invalidRestoredProgress = false
                activeTopic = metadata.copy(questions = restoredQuestions)
                activeAttemptQuestions = restoredQuestions
                activeAttemptSelectedAnswers = restoredAnswers
                selectedOptionIndex = if (flowStateName == QuizFlowState.QUESTION.name)
                    restoredAnswers[restoredQuestions[currentQuestionIndex].id] else null
                correctCount = quizCorrectCount(restoredQuestions, restoredAnswers)
                incorrectCount = restoredAnswers.size - correctCount
                savedAttemptId?.let { id ->
                    if (flowStateName == QuizFlowState.QUESTION.name) {
                        val previousOwner = AuthorizedQuizAttempt.lastOwner(id)
                        AuthorizedQuizAttempt.bindOwner(id, screenOwner)
                        notifyAttempt { it.restored(id, restoredQuestions.map { question -> question.id }, screenOwner, previousOwner) }
                    }
                }
                // Only a genuinely recorded completion can be retried on restore. Old saved
                // sessions with no history ticket/timestamp are never backfilled.
                if (flowStateName in listOf(QuizFlowState.QUIZ_RESULT.name, QuizFlowState.QUIZ_REVIEW.name) &&
                    savedHistoryCompletedMillis != null) persistCompletedHistory()
                if (flowStateName in listOf(QuizFlowState.QUIZ_RESULT.name, QuizFlowState.QUIZ_REVIEW.name)) {
                    val ticket = studyTicket()
                    if (ticket != null && studyRepository != null) {
                        // Restoration may only confirm a durable write or reconcile an already
                        // captured event. It cannot turn a saved result into a new study day.
                        try { studySaveFailed = !studyRepository.retryQuizStudy(ticket) }
                        catch (e: CancellationException) { throw e } catch (_: Exception) { studySaveFailed = true }
                    }
                }
                autoStart = false
            } else {
                val startId = requestedTopic ?: if (autoStart) {
                    if (quickQuiz) "quick" else initialTopicId
                } else null
                if (startId != null) {
                    val selected = if (quickQuiz) {
                        val pool = quizAvailability.quickQuestions(allTopics)
                        currentCoroutineContext().ensureActive()
                        val prepared = prepareQuizQuestions(selectQuickQuizQuestions(pool))
                        QuizTopicState("quick", "Quick Quiz", "Practice", prepared.size, prepared)
                    } else {
                        requireTopicQuestions(pools, startId)
                        val topic = loadedTopics.first { it.id == startId }
                        topic.copy(questions = shuffleQuizQuestionOrder(topic.questions))
                    }
                    val nextId = choosePracticeAttemptId(practiceAttemptIdentitySource, null,
                        practiceAttemptEvents != null && selected.questions.isNotEmpty() && selected.questions.map { it.id }.toSet().size == selected.questions.size)
                    currentCoroutineContext().ensureActive()
                    resetAttempt()
                    selectedTopicId = selected.id
                    activeTopic = selected
                    activeAttemptQuestions = selected.questions
                    savedAttemptId = nextId
                    savedAttemptQuestions = selected.questions.map { it.toSnapshot() }
                    savedAttemptId?.let { id -> notifyAttempt { it.started(id, selected.questions.map { question -> question.id }) } }
                    AuthorizedQuizAttempt.record(selected.id, quickQuiz, savedAttemptQuestions, quizAvailability.enforcementEnabled)
                    attemptStartedAt = QuizMonotonicClock.nowMillis()
                    beginFreshHistory()
                    beginStudy()
                    flowStateName = QuizFlowState.QUESTION.name
                    requestedTopic = null
                    autoStart = false
                } else if (selectedTopicId !in loadedTopics.map { it.id }) {
                    selectedTopicId = loadedTopics.firstOrNull()?.id.orEmpty()
                }
            }
            isLoading = false
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: "Unable to load quiz questions."
            isLoading = false
        }
    }

    if (isLoading) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBgColor),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = OrangeAccent)
        }
    } else if (loadError != null) {
        QuizLoadErrorScreen(
            message = loadError.orEmpty(),
            onRetry = {
                if (!retryRequested && savedAttemptQuestions.isNotEmpty() &&
                    (invalidRestoredProgress || !AuthorizedQuizAttempt.matches(if (quickQuiz) "quick" else selectedTopicId, quickQuiz, savedAttemptQuestions, quizAvailability.enforcementEnabled))) {
                    val retryTopic = if (quickQuiz) "quick" else selectedTopicId
                    resetAttempt()
                    requestedTopic = retryTopic
                }
                isLoading = true
                reloadGeneration++
            },
            onBack = { returnWithoutOpportunity() }
        )
    } else if (flowState != QuizFlowState.TOPIC_SELECTION && activeTopic == null) {
        QuizLoadErrorScreen("This saved quiz could not be restored.", onRetry = {
            resetAttempt()
            requestedTopic = if (quickQuiz) "quick" else selectedTopicId
            isLoading = true
            reloadGeneration++
        }, onBack = { returnWithoutOpportunity() })
    } else if (topics.isEmpty() && activeTopic == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DarkBgColor)
                .padding(AppSpacing.large),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                Text(
                    text = "No Quiz Topics Available",
                    style = AppTypography.sectionTitle,
                    color = OrangeAccent
                )
                Text(
                    text = "No quiz questions found in repository.",
                    style = AppTypography.bodySecondary,
                    color = TextSecondary
                )
                Surface(
                    color = OrangeAccent,
                    shape = RoundedCornerShape(AppCornerRadius.compact),
                    modifier = Modifier.heightIn(min = AppTouchTarget.minimum).clickable { returnWithoutOpportunity() }
                ) {
                    Text(
                        text = "Back to Practice",
                        color = DarkBgColor,
                        style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small)
                    )
                }
            }
        }
    } else {
        when (flowState) {
            QuizFlowState.TOPIC_SELECTION -> {
                TopicQuizSelectionScreen(
                    topics = topics,
                    selectedTopicId = selectedTopicId,
                    highlightedTopicId = recommendedTopicId?.takeIf { id -> !recommendationConsumed && topics.any { it.id == id && it.questionCount > 0 } },
                    bestResults = historySnapshot?.best.orEmpty(),
                    historyUnavailable = historyUnavailable,
                    onSelectTopic = { onResultsInvalidated(); selectedTopicId = it },
                    onStartQuizForTopic = { topic -> onResultsInvalidated(); requestStart(topic.id) },
                    onBack = {
                        handleBack()
                    }
                )
            }

            QuizFlowState.QUESTION -> {
                val topic = requireNotNull(activeTopic)
                val displayedIndex = currentQuestionIndex
                val displayedAttemptId = savedAttemptId
                val question = topic.questions.getOrNull(currentQuestionIndex) ?: topic.questions.first()

                QuizQuestionScreen(
                    topicTitle = topic.title,
                    questionIndex = currentQuestionIndex,
                    totalQuestions = topic.questions.size,
                    question = question,
                    selectedOptionIndex = selectedOptionIndex,
                    isReviewMode = false,
                    quickQuiz = quickQuiz,
                    onSelectOption = { index ->
                        if (flowStateName == QuizFlowState.QUESTION.name && !isLoading && savedAttemptId == displayedAttemptId &&
                            latestScreenOwner === navigationOwner && currentQuestionIndex == displayedIndex && selectedOptionIndex == null) {
                            val updatedAnswers = recordQuizAnswer(activeAttemptSelectedAnswers, question, index)
                            if (updatedAnswers.size > activeAttemptSelectedAnswers.size) {
                                onResultsInvalidated()
                                activeAttemptSelectedAnswers = updatedAnswers
                                selectedOptionIndex = index
                                savedAttemptId?.let { id ->
                                    notifyAttempt { it.answered(id, question.id, screenOwner) }
                                }
                                savedAttemptAnswers = activeAttemptSelectedAnswers.map { "${it.key}$SnapshotField${it.value}" }
                                correctCount = quizCorrectCount(activeAttemptQuestions, activeAttemptSelectedAnswers)
                                incorrectCount = activeAttemptSelectedAnswers.size - correctCount
                            }
                        }
                    },
                    onNextQuestion = {
                        if (canAdvanceQuizQuestion(question, activeAttemptSelectedAnswers, selectedOptionIndex) &&
                            flowStateName == QuizFlowState.QUESTION.name && !isLoading &&
                            savedAttemptId == displayedAttemptId && latestScreenOwner === navigationOwner && currentQuestionIndex == displayedIndex) {
                            onResultsInvalidated()
                            selectedOptionIndex = null
                            if (currentQuestionIndex + 1 < topic.questions.size) {
                                currentQuestionIndex++
                            } else {
                                val now = QuizMonotonicClock.nowMillis()
                                completedDuration = finishQuizDuration(attemptStartedAt ?: now, now, completedDuration)
                                flowStateName = QuizFlowState.QUIZ_RESULT.name
                                if (studyRepository == null) {
                                    try { onStudyCompleted() } catch (e: CancellationException) { throw e } catch (_: Exception) { }
                                } else {
                                    val ticket = studyTicket()
                                    // Reaching this branch still requires the existing authorized question
                                    // transition. The persisted active ticket is checked by the repository.
                                    if (ticket == null) studySaveFailed = true else {
                                        try { studySaveFailed = !studyRepository.finishQuizStudy(ticket) }
                                        catch (e: CancellationException) { throw e }
                                        catch (_: Exception) { studySaveFailed = true }
                                    }
                                }
                                savedAttemptId?.let { id -> notifyAttempt { it.completed(id, screenOwner) } }
                                if (practiceHistory != null) {
                                    savedHistoryCompletedMillis = try {
                                        com.example.learndsandalgorithm.data.repository.SystemStudyClock.nowMillis().takeIf { it > 0 }
                                    } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
                                    persistCompletedHistory()
                                }
                            }
                        }
                    },
                    onBack = {
                        if (flowStateName == QuizFlowState.QUESTION.name && savedAttemptId == displayedAttemptId &&
                            latestScreenOwner === navigationOwner && currentQuestionIndex == displayedIndex) requestBack()
                    }
                )
            }

            QuizFlowState.QUIZ_RESULT -> {
                val topic = requireNotNull(activeTopic)
                val resultAttemptId = savedAttemptId
                val total = topic.questions.size
                val percentage = if (total > 0) (correctCount * 100) / total else 0
                fun resultsStillCurrent() = isCurrentQuizResults(flowStateName, isLoading, loadError,
                    savedAttemptId, resultAttemptId, latestScreenOwner, navigationOwner)

                QuizResultScreen(
                    topicTitle = topic.title,
                    correctCount = correctCount,
                    incorrectCount = incorrectCount,
                    totalQuestions = total,
                    percentage = percentage,
                    duration = formatQuizDuration(completedDuration ?: 0L),
                    historySaveFailed = historySaveFailed,
                    canRetryHistory = historyTicket() != null && savedHistoryCompletedMillis != null,
                    onRetryHistory = { if (resultsStillCurrent() && !isResultsNavigationPending()) persistCompletedHistory() },
                    studySaveFailed = studySaveFailed,
                    canRetryStudy = studyTicket()?.let { studyRepository?.hasPendingQuizStudy(it) } == true,
                    onRetryStudy = { if (resultsStillCurrent() && !isResultsNavigationPending()) retryStudy() },
                    onTryAgain = {
                        if (!isResultsNavigationPending() && resultsStillCurrent()) {
                            onResultsInvalidated()
                            onResultsGenericBack {
                                if (!isResultsNavigationPending() && resultsStillCurrent()) {
                                    retryRequested = true; isLoading = true; reloadGeneration++
                                }
                            }
                        }
                    },
                    onReviewAnswers = {
                        if (!isResultsNavigationPending() && resultsStillCurrent()) {
                            onResultsInvalidated()
                            onResultsGenericBack {
                                if (!isResultsNavigationPending() && resultsStillCurrent()) {
                                    currentQuestionIndex = 0
                                    flowStateName = QuizFlowState.QUIZ_REVIEW.name
                                }
                            }
                        }
                    },
                    onBackToTopicSelection = {
                        dispatchCompletedQuizExit(resultAttemptId, ::resultsStillCurrent, isResultsNavigationPending,
                            onResultsBackToPractice) { handleBack() }
                    },
                    onBackToPractice = {
                        dispatchCompletedQuizExit(resultAttemptId, ::resultsStillCurrent, isResultsNavigationPending,
                            onResultsBackToPractice) {
                            resetAttempt()
                            onBackToPractice()
                        }
                    }
                )
            }

            QuizFlowState.QUIZ_REVIEW -> {
                val topic = requireNotNull(activeTopic)
                val displayedIndex = currentQuestionIndex
                val displayedAttemptId = savedAttemptId
                val question = activeAttemptQuestions.getOrNull(currentQuestionIndex) ?: activeAttemptQuestions.first()
                val userSelectedIdx = activeAttemptSelectedAnswers[question.id]

                QuizQuestionScreen(
                    topicTitle = "${topic.title} (Review)",
                    questionIndex = currentQuestionIndex,
                    totalQuestions = activeAttemptQuestions.size,
                    question = question,
                    selectedOptionIndex = userSelectedIdx,
                    isReviewMode = true,
                    quickQuiz = quickQuiz,
                    onSelectOption = { /* Read-only: no-op */ },
                    onNextQuestion = {
                        if (flowStateName == QuizFlowState.QUIZ_REVIEW.name && !isLoading && savedAttemptId == displayedAttemptId &&
                            latestScreenOwner === navigationOwner && currentQuestionIndex == displayedIndex) {
                            onResultsInvalidated()
                            onResultsGenericBack {
                                if (flowStateName == QuizFlowState.QUIZ_REVIEW.name && !isLoading && savedAttemptId == displayedAttemptId &&
                                    latestScreenOwner === navigationOwner && currentQuestionIndex == displayedIndex) {
                                    if (currentQuestionIndex + 1 < activeAttemptQuestions.size) currentQuestionIndex++
                                    else flowStateName = QuizFlowState.QUIZ_RESULT.name
                                }
                            }
                        }
                    },
                    onBack = {
                        if (flowStateName == QuizFlowState.QUIZ_REVIEW.name && savedAttemptId == displayedAttemptId &&
                            latestScreenOwner === navigationOwner && currentQuestionIndex == displayedIndex) handleBack()
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TopicQuizSelectionScreen(
    topics: List<QuizTopicState>,
    selectedTopicId: String,
    highlightedTopicId: String?,
    bestResults: Map<String, PracticeResult>,
    historyUnavailable: Boolean,
    onSelectTopic: (String) -> Unit,
    onStartQuizForTopic: (QuizTopicState) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBgColor)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            Box(
                modifier = Modifier
                    .size(AppTouchTarget.minimum)
                    .clip(RoundedCornerShape(10.dp))
                    .background(DarkCardBgColor)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Icon(imageVector = IconChevronLeft, contentDescription = "Back", tint = TextPrimary, modifier = Modifier.size(16.dp))
            }
            Text(
                text = "TOPIC QUIZ",
                style = AppTypography.sectionHeader,
                color = OrangeAccent
            )
        }

        // Header Section
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "CHOOSE A TOPIC",
                    style = AppTypography.sectionHeader,
                    color = OrangeAccent
                )
                Spacer(modifier = Modifier.height(AppSpacing.extraSmall))
                Text(
                    text = "What do you want to practice?",
                    style = AppTypography.displayTitle,
                    color = TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Pick a focused set and sharpen one concept at a time.",
                    style = AppTypography.bodySecondary,
                    color = TextSecondary
                )
            }

            Box(
                modifier = Modifier
                    .size(AppIconSize.boxMedium)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E28))
                    .border(1.dp, CardBorderColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "DSA",
                    style = AppTypography.bodySecondary.copy(fontWeight = FontWeight.Bold),
                    color = OrangeAccent
                )
            }
        }

        // Preserve curriculum order within each non-collapsible category.
        listOf("Data Structures", "Algorithms").forEach { category ->
            val categoryTopics = topics.filter { it.category == category }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(category.uppercase(), style = AppTypography.sectionHeader,
                    color = if (category == "Data Structures") Color(0xFF38BDF8) else OrangeAccent, modifier = Modifier.weight(1f))
                Text("${categoryTopics.size} topics", style = AppTypography.caption, color = TextSecondary)
            }
            categoryTopics.forEach { topic ->
                val highlighted = topic.id == highlightedTopicId
                val isSelected = topic.id == (highlightedTopicId ?: selectedTopicId)
                val requester = remember(topic.id) { BringIntoViewRequester() }
                var placed by remember(topic.id) { mutableStateOf(false) }
                LaunchedEffect(highlighted, placed) { if (highlighted && placed) requester.bringIntoView() }
                Surface(
                    color = DarkCardBgColor,
                    shape = RoundedCornerShape(AppCornerRadius.card),
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) OrangeAccent else CardBorderColor
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = AppTouchTarget.minimum)
                        .testTag("topic-quiz-${topic.id}")
                        .semantics { selected = isSelected }
                        .bringIntoViewRequester(requester)
                        .onGloballyPositioned { if (!placed) placed = true }
                        .clickable(enabled = topic.questionCount > 0) {
                            onSelectTopic(topic.id)
                            onStartQuizForTopic(topic)
                        }
                ) {
                    Column(Modifier.fillMaxWidth().padding(AppCardPadding.compact), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
                                modifier = Modifier.weight(1f)
                            ) {
                                TopicIcon(
                                    topicId = topic.id,
                                    containerSize = AppIconSize.boxSmall,
                                    iconSize = 18.dp
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = topic.title,
                                        style = AppTypography.cardTitle,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = if (topic.questionCount == 0) "Unavailable · 0 accessible questions" else "${topic.questionCount} accessible questions",
                                        style = AppTypography.badge,
                                        color = TextPrimary
                                    )
                                }
                            }

                            // Chevron action button
                            Box(
                                modifier = Modifier
                                    .padding(start = AppSpacing.small)
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF262634)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = IconChevronRight,
                                    contentDescription = "Start topic quiz",
                                    tint = TextPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(CardBorderColor))
                        val best = bestResults[topic.id]
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
                            Text(when { historyUnavailable -> "Result unavailable"; best == null -> "Not attempted"; else -> "Best result" },
                                style = AppTypography.caption, color = TextSecondary, modifier = Modifier.weight(1f))
                            if (best != null && !historyUnavailable) {
                                Text("${best.correct}/${best.total} · ${formatPracticePercent(best.correct, best.total)}", style = AppTypography.badge,
                                    color = if (best.correct.toLong() * 100 >= best.total.toLong() * 70) GreenAccent else OrangeAccent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuizQuestionScreen(
    topicTitle: String,
    questionIndex: Int,
    totalQuestions: Int,
    question: QuizQuestionState,
    selectedOptionIndex: Int?,
    isReviewMode: Boolean = false,
    quickQuiz: Boolean = false,
    onSelectOption: (Int) -> Unit,
    onNextQuestion: () -> Unit,
    onBack: () -> Unit
) {
    val optionLabels = listOf("A", "B", "C", "D")
    val questionScrollState = key(question.id, questionIndex, isReviewMode) { rememberScrollState() }

    BoxWithConstraints(Modifier.fillMaxSize().background(DarkBgColor)) {
        val policy = quizViewportPolicy(maxWidth.value, maxHeight.value, LocalDensity.current.fontScale,
            question.statement, question.options, question.explanation, question.type == QuestionType.CODE_OUTPUT)
        val gap = if (policy.compact) AppSpacing.extraSmall else AppSpacing.small
        val header: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (policy.compact) AppSpacing.small else AppSpacing.medium),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(AppTouchTarget.minimum)
                                .clip(RoundedCornerShape(10.dp))
                                .background(DarkCardBgColor)
                                .clickable { onBack() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(imageVector = IconChevronLeft, contentDescription = "Back", tint = TextPrimary, modifier = Modifier.size(16.dp))
                        }

                        Column {
                            Text(
                                text = when {
                                    isReviewMode -> "REVIEW ANSWERS"
                                    quickQuiz -> "QUICK QUIZ"
                                    else -> "TOPIC QUIZ"
                                },
                                style = AppTypography.sectionHeader,
                                color = OrangeAccent
                            )
                            Text(
                                text = topicTitle,
                                style = AppTypography.sectionTitle,
                                color = TextPrimary
                            )
                        }
                    }

                    Text(
                        text = "${questionIndex + 1} / $totalQuestions",
                        style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold),
                        color = OrangeAccent
                    )
                }

                // Progress Bar
                val progressFloat = (questionIndex + 1).toFloat() / totalQuestions.toFloat()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF262634))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progressFloat)
                            .height(4.dp)
                            .background(OrangeAccent, RoundedCornerShape(2.dp))
                    )
                }

                if (!policy.compact) Spacer(modifier = Modifier.height(AppSpacing.extraSmall))
            }
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(
                horizontal = if (policy.compact) AppSpacing.medium else AppSpacing.large,
                vertical = if (policy.compact) AppSpacing.small else AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            if (!policy.scrollHeader) header()
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().testTag("quiz-scroll-body").verticalScroll(questionScrollState),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                if (policy.scrollHeader) header()
                // Question Statement
                Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
                    Text(
                        text = "QUESTION ${questionIndex + 1} · ${question.type.name.replace('_', ' ')}",
                        style = AppTypography.sectionHeader,
                        color = OrangeAccent
                    )
                    if (question.type == QuestionType.CODE_OUTPUT || question.statement.contains('`') || question.statement.contains('\n')) {
                        MarkdownContent(content = question.statement, compactQuiz = policy.compact)
                    } else {
                        Text(text = question.statement, style = AppTypography.sectionTitle, color = TextPrimary)
                    }
                }

                // Answer Option Cards
                question.options.forEachIndexed { index, optionText ->
                    val isSelected = selectedOptionIndex == index
                    val isCorrectIndex = index == question.correctOptionIndex
                    val isAnswered = selectedOptionIndex != null

                    val (borderColor, bgColor, letterBgColor, letterTextColor, iconVector, iconColor) = when {
                        !isAnswered -> {
                            Tuple6(
                                CardBorderColor,
                                DarkCardBgColor,
                                Color(0xFF22222E),
                                TextSecondary,
                                null,
                                Color.Unspecified
                            )
                        }
                        isCorrectIndex -> {
                            Tuple6(
                                GreenAccent,
                                Color(0xFF092317),
                                GreenAccent,
                                Color(0xFF111115),
                                IconCheck,
                                GreenAccent
                            )
                        }
                        isSelected -> {
                            Tuple6(
                                RedAccent,
                                Color(0xFF210C0D),
                                RedAccent,
                                TextPrimary,
                                IconClose,
                                RedAccent
                            )
                        }
                        else -> {
                            Tuple6(
                                CardBorderColor,
                                DarkCardBgColor,
                                Color(0xFF22222E),
                                Color(0xFF4B5563),
                                null,
                                Color.Unspecified
                            )
                        }
                    }

                    Surface(
                        color = bgColor,
                        shape = RoundedCornerShape(AppCornerRadius.card),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = AppTouchTarget.minimum)
                            .clickable(enabled = !isAnswered && !isReviewMode) { onSelectOption(index) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(if (policy.compact) AppCardPadding.compact else AppCardPadding.standard),
                            verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(letterBgColor),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = optionLabels.getOrElse(index) { "?" },
                                            color = letterTextColor,
                                            style = AppTypography.badge
                                        )
                                    }

                                    Text(
                                        text = optionText,
                                        style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Medium),
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                if (iconVector != null) {
                                    Icon(
                                        imageVector = iconVector,
                                        contentDescription = null,
                                        tint = iconColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (isSelected) {
                                Text(
                                    text = question.explanation,
                                    style = AppTypography.caption,
                                    color = TextPrimary.copy(alpha = 0.9f),
                                    modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
            // Navigation Action Button
            if (selectedOptionIndex != null || isReviewMode) {
                Surface(
                    color = OrangeAccent,
                    shape = RoundedCornerShape(AppCornerRadius.card),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("quiz-fixed-action")
                        .heightIn(min = AppTouchTarget.buttonHeight)
                        .clickable { onNextQuestion() }
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = if (policy.compact) AppSpacing.small else AppSpacing.medium),
                        contentAlignment = Alignment.Center
                    ) {
                        val nextButtonText = when {
                            isReviewMode && questionIndex + 1 == totalQuestions -> "Back to Results ➔"
                            questionIndex + 1 < totalQuestions -> "Next Question ➔"
                            else -> "Finish Quiz ➔"
                        }
                        Text(
                            text = nextButtonText,
                            color = Color(0xFF111115),
                            style = AppTypography.cardTitle,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuizResultScreen(
    topicTitle: String,
    correctCount: Int,
    incorrectCount: Int,
    totalQuestions: Int,
    percentage: Int,
    duration: String,
    historySaveFailed: Boolean,
    canRetryHistory: Boolean,
    onRetryHistory: () -> Unit,
    studySaveFailed: Boolean,
    canRetryStudy: Boolean,
    onRetryStudy: () -> Unit,
    onTryAgain: () -> Unit,
    onReviewAnswers: () -> Unit,
    onBackToTopicSelection: () -> Unit,
    onBackToPractice: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBgColor)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.large, vertical = AppSpacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onBackToTopicSelection() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)
            ) {
                Icon(imageVector = IconChevronLeft, contentDescription = "Back", tint = TextSecondary, modifier = Modifier.size(16.dp))
                Text(text = "Back", style = AppTypography.bodySecondary, color = TextSecondary)
            }

            Text(
                text = "PRACTICE · QUIZ RESULT",
                style = AppTypography.sectionHeader,
                color = OrangeAccent
            )

            // Topic Name & Fraction
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)
            ) {
                Text(
                    text = topicTitle.uppercase(),
                    style = AppTypography.sectionHeader,
                    color = TextSecondary
                )

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$correctCount",
                        color = TextPrimary,
                        fontSize = 38.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = " / $totalQuestions",
                        style = AppTypography.displayTitle,
                        color = TextSecondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }

                Text(
                    text = "$percentage%",
                    style = AppTypography.headerTitle,
                    color = OrangeAccent
                )

                Text(
                    text = if (percentage >= 70) "Great job! Keep up the good work." else "Good progress. Review the misses and try again.",
                    style = AppTypography.bodySecondary,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )
            }

            if (historySaveFailed) {
                Text("Practice result could not be saved.", style = AppTypography.bodySecondary, color = OrangeAccent)
                if (canRetryHistory) TextButton(onClick = onRetryHistory) { Text("Retry saving result", color = OrangeAccent) }
            }
            if (studySaveFailed) {
                Text("Study streak could not be saved.", style = AppTypography.bodySecondary, color = OrangeAccent)
                if (canRetryStudy) TextButton(onClick = onRetryStudy) { Text("Retry saving streak", color = OrangeAccent) }
            }

            // Stats Grid Card
            Surface(
                color = DarkCardBgColor,
                shape = RoundedCornerShape(AppCornerRadius.card),
                border = BorderStroke(1.dp, CardBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AppCardPadding.standard),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "CORRECT",
                                style = AppTypography.sectionHeader,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$correctCount",
                                color = GreenAccent,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(40.dp)
                                .background(CardBorderColor)
                        )

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "INCORRECT",
                                style = AppTypography.sectionHeader,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "$incorrectCount",
                                color = RedAccent,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(CardBorderColor)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$topicTitle · $totalQuestions questions",
                            style = AppTypography.caption,
                            color = TextSecondary
                        )
                        Text(text = duration, style = AppTypography.caption, color = TextSecondary)
                    }
                }
            }
        }

        // Action Buttons
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AppSpacing.medium),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
        ) {
            Surface(
                color = OrangeAccent,
                shape = RoundedCornerShape(AppCornerRadius.card),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppTouchTarget.buttonHeight)
                    .clickable { onReviewAnswers() }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = AppSpacing.medium),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Review Answers",
                        color = Color(0xFF111115),
                        style = AppTypography.cardTitle
                    )
                }
            }

            Surface(
                color = Color(0xFF22222E),
                shape = RoundedCornerShape(AppCornerRadius.card),
                border = BorderStroke(1.dp, CardBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppTouchTarget.buttonHeight)
                    .clickable { onTryAgain() }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = AppSpacing.medium),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Try Again",
                        color = TextPrimary,
                        style = AppTypography.cardTitle
                    )
                }
            }

            Surface(
                color = DarkCardBgColor,
                shape = RoundedCornerShape(AppCornerRadius.card),
                border = BorderStroke(1.dp, CardBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppTouchTarget.buttonHeight)
                    .clickable { onBackToPractice() }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = AppSpacing.medium),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Back to Practice",
                        color = TextSecondary,
                        style = AppTypography.cardTitle
                    )
                }
            }
        }
    }
}

private data class Tuple6<A, B, C, D, E, F>(
    val a: A,
    val b: B,
    val c: C,
    val d: D,
    val e: E,
    val f: F
)
