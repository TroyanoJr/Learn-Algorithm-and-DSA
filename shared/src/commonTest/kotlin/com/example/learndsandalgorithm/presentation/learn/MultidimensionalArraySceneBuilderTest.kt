package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals

class MultidimensionalArraySceneBuilderTest {
    @Test fun visualStatesMatchBetweenMatrixAndStorage() {
        MatrixScenario.entries.forEach { scenario ->
            MultidimensionalArraySceneBuilder.build(MultidimensionalArrayTrace.steps(scenario)).forEach { frame ->
                val matrix = frame.scene.subScenes[0].entities.associate { it.elementId to it.visualState }
                val storage = frame.scene.subScenes[1].entities.associate { it.elementId to it.visualState }
                assertEquals(matrix, storage)
            }
        }
    }
    @Test fun identitiesAndValuesMatchAcrossRepresentations() {
        MatrixScenario.entries.forEach { scenario ->
            MultidimensionalArraySceneBuilder.build(MultidimensionalArrayTrace.steps(scenario)).forEach { frame ->
                val matrix = frame.scene.subScenes[0].entities.associateBy { it.elementId }
                val storage = frame.scene.subScenes[1].entities.associateBy { it.elementId }
                assertEquals(matrix.keys, storage.keys)
                matrix.forEach { (id, item) -> assertEquals(item.dataValue, storage.getValue(id).dataValue) }
            }
        }
    }
    @Test fun everyMappedCellKeepsIdentityAndOffsetAcrossSteps() {
        MatrixScenario.entries.forEach { scenario ->
            val frames = MultidimensionalArraySceneBuilder.build(MultidimensionalArrayTrace.steps(scenario))
            val ids = frames.first().scene.subScenes.first().entities.map { it.elementId }
            frames.forEach { frame ->
                assertEquals(ids, frame.scene.subScenes.first().entities.map { it.elementId })
                frame.step.values.indices.forEach { row -> frame.step.values[row].indices.forEach { column ->
                    val cell = MatrixCell(row, column)
                    val entity = frame.scene.subScenes[1].entities.first { it.elementId == "matrix:$row:$column" }
                    assertEquals("storage:${frame.step.offset(cell)}", entity.slotKey)
                    assertEquals(frame.step.values[row][column].toString(), entity.dataValue)
                } }
            }
        }
    }
}
