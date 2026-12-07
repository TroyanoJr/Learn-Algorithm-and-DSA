package com.example.learndsandalgorithm

import android.content.Context
import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.PurchasesUpdatedListener
import com.example.learndsandalgorithm.core.billing.BillingAvailability
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailure
import com.example.learndsandalgorithm.core.billing.BillingConnectionFailureReason
import com.example.learndsandalgorithm.core.billing.BillingConnectionManager
import com.example.learndsandalgorithm.core.billing.BillingConnectionResult
import com.example.learndsandalgorithm.core.billing.BillingConnectionSnapshot
import com.example.learndsandalgorithm.core.billing.BillingConnectionState
import com.example.learndsandalgorithm.core.billing.ReactiveBillingEntitlementSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.ArrayDeque

internal interface BillingSdkListener {
    fun setupFinished(failure: BillingConnectionFailure?)
    fun serviceDisconnected()
}

internal interface BillingSdkClient {
    fun startConnection(listener: BillingSdkListener)
    fun endConnection()
}

internal fun interface BillingSdkClientFactory {
    fun create(): BillingSdkClient
}

internal fun interface BillingTimeoutCancellation {
    fun cancel()
}

internal fun interface BillingTimeoutScheduler {
    fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation
}

/** SDK boundary used by the process manager; callbacks contain only setup and connection facts. */
internal class AndroidBillingSdkClientFactory(context: Context) : BillingSdkClientFactory {
    private val applicationContext = context.applicationContext

    override fun create(): BillingSdkClient {
        val client = BillingClient.newBuilder(applicationContext)
            .setListener(PurchasesUpdatedListener { _, _ ->
                // Purchase processing is intentionally deferred to a later batch.
            })
            .enablePendingPurchases(
                PendingPurchasesParams.newBuilder()
                    .enableOneTimeProducts()
                    .build()
            )
            .build()

        return object : BillingSdkClient {
            override fun startConnection(listener: BillingSdkListener) {
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(billingResult: com.android.billingclient.api.BillingResult) {
                        val failure = if (
                            billingResult.responseCode == BillingClient.BillingResponseCode.OK
                        ) null else failureForResponse(billingResult.responseCode)
                        listener.setupFinished(failure)
                    }

                    override fun onBillingServiceDisconnected() {
                        listener.serviceDisconnected()
                    }
                })
            }

            override fun endConnection() = client.endConnection()
        }
    }

    private fun failureForResponse(responseCode: Int): BillingConnectionFailure = when (responseCode) {
        BillingClient.BillingResponseCode.SERVICE_DISCONNECTED -> BillingConnectionFailure(
            BillingConnectionFailureReason.SERVICE_DISCONNECTED,
            recoverable = true
        )
        BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
        BillingClient.BillingResponseCode.BILLING_UNAVAILABLE -> BillingConnectionFailure(
            BillingConnectionFailureReason.PLAY_STORE_UNAVAILABLE,
            recoverable = true
        )
        BillingClient.BillingResponseCode.NETWORK_ERROR -> BillingConnectionFailure(
            BillingConnectionFailureReason.NETWORK_UNAVAILABLE,
            recoverable = true
        )
        BillingClient.BillingResponseCode.ERROR -> BillingConnectionFailure(
            BillingConnectionFailureReason.UNKNOWN,
            recoverable = true
        )
        else -> BillingConnectionFailure(
            BillingConnectionFailureReason.UNKNOWN,
            recoverable = false
        )
    }
}

internal class HandlerBillingTimeoutScheduler(
    private val handler: Handler = Handler(Looper.getMainLooper())
) : BillingTimeoutScheduler {
    override fun schedule(delayMillis: Long, action: () -> Unit): BillingTimeoutCancellation {
        val runnable = Runnable(action)
        check(handler.postDelayed(runnable, delayMillis)) {
            "Billing timeout scheduling was rejected"
        }
        return BillingTimeoutCancellation { handler.removeCallbacks(runnable) }
    }
}

/**
 * Process-owned, caller-reconnected manager. All state transitions and SDK calls run on the
 * supplied dispatcher; waiting for setup never holds a lock or blocks that dispatcher.
 */
