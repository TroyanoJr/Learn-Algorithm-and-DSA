package com.example.learndsandalgorithm.presentation.learn

internal data class CounterexampleCoinOccurrence(
    val id: String,
    val index: Int,
    val value: Int
)

internal data class GreedyCounterexamplesSceneFrame(
    val step: GreedyCounterexamplesStep,
    val greedyCoins: List<CounterexampleCoinOccurrence>,
    val optimalCoins: List<CounterexampleCoinOccurrence>,
    val optimalRevealed: Boolean,
    val failureDemonstrated: Boolean,
    val finalVerdict: Boolean
)

internal data class GreedyCounterexamplesScenePresentation(
    val frames: List<GreedyCounterexamplesSceneFrame>,
    val maximumGreedyCoinCount: Int,
    val maximumOptimalCoinCount: Int
)

internal object DedicatedGreedyCounterexamplesSceneBuilder {
    fun build(steps: List<GreedyCounterexamplesStep>): GreedyCounterexamplesScenePresentation {
        require(steps.isNotEmpty())
        val frames = steps.map { step ->
            val revealed = step.status == CounterexampleStatus.COMPARE_OPTIMAL || step.status == CounterexampleStatus.FINISHED
            val optimalCoins = if (revealed) step.optimalCoins.mapIndexed { index, value ->
                CounterexampleCoinOccurrence("optimal-coin-$index", index, value)
            } else emptyList()
            val greedyCoins = step.greedyCoins.mapIndexed { index, value ->
                CounterexampleCoinOccurrence("greedy-coin-$index", index, value)
            }
            val comparisonConfirmsFailure = revealed && step.optimalExists &&
                step.greedyRemaining >= 0 &&
                greedyCoins.all { it.value > 0 && it.value in step.denominations } &&
                optimalCoins.all { it.value > 0 && it.value in step.denominations } &&
                greedyCoins.sumOf { it.value.toLong() } + step.greedyRemaining == step.targetAmount.toLong() &&
                optimalCoins.sumOf { it.value.toLong() } == step.targetAmount.toLong() &&
                (step.greedyRemaining > 0 || greedyCoins.size > optimalCoins.size)
            GreedyCounterexamplesSceneFrame(
                step = step,
                greedyCoins = greedyCoins,
                optimalCoins = optimalCoins,
                optimalRevealed = revealed,
                failureDemonstrated = comparisonConfirmsFailure,
                finalVerdict = step.status == CounterexampleStatus.FINISHED && comparisonConfirmsFailure
            )
        }
        return GreedyCounterexamplesScenePresentation(
            frames = frames,
            maximumGreedyCoinCount = frames.maxOf { it.greedyCoins.size },
            maximumOptimalCoinCount = steps.maxOf { it.optimalCoins.size }
        )
    }
}

internal fun counterexampleHeaderBadgeText(frame: GreedyCounterexamplesSceneFrame): String = when {
    frame.finalVerdict -> "FAILED GREEDY"
    frame.step.status == CounterexampleStatus.FINISHED && !frame.step.optimalExists -> "NO SOLUTION"
    frame.step.status == CounterexampleStatus.FINISHED -> "COMPARISON COMPLETE"
    else -> "COMPARING"
}

internal fun counterexampleOptimalHeadingText(): String = "OPTIMAL (DP)"

internal fun counterexampleOptimalCountText(frame: GreedyCounterexamplesSceneFrame): String = when {
    !frame.optimalRevealed -> "REVEALED AT COMPARISON"
    !frame.step.optimalExists -> "No solution"
    else -> "Result: ${frame.optimalCoins.size} coins"
}

internal fun counterexampleInsightHeadingText(frame: GreedyCounterexamplesSceneFrame): String = when {
    !frame.optimalRevealed -> "LOCAL VS GLOBAL CHOICES:"
    frame.failureDemonstrated -> "WHY GREEDY FAILS HERE:"
    !frame.step.optimalExists -> "WHY NO SOLUTION EXISTS:"
    else -> "GREEDY AND THE OPTIMUM:"
}

