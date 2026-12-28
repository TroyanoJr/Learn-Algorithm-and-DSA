package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonRouteAuthorizer
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.data.repository.SettingsProgressRepository
import com.example.learndsandalgorithm.core.advertising.ConfirmedLessonSink
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.model.QuestionDifficulty
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.model.TopicLevel
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FakeContentRepository(
    private val lessonMap: Map<String, Lesson> = emptyMap(),
    private val lessonContentMap: Map<String, String> = emptyMap(),
    private val lessonQuestionsMap: Map<String, List<Question>> = emptyMap()
) : ContentRepository {

    override suspend fun getTopics() = lessonMap.values.map { it.topicId }.distinct().mapIndexed { index, id ->
        Topic(id, id, TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, index)
    }
    override suspend fun getLessonsByTopic(topicId: String) = lessonMap.values.filter { it.topicId == topicId }
    override suspend fun getLessonById(id: String) = lessonMap[id]
    override suspend fun getLessonContent(lesson: Lesson) = lessonContentMap[lesson.id] ?: ""
    override suspend fun getQuestionsByTopic(topicId: String) = emptyList<Question>()
    override suspend fun getQuestionsByLessonId(lessonId: String) = lessonQuestionsMap[lessonId] ?: emptyList()
}

private class TestLessonViewModel(content: ContentRepository, progress: ProgressRepository, mainDispatcher: CoroutineDispatcher,
    sink: ConfirmedLessonSink? = null) {
    private val storage = object : MonetizationStorage {
        override fun read(): String? = null
        override fun write(record: String) = Unit
    }
    private val access = LessonAccessService(content, MonetizationRepository(content, storage))
    private val authorizer = LessonRouteAuthorizer(access)
    private val model = LessonViewModel(content, progress, mainDispatcher, access, sink)
    val uiState get() = model.uiState
    suspend fun loadLesson(id: String) {
        val result = authorizer.request(id) as LessonRouteResult.Opened
        model.loadLesson(id, result.session)
    }
    fun selectQuestionAnswer(id: String, option: Int) = model.selectQuestionAnswer(id, option)
    fun markLessonCompleted() = model.markLessonCompleted()
    fun dismissCompletion(id: String) = model.dismissCompletion(id)
    fun isCurrentCelebration(event: LessonCompletionEvent, next: String?) = model.isCurrentCelebration(event, next)
    fun closeSession() = authorizer.close()
}

class LessonViewModelTest {

    @Test fun revisitingCompletedLessonNeverRecordsAnotherDayOrXp() = runBlocking {
        val clock = object : com.example.learndsandalgorithm.data.repository.StudyClock {
            var day = 0L
            override fun nowMillis() = day * 86_400_000L
            override fun localDay(epochMillis: Long) = epochMillis / 86_400_000L
            override fun snapshotLocalDay(): (Long) -> Long = { it / 86_400_000L }
        }
        val progress = SettingsProgressRepository(MapSettings(), clock)
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val first = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        first.loadLesson(testLesson.id)
        first.markLessonCompleted()
        assertEquals(1, progress.currentStudyStreak())
        clock.day = 1
        first.markLessonCompleted()
        assertEquals(1, progress.currentStudyStreak())
        val reopened = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        reopened.loadLesson(testLesson.id)
        assertEquals(1, progress.currentStudyStreak())
        reopened.markLessonCompleted()
        reopened.markLessonCompleted()
        assertEquals(1, progress.currentStudyStreak())
        clock.day = 2
        assertEquals(0, progress.currentStudyStreak())
        assertEquals(testLesson.xp, progress.getTotalXp())
    }

    @Test fun staleLessonStateWithAlreadyCompletedResultDoesNotRecordStudy() = runBlocking {
        val delegate = SettingsProgressRepository(MapSettings())
        var studyCalls = 0
        val progress = object : ProgressRepository by delegate {
            override fun recordStudyDay(): Boolean { studyCalls++; return delegate.recordStudyDay() }
        }
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val model = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        delegate.markLessonCompleted(testLesson.id, testLesson.xp)
        model.markLessonCompleted()
        assertTrue((model.uiState.value as LessonUiState.Success).isCompleted)
        assertEquals(0, studyCalls)
        assertEquals(0, delegate.currentStudyStreak())
        assertEquals(testLesson.xp, delegate.getTotalXp())
    }

