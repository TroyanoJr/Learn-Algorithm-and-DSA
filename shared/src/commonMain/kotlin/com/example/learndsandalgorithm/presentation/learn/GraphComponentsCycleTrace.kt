package com.example.learndsandalgorithm.presentation.learn

internal enum class ComponentCycleTopic {
    CONNECTED_COMPONENTS,
    UNDIRECTED_CYCLE,
    DIRECTED_CYCLE
}

internal data class ComponentCycleTraceStep(
    val topic: ComponentCycleTopic,
    val currentVertex: String? = null,
    val visited: List<String> = emptyList(),
    val components: List<List<String>> = emptyList(),
    val activeStates: Map<String, Int> = emptyMap(), // 0=unvisited, 1=active, 2=finished
    val cycleDetected: Boolean = false,
    val cycleEdges: Pair<String, String>? = null,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false,
    val traversalEdge: Pair<String, String>? = null,
    val skippedParentEdge: Pair<String, String>? = null
)

internal object GraphComponentsCycleTrace {

    fun stepsForTopic(topic: ComponentCycleTopic): List<ComponentCycleTraceStep> {
        return when (topic) {
            ComponentCycleTopic.CONNECTED_COMPONENTS -> generateComponentsSteps()
            ComponentCycleTopic.UNDIRECTED_CYCLE -> generateUndirectedCycleSteps()
            ComponentCycleTopic.DIRECTED_CYCLE -> generateDirectedCycleSteps()
        }
    }

    private fun generateComponentsSteps(): List<ComponentCycleTraceStep> {
        val adjacency = linkedMapOf(
            "A" to listOf("B"), "B" to listOf("A", "C"), "C" to listOf("B"),
            "D" to listOf("E"), "E" to listOf("D"), "F" to emptyList()
        )
        val steps = mutableListOf<ComponentCycleTraceStep>()
        val visited = mutableListOf<String>()
        val components = mutableListOf<MutableList<String>>()
        fun add(v: String?, explanation: String, badge: String,
                edge: Pair<String, String>? = null, terminal: Boolean = false) {
            steps.add(ComponentCycleTraceStep(
                topic = ComponentCycleTopic.CONNECTED_COMPONENTS,
                currentVertex = v, visited = visited.toList(),
                components = components.map { it.toList() },
                explanation = explanation, badgeText = badge, isTerminal = terminal,
                traversalEdge = edge
            ))
        }
        add(null, "Connected Components: Graph with edges {AB, BC, DE} and isolated vertex F. Outer loop explores unvisited vertices.",
            "READY · DISCOVER COMPONENTS")
        fun explore(vertex: String, parent: String?, component: MutableList<String>) {
            visited.add(vertex)
            component.add(vertex)
            val index = components.size
            val isolated = adjacency.getValue(vertex).isEmpty()
            val terminal = isolated && visited.size == adjacency.size
            add(vertex,
                when {
                    terminal -> "F is isolated: component $index = {F}. All three components discovered."
                    parent == null -> "Start DFS at $vertex. Open component $index."
                    else -> "Follow $parent → $vertex. Discover $vertex in component $index."
                },
                when {
                    terminal -> "COMPLETE: 3 COMPONENTS"
                    parent == null -> "START COMPONENT $index"
                    else -> "DISCOVER $vertex"
                }, parent?.let { it to vertex }, terminal)
            adjacency.getValue(vertex).forEach { neighbor ->
                if (neighbor !in visited) explore(neighbor, vertex, component)
            }
        }
        for (root in adjacency.keys) {
            if (root in visited) continue
            val component = mutableListOf<String>()
            components.add(component)
            explore(root, null, component)
            if (!steps.last().isTerminal) {
                add(null, "DFS of component ${components.size} complete: {${component.joinToString(", ")}}.",
                    "COMPONENT ${components.size} COMPLETE")
            }
        }
        return steps
    }

