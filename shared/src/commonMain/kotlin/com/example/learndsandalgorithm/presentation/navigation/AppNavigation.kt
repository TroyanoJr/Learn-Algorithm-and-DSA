package com.example.learndsandalgorithm.presentation.navigation

import com.example.learndsandalgorithm.core.advertising.CommercialEntitlement
import kotlinx.coroutines.flow.StateFlow
import com.example.learndsandalgorithm.core.billing.PremiumBillingActions
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import com.example.learndsandalgorithm.presentation.learn.QuickReferenceScreen
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonRouteAuthorizer
import com.example.learndsandalgorithm.core.advertising.ConfirmedLessonSink
import com.example.learndsandalgorithm.core.advertising.LearnRewardedAcquisition
import com.example.learndsandalgorithm.core.advertising.LearnInterstitialProcess
import com.example.learndsandalgorithm.core.advertising.PracticeCompletionBridge
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptEvents
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptIdentitySource
import com.example.learndsandalgorithm.core.advertising.FullscreenGate
import com.example.learndsandalgorithm.core.advertising.LearnRouteLease
import com.example.learndsandalgorithm.core.advertising.LearnInterstitialResult
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.data.repository.LessonSession
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.core.platform.PlatformBackHandler
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.home.HomeScreen
import com.example.learndsandalgorithm.presentation.home.HomeViewModel
import com.example.learndsandalgorithm.presentation.learn.LearnScreen
import com.example.learndsandalgorithm.presentation.learn.LearnSearchIndex
import com.example.learndsandalgorithm.presentation.learn.LessonDetailScreen
import com.example.learndsandalgorithm.presentation.learn.LessonViewModel
import com.example.learndsandalgorithm.presentation.learn.TopicLessonsScreen
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.presentation.practice.PracticeScreen
import com.example.learndsandalgorithm.presentation.practice.TopicQuizFlow
import com.example.learndsandalgorithm.presentation.practice.rememberPracticeAccessRefresh
import com.example.learndsandalgorithm.data.repository.PlaybackPreferencesRepository
import com.example.learndsandalgorithm.presentation.theme.AppCardPadding
import com.example.learndsandalgorithm.presentation.theme.AppCornerRadius
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppSpacing
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.example.learndsandalgorithm.core.advertising.PracticeAttemptDispatcher

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF1A1A22)
private val OrangeAccent = Color(0xFFFA6E13)
private val TextSecondary = Color(0xFF9CA3AF)
private val SubtleBorderColor = Color(0xFF262632)

internal fun appDestinationFromSavedName(name: String?, fallback: AppDestination): AppDestination =
    AppDestination.entries.firstOrNull { it.name == name } ?: fallback

/** The callback's visible label does not override the route that opened the quiz. */
internal fun practiceResultsTarget(originName: String?, attemptId: String?): String? =
    attemptId?.takeIf { originName == AppDestination.PRACTICE.name && it.isNotBlank() && it == it.trim() }

internal suspend fun awaitPracticeCompletionAccounting(wait: suspend () -> Boolean): Boolean =
    withTimeoutOrNull(250L) { wait() } == true

/** The action is the route mutation itself and must remain short and non-suspending. */
internal suspend fun commitPracticeNavigation(owner: LearnInterstitialProcess?, gate: FullscreenGate?, action: () -> Unit): Boolean {
    if (owner != null) {
        if (gate != null && !owner.sharesFullscreenGate(gate)) return false
        return owner.continueNavigationIfIdle(action)
    }
    if (gate != null) return gate.runIfAvailable(action)
    action()
    return true
}

/** Runs only in the screen's coroutine; the process owner never receives these UI callbacks. */
internal suspend fun finishCelebrationLease(lease: LearnRouteLease, pending: Deferred<LearnInterstitialResult>,
    owner: () -> LearnRouteLease?, current: () -> Boolean, clear: () -> Unit,
    fullscreenAvailable: suspend () -> Boolean = { true }): Boolean {
    var completed = false
    var navigate = false
    try { completed = pending.await() != LearnInterstitialResult.BUSY && fullscreenAvailable() }
    catch (e: CancellationException) { throw e }
    catch (_: Exception) { /* Unknown outcome is not permission to navigate. */ }
    finally {
        if (owner() === lease) {
            try { navigate = completed && lease.isCurrent && current() }
            finally { clear(); lease.invalidate() }
        } else {
            lease.invalidate()
        }
    }
    return navigate
}

private fun buildVectorIcon(name: String, block: PathBuilder.() -> Unit): ImageVector {
    return ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).path(
        fill = SolidColor(Color.White),
        pathBuilder = block
    ).build()
}

private val IconHome = buildVectorIcon("Home") {
    moveTo(10f, 20f)
    verticalLineTo(14f)
    horizontalLineTo(14f)
    verticalLineTo(20f)
    horizontalLineTo(19f)
    verticalLineTo(11f)
    horizontalLineTo(22f)
    lineTo(12f, 3f)
    lineTo(2f, 11f)
    horizontalLineTo(5f)
    verticalLineTo(20f)
    horizontalLineTo(10f)
    close()
}

private val IconBook = buildVectorIcon("Book") {
    moveTo(18f, 2f)
    horizontalLineTo(6f)
    curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f)
    verticalLineTo(20f)
    curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
    horizontalLineTo(18f)
    curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
    verticalLineTo(4f)
    curveTo(20f, 2.9f, 19.1f, 2f, 18f, 2f)
    close()
    moveTo(6f, 4f)
    horizontalLineTo(11f)
    verticalLineTo(12f)
    lineTo(8.5f, 10.5f)
    lineTo(6f, 12f)
    verticalLineTo(4f)
    close()
}

