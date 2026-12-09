package com.example.learndsandalgorithm

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import com.example.learndsandalgorithm.core.advertising.InterstitialPermit
import com.example.learndsandalgorithm.core.advertising.InterstitialPolicy

/** Process-owned final authorization. An installed Billing owner supplies both the fresh
 * suspending decision and a final synchronous dispatcher-bound guard. The local override is
 * retained only for isolated tests without a Billing binding. */
internal class AndroidAdInvocationAuthority<H : Any>(
    private val foundation: AdvertisingFoundation,
    private val policy: () -> InterstitialPolicy?,
    private val actualConsent: () -> Boolean,
    private val currentHost: () -> H?,
    private val onOwnerDispatcher: () -> Boolean,
    private val startup: AdvertisingStartupAdmission? = null,
    verifiedProvider: CommercialEntitlementProvider? = null,
    private val verifiedNonPremiumNow: (() -> Boolean)? = null
) : PolicyInvocationAuthorization {
    private val lock = Any()
    private var entitlement = CommercialEntitlement.UNKNOWN
    init { require((verifiedProvider == null) == (verifiedNonPremiumNow == null)) }
    val entitlementProvider = verifiedProvider ?: CommercialEntitlementProvider { synchronized(lock) { entitlement } }

    /** Isolated test state must never override a bound commercial authority. */
    fun updateVerifiedEntitlement(value: CommercialEntitlement) {
        synchronized(lock) { if (verifiedNonPremiumNow == null) entitlement = value }
    }
    fun isVerifiedNonPremium(): Boolean = synchronized(lock) {
        if (verifiedNonPremiumNow != null) onOwnerDispatcher() && verifiedNonPremiumNow.invoke()
        else entitlement == CommercialEntitlement.VERIFIED_NON_PREMIUM
    }

    private fun runIfAllowed(ownership: () -> Boolean, action: () -> Unit): Boolean = synchronized(lock) {
        if (!onOwnerDispatcher() || !isVerifiedNonPremium() ||
            currentHost() == null || !ownership()) return@synchronized false
        var invoked = false
        foundation.requestPermission.runIfPermitted {
            if (actualConsent() && currentHost() != null && ownership()) {
                val guardedAction: () -> Unit = {
                    if (onOwnerDispatcher() && isVerifiedNonPremium() && actualConsent() &&
                        currentHost() != null && ownership()) {
                        action()
                        invoked = true
                    }
                }
                if (startup == null) guardedAction()
                else startup.runIfReady(guardedAction)
            }
        }
        invoked
    }

    override fun withAuthorization(permit: InterstitialPermit, block: () -> Unit) {
        runIfAllowed({ policy()?.ownsInvocation(permit) == true }, block)
    }

    /** The coordinator holds the exact Rewarded repository binding and fullscreen token. */
    fun runRewarded(expectedHost: H, current: () -> Boolean, action: () -> Unit): Boolean =
        runIfAllowed({ currentHost() === expectedHost && current() }, action)

    fun runPractice(current: () -> Boolean, action: () -> Unit): Boolean = runIfAllowed(current, action)
}

internal fun androidAdInvocationAuthority(context: Context, startup: AdvertisingStartupAdmission,
    billing: AndroidBillingEntitlementOwner,
    policy: () -> InterstitialPolicy?): AndroidAdInvocationAuthority<ComponentActivity> {
    val application = context.applicationContext
    return AndroidAdInvocationAuthority(DebugConsentProcess.foundation, policy,
        { DebugConsentProcess.controller(application).canRequestNow() }, DebugConsentProcess::host,
        { Looper.myLooper() == Looper.getMainLooper() }, startup,
        verifiedProvider = billing, verifiedNonPremiumNow = billing::isVerifiedNonPremiumNow)
}
