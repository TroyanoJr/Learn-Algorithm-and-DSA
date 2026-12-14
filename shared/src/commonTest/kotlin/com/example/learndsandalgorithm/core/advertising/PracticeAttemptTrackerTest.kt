package com.example.learndsandalgorithm.core.advertising

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException

class PracticeAttemptTrackerTest {
    @Test fun moreThan128DistinctAnsweredQuestionsRemainEligible() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val assigned = (1..129).map { "q$it" }
        tracker.environment(0, true, false)
        assertTrue(tracker.started(0, "large", assigned))
        assertTrue(tracker.visible(0, "large"))
        assigned.forEach { assertTrue(tracker.answered(1, "large", it)) }
        assertTrue(tracker.completed(2, "large"))
        assertEquals(assigned, output.single().answeredIds)
    }
    @Test fun fiveQuestionCompletionDoesNotRequireOneMinute() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val five = questions.take(5)
        tracker.environment(0, true, false)
        assertTrue(tracker.started(0, "five", five))
        assertTrue(tracker.visible(0, "five"))
        five.forEach { assertTrue(tracker.answered(1, "five", it)) }
        assertTrue(tracker.completed(2, "five"))
        assertEquals(five, output.single().answeredIds)
        assertEquals(2L, output.single().activeMillis)
        assertFalse(tracker.completed(3, "five"))
    }
    private val questions = (1..8).map { "q$it" }
    private fun tracker(output: MutableList<PracticeCompletion>) =
        PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { output.add(it) })

    @Test fun explicitRestorationRejectsOtherOwnersAfterDisposal() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val old = Any(); val next = Any(); val unrelated = Any()
        tracker.environment(0, true, false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt", old)
        questions.forEach { assertTrue(tracker.answered(1, "attempt", it, old)) }
        assertTrue(tracker.suspended(10, "attempt", old))
        assertTrue(tracker.restored(20, "attempt", questions, next, old))
        assertFalse(tracker.visible(21, "attempt", unrelated))
        assertFalse(tracker.answered(21, "attempt", questions.first(), unrelated))
        assertFalse(tracker.completed(21, "attempt", unrelated))
        assertFalse(tracker.abandoned(21, "attempt", unrelated))
        assertTrue(tracker.visible(22, "attempt", next))
        assertFalse(tracker.suspended(23, "attempt", old))
        assertFalse(tracker.abandoned(23, "attempt", old))
        assertTrue(tracker.completed(60_022, "attempt", next))
        assertEquals(questions, output.single().answeredIds)
        assertEquals(60_000L, output.single().activeMillis)
    }

    @Test fun mismatchedRestorationAfterDisposalPreservesOriginalEvidence() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val old = Any(); val next = Any()
        tracker.environment(0, true, false)
        assertTrue(tracker.started(0, "attempt", questions))
        assertTrue(tracker.visible(0, "attempt", old))
        questions.forEach { assertTrue(tracker.answered(1, "attempt", it, old)) }
        assertTrue(tracker.suspended(10, "attempt", old))
        assertFalse(tracker.restored(20, "attempt", questions.reversed(), next, old))
        assertTrue(tracker.restored(21, "attempt", questions, next, old))
        assertTrue(tracker.visible(22, "attempt", next))
        assertTrue(tracker.completed(60_022, "attempt", next))
        assertEquals(questions, output.single().answeredIds)
        assertEquals(60_000L, output.single().activeMillis)
    }

    @Test fun overlappingRestorationWaitsForOldDisposalWithoutCountingOverlap() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val old = Any(); val next = Any(); val unrelated = Any()
        tracker.environment(0, true, false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt", old)
        questions.dropLast(1).forEach { tracker.answered(1, "attempt", it, old) }
        assertTrue(tracker.restored(10, "attempt", questions, next, old))
        assertFalse(tracker.visible(11, "attempt", unrelated))
        assertFalse(tracker.completed(11, "attempt", old))
        assertFalse(tracker.abandoned(11, "attempt", old))
        assertTrue(tracker.visible(12, "attempt", next))
        assertTrue(tracker.answered(13, "attempt", questions.last(), next))
        assertTrue(tracker.suspended(20, "attempt", old))
        assertFalse(tracker.suspended(21, "attempt", old))
        assertFalse(tracker.completed(21, "attempt", old))
        assertTrue(tracker.completed(60_020, "attempt", next))
        assertEquals(60_000L, output.single().activeMillis)
        assertEquals(questions, output.single().answeredIds)
    }

    @Test fun sameScreenCanResumeItsExplicitlyRestoredOwner() {
        val tracker = tracker(mutableListOf())
        val owner = Any()
        tracker.environment(0, true, false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt", owner)
        assertTrue(tracker.suspended(1, "attempt", owner))
        assertTrue(tracker.restored(2, "attempt", questions, owner, owner))
        assertFalse(tracker.visible(3, "attempt", Any()))
        assertTrue(tracker.visible(4, "attempt", owner))
        assertTrue(tracker.answered(5, "attempt", questions.first(), owner))
    }

    @Test fun explicitAbandonmentCanUseTheExactSuspendedOwner() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val old = Any(); val other = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        assertTrue(tracker.started(0, "original", questions))
        assertTrue(tracker.visible(0, "original", old))
        assertTrue(tracker.suspended(10, "original", old))
        assertFalse(tracker.abandoned(11, "original", other))
        assertTrue(tracker.abandoned(12, "original", old))
        assertTrue(tracker.started(13, "replacement", questions))
        val current = Any()
        assertTrue(tracker.visible(13, "replacement", current))
        assertFalse(tracker.abandoned(14, "original", old))
        assertFalse(tracker.abandoned(14, "replacement", old))
        assertTrue(tracker.abandoned(15, "replacement", current))
    }

    @Test fun invalidAndUnownedReplacementPreserveOriginalEvidence() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val owner = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original", owner)
        questions.forEach { tracker.answered(1, "original", it, owner) }
        assertFalse(tracker.started(2, "bad", emptyList(), "original", owner))
        assertFalse(tracker.started(3, "new", questions, "original", Any()))
        assertFalse(tracker.started(4, "new", questions))
        tracker.completed(60_000, "original", owner)
        assertEquals("original", output.single().attemptId)
    }

    @Test fun ownedReplacementRequiresExactCurrentOrSuspendedOwner() {
        val tracker = tracker(mutableListOf())
        val old = Any(); val current = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "first", questions)
        tracker.visible(0, "first", old)
        tracker.suspended(1, "first", old)
        assertTrue(tracker.started(2, "second", questions, "first", old))
        tracker.visible(2, "second", current)
        assertFalse(tracker.abandoned(3, "first", old))
        assertFalse(tracker.abandoned(3, "second", old))
        assertTrue(tracker.suspended(4, "second", current))
        assertTrue(tracker.restored(5, "second", questions))
        assertTrue(tracker.visible(5, "second", Any()))
    }

    @Test fun restorationTransfersSuspendedAbandonmentOwnership() {
        val tracker = tracker(mutableListOf())
        val prior = Any(); val restoring = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original", prior)
        tracker.suspended(1, "original", prior)
        assertTrue(tracker.restored(2, "original", questions, restoring))
        assertFalse(tracker.abandoned(3, "original", prior))
        assertTrue(tracker.abandoned(4, "original", restoring))
    }

    @Test fun restorationBeforeDisposalTransfersOnlyFromTheExactPreviousOwner() {
        val tracker = tracker(mutableListOf())
        val prior = Any(); val restoring = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original", prior)
        assertFalse(tracker.restored(1, "original", questions, Any(), Any()))
        assertTrue(tracker.restored(2, "original", questions, restoring, prior))
        assertFalse(tracker.restored(3, "original", questions, Any(), prior))
        assertTrue(tracker.suspended(4, "original", prior))
        assertFalse(tracker.abandoned(5, "original", prior))
        assertTrue(tracker.abandoned(6, "original", restoring))
    }

    @Test fun explicitAbandonmentDuringOverlappingRestorationUsesTheNewOwner() {
        val tracker = tracker(mutableListOf())
        val prior = Any(); val restoring = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original", prior)
        assertTrue(tracker.restored(1, "original", questions, restoring, prior))
        assertFalse(tracker.abandoned(2, "original", prior))
        assertTrue(tracker.abandoned(2, "original", restoring))
        assertFalse(tracker.suspended(3, "original", prior))
    }

    @Test fun exactMinuteAndEightAnswersWithoutScoreProduceOneUnconfirmedCandidate() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt")
        questions.forEach { tracker.answered(1, "attempt", it) }
        tracker.completed(60_000, "attempt")
        tracker.completed(60_000, "attempt")
        assertEquals(1, output.size)
        assertEquals(60_000L, output.single().activeMillis)
        assertEquals(questions, output.single().answeredIds)
        assertTrue(output.single().completed)
        assertFalse(output.single().confirmed)
    }

    @Test fun shortCompletionIsAcceptedButIncompleteInvalidAndAbandonedAttemptsAreRejected() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "short", questions)
        tracker.visible(0, "short")
        questions.forEach { tracker.answered(1, "short", it) }
        tracker.completed(59_999, "short")
        tracker.started(60_000, "incomplete", questions)
        tracker.visible(60_000, "incomplete")
        questions.take(7).forEach { tracker.answered(60_001, "incomplete", it) }
        tracker.completed(120_000, "incomplete")
        tracker.started(120_000, "duplicate", questions.dropLast(1) + questions.first())
        questions.forEach { tracker.answered(120_001, "duplicate", it) }
        tracker.completed(180_000, "duplicate")
        tracker.started(180_000, "too-many", emptyList())
        tracker.completed(240_000, "too-many")
        tracker.started(240_000, "invalid", questions.dropLast(1) + "invalid")
        tracker.completed(300_000, "invalid")
        tracker.started(300_000, "abandoned", questions)
        tracker.visible(300_000, "abandoned")
        questions.forEach { tracker.answered(300_001, "abandoned", it) }
        tracker.abandoned(360_000, "abandoned")
        tracker.completed(360_000, "abandoned")
        tracker.started(360_000, "x".repeat(129), questions)
        questions.forEach { tracker.answered(360_001, "x".repeat(129), it) }
        tracker.completed(420_000, "x".repeat(129))
        assertEquals(listOf("short"), output.map { it.attemptId })
        assertEquals(59_999L, output.single().activeMillis)
    }

    @Test fun backgroundFullscreenRestorationAndLostObservationExcludeUnprovenTime() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt")
        questions.forEach { tracker.answered(1, "attempt", it) }
        tracker.environment(10_000, foreground = false, fullscreen = false)
        tracker.environment(40_000, foreground = true, fullscreen = false)
        tracker.environment(50_000, foreground = true, fullscreen = true)
        tracker.environment(80_000, foreground = true, fullscreen = false)
        tracker.suspended(90_000, "attempt")
        tracker.restored(90_000, "attempt", questions)
        val resumed = Any()
        tracker.visible(90_000, "attempt", resumed)
        tracker.observationLost(90_000)
        tracker.environment(120_000, foreground = true, fullscreen = false)
        tracker.completed(160_000, "attempt", resumed)
        assertEquals(1, output.size)
        assertEquals(60_000L, output.single().activeMillis)
    }

    @Test fun clockRegressionAndUnverifiedRestorationDiscardAttempt() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(100, foreground = true, fullscreen = false)
        tracker.started(100, "attempt", questions)
        tracker.visible(100, "attempt")
        questions.forEach { tracker.answered(101, "attempt", it) }
        tracker.environment(50, foreground = true, fullscreen = false)
        tracker.completed(60_101, "attempt")
        tracker.restored(60_102, "attempt", questions)
        tracker.completed(120_102, "attempt")
        assertTrue(output.isEmpty())
    }

    @Test fun missingBoundaryStreamAndCorruptedRestorationCannotQualify() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.started(0, "no-boundary", questions)
        tracker.visible(0, "no-boundary")
        questions.forEach { tracker.answered(1, "no-boundary", it) }
        tracker.completed(60_000, "no-boundary")
        tracker.environment(60_000, foreground = true, fullscreen = false)
        tracker.started(60_000, "original", questions)
        tracker.visible(60_000, "original")
        questions.forEach { tracker.answered(60_001, "original", it) }
        tracker.suspended(70_000, "original")
        tracker.restored(70_000, "original", questions.reversed())
        tracker.completed(130_000, "original")
        assertTrue(output.isEmpty())
    }

    @Test fun questionsMustStillBeValidWhenAttemptCompletes() {
        val output = mutableListOf<PracticeCompletion>()
        val permitted = questions.toMutableSet()
        val tracker = PracticeAttemptTracker({ it in permitted }, PracticeCandidateSink { output.add(it) })
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt")
        questions.forEach { tracker.answered(1, "attempt", it) }
        permitted.remove(questions.last())
        tracker.completed(60_000, "attempt")
        assertTrue(output.isEmpty())
    }

    @Test fun disposedScreenCannotCountOffscreenOrCompleteUntilMatchingRestoration() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt")
        questions.forEach { tracker.answered(1, "attempt", it) }
        tracker.environment(10_000, foreground = false, fullscreen = false)
        tracker.environment(20_000, foreground = true, fullscreen = false)
        tracker.suspended(30_000, "attempt")
        tracker.completed(90_000, "attempt")
        assertTrue(output.isEmpty())
        tracker.restored(100_000, "attempt", questions)
        val resumed = Any()
        tracker.visible(100_000, "attempt", resumed)
        tracker.completed(150_000, "attempt", resumed)
        assertEquals(60_000L, output.single().activeMillis)
    }

    @Test fun staleSignalsForAnotherAttemptCannotClearTheCurrentAttempt() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "new", questions)
        tracker.visible(0, "new")
        questions.forEach { tracker.answered(1, "new", it) }
        tracker.restored(0, "old", questions)
        tracker.suspended(0, "old")
        tracker.abandoned(0, "old")
        tracker.completed(0, "old")
        tracker.completed(60_000, "new")
        assertEquals("new", output.single().attemptId)
    }

    @Test fun loadingAndPreVisibleAnswersCannotQualify() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        questions.forEach { tracker.answered(1, "attempt", it) }
        tracker.visible(120_000, "attempt")
        tracker.completed(180_000, "attempt")
        assertTrue(output.isEmpty())
    }

    @Test fun duplicateStartDoesNotReplaceTheOriginalAttempt() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt")
        questions.forEach { tracker.answered(1, "attempt", it) }
        assertFalse(tracker.started(30_000, "attempt", questions))
        tracker.completed(60_000, "attempt")
        assertEquals(60_000L, output.single().activeMillis)
    }

    @Test fun restoredCompletedResultsCannotRecreateACompletion() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original")
        questions.forEach { tracker.answered(1, "original", it) }
        tracker.completed(60_000, "original")
        val restoredOwner = Any()
        assertFalse(tracker.restored(60_001, "original", questions))
        assertFalse(tracker.visible(60_001, "original", restoredOwner))
        assertFalse(tracker.completed(120_001, "original", restoredOwner))
        assertEquals(listOf("original"), output.map { it.attemptId })
    }

    @Test fun genuineRetryUsesNewIdentityAndIndependentEvidence() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val retryQuestions = (9..16).map { "q$it" }
        val retryOwner = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "first", questions)
        tracker.visible(0, "first")
        questions.forEach { tracker.answered(1, "first", it) }
        tracker.completed(60_000, "first")
        assertTrue(tracker.started(60_001, "retry", retryQuestions))
        tracker.visible(60_001, "retry", retryOwner)
        retryQuestions.forEach { tracker.answered(60_002, "retry", it, retryOwner) }
        tracker.completed(120_001, "retry", retryOwner)
        assertEquals(listOf("first", "retry"), output.map { it.attemptId })
        assertEquals(retryQuestions, output.last().questionIds)
    }

    @Test fun staleScreenOwnerCannotStopOrResumeAnotherScreensTime() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val old = Any()
        val current = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt", old)
        tracker.suspended(10_000, "attempt", old)
        tracker.visible(20_000, "attempt", current)
        questions.forEach { tracker.answered(20_001, "attempt", it, current) }
        tracker.visible(1, "attempt", old)
        tracker.suspended(1, "attempt", old)
        tracker.answered(1, "attempt", questions.first(), old)
        tracker.completed(1, "attempt", old)
        tracker.abandoned(1, "attempt", old)
        tracker.restored(1, "attempt", questions.reversed())
        tracker.completed(80_000, "attempt", current)
        assertEquals(60_000L, output.single().activeMillis)
    }

    @Test fun staleScreenAnswersCannotCompleteTheCurrentScreen() {
        val output = mutableListOf<PracticeCompletion>()
        val tracker = tracker(output)
        val old = Any()
        val current = Any()
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "attempt", questions)
        tracker.visible(0, "attempt", old)
        tracker.suspended(1, "attempt", old)
        tracker.visible(2, "attempt", current)
        questions.forEach { tracker.answered(3, "attempt", it, old) }
        tracker.completed(60_002, "attempt", current)
        assertTrue(output.isEmpty())
    }

    @Test fun ambiguousCandidateHandoffRetainsExactIdentityUntilAccepted() {
        val submitted = mutableListOf<PracticeCompletion>()
        var fail = true
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink {
            submitted.add(it)
            if (fail) error("ambiguous producer write")
        })
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original")
        questions.forEach { tracker.answered(1, "original", it) }
        assertFailsWith<IllegalStateException> { tracker.completed(60_000, "original") }
        assertEquals("original", tracker.pending()?.attemptId)
        assertFalse(tracker.started(60_001, "replacement", questions))
        fail = false
        assertTrue(tracker.retryPending())
        assertEquals(2, submitted.size)
        assertEquals(submitted[0], submitted[1])
        assertEquals(null, tracker.pending())
        assertTrue(tracker.started(60_002, "next-genuine-attempt", questions))
    }

    @Test fun cancelledCandidateHandoffRetainsTheOriginalEvidence() {
        val tracker = PracticeAttemptTracker({ it.startsWith("q") }, PracticeCandidateSink { throw CancellationException("cancelled") })
        tracker.environment(0, foreground = true, fullscreen = false)
        tracker.started(0, "original", questions)
        tracker.visible(0, "original")
        questions.forEach { tracker.answered(1, "original", it) }
        assertFailsWith<CancellationException> { tracker.completed(60_000, "original") }
        assertEquals("original", tracker.pending()?.attemptId)
        assertEquals(questions, tracker.pending()?.questionIds)
    }
}
