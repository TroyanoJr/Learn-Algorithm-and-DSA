package com.example.learndsandalgorithm.presentation.practice

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptEvents
import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.learn.CurriculumTestActivity
import com.russhwolf.settings.MapSettings
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class)
class PracticeSummaryUiTest {
    private class Fixture {
        val topics = listOf(
            "introduction_ds" to "Introduction", "arrays" to "Arrays", "linked_list" to "Linked List",
            "stack" to "Stack", "queues" to "Queues", "hash_tables" to "Hash Tables", "trees" to "Trees",
            "heap" to "Heap", "graphs" to "Graphs", "introduction_algo" to "Introduction",
            "linear_search" to "Searching", "sorting" to "Sorting", "brute_force" to "Brute Force",
            "iteration_recursion" to "Iteration & Recursion", "divide_conquer" to "Divide and Conquer",
            "greedy" to "Greedy", "backtracking" to "Backtracking", "dynamic_programming" to "Dynamic Programming",
            "branch_bound" to "Branch and Bound"
        ).mapIndexed { i, (id, name) -> Topic(id, name, if (i < 9) TopicCategory.DATA_STRUCTURES else TopicCategory.ALGORITHMS, TopicLevel.FOUNDATION, i) }
        var questionsAvailable = true
        val content = object : ContentRepository {
            override suspend fun getTopics() = topics
            override suspend fun getLessonsByTopic(topicId: String): List<Lesson> = emptyList()
            override suspend fun getLessonById(id: String): Lesson? = null
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = topics.filter { questionsAvailable && it.id == topicId }.map {
                Question("test-${it.id}", it.id, "A question about ${it.title}", listOf("Correct answer", "Wrong answer"), 0,
                    "A test explanation", QuestionDifficulty.EASY)
            }
            override suspend fun getQuestionsByLessonId(lessonId: String): List<Question> = emptyList()
        }
        val settings = MapSettings()
        val repo = SettingsProgressRepository(settings)
        val store = repo.practiceHistory
        val availability = QuizAvailability(content, QuestionAccessResolver(content,
            MonetizationRepository(content, object : MonetizationStorage {
                private var value: String? = null
                override fun read() = value
                override fun write(record: String) { value = record }
            })))
        var studyCalls = 0
        val completed = mutableListOf<String>()
        val started = mutableListOf<String>()
        val events = object : PracticeAttemptEvents {
            override fun started(attemptId: String, questionIds: List<String>) { started.add(attemptId) }
            override fun restored(attemptId: String, questionIds: List<String>, restorationOwner: Any, previousOwner: Any?) = Unit
            override fun answered(attemptId: String, questionId: String, screenOwner: Any) = Unit
            override fun completed(attemptId: String, screenOwner: Any) { completed.add(attemptId) }
            override fun abandoned(attemptId: String, screenOwner: Any) = Unit
        }
        fun study() { studyCalls++; repo.recordStudyDay() }
    }

    @Test fun recommendationOpensGroupedSelectionHighlightsAndCompletesRealTopicResult() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        val old = PracticeHistoryTicket(f.store.nextGeneration(), "old-test-attempt", "branch_bound", 2)
        assertTrue(f.store.beginFresh(old))
        assertTrue(f.store.complete(old, PracticeResult(old.attemptId, old.topicId, 0, 2, 100L)))
        var quiz by mutableStateOf(false)
        var recommended by mutableStateOf<String?>(null)
        setContent {
            MaterialTheme {
                if (quiz) TopicQuizFlow(f.content, f.availability, recommendedTopicId = recommended,
                    practiceHistory = f.store, practiceAttemptEvents = f.events, onStudyCompleted = { f.study() },
                    onBackToPractice = { quiz = false; recommended = null })
                else PracticeScreen(f.content, f.availability, practiceHistory = f.store,
                    onOpenTopicQuiz = { recommended = null; quiz = true }, onOpenRecommendedQuiz = { recommended = it; quiz = true })
            }
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Branch and Bound · Topic Quiz").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("practice-recommendation").performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("CHOOSE A TOPIC").fetchSemanticsNodes().isNotEmpty() }
        // Both group counts and the current accessible count are real; navigation never auto-starts.
        onNodeWithText("9 topics").assertExists()
        onNodeWithText("10 topics").assertExists()
        waitForIdle()
        onNodeWithTag("topic-quiz-branch_bound").assertIsSelected().assertIsDisplayed()
        onNodeWithTag("topic-quiz-branch_bound").performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Correct answer").performScrollTo().performClick()
        onNodeWithText("Finish Quiz ➔").assertIsDisplayed().performClick()
        onNodeWithText("PRACTICE · QUIZ RESULT").assertExists()
        runOnIdle {
            val snapshot = f.store.snapshot()
            assertEquals(2, snapshot.recent.size)
            assertEquals("branch_bound", snapshot.recent.first().topicId)
            assertEquals(1, snapshot.recent.first().correct)
            assertEquals(1, snapshot.recent.first().total)
            assertEquals(1, f.studyCalls)
            assertEquals(f.started.single(), f.completed.single())
            assertEquals(snapshot.recent.first(), snapshot.best["branch_bound"])
        }
        onNodeWithText("Back to Practice").performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Recent Practice").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("recent-practice").performScrollTo().assertIsDisplayed()
        onNodeWithText("1/1").assertExists()
        runOnIdle { assertEquals(2, f.store.snapshot().recent.size) }
    }

