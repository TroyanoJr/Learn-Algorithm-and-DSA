package com.example.learndsandalgorithm.presentation.learn

internal enum class GraphR2B5EdgeRole { TRAVERSE, RETURN, RECONSTRUCT, CYCLE, SKIP_PARENT }

internal data class GraphR2B5EdgeMotion(
    val from: String, val to: String, val role: GraphR2B5EdgeRole
) {
    fun matches(connection: VisualConnection): Boolean {
        val a = "graph:vertex:$from"
        val b = "graph:vertex:$to"
        return (connection.fromVisualKey == a && connection.toVisualKey == b) ||
            (!connection.directed && connection.fromVisualKey == b && connection.toVisualKey == a)
    }

    fun travelSegment(connection: VisualConnection, line: LineSegment2D): LineSegment2D? {
        if (!matches(connection)) return null
        return if (connection.fromVisualKey == "graph:vertex:$from") line else LineSegment2D(line.end, line.start)
    }
}

internal fun graphR2B5BfsMotion(previous: GraphBfsTraceStep?, current: GraphBfsTraceStep): List<GraphR2B5EdgeMotion> {
    val from = current.currentVertex ?: return emptyList()
    if (previous == null || current.event != BfsStepEvent.ENQUEUE_NEIGHBORS) return emptyList()
    return current.visited.filter { it !in previous.visited }.map { GraphR2B5EdgeMotion(from, it, GraphR2B5EdgeRole.TRAVERSE) }
}

internal fun graphR2B5DfsMotion(previous: GraphDfsTraceStep?, current: GraphDfsTraceStep): List<GraphR2B5EdgeMotion> {
    val from = previous?.callStack?.lastOrNull() ?: return emptyList()
    val to = current.callStack.lastOrNull() ?: return emptyList()
    return when (current.event) {
        DfsStepEvent.EXPLORE_VERTEX -> if (current.callStack == previous.callStack + to)
            listOf(GraphR2B5EdgeMotion(from, to, GraphR2B5EdgeRole.TRAVERSE)) else emptyList()
        DfsStepEvent.BACKTRACK -> if (current.callStack == previous.callStack.dropLast(1))
            listOf(GraphR2B5EdgeMotion(from, to, GraphR2B5EdgeRole.RETURN)) else emptyList()
        else -> emptyList()
    }
}

internal fun graphR2B5ComponentMotion(current: ComponentCycleTraceStep): List<GraphR2B5EdgeMotion> {
    val cycle = current.cycleEdges?.takeIf { current.cycleDetected }
    val edge = cycle ?: current.skippedParentEdge ?: current.traversalEdge ?: return emptyList()
    val role = when {
        cycle != null -> GraphR2B5EdgeRole.CYCLE
        current.skippedParentEdge != null -> GraphR2B5EdgeRole.SKIP_PARENT
        else -> GraphR2B5EdgeRole.TRAVERSE
    }
    return listOf(GraphR2B5EdgeMotion(edge.first, edge.second, role))
}

internal fun graphR2B5ShortestMotion(previous: UnweightedShortestPathTraceStep?, current: UnweightedShortestPathTraceStep): List<GraphR2B5EdgeMotion> {
    if (previous == null) return emptyList()
    return when (current.event) {
        ShortestPathEvent.DEQUEUE_AND_UPDATE_DIST -> {
            val from = current.currentVertex ?: return emptyList()
            current.predecessors.filter { (vertex, parent) -> parent == from && previous.distances[vertex] == null && current.distances[vertex] != null }
                .keys.map { GraphR2B5EdgeMotion(from, it, GraphR2B5EdgeRole.TRAVERSE) }
        }
        ShortestPathEvent.RECONSTRUCT_PATH -> {
            val old = previous.reconstructionBackwards ?: return emptyList()
            val chain = current.reconstructionBackwards ?: return emptyList()
            if (chain.size != old.size + 1 || chain.dropLast(1) != old) return emptyList()
            val from = old.last()
            val to = chain.last()
            if (current.predecessors[from] != to) return emptyList()
            listOf(GraphR2B5EdgeMotion(from, to, GraphR2B5EdgeRole.RECONSTRUCT))
        }
        else -> emptyList()
    }
}

/** A backward navigation restores a snapshot; it must not replay a false discovery. */
internal fun graphR2B5ShouldAnimate(previousStep: Int?, currentStep: Int): Boolean =
    previousStep != null && currentStep == previousStep + 1

internal fun graphR2B5MotionDuration(speed: Float): Int = (700f / speed.coerceAtLeast(0.1f)).toInt().coerceAtLeast(1)
