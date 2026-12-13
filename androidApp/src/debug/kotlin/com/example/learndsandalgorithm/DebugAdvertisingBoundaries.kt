package com.example.learndsandalgorithm

import android.app.Activity
import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import com.example.learndsandalgorithm.core.advertising.AdvertisingLifecycleBoundaries
import com.example.learndsandalgorithm.core.advertising.FullscreenBoundaryObserver

/** The gate has one observer. Forward the same ownership facts to both policy graphs. */
internal class DebugFullscreenBoundaryFanout(
    private val first: FullscreenBoundaryObserver,
    private val second: FullscreenBoundaryObserver
) : FullscreenBoundaryObserver {
    override fun changed(occupied: Boolean) {
        try { first.changed(occupied); second.changed(occupied) }
        catch (_: Exception) { observationLost() }
    }
    override fun observationLost() {
        try { first.observationLost() } finally { second.observationLost() }
    }
}

/** Stable process observer that can hand current real observations to a fresh isolated graph. */
internal class DebugPolicyBoundaryRelay(initial: AdvertisingLifecycleBoundaries) : FullscreenBoundaryObserver {
    private var target = initial
    private var foreground: Boolean? = null
    private var fullscreen: Boolean? = null
    private var lost = false

    @Synchronized fun foregroundChanged(value: Boolean) {
        if (lost) return
        foreground = value
        target.foregroundChanged(value)
    }
    @Synchronized override fun changed(occupied: Boolean) {
        if (lost) return
        fullscreen = occupied
        target.changed(occupied)
    }
    @Synchronized override fun observationLost() {
        if (lost) return
        lost = true
        target.observationLost()
    }
    /** The replacement starts paused. A missing or lost observation never authorizes a reset. */
    @Synchronized fun replace(next: AdvertisingLifecycleBoundaries): Boolean {
        val currentForeground = foreground ?: return false
        val currentFullscreen = fullscreen ?: return false
        if (lost || !target.observationIsReliable()) return false
        next.changed(currentFullscreen)
        next.foregroundChanged(currentForeground)
        if (!next.observationIsReliable()) return false
        target = next
        return true
    }
}

/** A separate listener observes real Activity transitions; it never simulates a host. */
internal class DebugIsolatedAdvertisingLifecycle private constructor(
    private val boundaries: DebugPolicyBoundaryRelay
) : Application.ActivityLifecycleCallbacks {
    private val activities = StartedActivitySet<Activity>()
    private fun report(change: LifecycleChange) {
        when (change) {
            LifecycleChange.FOREGROUND -> boundaries.foregroundChanged(true)
            LifecycleChange.BACKGROUND -> boundaries.foregroundChanged(false)
            LifecycleChange.LOST -> boundaries.observationLost()
            LifecycleChange.UNCHANGED -> Unit
        }
    }
    override fun onActivityStarted(activity: Activity) = report(activities.started(activity))
    override fun onActivityStopped(activity: Activity) = report(activities.stopped(activity))
    override fun onActivityDestroyed(activity: Activity) = report(activities.destroyed(activity))
    override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit

    companion object {
        fun install(application: Application, boundaries: DebugPolicyBoundaryRelay, current: ComponentActivity): Boolean {
            val observer = DebugIsolatedAdvertisingLifecycle(boundaries)
            try { application.registerActivityLifecycleCallbacks(observer) }
            catch (_: Exception) { boundaries.observationLost(); return false }
            if (current.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) observer.onActivityStarted(current)
            else boundaries.foregroundChanged(false)
            return true
        }
    }
}
