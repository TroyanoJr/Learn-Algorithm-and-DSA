package com.example.learndsandalgorithm.core.platform

import androidx.compose.runtime.Composable

interface Platform {
    val name: String
}

internal fun formatInstalledVersion(name: String?, code: Long): String? = name?.let { "$it ($code)" }

expect fun getPlatform(): Platform

@Composable
expect fun applicationVersion(): String?

@Composable
expect fun LandscapeOrientationEffect(enabled: Boolean)

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)
