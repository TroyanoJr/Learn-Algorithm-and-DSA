package com.example.learndsandalgorithm

import androidx.activity.ComponentActivity
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAd
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAdEventCallback
import com.example.learndsandalgorithm.core.advertising.PresentationTerminal

internal class GoogleRewardedBackend : FactRewardedBackend<ComponentActivity, RewardedAd> {
    override fun load(callback: (Result<RewardedAd>) -> Unit) {
        RewardedAd.load(AdRequest.Builder("ca-app-pub-3940256099942544/5224354917").build(),
            object : AdLoadCallback<RewardedAd> {
                override fun onAdLoaded(ad: RewardedAd) = callback(Result.success(ad))
                override fun onAdFailedToLoad(adError: LoadAdError) =
                    callback(Result.failure(IllegalStateException(adError.message)))
            })
    }

    override fun show(ad: RewardedAd, host: ComponentActivity, reward: (String) -> Unit, terminal: (String) -> Unit) {
        showWithFacts(ad, host, reward) { _, detail -> terminal(detail) }
    }

    override fun showWithFacts(ad: RewardedAd, host: ComponentActivity, reward: (String) -> Unit,
        terminal: (PresentationTerminal, String) -> Unit) {
        ad.adEventCallback = object : RewardedAdEventCallback {
            override fun onAdDismissedFullScreenContent() = terminal(PresentationTerminal.DISMISSED, "Rewarded dismissed")
            override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) =
                terminal(PresentationTerminal.FAILED, "Rewarded failed: ${fullScreenContentError.message}")
        }
        ad.show(host) { item -> reward("${item.amount} ${item.type}") }
    }
}
