package com.example.learndsandalgorithm.presentation.learn

internal enum class HeapSortEvent {
    START,
    BUILD_COMPARE,
    BUILD_SWAP,
    BUILD_MAX_HEAP,
    SIFT_COMPARE,
    SWAP_ROOT_TO_END,
    SIFT_DOWN_ROOT,
    SORT_COMPLETE
}

internal data class HeapSortTraceStep(
    val array: List<Int>,
    val heapBoundaryIndex: Int,
    val currentRootIndex: Int? = null,
    val largerChildIndex: Int? = null,
    val swappedIndices: Pair<Int, Int>? = null,
    val buildSwaps: List<Pair<Int, Int>> = emptyList(),
    val event: HeapSortEvent,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false
)

internal object HeapSortTrace {

    fun stepsForHeapSort(
        initialArr: List<Int> = listOf(4, 1, 3, 2)
    ): List<HeapSortTraceStep> {
        val steps = mutableListOf<HeapSortTraceStep>()
        val a = initialArr.toMutableList()
        val n = a.size

        fun snapshot(
            boundary: Int,
            rootIdx: Int? = null,
            childIdx: Int? = null,
            swapped: Pair<Int, Int>? = null,
            buildSwaps: List<Pair<Int, Int>> = emptyList(),
            event: HeapSortEvent,
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String
        ) = HeapSortTraceStep(
            array = a.toList(),
            heapBoundaryIndex = boundary,
            currentRootIndex = rootIdx,
            largerChildIndex = childIdx,
            swappedIndices = swapped,
            buildSwaps = buildSwaps.toList(),
            event = event,
            explanation = explanation,
            badgeText = badgeText,
            isTerminal = isTerminal
        )

        // Step 0: Ready
        steps.add(
            snapshot(
                boundary = n - 1,
                event = HeapSortEvent.START,
                explanation = "Heap Sort: Sorts [${initialArr.joinToString(", ")}] in-place in O(N log N) time and O(1) space using a Max-Heap.",
                badgeText = "READY · HEAP SORT"
            )
        )

        if (n == 0) {
            steps.add(snapshot(
                boundary = -1,
                event = HeapSortEvent.SORT_COMPLETE,
                isTerminal = true,
                explanation = "HEAP SORT COMPLETE! The input is empty, so the sorted result is empty.",
                badgeText = "SORTED: []"
            ))
            return steps
        }

        // A single sift implementation emits every actual comparison and exchange.
        fun sift(start: Int, size: Int, building: Boolean) {
            var parent = start
            while (size >= 2 && parent <= (size - 2) / 2) {
                val left = parent * 2 + 1
                val right = left + 1
                val child = if (right < size && a[right] > a[left]) right else left
                val value = a[parent]
                val larger = a[child]
                val phase = if (building) "BUILD" else "SIFT DOWN"
                val selection = if (right < size) "Children ${a[left]} and ${a[right]}: choose $larger at [$child]." else "Only child $larger at [$child]."
                steps.add(snapshot(size - 1, parent, child,
                    event = if (building) HeapSortEvent.BUILD_COMPARE else HeapSortEvent.SIFT_COMPARE,
                    explanation = "$phase: $selection Compare parent $value with $larger; " +
                        if (value >= larger) "heap order holds." else "swap required.",
                    badgeText = "$phase: $value ${if (value >= larger) ">=" else "<"} $larger"))
                if (value >= larger) break
                a[parent] = larger
                a[child] = value
                steps.add(snapshot(size - 1, child, child, swapped = parent to child,
                    event = if (building) HeapSortEvent.BUILD_SWAP else HeapSortEvent.SIFT_DOWN_ROOT,
                    explanation = "$phase: Swap $value at [$parent] with $larger at [$child]. Continue from [$child].",
                    badgeText = "$phase: SWAP $value ↔ $larger"))
                parent = child
            }
        }

        for (i in n / 2 - 1 downTo 0) sift(i, n, true)
        steps.add(snapshot(n - 1, event = HeapSortEvent.BUILD_MAX_HEAP,
            explanation = "BUILD MAX-HEAP: Root ${a[0]} is the maximum. All parent-child pairs satisfy max-heap order.",
            badgeText = "MAX-HEAP BUILT [${a.joinToString(", ")}]"))

        var boundary = n - 1
        while (boundary > 0) {
            val rootMax = a[0]
            val lastItem = a[boundary]
            a[0] = lastItem
            a[boundary] = rootMax
            steps.add(snapshot(boundary - 1, swapped = 0 to boundary,
                event = HeapSortEvent.SWAP_ROOT_TO_END,
                explanation = "SWAP MAX: Move $rootMax from [0] to [$boundary], and $lastItem to the root. The sorted suffix grows.",
                badgeText = "PLACED MAX $rootMax AT [$boundary]"))
            sift(0, boundary, false)
            boundary--
        }

        // Complete
        steps.add(
            snapshot(
                boundary = -1,
                event = HeapSortEvent.SORT_COMPLETE,
                isTerminal = true,
                explanation = "HEAP SORT COMPLETE! Array fully sorted ascending: [${a.joinToString(", ")}]. Total complexity: O(N log N) time, O(1) auxiliary space.",
                badgeText = "SORTED: [${a.joinToString(", ")}]"
            )
        )

        return steps
    }

}
