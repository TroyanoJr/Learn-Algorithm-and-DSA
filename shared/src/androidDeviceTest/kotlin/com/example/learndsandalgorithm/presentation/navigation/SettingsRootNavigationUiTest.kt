package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.core.billing.*
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow

import com.example.learndsandalgorithm.presentation.learn.QuickReferenceScreen
import com.example.learndsandalgorithm.presentation.learn.LocalVisualizerSpeed
import com.example.learndsandalgorithm.presentation.learn.VisualizerSpeedState
import com.example.learndsandalgorithm.presentation.learn.VisualizerPlaybackBar

import com.example.learndsandalgorithm.presentation.theme.AppOverlayColors

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import com.example.learndsandalgorithm.presentation.theme.AppOverlayAlertDialog

import androidx.compose.ui.unit.Density

import androidx.compose.ui.platform.LocalDensity

import androidx.compose.ui.graphics.Color

import androidx.compose.runtime.SideEffect

import androidx.compose.runtime.CompositionLocalProvider

import androidx.compose.material3.TextButton

import androidx.compose.material3.Text

import androidx.compose.foundation.layout.Box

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

    @Test fun overlayDialogsAndSelectorsAtNormalFont() = verifyOverlayComponents(1f)
    @Test fun overlayDialogsAndSelectorsAtLargeFont() = verifyOverlayComponents(1.5f)

    private fun verifyOverlayComponents(scale: Float) = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        var showDialog by mutableStateOf(true)
        var showMenu by mutableStateOf(false)
        var chosen by mutableStateOf(0)
        var confirmed = 0
        var titleColor: Color? = null
        var confirmColor: Color? = null
        var dismissColor: Color? = null
        var menuColor: Color? = null
        setContent {
            MaterialTheme {
                val density = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    Box {
                        if (showDialog) AppOverlayAlertDialog(
                            onDismissRequest = { showDialog = false }, destructiveConfirm = true,
                            title = {
                                val color = MaterialTheme.colorScheme.surface
                                SideEffect { titleColor = color }
                                Text("Test confirmation")
                            },
                            text = { androidx.compose.foundation.layout.Column { repeat(16) { Text("Detail number $it") } } },
                            confirmButton = {
                                val color = MaterialTheme.colorScheme.primary
                                SideEffect { confirmColor = color }
                                TextButton(onClick = { confirmed++; showDialog = false }) { Text("Confirm action") }
                            },
                            dismissButton = {
                                val color = MaterialTheme.colorScheme.primary
                                SideEffect { dismissColor = color }
                                TextButton(onClick = { showDialog = false }) { Text("Cancel action") }
                            }
                        )
                        AppOverlayMenu(showMenu, { showMenu = false }) {
                            val color = MaterialTheme.colorScheme.surfaceContainer
                            SideEffect { menuColor = color }
                            repeat(16) { index -> AppOverlayMenuItem(index == chosen, { Text("Option $index") }) { chosen = index; showMenu = false } }
                        }
                    }
                }
            }
        }
        onNodeWithText("Test confirmation").assertIsDisplayed()
        onNodeWithText("Detail number 15").performScrollTo().assertIsDisplayed()
        runOnIdle {
            assertEquals(AppOverlayColors.Surface, titleColor)
            assertEquals(AppOverlayColors.Destructive, confirmColor)
            assertEquals(AppOverlayColors.SecondaryText, dismissColor)
        }
        onNodeWithText("Cancel action").assertIsDisplayed().performClick()
        runOnIdle { assertEquals(0, confirmed); showMenu = true }
        onNodeWithText("Option 0").assertIsSelected()
        onNodeWithText("Option 15").performScrollTo().assertIsDisplayed().performClick()
        runOnIdle { assertEquals(15, chosen); assertEquals(AppOverlayColors.Surface, menuColor); showDialog = true }
        onNodeWithText("Confirm action").assertIsDisplayed().performClick()
        runOnIdle { assertEquals(1, confirmed) }
    }

    @Test fun settingsOverlaySpeedAndCancelResetPreserveState() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        val lesson = runBlocking { f.content.getTopics().first().let { f.content.getLessonsByTopic(it.id).first() } }
        assertTrue(f.progress.markLessonCompleted(lesson.id, lesson.xp) is CompletionResult.Completed)
        val before = f.progress.getCompletedLessonIds()
        f.preferences.setDefaultSpeed(1f)
        setContent { f.Root() }
        awaitTag("root-home-scroll")
        openSettings()
        onNodeWithText("Playback Speed").performScrollTo().performClick()
        onNode(hasText("1x") and isSelected()).assertIsDisplayed()
        onNodeWithText("1.5x").performClick()
        runOnIdle { assertEquals(1.5f, f.preferences.getDefaultSpeed()) }
        onNodeWithText("Reset Progress").performScrollTo().performClick()
        onNodeWithText("Cancel").assertIsDisplayed().performClick()
        runOnIdle { assertEquals(before, f.progress.getCompletedLessonIds()) }
        onNodeWithText("Learning Statistics").performScrollTo().performClick()
        onNodeWithText("Close").assertIsDisplayed().performClick()
        onNodeWithText("About the App").performScrollTo().performClick()
        onNodeWithText("Close").assertIsDisplayed().performClick()
    }

    @Test fun realReferenceAndPlaybackSelectorsKeepSelection() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        val topics = runBlocking { f.content.getTopics() }
        val first = topics[0]
        val second = topics.first { candidate ->
            candidate.id != first.id && topics.count { it.title == candidate.title } == 1
        }
        var topicId by mutableStateOf(first.id)
        var showPlayback by mutableStateOf(false)
        val speed = VisualizerSpeedState(1f)
        setContent { MaterialTheme {
            if (showPlayback) CompositionLocalProvider(LocalVisualizerSpeed provides speed) {
                VisualizerPlaybackBar(false, false, false, {}, {}, {}, {})
            } else QuickReferenceScreen(f.content, f.access, topicId, { topicId = it }, {}, {}, false)
        } }
        val category = if (first.category == com.example.learndsandalgorithm.domain.model.TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms"
        val anchor = "${first.title} · $category"
        awaitText(anchor)
        onNodeWithText(anchor).performClick()
        onNode(hasText(first.title) and isSelected()).assertExists()
        onNode(hasText(second.title) and hasClickAction() and
            SemanticsMatcher.expectValue(SemanticsProperties.Selected, false)).performScrollTo().performClick()
        runOnIdle { assertEquals(second.id, topicId); showPlayback = true }
        onNodeWithText("1x").performClick()
        onNode(hasText("1x · Normal") and isSelected()).assertExists()
        onNodeWithText("2x · Faster").performClick()
        runOnIdle { assertEquals(2f, speed.multiplier) }
        onNodeWithText("2x").assertIsDisplayed()
    }

    @Test fun unlockCustomDialogRemainsDismissibleWithoutCommercialSideEffects() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        val lesson = runBlocking { f.content.getTopics().flatMap { f.content.getLessonsByTopic(it.id) }.first { it.id !in FreeLessonCatalog.lessonIds } }
        var show by mutableStateOf(true)
        var premiumRequests = 0
        setContent { MaterialTheme {
            if (show) UnlockModal(lesson.id, f.content, f.monetization, f.access, onDismiss = { show = false }, onPremium = { premiumRequests++ })
        } }
        awaitText("Unlock this lesson")
        awaitText("Lesson Pass")
        onNodeWithText("Not now").performScrollTo().performClick()
        onNodeWithText("Unlock this lesson").assertDoesNotExist()
        runOnIdle { assertEquals(0, premiumRequests); assertTrue(f.progress.getCompletedLessonIds().isEmpty()) }
    }

    @Test fun premiumStoreFailureUsesStyledNoticeWithoutPayment() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        var launches = 0
        val billing = PremiumBillingActions(
            false,
            MutableStateFlow(BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null)),
            MutableStateFlow(LifetimePurchaseSnapshot()),
            MutableStateFlow(PurchaseCheckStatus.IDLE),
            CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
            { error("Controlled store failure") },
            { launches++; LifetimePurchaseOutcome.FAILED },
            {}
        )
        setContent { MaterialTheme { PremiumScreen(f.monetization, {}, billing = billing) } }
        awaitText("Purchase information")
        onNodeWithText("Could not load the store product.").assertIsDisplayed()
        onNodeWithText("Close").performClick()
        onNodeWithText("Purchase information").assertDoesNotExist()
        runOnIdle { assertEquals(0, launches) }
    }

    @Test fun settingsWriteFailureDisplaysNoticeAndPreservesPreference() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val f = Fixture()
        val prefs = PlaybackPreferencesRepository(object : Settings by MapSettings() {
            override fun putString(key: String, value: String) { error("Controlled write failure") }
        })
        setContent { MaterialTheme {
            SettingsScreen({}, prefs, f.progress, f.monetization, f.content, {}, {})
        } }
        onNodeWithText("Playback Speed").performScrollTo().performClick()
        onNodeWithText("1.5x").performClick()
        awaitText("Unable to complete action")
        onNodeWithText("Could not save playback speed.").assertIsDisplayed()
        systemBack()
        onNodeWithText("Unable to complete action").assertDoesNotExist()
        onNode(hasText("1x") and isSelected()).assertExists()
        onNodeWithText("Close").performClick()
        runOnIdle { assertEquals(1f, prefs.getDefaultSpeed()) }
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
