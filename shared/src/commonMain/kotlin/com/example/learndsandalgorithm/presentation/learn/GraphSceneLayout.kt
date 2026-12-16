package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

internal data class GraphVertexData(
    val key: String,
    val label: String
)

internal data class GraphEdgeData(
    val key: String,
    val fromVertexKey: String,
    val toVertexKey: String,
    val directed: Boolean = false
)

internal data class GraphLayoutResult(
    val vertexBounds: Map<String, Rect2D>,
    val edgeLines: Map<String, LineSegment2D>,
    val requiredWidth: Float,
    val requiredHeight: Float
)

internal object GraphSceneLayout {

    const val MIN_NODE_SIZE_DP = 48f
    const val MIN_CLEARANCE_DP = 32f
    const val MIN_HORIZONTAL_MARGIN_DP = 24f
    const val MIN_VERTICAL_MARGIN_DP = 24f

    /** Minimize crossings of straight chords for the small teaching graphs.
     * Direction, edge identity and visual state do not affect the spatial order.
     * Larger graphs use sorted vertex keys to bound computation.
     */
    internal fun circularOrder(component: List<String>, edges: List<GraphEdgeData>): List<String> {
        val vertices = component.sorted()
        if (vertices.size < 4 || vertices.size > 7) return vertices
        val members = vertices.toSet()
        val pairs = edges.mapNotNull { edge ->
            if (edge.fromVertexKey !in members || edge.toVertexKey !in members ||
                edge.fromVertexKey == edge.toVertexKey) null
            else if (edge.fromVertexKey < edge.toVertexKey) edge.fromVertexKey to edge.toVertexKey
            else edge.toVertexKey to edge.fromVertexKey
        }.distinct()
        fun crossings(order: List<String>): Int {
            val index = order.withIndex().associate { it.value to it.index }
            var count = 0
            for (i in pairs.indices) for (j in i + 1 until pairs.size) {
                val (a, b) = pairs[i]
                val (c, d) = pairs[j]
                if (a == c || a == d || b == c || b == d) continue
                val low = minOf(index.getValue(a), index.getValue(b))
                val high = maxOf(index.getValue(a), index.getValue(b))
                val cInside = index.getValue(c) in (low + 1) until high
                val dInside = index.getValue(d) in (low + 1) until high
                if (cInside != dInside) count++
            }
            return count
        }
        var best = vertices
        var bestCount = crossings(best)
        val order = mutableListOf(vertices.first())
        val remaining = vertices.drop(1).toMutableList()
        fun search() {
            if (remaining.isEmpty()) {
                val count = crossings(order)
                if (count < bestCount) { best = order.toList(); bestCount = count }
                return
            }
            for (i in remaining.indices) {
                val vertex = remaining.removeAt(i)
                order.add(vertex)
                search()
                order.removeAt(order.lastIndex)
                remaining.add(i, vertex)
            }
        }
        search()
        return best
    }

