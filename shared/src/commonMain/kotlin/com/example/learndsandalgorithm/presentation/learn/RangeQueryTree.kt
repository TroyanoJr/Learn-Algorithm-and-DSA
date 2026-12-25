package com.example.learndsandalgorithm.presentation.learn

internal val rangeQueryComparisonKeys = listOf(3, 7, 15, 18, 22, 42, 60, 91)

/** A midpoint tree shared by the range-query trace and its scene. */
internal data class RangeQueryNode(
    val key: Int,
    val left: RangeQueryNode?,
    val right: RangeQueryNode?
)

internal fun midpointRangeTree(sortedKeys: List<Int>): RangeQueryNode? {
    require(sortedKeys.zipWithNext().all { (a, b) -> a < b })
    fun build(low: Int, high: Int): RangeQueryNode? {
        if (low > high) return null
        val mid = low + (high - low) / 2
        return RangeQueryNode(sortedKeys[mid], build(low, mid - 1), build(mid + 1, high))
    }
    return build(0, sortedKeys.lastIndex)
}

internal data class RangeQueryVisit(
    val key: Int,
    val visited: Set<Int>,
    val matched: Set<Int>,
    val pruned: Set<Int>,
    /** Walk from the preceding visit through real parent/child edges. */
    val path: List<Int>
)

internal fun rangeQueryVisits(root: RangeQueryNode?, min: Int, max: Int): List<RangeQueryVisit> {
    require(min <= max)
    val visits = mutableListOf<RangeQueryVisit>()
    val visited = linkedSetOf<Int>()
    val matched = linkedSetOf<Int>()
    val pruned = linkedSetOf<Int>()
    var previousPath = emptyList<Int>()
    fun prune(node: RangeQueryNode?) {
        if (node == null) return
        pruned.add(node.key)
        prune(node.left)
        prune(node.right)
    }
    fun visit(node: RangeQueryNode?, ancestors: List<Int>) {
        if (node == null) return
        val path = ancestors + node.key
        val common = previousPath.zip(path).takeWhile { it.first == it.second }.size
        val route = if (previousPath.isEmpty()) path else
            previousPath.drop(common).asReversed() + path.drop((common - 1).coerceAtLeast(0))
        visited.add(node.key)
        if (node.key in min..max) matched.add(node.key)
        if (node.key <= min) prune(node.left)
        if (node.key >= max) prune(node.right)
        visits.add(RangeQueryVisit(node.key, visited.toSet(), matched.toSet(), pruned.toSet(), route))
        previousPath = path
        if (node.key > min) visit(node.left, path)
        if (node.key < max) visit(node.right, path)
    }
    visit(root, emptyList())
    return visits
}

internal fun rangeQueryEdges(root: RangeQueryNode?): List<Pair<Int, Int>> = buildList {
    fun collect(node: RangeQueryNode?) {
        if (node == null) return
        listOfNotNull(node.left, node.right).forEach { child ->
            add(node.key to child.key)
            collect(child)
        }
    }
    collect(root)
}
