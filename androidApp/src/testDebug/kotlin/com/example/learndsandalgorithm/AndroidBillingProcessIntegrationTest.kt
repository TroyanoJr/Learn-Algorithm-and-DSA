package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.BillingAvailability
import com.example.learndsandalgorithm.core.billing.BillingConnectionManager
import com.example.learndsandalgorithm.core.billing.BillingConnectionResult
import com.example.learndsandalgorithm.core.billing.BillingConnectionSnapshot
import com.example.learndsandalgorithm.core.billing.BillingConnectionState
import com.example.learndsandalgorithm.core.billing.ReactiveBillingEntitlementSource
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.CoroutineContext
import java.util.ArrayDeque

class AndroidBillingProcessIntegrationTest {
    @Test
    fun processGraphIsReusedAcrossHostRecreation(): Unit {
        var creations = 0
        val manager = FakeManager()
        val source = ReactiveBillingEntitlementSource()
        val graph = AndroidBillingGraph(manager, source)
        val owner = BillingGraphOwner { creations++; graph }

        val firstHostGraph = owner.get()
        val recreatedHostGraph = owner.get()

        assertSame(firstHostGraph, recreatedHostGraph)
        assertSame(manager, recreatedHostGraph.connectionManager)
        assertSame(source, recreatedHostGraph.entitlementSource)
        assertEquals(1, creations)
        assertEquals(CommercialEntitlement.UNKNOWN, source.state.value)
    }

    @Test
    fun lifecycleConnectsOncePerForegroundAndDebouncesHostRecreation(): Unit = runBlocking {
        val manager = FakeManager()
        val dispatcher = QueuedDispatcher()
        val scheduler = ManualScheduler()
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val lifecycle = BillingForegroundConnectionLifecycle(
            scope = scope,
            dispatcher = dispatcher,
            timeoutScheduler = scheduler,
            dispatchForeground = { task -> dispatcher.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable(task)) },
            connect = { manager.connect() }
        )

        lifecycle.hostStarted()
        assertEquals(0, manager.connectCalls)
        dispatcher.runCurrent()
        assertEquals(1, manager.connectCalls)

        lifecycle.hostStopped()
        lifecycle.hostStarted()
        scheduler.fireAt(0)
        assertEquals(1, manager.connectCalls)

