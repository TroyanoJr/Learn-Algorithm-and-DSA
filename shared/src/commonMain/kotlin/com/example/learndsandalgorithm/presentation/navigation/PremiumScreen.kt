package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.presentation.theme.AppOverlayAlertDialog

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.flow.StateFlow
import com.example.learndsandalgorithm.core.billing.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.presentation.theme.*
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner

internal const val PRIVACY_POLICY_URL = "https://troyanojr.github.io/learn-ds-algorithms-privacy/"

private val PremiumBackground = Color(0xFF111115)
private val PremiumCard = Color(0xFF1A1A22)
private val PremiumBorder = Color(0xFF262632)
private val PremiumOrange = Color(0xFFFA6E13)
private val PremiumSecondary = Color(0xFF9CA3AF)
private val PremiumContainer = Color(0xFF38251B)

internal enum class PremiumEntitlementState { LOADING, FREE, ACTIVE, FAILED }
internal enum class PremiumPlaceholderAction { PURCHASE, RESTORE, TERMS, PRIVACY }
internal data class PremiumSettingsPresentation(val title: String, val detail: String, val showUpgrade: Boolean)

internal fun premiumSettingsPresentation(state: PremiumEntitlementState): PremiumSettingsPresentation = when (state) {
    PremiumEntitlementState.ACTIVE -> PremiumSettingsPresentation("Premium Lifetime", "Active", false)
    PremiumEntitlementState.FREE -> PremiumSettingsPresentation("Learn DSA Premium", "Lifetime access · No ads", true)
    PremiumEntitlementState.LOADING -> PremiumSettingsPresentation("Checking Premium status", "Please wait", false)
    PremiumEntitlementState.FAILED -> PremiumSettingsPresentation("Premium status unavailable", "Open to try again", false)
}

internal fun showPremiumPurchase(state: PremiumEntitlementState): Boolean = state == PremiumEntitlementState.FREE

internal suspend fun loadPremiumEntitlement(repository: MonetizationRepository): PremiumEntitlementState = try {
    val snapshot = repository.entitlementSnapshot()
    when {
        !snapshot.premiumVerificationAvailable -> PremiumEntitlementState.FAILED
        snapshot.premium -> PremiumEntitlementState.ACTIVE
        else -> PremiumEntitlementState.FREE
    }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    PremiumEntitlementState.FAILED
}

internal fun premiumPlaceholderMessage(action: PremiumPlaceholderAction): String = when (action) {
    PremiumPlaceholderAction.PURCHASE -> "Purchases are not available yet."
    PremiumPlaceholderAction.RESTORE -> "Purchase restoration is not available yet."
    PremiumPlaceholderAction.TERMS -> "Terms are not available yet."
    PremiumPlaceholderAction.PRIVACY -> "The privacy policy is not available yet."
}

/** Observation is presentation only. Access and payment boundaries must use their own fresh checks. */
internal fun observedPremiumState(value: CommercialEntitlement): PremiumEntitlementState = when (value) {
    CommercialEntitlement.VERIFIED_PREMIUM -> PremiumEntitlementState.ACTIVE
    CommercialEntitlement.VERIFIED_NON_PREMIUM -> PremiumEntitlementState.FREE
    CommercialEntitlement.UNKNOWN -> PremiumEntitlementState.FAILED
}

@Composable
internal fun rememberPremiumEntitlement(repository: MonetizationRepository,
    observation: StateFlow<CommercialEntitlement>? = null): Pair<PremiumEntitlementState, () -> Unit> {
    var state by remember(repository, observation) { mutableStateOf(PremiumEntitlementState.LOADING) }
    var generation by remember(repository, observation) { mutableStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    val observed = observation?.collectAsState()?.value
    LaunchedEffect(repository, observation, generation, lifecycleState) {
        if (lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            state = PremiumEntitlementState.LOADING
            state = loadPremiumEntitlement(repository)
        }
    }
    // Do not retain a stale ACTIVE or FREE while recovery invalidates the process observation.
    return (observed?.let(::observedPremiumState) ?: state) to {
        state = PremiumEntitlementState.LOADING; generation++
    }
}

/** Crown is shared by the Premium hero and Settings card. */
@Composable
internal fun PremiumCrown(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val crown = Path().apply {
            moveTo(size.width * .13f, size.height * .27f)
            lineTo(size.width * .32f, size.height * .43f)
            lineTo(size.width * .5f, size.height * .16f)
            lineTo(size.width * .68f, size.height * .43f)
            lineTo(size.width * .87f, size.height * .27f)
            lineTo(size.width * .78f, size.height * .73f)
            lineTo(size.width * .22f, size.height * .73f)
            close()
        }
        drawPath(crown, PremiumOrange)
        drawLine(PremiumOrange, Offset(size.width * .22f, size.height * .82f),
            Offset(size.width * .78f, size.height * .82f), strokeWidth = size.width * .07f)
    }
}