    @Test fun quickQuizRecordsOnceWithoutTopicBestOrExtraStudyAndAdEvents() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        setContent { MaterialTheme { TopicQuizFlow(f.content, f.availability, quickQuiz = true, practiceHistory = f.store,
            practiceAttemptEvents = f.events, onStudyCompleted = { f.study() }, onBackToPractice = {}) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        repeat(8) { i ->
            onNodeWithText("Correct answer").performScrollTo().performClick()
            onNodeWithText(if (i == 7) "Finish Quiz ➔" else "Next Question ➔").assertIsDisplayed().performClick()
        }
        onNodeWithText("PRACTICE · QUIZ RESULT").assertExists()
        runOnIdle {
            val snapshot = f.store.snapshot()
            assertEquals(1, snapshot.recent.size)
            val result = snapshot.recent.single()
            assertNull(result.topicId)
            assertEquals(8, result.correct); assertEquals(8, result.total)
            assertTrue(snapshot.best.isEmpty())
            assertEquals(f.started.single(), f.completed.single())
            assertEquals(1, f.studyCalls)
        }
        onNodeWithText("Try Again").performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        runOnIdle {
            assertEquals(1, f.store.snapshot().recent.size)
            assertEquals(2, f.started.distinct().size)
            assertEquals(1, f.completed.size)
            assertEquals(1, f.studyCalls)
        }
    }
    @Test fun availableModeCardsAndArrowsOpenDirectlyWithoutInformationDialog() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        var destination by mutableStateOf("")
        val routes = mutableListOf<String>()
        setContent { MaterialTheme {
            if (destination.isEmpty()) PracticeScreen(f.content, f.availability,
                onOpenTopicQuiz = { routes.add("topic"); destination = "topic" },
                onOpenQuickQuiz = { routes.add("quick"); destination = "quick" })
            else androidx.compose.material3.Text("Destination: $destination")
        } }
        for ((tag, route) in listOf(
            "practice-mode-topic_quiz" to "topic", "practice-mode-arrow-topic_quiz" to "topic",
            "practice-mode-quick_quiz" to "quick", "practice-mode-arrow-quick_quiz" to "quick"
        )) {
            waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Practice modes").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag(tag, useUnmergedTree = true).performScrollTo().performClick()
            waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Destination: $route").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithText("Start Topic Quiz").assertDoesNotExist()
            onNodeWithText("Start Quick Quiz").assertDoesNotExist()
            runOnIdle { destination = "" }
        }
        runOnIdle { assertEquals(listOf("topic", "topic", "quick", "quick"), routes) }
    }

