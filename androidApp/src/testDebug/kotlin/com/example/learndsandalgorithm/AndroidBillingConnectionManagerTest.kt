package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.BillingAvailability
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailure
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailureReason
import com.example.learndsandalgorithm.core.billing.BillingConnectionResult
import com.example.learndsandalgorithm.core.billing.BillingConnectionSnapshot
import com.example.learndsandalgorithm.core.billing.BillingConnectionState
import com.example.learndsandalgorithm.core.billing.EntitlementVerificationUnavailableException
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseLaunchResult
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseFailure
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseUpdateResult
import com.example.learndsandalgorithm.core.billing.ReactiveBillingEntitlementSource
import com.example.learndsandalgorithm.core.billing.UnverifiedPurchaseStatus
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
import kotlinx.coroutines.supervisorScope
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
    fun productQueryUsesTheExistingConnectedClient(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { connected.await() })

        val query = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        assertEquals(1, client.queryCount)
        client.answerQuery()

        assertEquals(1, fixture.factory.clients.size)
        assertEquals(1, client.startCount)
        assertEquals("offer-1", (withTimeout(1_000) { query.await() } as BillingSdkProductQueryResult.Available).offer.handle)
    }

    @Test
    fun disconnectSettlesPendingProductQueryAndRejectsItsLateCallback(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val oldClient = fixture.factory.clients.single()
        oldClient.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }
        val query = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }

        fixture.manager.disconnect()
        assertEquals(BillingSdkProductQueryResult.BillingUnavailable, withTimeout(1_000) { query.await() })
        assertEquals(0, fixture.scheduler.activeCount())
        oldClient.answerQuery()
        assertEquals(1, fixture.factory.clients.size)
    }

    @Test
    fun missingProductQueryCallbackTimesOutForAllWaitersWithoutDestroyingClient(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }

        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        val second = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        assertEquals(1, client.queryCount)
        assertEquals(BILLING_PRODUCT_QUERY_TIMEOUT_MILLIS, fixture.scheduler.delayAt(1))
        fixture.scheduler.fireAt(1)
        val expected = BillingSdkProductQueryResult.Failed(LifetimePurchaseFailure("product_query_timeout", true))
        assertEquals(expected, withTimeout(1_000) { first.await() })
        assertEquals(expected, withTimeout(1_000) { second.await() })
        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(0, client.endCount)
        assertTrue(client.invalidateOfferCount >= 2)
        assertEquals(0, fixture.scheduler.activeCount())
        assertEquals(LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE, fixture.manager.launchLifetimePurchase("offer-1") {
            fail("A timed-out query must not leave a cached launch offer")
            LifetimePurchaseLaunchResult.FLOW_STARTED
        })
    }

    @Test
    fun cancellingOneProductQueryWaiterDoesNotCancelTheSharedProcessQuery(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }

        val cancelledWaiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        val remainingWaiter = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        cancelledWaiter.cancelAndJoin()
        assertEquals(1, client.queryCount)
        fixture.scheduler.fireNext()

        assertEquals(
            BillingSdkProductQueryResult.Failed(LifetimePurchaseFailure("product_query_timeout", true)),
            withTimeout(1_000) { remainingWaiter.await() }
        )
        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(0, client.endCount)
    }

    @Test
    fun lateCallbackAfterTimeoutCannotSettleOrReplaceTheNextQuery(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }

        val old = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        fixture.scheduler.fireNext()
        assertTrue(withTimeout(1_000) { old.await() } is BillingSdkProductQueryResult.Failed)
        val current = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        client.answerQueryAt(0, BillingSdkProductQueryResult.Available(BillingSdkProductOffer("old", "$1", "USD", 1L)))
        assertFalse(current.isCompleted)
        client.answerQueryAt(1, BillingSdkProductQueryResult.Available(BillingSdkProductOffer("current", "$4.99", "USD", 4_990_000L)))
        assertEquals("current", (withTimeout(1_000) { current.await() } as BillingSdkProductQueryResult.Available).offer.handle)
        var launches = 0
        assertEquals(LifetimePurchaseLaunchResult.FLOW_STARTED, fixture.manager.launchLifetimePurchase("current") {
            launches++
            LifetimePurchaseLaunchResult.FLOW_STARTED
        })
        assertEquals(1, launches)
        assertEquals(1, fixture.factory.clients.size)
    }

    @Test
    fun obsoleteProductQueryTimeoutAfterSuccessCannotInvalidateAcceptedOffer(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }
        val query = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        client.answerQuery()
        assertTrue(withTimeout(1_000) { query.await() } is BillingSdkProductQueryResult.Available)
        assertTrue(fixture.scheduler.isCancelled(1))

        fixture.scheduler.fireAt(1)
        var launches = 0
        assertEquals(LifetimePurchaseLaunchResult.FLOW_STARTED, fixture.manager.launchLifetimePurchase("offer-1") {
            launches++
            LifetimePurchaseLaunchResult.FLOW_STARTED
        })
        assertEquals(1, launches)
    }

    @Test
    fun queryTimeoutSchedulingFailureAndCancellationAreTerminal(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }

        fixture.scheduler.scheduleFailure = IllegalStateException("query timeout unavailable")
        assertEquals(
            BillingSdkProductQueryResult.Failed(LifetimePurchaseFailure("product_query_timeout_schedule_failed", true)),
            fixture.manager.queryLifetimeProduct()
        )
        assertEquals(0, client.queryCount)
        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)

        fixture.scheduler.scheduleFailure = CancellationException("query scheduling cancelled")
        try {
            fixture.manager.queryLifetimeProduct()
            fail("Scheduling cancellation must propagate")
        } catch (_: CancellationException) {
            // The query waiter receives the cancellation and the SDK invocation never starts.
        }
        assertEquals(0, client.queryCount)
        fixture.scheduler.scheduleFailure = null
        client.synchronousQuery = true
        assertTrue(fixture.manager.queryLifetimeProduct() is BillingSdkProductQueryResult.Available)
        assertEquals(1, client.queryCount)
    }

    @Test
    fun productQueryDispatchFailureCompletesItsDeferredInsteadOfOrphaningIt(): Unit = runBlocking {
        supervisorScope {
            val dispatcher = QueuedDispatcher()
            val fixture = fixture(dispatcher)
            fixture.factory.synchronousSetup = true
            val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
            dispatcher.runCurrent()
            assertEquals(BillingConnectionResult.CONNECTED, connected.await())
            dispatcher.rejectNext = true

            val query = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
            try {
                withTimeout(1_000) { query.await() }
                fail("Rejected process dispatch must settle the query request")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                // The waiter is completed exceptionally instead of being left pending.
                assertTrue(failure.message?.contains("dispatcher rejected") == true)
            }
            assertTrue(query.isCompleted)
            assertEquals(0, fixture.factory.clients.single().queryCount)

            val recoveredQuery = async(start = CoroutineStart.UNDISPATCHED) {
                fixture.manager.queryLifetimeProduct()
            }
            dispatcher.runCurrent()
            assertEquals(1, fixture.factory.clients.single().queryCount)
            fixture.factory.clients.single().answerQuery()
            dispatcher.runCurrent()
            assertTrue(withTimeout(1_000) { recoveredQuery.await() } is BillingSdkProductQueryResult.Available)
        }
    }

    @Test
    fun synchronousQueryAndTimeoutCallbacksSettleInSerializedOrder(): Unit = runBlocking {
        val successFixture = fixture()
        val successConnect = async(start = CoroutineStart.UNDISPATCHED) { successFixture.manager.connect() }
        val successClient = successFixture.factory.clients.single()
        successClient.lastListener().setupFinished(null)
        withTimeout(1_000) { successConnect.await() }
        successClient.synchronousQuery = true
        assertTrue(successFixture.manager.queryLifetimeProduct() is BillingSdkProductQueryResult.Available)

        val timeoutFixture = fixture()
        val timeoutConnect = async(start = CoroutineStart.UNDISPATCHED) { timeoutFixture.manager.connect() }
        val timeoutClient = timeoutFixture.factory.clients.single()
        timeoutClient.lastListener().setupFinished(null)
        withTimeout(1_000) { timeoutConnect.await() }
        timeoutClient.synchronousQuery = true
        timeoutFixture.scheduler.synchronousAction = true
        assertEquals(
            BillingSdkProductQueryResult.Failed(LifetimePurchaseFailure("product_query_timeout", true)),
            timeoutFixture.manager.queryLifetimeProduct()
        )
        assertEquals(0, timeoutFixture.scheduler.activeCount())
        assertEquals(0, timeoutClient.endCount)
    }

    @Test
    fun staleQueryCallbackCannotSettleANewerQueryAfterSameClientReconnect(): Unit = runBlocking {
        val fixture = fixture()
        val firstConnect = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { firstConnect.await() }

        val staleQuery = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        client.lastListener().serviceDisconnected()
        assertEquals(
            BillingSdkProductQueryResult.BillingUnavailable,
            withTimeout(1_000) { staleQuery.await() }
        )

        val reconnect = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        assertSame(client, fixture.factory.clients.single())
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { reconnect.await() }
        val currentQuery = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        assertEquals(2, client.queryCount)

        client.answerQueryAt(0)
        assertFalse(currentQuery.isCompleted)
        client.answerQueryAt(1)
        assertEquals(
            "offer-1",
            (withTimeout(1_000) { currentQuery.await() } as BillingSdkProductQueryResult.Available).offer.handle
        )
    }

    @Test
    fun cachedProductHandleIsInvalidatedWhenConnectionIsReplaced(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val oldClient = fixture.factory.clients.single()
        oldClient.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }
        val query = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        oldClient.answerQuery()
        withTimeout(1_000) { query.await() }
        fixture.manager.disconnect()

        val reconnect = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val newClient = fixture.factory.clients.last()
        newClient.lastListener().setupFinished(null)
        withTimeout(1_000) { reconnect.await() }
        val launch = fixture.manager.launchLifetimePurchase("offer-1") {
            fail("A stale offer must be rejected before SDK invocation")
            LifetimePurchaseLaunchResult.FLOW_STARTED
        }

        assertEquals(LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE, withTimeout(1_000) { launch })
        assertEquals(0, newClient.launchCount)
    }

    @Test
    fun purchaseUpdatesRequireTheExactCurrentClientIdentity(): Unit = runBlocking {
        val fixture = fixture()
        val received = mutableListOf<BillingSdkPurchaseUpdate>()
        fixture.manager.setPurchaseUpdateListener(received::add)
        val first = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val oldClient = fixture.factory.clients.single()
        oldClient.lastListener().setupFinished(null)
        withTimeout(1_000) { first.await() }
        fixture.manager.disconnect()

        val next = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val currentClient = fixture.factory.clients.last()
        currentClient.lastListener().setupFinished(null)
        withTimeout(1_000) { next.await() }
        val update = BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, emptyList())
        oldClient.purchaseUpdate(update)
        assertTrue(received.isEmpty())
        currentClient.purchaseUpdate(update)
        assertEquals(listOf(update), received)
    }

    @Test
    fun synchronousPurchaseCallbackIsSerializedWithImmediateLaunchRejection(): Unit = runBlocking {
        val fixture = fixture()
        val connected = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.connect() }
        val client = fixture.factory.clients.single()
        client.lastListener().setupFinished(null)
        withTimeout(1_000) { connected.await() }
        val query = async(start = CoroutineStart.UNDISPATCHED) { fixture.manager.queryLifetimeProduct() }
        client.answerQuery()
        withTimeout(1_000) { query.await() }

        val received = mutableListOf<BillingSdkPurchaseUpdate>()
        fixture.manager.setPurchaseUpdateListener(received::add)
        val update = BillingSdkPurchaseUpdate(
            LifetimePurchaseUpdateResult.OK,
            listOf(BillingSdkPurchaseRecord("token", listOf("premium_lifetime"), 123L, UnverifiedPurchaseStatus.PENDING))
        )
        val launch = fixture.manager.launchLifetimePurchase("offer-1") { current ->
            (current as FakeClient).purchaseUpdate(update)
            LifetimePurchaseLaunchResult.REJECTED
        }

        assertEquals(LifetimePurchaseLaunchResult.REJECTED, launch)
        assertEquals(listOf(update), received)
        assertEquals(1, fixture.factory.clients.size)
        assertEquals(1, client.startCount)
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

        override fun create(onPurchaseUpdate: (sdkIdentity: Any, update: BillingSdkPurchaseUpdate) -> Unit): BillingSdkClient {
            createFailure?.let { throw it }
            val client = FakeClient(startFailure, synchronousSetup, synchronousDisconnection, onPurchaseUpdate)
            clients.add(client)
            return client
        }
    }

    private class FakeClient(
        private val startFailure: Exception?,
        private val synchronousSetup: Boolean,
        private val synchronousDisconnection: Boolean,
        private val onPurchaseUpdate: (Any, BillingSdkPurchaseUpdate) -> Unit
    ) : BillingSdkClient {
        override val sdkIdentity: Any = Any()
        var startCount = 0
        var endCount = 0
        var endFailure: Exception? = null
        var queryResult: BillingSdkProductQueryResult = BillingSdkProductQueryResult.Available(
            BillingSdkProductOffer("offer-1", "$4.99", "USD", 4_990_000L)
        )
        var launchResult: LifetimePurchaseLaunchResult = LifetimePurchaseLaunchResult.FLOW_STARTED
        var queryCount = 0
        var launchCount = 0
        var invalidateOfferCount = 0
        var synchronousQuery = false
        private val queryCallbacks = mutableListOf<(BillingSdkProductQueryResult) -> Unit>()
        private val listeners = mutableListOf<BillingSdkListener>()

        override fun startConnection(listener: BillingSdkListener) {
            startCount++
            listeners.add(listener)
            startFailure?.let { throw it }
            if (synchronousSetup) listener.setupFinished(null)
            if (synchronousDisconnection) listener.serviceDisconnected()
        }

        override fun queryLifetimeProduct(callback: (BillingSdkProductQueryResult) -> Unit) {
            queryCount++
            queryCallbacks.add(callback)
            if (synchronousQuery) callback(queryResult)
        }

        override fun invalidateLifetimeProductOffer() {
            invalidateOfferCount++
        }

        fun answerQuery(result: BillingSdkProductQueryResult = queryResult) {
            answerQueryAt(queryCallbacks.lastIndex, result)
        }

        fun answerQueryAt(index: Int, result: BillingSdkProductQueryResult = queryResult) {
            queryCallbacks.getOrNull(index)?.invoke(result)
                ?: error("No product query callback was registered")
        }

        override fun launchLifetimePurchase(
            activity: android.app.Activity,
            offerHandle: String
        ): LifetimePurchaseLaunchResult {
            launchCount++
            return launchResult
        }

        fun purchaseUpdate(update: BillingSdkPurchaseUpdate) = onPurchaseUpdate(sdkIdentity, update)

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
        var synchronousAction = false

        override fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation {
            scheduleFailure?.let { throw it }
            val task = Task(delayMillis, action)
            tasks.add(task)
            if (synchronousAction) action()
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

        fun fireAt(index: Int) {
            val task = tasks.getOrNull(index) ?: error("No timeout was scheduled at index $index")
            task.action()
            task.cancelled = true
        }

        fun isCancelled(index: Int): Boolean = tasks.getOrNull(index)?.cancelled ?: false

        fun delayAt(index: Int): Long = tasks.getOrNull(index)?.delayMillis
            ?: error("No timeout was scheduled at index $index")

        fun activeCount(): Int = tasks.count { !it.cancelled }
    }

    private class QueuedDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()
        var rejectNext = false

        override fun isDispatchNeeded(context: CoroutineContext): Boolean = true

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (rejectNext) {
                rejectNext = false
                throw IllegalStateException("dispatcher rejected process event")
            }
            tasks.addLast(block)
        }

        fun runCurrent() {
            while (tasks.isNotEmpty()) tasks.removeFirst().run()
        }
    }
}
