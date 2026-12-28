package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.presentation.theme.AppOverlayChoiceRow

import com.example.learndsandalgorithm.presentation.theme.AppOverlayAlertDialog

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.flow.StateFlow
import com.example.learndsandalgorithm.core.billing.PremiumBillingActions
import com.example.learndsandalgorithm.core.billing.PurchaseCheckStatus
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.PlaybackPreferencesRepository
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.presentation.theme.*
import com.example.learndsandalgorithm.core.platform.applicationVersion
import com.example.learndsandalgorithm.domain.model.UserStats
import com.example.learndsandalgorithm.presentation.home.HomeStatistics
import com.example.learndsandalgorithm.presentation.home.loadEducationalStats
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CancellationException

private val Orange = Color(0xFFFA6E13)
private val Secondary = Color(0xFF9CA3AF)

internal fun resetProgressIfConfirmed(confirmed: Boolean, repository: ProgressRepository): Boolean {
    if (!confirmed) return false
    repository.resetProgress()
    return true
}

internal fun formatPlaybackSpeed(speed: Float): String =
    if (speed % 1f == 0f) "${speed.toInt()}x" else "${speed}x"

@Composable
internal fun SettingsScreen(onBack: () -> Unit, preferences: PlaybackPreferencesRepository, progressRepository: ProgressRepository,
    monetizationRepository: MonetizationRepository, contentRepository: ContentRepository, onOpenPremium: () -> Unit, onReset: () -> Unit, onOpenMyPasses: () -> Unit = {},
    extraContent: (@Composable () -> Unit)? = null,
    entitlementObservation: StateFlow<CommercialEntitlement>? = null, billing: PremiumBillingActions? = null) {
    val (premiumState, _) = rememberPremiumEntitlement(monetizationRepository, entitlementObservation)
    val purchaseCheck = billing?.recovery?.collectAsState()?.value
    val version = applicationVersion()
    val uriHandler = LocalUriHandler.current
    var speed by remember { mutableStateOf(preferences.getDefaultSpeed()) }
    var speedDialog by remember { mutableStateOf(false) }
    var resetDialog by remember { mutableStateOf(false) }
    var statsDialog by remember { mutableStateOf(false) }
    var statistics by remember { mutableStateOf<UserStats?>(null) }
    var statsLoading by remember { mutableStateOf(false) }
    var aboutDialog by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(statsDialog) {
        if (statsDialog) {
            statistics = null
            statsLoading = true
            try { statistics = loadEducationalStats(progressRepository, contentRepository) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { statistics = null }
            finally { statsLoading = false }
        }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF111115))) {
        Row(Modifier.fillMaxWidth().padding(AppSpacing.medium)) {
            Box(Modifier.size(AppTouchTarget.minimum).semantics { contentDescription = "Back from Settings" }.clickable { onBack() }, contentAlignment = Alignment.Center) {
                Text("‹", color = Orange, style = AppTypography.sectionTitle)
            }
            Text("Settings", Modifier.padding(12.dp), color = Color.White, style = AppTypography.sectionTitle)
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(AppSpacing.large), verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
            SettingsSection("Premium") {
                PremiumSettingsCard(premiumState, onOpenPremium)
                if (billing != null) {
                    SettingsRow("Restore Purchases", if (purchaseCheck == PurchaseCheckStatus.CHECKING) "Checking…" else "",
                        onClick = if (purchaseCheck == PurchaseCheckStatus.CHECKING) null else {
                            { if (!billing.requestRestoration()) error = "Could not request a purchase check." }
                        })
                    Text(purchaseCheckMessage(purchaseCheck ?: PurchaseCheckStatus.IDLE), color = Secondary,
                        style = AppTypography.caption, modifier = Modifier.padding(AppCardPadding.standard))
                }
            }
            SettingsSection("Passes") { SettingsRow("My Passes", "") { onOpenMyPasses() } }
            SettingsSection("Preferences") {
                SettingsRow("Appearance", "Coming soon"); SettingsRow("Language", "English")
                SettingsRow("Playback Speed", formatPlaybackSpeed(speed)) { speedDialog = true }
                SettingsRow("Study Reminders", "Coming soon")
            }
            SettingsSection("Learning & Data") {
                SettingsRow("Learning Statistics", "") { statsDialog = true }
                SettingsRow("Export Progress", "Coming soon")
                SettingsRow("Reset Progress", "") { resetDialog = true }
            }
            SettingsSection("Support") { listOf("Contact Support", "Report an Issue", "Suggest a Feature", "Rate the App", "Share the App").forEach { SettingsRow(it, "Unavailable") } }
            SettingsSection("Legal") {
                SettingsRow("Privacy Policy", "") {
                    runCatching { uriHandler.openUri(PRIVACY_POLICY_URL) }
                        .onFailure { error = "Could not open the privacy policy." }
                }
                SettingsRow("Terms of Use", "Unavailable")
                if (extraContent == null) SettingsRow("Privacy Choices", "Coming soon")
            }
            SettingsSection("About") { SettingsRow("About the App", "") { aboutDialog = true }; SettingsRow("Open Source Licenses", "Unavailable"); SettingsRow("App Version", version ?: "Unavailable") }
            extraContent?.invoke()
            Text("Learn DS and Algorithms · TroyaDev", color = Secondary, style = AppTypography.caption)
        }
    }
    if (speedDialog) AppOverlayAlertDialog(onDismissRequest = { speedDialog = false }, title = { Text("Playback Speed") }, text = {
        Column { PlaybackPreferencesRepository.supportedSpeeds.forEach { value -> AppOverlayChoiceRow(formatPlaybackSpeed(value), isSelected = value == speed) {
            runCatching { preferences.setDefaultSpeed(value) }.onSuccess { speed = value; speedDialog = false }.onFailure { error = "Could not save playback speed." }
        } } }
    }, confirmButton = { TextButton(onClick = { speedDialog = false }) { Text("Close") } })
    if (resetDialog) AppOverlayAlertDialog(destructiveConfirm = true, onDismissRequest = { resetDialog = false }, title = { Text("Reset Progress?") }, text = { Text("Completed lessons, saved lesson answers, practice results, earned XP, and study streak will be permanently reset. Purchases, passes, reward progress, and preferences will be preserved.") },
        confirmButton = { TextButton(onClick = { resetDialog = false; runCatching { resetProgressIfConfirmed(true, progressRepository) }.onSuccess { onReset() }.onFailure { onReset(); error = "Could not reset progress. Some data may remain." } }) { Text("Reset Progress") } },
        dismissButton = { TextButton(onClick = { resetDialog = false }) { Text("Cancel") } })
    if (statsDialog) AppOverlayAlertDialog(onDismissRequest = { statsDialog = false }, title = { Text("Learning Statistics") }, text = {
        if (statsLoading) CircularProgressIndicator() else HomeStatistics(statistics)
    }, confirmButton = { TextButton(onClick = { statsDialog = false }) { Text("Close") } })
    if (aboutDialog) AppOverlayAlertDialog(onDismissRequest = { aboutDialog = false }, title = { Text("Learn DS and Algorithms") }, text = { Text("Learn data structures and algorithms through lessons, visualizations, and practice.") }, confirmButton = { TextButton(onClick = { aboutDialog = false }) { Text("Close") } })
    error?.let { message -> AppOverlayAlertDialog(onDismissRequest = { error = null }, title = { Text("Unable to complete action") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { error = null }) { Text("Close") } }) }
}

