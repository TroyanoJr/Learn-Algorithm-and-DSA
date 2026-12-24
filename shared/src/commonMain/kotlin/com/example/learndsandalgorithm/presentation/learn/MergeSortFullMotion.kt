package com.example.learndsandalgorithm.presentation.learn

/** A role and slot identify each visual copy even when occurrences are equal. */
internal enum class FullMergeMotionKind { DIVIDE, BUFFER_WRITE, COPY_BACK, RETURN }
internal enum class FullMergeTransition { FORWARD, REVERSE, SNAP }

internal fun mergeFullTransition(from: Int, to: Int, reset: Boolean, interrupted: Boolean): FullMergeTransition = when {
    reset || interrupted -> FullMergeTransition.SNAP
    to.toLong() - from.toLong() == 1L -> FullMergeTransition.FORWARD
    from.toLong() - to.toLong() == 1L -> FullMergeTransition.REVERSE
    else -> FullMergeTransition.SNAP
}

internal fun mergeFullTransitionDisplayedIndex(from: Int, to: Int, transition: FullMergeTransition): Int =
    if (transition == FullMergeTransition.REVERSE) from else to

internal fun mergeFullShouldContinueMotion(isPlaying: Boolean, isCompleted: Boolean, wasAutomatic: Boolean): Boolean =
    isPlaying || isCompleted || !wasAutomatic
internal data class FullMergeMotion(
    val kind: FullMergeMotionKind,
    val element: FullMergeElement,
    val source: Rect2D,
    val destination: Rect2D,
    val sourceNodeId: String,
    val destinationNodeId: String,
    val sourceSlot: Int,
    val destinationSlot: Int
)

internal fun mergeFullMotionPosition(motion: FullMergeMotion, progress: Float): Rect2D {
    val t = progress.coerceIn(0f, 1f)
    val source = motion.source
    val destination = motion.destination
    if (t <= 0f) return source
    if (t >= 1f) return destination
    fun lerp(a: Float, b: Float, fraction: Float) = a + (b - a) * fraction
    fun smooth(fraction: Float): Float = fraction * fraction * (3f - 2f * fraction)
    val (left, top) = if (motion.kind == FullMergeMotionKind.BUFFER_WRITE) {
        val laneTop = destination.bottom + 6f
        when {
            t < .3f -> source.left to lerp(source.top, laneTop, smooth(t / .3f))
            t < .7f -> lerp(source.left, destination.left, smooth((t - .3f) / .4f)) to laneTop
            else -> destination.left to lerp(laneTop, destination.top, smooth((t - .7f) / .3f))
        }
    } else lerp(source.left, destination.left, t) to lerp(source.top, destination.top, t)
    return Rect2D(left, top, lerp(source.width, destination.width, t), lerp(source.height, destination.height, t))
}

internal fun mergeFullMotions(
    frame: MergeSortFullSceneFrame,
    layout: MergeSortFullSceneLayoutResult
): List<FullMergeMotion> {
    val step = frame.meta.traceStep
    val active = frame.meta.visibleNodes.firstOrNull { it.nodeId == step.activeNodeId } ?: return emptyList()
    fun nodeCell(id: String?, index: Int): Rect2D? = id?.let { layout.nodeCells[it]?.get(index) }
    fun bufferCell(id: String?, index: Int): Rect2D? = id?.let { layout.bufferCells[it]?.get(index) }
    return when (step.event) {
        FullMergeEvent.DIVIDE -> frame.meta.visibleNodes.filter { it.parentNodeId == active.nodeId }.flatMap { child ->
            child.currentElements.mapIndexedNotNull { offset, element ->
                val index = child.rangeStart + offset
                val from = nodeCell(active.nodeId, index) ?: return@mapIndexedNotNull null
                val to = nodeCell(child.nodeId, index) ?: return@mapIndexedNotNull null
                FullMergeMotion(FullMergeMotionKind.DIVIDE, element, from, to, active.nodeId, child.nodeId, index, index)
            }
        }
        FullMergeEvent.WRITE_BUFFER, FullMergeEvent.FLUSH_REMAINING -> {
            val source = step.selectedSource
            val before = step.pointersBeforeTransfer
            val slot = step.newlyWrittenBufferSlot
            val element = step.selectedElement
            val child = if (source == FullMergeSource.LEFT) active.leftChildId else active.rightChildId
            val index = if (source == FullMergeSource.LEFT) before?.left else before?.right
            val from = index?.let { nodeCell(child, it) }
            val to = slot?.let { bufferCell(active.nodeId, it) }
            if (source == null || child == null || index == null || slot == null || element == null || from == null || to == null) emptyList()
            else listOf(FullMergeMotion(FullMergeMotionKind.BUFFER_WRITE, element, from, to, child, active.nodeId, index, slot))
        }
        FullMergeEvent.COPY_BACK -> {
            val index = step.copyBackIndex
            val element = step.selectedElement
            val from = index?.let { bufferCell(active.nodeId, it) }
            val to = index?.let { nodeCell(active.nodeId, it) }
            if (index == null || element == null || from == null || to == null) emptyList()
            else listOf(FullMergeMotion(FullMergeMotionKind.COPY_BACK, element, from, to, active.nodeId, active.nodeId, index, index))
        }
        FullMergeEvent.RETURN -> {
            val parent = step.returnToNodeId
            if (parent == null) emptyList() else active.currentElements.mapIndexedNotNull { offset, element ->
                val index = active.rangeStart + offset
                val from = nodeCell(active.nodeId, index) ?: return@mapIndexedNotNull null
                val to = nodeCell(parent, index) ?: return@mapIndexedNotNull null
                FullMergeMotion(FullMergeMotionKind.RETURN, element, from, to, active.nodeId, parent, index, index)
            }
        }
        else -> emptyList()
    }
}