internal fun premiumHeroHeight(availableHeight: Dp): Dp = (availableHeight * 0.13f).coerceIn(72.dp, 120.dp)

@Composable
private fun PremiumHero(height: Dp) {
    Box(Modifier.size(width = height * (216f / 136f), height = height), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val line = PremiumOrange.copy(alpha = .22f)
            val nodes = listOf(Offset(size.width * .5f, size.height * .11f),
                Offset(size.width * .18f, size.height * .38f), Offset(size.width * .82f, size.height * .38f),
                Offset(size.width * .08f, size.height * .78f), Offset(size.width * .30f, size.height * .80f),
                Offset(size.width * .70f, size.height * .80f), Offset(size.width * .92f, size.height * .78f))
            listOf(0 to 1, 0 to 2, 1 to 3, 1 to 4, 2 to 5, 2 to 6).forEach { (a, b) ->
                drawLine(line, nodes[a], nodes[b], strokeWidth = 1.dp.toPx())
            }
            nodes.forEach { drawCircle(line, radius = 4.dp.toPx(), center = it, style = Stroke(1.dp.toPx())) }
        }
        Box(Modifier.size(height * (86f / 136f)).background(PremiumContainer, CircleShape), contentAlignment = Alignment.Center) {
            PremiumCrown(Modifier.size(height * (48f / 136f)))
        }
    }
}

private data class PremiumBenefit(val icon: String, val title: String, val detail: String)
private val premiumBenefits = listOf(
    PremiumBenefit("▦", "Complete DSA Curriculum", "Access every lesson across all topics."),
    PremiumBenefit("∞", "Unlimited Interactive Learning", "Explore every algorithm and visualizer."),
    PremiumBenefit("◆", "Master Advanced Concepts", "Build deeper problem-solving skills."),
    PremiumBenefit("✦", "100% Ad-Free Experience", "Focus entirely on learning.")
)

@Composable
private fun PremiumBenefitsCard() {
    Surface(color = PremiumCard, shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, PremiumBorder), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AppCardPadding.standard), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            premiumBenefits.forEach { benefit ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Box(Modifier.size(AppIconSize.boxLarge).background(PremiumContainer, RoundedCornerShape(AppCornerRadius.compact)),
                        contentAlignment = Alignment.Center) {
                        Text(benefit.icon, color = PremiumOrange, style = AppTypography.sectionTitle)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(benefit.title, color = Color.White, style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold))
                        Text(benefit.detail, color = PremiumSecondary, style = AppTypography.caption)
                    }
                    Text("✓", color = PremiumOrange, style = AppTypography.sectionTitle)
                }
            }
        }
    }
}

