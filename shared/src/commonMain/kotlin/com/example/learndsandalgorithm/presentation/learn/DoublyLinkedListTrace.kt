package com.example.learndsandalgorithm.presentation.learn

internal enum class LinkedPointerRole { HEAD, TAIL, PREV, NEXT }
internal data class LinkedPointerOperation(val source: String, val role: LinkedPointerRole, val target: String?)
internal enum class LinkedNodeLifecycle { ALLOCATED, CONNECTED, DETACHED }

/** Node identities are independent of their (possibly duplicate) displayed values. */
internal data class DoublyNodeState(
    val id: String,
    val value: String,
    val prev: String?,
    val next: String?
)

/** A snapshot after one operation, including nodes temporarily outside the list. */
internal data class DoublyStep(
    val title: String,
    val explanation: String,
    val nodes: List<DoublyNodeState>,
    val head: String?,
    val tail: String?,
    val active: String? = null,
    val visited: List<String> = emptyList(),
    val completed: Boolean = false,
    val pointer: LinkedPointerOperation? = null,
    val lifecycle: Map<String, LinkedNodeLifecycle> = emptyMap()
)

internal object DoublyLinkedListTrace {
    val scenarios = listOf("FORWARD", "BACKWARD", "INSERT", "PREPEND", "APPEND", "DELETE", "HEAD", "TAIL", "EMPTY", "SINGLE")

