package com.example.learndsandalgorithm.presentation.learn

internal data class MatrixSceneFrame(val scene: VisualizationScene, val step: MatrixStep)

internal object MultidimensionalArraySceneBuilder {
    fun build(steps: List<MatrixStep>): List<MatrixSceneFrame> = steps.mapIndexed { index, step ->
        val cells = step.values.indices.flatMap { row ->
            step.values[row].indices.map { column -> MatrixCell(row, column) }
        }
        fun entity(cell: MatrixCell, pane: String): VisualEntity {
            val id = "matrix:${cell.row}:${cell.column}"
            return VisualEntity(
                visualKey = "$pane:$id", elementId = id,
                dataValue = step.values[cell.row][cell.column].toString(),
                slotKey = if (pane == "matrix") "$pane:${cell.row}:${cell.column}" else "$pane:${step.offset(cell)}",
                visualState = when (cell) {
                    step.active -> EntityVisualState.ACTIVE
                    in step.visited -> EntityVisualState.VISITED
                    else -> EntityVisualState.DEFAULT
                }
            )
        }
        MatrixSceneFrame(
            VisualizationScene(index, "matrix_step_$index", listOf(
                StructureSubScene("matrix", StructureType.ARRAY, entities = cells.map { entity(it, "matrix") }),
                StructureSubScene("storage", StructureType.ARRAY, entities = cells.sortedBy(step::offset).map { entity(it, "storage") })
            ), step.explanation), step
        )
    }
}
