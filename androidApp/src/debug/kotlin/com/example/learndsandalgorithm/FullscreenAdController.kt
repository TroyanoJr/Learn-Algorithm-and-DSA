package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** All entry points and callback dispatches use the process owner's single dispatcher. */
internal interface FullscreenAdBackend<H : Any, A : Any> {
    fun load(callback: (Result<A>) -> Unit)
    fun show(ad: A, host: H, reward: (String) -> Unit, terminal: (String) -> Unit)
}

internal data class FullscreenAdState(
    val availability: AdAvailability = AdAvailability.UNAVAILABLE,
    val result: String = "",
    val lastReward: String? = null,
    val testEvidence: List<RewardEvidence> = emptyList()
)

internal class FullscreenAdController<H : Any, A : Any>(
    private val coordinator: AdvertisingCoordinator,
    private val gate: FullscreenGate,
    private val initialized: () -> Boolean,
    private val host: () -> H?,
    private val backend: FullscreenAdBackend<H, A>,
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long,
    private val format: AdFormat = AdFormat.REWARDED,
    private val authorizeLoad: (() -> Unit) -> Boolean = { it(); true },
    private val autoReload: () -> Boolean = { false },
    private val waitForExpiry: suspend (Long) -> Unit = { delay(it) }
) : PolicyInterstitialController<H, A> {
    private val mutableState = MutableStateFlow(FullscreenAdState())
    val state = mutableState.asStateFlow()
    private var generation = 0L
    private var ready: A? = null
    private var loadedAt = 0L
    private var expiryJob: Job? = null
    private var presenting = false
    private var latestPresentationId: String? = null

    private fun expire() {
        if (ready != null && (nowMillis() - loadedAt !in 0 until 3_600_000L)) {
            ready = null
            expiryJob?.cancel()
            expiryJob = null
            mutableState.value = mutableState.value.copy(availability = AdAvailability.UNAVAILABLE, result = "Ad expired")
        }
    }

    suspend fun load() {
        expire()
        if (mutableState.value.availability == AdAvailability.LOADING || ready != null || presenting) return
        val id = ++generation
        mutableState.value = mutableState.value.copy(availability = AdAvailability.LOADING, result = "Checking eligibility")
        try {
            if (!initialized()) { failLoad(id, "SDK not initialized"); return }
            val eligibility = coordinator.eligibility()
            if (eligibility != AdvertisingEligibility.PERMITTED) { failLoad(id, "$eligibility"); return }
            currentCoroutineContext().ensureActive()
            val requestedAt = nowMillis()
            val authorized = authorizeLoad { backend.load { outcome -> scope.launch {
                if (generation != id || mutableState.value.availability != AdAvailability.LOADING) return@launch
                outcome.fold(onSuccess = { ad ->
                    ready = ad
                    loadedAt = requestedAt
                    expire()
                    if (ready === ad) {
                        mutableState.value = mutableState.value.copy(availability = AdAvailability.READY, result = "$format loaded")
                        val remaining = 3_600_000L - (nowMillis() - loadedAt)
                        expiryJob = scope.launch {
                            waitForExpiry(remaining.coerceAtLeast(0L))
                            if (ready === ad) {
                                expiryJob = null
                                expire()
                                if (ready == null && autoReload()) load()
                            }
                        }
                    }
                }, onFailure = { failLoad(id, it.message ?: "Load failed") })
            } } }
            if (!authorized) failLoad(id, "Load authorization changed")
        } catch (e: CancellationException) { failLoad(id, "Load cancelled"); throw e }
        catch (e: Exception) { failLoad(id, e.message ?: "Load failed") }
    }

    private fun failLoad(id: Long, message: String) {
        if (id != generation || mutableState.value.availability != AdAvailability.LOADING) return
        ++generation
        ready = null
        mutableState.value = mutableState.value.copy(availability = AdAvailability.UNAVAILABLE, result = message)
    }

    /** Opaque identity for the exact currently loaded ad. All calls use the owner dispatcher. */
    override fun policyReadyToken(): Any? {
        if (format != AdFormat.INTERSTITIAL || presenting || !initialized()) return null
        expire()
        return ready
    }

    /** Called only inside the platform's serialized authorization boundary. The policy already
     * owns the fullscreen gate; this method must neither acquire nor release it. */
    override fun showPolicyOwned(expected: Any, current: () -> Boolean, terminal: () -> Unit): LearnInvocation {
        if (format != AdFormat.INTERSTITIAL || presenting || !initialized()) return LearnInvocation.NEVER_INVOKED
        expire()
        val ad = ready ?: return LearnInvocation.NEVER_INVOKED
        val initialHost = host() ?: return LearnInvocation.NEVER_INVOKED
        if (ad !== expected || !current() || host() !== initialHost || !initialized()) return LearnInvocation.NEVER_INVOKED
        expire()
        if (ready !== ad) return LearnInvocation.NEVER_INVOKED
        presenting = true
        ready = null
        expiryJob?.cancel()
        expiryJob = null
        mutableState.value = mutableState.value.copy(availability = AdAvailability.UNAVAILABLE, result = "Showing $format")
        var terminalClaimed = false
        return try {
            backend.show(ad, initialHost, reward = { }, terminal = { result -> scope.launch(NonCancellable) {
                if (!terminalClaimed) {
                    terminalClaimed = true
                    presenting = false
                    mutableState.value = mutableState.value.copy(result = result)
                    terminal()
                }
            } })
            LearnInvocation.STARTED
        } catch (_: Exception) {
            // The SDK may have entered presentation before throwing. Only its callback can settle.
            LearnInvocation.AMBIGUOUS
        }
    }

    suspend fun show() {
        expire()
        val ad = ready ?: run { mutableState.value = mutableState.value.copy(result = "$format not ready"); return }
        if (presenting) return
        presenting = true
        var token: FullscreenGate.Token? = null
        var committed = false
        try {
            val initialHost = host() ?: run { mutableState.value = mutableState.value.copy(result = "No active Activity"); return }
            token = gate.tryAcquire(if (format == AdFormat.REWARDED) FullscreenOperation.REWARDED else FullscreenOperation.INTERSTITIAL)
            if (token == null) { mutableState.value = mutableState.value.copy(result = "Fullscreen busy"); return }
            val eligibility = coordinator.eligibility(token)
            if (!initialized() || eligibility != AdvertisingEligibility.PERMITTED) {
                mutableState.value = mutableState.value.copy(result = "Blocked: $eligibility")
                return
            }
            expire()
            if (ready !== ad || host() !== initialHost) {
                mutableState.value = mutableState.value.copy(result = "Ad expired or Activity changed")
                return
            }
            currentCoroutineContext().ensureActive()
            ready = null
            expiryJob?.cancel()
            expiryJob = null
            mutableState.value = mutableState.value.copy(availability = AdAvailability.UNAVAILABLE, result = "Showing $format")
            val owned = token
            var terminalClaimed = false
            var rewardClaimed = false
            // Bind all IDs before show; late callbacks retain this presentation's binding.
            val presentationId = UUID.randomUUID().toString()
            val sessionId = UUID.randomUUID().toString()
            val eventId = UUID.randomUUID().toString()
            latestPresentationId = presentationId
            committed = true
            backend.show(ad, initialHost, reward = { evidence ->
                val earnedAt = System.currentTimeMillis()
                scope.launch(NonCancellable) {
                if (format == AdFormat.REWARDED && !rewardClaimed) {
                    rewardClaimed = true
                    val item = RewardEvidence(presentationId, sessionId, eventId, null,
                        earnedAt, RewardProvenance.GOOGLE_OFFICIAL_TEST_AD)
                    mutableState.value = mutableState.value.copy(lastReward = if (latestPresentationId == presentationId) evidence else mutableState.value.lastReward,
                        testEvidence = mutableState.value.testEvidence + item)
                }
            } }, terminal = { result -> scope.launch(NonCancellable) {
                if (!terminalClaimed) {
                    terminalClaimed = true
                    gate.release(owned)
                    presenting = false
                    mutableState.value = mutableState.value.copy(result = result)
                }
            } })
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            // Once invocation begins, an exception alone does not prove that no form started.
            mutableState.value = mutableState.value.copy(result = e.message ?: "Show failed")
        } finally {
            if (!committed) {
                withContext(NonCancellable) { token?.let { gate.release(it) } }
                presenting = false
            }
        }
    }
}
