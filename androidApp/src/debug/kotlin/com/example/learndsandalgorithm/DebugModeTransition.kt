package com.example.learndsandalgorithm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class DebugAdvertisingMode { NORMAL, SIMULATION_ONLY, INTEGRATED_TEST_ADS, TRANSITIONING, RECOVERY_REQUIRED }
internal data class DebugModeState(val mode: DebugAdvertisingMode, val error: String? = null)

internal interface DebugModeOperations {
    suspend fun safe(): Boolean
    suspend fun suspendNormal(): Boolean
    suspend fun resumeNormal(): Boolean
    suspend fun activate(): Boolean
    suspend fun deactivate(): Boolean
    suspend fun setRewarded(enabled: Boolean): Boolean
    fun graphActive(): Boolean
    fun graphNeedsDeactivation(): Boolean
    fun rewardedEnabled(): Boolean
    fun normalSuspended(): Boolean
}

/** Serializes mode publication and restores only confirmed component states. */
internal class DebugModeTransition(private val ops: DebugModeOperations, private val lock: Mutex) {
    private val mutable = MutableStateFlow(DebugModeState(DebugAdvertisingMode.NORMAL))
    val state = mutable.asStateFlow()
    private fun publish(mode: DebugAdvertisingMode, error: String? = null) { mutable.value = DebugModeState(mode, error) }

    private suspend fun restore(target: DebugAdvertisingMode): Boolean {
        if (!ops.safe()) return false
        if (target != DebugAdvertisingMode.INTEGRATED_TEST_ADS) {
            if (ops.rewardedEnabled() && !ops.setRewarded(false)) return false
            if (ops.graphNeedsDeactivation() && !ops.deactivate()) return false
        }
        if (target == DebugAdvertisingMode.NORMAL) {
            if (!ops.resumeNormal()) return false
            return !ops.normalSuspended() && !ops.graphActive() && !ops.rewardedEnabled()
        }
        if (!ops.normalSuspended() && !ops.suspendNormal()) return false
        if (target == DebugAdvertisingMode.INTEGRATED_TEST_ADS) {
            if (!ops.graphActive() && ops.graphNeedsDeactivation() && !ops.deactivate()) return false
            if (!ops.graphActive() && !ops.activate()) return false
            if (!ops.rewardedEnabled() && !ops.setRewarded(true)) return false
            return ops.normalSuspended() && ops.graphActive() && ops.rewardedEnabled()
        }
        return ops.normalSuspended() && !ops.graphActive() && !ops.rewardedEnabled()
    }

    suspend fun transition(target: DebugAdvertisingMode): Boolean {
        require(target in setOf(DebugAdvertisingMode.NORMAL, DebugAdvertisingMode.SIMULATION_ONLY, DebugAdvertisingMode.INTEGRATED_TEST_ADS))
        if (!lock.tryLock()) return false
        try {
        val original = mutable.value.mode
        if (original == DebugAdvertisingMode.TRANSITIONING || original == DebugAdvertisingMode.RECOVERY_REQUIRED) return false
        if (original == target) return true
        if (!ops.safe()) { publish(original, "An advertising or Practice operation is unresolved"); return false }
        publish(DebugAdvertisingMode.TRANSITIONING)
        return try {
            if (restore(target)) { publish(target); true }
            else {
                val rolledBack = withContext(NonCancellable) { restore(original) }
                if (rolledBack) publish(original, "Mode transition was refused")
                else publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Mode transition and restoration could not be confirmed")
                false
            }
        } catch (e: CancellationException) {
            val restored = withContext(NonCancellable) { runCatching { restore(original) }.getOrDefault(false) }
            if (restored) publish(original, "Mode transition cancelled") else publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Cancelled transition needs recovery")
            throw e
        } catch (_: Exception) {
            val restored = withContext(NonCancellable) { runCatching { restore(original) }.getOrDefault(false) }
            if (restored) publish(original, "Mode transition failed") else publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Mode restoration could not be confirmed")
            false
        }
        } finally { lock.unlock() }
    }

    suspend fun recover(): Boolean {
        if (!lock.tryLock()) return false
        try {
        if (mutable.value.mode != DebugAdvertisingMode.RECOVERY_REQUIRED) return false
        publish(DebugAdvertisingMode.TRANSITIONING)
        return try {
            val restored = withContext(NonCancellable) { restore(DebugAdvertisingMode.NORMAL) }
            if (restored) publish(DebugAdvertisingMode.NORMAL) else publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Resolve the active presentation or accounting before retrying")
            restored
        } catch (e: CancellationException) {
            publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Mode recovery was cancelled")
            throw e
        } catch (_: Exception) {
            publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Mode recovery could not be confirmed")
            false
        }
        } finally { lock.unlock() }
    }

    suspend fun observationLost() = lock.withLock {
        if (mutable.value.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS)
            publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Isolated lifecycle observation was lost")
    }

    suspend fun reset(action: suspend () -> Boolean): Boolean {
        if (state.value.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS && !transition(DebugAdvertisingMode.SIMULATION_ONLY)) return false
        if (!lock.tryLock()) return false
        try {
            val original = state.value.mode
            if (original != DebugAdvertisingMode.NORMAL && original != DebugAdvertisingMode.SIMULATION_ONLY) return false
            if (!ops.safe()) return false
            publish(DebugAdvertisingMode.TRANSITIONING)
            return try {
                val completed = action()
                publish(original, if (completed) null else "Policy reset was refused")
                completed
            } catch (e: CancellationException) {
                publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Policy reset was cancelled")
                throw e
            } catch (_: Exception) {
                publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Policy reset could not be confirmed")
                false
            }
        } finally { lock.unlock() }
    }

    suspend fun applyScenario(action: suspend () -> Unit): Boolean {
        if (!transition(DebugAdvertisingMode.SIMULATION_ONLY)) return false
        if (!lock.tryLock()) return false
        try {
            if (state.value.mode != DebugAdvertisingMode.SIMULATION_ONLY || !ops.safe()) return false
            publish(DebugAdvertisingMode.TRANSITIONING)
            return try {
                action()
                publish(DebugAdvertisingMode.SIMULATION_ONLY)
                true
            } catch (e: CancellationException) {
                publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Scenario application was cancelled")
                throw e
            } catch (_: Exception) {
                publish(DebugAdvertisingMode.RECOVERY_REQUIRED, "Scenario application could not be confirmed")
                false
            }
        } finally { lock.unlock() }
    }
}
