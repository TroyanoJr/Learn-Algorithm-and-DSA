package com.example.learndsandalgorithm.presentation.learn

internal data class CircularNodeState(val id: String, val value: String, val next: String?)
internal data class CircularStep(
    val title: String,
    val explanation: String,
    val nodes: List<CircularNodeState>,
    val head: String?,
    val tail: String?,
    val active: String? = null,
    val visited: List<String> = emptyList(),
    val completed: Boolean = false,
    val pointer: LinkedPointerOperation? = null,
    val lifecycle: Map<String, LinkedNodeLifecycle> = emptyMap()
)

internal object CircularLinkedListTrace {
    val scenarios = listOf("TRAVERSE", "INSERT", "APPEND", "PREPEND", "DELETE", "HEAD", "TAIL", "EMPTY", "SINGLE")

    fun steps(scenario: String): List<CircularStep> {
        require(scenario in scenarios)
        val nodes = linkedMapOf<String, CircularNodeState>()
        var head: String? = null
        var tail: String? = null
        val result = mutableListOf<CircularStep>()
        val lifecycle = mutableMapOf<String, LinkedNodeLifecycle>()
        var pointer: LinkedPointerOperation? = null
        fun add(id: String, value: String, next: String? = null) { nodes[id] = CircularNodeState(id, value, next); lifecycle[id] = if (id == "x") LinkedNodeLifecycle.ALLOCATED else LinkedNodeLifecycle.CONNECTED }
        fun next(id: String, target: String?) { nodes[id] = nodes.getValue(id).copy(next = target); pointer = LinkedPointerOperation(id, LinkedPointerRole.NEXT, target) }
        fun step(title: String, explanation: String, active: String? = null, visited: List<String> = emptyList(), done: Boolean = false) {
            result += CircularStep(title, explanation, nodes.values.toList(), head, tail, active, visited.toList(), done, pointer, lifecycle.toMap())
            pointer = null
        }
        if (scenario != "EMPTY") {
            if (scenario == "SINGLE") {
                add("a", "12", "a"); head = "a"; tail = "a"
            } else {
                add("a", "12", "b"); add("b", "7", "c"); add("c", "12", "a")
                head = "a"; tail = "c"
            }
        }
        when (scenario) {
            "TRAVERSE" -> {
                step("Start at head", "Visit each node once and stop only when the current reference returns to the starting node by identity.")
                val start = head
                var current = start
                val visited = mutableListOf<String>()
                if (start != null) do {
                    val id = current!!
                    visited += id
                    pointer = LinkedPointerOperation(id, LinkedPointerRole.NEXT, nodes.getValue(id).next)
                    step("Visit ${nodes.getValue(id).value}", "Visit node $id; equal displayed values do not signal a return to the starting node.", id, visited)
                    current = nodes.getValue(id).next
                } while (current != null && current != start)
                pointer = LinkedPointerOperation("c", LinkedPointerRole.NEXT, start)
                step("Return to start", "Following c.NEXT returns to starting node a by identity, so stop without visiting it again. Traversal takes O(n).", active = start, visited = visited, done = true)
            }
            "INSERT" -> {
                step("Insert after a", "The predecessor a is already known.", "a")
                add("x", "9"); step("Allocate x", "The new node starts with next = null.", "x")
                next("x", "b"); step("x.next = b", "Point x to a's old successor.", "x")
                next("a", "x"); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("a.next = x", "Complete the insertion; the tail still points to the head. Rewiring is O(1) after locating a.", "a", done = true)
            }
            "APPEND", "PREPEND" -> {
                val append = scenario == "APPEND"
                step(if (append) "Append" else "Prepend", "HEAD and TAIL are maintained, so this end insertion uses O(1) pointer changes.")
                add("x", "9"); step("Allocate x", "The new node starts with next = null.", "x")
                next("x", "a"); step("x.next = head", "Point x to the current head.", "x")
                next("c", "x"); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("c.next = x", "The old tail now points to x; HEAD and TAIL have not yet changed.", "c")
                if (append) {
                    tail = "x"; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("tail = x", "x is the new tail and x.next points to HEAD.", "x", done = true)
                } else {
                    head = "x"; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("head = x", "x is the new head and the tail points to it.", "x", done = true)
                }
            }
            "DELETE" -> {
                step("Remove b", "The predecessor a is known; b is its successor.", "b")
                next("a", "c"); lifecycle["b"] = LinkedNodeLifecycle.DETACHED; step("a.next = c", "Bypass b. The detached b still points to c until it is released.", "a")
                nodes.remove("b"); step("Release b", "The circular list remains connected. Rewiring after a known predecessor is O(1).", done = true)
            }
            "HEAD" -> {
                step("Remove head", "Save a and its successor b; the tail must point to the new head.", "a")
                next("c", "b"); step("c.next = b", "TAIL points to b while HEAD still points to a.", "c")
                head = "b"; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); lifecycle["a"] = LinkedNodeLifecycle.DETACHED; step("head = b", "HEAD now points to b; detached a still points to b.", "b")
                nodes.remove("a"); step("Release a", "TAIL.next now points to the new HEAD. Removing the head is O(1) with a tail reference.", done = true)
            }
            "TAIL" -> {
                step("Remove tail", "A singly circular node has no PREV link, so find the predecessor from HEAD before removing TAIL.")
                pointer = LinkedPointerOperation("a", LinkedPointerRole.NEXT, "b")
                step("Inspect a.next", "Start at HEAD a. Its NEXT points to b, not TAIL c; advance to b.", "a")
                pointer = LinkedPointerOperation("b", LinkedPointerRole.NEXT, "c")
                step("Inspect b.next", "b.NEXT points to TAIL c: b is the predecessor. Discovery can take O(n).", "b")
                next("b", "a"); step("b.next = head", "b now points to HEAD in O(1) pointer work; TAIL still points to c.", "b")
                tail = "b"; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); lifecycle["c"] = LinkedNodeLifecycle.DETACHED; step("tail = b", "TAIL is updated; detached c still points to a.", "b")
                nodes.remove("c"); step("Release c", "The new tail points to HEAD.", done = true)
            }
            "EMPTY" -> {
                step("Empty list", "HEAD and TAIL are both null.")
                add("x", "9"); step("Allocate x", "The new node starts with next = null.", "x")
                next("x", "x"); step("x.next = x", "Create the single-node self-loop.", "x")
                head = "x"; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("head = x", "HEAD points to x; TAIL is still null.", "x")
                tail = "x"; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); lifecycle["x"] = LinkedNodeLifecycle.CONNECTED; step("tail = x", "Both references point to the self-linked node.", "x", done = true)
            }
            "SINGLE" -> {
                step("Remove only node", "HEAD and TAIL both point to a, and a.next points to a.", "a")
                head = null; pointer = LinkedPointerOperation("head", LinkedPointerRole.HEAD, head); step("head = null", "HEAD is null while TAIL still points to a.", "a")
                tail = null; pointer = LinkedPointerOperation("tail", LinkedPointerRole.TAIL, tail); lifecycle["a"] = LinkedNodeLifecycle.DETACHED; step("tail = null", "Both list references are null; a remains allocated with its self-loop.", "a")
                nodes.remove("a"); step("Release a", "The list is empty.", done = true)
            }
        }
        return result
    }
}
