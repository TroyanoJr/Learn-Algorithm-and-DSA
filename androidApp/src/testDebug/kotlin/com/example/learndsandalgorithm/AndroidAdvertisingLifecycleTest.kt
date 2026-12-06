package com.example.learndsandalgorithm

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidAdvertisingLifecycleTest {
    @Test fun overlappingRecreationAndDuplicateNotificationsAreIdempotent(): Unit {
        val activities = StartedActivitySet<Any>()
        val old = Any(); val replacement = Any()
        assertEquals(LifecycleChange.FOREGROUND, activities.started(old))
        assertEquals(LifecycleChange.UNCHANGED, activities.started(old))
        assertEquals(LifecycleChange.UNCHANGED, activities.started(replacement))
        assertEquals(LifecycleChange.UNCHANGED, activities.stopped(old))
        assertEquals(LifecycleChange.UNCHANGED, activities.stopped(old))
        assertEquals(LifecycleChange.UNCHANGED, activities.destroyed(old))
        assertEquals(LifecycleChange.BACKGROUND, activities.stopped(replacement))
        assertEquals(LifecycleChange.FOREGROUND, activities.started(replacement))
    }

    @Test fun missingStartOrStopFailsClosed(): Unit {
        val missingStart = StartedActivitySet<Any>()
        assertEquals(LifecycleChange.LOST, missingStart.stopped(Any()))
        val missingStop = StartedActivitySet<Any>()
        val activity = Any()
        assertEquals(LifecycleChange.FOREGROUND, missingStop.started(activity))
        assertEquals(LifecycleChange.LOST, missingStop.destroyed(activity))
        assertEquals(LifecycleChange.LOST, missingStop.started(Any()))
    }

    @Test fun distinctButEqualObjectsRemainDistinctOwners(): Unit {
        data class Token(val value: Int)
        val activities = StartedActivitySet<Token>()
        val first = Token(1); val second = Token(1)
        assertEquals(LifecycleChange.FOREGROUND, activities.started(first))
        assertEquals(LifecycleChange.UNCHANGED, activities.started(second))
        assertEquals(LifecycleChange.UNCHANGED, activities.stopped(first))
        assertEquals(LifecycleChange.BACKGROUND, activities.stopped(second))
    }
}
