package com.example.learndsandalgorithm.presentation.learn

internal object CircularLinkedListSceneBuilder {
    fun build(steps: List<CircularStep>): List<VisualizationScene> = steps.mapIndexed { index, step ->
        val entities = mutableListOf<VisualEntity>()
        val connections = mutableListOf<VisualConnection>()
        fun key(id: String) = "circular:$id"
        fun entity(id: String, value: String, active: Boolean = false) {
            entities += VisualEntity(key(id), id, value, "slot:$id", badgeLabel = when (step.lifecycle[id]) {
                    LinkedNodeLifecycle.ALLOCATED -> "Allocated"
                    LinkedNodeLifecycle.DETACHED -> "Detached"
                    else -> if (active) "Current" else null
                },
                visualState = when { active -> EntityVisualState.ACTIVE; id in step.visited -> EntityVisualState.VISITED; else -> EntityVisualState.DEFAULT })
        }
        fun pointer(source: String, role: String, target: String?) {
            val destination = target ?: "null:$source:$role".also { entity(it, "NULL") }
            connections += VisualConnection("pointer:$source:$role", key(source), key(destination), role,
                ConnectionType.POINTER_LINK, if (step.pointer == LinkedPointerOperation(source, LinkedPointerRole.valueOf(role), target)) ConnectionVisualState.HIGHLIGHTED else ConnectionVisualState.DEFAULT,
                directed = true)
        }
        entity("head", "HEAD"); entity("tail", "TAIL")
        step.nodes.forEach { entity(it.id, it.value, it.id == step.active) }
        pointer("head", "HEAD", step.head); pointer("tail", "TAIL", step.tail)
        step.nodes.forEach { pointer(it.id, "NEXT", it.next) }
        VisualizationScene(index, "circular:$index", listOf(StructureSubScene("circular_list", StructureType.LINKED_LIST,
            minRequiredWidthDp = 300f, minRequiredHeightDp = 160f, entities = entities, connections = connections)), step.explanation)
    }
}
