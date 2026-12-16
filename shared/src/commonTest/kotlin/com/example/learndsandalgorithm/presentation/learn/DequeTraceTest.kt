package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DequeTraceTest {
    @Test fun unifiedSelectorRetainsEveryScenarioExactlyOnce() {
        val options = dequeScenarioGroups.flatMap { it.second }
        assertEquals(DequeScenario.entries.size, options.size)
        assertEquals(DequeScenario.entries.toSet(), options.toSet())
        assertEquals(DequeScenario.entries.size, dequeScenarioNames.size)
        assertTrue(dequeScenarioNames.all { it.isNotBlank() })
    }
    @Test fun operationsAndPeek() {
        val steps = DequeTrace.generate(listOf(DequeOperation.InsertFront("A"), DequeOperation.InsertRear("B"), DequeOperation.PeekFront, DequeOperation.PeekRear, DequeOperation.RemoveFront, DequeOperation.RemoveRear), 5)
        assertEquals(listOf("A", "B"), steps.first { it.operation == "Peek front" && it.result != null }.logical.map { it.value })
        assertEquals("A", steps.first { it.operation == "Peek front" && it.result != null }.result)
        assertEquals("B", steps.first { it.operation == "Peek rear" && it.result != null }.result)
        assertEquals("A", steps.first { it.operation == "Remove front" && it.result != null }.result)
        assertEquals("B", steps.first { it.operation == "Remove rear" && it.result != null }.result)
        assertNull(steps.last().rearIndex)
        assertEquals(0, steps.last().size)
    }
    @Test fun capacityOneAndRejectedOperations() {
        val steps = DequeTrace.generate(listOf(DequeOperation.RemoveFront, DequeOperation.InsertRear("A"), DequeOperation.InsertFront("B"), DequeOperation.InsertRear("C"), DequeOperation.RemoveRear, DequeOperation.PeekRear), 1)
        steps.forEachIndexed { i, step -> if (step.rejected) {
            assertEquals(steps[i - 1].slots, step.slots)
            assertEquals(steps[i - 1].frontIndex, step.frontIndex)
            assertEquals(steps[i - 1].size, step.size)
        } }
        val full = steps.first { it.size == 1 }
        assertEquals(full.frontIndex, full.nextRearIndex)
        assertEquals(0, full.rearIndex)
        assertTrue(steps.last().size == 0 && steps.last().rearIndex == null)
    }
    @Test fun wrapAndDuplicateIdentity() {
        val steps = DequeTrace.generate(listOf(DequeOperation.InsertFront("A"), DequeOperation.InsertRear("A"), DequeOperation.RemoveFront, DequeOperation.InsertRear("B")), 5)
        val pair = steps.first { it.size == 2 }
        assertEquals(4, pair.frontIndex)
        assertEquals(0, pair.rearIndex)
        assertNotEquals(pair.logical[0].id, pair.logical[1].id)
        assertEquals(listOf("A", "B"), steps.last().logical.map { it.value })
    }
    @Test fun everyScenarioMaintainsPhysicalAndLogicalInvariants() {
        DequeScenario.entries.forEach { scenario ->
            val steps = DequeTrace.stepsFor(scenario)
            assertTrue(steps.last().completed)
            steps.forEach { step ->
                assertEquals(step.size, step.slots.count { it != null })
                assertEquals((step.frontIndex + step.size) % step.capacity, step.nextRearIndex)
                assertEquals(if (step.size == 0) null else (step.frontIndex + step.size - 1) % step.capacity, step.rearIndex)
                assertEquals(step.logical.map { it.id }.toSet(), step.slots.filterNotNull().map { it.id }.toSet())
            }
            steps.zipWithNext().forEach { (before, after) ->
                if (after.rejected || (after.operation.startsWith("Peek") && after.result != null)) {
                    assertEquals(before.slots, after.slots)
                    assertEquals(before.frontIndex, after.frontIndex)
                    assertEquals(before.size, after.size)
                }
            }
        }
    }
    @Test fun wrapAndBothEndsRejectAtLimits() {
        val front = DequeTrace.stepsFor(DequeScenario.FRONT_WRAP)
        assertEquals(0, front.first { it.size == 1 }.frontIndex)
        assertEquals(4, front.last().frontIndex)
        assertEquals(listOf("C", "A", "B"), front.last().logical.map { it.value })
        assertEquals(listOf("A", "B", null, null, "C"), front.last().slots.map { it?.value })
        val rear = DequeTrace.stepsFor(DequeScenario.REAR_WRAP)
        assertTrue(rear.any { it.operation == "Insert rear F" && it.size == 4 && it.rearIndex == 0 })
        val empty = DequeTrace.stepsFor(DequeScenario.EMPTY).filter { it.rejected }
        assertEquals(listOf("Remove front", "Remove rear", "Peek front", "Peek rear"), empty.map { it.operation })
        assertEquals(listOf(DequeRejection.UNDERFLOW, DequeRejection.UNDERFLOW, DequeRejection.EMPTY_ACCESS, DequeRejection.EMPTY_ACCESS), empty.map { it.rejection })
        val full = DequeTrace.stepsFor(DequeScenario.FULL).filter { it.rejected }
        assertEquals(listOf("Insert front F", "Insert rear G"), full.map { it.operation })
        assertTrue(full.all { it.size == 5 && it.frontIndex == it.nextRearIndex && it.rearIndex != null })
    }
}
