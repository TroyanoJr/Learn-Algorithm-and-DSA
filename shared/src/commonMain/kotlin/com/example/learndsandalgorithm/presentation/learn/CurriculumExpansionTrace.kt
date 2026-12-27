package com.example.learndsandalgorithm.presentation.learn

import kotlin.math.log2
import kotlin.math.pow

/** Representative operation counts, not measured durations. */
internal object GrowthComparisonTrace {
    fun values(n: Int): List<Double> {
        require(n in 1..30)
        val x = n.toDouble()
        return listOf(1.0, log2(x), x, x * log2(x), x * x, 2.0.pow(x))
    }
}

internal data class BoundaryStep(val low: Int, val high: Int, val midpoint: Int?, val result: Int?)
internal data class BoundaryResult(val lower: Int, val upper: Int, val first: Int?, val last: Int?)
internal object BoundarySearchTrace {
    fun generate(values: List<Int>, target: Int, upper: Boolean): List<BoundaryStep> {
        require(values.zipWithNext().all { (a, b) -> a <= b })
        var low = 0
        var high = values.size
        val steps = mutableListOf<BoundaryStep>()
        while (low < high) {
            val mid = low + (high - low) / 2
            steps += BoundaryStep(low, high, mid, null)
            if (values[mid] < target || (upper && values[mid] == target)) low = mid + 1
            else high = mid
        }
        steps += BoundaryStep(low, high, null, low)
        return steps
    }

    fun result(values: List<Int>, target: Int): BoundaryResult {
        val lower = requireNotNull(generate(values, target, false).last().result)
        val upper = requireNotNull(generate(values, target, true).last().result)
        val found = lower < values.size && values[lower] == target
        return BoundaryResult(lower, upper, if (found) lower else null, if (found) upper - 1 else null)
    }
}

internal data class PrimEdge(val a: String, val b: String, val weight: Int)
internal data class PrimStep(val visited: Set<String>, val candidates: List<PrimEdge>, val selected: List<PrimEdge>, val total: Long)
internal object PrimCurriculumTrace {
    fun generate(vertices: Set<String>, edges: List<PrimEdge>, start: String): List<PrimStep> {
        require(start in vertices)
        require(edges.all { it.a in vertices && it.b in vertices && it.a != it.b })
        val visited = mutableSetOf(start)
        val selected = mutableListOf<PrimEdge>()
        val result = mutableListOf<PrimStep>()
        var total = 0L
        while (true) {
            val candidates = edges.filter { (it.a in visited) xor (it.b in visited) }
                .sortedWith(compareBy<PrimEdge>({ it.weight }, { minOf(it.a, it.b) }, { maxOf(it.a, it.b) }))
            result += PrimStep(visited.toSet(), candidates, selected.toList(), total)
            val edge = candidates.firstOrNull() ?: break
            selected += edge
            total += edge.weight.toLong()
            visited += edge.a
            visited += edge.b
        }
        return result
    }
}

/** Keys are stable identities because this lesson uses strict, unique integer keys. */
internal data class AvlLessonNode(val key: Int, val left: AvlLessonNode? = null, val right: AvlLessonNode? = null) {
    val height: Int get() = 1 + maxOf(left?.height ?: 0, right?.height ?: 0)
    val balance: Int get() = (left?.height ?: 0) - (right?.height ?: 0)
}
internal data class AvlRotation(val direction: String, val pivot: Int, val before: AvlLessonNode, val after: AvlLessonNode)
internal data class AvlInsertion(val root: AvlLessonNode, val rotations: List<AvlRotation>)
internal object AvlCurriculumTrace {
    fun insert(root: AvlLessonNode?, key: Int): AvlInsertion {
        val rotations = mutableListOf<AvlRotation>()
        fun rotateRight(node: AvlLessonNode): AvlLessonNode {
            val child = requireNotNull(node.left)
            val result = child.copy(right = node.copy(left = child.right))
            rotations += AvlRotation("right", node.key, node, result)
            return result
        }
        fun rotateLeft(node: AvlLessonNode): AvlLessonNode {
            val child = requireNotNull(node.right)
            val result = child.copy(left = node.copy(right = child.left))
            rotations += AvlRotation("left", node.key, node, result)
            return result
        }
        fun add(node: AvlLessonNode?): AvlLessonNode {
            if (node == null) return AvlLessonNode(key)
            var updated = when {
                key < node.key -> node.copy(left = add(node.left))
                key > node.key -> node.copy(right = add(node.right))
                else -> return node
            }
            if (updated.balance > 1) {
                if (requireNotNull(updated.left).balance < 0) updated = updated.copy(left = rotateLeft(requireNotNull(updated.left)))
                return rotateRight(updated)
            }
            if (updated.balance < -1) {
                if (requireNotNull(updated.right).balance > 0) updated = updated.copy(right = rotateRight(requireNotNull(updated.right)))
                return rotateLeft(updated)
            }
            return updated
        }
        return AvlInsertion(add(root), rotations.toList())
    }
}

internal data class AvlTeachingFrame(val root: AvlLessonNode, val operation: String)
internal fun avlIsRotationTransition(frames: List<AvlTeachingFrame>, from: Int, to: Int): Boolean =
    from in frames.indices && to in frames.indices && kotlin.math.abs(to - from) == 1 &&
        frames[maxOf(from, to)].operation.startsWith("Rotate")
internal object AvlTeachingTrace {
    fun scenario(keys: List<Int>): List<AvlTeachingFrame> {
        require(keys.size == 3 && keys.distinct().size == 3)
        val first = AvlCurriculumTrace.insert(null, keys[0]).root
        val second = AvlCurriculumTrace.insert(first, keys[1]).root
        val last = AvlCurriculumTrace.insert(second, keys[2])
        require(last.rotations.isNotEmpty())
        val preRotation = if (last.rotations.size == 1) last.rotations[0].before else {
            val firstRotation = last.rotations[0]
            val parent = last.rotations[1].before
            if (firstRotation.before.key < parent.key) parent.copy(left = firstRotation.before)
            else parent.copy(right = firstRotation.before)
        }
        val frames = mutableListOf(AvlTeachingFrame(first, "Insert ${keys[0]}."),
            AvlTeachingFrame(second, "Insert ${keys[1]} and update heights."),
            AvlTeachingFrame(preRotation, "Insert ${keys[2]}; inspect the balance factors."))
        last.rotations.forEachIndexed { index, rotation ->
            val root = if (index == last.rotations.lastIndex) last.root else last.rotations[index + 1].before
            frames += AvlTeachingFrame(root, "Rotate ${rotation.direction} at ${rotation.pivot}; update heights.")
        }
        return frames
    }
}