internal class AndroidBillingConnectionManager(
    private val clientFactory: BillingSdkClientFactory,
    private val dispatcher: CoroutineDispatcher,
    private val timeoutScheduler: BillingTimeoutScheduler,
    private val setupTimeoutMillis: Long = 15_000L
) : BillingConnectionManager {
    private data class Attempt(
        val generation: Long,
        val client: BillingSdkClient,
        val result: CompletableDeferred<BillingConnectionResult>,
        var timeout: BillingTimeoutCancellation? = null
    )

    private val processScope = CoroutineScope(SupervisorJob() + dispatcher)
    private val mutableSnapshot = MutableStateFlow(
        BillingConnectionSnapshot(BillingConnectionState.DISCONNECTED, BillingAvailability.UNKNOWN, null)
    )
    override val snapshot: StateFlow<BillingConnectionSnapshot> = mutableSnapshot.asStateFlow()

    private val eventLock = Any()
    private val events = ArrayDeque<() -> Unit>()
    private var drainingEvents = false

    private var generation = 0L
    private var client: BillingSdkClient? = null
    private var uncertainTeardownClient: BillingSdkClient? = null
    private var activeAttempt: Attempt? = null

    init {
        require(setupTimeoutMillis > 0L)
    }

    override suspend fun connect(): BillingConnectionResult {
        val request = CompletableDeferred<CompletableDeferred<BillingConnectionResult>>()
        enqueue {
            try {
                request.complete(beginOrJoinAttempt())
            } catch (cancelled: CancellationException) {
                resetAfterCancellation(cancelled)
                request.completeExceptionally(cancelled)
            } catch (failure: Exception) {
                val attempt = activeAttempt
                if (attempt != null) {
                    terminateAttempt(
                        attempt,
                        failure as? CancellationException,
                        unknownRecoverableFailure(),
                        operationFailure = failure.takeUnless { it is CancellationException }
                    )
                    request.complete(attempt.result)
                } else if (failure is CancellationException) {
                    publishDisconnected()
                    request.completeExceptionally(failure)
                } else {
                    publishFailure(unknownRecoverableFailure())
                    request.complete(completed(BillingConnectionResult.FAILED))
                }
            }
        }
        // The request and attempt are owned by processScope, never by this caller's Job.
        return request.await().await()
    }

    private fun beginOrJoinAttempt(): CompletableDeferred<BillingConnectionResult> {
        if (uncertainTeardownClient != null) {
            publishFailure(uncertainTeardownFailure())
            return completed(BillingConnectionResult.UNAVAILABLE)
        }
        if (mutableSnapshot.value.state == BillingConnectionState.CONNECTED) {
            return completed(BillingConnectionResult.ALREADY_CONNECTED)
        }
        activeAttempt?.let { return it.result }

        val currentClient = client ?: try {
            clientFactory.create().also { client = it }
        } catch (cancelled: CancellationException) {
            publishDisconnected()
            return completedExceptionally(cancelled)
        } catch (_: Exception) {
            publishFailure(unknownRecoverableFailure())
            return completed(BillingConnectionResult.FAILED)
        }

        val attempt = Attempt(nextGeneration(), currentClient, CompletableDeferred())
        activeAttempt = attempt
        publishConnecting()

        try {
            attempt.timeout = timeoutScheduler.schedule(setupTimeoutMillis) {
                enqueue { finishTimedOutAttempt(attempt) }
            }
        } catch (cancelled: CancellationException) {
            terminateAttempt(attempt, cancelled, unknownRecoverableFailure())
            return attempt.result
        } catch (_: Exception) {
            terminateAttempt(attempt, null, unknownRecoverableFailure())
            return attempt.result
        }

        try {
            currentClient.startConnection(object : BillingSdkListener {
                override fun setupFinished(failure: BillingConnectionFailure?) {
                    enqueue { finishSetup(attempt, failure) }
                }

                override fun serviceDisconnected() {
                    enqueue { finishServiceDisconnection(attempt) }
                }
            })
        } catch (cancelled: CancellationException) {
            terminateAttempt(attempt, cancelled, unknownRecoverableFailure())
        } catch (_: Exception) {
            terminateAttempt(attempt, null, unknownRecoverableFailure())
        }
        return attempt.result
    }

    private fun finishSetup(attempt: Attempt, failure: BillingConnectionFailure?) {
        if (!isCurrent(attempt)) return

        val timeoutFailure = cancelTimeout(attempt)
        if (timeoutFailure != null) {
            terminateAttempt(
                attempt,
                timeoutFailure as? CancellationException,
                unknownRecoverableFailure(),
                operationFailure = timeoutFailure
            )
            return
        }
        if (failure != null) {
            terminateAttempt(attempt, null, failure)
            return
        }

        activeAttempt = null
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.CONNECTED,
            BillingAvailability.AVAILABLE,
            null
        )
        attempt.result.complete(BillingConnectionResult.CONNECTED)
    }

    private fun finishTimedOutAttempt(attempt: Attempt) {
        if (!isCurrent(attempt)) return

        attempt.timeout = null
        terminateAttempt(attempt, null, unknownRecoverableFailure())
    }

    private fun finishServiceDisconnection(attempt: Attempt) {
        if (generation != attempt.generation || client !== attempt.client) return

        val pending = activeAttempt
        if (pending != null && pending !== attempt) return
        activeAttempt = null
        nextGeneration()
        val timeoutFailure = pending?.let(::cancelTimeout)
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.DISCONNECTED,
            BillingAvailability.UNAVAILABLE,
            BillingConnectionFailure(
                BillingConnectionFailureReason.SERVICE_DISCONNECTED,
                recoverable = true
            )
        )
        when (timeoutFailure) {
            is Exception -> pending?.result?.completeExceptionally(timeoutFailure)
            else -> pending?.result?.complete(BillingConnectionResult.UNAVAILABLE)
        }
        // Keep this client open; the next explicit connect request starts a fresh attempt on it.
    }

    private fun isCurrent(attempt: Attempt): Boolean =
        generation == attempt.generation && activeAttempt === attempt && client === attempt.client

    override suspend fun disconnect() {
        val finished = CompletableDeferred<Unit>()
        enqueue {
            nextGeneration()
            if (uncertainTeardownClient != null) {
                publishFailure(uncertainTeardownFailure())
                finished.completeExceptionally(
                    IllegalStateException("BillingClient teardown remains uncertain until process restart")
                )
                return@enqueue
            }
            val attempt = activeAttempt
            activeAttempt = null
            val timeoutFailure = attempt?.let(::cancelTimeout)
            val oldClient = client
            client = null
            val teardownFailure = endClient(oldClient)
            if (teardownFailure == null) publishDisconnected()
            else publishFailure(uncertainTeardownFailure())
            attempt?.result?.complete(BillingConnectionResult.UNAVAILABLE)
            val terminalFailure = sequenceOf(timeoutFailure, teardownFailure)
                .filterNotNull()
                .firstOrNull { it is CancellationException }
                ?: timeoutFailure
                ?: teardownFailure
            when (val failure = terminalFailure) {
                is CancellationException -> finished.completeExceptionally(failure)
                is Exception -> finished.completeExceptionally(failure)
                else -> finished.complete(Unit)
            }
        }
        withContext(NonCancellable) { finished.await() }
    }

    private fun terminateAttempt(
        attempt: Attempt,
        cancellation: CancellationException?,
        failure: BillingConnectionFailure,
        operationFailure: Exception? = null
    ) {
        if (!isCurrent(attempt)) {
            return
        }
        activeAttempt = null
        nextGeneration()
        val timeoutFailure = cancelTimeout(attempt)
        val oldClient = client
        if (oldClient === attempt.client) client = null
        val teardownFailure = endClient(oldClient)
        val fatalCancellation = cancellation
            ?: operationFailure as? CancellationException
            ?: timeoutFailure as? CancellationException
            ?: teardownFailure as? CancellationException
        if (teardownFailure != null) {
            publishFailure(uncertainTeardownFailure())
            if (fatalCancellation != null) attempt.result.completeExceptionally(fatalCancellation)
            else attempt.result.completeExceptionally(teardownFailure)
        } else if (fatalCancellation != null) {
            publishDisconnected()
            attempt.result.completeExceptionally(fatalCancellation)
        } else {
            publishFailure(failure)
            val terminalFailure = operationFailure ?: timeoutFailure ?: teardownFailure
            if (terminalFailure != null) attempt.result.completeExceptionally(terminalFailure)
            else attempt.result.complete(BillingConnectionResult.FAILED)
        }
    }

    private fun cancelTimeout(attempt: Attempt): Exception? {
        val timeout = attempt.timeout ?: return null
        attempt.timeout = null
        return try {
            timeout.cancel()
            null
        } catch (failure: Exception) {
            failure
        }
    }

    private fun endClient(value: BillingSdkClient?): Exception? {
        if (value == null) return null
        return try {
            value.endConnection()
            null
        } catch (failure: Exception) {
            // Keep ownership and fail closed; there is no safe retry/closure proof in this adapter.
            uncertainTeardownClient = value
            failure
        }
    }

    private fun uncertainTeardownFailure() = BillingConnectionFailure(
        BillingConnectionFailureReason.UNKNOWN,
        recoverable = false
    )

    private fun publishDisconnected() {
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.DISCONNECTED,
            BillingAvailability.UNKNOWN,
            null
        )
    }

    private fun publishConnecting() {
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.CONNECTING,
            BillingAvailability.UNKNOWN,
            null
        )
    }

    private fun publishFailure(failure: BillingConnectionFailure) {
        mutableSnapshot.value = BillingConnectionSnapshot(
            BillingConnectionState.FAILED,
            BillingAvailability.UNAVAILABLE,
            failure
        )
    }

    private fun enqueue(event: () -> Unit) {
        val shouldDrain = synchronized(eventLock) {
            events.addLast(event)
            if (drainingEvents) false else {
                drainingEvents = true
                true
            }
        }
        if (shouldDrain) processScope.launch { drainEvents() }
    }

    private fun drainEvents() {
        while (true) {
            val event = synchronized(eventLock) {
                if (events.isEmpty()) {
                    drainingEvents = false
                    null
                } else events.removeFirst()
            } ?: return
            try {
                event()
            } catch (cancelled: CancellationException) {
                recoverUnexpectedEventFailure(cancelled)
            } catch (failure: Exception) {
                recoverUnexpectedEventFailure(failure)
            }
        }
    }

    private fun recoverUnexpectedEventFailure(failure: Exception) {
        val attempt = activeAttempt ?: return
        terminateAttempt(
            attempt,
            failure as? CancellationException,
            unknownRecoverableFailure()
        )
    }

    private fun resetAfterCancellation(cause: CancellationException) {
        val attempt = activeAttempt
        if (attempt != null) terminateAttempt(attempt, cause, unknownRecoverableFailure())
        else publishDisconnected()
    }

    private fun unknownRecoverableFailure() = BillingConnectionFailure(
        BillingConnectionFailureReason.UNKNOWN,
        recoverable = true
    )

    private fun completed(result: BillingConnectionResult) =
        CompletableDeferred(result)

    private fun completedExceptionally(cause: Exception) =
        CompletableDeferred<BillingConnectionResult>().also { it.completeExceptionally(cause) }

    private fun nextGeneration(): Long {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        return generation
    }
}

