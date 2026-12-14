package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.domain.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptIdentitySource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class TopicQuizFlowTest {
    @Test fun bothResultsExitsUseTheSameGuardedAttempt() {
        for (exit in listOf("header", "practice")) {
            var pending = false
            var current = true
            var requests = 0
            var navigations = 0
            var continueNavigation: (() -> Unit)? = null
            val request: (String?, () -> Unit) -> Unit = { id, navigate ->
                assertEquals("attempt", id)
                requests++
                pending = true
                continueNavigation = navigate
            }
            val navigate = { navigations++; Unit }
            dispatchCompletedQuizExit("attempt", { current }, { pending }, request, navigate)
            dispatchCompletedQuizExit("attempt", { current }, { pending }, request, navigate)
            assertEquals(1, requests, exit)
            pending = false
            requireNotNull(continueNavigation).invoke()
            assertEquals(1, navigations, exit)
            current = false
            requireNotNull(continueNavigation).invoke()
            assertEquals(1, navigations, exit)
        }
    }
    @Test fun durableIdentityIsOptionalAndNeverReusedForRetry(): Unit = runBlocking {
        var calls = 0
        val source = PracticeAttemptIdentitySource { calls++; "durable-id" }
        assertEquals("durable-id", choosePracticeAttemptId(source, null, true))
        assertFalse(choosePracticeAttemptId(source, "durable-id", true) == "durable-id")
        choosePracticeAttemptId(source, null, false)
        assertEquals(2, calls)
        val unavailable = PracticeAttemptIdentitySource { error("unavailable") }
        assertTrue(choosePracticeAttemptId(unavailable, "old", true) != "old")
        val cancelled = PracticeAttemptIdentitySource { throw CancellationException("cancelled") }
        assertFailsWith<CancellationException> { choosePracticeAttemptId(cancelled, null, true) }
    }
    @Test fun screenIdentityIsStableAcrossLoadingAndUniqueToTheInstance() {
        val screen = QuizScreenIdentity()
        val duringLoading = screen.owner
        val afterLoading = screen.owner
        assertTrue(duringLoading === afterLoading)
        assertFalse(duringLoading === QuizScreenIdentity().owner)
    }
    @Test
    fun deferredNavigationRequiresExactAttemptOwnerStateAndGeneration() {
        val owner = Any()
        val original = QuizNavigationSnapshot("attempt", owner, "QUESTION", true, 4)
        assertTrue(sameQuizNavigation(original, original.copy()))
        assertFalse(sameQuizNavigation(original, original.copy(attemptId = "new")))
        assertFalse(sameQuizNavigation(original, original.copy(owner = Any())))
        assertFalse(sameQuizNavigation(original, original.copy(state = "QUIZ_RESULT")))
        assertFalse(sameQuizNavigation(original, original.copy(loading = false)))
        assertFalse(sameQuizNavigation(original, original.copy(generation = 5)))
    }
    @Test
    fun staleResultsCallbacksCannotActAfterReviewRetryOrReplacement() {
        assertTrue(isCurrentQuizResults("QUIZ_RESULT", false, null, "attempt-1", "attempt-1"))
        assertTrue(isCurrentQuizResults("QUIZ_RESULT", false, null, null, null))
        assertFalse(isCurrentQuizResults("QUIZ_REVIEW", false, null, "attempt-1", "attempt-1"))
        assertFalse(isCurrentQuizResults("QUESTION", false, null, "attempt-1", "attempt-1"))
        assertFalse(isCurrentQuizResults("QUIZ_RESULT", true, null, "attempt-1", "attempt-1"))
        assertFalse(isCurrentQuizResults("QUIZ_RESULT", false, "load error", "attempt-1", "attempt-1"))
        assertFalse(isCurrentQuizResults("QUIZ_RESULT", false, null, "attempt-2", "attempt-1"))
        val oldOwner = Any()
        val newOwner = Any()
        assertTrue(isCurrentQuizResults("QUIZ_RESULT", false, null, "attempt-1", "attempt-1", newOwner, newOwner))
        assertFalse(isCurrentQuizResults("QUIZ_RESULT", false, null, "attempt-1", "attempt-1", newOwner, oldOwner))
    }
    @Test
    fun attemptSnapshotRestoresExactQuestionAndOptionOrder() {
        val question = QuizQuestionState(
            id = "q1",
            statement = "Prompt",
            options = listOf("third", "first", "second"),
            correctOptionIndex = 1,
            explanation = "Explanation",
            type = QuestionType.MULTIPLE_CHOICE
        )

        assertEquals(question, question.toSnapshot().fromSnapshot())
    }

    @Test
    fun malformedAttemptSnapshotIsRejectedSafely() {
        assertNull("not a saved attempt".fromSnapshot())
    }
}
