package com.example.learndsandalgorithm.presentation.learn

internal object DequeSceneBuilder {
    fun build(steps: List<DequeStep>): List<VisualizationScene> = steps.mapIndexed { index, step ->
        fun entity(item: DequeItem, pane: String, slot: Int) = VisualEntity(
            visualKey = "$pane:${item.id}", elementId = item.id, dataValue = item.value,
            slotKey = "$pane:$slot",
            visualState = if (step.target?.let { step.slots[it]?.id } == item.id) EntityVisualState.ACTIVE else EntityVisualState.DEFAULT
        )
        VisualizationScene(index, "deque_step_$index", listOf(
            StructureSubScene("physical", StructureType.QUEUE, entities = step.slots.mapIndexedNotNull { slot, item -> item?.let { entity(it, "physical", slot) } }),
            StructureSubScene("logical", StructureType.QUEUE, entities = step.logical.mapIndexed { slot, item -> entity(item, "logical", slot) })
        ), step.explanation)
    }
}