    private fun generateUndirectedCycleSteps(): List<ComponentCycleTraceStep> {
        val steps = mutableListOf<ComponentCycleTraceStep>()
        val visited = mutableListOf<String>()

        fun snapshot(
            v: String? = null,
            cycle: Boolean = false,
            cEdge: Pair<String, String>? = null,
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String,
            traversal: Pair<String, String>? = null,
            skipped: Pair<String, String>? = null
        ) = ComponentCycleTraceStep(
            topic = ComponentCycleTopic.UNDIRECTED_CYCLE,
            currentVertex = v,
            visited = visited.toList(),
            cycleDetected = cycle,
            cycleEdges = cEdge,
            isTerminal = isTerminal,
            explanation = explanation,
            badgeText = badgeText,
            traversalEdge = traversal,
            skippedParentEdge = skipped
        )

        steps.add(snapshot(null, false, null, false, "Undirected Cycle Detection: Triangle {AB, BC, CA}. Skip parent edge during DFS.", "READY · UNDIRECTED CYCLE"))

        visited.add("A")
        steps.add(snapshot("A", false, null, false, "DFS at A: Visited set = {A}.", "VISITED A"))

        visited.add("B")
        steps.add(snapshot("B", false, null, false, "DFS from A to B: Parent of B is A. Visited set = {A, B}.", "VISITED B", traversal = "A" to "B"))

        visited.add("C")
        steps.add(snapshot("C", false, null, false, "DFS from B to C: Parent of C is B. Visited set = {A, B, C}.", "VISITED C", traversal = "B" to "C"))

        steps.add(snapshot("C", false, null, false, "Inspect C → B: B is the parent, so ignore this edge. It does not prove a cycle.", "SKIP PARENT EDGE C → B", skipped = "C" to "B"))

        steps.add(snapshot("C", true, Pair("C", "A"), true, "CYCLE DETECTED! From C, neighbor A is visited and A != parent B. Edge C-A closes a cycle!", "UNDIRECTED CYCLE DETECTED"))

        return steps
    }

    private fun generateDirectedCycleSteps(): List<ComponentCycleTraceStep> {
        val steps = mutableListOf<ComponentCycleTraceStep>()
        val states = mutableMapOf("A" to 0, "B" to 0, "C" to 0)

        fun snapshot(
            v: String? = null,
            cycle: Boolean = false,
            cEdge: Pair<String, String>? = null,
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String,
            traversal: Pair<String, String>? = null,
            skipped: Pair<String, String>? = null
        ) = ComponentCycleTraceStep(
            topic = ComponentCycleTopic.DIRECTED_CYCLE,
            currentVertex = v,
            activeStates = states.toMap(),
            cycleDetected = cycle,
            cycleEdges = cEdge,
            isTerminal = isTerminal,
            explanation = explanation,
            badgeText = badgeText,
            traversalEdge = traversal,
            skippedParentEdge = skipped
        )

        steps.add(snapshot(null, false, null, false, "Directed Cycle Detection: Directed graph A → B → C → A. 3 States: 0=unvisited, 1=active (on stack), 2=finished.", "READY · DIRECTED CYCLE"))

        states["A"] = 1
        steps.add(snapshot("A", false, null, false, "DFS A: Set state[A] = 1 (Active on stack).", "A = ACTIVE (1)"))

        states["B"] = 1
        steps.add(snapshot("B", false, null, false, "DFS A → B: Set state[B] = 1 (Active on stack).", "B = ACTIVE (1)", traversal = "A" to "B"))

        states["C"] = 1
        steps.add(snapshot("C", false, null, false, "DFS B → C: Set state[C] = 1 (Active on stack).", "C = ACTIVE (1)", traversal = "B" to "C"))

        steps.add(snapshot("C", true, Pair("C", "A"), true, "DIRECTED CYCLE DETECTED! Edge C → A points to active ancestor A (state[A] == 1). Back-edge proves cycle!", "DIRECTED CYCLE DETECTED"))

        return steps
    }
}
