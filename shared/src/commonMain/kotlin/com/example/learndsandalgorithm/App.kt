package com.example.learndsandalgorithm

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.tooling.preview.Preview
import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.core.platform.rememberMonetizationStorage
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.data.repository.MonetizationClock
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import com.example.learndsandalgorithm.presentation.navigation.AppNavigation
import com.example.learndsandalgorithm.presentation.home.HomeViewModel

data class AppMonetizationConfiguration(val storage: MonetizationStorage, val clock: MonetizationClock,
    val premium: PremiumEntitlementProvider, val enforceAccess: Boolean)

private class AppDependencies(storage: MonetizationStorage, configuration: AppMonetizationConfiguration?) : ViewModel() {
    val container = if (configuration == null) AppContainer(storage) else AppContainer(configuration.storage,
        configuration.enforceAccess, configuration.clock, configuration.premium)
    val homeViewModel = HomeViewModel(
        contentRepository = container.contentRepository,
        progressRepository = container.progressRepository,
        quizAvailability = container.quizAvailability,
        lessonAccessService = container.lessonAccessService
    )
    fun close() {
        homeViewModel.dispose()
        container.lessonAccessService.close()
    }
    override fun onCleared() { close(); super.onCleared() }
}

@Composable
@Preview
fun App(configuration: AppMonetizationConfiguration? = null, instanceKey: String = "normal",
    settingsExtraContent: (@Composable () -> Unit)? = null) {
    MaterialTheme {
        val monetizationStorage = rememberMonetizationStorage()
        val dependencies: AppDependencies = if (configuration == null) viewModel(key = instanceKey) {
            AppDependencies(monetizationStorage, null)
        } else remember(instanceKey) { AppDependencies(monetizationStorage, configuration) }
        if (configuration != null) DisposableEffect(dependencies) { onDispose { dependencies.close() } }
        val container = dependencies.container
        AppNavigation(
            homeViewModel = dependencies.homeViewModel,
            contentRepository = container.contentRepository,
            progressRepository = container.progressRepository,
            quizAvailability = container.quizAvailability,
            lessonAccessService = container.lessonAccessService,
            monetizationRepository = container.monetizationRepository,
            playbackPreferences = container.playbackPreferences,
            settingsExtraContent = settingsExtraContent
        )
    }
}
