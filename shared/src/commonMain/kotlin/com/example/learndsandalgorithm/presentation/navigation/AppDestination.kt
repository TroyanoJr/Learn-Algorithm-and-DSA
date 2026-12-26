package com.example.learndsandalgorithm.presentation.navigation

enum class AppDestination(
    val title: String
) {
    HOME(title = "Home"),
    LEARN(title = "Learn"),
    PRACTICE(title = "Practice")
}

/** Direct lesson search returns to Learn; existing Home-origin routes retain their behavior. */
internal fun returnsHomeAfterLesson(current: AppDestination, topicId: String?): Boolean =
    topicId == null && current != AppDestination.LEARN