private val IconTarget = buildVectorIcon("Target") {
    moveTo(12f, 2f)
    curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
    curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
    curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
    curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f)
    close()
    moveTo(12f, 18f)
    curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
    curveTo(6f, 8.69f, 8.69f, 6f, 12f, 6f)
    curveTo(15.31f, 6f, 18f, 8.69f, 18f, 12f)
    curveTo(18f, 15.31f, 15.31f, 18f, 12f, 18f)
    close()
    moveTo(12f, 8f)
    curveTo(9.79f, 8f, 8f, 9.79f, 8f, 12f)
    curveTo(8f, 14.21f, 9.79f, 16f, 12f, 16f)
    curveTo(14.21f, 16f, 16f, 14.21f, 16f, 12f)
    curveTo(16f, 9.79f, 14.21f, 8f, 12f, 8f)
    close()
}

private fun getDestinationIcon(destination: AppDestination): ImageVector = when (destination) {
    AppDestination.HOME -> IconHome
    AppDestination.LEARN -> IconBook
    AppDestination.PRACTICE -> IconTarget
}

internal fun shouldShowBottomNavigation(settingsOpen: Boolean, lessonId: String?, topicId: String?, quizActive: Boolean,
    premiumOpen: Boolean = false, myPassesOpen: Boolean = false): Boolean =
    !settingsOpen && !premiumOpen && !myPassesOpen && lessonId == null && topicId == null && !quizActive

internal data class SettingsRouteSnapshot(
    val settingsOpen: Boolean, val lessonId: String?, val topicId: String?,
    val topicTitle: String, val quizActive: Boolean, val destination: String,
    val premiumOpen: Boolean = false, val premiumOrigin: String = PremiumOrigin.SETTINGS.name,
    val myPassesOpen: Boolean = false, val myPassesOrigin: String = MyPassesOrigin.HOME.name
)

internal enum class PremiumOrigin { SETTINGS, HOME, UNLOCK, MY_PASSES }
internal enum class MyPassesOrigin { SETTINGS, HOME }

internal fun myPassesOriginFromSavedName(name: String): MyPassesOrigin =
    MyPassesOrigin.entries.firstOrNull { it.name == name } ?: MyPassesOrigin.HOME

internal fun openMyPassesRoute(route: SettingsRouteSnapshot, origin: MyPassesOrigin): SettingsRouteSnapshot =
    route.copy(settingsOpen = false, premiumOpen = false, myPassesOpen = true, myPassesOrigin = origin.name,
        lessonId = null, topicId = null, topicTitle = "", quizActive = false, destination = AppDestination.HOME.name)

internal fun closeMyPassesRoute(route: SettingsRouteSnapshot): SettingsRouteSnapshot =
    route.copy(myPassesOpen = false, settingsOpen = myPassesOriginFromSavedName(route.myPassesOrigin) == MyPassesOrigin.SETTINGS)

internal fun premiumOriginFromSavedName(name: String): PremiumOrigin =
    PremiumOrigin.entries.firstOrNull { it.name == name } ?: PremiumOrigin.SETTINGS

internal fun normalizeSettingsRoute(route: SettingsRouteSnapshot): SettingsRouteSnapshot {
    val origin = premiumOriginFromSavedName(route.premiumOrigin)
    if (route.premiumOpen && origin == PremiumOrigin.UNLOCK)
        return route.copy(settingsOpen = false, myPassesOpen = false)
    if (route.premiumOpen && origin == PremiumOrigin.MY_PASSES)
        return route.copy(settingsOpen = false, myPassesOpen = false, lessonId = null, topicId = null,
            topicTitle = "", quizActive = false, destination = AppDestination.HOME.name)
    if (route.myPassesOpen && !route.premiumOpen)
        return openMyPassesRoute(route, myPassesOriginFromSavedName(route.myPassesOrigin))
    return if (route.settingsOpen || route.premiumOpen) {
        route.copy(settingsOpen = !route.premiumOpen || origin == PremiumOrigin.SETTINGS, lessonId = null, topicId = null,
            topicTitle = "", quizActive = false, destination = AppDestination.HOME.name, premiumOrigin = origin.name,
            myPassesOpen = false)
    } else route.copy(myPassesOpen = false)
}

internal fun closeSettingsRoute(route: SettingsRouteSnapshot): SettingsRouteSnapshot =
    normalizeSettingsRoute(route.copy(settingsOpen = true, premiumOpen = false)).copy(settingsOpen = false)

internal fun openPremiumRoute(route: SettingsRouteSnapshot, origin: PremiumOrigin): SettingsRouteSnapshot =
    if (origin == PremiumOrigin.UNLOCK || origin == PremiumOrigin.MY_PASSES) route.copy(settingsOpen = false, myPassesOpen = false, premiumOpen = true, premiumOrigin = origin.name)
    else normalizeSettingsRoute(route.copy(settingsOpen = origin == PremiumOrigin.SETTINGS, premiumOpen = true, premiumOrigin = origin.name))

internal fun closePremiumRoute(route: SettingsRouteSnapshot): SettingsRouteSnapshot =
    when (premiumOriginFromSavedName(route.premiumOrigin)) {
        PremiumOrigin.SETTINGS -> normalizeSettingsRoute(route.copy(settingsOpen = true, premiumOpen = false))
        PremiumOrigin.HOME -> route.copy(settingsOpen = false, premiumOpen = false, lessonId = null,
            topicId = null, topicTitle = "", quizActive = false, destination = AppDestination.HOME.name)
        PremiumOrigin.UNLOCK -> route.copy(settingsOpen = false, premiumOpen = false)
        PremiumOrigin.MY_PASSES -> route.copy(settingsOpen = false, premiumOpen = false, myPassesOpen = true)
    }

internal data class LessonNavigationContext(
    val destination: String, val topicId: String?, val lessonId: String?,
    val quizActive: Boolean, val settingsOpen: Boolean, val premiumOpen: Boolean, val myPassesOpen: Boolean = false,
    val quickReferenceOpen: Boolean = false, val quickReferenceTopic: String? = null
)

internal fun shouldStartLessonRequest(pendingLessonId: String?, requestedId: String): Boolean =
    pendingLessonId != requestedId