        lifecycle.hostStopped()
        scheduler.fireNext()
        lifecycle.hostStarted()
        dispatcher.runCurrent()
        assertEquals(2, manager.connectCalls)
    }

    @Test
    fun staleBackgroundCallbacksCannotAffectNewerTransitionsOrHandles(): Unit = runBlocking {
        val manager = FakeManager()
        val dispatcher = QueuedDispatcher()
        val scheduler = ManualScheduler()
        val lifecycle = BillingForegroundConnectionLifecycle(
            scope = CoroutineScope(SupervisorJob() + dispatcher),
            dispatcher = dispatcher,
            timeoutScheduler = scheduler,
            dispatchForeground = { task -> dispatcher.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable(task)) },
            connect = { manager.connect() }
        )

        lifecycle.hostStarted()
        dispatcher.runCurrent()
        lifecycle.hostStopped() // transition 0
        lifecycle.hostStarted() // invalidates transition 0
        lifecycle.hostStopped() // transition 1
        scheduler.fireAt(0) // cancelled callback must not clear transition 1
        lifecycle.hostStarted() // must still invalidate transition 1
        assertTrue(scheduler.wasCancelled(1))
        scheduler.fireAt(1) // obsolete callback must not mark this host background

        lifecycle.hostStopped() // proves foreground state survived the obsolete callback
        assertEquals(3, scheduler.size())
        scheduler.fireAt(2)
        lifecycle.hostStarted()
        dispatcher.runCurrent()

        assertEquals(2, manager.connectCalls)
    }

    @Test
    fun synchronousBackgroundCallbackAndForegroundDispatchAreSafe(): Unit = runBlocking {
        val manager = FakeManager()
        val dispatcher = QueuedDispatcher()
        val scheduler = ManualScheduler()
        val lifecycle = BillingForegroundConnectionLifecycle(
            scope = CoroutineScope(SupervisorJob() + dispatcher),
            dispatcher = dispatcher,
            timeoutScheduler = scheduler,
            dispatchForeground = { task -> dispatcher.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable(task)) },
            connect = { manager.connect() }
        )

        lifecycle.hostStarted()
        assertEquals(0, manager.connectCalls)
        dispatcher.runCurrent()
        assertEquals(1, manager.connectCalls)

        scheduler.synchronousNext = true
        lifecycle.hostStopped()
        lifecycle.hostStarted()
        assertEquals(1, manager.connectCalls)
        dispatcher.runCurrent()
        assertEquals(2, manager.connectCalls)
    }

    @Test
    fun lifecycleSchedulingCancellationPropagatesAfterStateIsSettled(): Unit = runBlocking {
        val manager = FakeManager()
        val dispatcher = QueuedDispatcher()
        val scheduler = ManualScheduler()
        val lifecycle = BillingForegroundConnectionLifecycle(
            scope = CoroutineScope(SupervisorJob() + dispatcher),
            dispatcher = dispatcher,
            timeoutScheduler = scheduler,
            dispatchForeground = { task -> dispatcher.dispatch(kotlin.coroutines.EmptyCoroutineContext, Runnable(task)) },
            connect = { manager.connect() }
        )
        lifecycle.hostStarted()
        dispatcher.runCurrent()
        scheduler.schedulingFailure = CancellationException("background scheduling cancelled")

        var propagated = false
        try {
            lifecycle.hostStopped()
        } catch (_: CancellationException) {
            propagated = true
        }
        assertTrue(propagated)

        scheduler.schedulingFailure = null
        lifecycle.hostStarted()
        dispatcher.runCurrent()
        assertEquals(2, manager.connectCalls)

        lifecycle.hostStopped()
        scheduler.cancellationFailure = CancellationException("background cancellation failed")
        propagated = false
        try {
            lifecycle.hostStarted()
        } catch (_: CancellationException) {
            propagated = true
        }
        assertTrue(propagated)
        assertEquals(2, manager.connectCalls)
    }

    @Test
    fun simulatedPremiumRemainsSeparateFromRealBillingEntitlement(): Unit = runBlocking {
        val manager = FakeManager()
        val owner = BillingGraphOwner {
            AndroidBillingGraph(manager, ReactiveBillingEntitlementSource())
        }
        val realGraph = owner.get()
        val simulatedEnvironment = MonetizationDebugEnvironment(ContentRepositoryImpl())
        simulatedEnvironment.premium.enabled = true

        assertTrue(simulatedEnvironment.premium.hasVerifiedLifetimePremium())
        assertEquals(CommercialEntitlement.UNKNOWN, realGraph.entitlementSource.state.value)
        assertEquals(0, manager.connectCalls)
    }

    private class FakeManager : BillingConnectionManager {
        private val mutableSnapshot = MutableStateFlow(
            BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null)
        )
        override val snapshot: StateFlow<BillingConnectionSnapshot> = mutableSnapshot.asStateFlow()
        var connectCalls = 0

        override suspend fun connect(): BillingConnectionResult {
            connectCalls++
            return BillingConnectionResult.FAILED
        }

        override suspend fun disconnect() = Unit
    }

    private class ManualScheduler : BillingTimeoutScheduler {
        private data class Task(val action: () -> Unit, var cancelled: Boolean = false)
        private val tasks = mutableListOf<Task>()
        var synchronousNext = false
        var schedulingFailure: Exception? = null
        var cancellationFailure: Exception? = null

        override fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation {
            schedulingFailure?.let { throw it }
            val task = Task(action)
            tasks.add(task)
            if (synchronousNext) {
                synchronousNext = false
                action()
            }
            return BillingTimeoutCancellation {
                task.cancelled = true
                cancellationFailure?.let { throw it }
            }
        }

        fun fireNext() {
            val task = tasks.firstOrNull { !it.cancelled } ?: error("No active scheduled task")
            task.cancelled = true
            task.action()
        }

        fun fireNextIncludingCancelled() {
            val task = tasks.firstOrNull() ?: error("No scheduled task")
            task.action()
        }

        fun fireAt(index: Int) {
            tasks[index].action()
        }

        fun wasCancelled(index: Int): Boolean = tasks[index].cancelled

        fun size(): Int = tasks.size
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()

        override fun isDispatchNeeded(context: CoroutineContext): Boolean = true

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun runCurrent() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }
}
