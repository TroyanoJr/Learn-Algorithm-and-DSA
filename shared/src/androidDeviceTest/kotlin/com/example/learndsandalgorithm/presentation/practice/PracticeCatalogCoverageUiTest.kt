package com.example.learndsandalgorithm.presentation.practice

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.data.repository.QuestionAccessResolver
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import com.example.learndsandalgorithm.presentation.learn.CurriculumTestActivity
import kotlin.test.Test
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalTestApi::class)
class PracticeCatalogCoverageUiTest {
    private fun availability(content: ContentRepositoryImpl, premium: Boolean): QuizAvailability {
        val storage = object : MonetizationStorage {
            override fun read(): String? = null
            override fun write(record: String) = error("Read-only catalog coverage test")
        }
        val resolver = QuestionAccessResolver(content, MonetizationRepository(content, storage,
            premium = PremiumEntitlementProvider { premium }))
        return QuizAvailability(content, resolver, enforcementEnabled = true)
    }

    @Test fun permanentFreeShowsEightForAllTopicsAndStartsHeapQuiz() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val content = ContentRepositoryImpl()
        val available = availability(content, false)
        setContent { MaterialTheme { TopicQuizFlow(content, available, onBackToPractice = {}) } }
        waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("8 accessible questions").fetchSemanticsNodes().size == 19 }
        onNodeWithTag("topic-quiz-heap").performScrollTo().assertIsDisplayed().performClick()
        waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("1 / 8").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("1 / 8").assertExists()
    }

    @Test fun premiumIncludesOldRestrictedAndNewFreeQuestionsInHeapQuiz() = runAndroidComposeUiTest<CurriculumTestActivity>(testTimeout = 3.minutes) {
        val content = ContentRepositoryImpl()
        val available = availability(content, true)
        setContent { MaterialTheme { TopicQuizFlow(content, available, recommendedTopicId = "heap", onBackToPractice = {}) } }
        waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("13 accessible questions").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("topic-quiz-heap").performScrollTo().assertIsDisplayed().performClick()
        waitUntil(timeoutMillis = 30_000) { onAllNodesWithText("1 / 13").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText("1 / 13").assertExists()
    }
}
