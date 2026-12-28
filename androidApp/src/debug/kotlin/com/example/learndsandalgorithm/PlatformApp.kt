package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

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
import kotlinx.coroutines.withTimeoutOrNull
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
    val debugOwner = remember { IntegratedDebugOwnerHolder.get(context.applicationContext) }
    val debugGraph by debugOwner.graph.collectAsState()
    DisposableEffect(activity) {
        if (activity != null) advertisingProcess.attach(activity, debugOwner.boundaries)
        onDispose { }
    }
    val environment = debugOwner.environment
    val mode by debugOwner.mode.collectAsState()
    val enabled = mode.mode == DebugAdvertisingMode.SIMULATION_ONLY || mode.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS
    val integrated = mode.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS
    val unstable = mode.mode == DebugAdvertisingMode.TRANSITIONING || mode.mode == DebugAdvertisingMode.RECOVERY_REQUIRED
    var showControls by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    if (showControls || unstable) {
        DebugControls(debugOwner, enabled, onEnabled = { debugOwner.setSimulation(it) }, onClose = {
            revision++
            showControls = false
        })
    } else {
        val config = remember(enabled, revision, integrated) {
            if (enabled && !integrated) AppMonetizationConfiguration(environment.storage, environment.clock, environment.premium, true) else null
        }
        App(configuration = config, instanceKey = if (enabled) "debug-$revision" else "normal", advertising = DebugConsentProcess.foundation,
            processContainer = if (integrated) debugGraph.container else if (enabled) null else advertisingProcess.container,
            compositionOwnedProcessContainer = integrated,
            entitlementObservation = if (enabled) null else billing.entitlementSource.state,
            confirmedLessonSink = if (integrated) debugGraph.lessons else if (!enabled && advertisingReady) advertisingProcess.lessons else null,
            interstitialProcess = if (integrated) debugGraph.interstitial else if (!enabled && advertisingReady) advertisingProcess.interstitial else null,
            rewardedAcquisition = if (integrated) debugOwner.acquisition
                else if (!enabled && advertisingReady) advertisingProcess.rewarded else null,
            practiceCompletionBridge = if (integrated) debugGraph.practiceBridge else if (!enabled && advertisingReady) advertisingProcess.practiceBridge else null,
            practiceAttemptEvents = if (integrated) debugGraph.practiceDispatcher else if (!enabled && advertisingReady) advertisingProcess.practiceDispatcher else null,
            practiceAttemptIdentitySource = if (integrated) debugGraph.practiceIdentity else if (!enabled && advertisingReady) advertisingProcess.practiceIdentity else null,
            settingsExtraContent = {
                Text("Monetization Debug", color = Color(0xFFFA6E13),
                    modifier = Modifier.fillMaxWidth().clickable { if (!debugOwner.acquisition.blocksChanges) debugOwner.acquisition.retire(); showControls = true }.padding(16.dp))
                DebugConsentSettings()
                DebugAdvertisingSettings(advertisingProcess)
            })
    }
}

