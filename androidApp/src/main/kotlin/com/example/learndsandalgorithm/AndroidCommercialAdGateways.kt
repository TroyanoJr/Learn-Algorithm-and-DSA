package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/** SDK-independent callback boundary. Timeout applies to loading only, never presentation. */
internal class CommercialAdLoader<A : Any>(
    private val initialized: () -> Boolean,
    private val onOwner: () -> Boolean,
    private val canLoad: suspend () -> Boolean,
    private val authorize: (() -> Unit) -> Boolean,
    private val clock: () -> Long,
    private val request: ((Result<A>) -> Unit) -> Unit,
    private val timeoutMillis: Long = 15_000L
) {
    init { require(timeoutMillis > 0) }
    suspend fun load(): LoadedCommercialAd<A>? {
        if (!onOwner() || !initialized() || !canLoad()) return null
        currentCoroutineContext().ensureActive()
        return withTimeoutOrNull(timeoutMillis) {
            suspendCancellableCoroutine { continuation ->
                val completed = AtomicBoolean(false)
                continuation.invokeOnCancellation { completed.set(true) }
                fun finish(value: LoadedCommercialAd<A>?) {
                    if (completed.compareAndSet(false, true)) continuation.resume(value)
                }
                try {
                    val dispatched = authorize {
                        if (!continuation.isActive || !onOwner() || !initialized()) return@authorize
                        val started = clock()
                        if (started < 0) return@authorize
                        request { result -> finish(result.getOrNull()?.let { LoadedCommercialAd(it, started) }) }
                    }
                    if (!dispatched) finish(null)
                } catch (e: CancellationException) {
                    continuation.cancel(e)
                } catch (_: Exception) { finish(null) }
            }
        }
    }
    fun usable(ad: LoadedCommercialAd<A>): Boolean {
        val now = clock()
        return !ad.consumed.get() && now >= ad.requestedAt && now - ad.requestedAt < 3_600_000L
    }
    fun remaining(ad: LoadedCommercialAd<A>): Long =
        (3_600_000L - (clock() - ad.requestedAt)).coerceIn(0L, 3_600_000L)
}

internal class LoadedCommercialAd<A : Any>(val ad: A, val requestedAt: Long) {
    val consumed = AtomicBoolean(false)
}

/** Only the exact repository binding and fullscreen permit can invoke this gateway through
 * RewardedCoordinator. Neither a load callback nor a terminal callback is a reward. */
internal class CommercialRewardedSdkGateway<H : Any, A : Any>(
    private val loader: CommercialAdLoader<A>,
    private val sdkInitialized: () -> Boolean,
    private val onOwner: () -> Boolean,
    private val authorize: (H, () -> Boolean, () -> Unit) -> Boolean,
    private val present: (A, H, () -> Unit, (PresentationTerminal) -> Unit) -> Unit
) : AtomicRewardedPresentationGateway<H, LoadedCommercialAd<A>> {
    override val commercial = true
    override val provenance = RewardProvenance.GOOGLE_REWARDED_SDK
    override fun initialized() = sdkInitialized()
    override suspend fun load() = loader.load()
    override fun usable(ad: LoadedCommercialAd<A>) = loader.usable(ad)
    override fun show(ad: LoadedCommercialAd<A>, host: H, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) {
        error("Commercial presentation requires the atomic authorization boundary")
    }
    override fun showIfCurrent(ad: LoadedCommercialAd<A>, host: H, ids: RewardedIds, current: () -> Boolean,
        earned: () -> Unit, terminal: (PresentationTerminal) -> Unit): RewardedInvocation {
        if (!onOwner() || !initialized()) return RewardedInvocation.NEVER_INVOKED
        var entered = false
        return try {
            authorize(host, { onOwner() && initialized() && usable(ad) && current() }) {
                if (!onOwner() || !initialized() || !current() || !usable(ad) ||
                    !ad.consumed.compareAndSet(false, true)) return@authorize
                val earnedOnce = AtomicBoolean(false)
                val terminalOnce = AtomicBoolean(false)
                entered = true
                present(ad.ad, host, { if (earnedOnce.compareAndSet(false, true)) earned() },
                    { if (terminalOnce.compareAndSet(false, true)) terminal(it) })
            }
            if (entered) RewardedInvocation.STARTED else RewardedInvocation.NEVER_INVOKED
        } catch (_: Exception) {
            if (entered) RewardedInvocation.AMBIGUOUS else RewardedInvocation.NEVER_INVOKED
        }
    }
}

/** Interstitials are preloaded; the policy is the sole owner of their fullscreen permit.
 * No manual show route exists in the commercial controller. All state access is owner-bound. */
internal class CommercialInterstitialController<H : Any, A : Any>(
    private val loader: CommercialAdLoader<A>,
    private val initialized: () -> Boolean,
    private val onOwner: () -> Boolean,
    private val host: () -> H?,
    private val present: (A, H, () -> Unit) -> Unit,
    private val dispatchTerminal: (() -> Unit) -> Unit,
    private val reloadScope: CoroutineScope? = null,
    private val waitForExpiry: suspend (Long) -> Unit = { delay(it) }
) : PolicyInterstitialController<H, A> {
    private var ready: LoadedCommercialAd<A>? = null
    private var loading = false
    private var presenting = false
    private var expiryJob: Job? = null
    private fun expire() { if (ready?.let(loader::usable) == false) ready = null }
    suspend fun load() {
        if (!onOwner() || !initialized()) return
        expire()
        if (loading || presenting || ready != null) return
        loading = true
        try {
            val loaded = loader.load()
            if (onOwner() && initialized() && loaded != null && loader.usable(loaded)) {
                ready = loaded
                expiryJob?.cancel()
                expiryJob = reloadScope?.launch {
                    waitForExpiry(loader.remaining(loaded))
                    if (ready === loaded) {
                        expire()
                        if (ready == null) load()
                    }
                }
            }
        } finally { loading = false }
    }
    override fun policyReadyToken(): Any? {
        if (!onOwner() || !initialized() || presenting) return null
        expire()
        return ready
    }
    override fun showPolicyOwned(expected: Any, current: () -> Boolean, terminal: () -> Unit): LearnInvocation {
        if (!onOwner() || !initialized() || presenting) return LearnInvocation.NEVER_INVOKED
        expire()
        val loaded = ready ?: return LearnInvocation.NEVER_INVOKED
        val initialHost = host() ?: return LearnInvocation.NEVER_INVOKED
        if (loaded !== expected || !current() || host() !== initialHost || !initialized() ||
            !loader.usable(loaded) || !loaded.consumed.compareAndSet(false, true)) return LearnInvocation.NEVER_INVOKED
        presenting = true
        ready = null
        expiryJob?.cancel()
        expiryJob = null
        val terminalOnce = AtomicBoolean(false)
        return try {
            present(loaded.ad, initialHost) {
                if (terminalOnce.compareAndSet(false, true)) dispatchTerminal {
                    presenting = false
                    terminal()
                }
            }
            LearnInvocation.STARTED
        } catch (_: Exception) {
            // Invocation may have reached SDK. Only its matching terminal callback settles it.
            LearnInvocation.AMBIGUOUS
        }
    }
}