@Composable
internal fun PremiumScreen(
    repository: MonetizationRepository,
    onClose: () -> Unit,
    entitlementObservation: StateFlow<CommercialEntitlement>? = null,
    billing: PremiumBillingActions? = null
) {
    val (entitlement, retry) = rememberPremiumEntitlement(repository, entitlementObservation)
    val uriHandler = LocalUriHandler.current
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    val productSnapshot = billing?.snapshot?.collectAsState()?.value
    val connection = billing?.connection?.collectAsState()?.value
    val check = billing?.recovery?.collectAsState()?.value
    val diagnostic = billing?.diagnostics?.collectAsState()?.value
    var refreshVersion by remember(billing) { mutableIntStateOf(0) }
    var purchasePending by remember(billing) { mutableStateOf(false) }
    LaunchedEffect(billing, lifecycleState, refreshVersion) {
        if (billing != null && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) {
            try { billing.refreshProduct() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { notice = "Could not load the store product." }
        }
    }
    val storePrice = if (connection != null && productSnapshot != null)
        localizedLifetimePrice(connection, productSnapshot) else null
    val canBuy = billing != null && billing.purchaseEnabled && !purchasePending &&
        entitlement == PremiumEntitlementState.FREE && connection != null && productSnapshot != null && check != null &&
        purchaseAvailable(connection, productSnapshot, check)

    BoxWithConstraints(Modifier.fillMaxSize().background(PremiumBackground).safeDrawingPadding()) {
      val heroHeight = premiumHeroHeight(maxHeight)
      Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 520.dp).fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(AppTouchTarget.minimum).semantics { contentDescription = "Close Premium" }
                .clickable { onClose() }, contentAlignment = Alignment.Center) {
                Text("×", color = Color.White, style = AppTypography.headerTitle)
            }
        }
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            .padding(horizontal = AppSpacing.large, vertical = AppSpacing.small),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            if (diagnostic != null) Text("Store diagnostic: $diagnostic", color = PremiumSecondary,
                style = AppTypography.caption, textAlign = TextAlign.Center)
            when (entitlement) {
                PremiumEntitlementState.LOADING -> {
                    CircularProgressIndicator(color = PremiumOrange, modifier = Modifier.padding(AppSpacing.extraLarge))
                    Text("Checking Premium status…", color = PremiumSecondary, style = AppTypography.bodySecondary)
                }
                PremiumEntitlementState.FAILED -> {
                    Text("Unable to check Premium status.", color = Color.White, style = AppTypography.sectionTitle,
                        textAlign = TextAlign.Center)
                    Text("Please try again.", color = PremiumSecondary, style = AppTypography.bodySecondary)
                    PremiumAction("Retry", primary = true, enabled = check != PurchaseCheckStatus.CHECKING, onClick = {
                        if (billing != null && !billing.requestRestoration()) {
                            notice = "Could not request a purchase check. Please try again."
                        }
                        retry(); refreshVersion++
                    })
                }
                PremiumEntitlementState.FREE, PremiumEntitlementState.ACTIVE -> {
                    PremiumHero(heroHeight)
                    Text("LEARN DSA PREMIUM", color = PremiumOrange, style = AppTypography.sectionHeader,
                        textAlign = TextAlign.Center)
                    Text(if (entitlement == PremiumEntitlementState.ACTIVE) "Premium Lifetime is active." else "Unlock your full potential.",
                        color = Color.White, style = AppTypography.displayTitle, textAlign = TextAlign.Center)
                    Text(if (entitlement == PremiumEntitlementState.ACTIVE) "Enjoy permanent access and ad-free learning." else "Master data structures and algorithms without limits.",
                        color = PremiumSecondary, style = AppTypography.bodySecondary, textAlign = TextAlign.Center)
                    PremiumBenefitsCard()
                    if (showPremiumPurchase(entitlement)) {
                        Surface(color = PremiumCard, shape = RoundedCornerShape(AppCornerRadius.card),
                            border = BorderStroke(1.dp, PremiumOrange.copy(alpha = .5f)), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(AppCardPadding.standard), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
                                Text("ONE-TIME PURCHASE", color = PremiumOrange, style = AppTypography.sectionHeader)
                                Text(storePrice ?: "Price unavailable", color = Color.White, style = AppTypography.displayTitle)
                                Text("Lifetime Access", color = Color.White, style = AppTypography.cardTitle)
                                Text("Pay once. Learn forever.", color = PremiumSecondary, style = AppTypography.bodySecondary)
                                Text(purchaseCapabilityMessage(billing?.purchaseEnabled == true, connection, productSnapshot),
                                    color = PremiumSecondary, style = AppTypography.caption, textAlign = TextAlign.Center)
                            }
                        }
                        PremiumAction("Unlock Premium Forever", primary = true, enabled = canBuy) {
                            if (billing == null) notice = premiumPlaceholderMessage(PremiumPlaceholderAction.PURCHASE)
                            else if (!purchasePending && canBuy) {
                                purchasePending = true
                                scope.launch {
                                    try { notice = purchaseOutcomeMessage(billing.requestPurchase()) }
                                    finally { purchasePending = false }
                                }
                            }
                        }
                        if (billing != null && storePrice == null) PremiumAction("Retry store price") { refreshVersion++ }
                        PremiumAction("Continue with Free", onClick = onClose)
                        if (billing == null) PremiumAction("Restore Purchases") {
                            notice = premiumPlaceholderMessage(PremiumPlaceholderAction.RESTORE)
                        }
                    } else {
                        Text("Premium Lifetime · Active", color = PremiumOrange, style = AppTypography.cardTitle,
                            textAlign = TextAlign.Center)
                    }
                    Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.widthIn(min = AppTouchTarget.minimum).heightIn(min = AppTouchTarget.minimum).clickable {
                            runCatching { uriHandler.openUri(PRIVACY_POLICY_URL) }
                                .onFailure { notice = "Could not open the privacy policy. Please try again." }
                        }.padding(horizontal = AppSpacing.small), contentAlignment = Alignment.Center) {
                            Text("Privacy Policy", color = PremiumSecondary, style = AppTypography.caption)
                        }
                    }
                }
            }
            if (billing != null) {
                if (entitlement == PremiumEntitlementState.FAILED) {
                    Text("Purchase verification is currently unavailable. No payment will be initiated.",
                        color = PremiumSecondary, style = AppTypography.caption, textAlign = TextAlign.Center)
                }
                PremiumAction("Restore Purchases", enabled = check != PurchaseCheckStatus.CHECKING) {
                    if (!billing.requestRestoration()) notice = "Could not request a purchase check. Please try again."
                }
                Text(purchaseCheckMessage(check ?: PurchaseCheckStatus.IDLE), color = PremiumSecondary,
                    style = AppTypography.caption, textAlign = TextAlign.Center)
            }
        }
    }
    }
    notice?.let { message ->
        AppOverlayAlertDialog(onDismissRequest = { notice = null }, title = { Text("Purchase information") }, text = { Text(message) },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("Close") } })
    }
}

