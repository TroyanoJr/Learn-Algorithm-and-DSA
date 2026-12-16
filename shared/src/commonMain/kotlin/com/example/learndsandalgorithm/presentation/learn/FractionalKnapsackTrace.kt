package com.example.learndsandalgorithm.presentation.learn

internal data class KnapsackItem(
    val name: String,
    val weight: Double,
    val value: Double
) {
    val ratio: Double get() = if (weight > 0) value / weight else 0.0
}

internal data class ItemSelection(
    val item: KnapsackItem,
    val takenWeight: Double,
    val takenValue: Double,
    val fraction: Double
)

internal enum class FractionalKnapsackStatus {
    INIT,
    SORTED,
    EVALUATING,
    TAKE_FULL,
    TAKE_FRACTION,
    FINISHED
}

internal data class FractionalKnapsackStep(
    val capacity: Double = 50.0,
    val remainingCapacity: Double = 50.0,
    val totalValue: Double = 0.0,
    val items: List<KnapsackItem> = emptyList(),
    val sortedItems: List<KnapsackItem> = emptyList(),
    val currentItemIndex: Int? = null,
    val currentItem: KnapsackItem? = null,
    val selections: List<ItemSelection> = emptyList(),
    val status: FractionalKnapsackStatus = FractionalKnapsackStatus.INIT,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false
)

internal object FractionalKnapsackTrace {

    val defaultItems = listOf(
        KnapsackItem("A", 10.0, 60.0),
        KnapsackItem("B", 20.0, 100.0),
        KnapsackItem("C", 30.0, 120.0)
    )

    fun createTrace(
        items: List<KnapsackItem> = defaultItems,
        capacity: Double = 50.0
    ): List<FractionalKnapsackStep> {
        require(capacity.isFinite() && capacity >= 0.0) { "Capacity must be finite and nonnegative" }
        require(items.all { it.weight.isFinite() && it.weight > 0.0 && it.value.isFinite() && it.value >= 0.0 && it.ratio.isFinite() }) {
            "Items require finite positive weights, finite nonnegative values and finite ratios"
        }
        require(items.all { it.value == 0.0 || it.ratio > 0.0 }) {
            "Positive item values require representable positive ratios"
        }
        require(items.fold(0.0) { total, item -> total + item.value }.isFinite()) { "Total item value must be finite" }
        val steps = mutableListOf<FractionalKnapsackStep>()
        val sorted = items.sortedByDescending { it.ratio }
        val selections = mutableListOf<ItemSelection>()
        var remainingCap = capacity
        var totalVal = 0.0

        // Step 0: INIT
        steps.add(
            FractionalKnapsackStep(
                capacity = capacity,
                remainingCapacity = remainingCap,
                totalValue = totalVal,
                items = items,
                sortedItems = sorted,
                status = FractionalKnapsackStatus.INIT,
                explanation = "Fractional Knapsack: Capacity = ${formatGreedyDecimal(capacity)}. Items: ${items.map { "${it.name}(w:${formatGreedyDecimal(it.weight)}, v:${formatGreedyDecimal(it.value)})" }}. Goal: maximize total value.",
                badgeText = "READY · CAPACITY ${formatGreedyDecimal(capacity)}"
            )
        )

        // Step 1: SORTED
        steps.add(
            FractionalKnapsackStep(
                capacity = capacity,
                remainingCapacity = remainingCap,
                totalValue = totalVal,
                items = items,
                sortedItems = sorted,
                status = FractionalKnapsackStatus.SORTED,
                explanation = "Calculate value/weight ratio for each item and sort descending: ${sorted.map { "${it.name}: ${formatGreedyDecimal(it.ratio)}" }}. Highest ratio gives most value per weight unit.",
                badgeText = "SORTED BY RATIO (DESCENDING)"
            )
        )

        for ((idx, item) in sorted.withIndex()) {
            if (remainingCap <= 0) break

            // EVALUATING
            steps.add(
                FractionalKnapsackStep(
                    capacity = capacity,
                    remainingCapacity = remainingCap,
                    totalValue = totalVal,
                    items = items,
                    sortedItems = sorted,
                    currentItemIndex = idx,
                    currentItem = item,
                    selections = selections.toList(),
                    status = FractionalKnapsackStatus.EVALUATING,
                    explanation = "Evaluate item ${item.name} (w:${formatGreedyDecimal(item.weight)}, v:${formatGreedyDecimal(item.value)}, ratio:${formatGreedyDecimal(item.ratio)}). Remaining capacity = ${formatGreedyDecimal(remainingCap)}.",
                    badgeText = "EVALUATE ${item.name} (RATIO ${formatGreedyDecimal(item.ratio)})"
                )
            )

            if (item.weight <= remainingCap) {
                val takenW = item.weight
                val takenV = item.value
                val frac = 1.0
                selections.add(ItemSelection(item, takenW, takenV, frac))
                remainingCap -= takenW
                totalVal += takenV

                // TAKE_FULL
                steps.add(
                    FractionalKnapsackStep(
                        capacity = capacity,
                        remainingCapacity = remainingCap,
                        totalValue = totalVal,
                        items = items,
                        sortedItems = sorted,
                        currentItemIndex = idx,
                        currentItem = item,
                        selections = selections.toList(),
                        status = FractionalKnapsackStatus.TAKE_FULL,
                        explanation = "Take 100% of ${item.name}. Added weight ${formatGreedyDecimal(takenW)}, value ${formatGreedyDecimal(takenV)}. Remaining capacity = ${formatGreedyDecimal(remainingCap)}, Total value = ${formatGreedyDecimal(totalVal)}.",
                        badgeText = "TAKE FULL ${item.name} (+${formatGreedyDecimal(takenV)} VALUE)"
                    )
                )
            } else {
                val fraction = remainingCap / item.weight
                require(fraction > 0.0) { "Selected fraction is too small to represent as Double" }
                val takenW = remainingCap
                val takenV = item.value * fraction
                selections.add(ItemSelection(item, takenW, takenV, fraction))
                totalVal += takenV
                remainingCap = 0.0

                // TAKE_FRACTION
                val pctStr = formatGreedyPercent(fraction)
                steps.add(
                    FractionalKnapsackStep(
                        capacity = capacity,
                        remainingCapacity = remainingCap,
                        totalValue = totalVal,
                        items = items,
                        sortedItems = sorted,
                        currentItemIndex = idx,
                        currentItem = item,
                        selections = selections.toList(),
                        status = FractionalKnapsackStatus.TAKE_FRACTION,
                        explanation = "Take $pctStr (${formatGreedyDecimal(takenW)} / ${formatGreedyDecimal(item.weight)}) fraction of ${item.name}. Added weight ${formatGreedyDecimal(takenW)}, value ${formatGreedyDecimal(takenV)}. Capacity filled (0 remaining).",
                        badgeText = "TAKE $pctStr FRACTION OF ${item.name} (+${formatGreedyDecimal(takenV)} VALUE)"
                    )
                )
            }
        }

        // FINISHED
        steps.add(
            FractionalKnapsackStep(
                capacity = capacity,
                remainingCapacity = remainingCap,
                totalValue = totalVal,
                items = items,
                sortedItems = sorted,
                selections = selections.toList(),
                status = FractionalKnapsackStatus.FINISHED,
                explanation = "Fractional knapsack complete! Total Value = ${formatGreedyDecimal(totalVal)}. Value-per-weight ratio strategy is globally optimal when item fractioning is allowed. Complexity: O(N log N).",
                badgeText = "COMPLETE: TOTAL VALUE ${formatGreedyDecimal(totalVal)}",
                isTerminal = true
            )
        )

        return steps
    }
}
