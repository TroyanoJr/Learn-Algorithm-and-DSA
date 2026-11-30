package com.example.learndsandalgorithm.presentation.learn

internal data class MatrixLayout(
    val matrix: Map<MatrixCell, Rect2D>,
    val storage: Map<Int, Rect2D>,
    val rows: Map<Int, Rect2D>,
    val columns: Map<Int, Rect2D>,
    val offsets: Map<Int, Rect2D>,
    val storageHeading: Rect2D,
    val contextLines: List<Rect2D>,
    val width: Float,
    val height: Float
)

internal object MultidimensionalArraySceneLayout {
    fun calculate(valueWidth: Float = 24f, valueHeight: Float = 18f, labelWidth: Float = 0f, indexWidth: Float = 8f, indexHeight: Float = 14f, contextWidth: Float = 100f, contextHeight: Float = 14f): MatrixLayout {
        val cellWidth = maxOf(42f, valueWidth + 16f)
        val cellHeight = maxOf(34f, valueHeight + 12f)
        val gap = 4f
        val matrixLeft = maxOf(24f, indexWidth + 10f)
        val matrixTop = maxOf(18f, indexHeight + 2f)
        val matrix = (0 until 2).flatMap { r -> (0 until 3).map { c ->
            MatrixCell(r, c) to Rect2D(matrixLeft + c * (cellWidth + gap), matrixTop + r * (cellHeight + gap), cellWidth, cellHeight)
        } }.toMap()
        val contextLeft = matrixLeft + 3 * cellWidth + 2 * gap + 6f
        val contextLines = (0 until 3).map { Rect2D(contextLeft, matrixTop + it * contextHeight, contextWidth, contextHeight) }
        val storageTop = maxOf(matrixTop + 2 * cellHeight + gap, contextLines.last().bottom) + maxOf(24f, indexHeight + 7f)
        val storage = (0 until 6).associateWith { i -> Rect2D(8f + i * (cellWidth + gap), storageTop, cellWidth, cellHeight) }
        val rows = (0 until 2).associateWith { r -> Rect2D(4f, matrix.getValue(MatrixCell(r, 0)).top + (cellHeight - indexHeight) / 2f, indexWidth, indexHeight) }
        val columns = (0 until 3).associateWith { c -> Rect2D(matrix.getValue(MatrixCell(0, c)).left + (cellWidth - indexWidth) / 2, matrixTop - indexHeight, indexWidth, indexHeight) }
        val offsets = storage.mapValues { (_, rect) -> Rect2D(rect.left + (cellWidth - indexWidth) / 2, rect.bottom + 2f, indexWidth, indexHeight) }
        return MatrixLayout(matrix, storage, rows, columns, offsets, Rect2D(8f, storageTop - indexHeight - 3f, labelWidth, indexHeight), contextLines, maxOf(16f + 6 * cellWidth + 5 * gap, labelWidth + 16f, contextLeft + contextWidth + 4f), storageTop + cellHeight + indexHeight + 4f)
    }
}