internal fun counterexampleInsightBodyText(frame: GreedyCounterexamplesSceneFrame): String {
    if (!frame.optimalRevealed) return "Optimal result and explanation are revealed at comparison."
    val step = frame.step
    if (frame.failureDemonstrated && step.targetAmount == 6 && step.denominations.toSet() == setOf(4, 3, 1) &&
        step.greedyCoins == listOf(4, 1, 1) && step.optimalCoins == listOf(3, 3)) {
        return GreedyCounterexampleSceneBuilder.WHY_GREEDY_FAILS
    }
    return when {
        !step.optimalExists -> "The minimum-coin DP found no complete solution using these denominations. Greedy remainder: ${step.greedyRemaining}."
        frame.failureDemonstrated -> {
            val first = step.greedyCoins.firstOrNull()
            val local = if (first != null) "Picking $first first leaves ${step.targetAmount - first}. " else ""
            val difference = if (step.greedyRemaining > 0) "Greedy leaves ${step.greedyRemaining} unsolved; the optimal result reaches the target." else
                "Greedy uses ${step.greedyCoins.size} coins; the optimal result uses ${step.optimalCoins.size}."
            "$local$difference Local best != Global best!"
        }
        else -> "The greedy result matches the optimal coin count for this input. This does not prove a general greedy guarantee."
    }
}

internal fun comparisonSummaryText(frame: GreedyCounterexamplesSceneFrame): String = when {
    !frame.optimalRevealed -> "GREEDY PICKS SHOWN · OPTIMAL RESULT NOT YET REVEALED"
    !frame.step.optimalExists -> "NO COMPLETE SOLUTION EXISTS"
    frame.failureDemonstrated && frame.step.greedyRemaining > 0 -> "GREEDY LEFT ${frame.step.greedyRemaining}; A SOLUTION EXISTS"
    frame.failureDemonstrated -> "${frame.greedyCoins.size} GREEDY COINS > ${frame.optimalCoins.size} OPTIMAL COINS"
    else -> "GREEDY MATCHES THE OPTIMAL COIN COUNT"
}

internal fun proofConclusionText(frame: GreedyCounterexamplesSceneFrame): String = when {
    frame.finalVerdict && frame.step.greedyRemaining > 0 -> "COUNTEREXAMPLE PROVEN · GREEDY IS INCOMPLETE"
    frame.finalVerdict -> "COUNTEREXAMPLE PROVEN · GREEDY IS SUBOPTIMAL"
    frame.failureDemonstrated && frame.step.greedyRemaining > 0 -> "COMPARISON SHOWS GREEDY IS INCOMPLETE"
    frame.failureDemonstrated -> "COMPARISON SHOWS GREEDY IS NOT MINIMAL"
    frame.optimalRevealed && !frame.step.optimalExists -> "NO SOLUTION · NOT A GREEDY COUNTEREXAMPLE"
    frame.optimalRevealed -> "OPTIMAL HERE · NO UNIVERSAL GUARANTEE"
    else -> "A COUNTEREXAMPLE REFUTES A UNIVERSAL CLAIM"
}

internal fun greedyCounterexampleStatusText(step: GreedyCounterexamplesStep): String = when (step.status) {
    CounterexampleStatus.INIT -> "COUNTEREXAMPLE: TARGET ${step.targetAmount} WITH ${step.denominations}"
    CounterexampleStatus.GREEDY_STEP_1, CounterexampleStatus.GREEDY_STEP_2, CounterexampleStatus.GREEDY_STEP_3 -> {
        val suffix = when {
            step.greedyRemaining == 0 -> " (TOTAL ${step.greedyCoins.size} COINS)"
            step.greedyCoins.size == 1 -> " (LARGEST FIT)"
            else -> ""
        }
        "GREEDY CHOICE ${step.greedyCoins.size}: PICK ${step.greedyCoins.lastOrNull()}$suffix"
    }
    CounterexampleStatus.COMPARE_OPTIMAL -> if (step.optimalExists) "OPTIMAL SOLUTION: ${step.optimalCoins} (${step.optimalCoins.size} COINS)" else "NO SOLUTION"
    CounterexampleStatus.FINISHED -> step.badgeText
}
