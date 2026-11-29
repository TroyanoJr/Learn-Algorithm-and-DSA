package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LinkedList14BGeometryAuditTest {
    private fun audit(bounds: Map<String, Rect2D>, badges: Map<String, Rect2D>, routes: Map<String, List<Point2D>>, width: Float, height: Float) {
        val rectangles = bounds.values.toList() + badges.values.toList()
        rectangles.forEach { r ->
            assertTrue(r.left >= 0f && r.top >= 0f && r.right <= width && r.bottom <= height)
        }
        rectangles.forEachIndexed { i, a -> rectangles.drop(i + 1).forEach { b ->
            assertTrue(a.right <= b.left || b.right <= a.left || a.bottom <= b.top || b.bottom <= a.top, "overlapping bounds: $a and $b")
        } }
        routes.values.forEach { route ->
            // The renderer's 8dp arrowhead extends backward from the endpoint.
            val end = route.last()
            assertTrue(end.x >= 8f && end.x <= width - 8f && end.y >= 8f && end.y <= height - 8f)
            route.zipWithNext().forEach { (a, b) ->
                (badges.values + listOfNotNull(bounds["head"], bounds["tail"])).forEach { r ->
                if (a.x == b.x) assertTrue(a.x <= r.left || a.x >= r.right || maxOf(a.y, b.y) <= r.top || minOf(a.y, b.y) >= r.bottom)
                else assertTrue(a.y <= r.top || a.y >= r.bottom || maxOf(a.x, b.x) <= r.left || minOf(a.x, b.x) >= r.right)
            } }
        }
        // Distinct pointers may cross perpendicularly (their direction colors and
        // arrowheads remain visible), but must not share a positive-length segment.
        val allRoutes = routes.entries.toList()
        allRoutes.forEachIndexed { i, first ->
            allRoutes.drop(i + 1).forEach { second ->
                first.value.zipWithNext().forEach { (a, b) ->
                    second.value.zipWithNext().forEach { (c, d) ->
                        if (a.x == b.x && c.x == d.x && a.x == c.x) {
                            assertTrue(minOf(maxOf(a.y, b.y), maxOf(c.y, d.y)) <= maxOf(minOf(a.y, b.y), minOf(c.y, d.y)), "overlapping ${first.key} and ${second.key}")
                        }
                        if (a.y == b.y && c.y == d.y && a.y == c.y) {
                            assertTrue(minOf(maxOf(a.x, b.x), maxOf(c.x, d.x)) <= maxOf(minOf(a.x, b.x), minOf(c.x, d.x)), "overlapping ${first.key} and ${second.key}")
                        }
                    }
                }
            }
        }
        listOf(IntSize(320, 150), IntSize(400, 180), IntSize(700, 300)).forEach { viewport ->
            val state = VisualizerCanvasState(initialScaleMode = VisualizerCanvasInitialScale.AUTO_FIT)
            state.updateViewportSize(viewport)
            state.updateContentSize(IntSize(width.toInt(), height.toInt()))
            assertTrue(width * state.scale <= viewport.width + 0.01f)
            assertTrue(height * state.scale <= viewport.height + 0.01f)
            // Compare with the original renderer's four-node layout: HEAD, four nodes,
            // NULL, its standard gaps/margins, and its 8sp labels. The new nodes are
            // 42dp high versus 44dp in that reference; preserve that ratio after fit.
            val referenceWidth = 2f * LinkedListSceneLayout.HORIZONTAL_MARGIN_DP +
                LinkedListSceneLayout.HEAD_POINTER_WIDTH_DP + LinkedListSceneLayout.GAP_BETWEEN_NODES_DP +
                4f * (LinkedListSceneLayout.NODE_WIDTH_DP + LinkedListSceneLayout.GAP_BETWEEN_NODES_DP) +
                LinkedListSceneLayout.NULL_NODE_WIDTH_DP + LinkedListSceneLayout.HORIZONTAL_MARGIN_DP
            val referenceHeight = LinkedListSceneLayout.VERTICAL_MARGIN_DP * 2f + LinkedListSceneLayout.BADGE_HEIGHT_DP + LinkedListSceneLayout.NODE_HEIGHT_DP + 16f
            val referenceScale = minOf(1f, viewport.width / referenceWidth, viewport.height / referenceHeight)
            assertTrue(84f * state.scale >= LinkedListSceneLayout.NODE_WIDTH_DP * referenceScale)
            assertTrue(42f * state.scale >= 42f * referenceScale)
            assertTrue(8f * state.scale >= 8f * referenceScale)
            val fit = state.scale
            state.reset()
            assertEquals(fit, state.scale)
        }
    }

    @Test
    fun doublyScenesKeepNodesBadgesAndRoutesSeparateAndFitTheViewport() {
        DoublyLinkedListTrace.scenarios.forEach { scenario ->
            val steps = DoublyLinkedListTrace.steps(scenario)
            val slots = DoublyLinkedListSceneLayout.slots(steps)
            DoublyLinkedListSceneBuilder.build(steps).forEach { scene ->
                val layout = DoublyLinkedListSceneLayout.calculate(scene, slots)
                audit(layout.bounds, layout.badgeBounds, layout.routes, layout.width, layout.height)
            }
        }
    }

    @Test
    fun circularScenesKeepNodesBadgesAndRoutesSeparateAndFitTheViewport() {
        CircularLinkedListTrace.scenarios.forEach { scenario ->
            val steps = CircularLinkedListTrace.steps(scenario)
            val slots = CircularLinkedListSceneLayout.slots(scenario, steps)
            CircularLinkedListSceneBuilder.build(steps).forEach { scene ->
                val layout = CircularLinkedListSceneLayout.calculate(scene, slots)
                audit(layout.bounds, layout.badgeBounds, layout.routes, layout.width, layout.height)
            }
        }
    }
}
