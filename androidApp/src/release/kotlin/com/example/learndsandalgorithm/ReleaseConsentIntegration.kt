package com.example.learndsandalgorithm

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.learndsandalgorithm.core.advertising.AdvertisingConsent
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.lang.ref.WeakReference

/** Production UMP process; uses the same fullscreen gate as the Billing owner.
 * No test geography, consent resets, or commercial ad requests belong here. */
internal object ReleaseConsentProcess {
    val foundation get() = AndroidReleaseAdvertisingProcess.foundation
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activity = WeakReference<ComponentActivity>(null)
    private var instance: ConsentController<ComponentActivity>? = null
    private var requested = false

    fun attach(host: ComponentActivity) { activity = WeakReference(host) }
    fun detach(host: ComponentActivity) { if (activity.get() === host) activity.clear() }
    fun host(): ComponentActivity? = activity.get()?.takeIf {
        !it.isFinishing && !it.isDestroyed && it.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    }
    fun controller(context: Context): ConsentController<ComponentActivity> = instance ?: ConsentController(
        foundation, ReleaseGoogleUmpBackend(context.applicationContext), ::host, scope
    ).also { instance = it }

    fun onResumed(context: Context, resumed: ComponentActivity) {
        if (host() !== resumed) return
        val consent = controller(context)
        if (!requested) {
            requested = true
            consent.update()
        } else if (consent.state.value.requiredFormPending && !consent.state.value.busy) {
            consent.presentRequired()
        }
    }
}

private class ReleaseGoogleUmpBackend(private val context: Context) : ConsentBackend<ComponentActivity> {
    private val information by lazy { UserMessagingPlatform.getConsentInformation(context) }
    override fun snapshot() = ConsentSnapshot(
        if (information.canRequestAds()) AdvertisingConsent.GRANTED else AdvertisingConsent.DENIED,
        when (information.privacyOptionsRequirementStatus) {
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED -> PrivacyRequirement.REQUIRED
            ConsentInformation.PrivacyOptionsRequirementStatus.NOT_REQUIRED -> PrivacyRequirement.NOT_REQUIRED
            else -> PrivacyRequirement.UNKNOWN
        }
    )
    override fun update(host: ComponentActivity, callback: (String?) -> Unit) {
        information.requestConsentInfoUpdate(host, ConsentRequestParameters.Builder().build(),
            { callback(null) }, { callback(it.message ?: "Consent update failed") })
    }
    override fun showRequired(host: ComponentActivity, callback: (String?) -> Unit) {
        UserMessagingPlatform.loadAndShowConsentFormIfRequired(host) { callback(it?.let { error -> error.message ?: "Consent form failed" }) }
    }
    override fun showPrivacy(host: ComponentActivity, callback: (String?) -> Unit) {
        UserMessagingPlatform.showPrivacyOptionsForm(host) { callback(it?.let { error -> error.message ?: "Privacy options failed" }) }
    }
}

internal tailrec fun Context.releaseActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.releaseActivity()
    else -> null
}

@Composable
internal fun BindReleaseConsentHost() {
    val context = LocalContext.current
    val host = context.releaseActivity()
    DisposableEffect(host) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && host != null) {
                ReleaseConsentProcess.onResumed(context, host)
            }
        }
        if (host != null) {
            ReleaseConsentProcess.attach(host)
            host.lifecycle.addObserver(observer)
            if (host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                ReleaseConsentProcess.onResumed(context, host)
            }
        }
        onDispose {
            if (host != null) {
                host.lifecycle.removeObserver(observer)
                ReleaseConsentProcess.detach(host)
            }
        }
    }
}

/** User-visible privacy entry point independent of purchase status or ad eligibility. */
@Composable
internal fun ReleasePrivacySettings() {
    val context = LocalContext.current
    val controller = remember(context.applicationContext) { ReleaseConsentProcess.controller(context.applicationContext) }
    val state by controller.state.collectAsState()
    if (state.privacy.hasPrivacyOptions() || state.error != null || state.requiredFormPending) {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            if (state.privacy.hasPrivacyOptions()) {
                TextButton(onClick = controller::presentPrivacy, enabled = !state.busy && !state.requiredFormPending) {
                    Text("Privacy Options", color = if (state.busy || state.requiredFormPending) Color.Gray else Color(0xFFFA6E13))
                }
            }
            if (state.error != null || state.requiredFormPending) {
                Text("Privacy settings are not fully available. You can retry.", color = Color.LightGray, modifier = Modifier.padding(8.dp))
                TextButton(onClick = { if (state.requiredFormPending) controller.presentRequired() else controller.update() }, enabled = !state.busy) {
                    Text("Retry privacy settings", color = if (state.busy) Color.Gray else Color(0xFFFA6E13))
                }
            }
        }
    }
}
