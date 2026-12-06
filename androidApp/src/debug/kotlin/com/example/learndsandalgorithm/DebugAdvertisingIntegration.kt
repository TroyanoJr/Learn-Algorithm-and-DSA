package com.example.learndsandalgorithm

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** This graph is used only by explicit Debug test-ad controls. */
internal class DebugAdvertisingProcess(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val foundation = DebugConsentProcess.foundation
    private val coordinator = AdvertisingCoordinator(AdvertisingConfiguration.ENABLED, AdvertisingPlatform.SUPPORTED,
        AdvertisingConsent.UNKNOWN, CommercialEntitlementProvider { CommercialEntitlement.VERIFIED_NON_PREMIUM },
        foundation.fullscreen, foundation.requestPermission)
    val initializer = googleAdvertisingInitializer(context.applicationContext, coordinator)
    private val initialized = { initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED }
    val rewarded = FullscreenAdController(coordinator, foundation.fullscreen, initialized, DebugConsentProcess::host,
        GoogleRewardedBackend(), scope, SystemClock::elapsedRealtime)
    val interstitial = FullscreenAdController(coordinator, foundation.fullscreen, initialized, DebugConsentProcess::host,
        GoogleInterstitialBackend(), scope, SystemClock::elapsedRealtime, AdFormat.INTERSTITIAL)
    private val mutableResult = MutableStateFlow("")
    val result = mutableResult.asStateFlow()

    fun initialize() { scope.launch { mutableResult.value = "Initialization: ${initializer.initializeIfAllowed()}" } }
    fun loadRewarded() { scope.launch { rewarded.load() } }
    fun showRewarded() { scope.launch { rewarded.show() } }
    fun loadInterstitial() { scope.launch { interstitial.load() } }
    fun showInterstitial() { scope.launch { interstitial.show() } }
}

private object DebugAdvertisingOwner {
    private var instance: DebugAdvertisingProcess? = null
    fun get(context: Context) = instance ?: DebugAdvertisingProcess(context.applicationContext).also { instance = it }
}

internal fun debugAdvertisingProcess(context: Context): DebugAdvertisingProcess = DebugAdvertisingOwner.get(context.applicationContext)

@Composable
internal fun DebugAdvertisingSettings(applicationAdvertising: DebugApplicationAdvertisingProcess) {
    val context = LocalContext.current
    val process = remember { debugAdvertisingProcess(context) }
    val initialization by process.initializer.observedState.collectAsState()
    val rewarded by process.rewarded.state.collectAsState()
    val interstitial by process.interstitial.state.collectAsState()
    val result by process.result.collectAsState()
    val cutoverStatus by applicationAdvertising.cutoverStatus.collectAsState()
    val applicationReady by applicationAdvertising.ready.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    val orange = Color(0xFFFA6E13)
    @Composable fun action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
        Text(label, color = if (enabled) orange else Color.Gray,
            modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(16.dp))
    }
    Column {
        action("Advertising validation · Debug") { expanded = !expanded }
        if (expanded) {
            Text("Official test ads only · no educational rewards", color = Color.LightGray, modifier = Modifier.padding(16.dp))
            Text(cutoverStatus, color = Color.LightGray, modifier = Modifier.padding(horizontal = 16.dp))
            Text("Clean Debug accounting requires no existing advertising records and does not enable commercial ads.",
                color = Color.LightGray, modifier = Modifier.padding(horizontal = 16.dp))
            action("Authorize clean Debug accounting", enabled = !applicationReady) { applicationAdvertising.authorizeCleanDebugInitialization() }
            Text("Initialization: $initialization\nRewarded: ${rewarded.availability} · ${rewarded.result}\nInterstitial: ${interstitial.availability} · ${interstitial.result}\nReward callback: ${rewarded.lastReward ?: "none"}\n$result",
                color = Color.LightGray, modifier = Modifier.padding(horizontal = 16.dp))
            action("Initialize test advertising", initialization == SdkInitializationState.NOT_INITIALIZED, process::initialize)
            val initialized = initialization == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED
            action("Load Rewarded test ad", initialized && rewarded.availability == AdAvailability.UNAVAILABLE, process::loadRewarded)
            action("Show Rewarded test ad", rewarded.availability == AdAvailability.READY, process::showRewarded)
            action("Load Interstitial test ad", initialized && interstitial.availability == AdAvailability.UNAVAILABLE, process::loadInterstitial)
            action("Show Interstitial test ad", interstitial.availability == AdAvailability.READY, process::showInterstitial)
        }
    }
}
