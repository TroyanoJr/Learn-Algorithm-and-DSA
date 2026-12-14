package com.example.learndsandalgorithm

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One isolated environment and callback owner per process, including Activity recreation. */
internal class IntegratedDebugOwner(context: Context) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foundation = DebugConsentProcess.foundation
    private val ads = debugAdvertisingProcess(app)
    private val normalAdvertising = DebugApplicationAdvertisingOwner.get(app)
    val environment = MonetizationDebugEnvironment(ContentRepositoryImpl())
    private val mutableGraph = MutableStateFlow(DebugInterstitialGraph(app, environment))
    val graph = mutableGraph.asStateFlow()
    val interstitialGraph get() = mutableGraph.value
    val boundaries = DebugPolicyBoundaryRelay(interstitialGraph.boundaries)
    private val onMain = { Looper.myLooper() == Looper.getMainLooper() }
    private var rewardAdmission: () -> Boolean = { false }
    private val authority = AndroidAdInvocationAuthority(
        foundation, { null }, { DebugConsentProcess.controller(app).canRequestNow() },
        DebugConsentProcess::host, onMain,
        verifiedProvider = CommercialEntitlementProvider {
            if (environment.premium.unavailable) CommercialEntitlement.UNKNOWN
            else if (environment.premium.enabled) CommercialEntitlement.VERIFIED_PREMIUM
            else CommercialEntitlement.VERIFIED_NON_PREMIUM
        },
        verifiedNonPremiumNow = { !environment.premium.enabled && !environment.premium.unavailable }
    )
    private val gateway = TestRewardedSdkGateway(GoogleRewardedBackend(),
        { ads.initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED }, onMain, SystemClock::elapsedRealtime,
        { action ->
            val host = DebugConsentProcess.host()
            host != null && rewardAdmission() && authority.runRewarded(host,
                { rewardAdmission() && DebugConsentProcess.host() === host }, action)
        })
    val acquisition = DebugLearnRewardedAcquisition(environment, gateway, foundation.fullscreen, DebugConsentProcess::host,
        { foundation.requestPermission.requestPermission() == AdvertisingConsent.GRANTED && DebugConsentProcess.controller(app).canRequestNow() },
        { host, current, action -> authority.runRewarded(host, current, action) }, scope,
        tracking = object : RewardedTrackingBoundary {
            override suspend fun beforeInvocation(ids: RewardedIds) = interstitialGraph.rewardedTracking.beforeInvocation(ids)
            override suspend fun neverInvoked(ids: RewardedIds) = interstitialGraph.rewardedTracking.neverInvoked(ids)
            override suspend fun terminal(ids: RewardedIds, result: PresentationTerminal) =
                interstitialGraph.rewardedTracking.terminal(ids, result)
        }, admission = { rewardAdmission() })
    private val modeLock = Mutex()
    private val transitions = DebugModeTransition(object : DebugModeOperations {
        override suspend fun safe() = !acquisition.blocksChanges &&
            withTimeoutOrNull(1_000L) { interstitialGraph.safeForModeChange() } == true
        override suspend fun suspendNormal() = normalAdvertising.suspendForSimulation()
        override suspend fun resumeNormal() = normalAdvertising.resumeAfterSimulation()
        override suspend fun activate() = interstitialGraph.activate()
        override suspend fun deactivate() = interstitialGraph.deactivate()
        override suspend fun setRewarded(enabled: Boolean): Boolean {
            var changed = false
            interstitialGraph.interstitial.continueNavigationIfIdle {
                if (!acquisition.blocksChanges) changed = acquisition.setEnabled(enabled)
            }
            return changed
        }
        override fun graphActive() = interstitialGraph.active.value && interstitialGraph.boundaries.observationIsReliable()
        override fun graphNeedsDeactivation() = interstitialGraph.needsDeactivation
        override fun rewardedEnabled() = acquisition.integratedEnabled
        override fun normalSuspended() = normalAdvertising.simulationSuspensionConfirmed
    }, modeLock)
    val mode = transitions.state
    init {
        rewardAdmission = { mode.value.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS && interstitialGraph.boundaries.observationIsReliable() }
        watchGraph(interstitialGraph)
    }
    private fun watchGraph(graph: DebugInterstitialGraph) {
        scope.launch {
            graph.observationReliable.collect { reliable ->
                if (!reliable && interstitialGraph === graph) transitions.observationLost()
            }
        }
    }
    suspend fun setSimulation(value: Boolean) = transitions.transition(if (value) DebugAdvertisingMode.SIMULATION_ONLY else DebugAdvertisingMode.NORMAL)
    suspend fun enableIntegrated() = transitions.transition(DebugAdvertisingMode.INTEGRATED_TEST_ADS)
    suspend fun disableIntegrated() = transitions.transition(DebugAdvertisingMode.SIMULATION_ONLY)
    suspend fun recoverMode() = transitions.recover()

    /** Reset only the isolated policy graph, after preserving all live ownership and evidence. */
    suspend fun resetInterstitial(): Boolean = transitions.reset {
        val old = interstitialGraph
        if (acquisition.blocksChanges || withTimeoutOrNull(1_000L) { old.safeForModeChange() } != true) return@reset false
        val replacement = DebugInterstitialGraph(app, environment)
        var replaced = false
        withContext(NonCancellable) {
            old.interstitial.continueNavigationIfIdle {
                if (!acquisition.blocksChanges && acquisition.retire() && boundaries.replace(replacement.boundaries)) {
                    mutableGraph.value = replacement
                    replaced = true
                }
            }
            if (replaced) { watchGraph(replacement); old.close() } else replacement.close()
        }
        replaced
    }
    suspend fun applyScenario(scenario: DebugScenario): Boolean = transitions.applyScenario {
        var retired = false
        interstitialGraph.interstitial.continueNavigationIfIdle {
            if (!acquisition.blocksChanges) retired = acquisition.retire()
        }
        check(retired) { "An advertising operation is still unresolved" }
        environment.apply(scenario)
    }
}

internal object IntegratedDebugOwnerHolder {
    private var owner: IntegratedDebugOwner? = null
    @Synchronized fun get(context: Context): IntegratedDebugOwner = owner ?: IntegratedDebugOwner(context).also { owner = it }
}
