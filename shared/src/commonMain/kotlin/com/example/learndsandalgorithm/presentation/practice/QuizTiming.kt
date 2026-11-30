package com.example.learndsandalgorithm.presentation.practice

import kotlin.time.TimeSource

internal object QuizMonotonicClock {
    private val origin = TimeSource.Monotonic.markNow()
    fun nowMillis(): Long = origin.elapsedNow().inWholeMilliseconds
}

internal fun elapsedQuizMillis(startedAt: Long, now: Long): Long = (now - startedAt).coerceAtLeast(0L)
internal fun finishQuizDuration(startedAt: Long, now: Long, frozen: Long?): Long = frozen ?: elapsedQuizMillis(startedAt, now)

internal fun formatQuizDuration(millis: Long): String {
    val seconds = millis.coerceAtLeast(0L) / 1000
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    val remainder = seconds % 60
    fun two(value: Long) = value.toString().padStart(2, '0')
    return if (hours > 0) "${two(hours)}:${two(minutes)}:${two(remainder)}" else "${two(minutes)}:${two(remainder)}"
}
