package com.example.learndsandalgorithm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun PlatformApp() {
    val context = LocalContext.current
    val advertising = AndroidReleaseAdvertisingProcess.foundation
    SideEffect {
        AndroidBillingConnectionOwner.bindPurchaseGate(context.applicationContext, advertising.fullscreen)
    }
    App(advertising = advertising)
}
