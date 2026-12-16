package com.example.learndsandalgorithm.presentation.learn

internal data class DequeLayout(
    val physical: Map<Int, Rect2D>, val logical: Map<Int, Rect2D>,
    val indices: Map<Int, Rect2D>, val markers: Map<Int, Rect2D>,
    val physicalHeading: Rect2D, val logicalHeading: Rect2D, val nextRearLabel: Rect2D,
    val width: Float, val height: Float
)

internal fun dequeLogicalTargets(scene: VisualizationScene, layout: DequeLayout): Map<String, Rect2D> =
    scene.subScenes.firstOrNull { it.subPaneId == "logical" }?.entities.orEmpty().mapNotNull { entity ->
        val index = entity.slotKey.substringAfterLast(':').toIntOrNull() ?: return@mapNotNull null
        layout.logical[index]?.let { entity.elementId to it }
    }.toMap()
internal object DequeSceneLayout {
    fun calculate(capacity: Int, valueWidth: Float = 24f, valueHeight: Float = 18f, labelWidth: Float = 0f, labelHeight: Float = 14f, markerHeight: Float = 12f): DequeLayout {
        require(capacity > 0)
        val width = maxOf(48f, valueWidth + 16f)
        val height = maxOf(38f, valueHeight + 12f)
        val physicalTop = labelHeight + 4f
        val physical = (0 until capacity).associateWith { Rect2D(8f + it * (width + 4f), physicalTop, width, height) }
        val indices = physical.mapValues { (_, rect) -> Rect2D(rect.left, rect.bottom + 2f, width, labelHeight) }
        val markers = physical.mapValues { (_, rect) -> Rect2D(rect.left, rect.bottom + 2f + labelHeight, width, markerHeight) }
        val logicalTop = physicalTop + height + maxOf(35f, 4f + labelHeight + markerHeight) + labelHeight + 2f
        val logical = (0 until capacity).associateWith { Rect2D(8f + it * (width + 4f), logicalTop, width, height) }
        return DequeLayout(physical, logical, indices, markers, Rect2D(8f, 1f, labelWidth, labelHeight),
            Rect2D(8f, logicalTop - labelHeight - 2f, labelWidth, labelHeight), Rect2D(8f, logicalTop + height + 2f, labelWidth, labelHeight),
            maxOf(16f + capacity * width + (capacity - 1) * 4f, labelWidth + 16f), logicalTop + height + labelHeight + 4f)
    }
}
