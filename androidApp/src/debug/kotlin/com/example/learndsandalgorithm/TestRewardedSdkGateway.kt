package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.PresentationTerminal
import com.example.learndsandalgorithm.core.advertising.RewardProvenance
import com.example.learndsandalgorithm.core.advertising.RewardedPresentationGateway
import com.example.learndsandalgorithm.core.advertising.AtomicRewardedPresentationGateway
import com.example.learndsandalgorithm.core.advertising.RewardedIds
import com.example.learndsandalgorithm.core.advertising.RewardedInvocation
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

internal interface FactRewardedBackend<H : Any, A : Any> : FullscreenAdBackend<H, A> {
    fun showWithFacts(ad: A, host: H, reward: (String) -> Unit, terminal: (PresentationTerminal, String) -> Unit)
}

/** Still test-only; the authority defaults to unknown commercial entitlement. */
internal class AtomicTestRewardedSdkGateway<H : Any, A : Any>(
    private val delegate: TestRewardedSdkGateway<H, A>,
    private val authorization: AndroidAdInvocationAuthority<H>
) : AtomicRewardedPresentationGateway<H, LoadedTestRewarded<A>> {
    override val commercial get() = delegate.commercial
    override val provenance get() = delegate.provenance
    override fun initialized() = delegate.initialized()
    override suspend fun load() = delegate.load()
    override fun usable(ad: LoadedTestRewarded<A>) = delegate.usable(ad)
    override fun show(ad: LoadedTestRewarded<A>, host: H, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) =
        delegate.show(ad, host, earned, terminal)
    override fun showIfCurrent(ad: LoadedTestRewarded<A>, host: H, ids: RewardedIds, current: () -> Boolean,
        earned: () -> Unit, terminal: (PresentationTerminal) -> Unit): RewardedInvocation {
        var entered = false
        return try {
            val invoked = authorization.runRewarded(host, current) {
                entered = true
                delegate.show(ad, host, earned, terminal)
            }
            if (invoked) RewardedInvocation.STARTED else RewardedInvocation.NEVER_INVOKED
        } catch (_: Exception) {
            if (entered) RewardedInvocation.AMBIGUOUS else RewardedInvocation.NEVER_INVOKED
        }
    }
}

internal class LoadedTestRewarded<A : Any>(val ad: A, val requestedAt: Long) {
    val consumed = AtomicBoolean(false)
}

/** Official test ads only. The coordinator must reject this provenance for Lesson Pass rewards. */
internal class TestRewardedSdkGateway<H : Any, A : Any>(
    private val backend: FactRewardedBackend<H, A>,
    private val sdkInitialized: () -> Boolean,
    private val onOwnerDispatcher: () -> Boolean,
    private val nowMillis: () -> Long,
    private val authorizeLoad: (() -> Unit) -> Boolean = { it(); true }
) : RewardedPresentationGateway<H, LoadedTestRewarded<A>> {
    override val commercial = false
    override val provenance = RewardProvenance.GOOGLE_OFFICIAL_TEST_AD
    override fun initialized() = sdkInitialized()

    override suspend fun load(): LoadedTestRewarded<A>? {
        if (!onOwnerDispatcher() || !sdkInitialized()) return null
        val requestedAt = nowMillis()
        if (requestedAt < 0) return null
        return suspendCancellableCoroutine { continuation ->
            val claimed = AtomicBoolean(false)
            continuation.invokeOnCancellation { claimed.set(true) }
            try {
                val authorized = authorizeLoad {
                    if (!continuation.isActive) return@authorizeLoad
                    backend.load { result ->
                        if (claimed.compareAndSet(false, true))
                            continuation.resume(result.getOrNull()?.let { LoadedTestRewarded(it, requestedAt) })
                    }
                }
                if (!authorized && claimed.compareAndSet(false, true)) continuation.resume(null)
            } catch (_: Exception) {
                if (claimed.compareAndSet(false, true)) continuation.resume(null)
            }
        }
    }

    override fun usable(ad: LoadedTestRewarded<A>): Boolean {
        val now = nowMillis()
        return !ad.consumed.get() && now >= ad.requestedAt && now - ad.requestedAt < 3_600_000L
    }

    override fun show(ad: LoadedTestRewarded<A>, host: H, earned: () -> Unit, terminal: (PresentationTerminal) -> Unit) {
        check(onOwnerDispatcher() && sdkInitialized() && usable(ad) && ad.consumed.compareAndSet(false, true))
        val rewardClaimed = AtomicBoolean(false)
        val terminalClaimed = AtomicBoolean(false)
        backend.showWithFacts(ad.ad, host,
            reward = { if (rewardClaimed.compareAndSet(false, true)) earned() },
            terminal = { fact, _ -> if (terminalClaimed.compareAndSet(false, true)) terminal(fact) })
    }
}
