package com.example.learndsandalgorithm.presentation.learn

internal enum class LinearSearchResult {
    NOT_EQUAL,
    FOUND,
    NOT_FOUND
}

internal data class LinearSearchTraceStep(
    val values: List<Int>,
    val target: Int,
    val currentIndex: Int?,
    val examinedValue: Int?,
    val result: LinearSearchResult,
    val foundIndex: Int?,
    val inspectedCount: Int,
    val isTerminal: Boolean,
    val explanation: String
)

internal object LinearSearchTrace {
    /** One immutable copy can safely back every snapshot in this read-only search. */
    private class InputSnapshot(input: List<Int>) : AbstractList<Int>() {
        private val entries = input.toIntArray()
        override val size: Int get() = entries.size
        override fun get(index: Int): Int = entries[index]
    }

    const val target = 10

    val values = listOf(4, 8, 2, 7, 5, 9, 1, 6, 3, 10)

    val steps: List<LinearSearchTraceStep> = generate(values, target)

    fun generate(input: List<Int>, target: Int): List<LinearSearchTraceStep> = buildList {
        val values = InputSnapshot(input)
        for ((index, value) in values.withIndex()) {
            val found = value == target
            add(
                LinearSearchTraceStep(
                    values = values,
                    target = target,
                    currentIndex = index,
                    examinedValue = value,
                    result = if (found) LinearSearchResult.FOUND else LinearSearchResult.NOT_EQUAL,
                    foundIndex = if (found) index else null,
                    inspectedCount = index + 1,
                    isTerminal = found,
                    explanation = if (found) {
                        "Check index $index: value $value == target $target. Target found at index $index."
                    } else if (index == values.lastIndex) {
                        "Check index $index: value $value != target $target. No indices remain to check."
                    } else {
                        "Check index $index: value $value != target $target. Continue to the next index."
                    }
                )
            )
            if (found) return@buildList
        }

        add(
            LinearSearchTraceStep(
                values = values,
                target = target,
                currentIndex = null,
                examinedValue = null,
                result = LinearSearchResult.NOT_FOUND,
                foundIndex = null,
                inspectedCount = values.size,
                isTerminal = true,
                explanation = "Target $target not found after inspecting all ${values.size} items."
            )
        )
    }
}