    fun steps(scenario: String): List<DoublyStep> {
        require(scenario in scenarios)
        val nodes = linkedMapOf<String, DoublyNodeState>()
        var head: String? = null
        var tail: String? = null
        val result = mutableListOf<DoublyStep>()
        val lifecycle = mutableMapOf<String, LinkedNodeLifecycle>()
        var pointer: LinkedPointerOperation? = null
        fun add(id: String, value: String, prev: String? = null, next: String? = null) {
            nodes[id] = DoublyNodeState(id, value, prev, next)
            lifecycle[id] = if (id == "x") LinkedNodeLifecycle.ALLOCATED else LinkedNodeLifecycle.CONNECTED
        }
        fun prev(id: String, target: String?) { nodes[id] = nodes.getValue(id).copy(prev = target); pointer = LinkedPointerOperation(id, LinkedPointerRole.PREV, target) }
        fun next(id: String, target: String?) { nodes[id] = nodes.getValue(id).copy(next = target); pointer = LinkedPointerOperation(id, LinkedPointerRole.NEXT, target) }
        fun step(title: String, explanation: String, active: String? = null, visited: List<String> = emptyList(), done: Boolean = false) {
            result += DoublyStep(title, explanation, nodes.values.toList(), head, tail, active, visited.toList(), done, pointer, lifecycle.toMap())
            pointer = null
        }
        if (scenario != "EMPTY") {
            add("a", "12", null, if (scenario == "SINGLE") null else "b")
            if (scenario != "SINGLE") {
                add("b", "7", "a", "c")
                add("c", "12", "b", null)
            }
            head = "a"
            tail = if (scenario == "SINGLE") "a" else "c"
        }
        when (scenario) {
            "FORWARD", "BACKWARD" -> {
                val forward = scenario == "FORWARD"
                var current = if (forward) head else tail
                val visited = mutableListOf<String>()
                step("Start traversal", if (forward) "Start at HEAD and follow NEXT." else "Start at TAIL and follow PREV.")
                while (current != null) {
                    val id = current
                    visited += id
                    pointer = LinkedPointerOperation(id, if (forward) LinkedPointerRole.NEXT else LinkedPointerRole.PREV, if (forward) nodes.getValue(id).next else nodes.getValue(id).prev)
                    step("Visit ${nodes.getValue(id).value}", "Visit node $id; equal values can belong to different nodes.", id, visited)
                    current = if (forward) nodes.getValue(id).next else nodes.getValue(id).prev
                }
                pointer = LinkedPointerOperation(if (forward) tail!! else head!!, if (forward) LinkedPointerRole.NEXT else LinkedPointerRole.PREV, null)
                step("Traversal complete", "The ${if (forward) "NEXT" else "PREV"} reference is null, so traversal stops. Walking n nodes takes O(n).", visited = visited, done = true)
            }
            "INSERT" -> {
                step("Insert after a", "The target node a is already known. Its successor is b.")
                add("x", "9")
                step("Allocate x", "Create x with both references null.", "x")
                prev("x", "a"); step("x.prev = a", "Point x back to a.", "x")
                next("x", "b"); step("x.next = b", "Point x to the old successor b.", "x")
                prev("b", "x"); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("b.prev = x", "Update the successor's backward reference; a.next still points to b.", "b")
                lifecycle["x"] = LinkedNodeLifecycle.CONNECTED
                next("a", "x"); step("a.next = x", "Complete the reciprocal links. Rewiring is O(1) once a is known; searching for a can take O(n).", "a", done = true)
            }
            "PREPEND" -> {
                step("Prepend", "Insert before a; preserve the old head until the new links are ready.")
                add("x", "9"); step("Allocate x", "Create x with null PREV and NEXT.", "x")
                next("x", "a"); step("x.next = a", "Keep the old head reachable through x before changing HEAD.", "x")
                prev("a", "x"); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("a.prev = x", "The old head points back to x; HEAD still points to a.", "a")
                head = "x"; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head)
                lifecycle["x"] = LinkedNodeLifecycle.CONNECTED
                step("head = x", "HEAD now points to x; reciprocal links and null boundaries are complete.", "x", done = true)
            }
            "APPEND" -> {
                step("Append", "Insert after c; preserve the old tail until the new links are ready.")
                add("x", "9"); step("Allocate x", "Create x with null PREV and NEXT.", "x")
                prev("x", "c"); step("x.prev = c", "Point x back to the old tail before updating TAIL.", "x")
                next("c", "x"); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("c.next = x", "The old tail points forward to x; TAIL still points to c.", "c")
                tail = "x"; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail)
                lifecycle["x"] = LinkedNodeLifecycle.CONNECTED
                step("tail = x", "TAIL now points to x; reciprocal links and null boundaries are complete.", "x", done = true)
            }
            "DELETE" -> {
                step("Delete b", "Node b is known; its neighbors are a and c.", "b")
                next("a", "c"); step("a.next = c", "Bypass b in the forward direction; c.prev still points to b.", "a")
                prev("c", "a"); lifecycle["b"] = LinkedNodeLifecycle.DETACHED; step("c.prev = a", "Repair the backward link. The detached b still holds its original references.", "c")
                nodes.remove("b"); step("Release b", "The list is consistent. Unlinking a known node is O(1); finding it can take O(n).", done = true)
            }
            "HEAD" -> {
                step("Remove head", "Save the old head a; b will become the new head.", "a")
                head = "b"; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); step("head = a.next", "HEAD now points to b; b.prev still points to a.", "b")
                prev("b", null); lifecycle["a"] = LinkedNodeLifecycle.DETACHED; step("b.prev = null", "Clear the new head's backward reference.", "b")
                nodes.remove("a"); step("Release a", "HEAD is b and TAIL remains c.", done = true)
            }
            "TAIL" -> {
                step("Remove tail", "Save the old tail c; b will become the new tail.", "c")
                tail = "b"; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); step("tail = c.prev", "TAIL now points to b; b.next still points to c.", "b")
                next("b", null); lifecycle["c"] = LinkedNodeLifecycle.DETACHED; step("b.next = null", "Clear the new tail's forward reference.", "b")
                nodes.remove("c"); step("Release c", "TAIL is b and HEAD remains a.", done = true)
            }
            "EMPTY" -> {
                step("Empty list", "HEAD and TAIL are both null.")
                add("x", "9"); step("Allocate x", "Create a node whose PREV and NEXT are null.", "x")
                head = "x"; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("head = x", "HEAD points to x; TAIL is still null.", "x")
                tail = "x"; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("tail = x", "Both references now point to the single node.", "x", done = true)
            }
            "SINGLE" -> {
                step("Remove only node", "HEAD and TAIL both point to a.", "a")
                head = null; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); step("head = null", "HEAD is null; TAIL still points to a.", "a")
                tail = null; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); lifecycle["a"] = LinkedNodeLifecycle.DETACHED; step("tail = null", "Both list references are null; a remains allocated.", "a")
                nodes.remove("a"); step("Release a", "The list is empty.", done = true)
            }
        }
        return result
    }
}
