package com.example.learndsandalgorithm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.learndsandalgorithm.core.billing.PremiumBillingActions
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun PlatformApp() {
    BindReleaseConsentHost()
    val context = LocalContext.current
    val advertising = AndroidReleaseAdvertisingProcess.foundation
    val billing = remember(context.applicationContext) { AndroidBillingConnectionOwner.get(context.applicationContext) }
    var gateBound by remember(billing) { mutableStateOf(false) }
    SideEffect {
        gateBound = AndroidBillingConnectionOwner.bindPurchaseGate(context.applicationContext, advertising.fullscreen)
    }
    val premium = checkNotNull(billing.entitlementOwner)
    val process = remember(context.applicationContext) { ReleaseApplicationAdvertisingOwner.get(context.applicationContext) }
    val accountingReady by process.ready.collectAsState()
    val activity = context.releaseActivity()
    val consentState by remember(context.applicationContext) { ReleaseConsentProcess.controller(context.applicationContext).state }.collectAsState()
    val entitlementState by billing.entitlementSource.state.collectAsState()
    LaunchedEffect(accountingReady, activity, consentState, entitlementState) {
        if (accountingReady && activity != null) process.refreshAdvertising()
    }
    DisposableEffect(activity) {
        if (activity != null) process.attach(activity)
        onDispose { }
    }
    val commerce = remember(billing, gateBound) {
        val coordinator = billing.purchaseOwner?.coordinator()
        val recovery = billing.recoveryOwner
        if (!gateBound || coordinator == null || recovery == null) null else PremiumBillingActions(
            // No real payment while the signing key and commercial authority are unconfigured.
            purchaseEnabled = AndroidCommercialActivation.purchasesEnabled,
            connection = billing.connectionManager.snapshot,
            snapshot = coordinator.snapshot,
            recovery = recovery.checkStatus,
            entitlement = premium,
            refresh = {
                billing.connectionManager.connect()
                coordinator.refreshProduct()
            },
            // The process owner rechecks commercial authorization before SDK invocation.
            launch = { coordinator.purchase() },
            restore = billing::requestRestoration,
            diagnostics = (billing.connectionManager as? AndroidBillingConnectionManager)?.productDiagnostic
                ?.takeIf { AndroidCommercialActivation.billingDiagnosticsEnabled }
        )
    }
    App(advertising = advertising, processContainer = process.container,
        settingsExtraContent = { ReleasePrivacySettings() },
        confirmedLessonSink = if (accountingReady) process.lessons else null,
        interstitialProcess = if (accountingReady) process.interstitial else null,
        rewardedAcquisition = if (accountingReady) process.rewarded else null,
        practiceCompletionBridge = if (accountingReady) process.practiceBridge else null,
        practiceAttemptEvents = if (accountingReady) process.practiceDispatcher else null,
        practiceAttemptIdentitySource = if (accountingReady) process.practiceIdentity else null,
        entitlementObservation = billing.entitlementSource.state, premiumBilling = commerce)
}
