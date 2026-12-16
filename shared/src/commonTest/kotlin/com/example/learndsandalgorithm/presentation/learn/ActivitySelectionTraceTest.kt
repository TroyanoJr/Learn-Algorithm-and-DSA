package com.example.learndsandalgorithm.presentation.learn

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ActivitySelectionTraceTest {
    @Test
    fun equalFinishProcessesIntervalBeforeInstantsRegardlessOfInputOrder() {
        val instant = Activity("Instant", 4, 4)
        val interval = Activity("Interval", 1, 4)
        val next = Activity("Next", 4, 6)
        val anotherInstant = Activity("Another instant", 4, 4)
        val trace = ActivitySelectionTrace.createTrace(listOf(instant, next, interval, anotherInstant))
        assertEquals(listOf(interval, instant, anotherInstant, next), trace.last().selectedActivities)
        assertTrue(trace.last().selectedActivities.zipWithNext().all { (a, b) -> a.finish <= b.start })
        val scene = ActivitySelectionSceneBuilder.build(trace.last(), 460f, 320f)
        assertEquals(4, scene.items.count { it.id.startsWith("activity-label-") && it.label.endsWith("SELECTED") })
    }

    @Test
    fun invalidIntervalsAreRejectedAndEmptyInputTerminates() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            ActivitySelectionTrace.createTrace(listOf(Activity("Invalid", 5, 2)))
        }
        val terminal = ActivitySelectionTrace.createTrace(emptyList()).last()
        assertTrue(terminal.isTerminal)
        assertEquals(emptyList(), terminal.selectedActivities)
        assertEquals(null, terminal.lastFinish)
    }


    @Test
    fun createTraceSelectsCorrectMaxNonOverlappingActivities() {
        val steps = ActivitySelectionTrace.createTrace()
        assertTrue(steps.isNotEmpty())

        val lastStep = steps.last()
        assertTrue(lastStep.isTerminal)
        assertEquals(ActivitySelectionStatus.FINISHED, lastStep.status)
        val selectedNames = lastStep.selectedActivities.map { it.name }
        assertEquals(listOf("A", "D", "G", "J"), selectedNames)
        assertEquals(4, lastStep.selectedActivities.size)
        assertEquals(16, lastStep.lastFinish)
    }
}
