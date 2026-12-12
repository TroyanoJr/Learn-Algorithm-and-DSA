package com.example.learndsandalgorithm

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import com.example.learndsandalgorithm.core.advertising.AdvertisingLifecycleBoundaries
import java.lang.ref.WeakReference

internal enum class LifecycleChange { FOREGROUND, BACKGROUND, UNCHANGED, LOST }

/** Weak keys avoid retaining destroyed Activities; all calls are made on the main thread. */
internal class StartedActivitySet<T : Any> {
    private val active = mutableListOf<WeakReference<T>>()
    private val seen = mutableListOf<WeakReference<T>>()
    private var lost = false
    private fun unreliable(): Boolean {
        if (active.any { it.get() == null }) lost = true
        seen.removeAll { it.get() == null }
        return lost
    }
    fun started(activity: T): LifecycleChange {
        if (unreliable()) return LifecycleChange.LOST
        val wasEmpty = active.isEmpty()
        if (seen.none { it.get() === activity }) seen.add(WeakReference(activity))
        if (active.any { it.get() === activity }) return LifecycleChange.UNCHANGED
        active.add(WeakReference(activity))
        return if (wasEmpty) LifecycleChange.FOREGROUND else LifecycleChange.UNCHANGED
    }
    fun stopped(activity: T): LifecycleChange {
        if (unreliable()) return LifecycleChange.LOST
        if (!active.removeAll { it.get() === activity }) return if (seen.any { it.get() === activity }) LifecycleChange.UNCHANGED else LifecycleChange.LOST
        return if (active.isEmpty()) LifecycleChange.BACKGROUND else LifecycleChange.UNCHANGED
    }
    fun destroyed(activity: T): LifecycleChange {
        if (unreliable()) return LifecycleChange.LOST
        val wasActive = active.removeAll { it.get() === activity }
        seen.removeAll { it.get() === activity }
        if (wasActive) lost = true
        return if (wasActive) LifecycleChange.LOST else LifecycleChange.UNCHANGED
    }
}

/** Install once before using an advertising process. It never stores an Activity strongly. */
internal class AndroidAdvertisingLifecycle private constructor(
    private val boundaries: AdvertisingLifecycleBoundaries,
    private val onBackground: () -> Unit
) : Application.ActivityLifecycleCallbacks {
    private val activities = StartedActivitySet<Activity>()
    private fun report(change: LifecycleChange) {
        when (change) {
            LifecycleChange.FOREGROUND -> boundaries.foregroundChanged(true)
            LifecycleChange.BACKGROUND -> { boundaries.foregroundChanged(false); onBackground() }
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
        private var installed: AndroidAdvertisingLifecycle? = null
        fun install(application: Application, boundaries: AdvertisingLifecycleBoundaries,
            current: ComponentActivity, onBackground: () -> Unit = {}): Boolean {
            check(Looper.myLooper() == Looper.getMainLooper()) { "Lifecycle must be installed on the main thread" }
            val prior = installed
            if (prior != null) {
                if (prior.boundaries === boundaries) return true
                boundaries.observationLost()
                return false
            }
            val observer = AndroidAdvertisingLifecycle(boundaries, onBackground)
            installed = observer
            try { application.registerActivityLifecycleCallbacks(observer) }
            catch (_: Exception) { boundaries.observationLost(); return false }
            if (current.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) observer.onActivityStarted(current)
            else boundaries.foregroundChanged(false)
            return true
        }
    }
}
