package com.example.learndsandalgorithm.presentation.navigation

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonRouteAuthorizer
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.data.repository.LessonSession
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.core.platform.PlatformBackHandler
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.home.HomeScreen
import com.example.learndsandalgorithm.presentation.home.HomeViewModel
import com.example.learndsandalgorithm.presentation.learn.LearnScreen
import com.example.learndsandalgorithm.presentation.learn.LessonDetailScreen
import com.example.learndsandalgorithm.presentation.learn.LessonViewModel
import com.example.learndsandalgorithm.presentation.learn.TopicLessonsScreen
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.presentation.practice.PracticeScreen
import com.example.learndsandalgorithm.presentation.practice.TopicQuizFlow
import com.example.learndsandalgorithm.data.repository.PlaybackPreferencesRepository
import com.example.learndsandalgorithm.presentation.theme.AppCardPadding
import com.example.learndsandalgorithm.presentation.theme.AppCornerRadius
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppSpacing
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF1A1A22)
private val OrangeAccent = Color(0xFFFA6E13)
private val TextSecondary = Color(0xFF9CA3AF)
private val SubtleBorderColor = Color(0xFF262632)

internal fun appDestinationFromSavedName(name: String?, fallback: AppDestination): AppDestination =
    AppDestination.entries.firstOrNull { it.name == name } ?: fallback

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

internal fun shouldShowBottomNavigation(settingsOpen: Boolean, lessonId: String?, topicId: String?, quizActive: Boolean): Boolean =
    !settingsOpen && lessonId == null && topicId == null && !quizActive

internal data class SettingsRouteSnapshot(
    val settingsOpen: Boolean, val lessonId: String?, val topicId: String?,
    val topicTitle: String, val quizActive: Boolean, val destination: String
)

internal fun normalizeSettingsRoute(route: SettingsRouteSnapshot): SettingsRouteSnapshot =
    if (route.settingsOpen) route.copy(lessonId = null, topicId = null, topicTitle = "", quizActive = false, destination = AppDestination.HOME.name) else route

internal fun closeSettingsRoute(route: SettingsRouteSnapshot): SettingsRouteSnapshot =
    normalizeSettingsRoute(route.copy(settingsOpen = true)).copy(settingsOpen = false)

