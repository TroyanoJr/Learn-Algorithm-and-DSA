package com.example.learndsandalgorithm.presentation.learn

internal data class DoublySceneLayout(
    val bounds: Map<String, Rect2D>,
    val badgeBounds: Map<String, Rect2D>,
    val routes: Map<String, List<Point2D>>,
    val width: Float,
    val height: Float
)

/** Fixed slots are calculated once per scenario, including space for nodes allocated later. */
internal object DoublyLinkedListSceneLayout {
    const val NODE_WIDTH = 84f
    const val NODE_HEIGHT = 42f
    const val NODE_TOP = 76f
    const val GAP = 16f
    const val LEFT = 14f

    fun calculate(scene: VisualizationScene, slots: List<String>): DoublySceneLayout {
        val sub = scene.subScenes.single()
        val bounds = mutableMapOf<String, Rect2D>()
        val badgeBounds = mutableMapOf<String, Rect2D>()
        val width = maxOf(250f, LEFT * 2 + slots.size * NODE_WIDTH + (slots.size - 1).coerceAtLeast(0) * GAP)
        val height = 184f
        bounds["head"] = Rect2D(LEFT, 4f, 54f, 22f)
        bounds["tail"] = Rect2D(width - LEFT - 54f, 4f, 54f, 22f)
        slots.forEachIndexed { index, id ->
            if (sub.entities.any { it.elementId == id }) {
                bounds[id] = Rect2D(LEFT + index * (NODE_WIDTH + GAP), NODE_TOP, NODE_WIDTH, NODE_HEIGHT)
                badgeBounds[id] = Rect2D(LEFT + index * (NODE_WIDTH + GAP), 156f, NODE_WIDTH, 18f)
            }
        }
        val routes = mutableMapOf<String, List<Point2D>>()
        sub.connections.forEach { connection ->
            val source = connection.fromVisualKey.removePrefix("doubly:")
            val target = connection.toVisualKey.removePrefix("doubly:")
            val from = bounds[source] ?: return@forEach
            val role = connection.label ?: return@forEach
            if (target.startsWith("null:")) {
                // An explicit null target is rendered within the corresponding field or reference box.
                return@forEach
            }
            val to = bounds[target] ?: return@forEach
            val lane = slots.indexOf(source).coerceAtLeast(0)
            routes[connection.connectionKey] = when (role) {
                "HEAD", "TAIL" -> {
                    val start = Point2D(from.center.x, from.bottom)
                    val end = Point2D(to.center.x + if (role == "HEAD") -18f else 18f, to.top)
                    val y = if (role == "HEAD") 31f else 39f
                    listOf(start, Point2D(start.x, y), Point2D(end.x, y), end)
                }
                "NEXT" -> {
                    val start = Point2D(from.right - 14f, from.top)
                    val end = Point2D(to.left + 30f + lane * 8f, to.top)
                    val y = 48f + lane * 6f
                    listOf(start, Point2D(start.x, y), Point2D(end.x, y), end)
                }
                else -> {
                    val start = Point2D(from.left + 14f, from.bottom)
                    val end = Point2D(to.left + 30f + lane * 8f, to.bottom)
                    val y = 128f + lane * 6f
                    listOf(start, Point2D(start.x, y), Point2D(end.x, y), end)
                }
            }
        }
        return DoublySceneLayout(bounds, badgeBounds, routes, width, height)
    }

    fun slots(steps: List<DoublyStep>): List<String> {
        val ids = steps.flatMap { it.nodes }.map { it.id }.distinct()
        val x = steps.last().nodes.firstOrNull { it.id == "x" }
        val order = when {
            x == null -> listOf("a", "b", "c")
            steps.last().head == "x" -> listOf("x", "a", "b", "c")
            steps.last().tail == "x" && x.prev != null -> listOf("a", "b", "c", "x")
            else -> listOf("a", "x", "b", "c")
        }
        return order.filter { it in ids } + ids.filter { it !in order }
    }
}