@Composable
private fun PremiumAction(label: String, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Surface(color = if (primary) PremiumOrange else Color.Transparent,
        shape = RoundedCornerShape(AppCornerRadius.card), modifier = Modifier.fillMaxWidth()
            .heightIn(min = AppTouchTarget.minimum).clickable(enabled = enabled, onClick = onClick)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(AppCardPadding.standard)) {
            Text(label, color = (if (primary) PremiumBackground else Color.White).copy(alpha = if (enabled) 1f else .5f),
                style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
        }
    }
}

internal fun purchaseCheckMessage(status: PurchaseCheckStatus): String = when (status) {
    PurchaseCheckStatus.IDLE -> "Check existing purchases without making a payment."
    PurchaseCheckStatus.CHECKING -> "Checking existing purchases…"
    PurchaseCheckStatus.CHECKED -> "Purchase check complete. Premium status depends on verified entitlement."
    PurchaseCheckStatus.INCOMPLETE -> "Purchase check incomplete. Verification may still be required."
    PurchaseCheckStatus.RETRY_REQUIRED -> "Purchase check unavailable. Please retry."
}

internal fun purchaseOutcomeMessage(outcome: LifetimePurchaseOutcome?): String = when (outcome) {
    null -> "Purchase is not available or could not be authorized."
    LifetimePurchaseOutcome.FLOW_ACTIVE -> "Google Play purchase flow opened. Awaiting verification."
    LifetimePurchaseOutcome.PENDING -> "Purchase pending. Premium is not yet verified."
    LifetimePurchaseOutcome.PURCHASED_UNVERIFIED -> "Purchase reported. Awaiting verification."
    LifetimePurchaseOutcome.USER_CANCELLED -> "Purchase cancelled."
    LifetimePurchaseOutcome.ITEM_ALREADY_OWNED -> "Google Play reports an existing purchase. Checking ownership."
    LifetimePurchaseOutcome.OUTCOME_UNKNOWN -> "Purchase outcome could not be confirmed. Check existing purchases."
    LifetimePurchaseOutcome.FULLSCREEN_BUSY -> "Another fullscreen operation is in progress."
    LifetimePurchaseOutcome.HOST_UNAVAILABLE -> "Purchase screen unavailable. Return to the app and retry."
    else -> "Purchase could not be started. Please try again."
}
