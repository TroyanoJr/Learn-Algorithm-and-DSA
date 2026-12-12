package com.example.learndsandalgorithm

import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import com.example.learndsandalgorithm.core.advertising.InterstitialPolicy

internal fun androidAdInvocationAuthority(context: Context, startup: AdvertisingStartupAdmission,
    billing: AndroidBillingEntitlementOwner, ownership: AdvertisingProcessOwnership?,
    policy: () -> InterstitialPolicy?): AndroidAdInvocationAuthority<ComponentActivity> {
    val application = context.applicationContext
    return AndroidAdInvocationAuthority(DebugConsentProcess.foundation, policy,
        { ownership?.currentIdentity != null && DebugConsentProcess.controller(application).canRequestNow() }, DebugConsentProcess::host,
        { Looper.myLooper() == Looper.getMainLooper() }, startup,
        verifiedProvider = billing, verifiedNonPremiumNow = billing::isVerifiedNonPremiumNow)
}
