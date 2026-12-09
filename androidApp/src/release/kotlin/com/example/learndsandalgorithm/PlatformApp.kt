package com.example.learndsandalgorithm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.example.learndsandalgorithm.core.billing.PremiumBillingActions
import com.example.learndsandalgorithm.core.billing.LifetimePurchaseOutcome
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun PlatformApp() {
    val context = LocalContext.current
    val advertising = AndroidReleaseAdvertisingProcess.foundation
    val billing = remember(context.applicationContext) { AndroidBillingConnectionOwner.get(context.applicationContext) }
    var gateBound by remember(billing) { mutableStateOf(false) }
    SideEffect {
        gateBound = AndroidBillingConnectionOwner.bindPurchaseGate(context.applicationContext, advertising.fullscreen)
    }
    val premium = checkNotNull(billing.entitlementOwner)
    val commerce = remember(billing, gateBound) {
        val coordinator = billing.purchaseOwner?.coordinator()
        val recovery = billing.recoveryOwner
        if (!gateBound || coordinator == null || recovery == null) null else PremiumBillingActions(
            // No real payment while the signing key and commercial authority are unconfigured.
            purchaseEnabled = false,
            connection = billing.connectionManager.snapshot,
            snapshot = coordinator.snapshot,
            recovery = recovery.checkStatus,
            entitlement = premium,
            refresh = {
                billing.connectionManager.connect()
                coordinator.refreshProduct()
            },
            // Deliberately no production dispatch. Activation must wire the final SDK authorization guard.
            launch = { LifetimePurchaseOutcome.LAUNCH_REJECTED },
            restore = billing::requestRestoration
        )
    }
    // Keep the existing release enforcement and disabled advertising configuration unchanged.
    App(advertising = advertising, premiumProvider = premium,
        entitlementObservation = billing.entitlementSource.state, premiumBilling = commerce)
}
