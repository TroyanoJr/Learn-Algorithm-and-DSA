package com.example.learndsandalgorithm.presentation.learn

/** Graph-family scene adapter. Edge identities remain stable across every Prim snapshot. */
internal fun primCurriculumScenes(vertices: Set<String>, edges: List<PrimEdge>, steps: List<PrimStep>): List<VisualizationScene> =
    steps.mapIndexed { index, step ->
        val entities = vertices.sorted().map { vertex ->
            VisualEntity("graph:vertex:$vertex", "vertex:$vertex", vertex, "graph_slot:$vertex",
                visualState = if (vertex in step.visited) EntityVisualState.VISITED else EntityVisualState.DEFAULT)
        }
        val connections = edges.mapIndexed { edgeIndex, edge ->
            VisualConnection("prim:edge:$edgeIndex", "graph:vertex:${edge.a}", "graph:vertex:${edge.b}",
                label = "w=${edge.weight}", type = ConnectionType.GRAPH_EDGE, directed = false,
                visualState = when {
                    edge in step.selected -> ConnectionVisualState.PATH
                    edge == step.candidates.firstOrNull() -> ConnectionVisualState.RELAXING
                    edge in step.candidates -> ConnectionVisualState.HIGHLIGHTED
                    else -> ConnectionVisualState.DEFAULT
                })
        }
        VisualizationScene(index, "prim_step_$index", listOf(StructureSubScene("graph_main_pane", StructureType.GRAPH,
            minRequiredWidthDp = 220f, minRequiredHeightDp = 200f, entities = entities, connections = connections)))
    }

internal fun primAcceptedMotion(previous: PrimStep?, current: PrimStep): List<GraphR2B5EdgeMotion> {
    if (previous == null || current.selected.size != previous.selected.size + 1 ||
        current.selected.dropLast(1) != previous.selected) return emptyList()
    val edge = current.selected.last()
    val from = if (edge.a in previous.visited) edge.a else edge.b
    val to = if (from == edge.a) edge.b else edge.a
    return listOf(GraphR2B5EdgeMotion(from, to, GraphR2B5EdgeRole.TRAVERSE))
}
