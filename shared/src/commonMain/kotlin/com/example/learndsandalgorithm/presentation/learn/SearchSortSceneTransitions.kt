package com.example.learndsandalgorithm.presentation.learn

internal data class SortingPose(val entity: VisualEntity, val value: Int, val body: Rect2D, val label: Rect2D, val held: Boolean)

internal fun sortingElementPoses(frame: SearchSortSceneFrame, layout: SearchSortSceneLayoutResult, maxValue: Int): List<SortingPose> =
    frame.scene.subScenes.single().entities.map { entity ->
        val index = entity.slotKey.substringAfterLast(':').toInt()
        val value = entity.dataValue.toInt()
        val held = entity.slotKey.startsWith("held_key:")
        if (held) {
            val bounds = layout.heldKeyBounds.getValue(index)
            SortingPose(entity, value, bounds, bounds, true)
        } else {
            val track = layout.barTrackBounds.getValue(index)
            val height = (track.height * (value.toFloat() / maxValue.coerceAtLeast(1))).coerceIn(10f, track.height)
            SortingPose(entity, value, Rect2D(track.left, track.bottom - height, track.width, height), layout.valueBounds.getValue(index), false)
        }
    }

internal fun sortingMotionSteps(sequence: List<SearchSortSceneFrame>): Set<Int> =
    sequence.indices.drop(1).filter { index ->
        val before = sequence[index - 1]
        val current = sequence[index]
        when (current.meta.algorithm) {
            SearchSortAlgorithm.BUBBLE_SORT -> current.meta.bubbleSwapped
            SearchSortAlgorithm.SELECTION_SORT -> current.meta.selectionEvent == SelectionSortEvent.SWAP
            SearchSortAlgorithm.INSERTION_SORT -> current.meta.insertionEvent == InsertionSortEvent.SHIFT ||
                current.meta.insertionEvent == InsertionSortEvent.INSERT ||
                (current.meta.insertionEvent == InsertionSortEvent.COMPARISON && before.meta.passIndex != current.meta.passIndex)
            else -> false
        }
    }.toSet()

internal fun sortingAdjacentMotionStep(fromIndex: Int, toIndex: Int, motionSteps: Set<Int>): Boolean =
    kotlin.math.abs(fromIndex - toIndex) == 1 && maxOf(fromIndex, toIndex) in motionSteps

private fun sortingLerp(a: Rect2D, b: Rect2D, t: Float) = Rect2D(
    a.left + (b.left - a.left) * t, a.top + (b.top - a.top) * t,
    a.width + (b.width - a.width) * t, a.height + (b.height - a.height) * t
)

internal fun sortingTransitionPoses(previousFrame: SearchSortSceneFrame, currentFrame: SearchSortSceneFrame,
    layout: SearchSortSceneLayoutResult, maxValue: Int, fraction: Float): List<SortingPose> {
    val previous = sortingElementPoses(previousFrame, layout, maxValue).associateBy { it.entity.elementId }
    val t = fraction.coerceIn(0f, 1f)
    return sortingElementPoses(currentFrame, layout, maxValue).map { end ->
        val start = previous[end.entity.elementId] ?: end
        val partner = previous.values.firstOrNull { other ->
            other.entity.elementId != start.entity.elementId && other.entity.slotKey == end.entity.slotKey &&
                currentFrame.scene.subScenes.single().entities.any {
                    it.elementId == other.entity.elementId && it.slotKey == start.entity.slotKey
                }
        }
        val baseLabel = sortingLerp(start.label, end.label, t)
        val lane = if (partner == null || start.held || end.held || t == 0f || t == 1f) 0f else
            (if (start.entity.elementId < partner.entity.elementId) -1f else 1f) *
                9f * kotlin.math.sin(kotlin.math.PI.toFloat() * t)
        val label = Rect2D(baseLabel.left, baseLabel.top + lane, baseLabel.width, baseLabel.height)
        end.copy(body = sortingLerp(start.body, end.body, t), label = label,
            held = when { t == 0f -> start.held; t == 1f -> end.held; else -> start.held || end.held })
    }
}
