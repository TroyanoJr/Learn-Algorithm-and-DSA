package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.InterstitialPermit
import com.example.learndsandalgorithm.core.advertising.LearnInterstitialGateway
import com.example.learndsandalgorithm.core.advertising.LearnInvocation
import com.example.learndsandalgorithm.core.advertising.LearnRouteLease

/** Executes the block synchronously while all consent, entitlement, host and Practice
 * authorization revocations are excluded. It must check the exact permit before executing.
 * Implementations unable to prove those properties must refuse the block. */
internal fun interface PolicyInvocationAuthorization {
    fun withAuthorization(permit: InterstitialPermit, block: () -> Unit)
}

/** Policy-only surface; no manual test presentation or test evidence is exposed. */
internal interface PolicyInterstitialController<H : Any, A : Any> {
    fun policyReadyToken(): Any?
    fun showPolicyOwned(expected: Any, current: () -> Boolean, terminal: () -> Unit): LearnInvocation
}

/** Adapter for the existing single-load SDK controller. It does not own the policy gate. */
internal class PolicyInterstitialGateway<H : Any, A : Any>(
    private val controller: PolicyInterstitialController<H, A>,
    private val authorization: PolicyInvocationAuthorization,
    private val onOwnerDispatcher: () -> Boolean,
    private val onResolved: () -> Unit = {}
) : LearnInterstitialGateway {
    override fun presentationResolved() = onResolved()
    override fun ready(): Boolean = onOwnerDispatcher() && controller.policyReadyToken() != null
    override fun supportsPractice(): Boolean = true
    override fun requiresAtomicPracticeAuthorization(): Boolean = true
    override fun practiceReadyToken(): Any? = if (onOwnerDispatcher()) controller.policyReadyToken() else null
    override fun learnReadyToken(): Any? = practiceReadyToken()

    override fun invokeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, terminal: () -> Unit): LearnInvocation {
        val token = practiceReadyToken() ?: return LearnInvocation.NEVER_INVOKED
        return invoke(permit, lease, token, { true }, terminal)
    }

    override fun invokeLearnIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
        current: () -> Boolean, terminal: () -> Unit): LearnInvocation = invoke(permit, lease, readyToken, current, terminal)

    override fun invokePracticeIfCurrent(permit: InterstitialPermit, lease: LearnRouteLease, readyToken: Any,
        current: () -> Boolean, terminal: () -> Unit): LearnInvocation = invoke(permit, lease, readyToken, current, terminal)

    private fun invoke(permit: InterstitialPermit, lease: LearnRouteLease, token: Any,
        current: () -> Boolean, terminal: () -> Unit): LearnInvocation {
        if (!onOwnerDispatcher()) return LearnInvocation.NEVER_INVOKED
        val window = Any()
        var open = true
        var entered = false
        var result = LearnInvocation.NEVER_INVOKED
        var currentCheck: (() -> Boolean)? = current
        return synchronized(window) {
            try {
                authorization.withAuthorization(permit) {
                    synchronized(window) {
                        if (open && !entered && onOwnerDispatcher() && lease.isCurrent) {
                            entered = true
                            result = controller.showPolicyOwned(token, { lease.isCurrent && currentCheck?.invoke() == true }, terminal)
                        }
                    }
                }
                result
            } catch (_: Exception) {
                if (entered) LearnInvocation.AMBIGUOUS else LearnInvocation.NEVER_INVOKED
            } finally { open = false; currentCheck = null }
        }
    }
}
