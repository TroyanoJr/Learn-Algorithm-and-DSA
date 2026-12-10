package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.AdvertisingConsent
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.FullscreenOperation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal enum class PrivacyRequirement { UNKNOWN, REQUIRED, NOT_REQUIRED }
internal fun PrivacyRequirement.hasPrivacyOptions() = this == PrivacyRequirement.REQUIRED
internal data class ConsentSnapshot(val permission: AdvertisingConsent, val privacy: PrivacyRequirement)
internal data class ConsentUiState(
    val permission: AdvertisingConsent = AdvertisingConsent.UNKNOWN,
    val privacy: PrivacyRequirement = PrivacyRequirement.UNKNOWN,
    val busy: Boolean = false,
    val requiredFormPending: Boolean = false,
    val error: String? = null
)

/** All methods and callbacks are dispatched on the controller owner's single dispatcher. */
internal interface ConsentBackend<H : Any> {
    fun snapshot(): ConsentSnapshot
    fun update(host: H, callback: (String?) -> Unit)
    fun showRequired(host: H, callback: (String?) -> Unit)
    fun showPrivacy(host: H, callback: (String?) -> Unit)
}

/** Scope and state belong to the process integration, never to a screen or Activity. */
internal class ConsentController<H : Any>(
    private val foundation: AdvertisingFoundation,
    private val backend: ConsentBackend<H>,
    private val currentHost: () -> H?,
    private val scope: CoroutineScope
) {
    private val mutableState = MutableStateFlow(ConsentUiState())
    val state = mutableState.asStateFlow()
    private var sequence = 0L
    private var active: Long? = null

    /** Reads UMP's current canRequestAds value; caller must also hold permission serialization. */
    fun canRequestNow(): Boolean {
        if (mutableState.value.requiredFormPending) return false
        return try { backend.snapshot().permission == AdvertisingConsent.GRANTED } catch (_: Exception) { false }
    }

    private fun refresh() {
        val snapshot = try { backend.snapshot() } catch (e: CancellationException) { throw e } catch (_: Exception) {
            ConsentSnapshot(AdvertisingConsent.UNKNOWN, PrivacyRequirement.UNKNOWN)
        }
        foundation.requestPermission.update(snapshot.permission, mutableState.value.requiredFormPending)
        mutableState.value = mutableState.value.copy(permission = snapshot.permission, privacy = snapshot.privacy)
    }

    fun update() { scope.launch {
        if (active != null) return@launch
        val host = currentHost() ?: run { error("No active Activity"); return@launch }
        val id = ++sequence
        active = id
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        try {
            backend.update(host) { failure -> scope.launch {
                if (active != id) return@launch
                if (failure == null) {
                    foundation.requestPermission.update(mutableState.value.permission, requiredFormPending = true)
                }
                mutableState.value = mutableState.value.copy(busy = false, error = failure,
                    requiredFormPending = failure == null || mutableState.value.requiredFormPending)
                refresh()
                active = null
                if (failure == null) presentRequired()
            } }
            // UMP may expose a previous-session decision immediately after this call.
            if (active == id) refresh()
        } catch (e: CancellationException) {
            if (active == id) {
                active = null
                mutableState.value = mutableState.value.copy(busy = false)
            }
            throw e
        } catch (_: Exception) {
            if (active == id) {
                active = null
                refresh()
                mutableState.value = mutableState.value.copy(busy = false, error = "Consent update failed")
            }
        }
    } }

    fun presentRequired() { scope.launch {
        if (!mutableState.value.requiredFormPending || active != null) return@launch
        present(FullscreenOperation.CONSENT)
    } }

    fun presentPrivacy() { scope.launch {
        if (!mutableState.value.privacy.hasPrivacyOptions() || active != null) return@launch
        present(FullscreenOperation.PRIVACY_OPTIONS)
    } }

    private suspend fun present(operation: FullscreenOperation) {
        val host = currentHost() ?: run { error("No active Activity"); return }
        val id = ++sequence
        active = id
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        val token = try { foundation.fullscreen.tryAcquire(operation) } catch (e: CancellationException) {
            active = null
            mutableState.value = mutableState.value.copy(busy = false)
            throw e
        }
        if (token == null) {
            active = null
            mutableState.value = mutableState.value.copy(busy = false, error = "Another fullscreen operation is active")
            return
        }
        val hostStillCurrent = try {
            currentCoroutineContext().ensureActive()
            val sameHost = currentHost() === host
            currentCoroutineContext().ensureActive()
            sameHost
        } catch (e: CancellationException) {
            withContext(NonCancellable) { foundation.fullscreen.release(token) }
            active = null
            mutableState.value = mutableState.value.copy(busy = false)
            throw e
        }
        if (!hostStillCurrent) {
            withContext(NonCancellable) { foundation.fullscreen.release(token) }
            active = null
            mutableState.value = mutableState.value.copy(busy = false, error = "No active Activity")
            return
        }
        // Callback-owned release: screen disposal or a cancelled contender cannot end this operation.
        var terminalClaimed = false
        val complete: (String?) -> Unit = { failure -> scope.launch(NonCancellable) {
            if (active != id || terminalClaimed) return@launch
            terminalClaimed = true
            try {
                mutableState.value = mutableState.value.copy(
                    requiredFormPending = if (operation == FullscreenOperation.CONSENT && failure == null) false else mutableState.value.requiredFormPending)
                refresh()
            } finally {
                foundation.fullscreen.release(token)
                if (active == id) {
                    active = null
                    mutableState.value = mutableState.value.copy(busy = false, error = failure)
                }
            }
        } }
        try {
            if (operation == FullscreenOperation.CONSENT) backend.showRequired(host, complete)
            else backend.showPrivacy(host, complete)
        } catch (e: CancellationException) { throw e } catch (_: Exception) {
            complete("Consent form failed")
        }
    }

    private fun error(message: String) { mutableState.value = mutableState.value.copy(error = message) }
}
