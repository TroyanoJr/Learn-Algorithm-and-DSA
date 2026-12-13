package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.billing.BillingAvailability
import com.example.learndsandalgorithm.core.billing.LifetimeAcknowledgementResult
import com.example.learndsandalgorithm.core.billing.PurchaseAcknowledgementOperation
import com.example.learndsandalgorithm.core.billing.LIFETIME_PREMIUM_PRODUCT_ID
import com.example.learndsandalgorithm.core.billing.LifetimeOwnedPurchaseQueryResult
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
        assertEquals("outcome=product_query_timeout", fixture.manager.productDiagnostic.value)
        assertEquals(BillingConnectionState.CONNECTED, fixture.manager.snapshot.value.state)
        assertEquals(0, client.endCount)
        assertTrue(client.invalidateOfferCount >= 2)
        assertEquals(0, fixture.scheduler.activeCount())
        assertEquals(LifetimePurchaseLaunchResult.BILLING_UNAVAILABLE, fixture.manager.launchLifetimePurchase("offer-1", { true }) {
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
        assertEquals("outcome=loading", fixture.manager.productDiagnostic.value)
        client.answerQueryAt(1, BillingSdkProductQueryResult.Available(BillingSdkProductOffer("current", "$4.99", "USD", 4_990_000L)))
        assertEquals("current", (withTimeout(1_000) { current.await() } as BillingSdkProductQueryResult.Available).offer.handle)
        assertEquals("outcome=available", fixture.manager.productDiagnostic.value)
        var launches = 0
        assertEquals(LifetimePurchaseLaunchResult.FLOW_STARTED, fixture.manager.launchLifetimePurchase("current", { true }) {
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
        assertEquals(LifetimePurchaseLaunchResult.FLOW_STARTED, fixture.manager.launchLifetimePurchase("offer-1", { true }) {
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
        val launch = fixture.manager.launchLifetimePurchase("offer-1", { true }) {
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
        val launch = fixture.manager.launchLifetimePurchase("offer-1", { true }) { current ->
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

    private fun observedRecord(token: String = "token-1", state: UnverifiedPurchaseStatus = UnverifiedPurchaseStatus.PURCHASED) =
        BillingSdkPurchaseRecord(token, listOf(LIFETIME_PREMIUM_PRODUCT_ID), 100L, state,
            "exact-original-json", "exact-signature", false)

    private suspend fun Fixture.connectRecoveryClient(): FakeClient {
        factory.synchronousSetup = true
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { manager.connect() })
        return factory.clients.single()
    }

    @Test
    fun ownedQueryUsesExistingClientAndPreservesExactEvidence(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val adapter = AndroidLifetimePurchaseGateway(f.manager, AndroidPurchaseHostRegistry())
            val pending = async(start = CoroutineStart.UNDISPATCHED) { adapter.queryOwnedPurchases() }
            val record = observedRecord()
            val pendingRecord = observedRecord("token-2", UnverifiedPurchaseStatus.PENDING)
            client.ownedCallbacks.single()(BillingSdkOwnedPurchaseQueryResult.Observed(listOf(record, pendingRecord)))
            val records = (pending.await() as LifetimeOwnedPurchaseQueryResult.Observed).records
            assertEquals(2, records.size)
            assertEquals(record.originalJson, records[0].originalJson)
            assertEquals(record.signature, records[0].signature)
            assertEquals(record.acknowledged, records[0].acknowledged)
            assertEquals(record.token, records[0].purchaseToken)
            assertEquals(record.purchaseTimeMillis, records[0].purchaseTimeMillis)
            assertEquals(UnverifiedPurchaseStatus.PENDING, records[1].status)
            assertEquals(1, f.factory.clients.size)
            assertTrue(client.ackCallbacks.isEmpty())
        }
    }

    @Test
    fun onlySuccessfulEmptyOwnedQueryCanReturnEmptyObservation(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val results = listOf(
                BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()),
                BillingSdkOwnedPurchaseQueryResult.Failed(LifetimePurchaseFailure("network", true)),
                BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord().copy(signature = null))),
                BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord().copy(products = listOf("other")))),
                BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord(), observedRecord())),
                BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord().copy(state = null))),
                BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord().copy(acknowledged = null)))
            )
            results.forEachIndexed { index, result ->
                val request = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
                client.ownedCallbacks.last()(result)
                val actual = request.await()
                if (index == 0) assertEquals(BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()), actual)
                else assertTrue(actual is BillingSdkOwnedPurchaseQueryResult.Failed)
            }
        }
    }

    @Test
    fun ownedQueryCoalescesWaitersAndCancellationDoesNotCancelProcessOperation(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val first = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            val second = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            assertEquals(1, client.ownedCallbacks.size)
            first.cancelAndJoin()
            val expected = BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord()))
            client.ownedCallbacks.single()(expected)
            assertEquals(expected, second.await())
        }
    }

    @Test
    fun timedOutOwnedQueryCannotSettleItsReplacementOrInvalidateProductOffer(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val product = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryLifetimeProduct() }
            client.answerQuery()
            assertTrue(product.await() is BillingSdkProductQueryResult.Available)
            val invalidations = client.invalidateOfferCount
            val first = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            f.scheduler.fireNext()
            assertTrue(first.await() is BillingSdkOwnedPurchaseQueryResult.Failed)
            val second = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            client.ownedCallbacks[0](BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            assertFalse(second.isCompleted)
            val actual = BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord()))
            client.ownedCallbacks[1](actual)
            assertEquals(actual, second.await())
            assertEquals(invalidations, client.invalidateOfferCount)
        }
    }

    @Test
    fun disconnectionSettlesBothRecoveryOperationsAndOldCallbacksAreIgnoredAfterReconnect(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val operation = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            val oldQuery = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            val oldAck = async(start = CoroutineStart.UNDISPATCHED) { f.manager.acknowledgePurchase(operation) }
            client.lastListener().serviceDisconnected()
            assertTrue(oldQuery.await() is BillingSdkOwnedPurchaseQueryResult.Failed)
            assertTrue(oldAck.await() is LifetimeAcknowledgementResult.Failed)
            assertEquals(BillingConnectionResult.CONNECTED, f.manager.connect())
            assertEquals(1, f.factory.clients.size)
            val nextQuery = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            val nextAck = async(start = CoroutineStart.UNDISPATCHED) {
                f.manager.acknowledgePurchase(operation.copy(operationId = 2L))
            }
            client.ownedCallbacks[0](BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            client.ackCallbacks[0](LifetimeAcknowledgementResult.Acknowledged)
            assertFalse(nextQuery.isCompleted)
            assertFalse(nextAck.isCompleted)
            client.ownedCallbacks[1](BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord())))
            client.ackCallbacks[1](LifetimeAcknowledgementResult.Acknowledged)
            assertTrue(nextQuery.await() is BillingSdkOwnedPurchaseQueryResult.Observed)
            assertEquals(LifetimeAcknowledgementResult.Acknowledged, nextAck.await())
        }
    }

    @Test
    fun acknowledgementJoinsOnlyExactDurableOperationAndNeverStartsForBlankToken(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val adapter = AndroidLifetimePurchaseGateway(f.manager, AndroidPurchaseHostRegistry())
            val operation = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            assertTrue(adapter.acknowledgePurchase(operation.copy(purchaseToken = " ")) is LifetimeAcknowledgementResult.Failed)
            val first = async(start = CoroutineStart.UNDISPATCHED) { adapter.acknowledgePurchase(operation) }
            val second = async(start = CoroutineStart.UNDISPATCHED) { adapter.acknowledgePurchase(operation) }
            assertTrue(adapter.acknowledgePurchase(operation.copy(operationId = 2L)) is LifetimeAcknowledgementResult.Failed)
            assertTrue(adapter.acknowledgePurchase(operation.copy(purchaseToken = "other")) is LifetimeAcknowledgementResult.Failed)
            assertEquals(listOf("token-1"), client.ackTokens)
            client.ackCallbacks.single()(LifetimeAcknowledgementResult.Acknowledged)
            assertEquals(LifetimeAcknowledgementResult.Acknowledged, first.await())
            assertEquals(LifetimeAcknowledgementResult.Acknowledged, second.await())
        }
    }

    @Test
    fun acknowledgementTimeoutAndLateSuccessDoNotSettleNewOperation(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val operation = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            val first = async(start = CoroutineStart.UNDISPATCHED) { f.manager.acknowledgePurchase(operation) }
            f.scheduler.fireNext()
            assertTrue(first.await() is LifetimeAcknowledgementResult.Failed)
            val next = async(start = CoroutineStart.UNDISPATCHED) {
                f.manager.acknowledgePurchase(operation.copy(operationId = 2L))
            }
            client.ackCallbacks[0](LifetimeAcknowledgementResult.Acknowledged)
            assertFalse(next.isCompleted)
            val failure = LifetimeAcknowledgementResult.Failed(LifetimePurchaseFailure("network", true))
            client.ackCallbacks[1](failure)
            assertEquals(failure, next.await())
        }
    }

    @Test
    fun recoveryTimeoutSchedulingFailureAndDisconnectedRequestsDoNotInvokeSdk(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val operation = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            assertTrue(f.manager.queryOwnedPurchases() is BillingSdkOwnedPurchaseQueryResult.Failed)
            assertTrue(f.manager.acknowledgePurchase(operation) is LifetimeAcknowledgementResult.Failed)
            assertTrue(f.factory.clients.isEmpty())
            val client = f.connectRecoveryClient()
            f.scheduler.scheduleFailure = IllegalStateException("scheduler failure")
            assertTrue(f.manager.queryOwnedPurchases() is BillingSdkOwnedPurchaseQueryResult.Failed)
            assertTrue(f.manager.acknowledgePurchase(operation) is LifetimeAcknowledgementResult.Failed)
            assertTrue(client.ownedCallbacks.isEmpty())
            assertTrue(client.ackCallbacks.isEmpty())
            f.scheduler.scheduleFailure = null
            val retry = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            client.ownedCallbacks.single()(BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            assertTrue(retry.await() is BillingSdkOwnedPurchaseQueryResult.Observed)
        }
    }

    @Test
    fun rejectedRecoveryCallbackDispatchDoesNotOrphanWaiterOrAffectReplacement(): Unit = runBlocking {
        withTimeout(2_000) {
            val dispatcher = QueuedDispatcher()
            val f = fixture(dispatcher)
            f.factory.synchronousSetup = true
            val connect = async(start = CoroutineStart.UNDISPATCHED) { f.manager.connect() }
            dispatcher.runCurrent()
            assertEquals(BillingConnectionResult.CONNECTED, connect.await())
            val client = f.factory.clients.single()
            val first = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            dispatcher.runCurrent()
            dispatcher.rejectNext = true
            client.ownedCallbacks[0](BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            assertTrue(first.await() is BillingSdkOwnedPurchaseQueryResult.Failed)
            val second = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            dispatcher.runCurrent()
            dispatcher.rejectNext = true
            client.ownedCallbacks[0](BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            assertFalse(second.isCompleted)
            val expected = BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord()))
            client.ownedCallbacks[1](expected)
            dispatcher.runCurrent()
            assertEquals(expected, second.await())
            assertEquals(0, f.scheduler.activeCount())
        }
    }

    @Test
    fun explicitDisconnectRejectsRecoveryCallbacksFromClosedClient(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val old = f.connectRecoveryClient()
            val operation = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            val oldQuery = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            val oldAck = async(start = CoroutineStart.UNDISPATCHED) { f.manager.acknowledgePurchase(operation) }
            f.manager.disconnect()
            assertEquals(1, old.endCount)
            assertTrue(oldQuery.await() is BillingSdkOwnedPurchaseQueryResult.Failed)
            assertTrue(oldAck.await() is LifetimeAcknowledgementResult.Failed)
            assertEquals(BillingConnectionResult.CONNECTED, f.manager.connect())
            val replacement = f.factory.clients.last()
            assertEquals(2, f.factory.clients.size)
            val current = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            old.ownedCallbacks.single()(BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            old.ackCallbacks.single()(LifetimeAcknowledgementResult.Acknowledged)
            assertFalse(current.isCompleted)
            val expected = BillingSdkOwnedPurchaseQueryResult.Observed(listOf(observedRecord()))
            replacement.ownedCallbacks.single()(expected)
            assertEquals(expected, current.await())
        }
    }

    @Test
    fun recoveryInvocationFailureCanBeRetriedAndDoesNotInvalidateOffer(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val client = f.connectRecoveryClient()
            val invalidations = client.invalidateOfferCount
            val operation = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            client.recoveryInvocationFailure = IllegalStateException("invocation failed")
            assertTrue(f.manager.queryOwnedPurchases() is BillingSdkOwnedPurchaseQueryResult.Failed)
            assertTrue(f.manager.acknowledgePurchase(operation) is LifetimeAcknowledgementResult.Failed)
            assertEquals(0, f.scheduler.activeCount())
            client.recoveryInvocationFailure = null
            val query = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryOwnedPurchases() }
            client.ownedCallbacks.single()(BillingSdkOwnedPurchaseQueryResult.Observed(emptyList()))
            assertTrue(query.await() is BillingSdkOwnedPurchaseQueryResult.Observed)
            assertEquals(invalidations, client.invalidateOfferCount)
        }
    }

    @Test
    fun recoveryObserverReceivesRawCallbacksBeforePresentationAndCannotBeReplaced(): Unit = runBlocking {
        val f = fixture()
        val received = mutableListOf<BillingSdkPurchaseUpdate>()
        val forwards = mutableListOf<() -> Unit>()
        val observer = object : BillingPurchaseRecoveryObserver {
            override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) {
                received.add(update)
                forwards.add(forwardPresentation)
            }
            override fun onAlreadyOwned() = Unit
        }
        assertTrue(f.manager.installRecoveryObserver(observer))
        assertTrue(f.manager.installRecoveryObserver(observer))
        assertFalse(f.manager.installRecoveryObserver(object : BillingPurchaseRecoveryObserver {
            override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) = Unit
            override fun onAlreadyOwned() = Unit
        }))
        val client = f.connectRecoveryClient()
        val item = observedRecord()
        val update = BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK,
            listOf(item, item.copy(originalJson = "other-exact-json", acknowledged = true)))
        // Ingress exists even before the presentation gate binds its listener.
        client.purchaseUpdate(update)
        val presentation = mutableListOf<BillingSdkPurchaseUpdate>()
        f.manager.setPurchaseUpdateListener(presentation::add)
        forwards.removeAt(0).invoke()
        assertTrue(presentation.isEmpty())
        client.purchaseUpdate(update)
        assertEquals(listOf(update, update), received)
        assertTrue(presentation.isEmpty())
        forwards.single().invoke()
        assertEquals(listOf(update), presentation)
        assertEquals(1, f.factory.clients.size)
    }

    @Test
    fun obsoleteClientCallbacksNeverReachRecoveryObserver(): Unit = runBlocking {
        val f = fixture()
        var received = 0
        f.manager.installRecoveryObserver(object : BillingPurchaseRecoveryObserver {
            override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) {
                received++
                forwardPresentation()
            }
            override fun onAlreadyOwned() = Unit
        })
        val old = f.connectRecoveryClient()
        f.manager.disconnect()
        assertEquals(BillingConnectionResult.CONNECTED, f.manager.connect())
        val replacement = f.factory.clients.last()
        val update = BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, listOf(observedRecord()))
        old.purchaseUpdate(update)
        assertEquals(0, received)
        replacement.purchaseUpdate(update)
        assertEquals(1, received)
    }

    @Test
    fun immediateAlreadyOwnedLaunchRequestsRecoveryWithoutAnotherClient(): Unit = runBlocking {
        val f = fixture()
        var requests = 0
        f.manager.installRecoveryObserver(object : BillingPurchaseRecoveryObserver {
            override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) = forwardPresentation()
            override fun onAlreadyOwned() { requests++ }
        })
        val client = f.connectRecoveryClient()
        val query = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryLifetimeProduct() }
        client.answerQuery()
        assertTrue(withTimeout(1_000) { query.await() } is BillingSdkProductQueryResult.Available)
        assertEquals(LifetimePurchaseLaunchResult.ITEM_ALREADY_OWNED, f.manager.launchLifetimePurchase("offer-1", { true }) {
            LifetimePurchaseLaunchResult.ITEM_ALREADY_OWNED
        })
        assertEquals(1, requests)
        assertEquals(1, f.factory.clients.size)
        assertEquals(LifetimePurchaseLaunchResult.REJECTED, f.manager.launchLifetimePurchase("offer-1", { true }) {
            LifetimePurchaseLaunchResult.REJECTED
        })
        assertEquals(1, requests)
    }

    @Test
    fun guardedAcknowledgementRejectsInvalidDurableOperation(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val sdk = f.connectRecoveryClient()
            val op = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            assertTrue(f.manager.acknowledgePurchase(op) { false } is LifetimeAcknowledgementResult.Failed)
            assertTrue(sdk.ackTokens.isEmpty())
            val valid = async(start = CoroutineStart.UNDISPATCHED) {
                f.manager.acknowledgePurchase(op) { true }
            }
            assertEquals(listOf("token-1"), sdk.ackTokens)
            sdk.ackCallbacks.single()(LifetimeAcknowledgementResult.Acknowledged)
            assertEquals(LifetimeAcknowledgementResult.Acknowledged, valid.await())
        }
    }

    @Test
    fun callbackDuringSuspendedDispatchValidationInvalidatesAttempt(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val sdk = f.connectRecoveryClient()
            val op = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            val barrier = CompletableDeferred<Boolean>()
            val entered = CompletableDeferred<Unit>()
            val request = async(start = CoroutineStart.UNDISPATCHED) {
                f.manager.acknowledgePurchase(op) { entered.complete(Unit); barrier.await() }
            }
            entered.await()
            sdk.purchaseUpdate(BillingSdkPurchaseUpdate(LifetimePurchaseUpdateResult.OK, listOf(observedRecord())))
            barrier.complete(true)
            assertTrue(request.await() is LifetimeAcknowledgementResult.Failed)
            assertTrue(sdk.ackTokens.isEmpty())
        }
    }

    @Test
    fun guardedAcknowledgementCannotDispatchAfterTimeout(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            val sdk = f.connectRecoveryClient()
            val op = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            val barrier = CompletableDeferred<Boolean>()
            val entered = CompletableDeferred<Unit>()
            val request = async(start = CoroutineStart.UNDISPATCHED) {
                f.manager.acknowledgePurchase(op) { entered.complete(Unit); barrier.await() }
            }
            entered.await()
            f.scheduler.fireNext()
            assertTrue(request.await() is LifetimeAcknowledgementResult.Failed)
            barrier.complete(true)
            assertTrue(sdk.ackTokens.isEmpty())
        }
    }

    @Test
    fun installedRecoveryObserverRequiresGuardAndBlocksPendingIngress(): Unit = runBlocking {
        withTimeout(2_000) {
            val f = fixture()
            var pending = true
            f.manager.installRecoveryObserver(object : BillingPurchaseRecoveryObserver {
                override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) = Unit
                override fun onAlreadyOwned() = Unit
                override fun hasPendingIngress() = pending
            })
            val sdk = f.connectRecoveryClient()
            val op = PurchaseAcknowledgementOperation("token-1", 1L, 1L)
            assertTrue(f.manager.acknowledgePurchase(op) is LifetimeAcknowledgementResult.Failed)
            assertTrue(f.manager.acknowledgePurchase(op) { true } is LifetimeAcknowledgementResult.Failed)
            assertTrue(sdk.ackTokens.isEmpty())
            pending = false
            val request = async(start = CoroutineStart.UNDISPATCHED) { f.manager.acknowledgePurchase(op) { true } }
            sdk.ackCallbacks.single()(LifetimeAcknowledgementResult.Acknowledged)
            assertEquals(LifetimeAcknowledgementResult.Acknowledged, request.await())
        }
    }

    @Test
    fun queuedPurchaseRechecksAuthorizationAtSdkDispatch(): Unit = runBlocking {
        val dispatcher = QueuedDispatcher()
        val f = fixture(dispatcher)
        f.factory.synchronousSetup = true
        val connected = async(start = CoroutineStart.UNDISPATCHED) { f.manager.connect() }
        dispatcher.runCurrent()
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { connected.await() })
        val client = f.factory.clients.single()
        val query = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryLifetimeProduct() }
        dispatcher.runCurrent()
        client.answerQuery()
        dispatcher.runCurrent()
        assertTrue(withTimeout(1_000) { query.await() } is BillingSdkProductQueryResult.Available)

        var authorized = true
        var launches = 0
        var checks = 0
        val guard = { checks++; authorized }
        val blocked = async(start = CoroutineStart.UNDISPATCHED) {
            f.manager.launchLifetimePurchase("offer-1", guard) {
                launches++
                LifetimePurchaseLaunchResult.FLOW_STARTED
            }
        }
        assertEquals(0, checks)
        authorized = false
        dispatcher.runCurrent()
        assertEquals(LifetimePurchaseLaunchResult.REJECTED, withTimeout(1_000) { blocked.await() })
        assertEquals(1, checks)
        assertEquals(0, launches)

        authorized = true
        val allowed = async(start = CoroutineStart.UNDISPATCHED) {
            f.manager.launchLifetimePurchase("offer-1", guard) {
                launches++
                LifetimePurchaseLaunchResult.FLOW_STARTED
            }
        }
        dispatcher.runCurrent()
        assertEquals(LifetimePurchaseLaunchResult.FLOW_STARTED, withTimeout(1_000) { allowed.await() })
        assertEquals(2, checks)
        assertEquals(1, launches)
    }

    @Test
    fun purchaseDispatchRefusesPendingRecoveryAndGuardFailure(): Unit = runBlocking {
        val f = fixture()
        var pending = true
        assertTrue(f.manager.installRecoveryObserver(object : BillingPurchaseRecoveryObserver {
            override fun onPurchaseUpdate(update: BillingSdkPurchaseUpdate, forwardPresentation: () -> Unit) = Unit
            override fun onAlreadyOwned() = Unit
            override fun hasPendingIngress() = pending
        }))
        val connected = async(start = CoroutineStart.UNDISPATCHED) { f.manager.connect() }
        val client = f.factory.clients.single()
        client.lastListener().setupFinished(null)
        assertEquals(BillingConnectionResult.CONNECTED, withTimeout(1_000) { connected.await() })
        val query = async(start = CoroutineStart.UNDISPATCHED) { f.manager.queryLifetimeProduct() }
        client.answerQuery()
        assertTrue(withTimeout(1_000) { query.await() } is BillingSdkProductQueryResult.Available)
        var launches = 0
        val dispatch: (BillingSdkClient) -> LifetimePurchaseLaunchResult = {
            launches++
            LifetimePurchaseLaunchResult.FLOW_STARTED
        }
        assertEquals(LifetimePurchaseLaunchResult.REJECTED,
            f.manager.launchLifetimePurchase("offer-1", { true }, dispatch))
        pending = false
        assertEquals(LifetimePurchaseLaunchResult.REJECTED,
            f.manager.launchLifetimePurchase("offer-1", { error("authorization unavailable") }, dispatch))
        assertEquals(0, launches)
        assertEquals(LifetimePurchaseLaunchResult.FLOW_STARTED,
            f.manager.launchLifetimePurchase("offer-1", { true }, dispatch))
        assertEquals(1, launches)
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
        var recoveryInvocationFailure: Exception? = null
        val ownedCallbacks = mutableListOf<(BillingSdkOwnedPurchaseQueryResult) -> Unit>()
        val ackCallbacks = mutableListOf<(LifetimeAcknowledgementResult) -> Unit>()
        val ackTokens = mutableListOf<String>()
        override fun queryOwnedPurchases(callback: (BillingSdkOwnedPurchaseQueryResult) -> Unit) {
            recoveryInvocationFailure?.let { throw it }
            ownedCallbacks.add(callback)
        }
        override fun acknowledgePurchase(token: String, callback: (LifetimeAcknowledgementResult) -> Unit) {
            recoveryInvocationFailure?.let { throw it }
            ackTokens.add(token)
            ackCallbacks.add(callback)
        }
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
