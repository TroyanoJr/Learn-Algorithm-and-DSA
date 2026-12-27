package com.example.learndsandalgorithm.presentation.practice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import android.content.res.Configuration
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.learn.CurriculumTestActivity
import com.example.learndsandalgorithm.presentation.learn.LessonDetailScreen
import com.example.learndsandalgorithm.presentation.learn.LessonViewModel
import com.example.learndsandalgorithm.presentation.learn.LessonUiState
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.runBlocking
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class)
class QuizViewportUiTest {
    private val prompt = "What is printed?\n\n```python\n" +
        (1..18).joinToString("\n") { "value_$it = $it" } + "\nprint(value_18)\n```"
    private val options = listOf("18", "17", "0", "No output")
    private val explanation = "The final assignment stores 18. " + "The earlier assignments do not modify that value. ".repeat(4).trimEnd()

    private fun SemanticsNodeInteraction.assertFullyVisibleWithoutScroll(): SemanticsNodeInteraction {
        val node = assertIsDisplayed().fetchSemanticsNode()
        var root = node.layoutInfo.coordinates
        while (root.parentLayoutCoordinates != null) root = requireNotNull(root.parentLayoutCoordinates)
        val full = root.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = false)
        val visible = root.localBoundingBoxOf(node.layoutInfo.coordinates, clipBounds = true)
        assertTrue(full.height > 0 && full.width > 0)
        assertTrue(visible.width + 1f >= full.width && visible.height + 1f >= full.height,
            "Fixed control clipped: full=$full visible=$visible")
        return this
    }

    @Test fun longCodeNavigationStaysVisibleInAllPracticeModes() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val q = QuizQuestionState("long-code", prompt, options, 0, explanation, QuestionType.CODE_OUTPUT)
        var mode by mutableStateOf(0)
        var answer by mutableStateOf<Int?>(null)
        var nextCalls = 0
        val expectedScale = InstrumentationRegistry.getArguments().getString("quizFontScale")?.toFloatOrNull() ?: 1f
        val expectedLandscape = InstrumentationRegistry.getArguments().getString("quizLandscape") == "true"
        var actualScale = 0f
        var actualOrientation = 0
        setContent {
            MaterialTheme {
                val scale = LocalDensity.current.fontScale
                val orientation = LocalConfiguration.current.orientation
                SideEffect { actualScale = scale; actualOrientation = orientation }
                BoxWithConstraints {
                    // A small bounded portrait window, or the real short landscape window.
                    val w = if (expectedLandscape) maxWidth else minOf(maxWidth, 320.dp)
                    val h = if (expectedLandscape) maxHeight else minOf(maxHeight, 440.dp)
                    Box(Modifier.size(w, h)) {
                        QuizQuestionScreen("Searching", if (mode == 0) 0 else 1, 2, q, answer,
                            isReviewMode = mode == 2, quickQuiz = mode == 1,
                            onSelectOption = { answer = it }, onNextQuestion = { nextCalls++ }, onBack = {})
                    }
                }
            }
        }
        onNodeWithTag("quiz-fixed-action").assertDoesNotExist()
        val body = onNodeWithTag("quiz-scroll-body", useUnmergedTree = true)
        val bounds = body.fetchSemanticsNode().layoutInfo.coordinates
        assertTrue(bounds.size.height > 0)
        assertTrue(body.fetchSemanticsNode().config.contains(SemanticsActions.ScrollBy))
        runOnIdle {
            assertTrue(kotlin.math.abs(actualScale - expectedScale) < .01f)
            assertEquals(if (expectedLandscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT, actualOrientation)
        }
        onNodeWithText("17").performScrollTo().performClick()
        onNodeWithTag("quiz-fixed-action").assertFullyVisibleWithoutScroll()
        // Feedback remains within the selected option, and can be reached by scrolling.
        onNodeWithText(explanation, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        onNodeWithTag("quiz-fixed-action").assertFullyVisibleWithoutScroll().performClick()
        runOnIdle { mode = 1; answer = null }
        onNodeWithTag("quiz-fixed-action").assertDoesNotExist()
        onNodeWithText("18").performScrollTo().performClick()
        onNodeWithText("Finish Quiz ➔").assertFullyVisibleWithoutScroll().performClick()
        runOnIdle { mode = 2; answer = 1 }
        onNodeWithText("Back to Results ➔").assertFullyVisibleWithoutScroll().performClick()
        runOnIdle { assertEquals(3, nextCalls); assertEquals(1, answer) }
    }

    private class Fixture(private val questionStatement: String, private val answers: List<String>, private val feedback: String) {
        val topic = Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 1)
        val lesson = Lesson("lesson_arrays_1", topic.id, "Fixture lesson", 1, 20, "fixture.md")
        val questions = (1..2).map { Question("practice-$it", topic.id, questionStatement, answers, 0, feedback, QuestionDifficulty.MEDIUM, type = QuestionType.CODE_OUTPUT) }
        val lessonQuestions = questions.map { it.copy(id = "lesson-${it.id}", lessonId = lesson.id) }
        val content = object : ContentRepository {
            override suspend fun getTopics() = listOf(topic)
            override suspend fun getLessonsByTopic(topicId: String) = if (topicId == topic.id) listOf(lesson) else emptyList()
            override suspend fun getLessonById(id: String) = lesson.takeIf { it.id == id }
            override suspend fun getLessonContent(lesson: Lesson) = "Fixture content."
            override suspend fun getQuestionsByTopic(topicId: String) = if (topicId == topic.id) questions else emptyList()
            override suspend fun getQuestionsByLessonId(lessonId: String) = if (lessonId == lesson.id) lessonQuestions else emptyList()
        }
        val storage = MapSettings()
        val progress = SettingsProgressRepository(storage)
        val monetization = MonetizationRepository(content, object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = Unit
        })
        val access = LessonAccessService(content, monetization)
        val availability = QuizAvailability(content, QuestionAccessResolver(content, monetization))
    }

    @Test fun actualPracticeFlowStayReviewRetryAndLeaveKeepAttemptSemantics() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture(prompt, options, explanation)
        var studyCalls = 0
        var back: (() -> Unit)? = null
        var show by mutableStateOf(true)
        setContent { MaterialTheme {
            val holder = rememberSaveableStateHolder()
            if (show) holder.SaveableStateProvider("practice-attempt") {
                TopicQuizFlow(f.content, f.availability,
                    practiceHistory = f.progress.practiceHistory, onStudyCompleted = { studyCalls++ },
                    onBackHandlerChanged = { back = it }, onBackToPractice = {})
            }
        } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag("topic-quiz-arrays").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("topic-quiz-arrays").performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("18").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("17").performScrollTo().performClick()
        runOnIdle { requireNotNull(back).invoke() }
        onNodeWithText("Stay").performClick()
        // Same-process saveable restoration: preserve the selected answer and genuine attempt ticket.
        runOnIdle { show = false }
        onNodeWithTag("quiz-fixed-action").assertDoesNotExist()
        runOnIdle { show = true }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag("quiz-fixed-action").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(explanation, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        onNodeWithTag("quiz-fixed-action").assertFullyVisibleWithoutScroll().performClick()
        onNodeWithTag("quiz-fixed-action").assertDoesNotExist()
        onNodeWithText("18").performScrollTo().performClick()
        onNodeWithText("Finish Quiz ➔").assertFullyVisibleWithoutScroll().performClick()
        onNodeWithText("PRACTICE · QUIZ RESULT").assertExists()
        runOnIdle { assertEquals(1, studyCalls); assertEquals(1, f.progress.practiceHistory.snapshot().recent.single().correct) }
        onNodeWithText("Review Answers").performScrollTo().performClick()
        onNodeWithTag("quiz-fixed-action").assertFullyVisibleWithoutScroll().performClick()
        onNodeWithText("Back to Results ➔").assertFullyVisibleWithoutScroll().performClick()
        runOnIdle { assertEquals(1, studyCalls); assertEquals(1, f.progress.practiceHistory.snapshot().recent.size) }
        onNodeWithText("Try Again").performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("18").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("quiz-fixed-action").assertDoesNotExist()
        runOnIdle { requireNotNull(back).invoke() }
        onNodeWithText("Leave").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithTag("topic-quiz-arrays").fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { assertEquals(1, studyCalls); assertEquals(1, f.progress.practiceHistory.snapshot().recent.size) }
    }

    @Test fun lessonQuizFixedActionsAndInlineFeedbackSurviveReopening() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture(prompt, options, explanation)
        val session = runBlocking { (LessonRouteAuthorizer(f.access).request(f.lesson.id) as LessonRouteResult.Opened).session }
        var vm by mutableStateOf(LessonViewModel(f.content, f.progress, lessonAccessService = f.access))
        var back: (() -> Unit)? = null
        setContent { MaterialTheme { androidx.compose.runtime.key(vm) {
            LessonDetailScreen(f.lesson.id, session, vm, onBack = {}, onBackHandlerChanged = { back = it })
        } } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Start Quiz ➔").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Start Quiz ➔").performScrollTo().performClick()
        val firstId = runOnIdle { (vm.uiState.value as LessonUiState.Success).questions.first().id }
        onNodeWithText("17").performScrollTo().performClick()
        onNodeWithText(explanation, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        onNodeWithTag("lesson-quiz-fixed-actions").assertFullyVisibleWithoutScroll()
        onNodeWithText("Next Question ›").assertFullyVisibleWithoutScroll().performClick()
        onNodeWithText("‹ Previous").assertFullyVisibleWithoutScroll().performClick()
        onNodeWithText(explanation, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        runOnIdle {
            requireNotNull(back).invoke()
            vm = LessonViewModel(f.content, SettingsProgressRepository(f.storage), lessonAccessService = f.access)
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Start Quiz ➔").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Start Quiz ➔").performScrollTo().performClick()
        val index = runOnIdle { (vm.uiState.value as LessonUiState.Success).questions.indexOfFirst { it.id == firstId } }
        repeat(index) { onNodeWithText("Next Question ›").assertFullyVisibleWithoutScroll().performClick() }
        onNodeWithText(explanation, useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        runOnIdle {
            assertEquals(1, SettingsProgressRepository(f.storage).getQuestionAnswers(f.lesson.id)[firstId])
        }
        // Lesson quiz still permits replacing an answer; practice does not.
        onNodeWithText("18").performScrollTo().performClick()
        runOnIdle { assertEquals(0, SettingsProgressRepository(f.storage).getQuestionAnswers(f.lesson.id)[firstId]) }
        onNodeWithTag("lesson-quiz-fixed-actions").assertFullyVisibleWithoutScroll()
    }
}
