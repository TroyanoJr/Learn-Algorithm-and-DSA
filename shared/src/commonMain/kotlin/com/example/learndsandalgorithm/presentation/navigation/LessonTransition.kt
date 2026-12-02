package com.example.learndsandalgorithm.presentation.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.data.repository.LessonSession

internal const val LESSON_TRANSITION_DURATION_MILLIS = 320

/** Both sides use the same animation fraction and always cover the viewport. */
internal fun lessonSlideOffsets(width: Float, progress: Float): Pair<Float, Float> {
    val fraction = progress.coerceIn(0f, 1f)
    return -width * fraction to width * (1f - fraction)
}

/** Owns only a passive rendering, never a lesson session or a screen composition. */
internal class LessonTransitionCoordinator<T : Any> {
    internal data class Transition<T>(val id: Long, val destinationId: String, val outgoing: T)

    private var nextId = 0L
    private var lastOpened: LessonSession? = null
    var current: Transition<T>? by mutableStateOf(null)
        private set

    /** Only a successfully opened, prepared lesson has an outgoing rendering to transition from. */
    fun startAfterOpen(result: LessonRouteResult, outgoing: T?): Transition<T>? {
        if (result !is LessonRouteResult.Opened || outgoing == null || lastOpened === result.session) return null
        lastOpened = result.session
        return Transition(++nextId, result.session.lesson.id, outgoing).also { current = it }
    }

    fun finish(id: Long) {
        if (current?.id == id) current = null
    }

    fun clear() { current = null; lastOpened = null }
}
