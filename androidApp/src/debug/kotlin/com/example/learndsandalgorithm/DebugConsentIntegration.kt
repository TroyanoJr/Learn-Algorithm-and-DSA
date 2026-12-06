package com.example.learndsandalgorithm

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.learndsandalgorithm.core.advertising.AdvertisingConsent
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.lang.ref.WeakReference

/** Accessed only by the Debug process owner's main dispatcher. */
internal class ConsentLaunchRefresh {
    private var requested = false
    fun claim(): Boolean = if (requested) false else { requested = true; true }
}

/** Debug process lifetime. This scope is not tied to an Activity or a composable. */
internal object DebugConsentProcess {
    val foundation = AdvertisingFoundation()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var activity = WeakReference<ComponentActivity>(null)
    private var controllerInstance: ConsentController<ComponentActivity>? = null
    private val launchRefresh = ConsentLaunchRefresh()

    fun attach(host: ComponentActivity) { activity = WeakReference(host) }
    fun detach(host: ComponentActivity) { if (activity.get() === host) activity.clear() }
    fun host(): ComponentActivity? = activity.get()?.takeIf {
        !it.isFinishing && !it.isDestroyed && it.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
    }
    fun controller(context: Context): ConsentController<ComponentActivity> = controllerInstance ?: ConsentController(
        foundation, GoogleUmpBackend(context.applicationContext), ::host, scope
    ).also { controllerInstance = it }

    /** One refresh per process launch; a pending required form may retry on a later resumed host. */
    fun onResumed(context: Context, resumed: ComponentActivity) {
        if (host() !== resumed) return
        val consent = controller(context)
        if (launchRefresh.claim()) {
            consent.update()
        } else if (consent.state.value.requiredFormPending && !consent.state.value.busy) {
            consent.presentRequired()
        }
    }
}

private class GoogleUmpBackend(private val context: Context) : ConsentBackend<ComponentActivity> {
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

internal tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> if (baseContext === this) null else baseContext.findActivity()
    else -> null
}

@Composable
internal fun BindDebugConsentHost() {
    val context = LocalContext.current
    val host = context.findActivity()
    DisposableEffect(host) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && host != null) DebugConsentProcess.onResumed(context, host)
        }
        if (host != null) {
            DebugConsentProcess.attach(host)
            host.lifecycle.addObserver(observer)
            if (host.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) DebugConsentProcess.onResumed(context, host)
        }
        onDispose {
            if (host != null) {
                host.lifecycle.removeObserver(observer)
                DebugConsentProcess.detach(host)
            }
        }
    }
}

@Composable
internal fun DebugConsentSettings() {
    val context = LocalContext.current
    val controller = remember { DebugConsentProcess.controller(context.applicationContext) }
    val state by controller.state.collectAsState()
    var expanded by remember { mutableStateOf(false) }
    val orange = Color(0xFFFA6E13)
    Column {
        Text("Consent validation · Debug", color = orange,
            modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(16.dp))
        if (expanded) {
            Text("Request permission: ${state.permission} · Privacy options: ${state.privacy}",
                color = Color.LightGray, modifier = Modifier.padding(horizontal = 16.dp))
            Text("Request or refresh consent", color = orange,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !state.busy) { controller.update() }.padding(16.dp))
            if (state.requiredFormPending) Text("Retry required consent form", color = orange,
                modifier = Modifier.fillMaxWidth().clickable(enabled = !state.busy) { controller.presentRequired() }.padding(16.dp))
        }
        if (state.privacy.hasPrivacyOptions()) Text("Privacy Options", color = Color.White,
            modifier = Modifier.fillMaxWidth().clickable(enabled = !state.busy) { controller.presentPrivacy() }.padding(16.dp))
        state.error?.let { Text(it, color = Color(0xFFFF8888), modifier = Modifier.padding(16.dp)) }
    }
}
