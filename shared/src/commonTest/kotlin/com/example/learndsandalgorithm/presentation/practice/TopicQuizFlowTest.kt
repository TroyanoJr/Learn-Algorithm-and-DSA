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
    @Test fun exitConfirmationCannotLeaveAReplacedOrAdvancedAttempt() {
        val owner = Any()
        val original = QuizNavigationSnapshot("attempt", owner, "QUESTION", false, 1)
        assertTrue(isCurrentQuizExit(original, original, 0, 0))
        assertFalse(isCurrentQuizExit(original, original, 0, 1))
        assertFalse(isCurrentQuizExit(original, original.copy(attemptId = "retry"), 0, 0))
        assertFalse(isCurrentQuizExit(original, original.copy(state = "QUIZ_RESULT"), 0, 0))
        assertFalse(isCurrentQuizExit(original, original.copy(loading = true), 0, 0))
    }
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
    fun navigationRequiresAnAcceptedAnswerForTheDisplayedQuestion() {
        for (type in QuestionType.entries) {
            val options = if (type == QuestionType.TRUE_FALSE) listOf("True", "False") else listOf("a", "b")
            val question = QuizQuestionState("q1", "Prompt", options, 1, "Explanation", type)
            val empty = emptyMap<String, Int>()
            assertFalse(canAdvanceQuizQuestion(question, empty, null))
            assertFalse(canAdvanceQuizQuestion(question, empty, 0))
            for (invalid in listOf(-1, options.size, Int.MAX_VALUE)) {
                assertEquals(empty, recordQuizAnswer(empty, question, invalid))
                assertFalse(canAdvanceQuizQuestion(question, empty, invalid))
                assertFalse(canAdvanceQuizQuestion(question, mapOf(question.id to invalid), invalid))
            }
            for (choice in options.indices) {
                val accepted = recordQuizAnswer(empty, question, choice)
                assertTrue(canAdvanceQuizQuestion(question, accepted, choice))
                assertFalse(canAdvanceQuizQuestion(question, accepted, null))
                assertFalse(canAdvanceQuizQuestion(question, accepted, 1 - choice))
                assertFalse(canAdvanceQuizQuestion(question.copy(id = "q2"), accepted, choice))
                assertEquals(accepted, recordQuizAnswer(accepted, question, 1 - choice))
                assertEquals(if (choice == 1) 1 else 0, quizCorrectCount(listOf(question), accepted))
            }
        }
    }

    @Test
    fun restoredProgressRequiresContiguousAnswersAndValidChoices() {
        val q = QuizQuestionState("a", "Prompt", listOf("x", "y"), 1, "Explanation", QuestionType.MULTIPLE_CHOICE)
        val questions = listOf(q, q.copy(id = "b"), q.copy(id = "c"))
        fun entry(id: String, choice: Int) = "$id\u001f$choice"
        val a = entry("a", 1)
        val b = entry("b", 0)
        val c = entry("c", 1)
        assertEquals(emptyMap(), restoreQuizAnswerProgress(questions, emptyList(), "QUESTION", 0))
        assertEquals(mapOf("a" to 1), restoreQuizAnswerProgress(questions, listOf(a), "QUESTION", 0))
        assertEquals(mapOf("a" to 1), restoreQuizAnswerProgress(questions, listOf(a), "QUESTION", 1))
        val partial = restoreQuizAnswerProgress(questions, listOf(a, b), "QUESTION", 1)
        assertEquals(mapOf("a" to 1, "b" to 0), partial)
        assertEquals(1, quizCorrectCount(questions, partial))
        for (entries in listOf(listOf(b), listOf(a, a), listOf(a, entry("b", -1)),
            listOf(a, entry("b", 2)), listOf(a, entry("unknown", 0)), listOf(a, "bad"), listOf(a, c))) {
            assertFailsWith<IllegalArgumentException> { restoreQuizAnswerProgress(questions, entries, "QUESTION", 1) }
        }
        for (index in listOf(-1, 3)) {
            assertFailsWith<IllegalArgumentException> { restoreQuizAnswerProgress(questions, listOf(a), "QUESTION", index) }
        }
        for (state in listOf("QUIZ_RESULT", "QUIZ_REVIEW")) {
            assertFailsWith<IllegalArgumentException> { restoreQuizAnswerProgress(questions, listOf(a, b), state, 1) }
            val full = restoreQuizAnswerProgress(questions, listOf(a, b, c), state, 1)
            assertEquals(2, quizCorrectCount(questions, full))
            assertEquals(3, full.size)
        }
    }

    @Test
    fun malformedAttemptSnapshotIsRejectedSafely() {
        assertNull("not a saved attempt".fromSnapshot())
    }
}