    @Test fun directStartRechecksAvailabilityAndPredictionRemainsComingSoon() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        var starts = 0
        setContent { MaterialTheme { PracticeScreen(f.content, f.availability,
            onOpenTopicQuiz = { starts++ }, onOpenQuickQuiz = { starts++ }) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Practice modes").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("practice-mode-algorithm_prediction", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        onNodeWithText("Algorithm Prediction").assertExists()
        onNodeWithText("Challenges").assertDoesNotExist()
        onNodeWithTag("practice-mode-arrow-algorithm_prediction", useUnmergedTree = true).assertIsNotEnabled()
        // The displayed availability is still valid, but the canonical pool changes before the tap.
        runOnIdle { f.questionsAvailable = false }
        onNodeWithTag("practice-mode-topic_quiz", useUnmergedTree = true).performScrollTo().performClick()
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("0 available modes").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Start Topic Quiz").assertDoesNotExist()
        onNodeWithTag("practice-mode-quick_quiz", useUnmergedTree = true).performScrollTo().performClick()
        waitForIdle()
        onNodeWithText("Start Quick Quiz").assertDoesNotExist()
        runOnIdle { assertEquals(0, starts) }
    }

    @Test fun guardedTopicFinalizationRecordsStudyAndPreservesHistoryAndAdEvents() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        setContent { MaterialTheme { TopicQuizFlow(f.content, f.availability, initialTopicId = "arrays",
            practiceHistory = f.store, studyRepository = f.repo, practiceAttemptEvents = f.events, onBackToPractice = {}) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        runOnIdle { assertEquals(0, f.repo.currentStudyStreak()); assertTrue(f.store.snapshot().recent.isEmpty()) }
        onNodeWithText("Correct answer").performScrollTo().performClick()
        onNodeWithText("Finish Quiz ➔").performClick()
        onNodeWithText("PRACTICE · QUIZ RESULT").assertExists()
        runOnIdle {
            assertEquals(1, f.repo.currentStudyStreak())
            assertEquals(1, f.store.snapshot().recent.size)
            assertEquals(f.started.single(), f.completed.single())
        }
        onNodeWithText("Review Answers").performScrollTo().performClick()
        runOnIdle { assertEquals(1, f.repo.currentStudyStreak()); assertEquals(1, f.completed.size) }
    }

    @Test fun guardedQuickFinalizationRecordsOneStudyDay() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        setContent { MaterialTheme { TopicQuizFlow(f.content, f.availability, quickQuiz = true,
            practiceHistory = f.store, studyRepository = f.repo, practiceAttemptEvents = f.events, onBackToPractice = {}) } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        repeat(8) { i ->
            onNodeWithText("Correct answer").performScrollTo().performClick()
            onNodeWithText(if (i == 7) "Finish Quiz ➔" else "Next Question ➔").performClick()
        }
        runOnIdle {
            assertEquals(1, f.repo.currentStudyStreak())
            assertEquals(1, f.store.snapshot().recent.size)
            assertEquals(f.started.single(), f.completed.single())
        }
    }

    @Test fun restoredUnfinishedQuickQuizUsesPersistedStudyAuthorizationWithoutNewStart() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        var visible by mutableStateOf(true)
        var repo by mutableStateOf(f.repo)
        setContent { MaterialTheme {
            val holder = rememberSaveableStateHolder()
            if (visible) holder.SaveableStateProvider("quiz") {
                TopicQuizFlow(f.content, f.availability, quickQuiz = true, practiceHistory = f.store,
                    studyRepository = repo, practiceAttemptEvents = f.events, onBackToPractice = {})
            }
        } }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("Correct answer").performScrollTo().performClick()
        onNodeWithText("Next Question ➔").performClick()
        runOnIdle { visible = false }
        waitForIdle()
        runOnIdle {
            AuthorizedQuizAttempt.clear()
            // No new study ticket; the saved UI must match the persisted binding.
            repo = SettingsProgressRepository(f.settings, storageIdentity = Any())
            visible = true
        }
        waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("Correct answer").fetchSemanticsNodes().isNotEmpty() }
        repeat(7) { i ->
            onNodeWithText("Correct answer").performScrollTo().performClick()
            onNodeWithText(if (i == 6) "Finish Quiz ➔" else "Next Question ➔").performClick()
        }
        onNodeWithText("PRACTICE · QUIZ RESULT").assertExists()
        runOnIdle {
            assertEquals(1, repo.currentStudyStreak())
            assertEquals(1, f.started.size)
            assertEquals(f.started.single(), f.completed.single())
            assertEquals(1, f.store.snapshot().recent.size)
        }
    }

}
