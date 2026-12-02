package com.example.learndsandalgorithm.core.platform

import androidx.compose.runtime.Composable
import com.example.learndsandalgorithm.data.repository.MonetizationStorage

@Composable
expect fun rememberMonetizationStorage(): MonetizationStorage