@Composable
private fun PremiumSettingsCard(state: PremiumEntitlementState, onOpen: () -> Unit) {
    val presentation = premiumSettingsPresentation(state)
    Row(Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum).clickable { onOpen() }
        .padding(AppCardPadding.standard), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
        Box(Modifier.size(AppIconSize.boxLarge).background(Color(0xFF38251B), RoundedCornerShape(AppCornerRadius.compact)),
            contentAlignment = Alignment.Center) { PremiumCrown(Modifier.size(AppIconSize.large)) }
        Column(Modifier.weight(1f)) {
            Text(presentation.title, color = Color.White, style = AppTypography.cardTitle)
            Text(presentation.detail, color = if (state == PremiumEntitlementState.ACTIVE) Orange else Secondary,
                style = AppTypography.caption)
            if (presentation.showUpgrade) {
                Text("Upgrade to Premium", color = Orange, style = AppTypography.caption)
            }
        }
        Text("›", color = Orange, style = AppTypography.sectionTitle)
    }
}

@Composable private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Orange, style = AppTypography.sectionHeader)
        Surface(color = Color(0xFF1A1A22), shape = RoundedCornerShape(AppCornerRadius.card), border = BorderStroke(1.dp, Color(0xFF262632))) { Column(Modifier.fillMaxWidth(), content = content) }
    }
}
@Composable private fun SettingsRow(title: String, detail: String, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum).then(if (onClick != null) Modifier.clickable { onClick() } else Modifier).padding(AppCardPadding.standard), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, Modifier.weight(1f), color = if (onClick == null) Secondary else Color.White, style = AppTypography.bodyPrimary)
        if (detail.isNotEmpty()) Text(detail, color = Secondary, style = AppTypography.caption)
    }
}
