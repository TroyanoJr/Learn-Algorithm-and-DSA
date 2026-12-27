package com.example.learndsandalgorithm.presentation.components

import kotlin.test.*

class QuizViewportPolicyTest {
    private fun policy(w: Float = 400f, h: Float = 760f, scale: Float = 1f,
        statement: String = "Short prompt", options: List<String> = listOf("A", "B"),
        explanation: String = "Short explanation", code: Boolean = false) =
        quizViewportPolicy(w, h, scale, statement, options, explanation, code)

    @Test fun shortContentOnRoomyScreenKeepsStandardDensity() {
        assertEquals(QuizViewportPolicy(false, false), policy())
        assertFalse(policy(w = 360f, h = 640f, scale = 1.29f).compact)
    }
    @Test fun contentLengthAndCodeChooseCompactBeforeAnswering() {
        assertTrue(policy(code = true).compact)
        assertTrue(policy(statement = "x".repeat(161)).compact)
        assertTrue(policy(statement = "a\nb\nc\nd").compact)
        assertTrue(policy(options = listOf("x".repeat(90), "y".repeat(91))).compact)
        assertTrue(policy(explanation = "x".repeat(181)).compact)
    }
    @Test fun smallWindowsAndLargeTextChooseCompactWithoutForcingScrollingHeaderInPortrait() {
        assertEquals(QuizViewportPolicy(true, false), policy(w = 320f, h = 480f))
        assertEquals(QuizViewportPolicy(true, false), policy(scale = 1.5f))
        assertEquals(QuizViewportPolicy(true, true), policy(w = 640f, h = 320f))
        assertEquals(QuizViewportPolicy(true, true), policy(h = 400f, scale = 1.5f))
        assertFalse(policy(h = 440f, scale = 1.5f).scrollHeader)
    }
}