@Composable
private fun DebugControls(owner: IntegratedDebugOwner, enabled: Boolean,
    onEnabled: suspend (Boolean) -> Boolean, onClose: () -> Unit) {
    val environment = owner.environment
    val acquisition = owner.acquisition
    val mode by owner.mode.collectAsState()
    val rewardState by acquisition.state.collectAsState()
    val graph by owner.graph.collectAsState()
    val graphActive by graph.active.collectAsState()
    val interstitialAd by graph.adState.collectAsState()
    val practiceDecision by graph.practiceDecision.collectAsState()
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(environment.scenario) }
    var revision by remember { mutableIntStateOf(0) }
    var info by remember { mutableStateOf("") }
    var policyInfo by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    val runner = remember(scope) { DebugActionRunner(scope) }
    val busy = runner.busy
    val locked = acquisition.blocksChanges || mode.mode == DebugAdvertisingMode.TRANSITIONING || mode.mode == DebugAdvertisingMode.RECOVERY_REQUIRED
    val recovery = rewardState.phase == com.example.learndsandalgorithm.core.advertising.RewardedPhase.RECOVERY_REQUIRED
    BackHandler { if (!busy && mode.mode != DebugAdvertisingMode.TRANSITIONING && mode.mode != DebugAdvertisingMode.RECOVERY_REQUIRED) onClose() }
    fun runAction(requireSafe: Boolean = true, action: suspend () -> String?) {
        runner.start {
            outcome = null
            error = null
            try {
                check(!requireSafe || !owner.interstitialGraph.active.value ||
                    withTimeoutOrNull(1_000L) { owner.interstitialGraph.safeForModeChange() } == true) {
                    "An advertising presentation or Practice record is still unresolved"
                }
                outcome = action(); error = null; revision++
            }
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
    LaunchedEffect(revision, graphActive, interstitialAd) {
        policyInfo = if (!graphActive) "Unavailable" else try {
            val decision = graph.policy.diagnose()
            when {
                decision is com.example.learndsandalgorithm.core.advertising.PolicyDecision.Blocked && decision.reason.name != "AD_UNAVAILABLE" ->
                    "Blocked: " + decision.reason.name.lowercase().replace('_', ' ')
                interstitialAd.availability.name == "LOADING" -> "Loading"
                interstitialAd.availability.name == "READY" -> "Ready"
                else -> "Unavailable"
            }
        } catch (e: CancellationException) { throw e }
          catch (_: Exception) { "Unavailable" }

    }
    Column(Modifier.fillMaxSize().background(Color(0xFF111115)).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Monetization Debug", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Text("Advertising mode: ${mode.mode}", color = Color.White)
        mode.error?.let { Text(it, color = Color(0xFFFF8888)) }
        if (mode.mode == DebugAdvertisingMode.RECOVERY_REQUIRED) Button(enabled = !busy, onClick = { runAction(requireSafe = false) {
            check(owner.recoverMode()) { "Resolve the active presentation or accounting before retrying" }; null
        } }) { Text("Retry mode recovery") }
        Text(if (mode.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS) "INTEGRATED TEST ADS — no commercial rewards or purchases" else "Advertising mode: ${mode.mode}", color = Color(0xFFFA6E13))
        Text("Integrated test ads: ${if (mode.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS) "enabled" else "disabled"}", color = Color.White)
        Button(enabled = !busy && !locked && mode.mode != DebugAdvertisingMode.INTEGRATED_TEST_ADS, onClick = { runAction {
            check(owner.enableIntegrated()) { "Integrated test advertising is not ready or another operation is unresolved" }; null
        } }) { Text("Enable integrated test ads") }
        Button(enabled = !busy && !locked && mode.mode == DebugAdvertisingMode.INTEGRATED_TEST_ADS, onClick = { runAction {
            check(owner.disableIntegrated()) { "An advertising operation is still unresolved" }; null
        } }) { Text("Disable integrated test ads") }
        if (recovery) Button(enabled = !busy, onClick = { acquisition.recover() }) { Text("Retry test reward recovery") }
        if (locked) Text("Test advertisement or reward recovery in progress. Scenario and mode changes are disabled.", color = Color.LightGray)
        Text("Scenario: ${environment.scenario.label} · Ad: ${interstitialAd.availability}", color = Color.LightGray)
        Box {
            Button(onClick = { menu = true }, enabled = !busy && !locked) { Text("Scenario: ${selected.label}") }
            AppOverlayMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DebugScenario.entries.forEach { value ->
                    AppOverlayMenuItem(isSelected = value == selected, text = { Text(value.label) }, onClick = { selected = value; menu = false })
                }
            }
        }
        Button(enabled = !busy && !locked, onClick = { runAction {
            check(owner.applyScenario(selected)) { "Could not apply the scenario safely" }; null
        } }) { Text("Apply scenario") }
        Button(enabled = graphActive && !busy && !locked, onClick = { runAction {
            check(graph.prepareInterstitialTest()) { "Could not prepare the isolated policy safely" }
            "Preparation attempted; check ad readiness. A valid completion and policy eligibility are still required."
        } }) { Text("Prepare Interstitial test") }
        OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
            val expiry = environment.repository.entitlementSnapshot().activeLessonPasses.values.maxOrNull()
                ?: error("No active pass to expire")
            environment.clock.advance((expiry - environment.clock.time + 1).coerceAtLeast(0)); null
        } }) { Text("Expire Lesson Pass") }
        Button(enabled = !busy && !locked, onClick = { runAction {
            check(owner.applyScenario(DebugScenario.FREE)) { "Could not reset the scenario safely" }
            check(owner.resetInterstitial()) { "Scenario reset; isolated advertising policy could not be reset safely" }
            selected = DebugScenario.FREE; null
        } }) { Text("Reset test state") }
        Text("Interstitial: $policyInfo\nLast Practice decision: $practiceDecision\nAfter an opportunity is consumed, prepare another for immediate retesting.", color = Color.LightGray)
        TextButton(onClick = { advanced = !advanced }) { Text(if (advanced) "Hide advanced diagnostics" else "Advanced diagnostics") }
        if (advanced) {
        Text("Integrated Interstitial validation", color = Color.White, style = MaterialTheme.typography.titleMedium)
        Text("Rewarded: ${rewardState.phase}", color = Color.LightGray)
        OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
            check(owner.resetInterstitial()) { "Policy reset requires reliable observations and resolved advertising and Practice records" }
            "Isolated policy reset. Enable integrated test ads to start a fresh session."
        } }) { Text("Reset isolated advertising policy") }
        if (graphActive) {
            OutlinedButton(enabled = !busy && !locked, onClick = { runAction { graph.loadInterstitial(); null } }) { Text("Load integrated Interstitial test ad") }
            OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
                check(graph.advancePolicyTime(1_200_000L)) { "Could not advance policy time safely" }; null
            } }) { Text("Advance 20 minutes of foreground time") }
            OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
                check(graph.simulateSessionGap()) { "Could not simulate a background interval safely" }; null
            } }) { Text("Simulate 30-minute background interval") }
            OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
                check(graph.advanceToNextUtcDay()) { "Could not advance to the next UTC day safely" }; null
            } }) { Text("Advance to next simulated UTC day") }
        }
        Text("Validation: ${if (enabled) "enabled" else "disabled"} · Access enforcement: ${if (enabled) "enabled" else "normal default"}", color = Color.White)
        Text("Current scenario: ${environment.scenario.label}", color = Color.White)
        Text(info, color = Color.LightGray)
        Button(enabled = !busy && !locked, onClick = { runAction {
            check(onEnabled(false)) { "An advertising operation is still unresolved" }; onClose(); null
        } }) { Text("Disable validation") }
        Text("Simulated clock", color = Color.White)
        listOf("Advance 1 minute" to 60_000L, "Advance 1 hour" to 3_600_000L,
            "Advance ${PassKind.LESSON.durationMillis / 3_600_000L} hours" to PassKind.LESSON.durationMillis).forEach { (label, millis) ->
            OutlinedButton(enabled = !busy && !locked, onClick = { runAction { environment.clock.advance(millis); null } }) { Text(label) }
        }
        OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
            val snapshot = environment.repository.entitlementSnapshot()
            val expiry = snapshot.activeLessonPasses.values.maxOrNull()
                ?: error("No active pass to expire")
            environment.clock.advance((expiry - environment.clock.time + 1).coerceAtLeast(0))
            null
        } }) { Text("Advance beyond pass expiration") }
        OutlinedButton(enabled = !busy && !locked, onClick = { runAction { environment.premium.enabled = !environment.premium.enabled; null } }) { Text("Toggle simulated Premium") }
        OutlinedButton(enabled = !busy && !locked, onClick = { runAction { environment.premium.unavailable = !environment.premium.unavailable; null } }) { Text("Toggle Premium verification failure") }
        OutlinedButton(enabled = !busy && (!locked || recovery), onClick = { runAction(requireSafe = !recovery) {
            check(!recovery || environment.storage.unavailable) { "Restore storage before retrying recovery" }
            environment.storage.unavailable = !environment.storage.unavailable; null
        } }) { Text("Toggle storage failure") }
        listOf("Simulate lesson 4 reward" to environment.lesson, "Simulate lesson 5 reward" to environment.otherLesson).forEach { (label, target: PassTarget) ->
            OutlinedButton(enabled = !busy && !locked, onClick = { runAction {
                val id = UUID.randomUUID().toString()
                when (val result = environment.simulatedReward(target, "simulation-$id", "simulation-event-$id")) {
                    is SimulatedRewardOutcome.Selection -> "Target selection: ${result.result}"
                    is SimulatedRewardOutcome.Session -> "Session creation: ${result.result}"
                    is SimulatedRewardOutcome.Recorded -> "Reward outcome: ${result.result}"
                    is SimulatedRewardOutcome.Unavailable -> "${result.stage} unavailable: ${result.detail}"
                }
            } }) { Text(label) }
        }
        }
        error?.let { Text(it, color = Color(0xFFFF8888)) }
        outcome?.let { Text(it, color = Color.White) }
        Button(enabled = !busy && mode.mode != DebugAdvertisingMode.TRANSITIONING && mode.mode != DebugAdvertisingMode.RECOVERY_REQUIRED, onClick = onClose) { Text("Back to app") }
    }
}
