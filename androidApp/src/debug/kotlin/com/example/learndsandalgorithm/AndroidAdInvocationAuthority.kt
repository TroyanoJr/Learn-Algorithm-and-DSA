package com.example.learndsandalgorithm

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import com.example.learndsandalgorithm.core.advertising.CommercialEntitlementProvider
import com.example.learndsandalgorithm.core.advertising.InterstitialPermit
import com.example.learndsandalgorithm.core.advertising.InterstitialPolicy

/** Process-owned final authorization. A verified entitlement source must update this state before
 * exposing any change; no such source is installed, so the initial state refuses advertising. */
internal class AndroidAdInvocationAuthority<H : Any>(
    private val foundation: AdvertisingFoundation,
    private val policy: () -> InterstitialPolicy?,
    private val actualConsent: () -> Boolean,
    private val currentHost: () -> H?,
    private val onOwnerDispatcher: () -> Boolean,
    private val startup: AdvertisingStartupAdmission? = null
) : PolicyInvocationAuthorization {
    private val lock = Any()
    private var entitlement = CommercialEntitlement.UNKNOWN
    val entitlementProvider = CommercialEntitlementProvider { synchronized(lock) { entitlement } }

    /** Only an independently verified entitlement adapter may call this method. */
    fun updateVerifiedEntitlement(value: CommercialEntitlement) { synchronized(lock) { entitlement = value } }
    fun isVerifiedNonPremium(): Boolean = synchronized(lock) { entitlement == CommercialEntitlement.VERIFIED_NON_PREMIUM }

    private fun runIfAllowed(ownership: () -> Boolean, action: () -> Unit): Boolean = synchronized(lock) {
        if (!onOwnerDispatcher() || entitlement != CommercialEntitlement.VERIFIED_NON_PREMIUM ||
            currentHost() == null || !ownership()) return@synchronized false
        var invoked = false
        foundation.requestPermission.runIfPermitted {
            if (actualConsent() && currentHost() != null && ownership()) {
                if (startup == null) { action(); invoked = true }
                else invoked = startup.runIfReady(action)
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
    policy: () -> InterstitialPolicy?): AndroidAdInvocationAuthority<ComponentActivity> {
    val application = context.applicationContext
    return AndroidAdInvocationAuthority(DebugConsentProcess.foundation, policy,
        { DebugConsentProcess.controller(application).canRequestNow() }, DebugConsentProcess::host,
        { Looper.myLooper() == Looper.getMainLooper() }, startup)
}
