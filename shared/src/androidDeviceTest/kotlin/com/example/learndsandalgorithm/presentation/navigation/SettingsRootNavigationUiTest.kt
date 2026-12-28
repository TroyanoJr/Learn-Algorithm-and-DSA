package com.example.learndsandalgorithm.presentation.navigation

import android.view.KeyEvent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.test.platform.app.InstrumentationRegistry
import com.example.learndsandalgorithm.data.repository.*
import com.example.learndsandalgorithm.presentation.home.HomeViewModel
import com.example.learndsandalgorithm.presentation.learn.CurriculumTestActivity
import com.example.learndsandalgorithm.presentation.learn.TopicLessonsScreen
import com.example.learndsandalgorithm.domain.model.FreeLessonCatalog
import kotlinx.coroutines.runBlocking
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.russhwolf.settings.MapSettings
import kotlin.math.abs
import kotlin.test.*
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class)
class SettingsRootNavigationUiTest {
    private class Fixture {
        // Real packaged topics, lessons and questions; isolated in-memory storage and no live billing/ad callbacks.
        val content = ContentRepositoryImpl()
        val progress = SettingsProgressRepository(MapSettings())
        val preferences = PlaybackPreferencesRepository(MapSettings())
        val monetization = MonetizationRepository(content, object : MonetizationStorage {
            private var record: String? = null
            override fun read() = record
            override fun write(record: String) { this.record = record }
        })
        val access = LessonAccessService(content, monetization, enforcementEnabled = true)
        val quiz = QuizAvailability(content, QuestionAccessResolver(content, monetization), enforcementEnabled = true)
        val home = HomeViewModel(content, progress, quiz, access)
        @Composable fun Root() {
            MaterialTheme { AppNavigation(home, content, progress, preferences, quiz, access, monetization) }
        }
    }

    private fun ComposeUiTest.awaitTag(tag: String) = waitUntil(timeoutMillis = 30_000) {
        onAllNodesWithTag(tag).fetchSemanticsNodes().size == 1
    }
    private fun ComposeUiTest.awaitText(text: String) = waitUntil(timeoutMillis = 30_000) {
        onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
    private fun ComposeUiTest.tab(tab: String, tag: String) {
        onNodeWithContentDescription(tab).performClick()
        awaitTag(tag)
    }
    private fun ComposeUiTest.openSettings() {
        waitUntil(timeoutMillis = 30_000) { onAllNodesWithContentDescription("Open settings").fetchSemanticsNodes().size == 1 }
        onNodeWithContentDescription("Open settings").assertIsDisplayed().performClick()
        onNodeWithContentDescription("Back from Settings").assertIsDisplayed()
        onNodeWithContentDescription("Home").assertDoesNotExist()
    }
    private fun ComposeUiTest.systemBack() {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitForIdle()
    }
    private fun ComposeUiTest.scrollValue(tag: String): Float =
        onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()

    private fun ComposeUiTest.awaitRestoredScroll(tag: String, expected: Float, tolerance: Float) {
        var observed: Float? = null
        try {
            waitUntil(timeoutMillis = 30_000) {
                observed = runCatching { scrollValue(tag) }.getOrNull()
                observed?.let { abs(it - expected) <= tolerance } == true
            }
        } catch (e: ComposeTimeoutException) {
            throw AssertionError("Scroll restoration failed for $tag: expected=$expected, observed=$observed, tolerance=$tolerance", e)
        }
    }

    @Test fun allThreeRootSettingsEntriesReturnToTheirOwnTab() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        setContent { f.Root() }
        awaitTag("root-home-scroll")
        openSettings()
        onNodeWithContentDescription("Back from Settings").performClick()
        awaitTag("root-home-scroll")
        tab("Learn", "root-learn-scroll")
        openSettings()
        systemBack()
        awaitTag("root-learn-scroll")
        onNodeWithTag("root-home-scroll").assertDoesNotExist()
        tab("Practice", "root-practice-scroll")
        openSettings()
        onNodeWithContentDescription("Back from Settings").performClick()
        awaitTag("root-practice-scroll")
        onNodeWithTag("root-home-scroll").assertDoesNotExist()
    }

