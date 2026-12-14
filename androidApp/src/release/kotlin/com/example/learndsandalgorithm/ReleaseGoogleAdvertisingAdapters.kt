package com.example.learndsandalgorithm

import android.content.Context
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import com.example.learndsandalgorithm.core.advertising.*
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.common.AdLoadCallback
import com.google.android.libraries.ads.mobile.sdk.common.AdRequest
import com.google.android.libraries.ads.mobile.sdk.common.FullScreenContentError
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAd
import com.google.android.libraries.ads.mobile.sdk.rewarded.RewardedAdEventCallback
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAd
import com.google.android.libraries.ads.mobile.sdk.interstitial.InterstitialAdEventCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch

/** Only the Release process owner may compose this adapter. Construction is inert.
 * The same authority must be used by PolicyInterstitialGateway and RewardedProcessOwner. */
internal class ReleaseGoogleAdvertisingAdapters(
    context: Context,
    private val coordinator: AdvertisingCoordinator,
    private val authority: AndroidAdInvocationAuthority<ComponentActivity>,
    private val host: () -> ComponentActivity?,
    private val scope: CoroutineScope,
    private val enabled: () -> Boolean
) {
    private val application = context.applicationContext
    private val ids = ReleaseAdvertisingIds.value
    private val onMain = { Looper.myLooper() == Looper.getMainLooper() }
    private companion object { val owner = SdkInitializationOwner() }
    private val initializer = AdvertisingSdkInitializer(coordinator, owner, Dispatchers.Main.immediate) { complete ->
        MobileAds.initialize(application, InitializationConfig.Builder(ids.appId).build()) { complete() }
    }
    val initialized: () -> Boolean = { enabled() && initializer.state() == SdkInitializationState.COMPLETION_CALLBACK_RECEIVED }
    val initializationState get() = initializer.observedState
    private fun authorizeLoad(action: () -> Unit): Boolean = authority.runPractice({ enabled() && onMain() }, action)
    suspend fun initializeIfAllowed(): InitializationResult {
        if (!enabled()) return InitializationResult.Blocked(AdvertisingEligibility.CONFIGURATION_DISABLED)
        return initializer.initializeIfAllowed(::authorizeLoad)
    }
    private suspend fun canLoad() = enabled() && coordinator.eligibility() == AdvertisingEligibility.PERMITTED
    private val rewardedLoader = CommercialAdLoader(initialized, onMain, ::canLoad, ::authorizeLoad,
        SystemClock::elapsedRealtime, request = { callback: (Result<RewardedAd>) -> Unit ->
            RewardedAd.load(AdRequest.Builder(ids.rewardedUnitId).build(), object : AdLoadCallback<RewardedAd> {
                override fun onAdLoaded(ad: RewardedAd) = callback(Result.success(ad))
                override fun onAdFailedToLoad(adError: LoadAdError) = callback(Result.failure(IllegalStateException(adError.message)))
            })
        })
    val rewarded = CommercialRewardedSdkGateway(rewardedLoader, initialized, onMain, authority::runRewarded,
        present = { ad: RewardedAd, activity: ComponentActivity, earned, terminal ->
            ad.adEventCallback = object : RewardedAdEventCallback {
                override fun onAdDismissedFullScreenContent() = terminal(PresentationTerminal.DISMISSED)
                override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = terminal(PresentationTerminal.FAILED)
            }
            ad.show(activity) { earned() }
        })
    private val interstitialLoader = CommercialAdLoader(initialized, onMain, ::canLoad, ::authorizeLoad,
        SystemClock::elapsedRealtime, request = { callback: (Result<InterstitialAd>) -> Unit ->
            InterstitialAd.load(AdRequest.Builder(ids.interstitialUnitId).build(), object : AdLoadCallback<InterstitialAd> {
                override fun onAdLoaded(ad: InterstitialAd) = callback(Result.success(ad))
                override fun onAdFailedToLoad(adError: LoadAdError) = callback(Result.failure(IllegalStateException(adError.message)))
            })
        })
    val interstitial = CommercialInterstitialController(interstitialLoader, initialized, onMain, host,
        present = { ad: InterstitialAd, activity, terminal ->
            ad.adEventCallback = object : InterstitialAdEventCallback {
                override fun onAdDismissedFullScreenContent() = terminal()
                override fun onAdFailedToShowFullScreenContent(fullScreenContentError: FullScreenContentError) = terminal()
            }
            ad.show(activity)
        }, dispatchTerminal = { terminal -> scope.launch(NonCancellable + Dispatchers.Main.immediate) { terminal() }; Unit },
        reloadScope = scope)
}
