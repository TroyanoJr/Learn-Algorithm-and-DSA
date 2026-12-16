package com.example.learndsandalgorithm.presentation.learn

/** A frame uses persistent node identity; a copied BST value never becomes a node move. */
internal data class TreeTransitionNode(val entity: VisualEntity, val bounds: Rect2D, val alpha: Float)
internal data class TreeTransitionBranch(val connection: VisualConnection, val from: Rect2D, val to: Rect2D, val alpha: Float)
internal data class TreeTransitionFrame(val nodes: List<TreeTransitionNode>, val branches: List<TreeTransitionBranch>)

internal fun treeTransitionFrame(
    old: StructureSubScene?, current: StructureSubScene?,
    oldBounds: Map<String, Rect2D>, currentBounds: Map<String, Rect2D>, fraction: Float
): TreeTransitionFrame {
    val t = fraction.coerceIn(0f, 1f)
    val oldNodes = old?.entities.orEmpty().filter { it.presenceState == EntityPresenceState.PRESENT }.associateBy { it.visualKey }
    val newNodes = current?.entities.orEmpty().filter { it.presenceState == EntityPresenceState.PRESENT }.associateBy { it.visualKey }
    val keys = (oldNodes.keys + newNodes.keys)
    val nodes = keys.mapNotNull { key ->
        val a = oldNodes[key]
        val b = newNodes[key]
        val from = a?.let { oldBounds[it.slotKey] }
        val to = b?.let { currentBounds[it.slotKey] }
        val start = from ?: to ?: return@mapNotNull null
        val end = to ?: from ?: return@mapNotNull null
        val bounds = Rect2D(start.left + (end.left - start.left) * t, start.top + (end.top - start.top) * t,
            start.width + (end.width - start.width) * t, start.height + (end.height - start.height) * t)
        TreeTransitionNode(b ?: a!!, bounds, when { a == null -> t; b == null -> 1f - t; else -> 1f })
    }
    val byKey = nodes.associateBy { it.entity.visualKey }
    val oldEdges = old?.connections.orEmpty().associateBy { it.connectionKey }
    val newEdges = current?.connections.orEmpty().associateBy { it.connectionKey }
    val branches = (oldEdges.keys + newEdges.keys).mapNotNull { key ->
        val a = oldEdges[key]
        val b = newEdges[key]
        val edge = b ?: a!!
        val from = byKey[edge.fromVisualKey] ?: return@mapNotNull null
        val to = byKey[edge.toVisualKey] ?: return@mapNotNull null
        val topologyAlpha = when { a == null -> t; b == null -> 1f - t; else -> 1f }
        TreeTransitionBranch(edge, from.bounds, to.bounds, minOf(topologyAlpha, from.alpha, to.alpha))
    }
    return TreeTransitionFrame(nodes, branches)
}
