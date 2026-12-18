package com.example.learndsandalgorithm.presentation.learn

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonSession
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.data.repository.CompletionResult
import com.example.learndsandalgorithm.core.advertising.ConfirmedLessonSink
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.model.QuestionType
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

data class LessonCompletionEvent(val lessonId: String, val xpAwarded: Int)

sealed interface LessonUiState {
    data object Loading : LessonUiState
    data class Success(
        val lesson: Lesson,
        val markdownContent: String,
        val nextLessonId: String? = null,
        val questions: List<Question> = emptyList(),
        val isCompleted: Boolean = false,
        val questionAnswers: Map<String, Int> = emptyMap(),
        val displayedSelectedOptions: Map<String, Int> = emptyMap(),
        val answeredQuestionIds: Set<String> = emptySet(),
        val allQuestionsAnswered: Boolean = true,
        val completionBlocked: Boolean = false,
        val completionEvent: LessonCompletionEvent? = null,
        val completionError: Boolean = false,
        /** The existing lesson remains visible while this different ID is loading. */
        val loadingLessonId: String? = null
    ) : LessonUiState
    data class Error(val message: String) : LessonUiState
}

class LessonViewModel(
    private val contentRepository: ContentRepository,
    private val progressRepository: ProgressRepository,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main,
    private val lessonAccessService: LessonAccessService? = null,
    private val confirmedLessonSink: ConfirmedLessonSink? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow<LessonUiState>(LessonUiState.Loading)
    val uiState: StateFlow<LessonUiState> = _uiState.asStateFlow()

    private var currentQuestionOriginalIndices: Map<String, List<Int>> = emptyMap()
    private var requestedLessonId: String? = null
    private var currentSession: LessonSession? = null
    private var lessonLoadJob: Job? = null

    internal data class PreparedLesson(val session: LessonSession, val state: LessonUiState.Success,
        val mapping: Map<String, List<Int>>)

    /** Called only for a candidate issued by the central authorizer, before it commits the session. */
    internal suspend fun prepareCandidate(session: LessonSession): PreparedLesson {
        val lesson = contentRepository.getLessonById(session.lesson.id) ?: error("Lesson unavailable")
        require(lesson == session.lesson) { "Lesson changed after authorization" }
        val markdown = contentRepository.getLessonContent(lesson)
        val next = contentRepository.getLessonsByTopic(lesson.topicId).filter { it.order > lesson.order }.minByOrNull { it.order }
        val questions = contentRepository.getQuestionsByLessonId(lesson.id)
        val completed = lesson.id in progressRepository.getCompletedLessonIds()
        val prepared = prepareLessonQuestionsWithMapping(questions)
        val mapping = prepared.associate { it.question.id to it.originalOptionIndices }
        val answers = progressRepository.getQuestionAnswers(lesson.id)
        val displayed = prepared.mapNotNull { item ->
            val original = answers[item.question.id] ?: return@mapNotNull null
            val index = item.originalOptionIndices.indexOf(original)
            if (index < 0) null else item.question.id to index
        }.toMap()
        return PreparedLesson(session, LessonUiState.Success(lesson, markdown, next?.id,
            prepared.map { it.question }, completed, answers, displayed, answers.keys,
            questions.isEmpty() || questions.all { it.id in answers }), mapping)
    }

    internal fun installPrepared(prepared: PreparedLesson) {
        check(lessonAccessService?.isActive(prepared.session, prepared.session.lesson.id) == true)
        lessonLoadJob?.cancel()
        requestedLessonId = prepared.session.lesson.id
        currentSession = prepared.session
        currentQuestionOriginalIndices = prepared.mapping
        _uiState.value = prepared.state
    }

    fun loadLesson(lessonId: String, session: LessonSession? = null) {
        val service = lessonAccessService
        if (service == null || !service.isActive(session, lessonId)) {
            lessonLoadJob?.cancel()
            requestedLessonId = null
            currentSession = null
            currentQuestionOriginalIndices = emptyMap()
            _uiState.value = LessonUiState.Error("Lesson authorization required")
            return
        }
        val currentState = _uiState.value
        if (currentSession === session && currentState is LessonUiState.Success && currentState.lesson.id == lessonId) return
        requestedLessonId = lessonId
        lessonLoadJob?.cancel()
        currentSession = session
        // A prior session is revoked before this one is committed; do not display its content.
        _uiState.value = LessonUiState.Loading
        lessonLoadJob = viewModelScope.launch(mainDispatcher) {
            try {
                fun checkSession() {
                    if (requestedLessonId != lessonId || currentSession !== session || !service.isActive(session, lessonId))
                        throw CancellationException("Lesson session ended")
                }
                checkSession()
                val lesson = contentRepository.getLessonById(lessonId)
                if (lesson == null) {
                    if (requestedLessonId == lessonId) {
                        _uiState.value = LessonUiState.Error("Lesson not found: $lessonId")
                    }
                    return@launch
                }
                checkSession()
                if (lesson != session?.lesson) throw IllegalStateException("Lesson changed after authorization")
                val markdownContent = contentRepository.getLessonContent(lesson)
                checkSession()
                val topicLessons = contentRepository.getLessonsByTopic(lesson.topicId)
                val nextLesson = topicLessons.filter { it.order > lesson.order }.minByOrNull { it.order }
                checkSession()
                val rawQuestions = contentRepository.getQuestionsByLessonId(lesson.id)
                checkSession()
                val isCompleted = lesson.id in progressRepository.getCompletedLessonIds()

                val prepared = prepareLessonQuestionsWithMapping(rawQuestions)
                val shuffledQuestions = prepared.map { it.question }
                val mappingMap = prepared.associate { it.question.id to it.originalOptionIndices }

                val savedAnswers = progressRepository.getQuestionAnswers(lesson.id)
                val displayedOptions = mutableMapOf<String, Int>()
                val answeredIds = savedAnswers.keys.toSet()

                shuffledQuestions.forEach { q ->
                    val savedOriginalIdx = savedAnswers[q.id]
                    if (savedOriginalIdx != null) {
                        val originalIndices = mappingMap[q.id]
                        if (originalIndices != null) {
                            val dispIdx = originalIndices.indexOf(savedOriginalIdx)
                            if (dispIdx != -1) {
                                displayedOptions[q.id] = dispIdx
                            }
                        }
                    }
                }

                val allAnswered = rawQuestions.isEmpty() || rawQuestions.all { answeredIds.contains(it.id) }

                // A cancelled or slower request must never replace the lesson the user chose later.
                checkSession()
                currentQuestionOriginalIndices = mappingMap
                _uiState.value = LessonUiState.Success(
                    lesson = lesson,
                    markdownContent = markdownContent,
                    nextLessonId = nextLesson?.id,
                    questions = shuffledQuestions,
                    isCompleted = isCompleted,
                    questionAnswers = savedAnswers,
                    displayedSelectedOptions = displayedOptions,
                    answeredQuestionIds = answeredIds,
                    allQuestionsAnswered = allAnswered,
                    completionBlocked = false,
                    loadingLessonId = null
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (requestedLessonId == lessonId) {
                    _uiState.value = LessonUiState.Error(e.message ?: "Failed to load lesson")
                }
            }
        }
    }

    /** Cancels work owned by a composition that is no longer displaying a lesson. */
    fun cancelLoading() {
        lessonLoadJob?.cancel()
        lessonLoadJob = null
    }

    fun selectQuestionAnswer(questionId: String, displayedOptionIndex: Int) {
        val state = _uiState.value
        if (state is LessonUiState.Success && state.loadingLessonId == null &&
            lessonAccessService?.isActive(currentSession, state.lesson.id) == true) {
            if (state.questions.none { it.id == questionId && displayedOptionIndex in it.options.indices }) return
            val originalIndices = currentQuestionOriginalIndices[questionId]
            val originalOptionIndex = originalIndices?.getOrNull(displayedOptionIndex) ?: displayedOptionIndex

            progressRepository.saveQuestionAnswer(state.lesson.id, questionId, originalOptionIndex)

            val updatedAnswers = state.questionAnswers + (questionId to originalOptionIndex)
            val updatedDisplayed = state.displayedSelectedOptions + (questionId to displayedOptionIndex)
            val updatedAnsweredIds = state.answeredQuestionIds + questionId
            val allAnswered = state.questions.isEmpty() || state.questions.all { updatedAnsweredIds.contains(it.id) }

            _uiState.value = state.copy(
                questionAnswers = updatedAnswers,
                displayedSelectedOptions = updatedDisplayed,
                answeredQuestionIds = updatedAnsweredIds,
                allQuestionsAnswered = allAnswered,
                completionBlocked = false
            )
        }
    }

    fun dismissCompletion(lessonId: String): Boolean {
        val state = _uiState.value
        if (state !is LessonUiState.Success || state.lesson.id != lessonId || state.completionEvent?.lessonId != lessonId)
            return false
        _uiState.value = state.copy(completionEvent = null)
        return true
    }

    /** Checks the exact live celebration before its explicit Continue action is handled. */
    fun isCurrentCelebration(event: LessonCompletionEvent, nextLessonId: String?): Boolean {
        val state = _uiState.value as? LessonUiState.Success ?: return false
        return state.loadingLessonId == null && state.completionEvent == event && state.lesson.id == event.lessonId &&
            state.nextLessonId == nextLessonId && lessonAccessService?.isActive(currentSession, event.lessonId) == true
    }

    fun markLessonCompleted() {
        val state = _uiState.value
        if (state is LessonUiState.Success && state.loadingLessonId == null &&
            lessonAccessService?.isActive(currentSession, state.lesson.id) == true) {
            if (!state.allQuestionsAnswered) {
                _uiState.value = state.copy(completionBlocked = true)
                return
            }

            if (state.isCompleted) {
                if (state.completionError) _uiState.value = state.copy(completionError = false)
                return
            }
            try {
                when (val result = progressRepository.markLessonCompleted(state.lesson.id, state.lesson.xp)) {
                    is CompletionResult.Completed -> {
                        if (result.lessonId != state.lesson.id) throw IllegalStateException("Unexpected completion result")
                        try { progressRepository.recordStudyDay() }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { /* A streak storage failure must not undo lesson completion. */ }
                        _uiState.value = state.copy(isCompleted = true, completionBlocked = false, completionError = false,
                            completionEvent = LessonCompletionEvent(result.lessonId, result.xpAwarded))
                        // Completion has already been persisted; advertising accounting cannot undo it.
                        try { currentSession?.let { confirmedLessonSink?.submit(it, result) } } catch (_: Exception) { }
                    }
                    CompletionResult.AlreadyCompleted -> _uiState.value = state.copy(isCompleted = true,
                        completionBlocked = false, completionError = false, completionEvent = null)
                    CompletionResult.Unconfirmed -> _uiState.value = state.copy(completionError = true)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { _uiState.value = state.copy(completionError = true) }
        }
    }

}

internal data class ShuffledQuestionResult(
    val question: Question,
    val originalOptionIndices: List<Int>
)

internal fun prepareLessonQuestions(
    rawQuestions: List<Question>,
    shuffleQuestionOrder: (List<Question>) -> List<Question> = { it.shuffled() }
): List<Question> = prepareLessonQuestionsWithMapping(rawQuestions, shuffleQuestionOrder).map { it.question }

internal fun prepareLessonQuestionsWithMapping(
    rawQuestions: List<Question>,
    shuffleQuestionOrder: (List<Question>) -> List<Question> = { it.shuffled() }
): List<ShuffledQuestionResult> = shuffleQuestionOrder(rawQuestions).map(::shuffleQuestionOptionsWithMapping)

internal fun shuffleQuestionOptions(question: Question): Question =
    shuffleQuestionOptionsWithMapping(question).question

internal fun shuffleQuestionOptionsWithMapping(question: Question): ShuffledQuestionResult {
    if (question.type == QuestionType.TRUE_FALSE) {
        val identityIndices = question.options.indices.toList()
        return ShuffledQuestionResult(question, identityIndices)
    }

    val indexedOptions = question.options.mapIndexed { index, text -> index to text }
    val shuffled = indexedOptions.shuffled()
    val newCorrectIndex = shuffled.indexOfFirst { it.first == question.correctOptionIndex }
    val shuffledQuestion = question.copy(
        options = shuffled.map { it.second },
        correctOptionIndex = if (newCorrectIndex != -1) newCorrectIndex else question.correctOptionIndex
    )
    val originalIndices = shuffled.map { it.first }
    return ShuffledQuestionResult(shuffledQuestion, originalIndices)
}
