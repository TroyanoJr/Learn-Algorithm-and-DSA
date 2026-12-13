package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.flow.StateFlow
import com.example.learndsandalgorithm.core.billing.PremiumBillingActions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.key
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.tooling.preview.Preview
import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.ConfirmedLessonSink
import com.example.learndsandalgorithm.core.advertising.LearnRewardedAcquisition
import com.example.learndsandalgorithm.core.advertising.LearnInterstitialProcess
import com.example.learndsandalgorithm.core.advertising.PracticeCompletionBridge
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptEvents
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptIdentitySource
import com.example.learndsandalgorithm.core.platform.rememberMonetizationStorage
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.data.repository.MonetizationClock
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import com.example.learndsandalgorithm.presentation.navigation.AppNavigation
import com.example.learndsandalgorithm.presentation.home.HomeViewModel

data class AppMonetizationConfiguration(val storage: MonetizationStorage, val clock: MonetizationClock,
    val premium: PremiumEntitlementProvider, val enforceAccess: Boolean)

private class AppDependencies(storage: MonetizationStorage, configuration: AppMonetizationConfiguration?, advertising: AdvertisingFoundation?,
    private val processContainer: AppContainer?, premiumProvider: PremiumEntitlementProvider?) : ViewModel() {
    val container = processContainer ?: if (configuration == null) AppContainer(storage,
        premiumProvider = premiumProvider ?: PremiumEntitlementProvider { false }, advertisingOverride = advertising) else AppContainer(configuration.storage,
        configuration.enforceAccess, configuration.clock, configuration.premium, advertisingOverride = advertising)
    val homeViewModel = HomeViewModel(
        contentRepository = container.contentRepository,
        progressRepository = container.progressRepository,
        quizAvailability = container.quizAvailability,
        lessonAccessService = container.lessonAccessService
    )
    fun close() {
        homeViewModel.dispose()
        if (processContainer == null) container.lessonAccessService.close()
    }
    override fun onCleared() { close(); super.onCleared() }
}

@Composable
@Preview
fun App(configuration: AppMonetizationConfiguration? = null, instanceKey: String = "normal", advertising: AdvertisingFoundation? = null,
    settingsExtraContent: (@Composable () -> Unit)? = null, confirmedLessonSink: ConfirmedLessonSink? = null,
    rewardedAcquisition: LearnRewardedAcquisition? = null, interstitialProcess: LearnInterstitialProcess? = null,
    practiceCompletionBridge: PracticeCompletionBridge? = null, practiceAttemptEvents: PracticeAttemptEvents? = null,
    practiceAttemptIdentitySource: PracticeAttemptIdentitySource? = null,
    processContainer: AppContainer? = null, premiumProvider: PremiumEntitlementProvider? = null,
    entitlementObservation: StateFlow<CommercialEntitlement>? = null,
    premiumBilling: PremiumBillingActions? = null, compositionOwnedProcessContainer: Boolean = false) {
    require(configuration == null || processContainer == null) { "A simulation cannot replace the process container" }
    require(premiumProvider == null || (configuration == null && processContainer == null)) {
        "The platform provider belongs only to the normal app-owned container"
    }
    require(configuration == null || entitlementObservation == null) { "Simulation must not observe commercial Billing" }
    require(configuration == null || premiumBilling == null) { "Simulation must not use commercial Billing actions" }
    MaterialTheme {
        val monetizationStorage = rememberMonetizationStorage()
        val dependencies: AppDependencies = if (compositionOwnedProcessContainer) {
            requireNotNull(processContainer)
            remember(instanceKey, processContainer) { AppDependencies(monetizationStorage, null, advertising, processContainer, null) }
        } else if (configuration == null) viewModel(key = instanceKey) {
            AppDependencies(monetizationStorage, null, advertising, processContainer, premiumProvider)
        } else remember(instanceKey) { AppDependencies(monetizationStorage, configuration, advertising, null, null) }
        if (configuration != null || compositionOwnedProcessContainer) DisposableEffect(dependencies) { onDispose { dependencies.close() } }
        val container = dependencies.container
        key(dependencies) {
        AppNavigation(
            homeViewModel = dependencies.homeViewModel,
            contentRepository = container.contentRepository,
            progressRepository = container.progressRepository,
            quizAvailability = container.quizAvailability,
            lessonAccessService = container.lessonAccessService,
            monetizationRepository = container.monetizationRepository,
            playbackPreferences = container.playbackPreferences,
            settingsExtraContent = settingsExtraContent,
            confirmedLessonSink = confirmedLessonSink,
            rewardedAcquisition = rewardedAcquisition,
            interstitialProcess = interstitialProcess,
            practiceCompletionBridge = practiceCompletionBridge,
            practiceAttemptEvents = practiceAttemptEvents,
            practiceAttemptIdentitySource = practiceAttemptIdentitySource,
            fullscreenGate = container.advertising.fullscreen,
            entitlementObservation = entitlementObservation,
            premiumBilling = premiumBilling
        )
        }
    }
}