    fun calculateLayout(
        vertices: List<GraphVertexData>,
        edges: List<GraphEdgeData>,
        availableWidthDp: Float = 400f,
        availableHeightDp: Float = 400f,
        minClearanceDp: Float = MIN_CLEARANCE_DP
    ): GraphLayoutResult {
        val seenEdges = mutableSetOf<String>()
        edges.forEach { e ->
            require(seenEdges.add(e.key)) {
                "Duplicate edge key '${e.key}' found in graph layout inputs"
            }
        }

        if (vertices.isEmpty()) {
            return GraphLayoutResult(emptyMap(), emptyMap(), 0f, 0f)
        }

        val seenVertices = mutableSetOf<String>()
        vertices.forEach { v ->
            require(seenVertices.add(v.key)) {
                "Duplicate vertex key '${v.key}' found in graph layout inputs"
            }
        }
        val vertexKeys = vertices.map { it.key }.toSet()

        // Ignore edges whose endpoints are absent from vertex list or self-loops (fromVertexKey == toVertexKey)
        val validEdges = edges.filter {
            it.fromVertexKey in vertexKeys &&
            it.toVertexKey in vertexKeys &&
            it.fromVertexKey != it.toVertexKey
        }

        // 1. Find connected components (undirected reachability for spatial grouping)
        val adj = mutableMapOf<String, MutableSet<String>>()
        vertices.forEach { adj[it.key] = mutableSetOf() }
        validEdges.forEach { edge ->
            adj[edge.fromVertexKey]?.add(edge.toVertexKey)
            adj[edge.toVertexKey]?.add(edge.fromVertexKey)
        }

        val visited = mutableSetOf<String>()
        val components = mutableListOf<List<String>>()

        vertices.forEach { v ->
            if (v.key !in visited) {
                val component = mutableListOf<String>()
                val queue = ArrayDeque<String>()
                queue.add(v.key)
                visited.add(v.key)

                while (queue.isNotEmpty()) {
                    val curr = queue.removeFirst()
                    component.add(curr)
                    adj[curr]?.forEach { neighbor ->
                        if (neighbor !in visited) {
                            visited.add(neighbor)
                            queue.add(neighbor)
                        }
                    }
                }
                components.add(component)
            }
        }

        // Build each component once in local coordinates. Small teaching graphs are
        // ordered using topology only, independent of highlights and edge direction.
        data class ComponentGeometry(
            val centers: Map<String, Point2D>,
            val width: Float,
            val height: Float
        )
        val geometry = components.map { comp ->
            val ordered = circularOrder(comp, validEdges)
            val centers = if (ordered.size == 1) {
                mapOf(ordered.first() to Point2D(0f, 0f))
            } else {
                val count = ordered.size
                val minDistance = MIN_NODE_SIZE_DP + minClearanceDp
                val radius = max(32f, minDistance / (2f * sin(PI.toFloat() / count)))
                ordered.mapIndexed { index, key ->
                    val angle = -PI.toFloat() / 2f + index * 2f * PI.toFloat() / count
                    key to Point2D(radius * cos(angle), radius * sin(angle))
                }.toMap()
            }
            val minCenterX = centers.values.minOf { it.x }
            val minCenterY = centers.values.minOf { it.y }
            val maxCenterX = centers.values.maxOf { it.x }
            val maxCenterY = centers.values.maxOf { it.y }
            ComponentGeometry(
                centers = centers.mapValues { (_, point) ->
                    Point2D(point.x - minCenterX + MIN_NODE_SIZE_DP / 2f,
                        point.y - minCenterY + MIN_NODE_SIZE_DP / 2f)
                },
                width = maxCenterX - minCenterX + MIN_NODE_SIZE_DP,
                height = maxCenterY - minCenterY + MIN_NODE_SIZE_DP
            )
        }

        // Choose consecutive component rows that maximize the initial fit. This
        // prevents several small disconnected components forming one long strip.
        // Bound the search for non-teaching graphs with many components.
        val partitions = if (geometry.size <= 8) 1 shl (geometry.size - 1) else 1
        var bestRows: List<List<ComponentGeometry>> = listOf(geometry)
        var bestScore = -1f
        var bestArea = Float.POSITIVE_INFINITY
        repeat(partitions) { mask ->
            val rows = mutableListOf<MutableList<ComponentGeometry>>()
            rows.add(mutableListOf())
            geometry.forEachIndexed { index, component ->
                rows.last().add(component)
                if (index < geometry.lastIndex && (mask and (1 shl index)) != 0) rows.add(mutableListOf())
            }
            val width = rows.maxOf { row -> row.sumOf { it.width.toDouble() }.toFloat() + minClearanceDp * (row.size - 1) }
            val height = rows.sumOf { row -> row.maxOf { it.height }.toDouble() }.toFloat() + minClearanceDp * (rows.size - 1)
            val naturalWidth = width + 2f * MIN_HORIZONTAL_MARGIN_DP
            val naturalHeight = height + 2f * MIN_VERTICAL_MARGIN_DP
            val score = minOf(1f, availableWidthDp / naturalWidth, availableHeightDp / naturalHeight)
            val area = naturalWidth * naturalHeight
            if (score > bestScore + 0.0001f || (kotlin.math.abs(score - bestScore) <= 0.0001f && area < bestArea)) {
                bestRows = rows.map { it.toList() }
                bestScore = score
                bestArea = area
            }
        }
        val graphWidth = bestRows.maxOf { row -> row.sumOf { it.width.toDouble() }.toFloat() + minClearanceDp * (row.size - 1) }
        val graphHeight = bestRows.sumOf { row -> row.maxOf { it.height }.toDouble() }.toFloat() + minClearanceDp * (bestRows.size - 1)
        val canvasWidth = max(availableWidthDp, graphWidth + 2f * MIN_HORIZONTAL_MARGIN_DP)
        val canvasHeight = max(availableHeightDp, graphHeight + 2f * MIN_VERTICAL_MARGIN_DP)
        val vertexBounds = mutableMapOf<String, Rect2D>()
        var rowTop = (canvasHeight - graphHeight) / 2f
        bestRows.forEach { row ->
            val rowWidth = row.sumOf { it.width.toDouble() }.toFloat() + minClearanceDp * (row.size - 1)
            val rowHeight = row.maxOf { it.height }
            var componentLeft = (canvasWidth - rowWidth) / 2f
            row.forEach { component ->
                val componentTop = rowTop + (rowHeight - component.height) / 2f
                component.centers.forEach { (key, center) ->
                    vertexBounds[key] = Rect2D(
                        left = componentLeft + center.x - MIN_NODE_SIZE_DP / 2f,
                        top = componentTop + center.y - MIN_NODE_SIZE_DP / 2f,
                        width = MIN_NODE_SIZE_DP,
                        height = MIN_NODE_SIZE_DP
                    )
                }
                componentLeft += component.width + minClearanceDp
            }
            rowTop += rowHeight + minClearanceDp
        }

        // 4. Calculate boundary-to-boundary edge lines safely
        val edgeLines = mutableMapOf<String, LineSegment2D>()
        validEdges.forEach { edge ->
            val fromRect = vertexBounds[edge.fromVertexKey]
            val toRect = vertexBounds[edge.toVertexKey]

            if (fromRect != null && toRect != null) {
                val fromCenter = fromRect.center
                val toCenter = toRect.center
                val radius = fromRect.width / 2f

                val dX = toCenter.x - fromCenter.x
                val dY = toCenter.y - fromCenter.y
                val dist = max(0.001f, sqrt(dX * dX + dY * dY))

                val startPoint = Point2D(
                    x = fromCenter.x + (dX / dist) * radius,
                    y = fromCenter.y + (dY / dist) * radius
                )
                val endPoint = Point2D(
                    x = toCenter.x - (dX / dist) * radius,
                    y = toCenter.y - (dY / dist) * radius
                )

                edgeLines[edge.key] = LineSegment2D(start = startPoint, end = endPoint)
            }
        }

        val maxX = vertexBounds.values.maxOfOrNull { it.right } ?: availableWidthDp
        val maxY = vertexBounds.values.maxOfOrNull { it.bottom } ?: availableHeightDp

        return GraphLayoutResult(
            vertexBounds = vertexBounds,
            edgeLines = edgeLines,
            requiredWidth = max(canvasWidth, maxX + MIN_HORIZONTAL_MARGIN_DP),
            requiredHeight = max(canvasHeight, maxY + MIN_VERTICAL_MARGIN_DP)
        )
    }
}
