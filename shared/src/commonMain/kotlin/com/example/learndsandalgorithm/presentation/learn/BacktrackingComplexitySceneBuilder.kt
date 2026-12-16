package com.example.learndsandalgorithm.presentation.learn

internal enum class ComplexityElementState { PENDING, EVAL, VALID, REJECT, HALT, SKIP }
internal enum class ComplexityStrategy { UNPRUNED, PRUNED }
internal data class ComplexityElement(val id: String, val index: Int, val value: Int)
internal data class ComplexitySceneFrame(
    val step: BacktrackingComplexityStep,
    val unpruned: List<ComplexityElementState>,
    val pruned: List<ComplexityElementState>,
    val haltIndex: Int?,
    val sortedInput: Boolean,
    val savedElementChecks: Int?,
    val savingsPercent: Double?,
    val activeStrategy: ComplexityStrategy?,
    val activeIndex: Int?
)
internal data class ComplexityPresentation(val elements: List<ComplexityElement>, val frames: List<ComplexitySceneFrame>)

internal object BacktrackingComplexitySceneBuilder {
    fun build(steps: List<BacktrackingComplexityStep>): ComplexityPresentation {
        val elements = steps.firstOrNull()?.array.orEmpty().mapIndexed { index, value -> ComplexityElement("element-$index", index, value) }
        val unpruned = MutableList(elements.size) { ComplexityElementState.PENDING }
        val pruned = MutableList(elements.size) { ComplexityElementState.PENDING }
        var halt: Int? = null
        val frames = steps.map { step ->
            val index = step.currentIndex
            if (index != null && index in elements.indices) {
                when (step.action) {
                    ComplexityAction.EVALUATE_UNPRUNED -> unpruned[index] = ComplexityElementState.EVAL
                    ComplexityAction.EVALUATE_PRUNED -> pruned[index] = ComplexityElementState.VALID
                    ComplexityAction.EVALUATE_REJECTED -> pruned[index] = ComplexityElementState.REJECT
                    ComplexityAction.PRUNED_HALT -> {
                        pruned[index] = ComplexityElementState.HALT
                        halt = index
                        for (i in index + 1 until elements.size) pruned[i] = ComplexityElementState.SKIP
                    }
                    else -> Unit
                }
            }
            val saved = if (step.action == ComplexityAction.FINISHED) step.unprunedElementChecks - step.prunedElementChecks else null
            val percentage = saved?.let { if (step.unprunedElementChecks == 0) 0.0 else it * 100.0 / step.unprunedElementChecks }
            val activeStrategy = when (step.action) {
                ComplexityAction.EVALUATE_UNPRUNED -> ComplexityStrategy.UNPRUNED
                ComplexityAction.EVALUATE_PRUNED, ComplexityAction.EVALUATE_REJECTED, ComplexityAction.PRUNED_HALT -> ComplexityStrategy.PRUNED
                else -> null
            }
            ComplexitySceneFrame(step, unpruned.toList(), pruned.toList(), halt,
                (1 until step.array.size).all { step.array[it - 1] <= step.array[it] }, saved, percentage,
                activeStrategy, if (activeStrategy != null) index else null)
        }
        return ComplexityPresentation(elements, frames)
    }
}