internal data class AndroidBillingGraph(
    val connectionManager: BillingConnectionManager,
    val entitlementSource: ReactiveBillingEntitlementSource
)

/** Lazy graph owner, separated so host recreation reuse is deterministic to verify. */
internal class BillingGraphOwner(private val createGraph: () -> AndroidBillingGraph) {
    @Volatile
    private var graph: AndroidBillingGraph? = null

    fun get(): AndroidBillingGraph = graph ?: synchronized(this) {
        graph ?: createGraph().also { graph = it }
    }
}

/** The application lifecycle requests one connection per foreground transition. */
internal class BillingForegroundConnectionLifecycle(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val timeoutScheduler: BillingTimeoutScheduler,
    private val dispatchForeground: (() -> Unit) -> Unit,
    private val connect: suspend () -> BillingConnectionResult,
    private val backgroundGraceMillis: Long = 700L
) {
    private class BackgroundTransition(val generation: Long) {
        var cancellation: BillingTimeoutCancellation? = null
        var invalidated = false
        var fired = false
    }

    private var startedHosts = 0
    private var foreground = false
    private var generation = 0L
    private var backgroundTransition: BackgroundTransition? = null

    init {
        require(backgroundGraceMillis > 0L)
    }

    fun hostStarted() {
        if (startedHosts == 0) {
            val previous = backgroundTransition
            backgroundTransition = null
            if (previous != null) {
                nextGeneration()
                previous.invalidated = true
            }
            startedHosts++
            var cancellation: CancellationException? = null
            if (previous?.cancellation != null) {
                try {
                    previous.cancellation?.cancel()
                } catch (failure: CancellationException) {
                    cancellation = failure
                }
            }
            if (!foreground) {
                foreground = true
                try {
                    dispatchForeground {
                        scope.launch(dispatcher) {
                            try { connect() }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { /* Billing failure cannot block application startup. */ }
                        }
                    }
                } catch (cancelled: CancellationException) {
                    foreground = false
                    throw cancelled
                } catch (_: Exception) {
                    // A later foreground transition can retry dispatch without blocking startup.
                    foreground = false
                }
            }
            cancellation?.let { throw it }
            return
        }
        startedHosts++
    }

    fun hostStopped() {
        if (startedHosts == 0) return
        startedHosts--
        if (startedHosts == 0 && foreground && backgroundTransition == null) {
            val transition = BackgroundTransition(nextGeneration())
            backgroundTransition = transition
            try {
                val cancellation = timeoutScheduler.schedule(backgroundGraceMillis) {
                    if (backgroundTransition === transition &&
                        generation == transition.generation &&
                        !transition.invalidated &&
                        startedHosts == 0
                    ) {
                        transition.fired = true
                        backgroundTransition = null
                        foreground = false
                        nextGeneration()
                    }
                }
                if (backgroundTransition === transition && !transition.fired && !transition.invalidated) {
                    transition.cancellation = cancellation
                } else if (transition.invalidated) {
                    cancellation.cancel()
                }
            } catch (cancelled: CancellationException) {
                if (backgroundTransition === transition) {
                    backgroundTransition = null
                    transition.invalidated = true
                    foreground = false
                    nextGeneration()
                }
                throw cancelled
            } catch (_: Exception) {
                // A later start remains idempotent through the process-owned manager.
                if (backgroundTransition === transition) {
                    backgroundTransition = null
                    transition.invalidated = true
                    foreground = false
                    nextGeneration()
                }
            }
        }
    }

    private fun nextGeneration(): Long {
        generation = if (generation == Long.MAX_VALUE) 1L else generation + 1L
        return generation
    }
}

