package com.example.learndsandalgorithm

import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.domain.model.PassTarget
import com.example.learndsandalgorithm.domain.model.PassKind
import kotlinx.coroutines.CancellationException
import java.util.UUID

@Composable
internal fun PlatformApp() {
    BindDebugConsentHost()
    val context = LocalContext.current
    SideEffect {
        AndroidBillingConnectionOwner.bindPurchaseGate(
            context.applicationContext,
            DebugConsentProcess.foundation.fullscreen
        )
    }
    val billing = remember(context.applicationContext) { AndroidBillingConnectionOwner.get(context.applicationContext) }
    val activity = context.findActivity()
    val advertisingProcess = remember { DebugApplicationAdvertisingOwner.get(context.applicationContext) }
    val advertisingReady by advertisingProcess.ready.collectAsState()
    DisposableEffect(activity, advertisingReady) {
        if (activity != null && advertisingReady) advertisingProcess.attach(activity)
        onDispose { }
    }
    val environment = remember { MonetizationDebugEnvironment(ContentRepositoryImpl()) }
    var enabled by remember { mutableStateOf(false) }
    var showControls by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    if (showControls) {
        DebugControls(environment, enabled, onEnabled = { enabled = it }, onClose = {
            revision++
            showControls = false
        })
    } else {
        val config = remember(enabled, revision) {
            if (enabled) AppMonetizationConfiguration(environment.storage, environment.clock, environment.premium, true) else null
        }
        App(configuration = config, instanceKey = if (enabled) "debug-$revision" else "normal", advertising = DebugConsentProcess.foundation,
            processContainer = if (enabled) null else advertisingProcess.container,
            entitlementObservation = if (enabled) null else billing.entitlementSource.state,
            confirmedLessonSink = if (!enabled && advertisingReady) advertisingProcess.lessons else null,
            interstitialProcess = if (!enabled && advertisingReady) advertisingProcess.interstitial else null,
            rewardedAcquisition = if (!enabled && advertisingReady) advertisingProcess.rewarded else null,
            practiceCompletionBridge = if (!enabled && advertisingReady) advertisingProcess.practiceBridge else null,
            practiceAttemptEvents = if (!enabled && advertisingReady) advertisingProcess.practiceDispatcher else null,
            practiceAttemptIdentitySource = if (!enabled && advertisingReady) advertisingProcess.practiceIdentity else null,
            settingsExtraContent = {
                Text("Monetization Debug", color = Color(0xFFFA6E13),
                    modifier = Modifier.fillMaxWidth().clickable { showControls = true }.padding(16.dp))
                DebugConsentSettings()
                DebugAdvertisingSettings(advertisingProcess)
            })
    }
}

@Composable
private fun DebugControls(environment: MonetizationDebugEnvironment, enabled: Boolean,
    onEnabled: (Boolean) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(environment.scenario) }
    var revision by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    val runner = remember(scope) { DebugActionRunner(scope) }
    val busy = runner.busy
    BackHandler { if (!busy) onClose() }
    fun runAction(action: suspend () -> String?) {
        runner.start {
            outcome = null
            error = null
            try { outcome = action(); error = null; revision++ }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "Debug action failed" }
        }
    }
    LaunchedEffect(revision) {
        info = try {
            val snapshot = environment.repository.entitlementSnapshot()
            val lessonStatus = try { environment.repository.status(environment.lesson) }
                catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            "Premium: ${if (!snapshot.premiumVerificationAvailable) "unavailable" else snapshot.premium}\n" +
                "Storage: ${if (snapshot.temporaryPassesAvailable) "available" else "unavailable"}\n" +
                "Time: ${snapshot.evaluatedAtMillis} ms UTC\n" +
                "Lesson ${environment.lesson.id}: $lessonStatus\n" +
                "Active lesson passes: ${snapshot.activeLessonPasses}"
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { "Status unavailable: ${e.message}" }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF111115)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Monetization Debug", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Text("SIMULATION ONLY — no real ads or purchases", color = Color(0xFFFA6E13))
        Text("Validation: ${if (enabled) "enabled" else "disabled"} · Access enforcement: ${if (enabled) "enabled" else "normal default"}", color = Color.White)
        Text("Current scenario: ${environment.scenario.label}", color = Color.White)
        Text(info, color = Color.LightGray)
        Box {
            Button(onClick = { menu = true }, enabled = !busy) { Text("Scenario: ${selected.label}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DebugScenario.entries.forEach { value ->
                    DropdownMenuItem(text = { Text(value.label) }, onClick = { selected = value; menu = false })
                }
            }
        }
        Button(enabled = !busy, onClick = { runAction { environment.apply(selected); onEnabled(true); null } }) { Text("Apply scenario") }
        Button(enabled = !busy, onClick = { runAction { environment.apply(DebugScenario.FREE); selected = DebugScenario.FREE; null } }) { Text("Reset debug state") }
        Button(enabled = !busy, onClick = { onEnabled(false); onClose() }) { Text("Disable validation") }
        Text("Simulated clock", color = Color.White)
        listOf("Advance 1 minute" to 60_000L, "Advance 1 hour" to 3_600_000L,
            "Advance ${PassKind.LESSON.durationMillis / 3_600_000L} hours" to PassKind.LESSON.durationMillis).forEach { (label, millis) ->
            OutlinedButton(enabled = !busy, onClick = { runAction { environment.clock.advance(millis); null } }) { Text(label) }
        }
        OutlinedButton(enabled = !busy, onClick = { runAction {
            val snapshot = environment.repository.entitlementSnapshot()
            val expiry = snapshot.activeLessonPasses.values.maxOrNull()
                ?: error("No active pass to expire")
            environment.clock.advance((expiry - environment.clock.time + 1).coerceAtLeast(0))
            null
        } }) { Text("Advance beyond pass expiration") }
        OutlinedButton(enabled = !busy, onClick = { runAction { environment.premium.enabled = !environment.premium.enabled; null } }) { Text("Toggle simulated Premium") }
        OutlinedButton(enabled = !busy, onClick = { runAction { environment.premium.unavailable = !environment.premium.unavailable; null } }) { Text("Toggle Premium verification failure") }
        OutlinedButton(enabled = !busy, onClick = { runAction { environment.storage.unavailable = !environment.storage.unavailable; null } }) { Text("Toggle storage failure") }
        listOf("Simulate lesson 4 reward" to environment.lesson, "Simulate lesson 5 reward" to environment.otherLesson).forEach { (label, target: PassTarget) ->
            OutlinedButton(enabled = !busy, onClick = { runAction {
                val id = UUID.randomUUID().toString()
                when (val result = environment.simulatedReward(target, "simulation-$id", "simulation-event-$id")) {
                    is SimulatedRewardOutcome.Selection -> "Target selection: ${result.result}"
                    is SimulatedRewardOutcome.Session -> "Session creation: ${result.result}"
                    is SimulatedRewardOutcome.Recorded -> "Reward outcome: ${result.result}"
                    is SimulatedRewardOutcome.Unavailable -> "${result.stage} unavailable: ${result.detail}"
                }
            } }) { Text(label) }
        }
        error?.let { Text(it, color = Color(0xFFFF8888)) }
        outcome?.let { Text(it, color = Color.White) }
        Button(enabled = !busy, onClick = onClose) { Text("Back to app") }
    }
}
