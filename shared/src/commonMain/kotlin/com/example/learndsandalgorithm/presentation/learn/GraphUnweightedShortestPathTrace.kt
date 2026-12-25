package com.example.learndsandalgorithm.presentation.learn

internal enum class ShortestPathEvent {
    START,
    DEQUEUE_AND_UPDATE_DIST,
    RECONSTRUCT_PATH,
    PATH_COMPLETE
}

internal data class UnweightedShortestPathTraceStep(
    val source: String = "A",
    val target: String = "E",
    val currentVertex: String? = null,
    val distances: Map<String, Int?> = emptyMap(),
    val predecessors: Map<String, String?> = emptyMap(),
    val queue: List<String> = emptyList(),
    val reconstructedPath: List<String>? = null,
    val event: ShortestPathEvent,
    val explanation: String,
    val badgeText: String,
    val isTerminal: Boolean = false,
    val reconstructionBackwards: List<String>? = null
)

internal object GraphUnweightedShortestPathTrace {

    val graph = mapOf(
        "A" to listOf("B", "C"),
        "B" to listOf("A", "D"),
        "C" to listOf("A", "D"),
        "D" to listOf("B", "C", "E"),
        "E" to listOf("D")
    )

    fun stepsForShortestPath(
        source: String = "A",
        target: String = "E",
        adjacency: Map<String, List<String>> = graph
    ): List<UnweightedShortestPathTraceStep> {
        require(source in adjacency && target in adjacency) { "Source and target must be graph vertices" }
        require(adjacency.all { (u, neighbors) -> neighbors.all { v -> v != u && v in adjacency && u in adjacency.getValue(v) } }) {
            "This undirected demonstration requires reciprocal, non-self-loop edges and declared vertices"
        }
        if (source != "A" || target != "E" || adjacency != graph) return alternateTrace(source, target, adjacency)
        val steps = mutableListOf<UnweightedShortestPathTraceStep>()
        val dist = mutableMapOf("A" to null as Int?, "B" to null, "C" to null, "D" to null, "E" to null)
        val pred = mutableMapOf("A" to null as String?, "B" to null, "C" to null, "D" to null, "E" to null)
        val queue = mutableListOf<String>()

        fun snapshot(
            curr: String? = null,
            path: List<String>? = null,
            event: ShortestPathEvent,
            isTerminal: Boolean = false,
            explanation: String,
            badgeText: String,
            backwards: List<String>? = null
        ) = UnweightedShortestPathTraceStep(
            source = source,
            target = target,
            currentVertex = curr,
            distances = dist.toMap(),
            predecessors = pred.toMap(),
            queue = queue.toList(),
            reconstructedPath = path,
            event = event,
            explanation = explanation,
            badgeText = badgeText,
            isTerminal = isTerminal,
            reconstructionBackwards = backwards
        )

        // Step 0: Ready
        dist[source] = 0
        queue.add(source)

        steps.add(
            snapshot(
                curr = source,
                event = ShortestPathEvent.START,
                explanation = "Unweighted Shortest Path: Finding path with fewest edges from $source to $target using BFS.",
                badgeText = "READY · SOURCE $source TO $target"
            )
        )

        val tableTrace = listOf(
            Triple("A", listOf("B" to 1, "C" to 1), "A: dist[A]=0. Discover B and C at dist=1 with pred=A."),
            Triple("B", listOf("D" to 2), "B: dist[B]=1. Discover D at dist=2 with pred=B."),
            Triple("C", emptyList<Pair<String, Int>>(), "C: dist[C]=1. D is already discovered at dist=2. pred[D] stays B."),
            Triple("D", listOf("E" to 3), "D: dist[D]=2. Discover target E at dist=3 with pred=D."),
            Triple("E", emptyList<Pair<String, Int>>(), "E: dist[E]=3. All vertices processed.")
        )

        tableTrace.forEach { (vertex, newUpdates, expl) ->
            if (queue.isNotEmpty()) queue.removeAt(0)

            newUpdates.forEach { (nbr, dVal) ->
                if (dist[nbr] == null) {
                    dist[nbr] = dVal
                    pred[nbr] = vertex
                    queue.add(nbr)
                }
            }

            steps.add(
                snapshot(
                    curr = vertex,
                    event = ShortestPathEvent.DEQUEUE_AND_UPDATE_DIST,
                    explanation = expl,
                    badgeText = "PROCESSED $vertex (dist=${dist[vertex]})"
                )
            )
        }

        // Reconstruct by following the actual predecessor table, one edge per step.
        val backwards = mutableListOf(target)
        steps.add(snapshot(curr = target, event = ShortestPathEvent.RECONSTRUCT_PATH,
            explanation = "Start reconstruction at target $target. Follow its predecessor.",
            badgeText = "START RECONSTRUCTION AT $target", backwards = backwards.toList()))
        while (backwards.last() != source) {
            val vertex = backwards.last()
            val parent = checkNotNull(pred[vertex])
            backwards.add(parent)
            steps.add(snapshot(curr = parent, event = ShortestPathEvent.RECONSTRUCT_PATH,
                explanation = "Follow pred[$vertex] = $parent. Backward chain: ${backwards.joinToString(" → ")}.",
                badgeText = "FOLLOW pred[$vertex] = $parent", backwards = backwards.toList()))
        }
        val reconstructed = backwards.reversed()

        steps.add(
            snapshot(
                curr = target,
                path = reconstructed,
                event = ShortestPathEvent.PATH_COMPLETE,
                isTerminal = true,
                explanation = "Shortest Path Complete! Route A-B-D-E has fewest edges (3 edges). Total distance = 3.",
                badgeText = "PATH: A-B-D-E (3 EDGES)"
            )
        )

        return steps
    }
    private fun alternateTrace(
        source: String,
        target: String,
        adjacency: Map<String, List<String>>
    ): List<UnweightedShortestPathTraceStep> {
        val distances = adjacency.keys.associateWith { null as Int? }.toMutableMap()
        val predecessors = adjacency.keys.associateWith { null as String? }.toMutableMap()
        val queue = ArrayDeque<String>().apply { add(source) }
        val steps = mutableListOf<UnweightedShortestPathTraceStep>()
        distances[source] = 0
        fun add(current: String?, path: List<String>?, event: ShortestPathEvent, explanation: String, terminal: Boolean = false) {
            steps.add(UnweightedShortestPathTraceStep(source, target, current, distances.toMap(),
                predecessors.toMap(), queue.toList(), path, event, explanation,
                if (terminal) (if (path == null) "UNREACHABLE: $target" else "PATH: ${path.joinToString("-")}") else "BFS: ${current ?: source}", terminal))
        }
        add(source, null, ShortestPathEvent.START, "Find a fewest-edge path from $source to $target using BFS.")
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            adjacency.getValue(current).forEach { neighbor ->
                if (distances[neighbor] == null) {
                    distances[neighbor] = distances.getValue(current)!! + 1
                    predecessors[neighbor] = current
                    queue.add(neighbor)
                }
            }
            add(current, null, ShortestPathEvent.DEQUEUE_AND_UPDATE_DIST, "Processed $current and discovered its previously unseen neighbors.")
        }
        val path = if (distances[target] == null) null else {
            val backwards = mutableListOf(target)
            fun recordBackward(current: String, explanation: String, badge: String) {
                steps.add(UnweightedShortestPathTraceStep(source, target, current, distances.toMap(),
                    predecessors.toMap(), queue.toList(), null, ShortestPathEvent.RECONSTRUCT_PATH,
                    explanation, badge, reconstructionBackwards = backwards.toList()))
            }
            recordBackward(target, "Start reconstruction at target $target.", "START RECONSTRUCTION AT $target")
            while (backwards.last() != source) {
                val vertex = backwards.last()
                val parent = checkNotNull(predecessors[vertex])
                backwards.add(parent)
                recordBackward(parent, "Follow pred[$vertex] = $parent. Backward chain: ${backwards.joinToString(" → ")}.",
                    "FOLLOW pred[$vertex] = $parent")
            }
            backwards.reversed()
        }
        add(null, path, ShortestPathEvent.PATH_COMPLETE,
            if (path == null) "No path from $source to $target exists; the target is unreachable."
            else "Shortest path ${path.joinToString("-")} has ${distances[target]} edges.", true)
        return steps
    }

}