    private val testLesson = Lesson(
        id = "lesson_arrays_1",
        topicId = "arrays",
        title = "Introduction to Arrays",
        order = 1,
        xp = 50,
        contentPath = "files/lessons/lesson_arrays_1.md"
    )

    private val q1 = Question(
        id = "q1",
        topicId = "arrays",
        lessonId = "lesson_arrays_1",
        statement = "What is index 0?",
        options = listOf("First element", "Second element", "Third element", "Fourth element"),
        correctOptionIndex = 0,
        explanation = "Arrays use 0-based indexing.",
        difficulty = QuestionDifficulty.EASY
    )

    private val q2 = Question(
        id = "q2",
        topicId = "arrays",
        lessonId = "lesson_arrays_1",
        statement = "What is time complexity of access?",
        options = listOf("O(N)", "O(1)", "O(log N)", "O(N^2)"),
        correctOptionIndex = 1,
        explanation = "Direct memory indexing gives O(1) access.",
        difficulty = QuestionDifficulty.EASY
    )

    @Test
    fun firstCompletionEmitsOnceAndReviewDismisses() = runBlocking {
        val progress = SettingsProgressRepository(MapSettings())
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val model = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        assertEquals(null, (model.uiState.value as LessonUiState.Success).completionEvent)
        model.markLessonCompleted()
        val event = requireNotNull((model.uiState.value as LessonUiState.Success).completionEvent)
        assertEquals(LessonCompletionEvent(testLesson.id, testLesson.xp), event)
        assertTrue(model.isCurrentCelebration(event, null))
        assertFalse(model.isCurrentCelebration(event, "unexpected-next"))
        assertFalse(model.isCurrentCelebration(event.copy(lessonId = "wrong"), null))
        model.markLessonCompleted()
        assertEquals(event, (model.uiState.value as LessonUiState.Success).completionEvent)
        assertTrue(model.dismissCompletion(testLesson.id))
        assertFalse(model.isCurrentCelebration(event, null))
        assertFalse(model.dismissCompletion(testLesson.id))
        model.markLessonCompleted()
        assertEquals(null, (model.uiState.value as LessonUiState.Success).completionEvent)
        assertEquals(testLesson.xp, progress.getTotalXp())
        val reopened = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        reopened.loadLesson(testLesson.id)
        assertEquals(null, (reopened.uiState.value as LessonUiState.Success).completionEvent)
    }

    @Test
    fun confirmedCompletionIsSubmittedOnceAndAccountingFailureDoesNotUndoXp() = runBlocking {
        val progress = SettingsProgressRepository(MapSettings())
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val received = mutableListOf<String>()
        val sink = ConfirmedLessonSink { session, completion ->
            assertEquals(session.lesson.id, completion.lessonId)
            received.add(completion.lessonId)
            error("advertising accounting unavailable")
        }
        val model = TestLessonViewModel(content, progress, Dispatchers.Unconfined, sink)
        model.loadLesson(testLesson.id)
        model.markLessonCompleted(); model.markLessonCompleted()
        assertEquals(listOf(testLesson.id), received)
        assertEquals(testLesson.xp, progress.getTotalXp())
        assertTrue((model.uiState.value as LessonUiState.Success).isCompleted)
        assertEquals(LessonCompletionEvent(testLesson.id, testLesson.xp), (model.uiState.value as LessonUiState.Success).completionEvent)
    }

    @Test
    fun celebrationContinueCannotUseAClosedLessonSession() = runBlocking {
        val progress = SettingsProgressRepository(MapSettings())
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val model = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        model.markLessonCompleted()
        val event = requireNotNull((model.uiState.value as LessonUiState.Success).completionEvent)
        assertTrue(model.isCurrentCelebration(event, null))
        model.closeSession()
        assertFalse(model.isCurrentCelebration(event, null))
    }

