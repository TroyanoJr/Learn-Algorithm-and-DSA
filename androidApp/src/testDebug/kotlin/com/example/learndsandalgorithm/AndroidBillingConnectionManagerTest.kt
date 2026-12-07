package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.BillingAvailability
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailure
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailureReason
import com.example.learndsandalgorithm.core.billing.BillingConnectionResult
import com.example.learndsandalgorithm.core.billing.BillingConnectionSnapshot
import com.example.learndsandalgorithm.core.billing.BillingConnectionState
import com.example.learndsandalgorithm.core.billing.EntitlementVerificationUnavailableException
import com.example.learndsandalgorithm.core.billing.ReactiveBillingEntitlementSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.coroutines.CoroutineContext
import java.util.ArrayDeque

class AndroidBillingConnectionManagerTest {
    @Test
    fun initialStateAndSuccessfulSetup(): Unit = runBlocking {
        val fixture = fixture()
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null), fixture.manager.snapshot.value)

        val pending = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.CONNECTING, BillingAvailability.UNKNOWN, null), fixture.manager.snapshot.value)
        val client = fixture.factory.clients.single()
        assertEquals(1, client.startCount)
        client.lastListener().setupFinished(null)

        assertEquals(BillingConnectionResult.CONNECTED, pending.await())
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null), fixture.manager.snapshot.value)
    }

    @Test
    fun failedSetupReportsFailureAndClosesClient(): Unit = runBlocking {
        val fixture = fixture()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val failure = BillingConnectionFailure(BillingConnectionFailureReason.PLAY_STORE_UNAVAILABLE, true)

        fixture.factory.clients.single().lastListener().setupFinished(failure)

        assertEquals(BillingConnectionResult.FAILED, pending.await())
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.FAILED, BillingAvailability.UNAVAILABLE, failure), fixture.manager.snapshot.value)
        assertEquals(1, fixture.factory.clients.single().endCount)
    }

    @Test
    fun alreadyConnectedDoesNotStartAnotherConnection(): Unit = runBlocking {
        val fixture = fixture()
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, first.await())

        assertEquals(BillingConnectionResult.ALREADY_CONNECTED, fixture.manager.connect())
        assertEquals(1, client.startCount)
        assertEquals(1, fixture.factory.clients.size)
    }

    @Test
    fun concurrentCallersShareOneSetupAttempt(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val fixture = fixture(dispatcher)
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        dispatcher.runCurrent()
        val client = fixture.factory.clients.single()
        assertEquals(1, client.startCount)

        client.lastListener().setupFinished(null)
        dispatcher.runCurrent()

        assertEquals(BillingConnectionResult.CONNECTED, first.await())
        assertEquals(BillingConnectionResult.CONNECTED, second.await())
    }

    @Test
    fun duplicateSetupCallbacksCannotChangeSettledState(): Unit = runBlocking {
        val fixture = fixture()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        val listener = client.lastListener()
        listener.setupFinished(null)
        listener.setupFinished(BillingConnectionFailure(BillingConnectionFailureReason.UNKNOWN, true))

        assertEquals(BillingConnectionResult.CONNECTED, pending.await())
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null), fixture.manager.snapshot.value)
        assertEquals(0, client.endCount)
    }

    @Test
    fun obsoleteSetupCallbackAfterDisconnectCannotChangeNewAttempt(): Unit = runBlocking {
        val fixture = fixture()
        val oldWaiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val oldClient = fixture.factory.clients.single()
        val oldListener = oldClient.lastListener()
        fixture.manager.disconnect()
        assertEquals(BillingConnectionResult.UNAVAILABLE, oldWaiter.await())
        assertEquals(1, oldClient.endCount)

        val currentWaiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val newClient = fixture.factory.clients.last()
        oldListener.setupFinished(null)
        assertEquals(BillingConnectionState.CONNECTING, fixture.manager.snapshot.value.state)
        assertFalse(currentWaiter.isCompleted)

        newClient.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, currentWaiter.await())
    }

    @Test
    fun serviceDisconnectionAllowsCallerTriggeredReconnection(): Unit = runBlocking {
        val fixture = fixture()
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        val firstListener = client.lastListener()
        firstListener.setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, first.await())

        firstListener.serviceDisconnected()
        assertEquals(BillingConnectionSnapshot(
            BillingConnectionState.DISCONNECTED,
            BillingAvailability.UNAVAILABLE,
            BillingConnectionFailure(BillingConnectionFailureReason.SERVICE_DISCONNECTED, true)
        ), fixture.manager.snapshot.value)

        val retry = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        assertSame(client, fixture.factory.clients.single())
        assertEquals(2, client.startCount)
        firstListener.setupFinished(null)
        assertEquals(BillingConnectionState.CONNECTING, fixture.manager.snapshot.value.state)
        assertFalse(retry.isCompleted)
        client.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, retry.await())
        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
    }

    @Test
    fun oldServiceDisconnectionDuringSameClientReconnectionIsIgnored(): Unit = runBlocking {
        val fixture = fixture()
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        val oldListener = client.lastListener()
        oldListener.setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { first.await() })
        oldListener.serviceDisconnected()

        val retry = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        assertEquals(2, client.startCount)
        oldListener.serviceDisconnected()

        assertEquals(BillingConnectionState.CONNECTING, fixture.manager.snapshot.value.state)
        assertFalse(retry.isCompleted)
        client.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { retry.await() })
        assertEquals(1, fixture.factory.clients.size)
    }

    @Test
    fun oldServiceDisconnectionAfterNewerConnectionSucceedsIsIgnored(): Unit = runBlocking {
        val fixture = fixture()
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        val oldListener = client.lastListener()
        oldListener.setupFinished(null)
        withTimeout(1_000) { first.await() }
        oldListener.serviceDisconnected()

        val retry = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val newListener = client.lastListener()
        newListener.setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { retry.await() })

        oldListener.serviceDisconnected()

        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(1, fixture.factory.clients.size)
        assertEquals(0, client.endCount)
    }

    @Test
    fun cancellingOneWaiterDoesNotCancelProcessOwnedAttempt(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val fixture = fixture(dispatcher)
        val cancelledWaiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val remainingWaiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        dispatcher.runCurrent()
        val client = fixture.factory.clients.single()
        cancelledWaiter.cancelAndJoin()

        client.lastListener().setupFinished(null)
        dispatcher.runCurrent()

        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(BillingConnectionResult.CONNECTED, remainingWaiter.await())
        assertEquals(1, client.startCount)
    }

    @Test
    fun disconnectDuringSetupResolvesWaiterAndClosesClient(): Unit = runBlocking {
        val fixture = fixture()
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()

        fixture.manager.disconnect()

        assertEquals(BillingConnectionResult.UNAVAILABLE, waiter.await())
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null), fixture.manager.snapshot.value)
        assertEquals(1, client.endCount)
    }

    @Test
    fun missingCallbackTimesOutAndNextConnectReplacesClosedClient(): Unit = runBlocking {
        val fixture = fixture()
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val timedOutClient = fixture.factory.clients.single()
        val lateListener = timedOutClient.lastListener()

        fixture.scheduler.fireNext()

        assertEquals(BillingConnectionResult.FAILED, waiter.await())
        assertEquals(BillingConnectionState.FAILED, fixture.manager.snapshot.value.state)
        assertTrue(fixture.manager.snapshot.value.failure?.recoverable == true)
        assertEquals(1, timedOutClient.endCount)
        lateListener.setupFinished(null)
        assertEquals(BillingConnectionState.FAILED, fixture.manager.snapshot.value.state)

        val retry = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val replacement = fixture.factory.clients.last()
        assertEquals(2, fixture.factory.clients.size)
        assertFalse(replacement === timedOutClient)
        replacement.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, retry.await())
    }

    @Test
    fun connectionSuccessLeavesEntitlementUnknown(): Unit = runBlocking {
        val fixture = fixture()
        val graph = AndroidBillingGraph(fixture.manager, ReactiveBillingEntitlementSource())
        val owner = BillingGraphOwner { graph }
        val processGraph = owner.get()
        assertSame(processGraph, owner.get())
        try {
            processGraph.entitlementSource.hasVerifiedLifetimePremium()
            fail("An entitlement read must not start billing or treat UNKNOWN as false")
        } catch (_: EntitlementVerificationUnavailableException) {
            // Expected: the read observes only current process-owned state.
        }
        assertTrue(fixture.factory.clients.isEmpty())
        val pending = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        fixture.factory.clients.single().lastListener().setupFinished(null)

        assertEquals(BillingConnectionResult.CONNECTED, pending.await())
        assertEquals(CommercialEntitlement.UNKNOWN, processGraph.entitlementSource.state.value)
        try {
            processGraph.entitlementSource.hasVerifiedLifetimePremium()
            fail("UNKNOWN entitlement must fail explicitly")
        } catch (_: EntitlementVerificationUnavailableException) {
            // Expected: connection success is not entitlement verification.
        }
    }

    @Test
    fun synchronousSetupAndObserverReentryAreSerialized(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val fixture = fixture(dispatcher)
        fixture.factory.synchronousSetup = true
        val reentrantResult = CompletableDeferred<BillingConnectionResult>()
        val observerScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val observer = observerScope.launch(start = CoroutineStart.UNDISPATCHED) {
            fixture.manager.snapshot.collect { snapshot ->
                if (snapshot.state == BillingConnectionState.CONNECTING) {
                    reentrantResult.complete(fixture.manager.connect())
                }
            }
        }
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }

        dispatcher.runCurrent()

        assertEquals(BillingConnectionResult.CONNECTED, first.await())
        assertEquals(BillingConnectionResult.CONNECTED, reentrantResult.await())
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.CONNECTED, BillingAvailability.AVAILABLE, null), fixture.manager.snapshot.value)
        assertEquals(1, fixture.factory.clients.single().startCount)
        observer.cancelAndJoin()
    }

    @Test
    fun synchronousServiceDisconnectionSettlesAttempt(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val fixture = fixture(dispatcher)
        fixture.factory.synchronousDisconnection = true
        val pending = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }

        dispatcher.runCurrent()

        assertEquals(BillingConnectionResult.UNAVAILABLE, pending.await())
        assertEquals(
            BillingConnectionSnapshot(
                BillingConnectionState.DISCONNECTED,
                BillingAvailability.UNAVAILABLE,
                BillingConnectionFailure(BillingConnectionFailureReason.SERVICE_DISCONNECTED, true)
            ),
            fixture.manager.snapshot.value
        )
    }

    @Test
    fun obsoleteTimeoutAfterSuccessCannotDisconnectTheClient(): Unit = runBlocking {
        val fixture = fixture()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        fixture.factory.clients.single().lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, pending.await())

        fixture.scheduler.fireNextIncludingCancelled()

        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(0, fixture.factory.clients.single().endCount)
    }

    @Test
    fun factoryAndStartupFailuresDoNotLeaveConnectingState(): Unit = runBlocking {
        val factoryFailure = fixture()
        factoryFailure.factory.createFailure = IllegalStateException("factory failed")
        assertEquals(BillingConnectionResult.FAILED, factoryFailure.manager.connect())
        assertEquals(BillingConnectionState.FAILED, factoryFailure.manager.snapshot.value.state)

        val startupFailure = fixture()
        startupFailure.factory.startFailure = IllegalStateException("startup failed")
        val result = async(start = CoroutineStart.UNDISPATCHED) { startupFailure.manager.connect() }
        assertEquals(BillingConnectionResult.FAILED, result.await())
        assertEquals(BillingConnectionState.FAILED, startupFailure.manager.snapshot.value.state)
        assertEquals(1, startupFailure.factory.clients.single().endCount)
    }

    @Test
    fun timeoutSchedulingFailureSettlesAttemptAndEndsClient(): Unit = runBlocking {
        val fixture = fixture()
        fixture.scheduler.scheduleFailure = IllegalStateException("timeout scheduling failed")

        assertEquals(BillingConnectionResult.FAILED, withTimeout(1_000) { fixture.manager.connect() })

        assertEquals(BillingConnectionState.FAILED, fixture.manager.snapshot.value.state)
        assertEquals(1, fixture.factory.clients.single().endCount)
    }

    @Test
    fun cancellationDuringTimeoutSchedulingSettlesAndClosesAttempt(): Unit = runBlocking {
        val fixture = fixture()
        fixture.scheduler.scheduleFailure = CancellationException("timeout scheduling cancelled")

        var cancellationMessage: String? = null
        try {
            withTimeout(1_000) { fixture.manager.connect() }
            fail("Expected timeout scheduling cancellation")
        } catch (failure: CancellationException) {
            // Cancellation remains distinct from ordinary scheduling failure.
            cancellationMessage = failure.message
        }

        assertEquals("timeout scheduling cancelled", cancellationMessage)
        assertEquals(BillingConnectionState.DISCONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(1, fixture.factory.clients.single().endCount)
        assertEquals(0, fixture.scheduler.activeCount())
    }

    @Test
    fun uncertainClientTeardownFailsClosedWithoutReplacement(): Unit = runBlocking {
        val fixture = fixture()
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.endFailure = IllegalStateException("endConnection outcome is uncertain")

        try {
            withTimeout(1_000) { fixture.manager.disconnect() }
            fail("Expected uncertain teardown failure")
        } catch (_: IllegalStateException) {
            // The SDK did not confirm teardown.
        }
        assertEquals(BillingConnectionResult.UNAVAILABLE, withTimeout(1_000) { waiter.await() })
        assertEquals(BillingConnectionState.FAILED, fixture.manager.snapshot.value.state)
        assertFalse(fixture.manager.snapshot.value.failure?.recoverable ?: true)

        assertEquals(BillingConnectionResult.UNAVAILABLE, withTimeout(1_000) { fixture.manager.connect() })
        assertEquals(1, fixture.factory.clients.size)
        assertEquals(1, client.endCount)
        try {
            withTimeout(1_000) { fixture.manager.disconnect() }
            fail("Uncertain teardown must remain fail closed")
        } catch (_: IllegalStateException) {
            // No retry is attempted after uncertain teardown.
        }
        assertEquals(BillingConnectionState.FAILED, fixture.manager.snapshot.value.state)
        assertEquals(1, client.endCount)
    }

    @Test
    fun cancellationFromCreationStartupAndTeardownIsPreserved(): Unit = runBlocking {
        val creation = fixture()
        creation.factory.createFailure = CancellationException("creation cancelled")
        assertCancellation { creation.manager.connect() }
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null), creation.manager.snapshot.value)

        val startup = fixture()
        startup.factory.startFailure = CancellationException("startup cancelled")
        assertCancellation { startup.manager.connect() }
        assertEquals(BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null), startup.manager.snapshot.value)
        assertEquals(1, startup.factory.clients.single().endCount)
        assertEquals(0, startup.scheduler.activeCount())

        val teardown = fixture()
        val waiter = async(start = CoroutineStart.UNDISPATCHED) { teardown.manager.connect() }
        val client = teardown.factory.clients.single()
        client.endFailure = CancellationException("teardown cancelled")
        assertCancellation { teardown.manager.disconnect() }
        assertEquals(BillingConnectionResult.UNAVAILABLE, waiter.await())
        assertEquals(BillingConnectionState.FAILED, teardown.manager.snapshot.value.state)
        assertFalse(teardown.manager.snapshot.value.failure?.recoverable ?: true)
        assertEquals(1, client.endCount)
        assertEquals(BillingConnectionResult.UNAVAILABLE, withTimeout(1_000) { teardown.manager.connect() })
        assertEquals(1, teardown.factory.clients.size)
    }

    private suspend fun assertCancellation(action: suspend () -> Unit) {
        try {
            action()
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            // Cancellation is delivered to the operation caller, not converted to FAILED.
        }
    }

    private data class Fixture(
        val manager: AndroidBillingConnectionManager,
        val factory: FakeFactory,
        val scheduler: ManualScheduler
    )

    private fun fixture(dispatcher: CoroutineDispatcher = Dispatchers.Unconfined): Fixture {
        val factory = FakeFactory()
        val scheduler = ManualScheduler()
        return Fixture(
            AndroidBillingConnectionManager(
                clientFactory = factory,
                dispatcher = dispatcher,
                timeoutScheduler = scheduler,
                setupTimeoutMillis = 10_000L
            ),
            factory,
            scheduler
        )
    }

    private class FakeFactory : BillingSdkClientFactory {
        val clients = mutableListOf<FakeClient>()
        var createFailure: Exception? = null
        var startFailure: Exception? = null
        var synchronousSetup = false
        var synchronousDisconnection = false

        override fun create(): BillingSdkClient {
            createFailure?.let { throw it }
            val client = FakeClient(startFailure, synchronousSetup, synchronousDisconnection)
            clients.add(client)
            return client
        }
    }

    private class FakeClient(
        private val startFailure: Exception?,
        private val synchronousSetup: Boolean,
        private val synchronousDisconnection: Boolean
    ) : BillingSdkClient {
        var startCount = 0
        var endCount = 0
        var endFailure: Exception? = null
        private val listeners = mutableListOf<BillingSdkListener>()

        override fun startConnection(listener: BillingSdkListener) {
            startCount++
            listeners.add(listener)
            startFailure?.let { throw it }
            if (synchronousSetup) listener.setupFinished(null)
            if (synchronousDisconnection) listener.serviceDisconnected()
        }

        override fun endConnection() {
            endCount++
            endFailure?.let { throw it }
        }

        fun lastListener(): BillingSdkListener = listeners.lastOrNull()
            ?: error("No BillingClient listener was registered")
    }

    private class ManualScheduler : BillingTimeoutScheduler {
        private data class Task(
            val delayMillis: Long,
            val action: () -> Unit,
            var cancelled: Boolean = false
        )

        private val tasks = mutableListOf<Task>()
        var scheduleFailure: Exception? = null

        override fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation {
            scheduleFailure?.let { throw it }
            val task = Task(delayMillis, action)
            tasks.add(task)
            return BillingTimeoutCancellation { task.cancelled = true }
        }

        fun fireNext() {
            val next = tasks.firstOrNull { !it.cancelled }
                ?: error("No pending timeout was scheduled")
            next.action()
            next.cancelled = true
        }

        fun fireNextIncludingCancelled() {
            val next = tasks.firstOrNull() ?: error("No timeout was scheduled")
            next.action()
            next.cancelled = true
        }

        fun activeCount(): Int = tasks.count { !it.cancelled }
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
