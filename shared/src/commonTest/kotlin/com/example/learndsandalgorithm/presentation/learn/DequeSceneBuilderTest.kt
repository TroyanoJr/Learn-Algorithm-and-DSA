package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals

class DequeSceneBuilderTest {
    @Test fun activeOccurrencesAgreeAcrossViews() {
        DequeScenario.entries.forEach { scenario ->
            DequeSceneBuilder.build(DequeTrace.stepsFor(scenario)).forEach { scene ->
                val physical = scene.subScenes[0].entities.filter { it.visualState == EntityVisualState.ACTIVE }.map { it.elementId }
                val logical = scene.subScenes[1].entities.filter { it.visualState == EntityVisualState.ACTIVE }.map { it.elementId }
                assertEquals(physical, logical)
            }
        }
    }
    @Test fun physicalAndLogicalScenesMatchTrace() {
        DequeScenario.entries.forEach { scenario ->
            val steps = DequeTrace.stepsFor(scenario)
            DequeSceneBuilder.build(steps).zip(steps).forEach { (scene, step) ->
                assertEquals(step.logical.map { it.id }, scene.subScenes[1].entities.map { it.elementId })
                assertEquals(step.slots.filterNotNull().map { it.id }.toSet(), scene.subScenes[0].entities.map { it.elementId }.toSet())
            }
        }
    }
    @Test fun duplicateOccurrencesRemainDistinctAcrossPeekAndRemoval() {
        val steps = DequeTrace.generate(listOf(DequeOperation.InsertRear("A"), DequeOperation.InsertRear("A"), DequeOperation.PeekRear, DequeOperation.RemoveFront), 5)
        val scenes = DequeSceneBuilder.build(steps)
        val full = scenes[steps.indexOfFirst { it.size == 2 }].subScenes[1].entities
        val peek = scenes[steps.indexOfFirst { it.operation == "Peek rear" && it.result != null }].subScenes[1].entities
        val remaining = scenes.last().subScenes[1].entities
        assertEquals(2, full.map { it.elementId }.distinct().size)
        assertEquals(full.map { it.elementId }, peek.map { it.elementId })
        assertEquals(full.last().elementId, remaining.single().elementId)
    }
}
