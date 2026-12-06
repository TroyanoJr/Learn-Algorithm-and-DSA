package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.AdvertisingCoordinator
import com.example.learndsandalgorithm.core.advertising.AdvertisingEligibility
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.coroutines.CoroutineContext

internal enum class SdkInitializationState {
    NOT_INITIALIZED, INITIALIZING, COMPLETION_CALLBACK_RECEIVED, INVOCATION_FAILED
}

internal sealed interface InitializationResult {
    data class Blocked(val reason: AdvertisingEligibility) : InitializationResult
    data class State(val value: SdkInitializationState) : InitializationResult
}

/** Owns one SDK attempt. A synchronous exception is terminal because the SDK may have started.
 * A callback may arrive on any thread; it cannot override a terminal state. */
internal class SdkInitializationOwner {
    private val lock = Any()
    private var state = SdkInitializationState.NOT_INITIALIZED
    private val mutableState = MutableStateFlow(state)
    val observedState = mutableState.asStateFlow()

    fun snapshot(): SdkInitializationState = synchronized(lock) { state }

    fun start(context: CoroutineContext, invoke: (onComplete: () -> Unit) -> Unit): SdkInitializationState {
        synchronized(lock) {
            if (state != SdkInitializationState.NOT_INITIALIZED) return state
            context.ensureActive()
            // Commitment: after this transition the invocation must run even if the caller cancels.
            state = SdkInitializationState.INITIALIZING
            mutableState.value = state
        }
        try {
            invoke {
                synchronized(lock) {
                    if (state == SdkInitializationState.INITIALIZING) {
                        state = SdkInitializationState.COMPLETION_CALLBACK_RECEIVED
                        mutableState.value = state
                    }
                }
            }
        } catch (e: Exception) {
            synchronized(lock) {
                if (state == SdkInitializationState.INITIALIZING) {
                    state = SdkInitializationState.INVOCATION_FAILED
                    mutableState.value = state
                }
            }
            if (e is CancellationException) throw e
        }
        return snapshot()
    }
}

/** The Google SDK owner has process lifetime, independent of Activity and composition. */
private object ProcessGoogleSdkOwner {
    val owner = SdkInitializationOwner()
}

/** No application startup or UI code constructs or invokes this boundary. */
internal class AdvertisingSdkInitializer(
    private val coordinator: AdvertisingCoordinator,
    private val owner: SdkInitializationOwner,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val invoke: (onComplete: () -> Unit) -> Unit
) {
    suspend fun initializeIfAllowed(): InitializationResult = withContext(dispatcher) {
        // Eligibility is point-in-time: external providers and fullscreen ownership can
        // change after this check; their state cannot be atomically locked here.
        val eligibility = coordinator.eligibility()
        if (eligibility != AdvertisingEligibility.PERMITTED) return@withContext InitializationResult.Blocked(eligibility)
        // There are no suspension points between commitment and the invocation.
        InitializationResult.State(owner.start(currentCoroutineContext(), invoke))
    }

    fun state(): SdkInitializationState = owner.snapshot()
    val observedState get() = owner.observedState
}

internal fun googleAdvertisingInitializer(context: Context, coordinator: AdvertisingCoordinator): AdvertisingSdkInitializer {
    val applicationContext = context.applicationContext
    return AdvertisingSdkInitializer(coordinator, ProcessGoogleSdkOwner.owner) { complete ->
        MobileAds.initialize(applicationContext,
            InitializationConfig.Builder("ca-app-pub-3940256099942544~3347511713").build()) { complete() }
    }
}
