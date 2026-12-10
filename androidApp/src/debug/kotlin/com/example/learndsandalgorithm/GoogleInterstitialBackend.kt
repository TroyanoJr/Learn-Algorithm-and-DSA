package com.example.learndsandalgorithm

import androidx.activity.ComponentActivity
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback

internal class GoogleInterstitialBackend(
    private val identifiers: AdvertisingSdkIdentifiers = DebugGoogleAdvertisingIds.value
) : FullscreenAdBackend<ComponentActivity, InterstitialAd> {
    init { require(identifiers == DebugGoogleAdvertisingIds.value) { "Debug backend requires official test IDs" } }
    override fun load(callback: (Result<InterstitialAd>) -> Unit) {
        InterstitialAd.load(AdRequest.Builder(identifiers.interstitialUnitId).build(),
            object : AdLoadCallback<InterstitialAd> {
                override fun onAdLoaded(ad: InterstitialAd) = callback(Result.success(ad))
                override fun onAdFailedToLoad(adError: LoadAdError) =
                    callback(Result.failure(IllegalStateException(adError.message)))
            })
    }

    override fun show(ad: InterstitialAd, host: ComponentActivity, reward: (String) -> Unit, terminal: (String) -> Unit) {
        ad.adEventCallback = object : InterstitialAdEventCallback {
            override fun onAdDismissedFullScreenContent() = terminal("Interstitial dismissed")
            override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) =
                terminal("Interstitial failed: ${fullScreenContentError.message}")
        }
        ad.show(host)
    }
}
