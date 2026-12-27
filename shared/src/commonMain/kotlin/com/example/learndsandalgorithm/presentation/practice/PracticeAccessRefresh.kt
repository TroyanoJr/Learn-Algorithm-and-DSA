package com.example.learndsandalgorithm.presentation.practice

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** Only selection surfaces use this signal. Never cancel/re-authorize an in-flight quiz. */
@Composable
internal fun rememberPracticeAccessRefresh(repository: MonetizationRepository,
    observation: StateFlow<CommercialEntitlement>?, enabled: Boolean): Long {
    if (!enabled) return 0L
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    val observed = observation?.collectAsState()?.value
    var generation by remember(repository) { mutableStateOf(0L) }
    LaunchedEffect(repository, enabled, lifecycleState, observed) {
        if (!enabled || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        generation++
        while (true) {
            val snapshot = try { repository.entitlementSnapshot() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { break }
            val expiry = snapshot.activeLessonPasses.values.minOrNull() ?: break
            val remaining = expiry - snapshot.evaluatedAtMillis
            if (remaining > 0) delay(remaining.coerceIn(1L, 60_000L))
            // Avoid reloading the full catalog every minute; check the clock for expiry only.
            val now = try { repository.currentTimeMillis() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { break }
            if (now >= expiry) generation++
        }
    }
    return generation
}
