package com.example.learndsandalgorithm.presentation.learn

internal sealed class DequeOperation {
    data class InsertFront(val value: String) : DequeOperation()
    data class InsertRear(val value: String) : DequeOperation()
    object RemoveFront : DequeOperation()
    object RemoveRear : DequeOperation()
    object PeekFront : DequeOperation()
    object PeekRear : DequeOperation()
}
internal enum class DequeScenario { INSERT_FRONT, INSERT_REAR, REMOVE_FRONT, REMOVE_REAR, PEEK_FRONT, PEEK_REAR, FRONT_WRAP, REAR_WRAP, EMPTY, FULL, SINGLE }
internal data class DequeItem(val id: String, val value: String)
internal enum class DequeRejection { OVERFLOW, UNDERFLOW, EMPTY_ACCESS }
internal data class DequeStep(
    val slots: List<DequeItem?>, val frontIndex: Int, val size: Int,
    val operation: String, val target: Int?, val result: String?,
    val explanation: String, val rejected: Boolean = false, val completed: Boolean = false,
    val rejection: DequeRejection? = null
) {
    val capacity get() = slots.size
    val rearIndex: Int? get() = if (size == 0) null else circularQueueIndex(frontIndex, size - 1, capacity)
    val nextRearIndex get() = circularQueueIndex(frontIndex, size, capacity)
    val logical: List<DequeItem> get() = List(size) { slots[circularQueueIndex(frontIndex, it, capacity)]!! }
}

internal object DequeTrace {
    fun stepsFor(scenario: DequeScenario): List<DequeStep> {
        val f = DequeOperation.RemoveFront; val r = DequeOperation.RemoveRear
        val pf = DequeOperation.PeekFront; val pr = DequeOperation.PeekRear
        fun a(v: String) = DequeOperation.InsertRear(v)
        fun b(v: String) = DequeOperation.InsertFront(v)
        val operations = when (scenario) {
            DequeScenario.INSERT_FRONT -> listOf(b("A"), b("B"))
            DequeScenario.INSERT_REAR -> listOf(a("A"), a("B"))
            DequeScenario.REMOVE_FRONT -> listOf(a("A"), a("B"), f)
            DequeScenario.REMOVE_REAR -> listOf(a("A"), a("B"), r)
            DequeScenario.PEEK_FRONT -> listOf(a("A"), a("B"), pf)
            DequeScenario.PEEK_REAR -> listOf(a("A"), a("B"), pr)
            DequeScenario.FRONT_WRAP -> listOf(a("A"), a("B"), b("C"))
            DequeScenario.REAR_WRAP -> listOf(a("A"), a("B"), a("C"), a("D"), f, f, a("E"), a("F"))
            DequeScenario.EMPTY -> listOf(f, r, pf, pr)
            DequeScenario.FULL -> listOf(a("A"), a("B"), a("C"), a("D"), a("E"), b("F"), a("G"))
            DequeScenario.SINGLE -> listOf(a("A"), r, b("B"), f)
        }
        return generate(operations, 5)
    }
    fun generate(operations: List<DequeOperation>, capacity: Int): List<DequeStep> {
        require(capacity > 0)
        val slots = MutableList<DequeItem?>(capacity) { null }
        var front = 0; var size = 0; var serial = 0
        fun snapshot(op: String, target: Int?, result: String?, message: String, rejected: Boolean = false, completed: Boolean = false, rejection: DequeRejection? = null) =
            DequeStep(slots.toList(), front, size, op, target, result, message, rejected, completed, rejection)
        return buildList {
            add(snapshot("Ready", null, null, "Empty deque; internal front index is 0."))
            operations.forEach { op ->
                val name = when (op) {
                    is DequeOperation.InsertFront -> "Insert front ${op.value}"
                    is DequeOperation.InsertRear -> "Insert rear ${op.value}"
                    DequeOperation.RemoveFront -> "Remove front"
                    DequeOperation.RemoveRear -> "Remove rear"
                    DequeOperation.PeekFront -> "Peek front"
                    DequeOperation.PeekRear -> "Peek rear"
                }
                val inserting = op is DequeOperation.InsertFront || op is DequeOperation.InsertRear
                if (inserting && size == capacity || !inserting && size == 0) {
                    val rejection = if (inserting) DequeRejection.OVERFLOW else if (op == DequeOperation.PeekFront || op == DequeOperation.PeekRear) DequeRejection.EMPTY_ACCESS else DequeRejection.UNDERFLOW
                    add(snapshot(name, null, null, if (inserting) "Overflow: deque is full; operation rejected." else "Empty deque: operation rejected; no value returned.", true, rejection = rejection))
                } else {
                    val target = when (op) {
                        is DequeOperation.InsertFront -> circularQueueIndex(front, capacity - 1, capacity)
                        is DequeOperation.InsertRear -> circularQueueIndex(front, size, capacity)
                        DequeOperation.RemoveFront, DequeOperation.PeekFront -> front
                        else -> circularQueueIndex(front, size - 1, capacity)
                    }
                    val calculation = when (op) {
                        is DequeOperation.InsertFront -> "($front - 1 + $capacity) mod $capacity"
                        is DequeOperation.InsertRear -> "($front + $size) mod $capacity"
                        DequeOperation.RemoveFront, DequeOperation.PeekFront -> "frontIndex = $front"
                        else -> "($front + $size - 1) mod $capacity"
                    }
                    add(snapshot(name, target, null, "Target slot: $calculation = $target. Size is $size before the operation." + if (op is DequeOperation.InsertFront && front == 0) " Front wraps from 0 to ${capacity - 1}." else ""))
                    var result: String? = null
                    when (op) {
                        is DequeOperation.InsertFront -> { front = target; slots[target] = DequeItem("deque:${serial++}", op.value); size++ }
                        is DequeOperation.InsertRear -> { slots[target] = DequeItem("deque:${serial++}", op.value); size++ }
                        DequeOperation.RemoveFront -> { result = slots[target]!!.value; slots[target] = null; front = (front + 1) % capacity; size-- }
                        DequeOperation.RemoveRear -> { result = slots[target]!!.value; slots[target] = null; size-- }
                        DequeOperation.PeekFront, DequeOperation.PeekRear -> { result = slots[target]!!.value }
                    }
                    add(snapshot(name, target, result, "$name at slot $target. Size is now $size." + (result?.let { " Returned $it." } ?: "")))
                }
            }
            add(snapshot("Complete", null, null, "Complete. Logical order: ${List(size) { slots[circularQueueIndex(front, it, capacity)]!!.value }.joinToString(", ")}", completed = true))
        }
    }
}
