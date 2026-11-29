package com.example.learndsandalgorithm.presentation.learn

internal data class CircularSceneLayout(
    val bounds: Map<String, Rect2D>, val badgeBounds: Map<String, Rect2D>, val routes: Map<String, List<Point2D>>, val width: Float, val height: Float
)

internal object CircularLinkedListSceneLayout {
    fun slots(scenario: String, steps: List<CircularStep>): List<String> {
        val ids = steps.flatMap { it.nodes }.map { it.id }.distinct()
        val order = when (scenario) {
            "PREPEND" -> listOf("x", "a", "b", "c")
            "APPEND" -> listOf("a", "b", "c", "x")
            else -> listOf("a", "x", "b", "c")
        }
        return order.filter { it in ids } + ids.filter { it !in order }
    }

    fun calculate(scene: VisualizationScene, slots: List<String>): CircularSceneLayout {
        val sub = scene.subScenes.single()
        val width = maxOf(250f, 28f + slots.size * 84f + (slots.size - 1).coerceAtLeast(0) * 16f)
        val height = 184f
        val bounds = mutableMapOf("head" to Rect2D(14f, 4f, 54f, 22f), "tail" to Rect2D(width - 68f, 4f, 54f, 22f))
        val badgeBounds = mutableMapOf<String, Rect2D>()
        slots.forEachIndexed { index, id ->
            if (sub.entities.any { it.elementId == id }) {
                bounds[id] = Rect2D(14f + index * 100f, 76f, 84f, 42f)
                badgeBounds[id] = Rect2D(14f + index * 100f, 156f, 84f, 18f)
            }
        }
        val routes = mutableMapOf<String, List<Point2D>>()
        sub.connections.forEach { connection ->
            val source = connection.fromVisualKey.removePrefix("circular:")
            val target = connection.toVisualKey.removePrefix("circular:")
            val from = bounds[source] ?: return@forEach
            val to = bounds[target] ?: return@forEach // null is represented in its source field
            val role = connection.label
            routes[connection.connectionKey] = if (role == "HEAD" || role == "TAIL") {
                val start = Point2D(from.center.x, from.bottom)
                val end = Point2D(to.center.x + if (role == "HEAD") -18f else 18f, to.top)
                val y = if (role == "HEAD") 31f else 39f
                listOf(start, Point2D(start.x, y), Point2D(end.x, y), end)
            } else if (to.left > from.left) {
                val start = Point2D(from.right - 14f, from.top)
                val lane = slots.indexOf(source).coerceAtLeast(0)
                val end = Point2D(to.left + 30f + lane * 8f, to.top)
                val y = 48f + lane * 6f
                listOf(start, Point2D(start.x, y), Point2D(end.x, y), end)
            } else {
                // Return edges and self-loops are routed below all nodes, from the actual NEXT field.
                val start = Point2D(from.right - 14f, from.bottom)
                val lane = slots.indexOf(source).coerceAtLeast(0)
                val end = Point2D(to.left + 30f + lane * 8f, to.bottom)
                val y = 128f + lane * 6f
                listOf(start, Point2D(start.x, y), Point2D(end.x, y), end)
            }
        }
        return CircularSceneLayout(bounds, badgeBounds, routes, width, height)
    }
}
