package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MultidimensionalArrayTraceTest {
    @Test fun everyScenarioPreservesBothExplanationAndCurrentOperation() {
        MatrixScenario.entries.forEach { scenario ->
            val steps = MultidimensionalArrayTrace.steps(scenario)
            assertTrue(steps.isNotEmpty())
            assertTrue(steps.all { it.explanation.isNotBlank() && it.operation.isNotBlank() })
            assertTrue(steps.last().completed)
        }
    }

    @Test fun traversalAndOffsets() {
        val row = MultidimensionalArrayTrace.steps(MatrixScenario.ROW_TRAVERSAL).last()
        val column = MultidimensionalArrayTrace.steps(MatrixScenario.COLUMN_TRAVERSAL).last()
        assertEquals(2, row.rows)
        assertEquals(3, row.columns)
        assertEquals(6, row.visited.toSet().size)
        assertEquals(listOf(10, 20, 30, 40, 50, 60), row.visited.map { row.values[it.row][it.column] })
        assertEquals(listOf(10, 40, 20, 50, 30, 60), column.visited.map { column.values[it.row][it.column] })
        assertEquals(1, row.offset(MatrixCell(0, 1)))
        val storage = MultidimensionalArrayTrace.steps(MatrixScenario.COLUMN_MAJOR).last()
        assertEquals(2, storage.offset(MatrixCell(0, 1)))
        assertEquals(listOf(10, 40, 20, 50, 30, 60), storage.storage)
        assertTrue(row.completed)
        val access = MultidimensionalArrayTrace.steps(MatrixScenario.ACCESS)
        assertEquals(MatrixCell(1, 2), access[1].active)
        assertEquals(60, access[1].values[1][2])
        assertEquals(5, access[1].offset(access[1].active!!))
        assertEquals(listOf(10, 20, 30, 40, 50, 60), column.storage)
    }

    @Test fun updateOccursAfterSelection() {
        val steps = MultidimensionalArrayTrace.steps(MatrixScenario.UPDATE)
        assertEquals(60, steps[steps.lastIndex - 1].values[1][2])
        assertEquals(65, steps.last().values[1][2])
        assertEquals(listOf(10, 20, 30, 40, 50, 65), steps.last().storage)
        assertEquals(40, steps.last().values[1][0])
        assertEquals(steps.first().values.flatten().take(5), steps.last().values.flatten().take(5))
        assertEquals(MatrixCell(1, 2), steps.last().active)
        assertTrue(steps.last().completed)
    }
    @Test fun memoryMappingsVisitEveryCoordinateAndMatchStorage() {
        listOf(MatrixScenario.ROW_MAJOR, MatrixScenario.COLUMN_MAJOR).forEach { scenario ->
            val steps = MultidimensionalArrayTrace.steps(scenario)
            val visits = steps.drop(1).dropLast(1)
            assertEquals(6, visits.size)
            assertEquals(6, visits.mapNotNull { it.active }.toSet().size)
            visits.forEach { step ->
                val cell = step.active!!
                assertEquals(step.values[cell.row][cell.column], step.storage[step.offset(cell)])
            }
        }
    }
}
