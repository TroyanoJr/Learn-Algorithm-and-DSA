package com.example.learndsandalgorithm.presentation.learn

internal enum class MatrixScenario {
    ACCESS, ROW_TRAVERSAL, COLUMN_TRAVERSAL, UPDATE, ROW_MAJOR, COLUMN_MAJOR
}

internal data class MatrixCell(val row: Int, val column: Int)

internal data class MatrixStep(
    val values: List<List<Int>>,
    val active: MatrixCell?,
    val visited: List<MatrixCell>,
    val columnMajorStorage: Boolean,
    val explanation: String,
    val completed: Boolean = false,
    val operation: String = "Ready"
) {
    val rows get() = values.size
    val columns get() = values.first().size
    fun offset(cell: MatrixCell): Int = if (columnMajorStorage)
        cell.column * rows + cell.row else cell.row * columns + cell.column
    val storage: List<Int> get() = values.indices.flatMap { r ->
        values[r].indices.map { c -> MatrixCell(r, c) }
    }.sortedBy(::offset).map { values[it.row][it.column] }
}

internal object MultidimensionalArrayTrace {
    fun steps(scenario: MatrixScenario): List<MatrixStep> {
        val initial = listOf(listOf(10, 20, 30), listOf(40, 50, 60))
        val columnStorage = scenario == MatrixScenario.COLUMN_MAJOR
        val rowOrder = (0 until 2).flatMap { r -> (0 until 3).map { c -> MatrixCell(r, c) } }
        val columnOrder = (0 until 3).flatMap { c -> (0 until 2).map { r -> MatrixCell(r, c) } }
        val order = when (scenario) {
            MatrixScenario.ACCESS, MatrixScenario.UPDATE -> listOf(MatrixCell(1, 2))
            MatrixScenario.COLUMN_TRAVERSAL, MatrixScenario.COLUMN_MAJOR -> columnOrder
            else -> rowOrder
        }
        val steps = mutableListOf(MatrixStep(initial, null, emptyList(), columnStorage, "Start with a 2 × 3 matrix."))
        order.forEachIndexed { index, cell ->
            val offset = if (columnStorage) cell.column * 2 + cell.row else cell.row * 3 + cell.column
            val message = when (scenario) {
                MatrixScenario.UPDATE -> "Select [1][2]: original value 60, row-major offset 5."
                MatrixScenario.ACCESS -> "Access [1][2]: value 60, row-major offset 5."
                else -> "[${cell.row}][${cell.column}] = ${initial[cell.row][cell.column]}; " +
                    (if (columnStorage) "${cell.column} × 2 + ${cell.row}" else "${cell.row} × 3 + ${cell.column}") + " = offset $offset."
            }
            val operation = when (scenario) {
                MatrixScenario.ACCESS -> "Access A[1][2] → 60"
                MatrixScenario.UPDATE -> "Select A[1][2] → 60"
                MatrixScenario.ROW_TRAVERSAL, MatrixScenario.COLUMN_TRAVERSAL -> "Visit A[${cell.row}][${cell.column}]"
                else -> "Calculate offset → $offset"
            }
            steps += MatrixStep(initial, cell, order.take(index + 1), columnStorage, message, operation = operation)
        }
        val finalValues = if (scenario == MatrixScenario.UPDATE) listOf(initial[0], listOf(40, 50, 65)) else initial
        val conclusion = when (scenario) {
            MatrixScenario.ACCESS -> "Access complete: A[1][2] = 60 at row-major offset 5."
            MatrixScenario.UPDATE -> "Updated [1][2] from 60 to 65."
            MatrixScenario.ROW_TRAVERSAL -> "Row traversal: 10, 20, 30, 40, 50, 60."
            MatrixScenario.COLUMN_TRAVERSAL -> "Column traversal: 10, 40, 20, 50, 30, 60. Row-major storage is unchanged."
            MatrixScenario.ROW_MAJOR -> "Row-major storage: 10, 20, 30, 40, 50, 60."
            MatrixScenario.COLUMN_MAJOR -> "Column-major storage: 10, 40, 20, 50, 30, 60."
        }
        steps += MatrixStep(finalValues, if (scenario == MatrixScenario.UPDATE) order.last() else null,
            order, columnStorage, conclusion, true, if (scenario == MatrixScenario.UPDATE) "Update A[1][2]: 60 → 65" else if (scenario == MatrixScenario.ACCESS) "Access complete → 60" else "Traversal complete")
        return steps
    }
}