/** Lazy singleton graph owner. Activities provide only application context and are not retained. */
internal object AndroidBillingConnectionOwner {
    @Volatile
    private var processOwner: BillingGraphOwner? = null

    fun get(context: Context): AndroidBillingGraph {
        val appContext = context.applicationContext
        val owner = processOwner ?: synchronized(this) {
            processOwner ?: BillingGraphOwner {
                AndroidBillingGraph(
                    connectionManager = AndroidBillingConnectionManager(
                        clientFactory = AndroidBillingSdkClientFactory(appContext),
                        dispatcher = Dispatchers.Main.immediate,
                        timeoutScheduler = HandlerBillingTimeoutScheduler()
                    ),
                    entitlementSource = ReactiveBillingEntitlementSource()
                )
            }.also { processOwner = it }
        }
        return owner.get()
    }
}

/** Process integration shared by Debug and Release; billing state is not wired into education. */
class BillingProcessApplication : Application(), Application.ActivityLifecycleCallbacks {
    private val connectionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var lifecycle: BillingForegroundConnectionLifecycle

    override fun onCreate() {
        super.onCreate()
        val graph = AndroidBillingConnectionOwner.get(applicationContext)
        lifecycle = BillingForegroundConnectionLifecycle(
            scope = connectionScope,
            dispatcher = Dispatchers.Main.immediate,
            timeoutScheduler = HandlerBillingTimeoutScheduler(),
            dispatchForeground = { task ->
                check(Handler(Looper.getMainLooper()).post(Runnable(task))) {
                    "Billing foreground dispatch was rejected"
                }
            },
            connect = { graph.connectionManager.connect() }
        )
        registerActivityLifecycleCallbacks(this)
    }

    override fun onActivityStarted(activity: Activity) = lifecycle.hostStarted()
    override fun onActivityStopped(activity: Activity) = lifecycle.hostStopped()
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
