package com.example.learndsandalgorithm.presentation.practice

import com.example.learndsandalgorithm.domain.model.QuestionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TopicQuizFlowTest {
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
