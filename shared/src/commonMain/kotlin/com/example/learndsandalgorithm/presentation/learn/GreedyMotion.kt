package com.example.learndsandalgorithm.presentation.learn

/** Motion is shorter than one 1000ms playback interval at every supported speed. */
internal fun greedyMotionDuration(speed: Float): Int =
    (420f / (if (speed.isFinite() && speed > 0f) speed else 1f)).toInt().coerceAtLeast(1)

internal fun greedyRemainingMotionDuration(speed: Float, remainingDistance: Float, totalDistance: Float): Int =
    if (totalDistance <= 0f || remainingDistance <= 0f) 1
    else (greedyMotionDuration(speed) * (remainingDistance / totalDistance).coerceIn(0f, 1f)).toInt().coerceAtLeast(1)

internal fun greedyCoinVisibility(frame: GreedyCoinChangeSceneFrame, occurrence: SelectedCoinOccurrence): Float =
    if (frame.selectedCoinOccurrences.getOrNull(occurrence.sequenceIndex) == occurrence) 1f else 0f

internal fun greedyCoinScale(visibility: Float): Float = 0.75f + 0.25f * visibility.coerceIn(0f, 1f)

internal fun fractionalCapacityProgress(frame: FractionalKnapsackSceneFrame): Float =
    if (frame.step.capacity > 0.0) (frame.selectedWeight / frame.step.capacity).coerceIn(0.0, 1.0).toFloat() else 0f
