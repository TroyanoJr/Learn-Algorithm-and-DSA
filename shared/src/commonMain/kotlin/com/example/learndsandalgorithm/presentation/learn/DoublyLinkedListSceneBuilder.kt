package com.example.learndsandalgorithm.presentation.learn

/** Converts only references actually present in a snapshot; no topology is inferred from order. */
internal object DoublyLinkedListSceneBuilder {
    fun build(steps: List<DoublyStep>): List<VisualizationScene> = steps.mapIndexed { index, step ->
        val entities = mutableListOf<VisualEntity>()
        val connections = mutableListOf<VisualConnection>()
        fun key(id: String) = "doubly:$id"
        fun entity(id: String, value: String, badge: String? = null, active: Boolean = false) {
            entities += VisualEntity(key(id), id, value, "slot:$id", badgeLabel = badge,
                visualState = when { active -> EntityVisualState.ACTIVE; id in step.visited -> EntityVisualState.VISITED; else -> EntityVisualState.DEFAULT })
        }
        fun pointer(source: String, role: String, target: String?) {
            // Each null is explicit and belongs to one reference, rather than being inferred from a missing edge.
            val destination = target ?: "null:$source:$role".also { entity(it, "NULL") }
            connections += VisualConnection(
                connectionKey = "pointer:$source:$role", fromVisualKey = key(source),
                toVisualKey = key(destination), label = role, type = ConnectionType.POINTER_LINK,
                visualState = if (step.pointer == LinkedPointerOperation(source, LinkedPointerRole.valueOf(role), target))
                    ConnectionVisualState.HIGHLIGHTED else ConnectionVisualState.DEFAULT,
                directed = true
            )
        }
        entity("head", "HEAD")
        entity("tail", "TAIL")
        step.nodes.forEach { node ->
            entity(node.id, node.value, when (step.lifecycle[node.id]) {
                LinkedNodeLifecycle.ALLOCATED -> "Allocated"
                LinkedNodeLifecycle.DETACHED -> "Detached"
                else -> if (node.id == step.active) "Current" else null
            }, node.id == step.active)
        }
        pointer("head", "HEAD", step.head)
        pointer("tail", "TAIL", step.tail)
        step.nodes.forEach { node ->
            pointer(node.id, "PREV", node.prev)
            pointer(node.id, "NEXT", node.next)
        }
        VisualizationScene(
            stepIndex = index,
            sceneId = "doubly:$index",
            subScenes = listOf(StructureSubScene("doubly_list", StructureType.LINKED_LIST,
                minRequiredWidthDp = 300f, minRequiredHeightDp = 160f,
                entities = entities, connections = connections)),
            globalMessage = step.explanation
        )
    }
}