    @Test fun settingsPremiumAndPassesReturnThroughSettingsToLearn() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        setContent { f.Root() }
        awaitTag("root-home-scroll")
        tab("Learn", "root-learn-scroll")
        openSettings()
        awaitText("Upgrade to Premium")
        onNodeWithText("Upgrade to Premium").performScrollTo().performClick()
        onNodeWithContentDescription("Close Premium").assertIsDisplayed().performClick()
        onNodeWithContentDescription("Back from Settings").assertIsDisplayed()
        awaitText("My Passes")
        onNodeWithText("My Passes").performScrollTo().performClick()
        awaitText("Explore Premium")
        onNodeWithText("Explore Premium").performScrollTo().performClick()
        onNodeWithContentDescription("Close Premium").assertIsDisplayed().performClick()
        awaitText("My Passes")
        onNodeWithText("‹ Back").performClick()
        onNodeWithContentDescription("Back from Settings").assertIsDisplayed()
        systemBack()
        awaitTag("root-learn-scroll")
        onNodeWithTag("root-home-scroll").assertDoesNotExist()
    }

    @Test fun rootScrollSearchAndExpandedCategorySurviveTabAndSettingsRoundTrips() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        setContent { f.Root() }
        awaitTag("root-home-scroll")
        onNodeWithTag("root-home-scroll").performTouchInput { swipeUp() }
        val homeScroll = scrollValue("root-home-scroll")
        assertTrue(homeScroll > 0f)
        tab("Learn", "root-learn-scroll")
        onNodeWithTag("root-learn-scroll").performScrollToIndex(0)
        onNode(hasSetTextAction()).performTextReplacement("Arrays")
        // The text field stays in the lazy header even while the search index loads.
        openSettings()
        onNodeWithContentDescription("Back from Settings").performClick()
        awaitTag("root-learn-scroll")
        onNode(hasSetTextAction()).assertTextContains("Arrays")
        // Use the real Clear affordance, not an empty IME replacement.
        onNodeWithText("Clear").assertIsDisplayed().performClick()
        onNodeWithText("Clear").assertDoesNotExist()
        // Lazy-list scroll ranges are synthetic and depend on the viewport, not catalog readiness.
        // Retry only the setup scroll until the actual category is displayed. The later restoration
        // assertions below must observe the restored position without performing any scroll.
        var catalogReady = false
        waitUntil(timeoutMillis = 30_000) {
            catalogReady = runCatching {
                onNodeWithTag("root-learn-scroll").performScrollToIndex(5)
                onNodeWithText("DATA STRUCTURES").assertIsDisplayed()
            }.isSuccess
            catalogReady
        }
        assertTrue(catalogReady, "Catalog category must be visible after clearing search")
        onNodeWithText("DATA STRUCTURES").performClick()
        onNodeWithText("Arrays").assertExists()
        // Observe the actual resolved Free presentation before capturing the scroll anchor.
        waitUntil(timeoutMillis = 30_000) {
            onAllNodesWithText("permanently free lessons", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("root-learn-scroll").performTouchInput { swipeUp(durationMillis = 600) }
        waitForIdle()
        val learnScroll = scrollValue("root-learn-scroll")
        assertTrue(learnScroll > 0f)
        tab("Practice", "root-practice-scroll")
        onNodeWithTag("practice-mode-algorithm_prediction").performScrollTo()
        val practiceScroll = scrollValue("root-practice-scroll")
        assertTrue(practiceScroll > 0f)
        tab("Home", "root-home-scroll")
        awaitRestoredScroll("root-home-scroll", homeScroll, 1f)
        tab("Learn", "root-learn-scroll")
        awaitRestoredScroll("root-learn-scroll", learnScroll, 0.02f)
        // Going to the category header must reveal its previously expanded topics.
        onNodeWithTag("root-learn-scroll").performScrollToIndex(5)
        onNodeWithText("Arrays").assertExists()
        tab("Practice", "root-practice-scroll")
        awaitRestoredScroll("root-practice-scroll", practiceScroll, 1f)
    }

    @Test fun topicContinueHereTracksProgressAndKeepsClickRoute() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        val lessons = runBlocking { f.content.getLessonsByTopic("sorting") }
        val free = lessons.filter { it.id in FreeLessonCatalog.lessonIds }
        assertEquals(listOf("sorting_1", "sorting_4"), free.map { it.id })
        val first = free[0]
        val next = free[1]
        val clicked = mutableListOf<String>()
        var selected by mutableStateOf<String?>(null)
        setContent {
            MaterialTheme {
                TopicLessonsScreen("sorting", "Sorting", f.content, f.progress, f.access,
                    selectedLessonId = selected,
                    onLessonClick = { lesson ->
                        clicked += lesson.id
                        assertTrue(f.progress.markLessonCompleted(lesson.id, lesson.xp) is CompletionResult.Completed)
                        selected = lesson.id
                    }, onBack = {})
            }
        }
        fun awaitRecommendation(title: String) {
            waitUntil(timeoutMillis = 30_000) {
                onAllNodes(hasText("Continue here") and hasText(title)).fetchSemanticsNodes().size == 1
            }
            onAllNodesWithText("Continue here", useUnmergedTree = true).assertCountEquals(1)
            onNode(hasText("Continue here") and hasText(title)).performScrollTo().assertIsDisplayed()
        }
        awaitRecommendation(first.title)
        onNode(hasText("Continue here") and hasText(first.title)).performClick()
        awaitRecommendation(next.title)
        runOnIdle { assertEquals(listOf(first.id), clicked) }
        onNode(hasText("Continue here") and hasText(next.title)).performClick()
        awaitText("2 of ${lessons.size} lessons complete")
        waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("Continue here", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        onAllNodesWithText("Continue here", useUnmergedTree = true).assertCountEquals(0)
        runOnIdle { assertEquals(listOf(first.id, next.id), clicked) }
        val locked = lessons.first { it.id !in FreeLessonCatalog.lessonIds }
        onNodeWithText(locked.title).performScrollTo().assertIsDisplayed()
    }
}
