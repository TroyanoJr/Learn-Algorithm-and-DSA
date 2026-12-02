package com.example.learndsandalgorithm

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.tooling.preview.Preview
import com.example.learndsandalgorithm.core.AppContainer
import com.example.learndsandalgorithm.core.platform.rememberMonetizationStorage
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.presentation.navigation.AppNavigation
import com.example.learndsandalgorithm.presentation.home.HomeViewModel

private class AppDependencies(storage: MonetizationStorage) : ViewModel() {
    val container = AppContainer(storage)
    val homeViewModel = HomeViewModel(
        contentRepository = container.contentRepository,
        progressRepository = container.progressRepository,
        quizAvailability = container.quizAvailability,
        lessonAccessService = container.lessonAccessService
    )
    override fun onCleared() {
        homeViewModel.dispose()
        container.lessonAccessService.close()
        super.onCleared()
    }
}

@Composable
@Preview
fun App() {
    MaterialTheme {
        val monetizationStorage = rememberMonetizationStorage()
        val dependencies: AppDependencies = viewModel { AppDependencies(monetizationStorage) }
        val container = dependencies.container
        AppNavigation(
            homeViewModel = dependencies.homeViewModel,
            contentRepository = container.contentRepository,
            progressRepository = container.progressRepository,
            quizAvailability = container.quizAvailability,
            lessonAccessService = container.lessonAccessService,
            monetizationRepository = container.monetizationRepository,
            playbackPreferences = container.playbackPreferences
        )
    }
}
