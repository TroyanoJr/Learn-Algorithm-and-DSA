package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.abs

/** A real adjacent trace transition between two valid pattern alignments. */
internal data class NaivePatternShift(val from: Int, val to: Int) {
    fun isMoving(progress: Float): Boolean = progress < 1f

    fun horizontalOffset(layout: BruteForceSceneLayoutResult, progress: Float): Float {
        if (progress >= 1f) return 0f
        val source = layout.cellBounds.getValue(from).left
        val destination = layout.cellBounds.getValue(to).left
        return (source - destination) * (1f - progress.coerceIn(0f, 1f))
    }
}

internal fun naivePatternShift(previous: BruteForceSceneFrame?, current: BruteForceSceneFrame): NaivePatternShift? {
    val source = previous ?: return null
    val a = source.meta
    val b = current.meta
    if (a.lesson != BruteForceLesson.STRING_MATCHING || b.lesson != BruteForceLesson.STRING_MATCHING ||
        a.isTerminal || b.isTerminal || a.text != b.text || a.pattern != b.pattern ||
        b.pattern.isEmpty() || b.pattern.length > b.text.length ||
        abs(source.scene.stepIndex - current.scene.stepIndex) != 1) return null
    val from = a.alignmentStart ?: return null
    val to = b.alignmentStart ?: return null
    val valid = 0..(b.text.length - b.pattern.length)
    if (from !in valid || to !in valid || abs(from - to) != 1) return null
    return NaivePatternShift(from, to)
}
