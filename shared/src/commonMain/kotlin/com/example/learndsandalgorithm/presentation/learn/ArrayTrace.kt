package com.example.learndsandalgorithm.presentation.learn

internal data class ArrayResizeStep(
    val stageLabel: String,
    val storageSlots: List<String?>,
    val preservedStorageSlots: List<String?>? = null,
    val highlightedIndices: Set<Int>,
    val explanationText: String
)

internal data class ArrayTraversalStep(
    val currentIndex: Int,
    val arrayData: List<String>,
    val visitedCount: Int,
    val explanationText: String,
    val badgeText: String,
    val isCompleted: Boolean
)

internal data class ArrayInsertDeleteStep(
    val stepIndex: Int,
    val displayItems: List<String>,
    val highlightedIndices: Set<Int>,
    val explanationText: String,
    val badgeText: String,
    val isCompleted: Boolean
)

internal object ArrayTrace {
    val defaultInitialResizeValues = listOf<String?>("10", "20", "30", "40")
    val defaultTraversalData = listOf("10", "25", "42", "67", "91", "116", "135", "158", "176", "204")
    val defaultInsertDeleteData = listOf("10", "20", "30", "40", "50", "60", "70", "80", "90", "100")

    fun resizeSteps(initialValues: List<String?> = defaultInitialResizeValues): List<ArrayResizeStep> {
        require(initialValues.none { it.isNullOrBlank() }) { "Initial values must occupy their slots." }
        val initialCapacity = initialValues.size + 1
        val fullArray = initialValues + "50"
        val newCapacity = initialCapacity * 2
        val copiedArray = fullArray + List(newCapacity - fullArray.size) { null }
        return listOf(
            ArrayResizeStep(
                stageLabel = "CURRENT STORAGE",
                storageSlots = initialValues + null,
                preservedStorageSlots = null,
                highlightedIndices = setOf(initialValues.size),
                explanationText = "${initialValues.size} values use ${initialValues.size} of $initialCapacity slots. Append 50 into the free slot at index ${initialValues.size}."
            ),
            ArrayResizeStep(
                stageLabel = "CAPACITY FULL",
                storageSlots = fullArray,
                preservedStorageSlots = null,
                highlightedIndices = setOf(initialValues.size),
                explanationText = "All $initialCapacity slots are occupied. Appending 60 now requires a larger array."
            ),
            ArrayResizeStep(
                stageLabel = "NEW STORAGE",
                storageSlots = List(newCapacity) { null },
                preservedStorageSlots = fullArray,
                highlightedIndices = emptySet(),
                explanationText = "Allocate new storage with $newCapacity slots. The old $initialCapacity-value array is still intact."
            ),
            ArrayResizeStep(
                stageLabel = "VALUES COPIED",
                storageSlots = copiedArray,
                preservedStorageSlots = null,
                highlightedIndices = (0 until fullArray.size).toSet(),
                explanationText = "Copy each of the $initialCapacity existing values to the same index in the new storage."
            ),
            ArrayResizeStep(
                stageLabel = "APPENDED",
                storageSlots = fullArray + "60" + List(newCapacity - fullArray.size - 1) { null },
                preservedStorageSlots = null,
                highlightedIndices = setOf(fullArray.size),
                explanationText = "Append 60 at index $initialCapacity. Size is ${initialCapacity + 1} and capacity is $newCapacity."
            )
        )
    }

    fun traversalSteps(arrayData: List<String> = defaultTraversalData): List<ArrayTraversalStep> {
        val totalElements = arrayData.size
        return buildList {
            // Unstarted / Ready step at -1
            add(
                ArrayTraversalStep(
                    currentIndex = -1,
                    arrayData = arrayData,
                    visitedCount = 0,
                    explanationText = "Start at index 0, then visit each element from left to right.",
                    badgeText = "READY",
                    isCompleted = false
                )
            )
            for (index in 0 until totalElements) {
                add(
                    ArrayTraversalStep(
                        currentIndex = index,
                        arrayData = arrayData,
                        visitedCount = index + 1,
                        explanationText = "Visiting index $index: value = ${arrayData[index]}.",
                        badgeText = "STEP ${index + 1} OF $totalElements",
                        isCompleted = false
                    )
                )
            }
            // Terminal step at totalElements
            add(
                ArrayTraversalStep(
                    currentIndex = totalElements,
                    arrayData = arrayData,
                    visitedCount = totalElements,
                    explanationText = "Traversal complete! All $totalElements elements have been visited.",
                    badgeText = "COMPLETED",
                    isCompleted = true
                )
            )
        }
    }

    fun insertDeleteSteps(
        operationMode: String = "INSERT",
        baseArray: List<String> = defaultInsertDeleteData
    ): List<ArrayInsertDeleteStep> {
        require(operationMode == "INSERT" || operationMode == "DELETE") { "Unknown array operation: $operationMode" }
        require(baseArray.size >= 2) { "The demonstration needs at least two elements for indices 1 and 2." }
        require(baseArray.none { it.isBlank() }) { "Array values must not be blank: blank slots represent gaps." }
        val insertion = operationMode == "INSERT"
        val target = if (insertion) 2 else 1
        val states = mutableListOf(baseArray)
        val descriptions = mutableListOf<String>()
        val highlights = mutableListOf<Set<Int>>()
        descriptions += if (insertion) "Insert 25 at index 2 in the ${baseArray.size}-value array. One free capacity slot is available at index ${baseArray.size}."
            else "Delete ${baseArray[target]} at index $target. The following values will shift left."
        highlights += setOf(target)
        val working = baseArray.toMutableList()
        if (insertion) {
            working.add("  ")
            states += working.toList()
            descriptions += "Create the free slot at index ${baseArray.size}. Size remains ${baseArray.size}; no values have moved yet."
            highlights += setOf(baseArray.size)
            for (source in baseArray.lastIndex downTo target) {
                val value = working[source]
                working[source + 1] = value
                working[source] = "  "
                states += working.toList()
                descriptions += "Shift $value from index $source to ${source + 1}; the gap moves to index $source."
                highlights += setOf(source, source + 1)
            }
            working[target] = "25"
            states += working.toList()
            descriptions += "Place 25 in the gap at index $target. The resulting array contains ${working.size} elements."
            highlights += setOf(target)
        } else {
            working[target] = "  "
            states += working.toList()
            descriptions += "Remove ${baseArray[target]} and leave a temporary gap at index $target."
            highlights += setOf(target)
            for (source in target + 1..baseArray.lastIndex) {
                val value = working[source]
                working[source - 1] = value
                working[source] = "  "
                states += working.toList()
                descriptions += "Shift $value from index $source to ${source - 1}; the gap moves to index $source."
                highlights += setOf(source - 1, source)
            }
            working.removeAt(working.lastIndex)
            states += working.toList()
            descriptions += "Drop the unused trailing slot. The resulting array contains ${working.size} elements."
            highlights += setOf(working.lastIndex)
        }
        return states.mapIndexed { index, items ->
            ArrayInsertDeleteStep(
                stepIndex = index,
                displayItems = items,
                highlightedIndices = highlights[index],
                explanationText = descriptions[index],
                badgeText = when (index) {
                    0 -> "READY"
                    states.lastIndex -> "COMPLETED"
                    else -> "STEP $index OF ${states.lastIndex}"
                },
                isCompleted = index == states.lastIndex
            )
        }
    }
}
