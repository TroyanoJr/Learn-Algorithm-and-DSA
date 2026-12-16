package com.example.learndsandalgorithm.presentation.learn

internal enum class CounterexampleStatus {
    INIT,
    GREEDY_STEP_1,
    GREEDY_STEP_2,
    GREEDY_STEP_3,
    COMPARE_OPTIMAL,
    FINISHED
}

internal data class GreedyCounterexamplesStep(
    val targetAmount: Int = 6,
    val denominations: List<Int> = listOf(4, 3, 1),
    val greedyRemaining: Int = 6,
    val greedyCoins: List<Int> = emptyList(),
    val optimalCoins: List<Int> = listOf(3, 3),
    val optimalExists: Boolean = true,
    val status: CounterexampleStatus = CounterexampleStatus.INIT,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false
)

internal object GreedyCounterexamplesTrace {

    fun createTrace(
        target: Int = 6,
        denominations: List<Int> = listOf(4, 3, 1)
    ): List<GreedyCounterexamplesStep> {
        require(target in 0..200) { "Counterexample snapshot target must be in 0..200" }
        require(denominations.all { it > 0 }) { "Denominations must be positive" }
        val sorted = denominations.distinct().sortedDescending()
        val counts = IntArray(target + 1) { target + 1 }
        val chosen = IntArray(target + 1) { -1 }
        counts[0] = 0
        for (amount in 1..target) for (coin in sorted) {
            if (coin <= amount && counts[amount - coin] + 1 < counts[amount]) {
                counts[amount] = counts[amount - coin] + 1
                chosen[amount] = coin
            }
        }
        val exists = counts[target] <= target
        val optimal = mutableListOf<Int>()
        if (exists) {
            var amount = target
            while (amount > 0) {
                val coin = chosen[amount]
                check(coin > 0)
                optimal += coin
                amount -= coin
            }
        }
        val steps = mutableListOf<GreedyCounterexamplesStep>()
        val greedy = mutableListOf<Int>()
        var remaining = target
        fun add(status: CounterexampleStatus, explanation: String, badge: String, terminal: Boolean = false) {
            steps += GreedyCounterexamplesStep(targetAmount = target, denominations = denominations.toList(),
                greedyRemaining = remaining, greedyCoins = greedy.toList(), optimalCoins = optimal.toList(),
                optimalExists = exists, status = status, explanation = explanation, badgeText = badge, isTerminal = terminal)
        }
        add(CounterexampleStatus.INIT, "Greedy Counterexample: Make amount $target with coins $denominations. Compare largest-first greedy choice vs optimal DP solution.", "READY · TARGET $target WITH $denominations")
        for (coin in sorted) while (coin <= remaining) {
            val previous = remaining
            remaining -= coin
            greedy += coin
            val status = when (greedy.size) {
                1 -> CounterexampleStatus.GREEDY_STEP_1
                2 -> CounterexampleStatus.GREEDY_STEP_2
                else -> CounterexampleStatus.GREEDY_STEP_3
            }
            val skipped = sorted.filter { it > previous }
                .joinToString(", ") { "Coin $it > $previous (skip)" }
            val prefix = if (skipped.isEmpty()) "" else "$skipped. "
            val result = if (remaining == 0) " Greedy finished with ${greedy.size} coins: $greedy." else ""
            add(status,
                "Greedy Choice ${greedy.size}: ${prefix}Pick ${if (greedy.size == 1) "largest fitting coin " else "coin "}$coin ≤ $previous. Remaining amount: $previous - $coin = $remaining. Greedy coin list: $greedy.$result",
                if (remaining == 0) "GREEDY RESULT: ${greedy.size} COINS $greedy" else "GREEDY STEP ${greedy.size}: PICK $coin (REM $remaining)")
        }
        val failure = exists && (remaining != 0 || greedy.size > optimal.size)
        val comparison = if (exists) {
            val sum = if (optimal.isEmpty()) "0" else optimal.joinToString(" + ")
            val relation = when {
                remaining > 0 -> "Greedy stopped with remainder $remaining; a complete solution exists."
                greedy.size > optimal.size -> "${optimal.size} coins < ${greedy.size} coins."
                else -> "Both methods use ${optimal.size} coins."
            }
            "Optimal DP solution: $optimal. Total amount: $sum = $target using ${optimal.size} coins. Greedy: $greedy. $relation"
        } else "No solution exists for target $target using these denominations; greedy remainder is $remaining."
        add(CounterexampleStatus.COMPARE_OPTIMAL, comparison, if (exists) "OPTIMAL RESULT: ${optimal.size} COINS $optimal" else "NO SOLUTION")
        val conclusion = if (failure) "COUNTEREXAMPLE PROVEN: The locally optimal greedy choice (${greedy.first()}) does not reach the global optimum. Greedy choice property fails here! $comparison"
            else if (exists) "Greedy is optimal for this particular input; this example does not prove a general greedy guarantee. $comparison"
            else "Neither method found a solution; this input does not demonstrate a greedy counterexample. $comparison"
        add(CounterexampleStatus.FINISHED, conclusion,
            when {
                failure && remaining > 0 -> "COUNTEREXAMPLE PROVEN: GREEDY IS INCOMPLETE"
                failure -> "COUNTEREXAMPLE PROVEN: GREEDY IS SUBOPTIMAL"
                !exists -> "COMPARISON COMPLETE: NO SOLUTION"
                else -> "COMPARISON COMPLETE: GREEDY IS OPTIMAL HERE"
            }, true)
        return steps
    }
}