@Composable
fun AppNavigation(
    homeViewModel: HomeViewModel,
    contentRepository: ContentRepository,
    progressRepository: ProgressRepository,
    playbackPreferences: PlaybackPreferencesRepository,
    quizAvailability: QuizAvailability,
    lessonAccessService: LessonAccessService
) {
    var currentDestinationName by rememberSaveable { mutableStateOf(AppDestination.HOME.name) }
    val currentDestination = appDestinationFromSavedName(currentDestinationName, AppDestination.HOME)
    var selectedTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedTopicTitle by rememberSaveable { mutableStateOf("") }
    var selectedLessonId by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedQuizTopicId by rememberSaveable { mutableStateOf<String?>(null) }
    var isTopicQuizActive by rememberSaveable { mutableStateOf(false) }
    var isQuickQuiz by rememberSaveable { mutableStateOf(false) }
    var isSettingsOpen by rememberSaveable { mutableStateOf(false) }
    var learnExpandedCategoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var lessonBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quizBack by remember { mutableStateOf<(() -> Unit)?>(null) }
    var quizOriginName by rememberSaveable { mutableStateOf(AppDestination.PRACTICE.name) }
    val quizOrigin = appDestinationFromSavedName(quizOriginName, AppDestination.PRACTICE)
    val scope = rememberCoroutineScope()
    val lessonAuthorizer = remember(lessonAccessService) { LessonRouteAuthorizer(lessonAccessService) }
    var lessonSession by remember(lessonAccessService) {
        mutableStateOf(lessonAccessService.activeSessionFor(selectedLessonId))
    }
    var pendingLessonId by remember { mutableStateOf<String?>(null) }
    var unlockLessonId by remember { mutableStateOf<String?>(null) }
    var authorizationJob by remember { mutableStateOf<Job?>(null) }
    var requestGeneration by remember { mutableStateOf(0L) }

    fun cancelLessonRequest() {
        requestGeneration++
        authorizationJob?.cancel()
        authorizationJob = null
        pendingLessonId = null
        lessonAuthorizer.cancelPending()
    }
    fun leaveLesson() {
        cancelLessonRequest()
        lessonAuthorizer.close()
        lessonSession = null
        selectedLessonId = null
    }
    fun requestLesson(id: String) {
        cancelLessonRequest()
        val generation = requestGeneration
        pendingLessonId = id
        unlockLessonId = null
        authorizationJob = scope.launch {
            try {
                val result = lessonAuthorizer.request(id)
                if (requestGeneration != generation) return@launch
                when (result) {
                    is LessonRouteResult.Opened -> {
                        lessonSession = result.session
                        selectedLessonId = result.session.lesson.id
                    }
                    is LessonRouteResult.Denied -> unlockLessonId = result.lessonId
                    LessonRouteResult.Stale -> Unit
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (requestGeneration == generation) unlockLessonId = id
            } finally {
                if (requestGeneration == generation) pendingLessonId = null
            }
        }
    }
    // A saved route is a request, not an authorization. No protected screen is rendered until it succeeds.
    LaunchedEffect(Unit) {
        val restoredId = selectedLessonId
        if (restoredId != null && !lessonAccessService.isActive(lessonSession, restoredId) &&
            !isSettingsOpen && !isTopicQuizActive) {
            selectedLessonId = null
            requestLesson(restoredId)
        }
    }
    DisposableEffect(lessonAuthorizer) {
        onDispose { lessonAuthorizer.cancelPending() }
    }
    val registerLessonBack: ((() -> Unit)?) -> Unit = remember { { callback -> lessonBack = callback } }
    val registerQuizBack: ((() -> Unit)?) -> Unit = remember { { callback -> quizBack = callback } }
    fun closeSettings() {
        leaveLesson()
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
    LaunchedEffect(selectedLessonId, selectedTopicId, isTopicQuizActive, isSettingsOpen) {
        when {
            isSettingsOpen -> {
                if (selectedLessonId != null || lessonSession != null) leaveLesson()
                val route = normalizeSettingsRoute(SettingsRouteSnapshot(true, selectedLessonId, selectedTopicId, selectedTopicTitle, isTopicQuizActive, currentDestinationName))
                selectedLessonId = route.lessonId; selectedTopicId = route.topicId; selectedTopicTitle = route.topicTitle
                isTopicQuizActive = route.quizActive; currentDestinationName = route.destination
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

    PlatformBackHandler(enabled = unlockLessonId != null || pendingLessonId != null || isSettingsOpen || selectedLessonId != null || selectedTopicId != null || isTopicQuizActive || currentDestination != AppDestination.HOME) {
        when {
            unlockLessonId != null -> unlockLessonId = null
            pendingLessonId != null -> cancelLessonRequest()
            isSettingsOpen -> closeSettings()
            selectedLessonId != null -> lessonBack?.invoke() ?: run { leaveLesson() }
            selectedTopicId != null -> { selectedTopicId = null; selectedTopicTitle = ""; currentDestinationName = AppDestination.LEARN.name }
            isTopicQuizActive -> quizBack?.invoke() ?: run { isTopicQuizActive = false; currentDestinationName = quizOrigin.name }
            currentDestination != AppDestination.HOME -> currentDestinationName = AppDestination.HOME.name
        }
    }

    val showBottomBar = shouldShowBottomNavigation(isSettingsOpen, selectedLessonId, selectedTopicId, isTopicQuizActive)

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
                isSettingsOpen -> SettingsScreen(onBack = { closeSettings() }, preferences = playbackPreferences, progressRepository = progressRepository, onReset = { homeViewModel.loadHomeData() })
                activeLessonId != null && lessonAccessService.isActive(lessonSession, activeLessonId) -> {
                    val authorizedSession = requireNotNull(lessonSession)
                    val lessonViewModel = remember(authorizedSession) {
                        LessonViewModel(contentRepository, progressRepository, lessonAccessService = lessonAccessService)
                    }
                    DisposableEffect(lessonViewModel) {
                        onDispose { lessonViewModel.cancelLoading() }
                    }
                    LessonDetailScreen(
                        lessonId = activeLessonId,
                        session = authorizedSession,
                        viewModel = lessonViewModel,
                        defaultPlaybackSpeed = playbackPreferences.getDefaultSpeed(),
                        onBack = { leaveLesson(); if (selectedTopicId == null) currentDestinationName = AppDestination.HOME.name },
                        onBackHandlerChanged = registerLessonBack,
                        onNavigateToLesson = { nextLessonId ->
                            requestLesson(nextLessonId)
                        }
                    )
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
                        onBackHandlerChanged = registerQuizBack,
                        onBackToPractice = {
                            isTopicQuizActive = false
                            selectedQuizTopicId = null
                            currentDestinationName = quizOrigin.name
                        }
                    )
                }
                else -> {
                    when (currentDestination) {
                        AppDestination.HOME -> HomeScreen(
                            viewModel = homeViewModel,
                            onOpenSettings = { leaveLesson(); isSettingsOpen = true },
                            onLessonClick = { lessonId ->
                                requestLesson(lessonId)
                            },
                            onOpenTopicQuiz = { topicId ->
                                leaveLesson()
                                isQuickQuiz = false
                                quizOriginName = AppDestination.HOME.name
                                selectedQuizTopicId = topicId
                                isTopicQuizActive = true
                            }
                        )
                        AppDestination.LEARN -> LearnScreen(
                            contentRepository = contentRepository,
                            progressRepository = progressRepository,
                            selectedTopicId = selectedTopicId,
                            expandedCategoryId = learnExpandedCategoryId,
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
                            onOpenTopicQuiz = { isQuickQuiz = false; selectedQuizTopicId = null; quizOriginName = AppDestination.PRACTICE.name; isTopicQuizActive = true },
                            onOpenQuickQuiz = { isQuickQuiz = true; selectedQuizTopicId = null; quizOriginName = AppDestination.PRACTICE.name; isTopicQuizActive = true }
                        )
                    }
                }
            }
        }
    }
    if (unlockLessonId != null) {
        AlertDialog(
            onDismissRequest = { unlockLessonId = null },
            title = { Text("Lesson unavailable") },
            text = { Text("This lesson requires access. Unlock options will be available later.") },
            confirmButton = { TextButton(onClick = { unlockLessonId = null }) { Text("Dismiss") } }
        )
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
