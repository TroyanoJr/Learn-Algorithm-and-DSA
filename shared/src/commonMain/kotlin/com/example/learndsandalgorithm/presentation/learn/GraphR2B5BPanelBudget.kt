package com.example.learndsandalgorithm.presentation.learn

/** Remaining pixels after reserving every non-Steps child and the original inter-child gaps. */
internal fun graphR2B5BStepsBudget(height: Int, essentialHeight: Int, gaps: Int): Int {
    require(height >= 0 && essentialHeight >= 0 && gaps >= 0)
    return (height.toLong() - essentialHeight - gaps).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
}
