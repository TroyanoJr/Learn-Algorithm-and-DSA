package com.example.learndsandalgorithm

import android.content.Context
import com.example.learndsandalgorithm.core.advertising.AdvertisingCoordinator
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig

/** Official Google sample identifiers. Never included in Release. */
internal object DebugGoogleAdvertisingIds {
    val value = AdvertisingSdkIdentifiers(
        appId = "ca-app-pub-3940256099942544~3347511713",
        rewardedUnitId = "ca-app-pub-3940256099942544/5224354917",
        interstitialUnitId = "ca-app-pub-3940256099942544/1033173712"
    )
}

/** Exactly one SDK initialization owner for this Debug process. */
private object ProcessGoogleSdkOwner {
    val owner = SdkInitializationOwner()
}

internal fun googleAdvertisingInitializer(context: Context, coordinator: AdvertisingCoordinator): AdvertisingSdkInitializer {
    val applicationContext = context.applicationContext
    val identifiers = DebugGoogleAdvertisingIds.value
    return AdvertisingSdkInitializer(coordinator, ProcessGoogleSdkOwner.owner) { complete ->
        MobileAds.initialize(applicationContext,
            InitializationConfig.Builder(identifiers.appId).build()) { complete() }
    }
}
