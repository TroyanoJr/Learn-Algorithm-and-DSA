package com.example.learndsandalgorithm.presentation.learn

/** Only an actual forward descent along an existing tree edge can carry a travel marker. */
internal fun bbTreeMotion(before: BranchBoundFundamentalsStep, after: BranchBoundFundamentalsStep): Pair<String, String>? {
    val source = before.currentNodeId ?: return null
    val target = after.currentNodeId ?: return null
    if (after.action != BbFundamentalsAction.EXPLORE_BRANCH && after.action != BbFundamentalsAction.FOUND_FEASIBLE) return null
    val parent = when (target) {
        "Node A", "Node B", "Node C" -> "Root"
        "Leaf A" -> "Node A"
        "Leaf C" -> "Node C"
        else -> return null
    }
    return if (parent == source && target !in after.prunedNodeIds) source to target else null
}

/** A pop, not a bulk prune, enqueue, or arbitrary reorder. Preserve occurrence identity and priority order. */
internal fun bbQueueExtraction(before: BestFirstSearchStep, after: BestFirstSearchStep): Boolean {
    val first = before.priorityQueue.firstOrNull() ?: return false
    return after.action == BestFirstAction.EXTRACT_BEST && before.extractedNode == null &&
        after.extractedNode == first && after.priorityQueue == before.priorityQueue.drop(1) &&
        before.priorityQueue.map { it.id }.distinct().size == before.priorityQueue.size &&
        before.priorityQueue.zipWithNext().all { (a, b) -> a.bound <= b.bound } &&
        before.incumbentCost == after.incumbentCost && before.prunedNodes == after.prunedNodes
}

/** Reveal only a newly computed, feasible fractional relaxation; repeated/pruned states remain discrete. */
internal fun bbBoundMotion(before: KnapsackBranchBoundStep, after: KnapsackBranchBoundStep): Boolean {
    val node = after.currentNode ?: return false
    val ub = node.upperBound ?: return false
    if (after.action != KnapsackBbAction.COMPUTE_UPPER_BOUND && after.action != KnapsackBbAction.BRANCH_INCLUDE && after.action != KnapsackBbAction.BRANCH_EXCLUDE) return false
    if (before.currentNode?.id == node.id || after.capacity <= 0 || before.capacity != after.capacity || before.items != after.items ||
        node.state == KnapsackNodeState.INFEASIBLE || node.currentWeight < 0 || node.currentWeight > after.capacity || !ub.isFinite()) return false
    val contributions = node.fractionalContributions
    if (contributions.isEmpty() || contributions.map { it.itemIndex }.distinct().size != contributions.size) return false
    if (contributions.any { c ->
        c.itemIndex !in after.items.indices || c.itemIndex < node.level || c.itemIndex in node.itemIndices ||
            !c.weight.isFinite() || !c.value.isFinite() || !c.fraction.isFinite() || c.weight <= 0.0 || c.fraction <= 0.0 || c.fraction > 1.0
    }) return false
    return node.currentWeight + contributions.sumOf { it.weight } <= after.capacity + 1e-6
}

internal fun bbTreeReveal(progress: Float): Float = (progress / .94f).coerceIn(0f, 1f)
internal fun bbQueueDrop(progress: Float): Float = (progress / .45f).coerceIn(0f, 1f)
internal fun bbQueueShift(progress: Float): Float = ((progress - .45f) / .55f).coerceIn(0f, 1f)
internal fun bbMix(a: Float, b: Float, fraction: Float): Float = a + (b - a) * fraction.coerceIn(0f, 1f)
/** The already selected integer prefix is never animated as a new fractional contribution. */
internal fun bbVisibleBoundWeight(fixedWeight: Double, relaxationWeight: Double, progress: Float): Double =
    fixedWeight + relaxationWeight * progress.coerceIn(0f, 1f)

internal fun bbQueueMixRect(a: Rect2D, b: Rect2D, fraction: Float): Rect2D = Rect2D(
    bbMix(a.left, b.left, fraction), bbMix(a.top, b.top, fraction),
    bbMix(a.width, b.width, fraction), bbMix(a.height, b.height, fraction))

internal fun bbExtractedRect(origin: Rect2D, destination: Rect2D, progress: Float): Rect2D {
    val dropped = origin.copy(top = bbMix(origin.top, destination.top, bbQueueDrop(progress)))
    return bbQueueMixRect(dropped, destination, bbQueueShift(progress))
}

/** Labels follow the actual segment being drawn, rather than announcing later contributions early. */
internal fun bbRelaxationStarted(segments: List<KnapsackCapacitySegment>, id: String, visibleWeight: Double): Boolean {
    var prefix = 0.0
    for (segment in segments) {
        if (segment.kind != KnapsackCapacitySegmentKind.FIXED_INTEGER && segment.id == id) return visibleWeight > prefix + 1e-6
        prefix += segment.weight
    }
    return false
}
