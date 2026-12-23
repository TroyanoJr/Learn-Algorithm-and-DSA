package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp

private val R1AlgorithmGreen = Color(0xFF10B981)
private val R1AlgorithmOrange = Color(0xFFFA6E13)
private val R1AlgorithmBlue = Color(0xFF38BDF8)
private val R1AlgorithmRed = Color(0xFFEF4444)

internal fun r1AlgorithmSecondary(text: String, color: Color = R1AlgorithmGreen) = R2SecondaryDetail(text, color, 10.sp)

private fun r1AlgorithmLines(base: TextStyle, index: Int, total: Int, step: R2EssentialStep,
    heading: String, compact: Boolean): List<VisualizerEssentialText> =
    r1DataStructureLines(base, index, total, step, compact).mapIndexed { i, line ->
        when (i) {
            2 -> line.copy(text = heading)
            3 -> line.copy(style = line.style.copy(fontSize = if (compact) 11.sp else 13.sp,
                lineHeight = if (compact) 14.sp else 16.sp))
            else -> line
        }
    }

/** Opt-in only. A fixed compact profile is used for Activity Selection, whose scene overflow is dynamic. */
@Composable
internal fun R1AlgorithmDetails(key: String, heading: String, sequence: List<R2EssentialStep>, index: Int,
    operationColor: Color, overflow: List<R2SecondaryDetail> = emptyList(), dynamicOverflow: Boolean = false) {
    val base = LocalTextStyle.current
    val current = sequence[index].let { it.copy(details = it.details + overflow) }
    val normal = remember(sequence, base, heading, dynamicOverflow) {
        if (dynamicOverflow) null else sequence.mapIndexed { i, step -> r1AlgorithmLines(base, i, sequence.size, step, heading, false) }
    }
    val compact = remember(sequence, base, heading, dynamicOverflow) {
        if (dynamicOverflow) null else sequence.mapIndexed { i, step -> r1AlgorithmLines(base, i, sequence.size, step, heading, true) }
    }
    R1NaturalDetailsPanel(key, index, sequence.size,
        r1AlgorithmLines(base, index, sequence.size, current, heading, false),
        r1AlgorithmLines(base, index, sequence.size, current, heading, true), normal, compact,
        displayColor = { if (it == 3) operationColor else null })
}

@Composable
internal fun R1GreedyCoinDetails(steps: List<GreedyCoinChangeStep>, index: Int) {
    val sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText,
        listOf(r1AlgorithmSecondary("Sort: O(D log D)\nScan: O(D + K)"))) } }
    val color = when (steps[index].status) {
        CoinChangeStatus.TAKE_COIN -> R1AlgorithmGreen
        CoinChangeStatus.FINISHED -> if (steps[index].remainingAmount == 0) R1AlgorithmGreen else R1AlgorithmRed
        CoinChangeStatus.SKIP_COIN -> R1AlgorithmRed
        CoinChangeStatus.CONSIDERING -> R1AlgorithmOrange
        CoinChangeStatus.INIT -> R1AlgorithmBlue
    }
    R1AlgorithmDetails("greedy-coin", "GREEDY DECISION", sequence, index, color)
}

@Composable
internal fun R1GreedyCounterexampleDetails(steps: List<GreedyCounterexamplesStep>, index: Int) {
    val sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText,
        listOf(r1AlgorithmSecondary("Proof by Counterexample", R1AlgorithmOrange))) } }
    val step = steps[index]
    val color = when (step.status) {
        CounterexampleStatus.FINISHED -> when {
            step.optimalExists && (step.greedyRemaining != 0 || step.greedyCoins.size > step.optimalCoins.size) -> R1AlgorithmRed
            !step.optimalExists -> R1AlgorithmBlue
            else -> R1AlgorithmGreen
        }
        CounterexampleStatus.COMPARE_OPTIMAL -> if (step.optimalExists) R1AlgorithmGreen else R1AlgorithmBlue
        CounterexampleStatus.INIT -> R1AlgorithmBlue
        else -> R1AlgorithmOrange
    }
    R1AlgorithmDetails("greedy-counterexample", "GREEDY PROOF VERDICT", sequence, index, color)
}

@Composable
internal fun R1ActivitySelectionDetails(steps: List<ActivitySelectionStep>, index: Int, overflowItems: List<GreedySceneItem>) {
    val sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText,
        listOf(r1AlgorithmSecondary("Complexity: O(N log N)"))) } }
    val color = when (steps[index].status) {
        ActivitySelectionStatus.SELECTED, ActivitySelectionStatus.FINISHED -> R1AlgorithmGreen
        ActivitySelectionStatus.REJECTED -> R1AlgorithmRed
        ActivitySelectionStatus.CHECKING, ActivitySelectionStatus.SORTED -> R1AlgorithmOrange
        else -> R1AlgorithmBlue
    }
    val extras = greedyDetailsProjection(null, overflowItems, true, "Activity timeline detail")
        .filter { it.elementId != "steps" }.flatMap { section -> listOf(
            r1AlgorithmSecondary(section.heading, Color(0xFF9CA3AF)), r1AlgorithmSecondary(section.explanation, Color.White)) }
    R1AlgorithmDetails("greedy-activity", GreedyRendererText.DECISION_HEADING, sequence, index, color, extras, dynamicOverflow = true)
}

@Composable
internal fun R1NestedIterationDetails(steps: List<NestedIterationStep>, index: Int) {
    val sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText,
        listOf(r1AlgorithmSecondary("Complexity: O(M × N) Time, O(1) Auxiliary Space"))) } }
    val color = when (steps[index].action) {
        NestedIterationAction.INNER_PASS, NestedIterationAction.FINISHED -> R1AlgorithmGreen
        NestedIterationAction.OUTER_PASS -> R1AlgorithmOrange
        else -> R1AlgorithmBlue
    }
    R1AlgorithmDetails("nested-iteration", "NESTED LOOP DECISION", sequence, index, color)
}

@Composable
internal fun R1RecursionFundamentalsDetails(steps: List<RecursionFundamentalsStep>, index: Int) {
    val sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText,
        listOf(r1AlgorithmSecondary("Complexity: O(N) Time, O(N) Stack Space"))) } }
    val color = when (steps[index].action) {
        RecursionAction.BASE_CASE_REACHED, RecursionAction.RETURN_ASCENT, RecursionAction.FINISHED -> R1AlgorithmGreen
        RecursionAction.CALL_DESCENT -> R1AlgorithmOrange
        else -> R1AlgorithmBlue
    }
    R1AlgorithmDetails("recursion-fundamentals", "RECURSION DECISION", sequence, index, color)
}

@Composable
internal fun R1NaiveMatchingDetails(steps: List<NaiveStringMatchingTraceStep>, index: Int) {
    val sequence = remember(steps) { steps.map { R2EssentialStep(it.explanation, it.badgeText,
        naiveStringMatchingComplexityLines(it.pattern).map { text -> r1AlgorithmSecondary(text) }) } }
    val color = when (steps[index].event) {
        StringMatchEvent.ALIGNMENT_MATCH, StringMatchEvent.MATCHING_COMPLETE -> R1AlgorithmGreen
        StringMatchEvent.ALIGNMENT_MISMATCH -> R1AlgorithmRed
        else -> R1AlgorithmOrange
    }
    R1AlgorithmDetails("naive-matching", "CURRENT STEP", sequence, index, color)
}