/** A concise rendering of the same trace facts. Occurrence identities stay internal; explain selection using the values and runs. */
internal fun mergeFullEducationalExplanation(step: MergeSortFullTraceStep): String {
    val range = step.activeRange
    val low = range?.start ?: 0
    val high = range?.endExclusive ?: step.array.size
    val rangeText = "[$low..$high)"
    val middle = step.splitIndex
    val element = step.selectedElement
    val source = step.selectedSource
    val slot = step.newlyWrittenBufferSlot
    return when (step.event) {
        FullMergeEvent.START -> "Split to singletons, then merge sorted runs back up. Input: ${step.array}."
        FullMergeEvent.CALL_ENTER -> "Enter recursive sort for $rangeText."
        FullMergeEvent.DIVIDE -> if (middle == null) step.explanation else
            "Split $rangeText at $middle: [$low..$middle) and [$middle..$high)."
        FullMergeEvent.BASE_CASE -> if (low == high) "Empty range $rangeText: nothing to divide."
            else "One value (${step.workingArray[low]}) in $rangeText: already sorted."
        FullMergeEvent.MERGE_START -> if (middle == null) step.explanation else
            "Sorted runs [$low..$middle) and [$middle..$high): merge into buffer, then copy back."
        FullMergeEvent.COMPARE -> step.explanation
        FullMergeEvent.WRITE_BUFFER -> if (element == null || source == null || slot == null) step.explanation else {
            val from = source.name.lowercase()
            val equal = step.currentComparison?.let { it.leftElement.value == it.rightElement.value } == true
            if (equal && source == FullMergeSource.LEFT) "Equal keys: take left ${element.value} first → buffer[$slot]."
            else "Take $from ${element.value} → buffer[$slot]."
        }
        FullMergeEvent.FLUSH_REMAINING -> if (element == null || source == null || slot == null) step.explanation else {
            val exhausted = if (source == FullMergeSource.LEFT) "Right" else "Left"
            "$exhausted exhausted: copy ${source.name.lowercase()} ${element.value} → buffer[$slot] for $rangeText."
        }
        FullMergeEvent.COPY_BACK -> if (element == null || step.copyBackIndex == null) step.explanation else {
            val index = step.copyBackIndex
            "Copy buffer[$index] = ${element.value} to working[$index] (${step.copyBackProgress}/${high - low})." +
                if (step.copyBackProgress == high - low) " $rangeText sorted." else ""
        }
        FullMergeEvent.RETURN -> {
            val parent = step.nodes.firstOrNull { it.nodeId == step.returnToNodeId }
            if (parent == null) "Return sorted root $rangeText to caller."
            else "Return sorted $rangeText to parent [${parent.rangeStart}..${parent.rangeEndExclusive})."
        }
        FullMergeEvent.COMPLETE -> "Merge Sort complete: sorted array ${step.workingArray}."
    }
}