    @Test
    fun failedPersistenceDoesNotCelebrate() = runBlocking {
        val delegate = SettingsProgressRepository(MapSettings())
        var fail = true
        val failing = object : ProgressRepository by delegate {
            override fun completeLessonStudy(lessonId: String, xp: Int): com.example.learndsandalgorithm.data.repository.CompletionResult {
                if (fail) error("write failed")
                return delegate.completeLessonStudy(lessonId, xp)
            }
        }
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val model = TestLessonViewModel(content, failing, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        model.markLessonCompleted()
        val state = model.uiState.value as LessonUiState.Success
        assertFalse(state.isCompleted)
        assertEquals(null, state.completionEvent)
        assertTrue(state.completionError)
        assertEquals(0, delegate.currentStudyStreak())
        fail = false
        model.markLessonCompleted()
        val recovered = model.uiState.value as LessonUiState.Success
        assertTrue(recovered.isCompleted)
        assertFalse(recovered.completionError)
        assertEquals(LessonCompletionEvent(testLesson.id, testLesson.xp), recovered.completionEvent)
        assertEquals(1, delegate.currentStudyStreak())
    }

    @Test
    fun unconfirmedCompletionCanRecoverWithoutFalseCelebration() = runBlocking {
        val delegate = SettingsProgressRepository(MapSettings())
        var attempts = 0
        val uncertain = object : ProgressRepository by delegate {
            override fun completeLessonStudy(lessonId: String, xp: Int): com.example.learndsandalgorithm.data.repository.CompletionResult {
                attempts++
                if (attempts == 1) {
                    delegate.completeLessonStudy(lessonId, xp)
                    return com.example.learndsandalgorithm.data.repository.CompletionResult.Unconfirmed
                }
                return delegate.completeLessonStudy(lessonId, xp)
            }
        }
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson))
        val model = TestLessonViewModel(content, uncertain, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        model.markLessonCompleted()
        assertTrue((model.uiState.value as LessonUiState.Success).completionError)
        model.markLessonCompleted()
        val recovered = model.uiState.value as LessonUiState.Success
        assertTrue(recovered.isCompleted)
        assertFalse(recovered.completionError)
        assertEquals(null, recovered.completionEvent)
        assertEquals(testLesson.xp, delegate.getTotalXp())
    }