internal enum class LessonRequestDisposition { OPEN, NOTICE, IGNORE }
internal fun lessonRequestDisposition(result: LessonRouteResult, origin: LessonNavigationContext,
    current: LessonNavigationContext): LessonRequestDisposition = when {
    origin != current || result is LessonRouteResult.Stale -> LessonRequestDisposition.IGNORE
    result is LessonRouteResult.Opened -> LessonRequestDisposition.OPEN
    else -> LessonRequestDisposition.NOTICE
}

internal fun closePassesForLesson(result: LessonRouteResult, origin: LessonNavigationContext,
    current: LessonNavigationContext): Boolean = origin.myPassesOpen &&
    lessonRequestDisposition(result, origin, current) == LessonRequestDisposition.OPEN

internal fun premiumOriginForUnlock(origin: LessonNavigationContext): PremiumOrigin =
    if (origin.myPassesOpen) PremiumOrigin.MY_PASSES else PremiumOrigin.UNLOCK

internal sealed interface AccessNotice {
    val origin: LessonNavigationContext
    data class Restricted(override val origin: LessonNavigationContext, val lessonId: String) : AccessNotice
    data class Unavailable(override val origin: LessonNavigationContext, val message: String) : AccessNotice
}

internal fun accessNoticeFor(result: LessonRouteResult, origin: LessonNavigationContext): AccessNotice? = when (result) {
    is LessonRouteResult.Denied -> AccessNotice.Restricted(origin, result.lessonId)
    LessonRouteResult.Invalid -> AccessNotice.Unavailable(origin, "This lesson could not be found.")
    LessonRouteResult.Unavailable -> AccessNotice.Unavailable(origin, "Unable to verify access. Please try again.")
    is LessonRouteResult.Opened, LessonRouteResult.Stale -> null
}

internal fun noticeInContext(notice: AccessNotice?, context: LessonNavigationContext): AccessNotice? =
    notice?.takeIf { it.origin == context }

