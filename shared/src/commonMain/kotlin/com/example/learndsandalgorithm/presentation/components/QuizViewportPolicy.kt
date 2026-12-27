package com.example.learndsandalgorithm.presentation.components

/** Quiz-only density. Never alter the user's font scale or clip question content. */
internal data class QuizViewportPolicy(val compact: Boolean, val scrollHeader: Boolean)

internal fun quizViewportPolicy(
    widthDp: Float,
    heightDp: Float,
    fontScale: Float,
    statement: String,
    options: List<String>,
    explanation: String,
    codeOutput: Boolean
): QuizViewportPolicy {
    val denseContent = codeOutput || statement.length > 160 || statement.count { it == '\n' } >= 3 ||
        options.sumOf { it.length } > 180 || explanation.length > 180
    val compact = widthDp < 360f || heightDp < 640f || fontScale >= 1.3f || denseContent
    // In a short landscape window, reserve the fixed footer and let the header travel with the body.
    val scrollHeader = heightDp < 360f || (fontScale >= 1.3f && heightDp < 440f)
    return QuizViewportPolicy(compact, scrollHeader)
}