    @Test
    fun incorrectAnswersStillPermitOneCompletionEvent() = runBlocking {
        val progress = SettingsProgressRepository(MapSettings())
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2)))
        val model = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        model.markLessonCompleted()
        assertEquals(null, (model.uiState.value as LessonUiState.Success).completionEvent)
        val questions = (model.uiState.value as LessonUiState.Success).questions
        questions.forEach { model.selectQuestionAnswer(it.id, (it.correctOptionIndex + 1) % it.options.size) }
        model.markLessonCompleted()
        assertEquals(LessonCompletionEvent(testLesson.id, testLesson.xp),
            (model.uiState.value as LessonUiState.Success).completionEvent)
    }

    @Test
    fun completionEventDoesNotCrossLessonBoundaries() = runBlocking {
        val other = testLesson.copy(id = "lesson_arrays_2", title = "Next", order = 2)
        val progress = SettingsProgressRepository(MapSettings())
        val content = FakeContentRepository(lessonMap = mapOf(testLesson.id to testLesson, other.id to other))
        val model = TestLessonViewModel(content, progress, Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        model.markLessonCompleted()
        assertEquals(testLesson.id, (model.uiState.value as LessonUiState.Success).completionEvent?.lessonId)
        model.loadLesson(other.id)
        assertEquals(other.id, (model.uiState.value as LessonUiState.Success).lesson.id)
        assertEquals(null, (model.uiState.value as LessonUiState.Success).completionEvent)
        model.dismissCompletion(testLesson.id)
        assertEquals(null, (model.uiState.value as LessonUiState.Success).completionEvent)
    }

    @Test
    fun answeringCorrectlyDoesNotAwardLessonXpUntilCompletion() = runBlocking {
        val progress = SettingsProgressRepository(MapSettings())
        val content = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        )
        val model = TestLessonViewModel(content, progress, mainDispatcher = Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        val questions = (model.uiState.value as LessonUiState.Success).questions
        model.selectQuestionAnswer(questions[0].id, questions[0].correctOptionIndex)
        assertFalse((model.uiState.value as LessonUiState.Success).allQuestionsAnswered)
        model.selectQuestionAnswer(questions[1].id, questions[1].correctOptionIndex)
        val state = model.uiState.value as LessonUiState.Success
        assertTrue(state.questions.all { state.displayedSelectedOptions[it.id] == it.correctOptionIndex })
        assertEquals(0, progress.getTotalXp())
        assertFalse(progress.getCompletedLessonIds().contains(testLesson.id))
        model.markLessonCompleted()
        model.markLessonCompleted()
        assertEquals(testLesson.xp, progress.getTotalXp())
    }

    @Test
    fun celebrationFollowsActualAnswerSubmissionRegardlessOfCorrectness() = runBlocking {
        val q3 = q1.copy(id = "q3")
        val cases = listOf(listOf(true, true, true), listOf(false, false, false), listOf(true, false, true))
        cases.forEach { correct ->
            val progress = SettingsProgressRepository(MapSettings())
            val model = TestLessonViewModel(FakeContentRepository(
                lessonMap = mapOf(testLesson.id to testLesson),
                lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2, q3))
            ), progress, mainDispatcher = Dispatchers.Unconfined)
            model.loadLesson(testLesson.id)
            val questions = (model.uiState.value as LessonUiState.Success).questions
            var celebrated = false
            listOf(2, 0, 1).forEachIndexed { index, questionIndex ->
                val before = model.uiState.value as LessonUiState.Success
                val question = questions[questionIndex]
                val answer = if (correct[index]) question.correctOptionIndex else (question.correctOptionIndex + 1) % question.options.size
                model.selectQuestionAnswer(question.id, answer)
                val after = model.uiState.value as LessonUiState.Success
                val event = shouldCelebrateLessonQuiz(before, after, testLesson.id, celebrated)
                assertEquals(index == 2, event)
                celebrated = celebrated || event
            }
            val completed = model.uiState.value as LessonUiState.Success
            model.selectQuestionAnswer(questions.first().id, questions.first().correctOptionIndex)
            assertFalse(shouldCelebrateLessonQuiz(completed, model.uiState.value as LessonUiState.Success, testLesson.id, celebrated))
            assertEquals(0, progress.getTotalXp())
        }
    }

    @Test
    fun celebrationResumesPartialProgressAndIsolatesLessons() = runBlocking {
        val progress = SettingsProgressRepository(MapSettings())
        progress.saveQuestionAnswer(testLesson.id, q1.id, 0)
        val model = TestLessonViewModel(FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        ), progress, mainDispatcher = Dispatchers.Unconfined)
        model.loadLesson(testLesson.id)
        val before = model.uiState.value as LessonUiState.Success
        val remaining = before.questions.single { it.id == q2.id }
        model.selectQuestionAnswer(remaining.id, remaining.correctOptionIndex)
        val after = model.uiState.value as LessonUiState.Success
        assertTrue(shouldCelebrateLessonQuiz(before, after, testLesson.id, false))
        assertFalse(shouldCelebrateLessonQuiz(before, after, "another_lesson", false))
        assertFalse(shouldCelebrateLessonQuiz(before, after, testLesson.id, true))
        assertFalse(shouldCelebrateLessonQuiz(after, after, testLesson.id, false))
        assertFalse(shouldCelebrateLessonQuiz(null, after, testLesson.id, false))
        assertFalse(shouldCelebrateLessonQuiz(before, after.copy(questions = emptyList()), testLesson.id, false))
        val reopened = TestLessonViewModel(FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson), lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        ), progress, mainDispatcher = Dispatchers.Unconfined)
        reopened.loadLesson(testLesson.id)
        val restored = reopened.uiState.value as LessonUiState.Success
        assertFalse(shouldCelebrateLessonQuiz(restored, restored, testLesson.id, false))
    }

    @Test
    fun testDetectIncompleteQuestionProgress() = runBlocking {
        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        )
        val progressRepo = SettingsProgressRepository(MapSettings())
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        val state = viewModel.uiState.value as LessonUiState.Success
        assertFalse(state.allQuestionsAnswered, "Lesson with unanswered questions should not be marked allQuestionsAnswered")
        assertEquals(0, state.answeredQuestionIds.size)
    }

    @Test
    fun testDetectCompleteQuestionProgress() = runBlocking {
        val settings = MapSettings()
        val progressRepo = SettingsProgressRepository(settings)
        progressRepo.saveQuestionAnswer(testLesson.id, q1.id, 0)
        progressRepo.saveQuestionAnswer(testLesson.id, q2.id, 1)

        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        )
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        val state = viewModel.uiState.value as LessonUiState.Success
        assertTrue(state.allQuestionsAnswered, "Lesson with all questions answered should have allQuestionsAnswered = true")
        assertEquals(setOf(q1.id, q2.id), state.answeredQuestionIds)
    }

    @Test
    fun testZeroQuestionsLessonAutoSatisfiesRequirement() = runBlocking {
        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to emptyList())
        )
        val progressRepo = SettingsProgressRepository(MapSettings())
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        val state = viewModel.uiState.value as LessonUiState.Success
        assertTrue(state.allQuestionsAnswered, "Lesson with zero questions automatically satisfies question completion")
    }

    @Test
    fun testBlockingLessonCompletionWhenUnansweredQuestionsRemain() = runBlocking {
        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        )
        val progressRepo = SettingsProgressRepository(MapSettings())
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        viewModel.markLessonCompleted()

        val state = viewModel.uiState.value as LessonUiState.Success
        assertTrue(state.completionBlocked, "Completion attempt should set completionBlocked = true")
        assertFalse(state.isCompleted, "Lesson should not be marked completed")
        assertFalse(progressRepo.getCompletedLessonIds().contains(testLesson.id), "Completed lesson ID should not be stored in repository")
        assertEquals(0, progressRepo.getTotalXp(), "XP should not be awarded")
    }

    @Test
    fun testAllowCompletionAfterAllQuestionsAreAnswered() = runBlocking {
        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        )
        val progressRepo = SettingsProgressRepository(MapSettings())
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        // Select answers for both questions
        viewModel.selectQuestionAnswer(q1.id, 0)
        viewModel.selectQuestionAnswer(q2.id, 1)

        val stateBefore = viewModel.uiState.value as LessonUiState.Success
        assertTrue(stateBefore.allQuestionsAnswered)

        viewModel.markLessonCompleted()

        val stateAfter = viewModel.uiState.value as LessonUiState.Success
        assertTrue(stateAfter.isCompleted)
        assertFalse(stateAfter.completionBlocked)
        assertTrue(progressRepo.getCompletedLessonIds().contains(testLesson.id))
        assertEquals(50, progressRepo.getTotalXp(), "XP should be awarded upon completion")
    }

    @Test
    fun testPreservingPreviouslyCompletedLessons() = runBlocking {
        val settings = MapSettings()
        val progressRepo = SettingsProgressRepository(settings)
        progressRepo.markLessonCompleted(testLesson.id, 50)

        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to listOf(q1, q2))
        )
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        val state = viewModel.uiState.value as LessonUiState.Success
        assertTrue(state.isCompleted, "Previously completed lesson must remain isCompleted = true")
    }

    @Test
    fun testPreventingDuplicateXpAwards() = runBlocking {
        val contentRepo = FakeContentRepository(
            lessonMap = mapOf(testLesson.id to testLesson),
            lessonQuestionsMap = mapOf(testLesson.id to emptyList())
        )
        val progressRepo = SettingsProgressRepository(MapSettings())
        val viewModel = TestLessonViewModel(contentRepo, progressRepo, mainDispatcher = Dispatchers.Unconfined)

        viewModel.loadLesson(testLesson.id)

        viewModel.markLessonCompleted()
        viewModel.markLessonCompleted() // Repeated completion call

        assertEquals(50, progressRepo.getTotalXp(), "Repeated completion calls should not award duplicate XP")
    }

    @Test
    fun testRestoringAnswerAfterOptionShuffling() {
        val rawQ = Question(
            id = "q1",
            topicId = "arrays",
            statement = "Sample Question",
            options = listOf("Option A", "Option B", "Option C", "Option D"),
            correctOptionIndex = 0,
            explanation = "Ex",
            difficulty = QuestionDifficulty.EASY
        )

        val prepared1 = prepareLessonQuestionsWithMapping(
            rawQuestions = listOf(rawQ),
            shuffleQuestionOrder = { it }
        )
        val result1 = prepared1.first()

        val displayedChoice = 1 // User taps 2nd option in session 1
        val originalChoice = result1.originalOptionIndices[displayedChoice]

        val prepared2 = prepareLessonQuestionsWithMapping(
            rawQuestions = listOf(rawQ),
            shuffleQuestionOrder = { it }
        )
        val result2 = prepared2.first()

        val restoredDisplayedChoice = result2.originalOptionIndices.indexOf(originalChoice)
        val restoredOptionText = result2.question.options[restoredDisplayedChoice]

        assertEquals(
            result1.question.options[displayedChoice],
            restoredOptionText,
            "Restored answer text must match the user's selected choice regardless of option reshuffling"
        )
    }
}