@Composable
fun AppNavigation(
    homeViewModel: HomeViewModel,
    contentRepository: ContentRepository,
    progressRepository: ProgressRepository,
    playbackPreferences: PlaybackPreferencesRepository,
    quizAvailability: QuizAvailability,
    lessonAccessService: LessonAccessService,
    monetizationRepository: MonetizationRepository,
    settingsExtraContent: (@Composable () -> Unit)? = null,
    confirmedLessonSink: ConfirmedLessonSink? = null,
    rewardedAcquisition: LearnRewardedAcquisition? = null,
    interstitialProcess: LearnInterstitialProcess? = null,
    practiceCompletionBridge: PracticeCompletionBridge? = null,
    practiceAttemptEvents: PracticeAttemptEvents? = null,
    practiceAttemptIdentitySource: PracticeAttemptIdentitySource? = null,
    fullscreenGate: FullscreenGate? = null,
    entitlementObservation: StateFlow<CommercialEntitlement>? = null,
    premiumBilling: PremiumBillingActions? = null
) {
    var currentDestinationName by rememberSaveable { mutableStateOf(AppDestination.HOME.name) }
    val currentDestination = appDestinationFromSavedName(currentDestinationName, AppDestination.HOME)
    var selectedTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTopicTitle by rememberSaveable { mutableStateOf("") }
    var selectedLessonId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedQuizTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var recommendedQuizTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var isTopicQuizActive by rememberSaveable { mutableStateOf(false) }
    var isQuickQuiz by rememberSaveable { mutableStateOf(false) }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var isPremiumOpen by rememberSaveable { mutableStateOf(false) }
    var isMyPassesOpen by rememberSaveable { mutableStateOf(false) }
    var myPassesOriginName by rememberSaveable { mutableStateOf(MyPassesOrigin.HOME.name) }
    var premiumOriginName by rememberSaveable { mutableStateOf(PremiumOrigin.SETTINGS.name) }
    var learnExpandedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var quickReferenceOpen by rememberSaveable { mutableStateOf(false) }
    var quickReferenceTopic by rememberSaveable { mutableStateOf<String?>(null) }
    val quickReferenceStates = rememberSaveableStateHolder()
    var learnSearchQuery by rememberSaveable { mutableStateOf("") }
    var learnSearchIndex by remember(contentRepository) { mutableStateOf<LearnSearchIndex?>(null) }
    var lessonBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quizBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quizOriginName by rememberSaveable { mutableStateOf(AppDestination.PRACTICE.name) }
    val quizOrigin = appDestinationFromSavedName(quizOriginName, AppDestination.PRACTICE)
    val practiceAccessRefresh = rememberPracticeAccessRefresh(monetizationRepository, entitlementObservation,
        quizAvailability.enforcementEnabled && (isTopicQuizActive || (currentDestination == AppDestination.PRACTICE && !isSettingsOpen && !isPremiumOpen && !isMyPassesOpen)))
    val scope = rememberCoroutineScope()
    val lessonAuthorizer = remember(lessonAccessService) { LessonRouteAuthorizer(lessonAccessService) }
    var lessonSession by remember(lessonAccessService) {
        mutableStateOf(lessonAccessService.activeSessionFor(selectedLessonId))
    }
    var pendingLessonId by remember { mutableStateOf<String?>(null) }
    var preparedModel by remember { mutableStateOf<Pair<LessonSession, LessonViewModel>?>(null) }
    var captureLesson by remember { mutableStateOf<(suspend () -> ImageBitmap)?>(null) }
    val lessonTransition = remember { LessonTransitionCoordinator<ImageBitmap>() }
    var accessNotice by remember { mutableStateOf<AccessNotice?>(null) }
    var authorizationJob by remember { mutableStateOf<Job?>(null) }
    var requestGeneration by remember { mutableStateOf(0L) }
    var celebrationLease by remember { mutableStateOf<LearnRouteLease?>(null) }
    var celebrationLeaseSession by remember { mutableStateOf<LessonSession?>(null) }
    var celebrationEpoch by remember { mutableStateOf<Any>(Any()) }
    var celebrationEpochSession by remember { mutableStateOf<LessonSession?>(null) }
    var practiceLease by remember { mutableStateOf<LearnRouteLease?>(null) }
    var practiceEpoch by remember { mutableStateOf<Any>(Any()) }
    var practiceJob by remember { mutableStateOf<Job?>(null) }

    fun invalidatePracticeResults() {
        practiceEpoch = Any()
        practiceLease?.invalidate()
        practiceLease = null
        practiceJob?.cancel()
        practiceJob = null
    }

    fun continuePracticeWithoutOwner(action: () -> Unit) {
        if (fullscreenGate == null) { action(); return }
        val epoch = Any()
        practiceEpoch = epoch
        val origin = quizOriginName
        scope.launch {
            commitPracticeNavigation(null, fullscreenGate) {
                if (practiceEpoch === epoch && isTopicQuizActive && quizOriginName == origin) action()
            }
        }
    }

    fun navigationContext() = LessonNavigationContext(currentDestinationName, selectedTopicId, selectedLessonId,
        isTopicQuizActive, isSettingsOpen, isPremiumOpen, isMyPassesOpen, quickReferenceOpen, quickReferenceTopic)

    fun cancelLessonRequest() {
        celebrationEpoch = Any()
        celebrationEpochSession = null
        celebrationLease?.invalidate()
        celebrationLease = null
        celebrationLeaseSession = null
        requestGeneration++
        authorizationJob?.cancel()
        authorizationJob = null
        pendingLessonId = null
        accessNotice = null
        lessonAuthorizer.cancelPending()
    }
    fun leaveLesson() {
        cancelLessonRequest()
        lessonTransition.clear()
        lessonAuthorizer.close()
        lessonSession = null
        preparedModel = null
        selectedLessonId = null
    }
    fun requestLesson(id: String) {
        if (!shouldStartLessonRequest(pendingLessonId, id)) return
        cancelLessonRequest()
        val generation = requestGeneration
        pendingLessonId = id
        val origin = navigationContext()
        authorizationJob = scope.launch {
            try {
                var candidateModel: LessonViewModel? = null
                var prepared: LessonViewModel.PreparedLesson? = null
                var outgoing: ImageBitmap? = null
                val result = lessonAuthorizer.request(id, prepare = { candidate ->
                    if (origin.lessonId != null) {
                        val model = LessonViewModel(contentRepository, progressRepository, lessonAccessService = lessonAccessService, confirmedLessonSink = confirmedLessonSink)
                        prepared = model.prepareCandidate(candidate)
                        candidateModel = model
                        // Capture the complete visible viewport while the source session still owns it.
                        // This also includes a completion celebration, if present.
                        outgoing = checkNotNull(captureLesson) { "Lesson presentation is not available" }.invoke()
                    }
                }) { requestGeneration == generation && navigationContext() == origin &&
                    (origin.lessonId == null || lessonAccessService.isActive(lessonSession, origin.lessonId)) }
                if (requestGeneration != generation || navigationContext() != origin) return@launch
                when (lessonRequestDisposition(result, origin, navigationContext())) {
                    LessonRequestDisposition.OPEN -> {
                        val opened = result as LessonRouteResult.Opened
                        if (closePassesForLesson(result, origin, navigationContext())) isMyPassesOpen = false
                        val model = candidateModel
                        val content = prepared
                        if (model != null && content != null) {
                            model.installPrepared(content)
                            preparedModel = opened.session to model
                        } else preparedModel = null
                        lessonTransition.startAfterOpen(opened, outgoing)
                        lessonBack = null
                        lessonSession = opened.session
                        selectedLessonId = opened.session.lesson.id
                    }
                    LessonRequestDisposition.NOTICE -> accessNotice = accessNoticeFor(result, origin)
                    LessonRequestDisposition.IGNORE -> Unit
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (requestGeneration == generation && navigationContext() == origin)
                    accessNotice = accessNoticeFor(LessonRouteResult.Unavailable, origin)
            } finally {
                if (requestGeneration == generation) pendingLessonId = null
            }
        }
    }
    // A saved route is a request, not an authorization. No protected screen is rendered until it succeeds.
    LaunchedEffect(selectedLessonId, isSettingsOpen, isPremiumOpen, isTopicQuizActive, isMyPassesOpen) {
        val restoredId = selectedLessonId
        if (restoredId != null && !lessonAccessService.isActive(lessonSession, restoredId) &&
            !isSettingsOpen && !isPremiumOpen && !isTopicQuizActive && !isMyPassesOpen) {
            selectedLessonId = null
            requestLesson(restoredId)
        }
    }
    DisposableEffect(lessonAuthorizer) {
        onDispose { lessonAuthorizer.cancelPending() }
    }
    val registerLessonBack: ((() -> Unit)?) -> Unit = remember { { callback -> lessonBack = callback } }
    val registerQuizBack: ((() -> Unit)?) -> Unit = remember { { callback -> quizBack = callback } }
    fun closePremium() {
        val route = closePremiumRoute(SettingsRouteSnapshot(isSettingsOpen, selectedLessonId, selectedTopicId,
            selectedTopicTitle, isTopicQuizActive, currentDestinationName, isPremiumOpen, premiumOriginName, isMyPassesOpen, myPassesOriginName))
        isMyPassesOpen = route.myPassesOpen
        isPremiumOpen = route.premiumOpen
        isSettingsOpen = route.settingsOpen
        premiumOriginName = route.premiumOrigin
        currentDestinationName = route.destination
    }
    fun currentSecondaryRoute() = SettingsRouteSnapshot(isSettingsOpen, selectedLessonId, selectedTopicId,
        selectedTopicTitle, isTopicQuizActive, currentDestinationName, isPremiumOpen, premiumOriginName,
        isMyPassesOpen, myPassesOriginName)
    fun applySecondaryRoute(route: SettingsRouteSnapshot) {
        isSettingsOpen = route.settingsOpen; isPremiumOpen = route.premiumOpen
        isMyPassesOpen = route.myPassesOpen; myPassesOriginName = route.myPassesOrigin
        premiumOriginName = route.premiumOrigin; currentDestinationName = route.destination
        selectedLessonId = route.lessonId; selectedTopicId = route.topicId; selectedTopicTitle = route.topicTitle
        isTopicQuizActive = route.quizActive
    }
    fun openMyPasses(origin: MyPassesOrigin) {
        leaveLesson()
        applySecondaryRoute(openMyPassesRoute(currentSecondaryRoute(), origin))
    }
    fun closeMyPasses() {
        cancelLessonRequest()
        applySecondaryRoute(closeMyPassesRoute(currentSecondaryRoute()))
    }
    fun openPremiumFromPasses() {
        cancelLessonRequest()
        applySecondaryRoute(openPremiumRoute(currentSecondaryRoute(), PremiumOrigin.MY_PASSES))
    }
    fun closeSettings() {
        leaveLesson()
        isPremiumOpen = false
        val route = closeSettingsRoute(SettingsRouteSnapshot(isSettingsOpen, selectedLessonId, selectedTopicId, selectedTopicTitle, isTopicQuizActive, currentDestinationName))
        isSettingsOpen = route.settingsOpen
        selectedLessonId = route.lessonId
        selectedTopicId = route.topicId
        selectedTopicTitle = route.topicTitle
        isTopicQuizActive = route.quizActive
        currentDestinationName = route.destination
    }

    // Saved state can survive an interrupted navigation transaction. Restore one valid route,
    // never two competing overlays/destinations.
    LaunchedEffect(selectedLessonId, selectedTopicId, isTopicQuizActive, isSettingsOpen, isPremiumOpen, isMyPassesOpen) {
        when {
            isPremiumOpen && premiumOriginFromSavedName(premiumOriginName) == PremiumOrigin.UNLOCK -> {
                isMyPassesOpen = false; isSettingsOpen = false
            }
            isMyPassesOpen && !isPremiumOpen -> {
                if (selectedLessonId != null || lessonSession != null) leaveLesson()
                selectedTopicId = null; selectedTopicTitle = ""; isTopicQuizActive = false
                isSettingsOpen = false; currentDestinationName = AppDestination.HOME.name
            }
            isSettingsOpen || isPremiumOpen -> {
                if (selectedLessonId != null || lessonSession != null) leaveLesson()
                val route = normalizeSettingsRoute(SettingsRouteSnapshot(isSettingsOpen, selectedLessonId, selectedTopicId, selectedTopicTitle, isTopicQuizActive,
                    currentDestinationName, isPremiumOpen, premiumOriginName, isMyPassesOpen, myPassesOriginName))
                isMyPassesOpen = route.myPassesOpen; myPassesOriginName = route.myPassesOrigin
                selectedLessonId = route.lessonId; selectedTopicId = route.topicId; selectedTopicTitle = route.topicTitle
                isTopicQuizActive = route.quizActive; currentDestinationName = route.destination
                isSettingsOpen = route.settingsOpen; isPremiumOpen = route.premiumOpen; premiumOriginName = route.premiumOrigin
            }
            isTopicQuizActive -> {
                if (selectedLessonId != null || lessonSession != null) leaveLesson()
                selectedLessonId = null
                selectedTopicId = null
                selectedTopicTitle = ""
            }
            selectedLessonId != null -> isTopicQuizActive = false
        }
    }

    LaunchedEffect(currentDestination, isTopicQuizActive, selectedTopicId) {
        if (currentDestination != AppDestination.LEARN || isTopicQuizActive || selectedTopicId != null) {
            quickReferenceOpen = false
            quickReferenceTopic = null
        }
    }
    val currentNavigationContext = navigationContext()
    val visibleAccessNotice = noticeInContext(accessNotice, currentNavigationContext)
    LaunchedEffect(currentNavigationContext) {
        accessNotice = noticeInContext(accessNotice, currentNavigationContext)
    }
    PlatformBackHandler(enabled = visibleAccessNotice != null || pendingLessonId != null || isPremiumOpen || isMyPassesOpen || isSettingsOpen || selectedLessonId != null || selectedTopicId != null || isTopicQuizActive || currentDestination != AppDestination.HOME) {
        when {
            visibleAccessNotice != null -> accessNotice = null
            pendingLessonId != null -> cancelLessonRequest()
            isPremiumOpen -> closePremium()
            isMyPassesOpen -> closeMyPasses()
            isSettingsOpen -> closeSettings()
            selectedLessonId != null -> lessonBack?.invoke() ?: run { leaveLesson() }
            selectedTopicId != null -> { cancelLessonRequest(); selectedTopicId = null; selectedTopicTitle = ""; currentDestinationName = AppDestination.LEARN.name }
            isTopicQuizActive -> quizBack?.invoke() ?: run { isTopicQuizActive = false; currentDestinationName = quizOrigin.name }
            quickReferenceOpen && currentDestination == AppDestination.LEARN -> {
                cancelLessonRequest()
                if (quickReferenceTopic != null) quickReferenceTopic = null else quickReferenceOpen = false
            }
            currentDestination != AppDestination.HOME -> currentDestinationName = AppDestination.HOME.name
        }
    }

    val showBottomBar = !(quickReferenceOpen && currentDestination == AppDestination.LEARN) && shouldShowBottomNavigation(isSettingsOpen, selectedLessonId, selectedTopicId, isTopicQuizActive, isPremiumOpen, isMyPassesOpen)

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                AppBottomNavigation(
                    currentDestination = currentDestination,
                    onNavigate = { destination ->
                        leaveLesson()
                        selectedTopicId = null
                        isTopicQuizActive = false
                        currentDestinationName = destination.name
                    }
                )
            }
        },
        containerColor = DarkBgColor
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val activeLessonId = selectedLessonId
            val activeTopicId = selectedTopicId

            when {
                isPremiumOpen -> PremiumScreen(repository = monetizationRepository, onClose = { closePremium() },
                    entitlementObservation = entitlementObservation, billing = premiumBilling)
                isMyPassesOpen -> MyPassesScreen(contentRepository, monetizationRepository, lessonAccessService,
                    onBack = { closeMyPasses() }, onPremium = { if (isMyPassesOpen) openPremiumFromPasses() },
                    onLesson = { id -> if (isMyPassesOpen && pendingLessonId == null) requestLesson(id) },
                    lessonRequestPending = pendingLessonId != null, entitlementObservation = entitlementObservation,
                    onRewardSettled = { homeViewModel.loadHomeData() }, rewarded = rewardedAcquisition)
                isSettingsOpen -> SettingsScreen(onBack = { closeSettings() }, preferences = playbackPreferences, contentRepository = contentRepository,
                    progressRepository = progressRepository, monetizationRepository = monetizationRepository,
                    onOpenMyPasses = { openMyPasses(MyPassesOrigin.SETTINGS) },
                    onOpenPremium = {
                        leaveLesson()
                        val route = openPremiumRoute(SettingsRouteSnapshot(isSettingsOpen, selectedLessonId, selectedTopicId,
                            selectedTopicTitle, isTopicQuizActive, currentDestinationName, isPremiumOpen, premiumOriginName), PremiumOrigin.SETTINGS)
                        isPremiumOpen = route.premiumOpen
                        isSettingsOpen = route.settingsOpen
                        premiumOriginName = route.premiumOrigin
                    }, onReset = { homeViewModel.loadHomeData() }, extraContent = settingsExtraContent, entitlementObservation = entitlementObservation, billing = premiumBilling)
                activeLessonId != null && lessonAccessService.isActive(lessonSession, activeLessonId) -> {
                    val authorizedSession = requireNotNull(lessonSession)
                    val lessonCaptureLayer = rememberGraphicsLayer()
                    DisposableEffect(lessonCaptureLayer) {
                        captureLesson = { lessonCaptureLayer.toImageBitmap() }
                        onDispose { captureLesson = null }
                    }
                    val lessonViewModel = remember(authorizedSession) {
                        preparedModel?.takeIf { it.first === authorizedSession }?.second
                            ?: LessonViewModel(contentRepository, progressRepository, lessonAccessService = lessonAccessService, confirmedLessonSink = confirmedLessonSink)
                    }
                    DisposableEffect(lessonViewModel) {
                        onDispose {
                            if (celebrationEpochSession === authorizedSession) {
                                celebrationEpoch = Any(); celebrationEpochSession = null
                            }
                            if (celebrationLeaseSession === authorizedSession) {
                                celebrationLease?.invalidate(); celebrationLease = null; celebrationLeaseSession = null
                            }
                            lessonViewModel.cancelLoading()
                        }
                    }
                    val transition = lessonTransition.current
                    val progress = remember(transition?.id) { Animatable(if (transition == null) 1f else 0f) }
                    LaunchedEffect(transition?.id) {
                        if (transition != null) {
                            progress.animateTo(1f, tween(LESSON_TRANSITION_DURATION_MILLIS, easing = FastOutSlowInEasing))
                            lessonTransition.finish(transition.id)
                        }
                    }
                    Box(Modifier.fillMaxSize().clipToBounds().background(DarkBgColor).drawWithContent {
                        lessonCaptureLayer.record { this@drawWithContent.drawContent() }
                        drawLayer(lessonCaptureLayer)
                    }) {
                        if (transition != null) {
                            Image(transition.outgoing, contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize().graphicsLayer {
                                    translationX = lessonSlideOffsets(size.width, progress.value).first
                                })
                        }
                        key(authorizedSession) {
                            LessonDetailScreen(
                                lessonId = activeLessonId,
                                session = authorizedSession,
                                viewModel = lessonViewModel,
                                defaultPlaybackSpeed = playbackPreferences.getDefaultSpeed(),
                                navigationPending = pendingLessonId != null,
                                onBack = { leaveLesson(); if (returnsHomeAfterLesson(currentDestination, selectedTopicId)) currentDestinationName = AppDestination.HOME.name },
                                onBackHandlerChanged = registerLessonBack,
                                onCancelPendingNavigation = { if (pendingLessonId != null || celebrationLease != null) cancelLessonRequest() },
                                onNavigateToLesson = { nextLessonId -> requestLesson(nextLessonId) },
                                onCelebrationContinue = { event, nextLessonId ->
                                    val staleLease = celebrationLease
                                    if (staleLease != null && !staleLease.isCurrent && celebrationLease === staleLease) {
                                        celebrationLease = null; celebrationLeaseSession = null
                                    }
                                    if (selectedLessonId == activeLessonId && lessonSession === authorizedSession && celebrationLease == null &&
                                        pendingLessonId == null && !isSettingsOpen && !isPremiumOpen && !isMyPassesOpen && !isTopicQuizActive &&
                                        lessonAccessService.isActive(authorizedSession, activeLessonId) &&
                                        lessonViewModel.isCurrentCelebration(event, nextLessonId)) {
                                        if (interstitialProcess == null) {
                                            if (nextLessonId != null) requestLesson(nextLessonId)
                                            else if (lessonViewModel.dismissCompletion(event.lessonId)) {
                                                leaveLesson()
                                                if (returnsHomeAfterLesson(currentDestination, selectedTopicId)) currentDestinationName = AppDestination.HOME.name
                                            }
                                        } else {
                                            val lease = LearnRouteLease()
                                            celebrationEpoch = lease
                                            celebrationEpochSession = authorizedSession
                                            celebrationLease = lease; celebrationLeaseSession = authorizedSession
                                            val pending = try { interstitialProcess.continueFrom(event.lessonId, nextLessonId, lease) }
                                            catch (e: Exception) {
                                                if (celebrationLease === lease) {
                                                    celebrationLease = null; celebrationLeaseSession = null; lease.invalidate()
                                                }
                                                if (e is CancellationException) throw e
                                                null
                                            }
                                            if (pending != null) scope.launch {
                                                val navigate = finishCelebrationLease(lease, pending,
                                                    owner = { celebrationLease }, current = {
                                                        selectedLessonId == activeLessonId &&
                                                        lessonSession === authorizedSession && pendingLessonId == null &&
                                                        !isSettingsOpen && !isPremiumOpen && !isMyPassesOpen && !isTopicQuizActive &&
                                                        lessonAccessService.isActive(authorizedSession, activeLessonId) &&
                                                        lessonViewModel.isCurrentCelebration(event, nextLessonId)
                                                    }, clear = { celebrationLease = null; celebrationLeaseSession = null },
                                                    fullscreenAvailable = { interstitialProcess.canContinueNavigation() })
                                                if (navigate) {
                                                    interstitialProcess.continueNavigationIfIdle {
                                                        if (celebrationEpoch === lease && selectedLessonId == activeLessonId &&
                                                            lessonSession === authorizedSession && pendingLessonId == null &&
                                                            !isSettingsOpen && !isPremiumOpen && !isMyPassesOpen && !isTopicQuizActive &&
                                                            lessonAccessService.isActive(authorizedSession, activeLessonId) &&
                                                            lessonViewModel.isCurrentCelebration(event, nextLessonId)) {
                                                            if (nextLessonId != null) requestLesson(nextLessonId)
                                                            else if (lessonViewModel.dismissCompletion(event.lessonId)) {
                                                                leaveLesson()
                                                                if (returnsHomeAfterLesson(currentDestination, selectedTopicId)) currentDestinationName = AppDestination.HOME.name
                                                            }
                                                        }
                                                    }
                                                }
                                            }.invokeOnCompletion { lease.invalidate() }
                                        }
                                    }
                                },
                                modifier = Modifier.graphicsLayer {
                                    translationX = lessonSlideOffsets(size.width, progress.value).second
                                }
                            )
                        }
                    }
                }
                activeLessonId != null -> {
                    // Restored ID has not yet been authorized.
                    Box(modifier = Modifier.fillMaxSize())
                }
                activeTopicId != null -> {
                    TopicLessonsScreen(
                        topicId = activeTopicId,
                        topicTitle = selectedTopicTitle,
                        contentRepository = contentRepository,
                        progressRepository = progressRepository,
                        lessonAccessService = lessonAccessService,
                        selectedLessonId = selectedLessonId,
                        onLessonClick = { lesson ->
                            requestLesson(lesson.id)
                        },
                        onBack = { cancelLessonRequest(); selectedTopicId = null; selectedTopicTitle = ""; currentDestinationName = AppDestination.LEARN.name }
                    )
                }
                isTopicQuizActive -> {
                    TopicQuizFlow(
                        contentRepository = contentRepository,
                        quizAvailability = quizAvailability,
                        initialTopicId = selectedQuizTopicId,
                        quickQuiz = isQuickQuiz,
                        recommendedTopicId = recommendedQuizTopicId,
                        practiceHistory = progressRepository.practiceHistory,
                        accessRefresh = practiceAccessRefresh,
                        practiceAttemptEvents = practiceAttemptEvents,
                        practiceAttemptIdentitySource = practiceAttemptIdentitySource,
                        onStudyCompleted = { progressRepository.recordStudyDay() },
                        onBackHandlerChanged = registerQuizBack,
                        onResultsInvalidated = { invalidatePracticeResults() },
                        isResultsNavigationPending = { practiceLease != null },
                        onResultsGenericBack = { navigate ->
                            val owner = interstitialProcess
                            if (owner != null && fullscreenGate != null && !owner.sharesFullscreenGate(fullscreenGate)) Unit
                            else if (owner == null) continuePracticeWithoutOwner(navigate) else {
                                val epoch = Any()
                                practiceEpoch = epoch
                                val origin = quizOriginName
                                scope.launch {
                                    commitPracticeNavigation(owner, fullscreenGate) {
                                        if (practiceEpoch === epoch && isTopicQuizActive && quizOriginName == origin) navigate()
                                    }
                                }
                            }
                        },
                        onResultsBackToPractice = { attemptId, navigate ->
                            val owner = interstitialProcess
                            val bridge = practiceCompletionBridge
                            if (owner != null && fullscreenGate != null && !owner.sharesFullscreenGate(fullscreenGate)) Unit
                            else if (owner == null) {
                                continuePracticeWithoutOwner(navigate)
                            } else if (practiceLease == null) {
                                val lease = LearnRouteLease()
                                practiceEpoch = lease
                                practiceLease = lease
                                val target = practiceResultsTarget(quizOriginName, attemptId)
                                val origin = quizOriginName
                                val job = scope.launch(start = CoroutineStart.LAZY) {
                                    try {
                                        val dispatcher = practiceAttemptEvents as? PracticeAttemptDispatcher
                                        var accountingReturned = false
                                        val accounted = if (target != null && bridge != null && dispatcher != null)
                                            awaitPracticeCompletionAccounting { dispatcher.awaitPreviousEvents().also { accountingReturned = true } } else false
                                        val pending = if (accounted && lease.isCurrent && isTopicQuizActive && quizOriginName == origin)
                                            owner.continueFromPractice(requireNotNull(target), lease, requireNotNull(bridge))
                                        else {
                                            owner.recordPracticeDecision(when {
                                                target == null -> "Results origin or attempt identity is not eligible"
                                                bridge == null || dispatcher == null -> "Practice accounting is unavailable"
                                                !accounted && accountingReturned -> "Practice accounting is unreliable or stopped"
                                                !accounted -> "Practice accounting did not confirm within 250 ms"
                                                else -> "Results navigation is no longer current"
                                            })
                                            CompletableDeferred(LearnInterstitialResult.SKIPPED)
                                        }
                                        val allowed = finishCelebrationLease(lease, pending,
                                            owner = { practiceLease },
                                            current = { isTopicQuizActive && quizOriginName == origin },
                                            clear = { practiceLease = null },
                                            fullscreenAvailable = { owner.canContinueNavigation() })
                                        if (allowed) commitPracticeNavigation(owner, fullscreenGate) {
                                            if (practiceEpoch === lease && isTopicQuizActive && quizOriginName == origin) navigate()
                                        }
                                    } finally {
                                        if (practiceLease === lease) practiceLease = null
                                        if (practiceEpoch === lease) practiceJob = null
                                        lease.invalidate()
                                    }
                                }
                                practiceJob = job
                                job.start()
                            }
                        },
                        onBackToPractice = {
                            isTopicQuizActive = false
                            selectedQuizTopicId = null
                            recommendedQuizTopicId = null
                            currentDestinationName = quizOrigin.name
                        }
                    )
                }
                quickReferenceOpen && currentDestination == AppDestination.LEARN -> {
                    quickReferenceStates.SaveableStateProvider(quickReferenceTopic?.let { "reference:$it" } ?: "reference:topics") {
                        QuickReferenceScreen(contentRepository, lessonAccessService, quickReferenceTopic,
                            onTopic = { id -> cancelLessonRequest(); quickReferenceTopic = id },
                            onBack = {
                                cancelLessonRequest()
                                if (quickReferenceTopic != null) quickReferenceTopic = null else quickReferenceOpen = false
                            },
                            onLesson = { id -> requestLesson(id) }, pendingLesson = pendingLessonId != null)
                    }
                }
                else -> {
                    when (currentDestination) {
                        AppDestination.HOME -> HomeScreen(
                            viewModel = homeViewModel,
                            billing = premiumBilling,
                            onOpenSettings = { leaveLesson(); isSettingsOpen = true },
                            onOpenMyPasses = { openMyPasses(MyPassesOrigin.HOME) },
                            onOpenPremium = {
                                leaveLesson()
                                val route = openPremiumRoute(SettingsRouteSnapshot(isSettingsOpen, selectedLessonId, selectedTopicId,
                                    selectedTopicTitle, isTopicQuizActive, currentDestinationName, isPremiumOpen, premiumOriginName), PremiumOrigin.HOME)
                                isPremiumOpen = route.premiumOpen
                                isSettingsOpen = route.settingsOpen
                                premiumOriginName = route.premiumOrigin
                            },
                            onLessonClick = { lessonId ->
                                requestLesson(lessonId)
                            },
                            onOpenTopicQuiz = { topicId ->
                                leaveLesson()
                                isQuickQuiz = false
                                quizOriginName = AppDestination.HOME.name
                                recommendedQuizTopicId = null
                                selectedQuizTopicId = topicId
                                isTopicQuizActive = true
                            }
                        )
                        AppDestination.LEARN -> LearnScreen(
                            contentRepository = contentRepository,
                            progressRepository = progressRepository,
                            lessonAccessService = lessonAccessService,
                            selectedTopicId = selectedTopicId,
                            expandedCategoryId = learnExpandedCategoryId,
                            searchQuery = learnSearchQuery,
                            onSearchQueryChange = { learnSearchQuery = it },
                            searchIndex = learnSearchIndex,
                            onSearchIndexReady = { learnSearchIndex = it },
                            onSearchLessonClick = { lessonId -> requestLesson(lessonId) },
                            onOpenQuickReference = { cancelLessonRequest(); quickReferenceTopic = null; quickReferenceOpen = true },
                            onCategoryExpandChange = { categoryId ->
                                learnExpandedCategoryId = categoryId
                            },
                            onTopicClick = { topicId, topicTitle ->
                                cancelLessonRequest()
                                selectedTopicId = topicId
                                selectedTopicTitle = topicTitle
                            }
                        )
                        AppDestination.PRACTICE -> PracticeScreen(
                            contentRepository = contentRepository,
                            quizAvailability = quizAvailability,
                            practiceHistory = progressRepository.practiceHistory,
                            accessRefresh = practiceAccessRefresh,
                            onOpenTopicQuiz = { isQuickQuiz = false; selectedQuizTopicId = null; recommendedQuizTopicId = null; quizOriginName = AppDestination.PRACTICE.name; isTopicQuizActive = true },
                            onOpenQuickQuiz = { isQuickQuiz = true; selectedQuizTopicId = null; recommendedQuizTopicId = null; quizOriginName = AppDestination.PRACTICE.name; isTopicQuizActive = true },
                            onOpenRecommendedQuiz = { topicId -> isQuickQuiz = false; selectedQuizTopicId = null; recommendedQuizTopicId = topicId; quizOriginName = AppDestination.PRACTICE.name; isTopicQuizActive = true }
                        )
                    }
                }
            }
        }
    }
    when (val notice = visibleAccessNotice) {
        is AccessNotice.Unavailable -> AlertDialog(onDismissRequest = { accessNotice = null },
            title = { Text("Lesson unavailable") }, text = { Text(notice.message) },
            confirmButton = { TextButton(onClick = { accessNotice = null }) { Text("Dismiss") } })
        is AccessNotice.Restricted -> UnlockModal(notice.lessonId, contentRepository, monetizationRepository,
            lessonAccessService, onDismiss = { accessNotice = null }, onPremium = {
                accessNotice = null
                premiumOriginName = premiumOriginForUnlock(notice.origin).name
                if (notice.origin.myPassesOpen) isMyPassesOpen = false
                isPremiumOpen = true
            }, rewarded = rewardedAcquisition, onRewardSettled = { homeViewModel.loadHomeData() })
        null -> Unit
    }
}

@Composable
fun AppBottomNavigation(
    currentDestination: AppDestination,
    onNavigate: (AppDestination) -> Unit
) {
    Surface(
        color = DarkCardBgColor,
        border = BorderStroke(1.dp, SubtleBorderColor),
        shape = RoundedCornerShape(AppCornerRadius.cardLarge),
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = AppSpacing.large, end = AppSpacing.large, top = AppSpacing.extraSmall, bottom = 2.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppDestination.entries.forEach { destination ->
                BottomNavItem(
                    text = destination.title,
                    icon = getDestinationIcon(destination),
                    isSelected = destination == currentDestination,
                    onClick = { onNavigate(destination) }
                )
            }
        }
    }
}

@Composable
fun BottomNavItem(
    text: String,
    icon: ImageVector,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .heightIn(min = AppTouchTarget.minimum)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = AppSpacing.medium, vertical = AppSpacing.extraSmall)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = text,
            tint = if (isSelected) OrangeAccent else TextSecondary,
            modifier = Modifier.size(AppIconSize.medium)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = text,
            color = if (isSelected) OrangeAccent else TextSecondary,
            style = AppTypography.badge.copy(fontWeight = FontWeight.Medium)
        )
    }
}
