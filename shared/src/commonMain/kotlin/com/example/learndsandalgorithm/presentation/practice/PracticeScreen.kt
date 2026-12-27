package com.example.learndsandalgorithm.presentation.practice

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.CancellationException
import com.example.learndsandalgorithm.presentation.theme.AppCardPadding
import com.example.learndsandalgorithm.presentation.theme.AppCornerRadius
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppSpacing
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF181820)
private val CardBorderColor = Color(0xFF262634)
private val HighlightedBorderColor = Color(0xFFFA6E13).copy(alpha = 0.35f)
private val OrangeAccent = Color(0xFFFA6E13)
private val BlueAccent = Color(0xFF38BDF8)
private val PurpleAccent = Color(0xFF9E66FF)
private val GreenAccent = Color(0xFF10B981)
private val TextPrimary = Color(0xFFFFFFFF)
private val TextSecondary = Color(0xFF9CA3AF)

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

private val IconBrain = buildVectorIcon("Brain") {
    moveTo(12f, 3f)
    curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
    curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
    curveTo(16.97f, 21f, 21f, 16.97f, 21f, 12f)
    curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f)
    close()
    moveTo(12f, 18f)
    curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
    curveTo(6f, 8.69f, 8.69f, 6f, 12f, 6f)
    curveTo(15.31f, 6f, 18f, 8.69f, 18f, 12f)
    curveTo(18f, 15.31f, 15.31f, 18f, 12f, 18f)
    close()
}

private val IconBolt = buildVectorIcon("Bolt") {
    moveTo(11f, 21f)
    lineTo(12.5f, 13f)
    horizontalLineTo(7f)
    lineTo(13f, 3f)
    lineTo(11.5f, 11f)
    horizontalLineTo(17f)
    lineTo(11f, 21f)
    close()
}

private val IconMedal = buildVectorIcon("Medal") {
    moveTo(12f, 2f)
    lineTo(9.19f, 8.63f)
    lineTo(2f, 9.24f)
    lineTo(7.46f, 13.97f)
    lineTo(5.82f, 21f)
    lineTo(12f, 17.27f)
    lineTo(18.18f, 21f)
    lineTo(16.54f, 13.97f)
    lineTo(22f, 9.24f)
    lineTo(14.81f, 8.63f)
    close()
}

private val IconPrediction = buildVectorIcon("AlgorithmPrediction") {
    // Branching next-step glyph: one incoming state and two possible successors.
    moveTo(2f, 9f)
    horizontalLineTo(8f)
    verticalLineTo(15f)
    horizontalLineTo(2f)
    close()
    moveTo(16f, 2f)
    horizontalLineTo(22f)
    verticalLineTo(8f)
    horizontalLineTo(16f)
    close()
    moveTo(16f, 16f)
    horizontalLineTo(22f)
    verticalLineTo(22f)
    horizontalLineTo(16f)
    close()
    moveTo(7f, 11f)
    horizontalLineTo(11f)
    verticalLineTo(4f)
    horizontalLineTo(17f)
    verticalLineTo(6f)
    horizontalLineTo(13f)
    verticalLineTo(18f)
    horizontalLineTo(17f)
    verticalLineTo(20f)
    horizontalLineTo(11f)
    verticalLineTo(13f)
    horizontalLineTo(7f)
    close()
}

private val IconLock = buildVectorIcon("Lock") {
    moveTo(18f, 8f)
    horizontalLineTo(17f)
    verticalLineTo(6f)
    curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f)
    curveTo(9.24f, 1f, 7f, 3.24f, 7f, 6f)
    verticalLineTo(8f)
    horizontalLineTo(6f)
    curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f)
    verticalLineTo(20f)
    curveTo(4f, 21.1f, 4.9f, 22f, 6f, 22f)
    horizontalLineTo(18f)
    curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f)
    verticalLineTo(10f)
    curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f)
    close()
    moveTo(9f, 6f)
    curveTo(9f, 4.34f, 10.34f, 3f, 12f, 3f)
    curveTo(13.66f, 3f, 15f, 4.34f, 15f, 6f)
    verticalLineTo(8f)
    horizontalLineTo(9f)
    verticalLineTo(6f)
    close()
    moveTo(12f, 17f)
    curveTo(10.9f, 17f, 10f, 16.1f, 10f, 15f)
    curveTo(10f, 13.9f, 10.9f, 13f, 12f, 13f)
    curveTo(13.1f, 13f, 14f, 13.9f, 14f, 15f)
    curveTo(14f, 16.1f, 13.1f, 17f, 12f, 17f)
    close()
}

private val IconPlayArrow = buildVectorIcon("PlayArrow") {
    moveTo(8f, 5f)
    verticalLineTo(19f)
    lineTo(19f, 12f)
    close()
}

private val IconArrowForward = buildVectorIcon("ArrowForward") {
    moveTo(12f, 4f)
    lineTo(10.59f, 5.41f)
    lineTo(16.17f, 11f)
    horizontalLineTo(4f)
    verticalLineTo(13f)
    horizontalLineTo(16.17f)
    lineTo(10.59f, 18.59f)
    lineTo(12f, 20f)
    lineTo(20f, 12f)
    close()
}

private val IconChevronRight = buildVectorIcon("ChevronRight") {
    moveTo(10f, 6f)
    lineTo(8.59f, 7.41f)
    lineTo(13.17f, 12f)
    lineTo(8.59f, 16.59f)
    lineTo(10f, 18f)
    lineTo(16f, 12f)
    close()
}

internal sealed interface PracticeAvailabilityState {
    data object Loading : PracticeAvailabilityState
    data object Failed : PracticeAvailabilityState
    data class Ready(val topicQuestionCount: Int, val quickAvailable: Boolean,
        val topicTitles: Map<String, String> = emptyMap(), val counts: Map<String, Int> = emptyMap()) : PracticeAvailabilityState
}

internal fun practiceUnavailableLabel(implemented: Boolean): String =
    if (implemented) "Unavailable" else "Coming Soon"

private data class PracticeMode(
    val id: String,
    val title: String,
    val description: String,
    val metaText: String,
    val isAvailable: Boolean,
    val isImplemented: Boolean = true,
    val icon: ImageVector,
    val iconBgColor: Color,
    val iconBorderColor: Color,
    val iconTextColor: Color,
    val featuredHeader: String,
    val featuredBadge: String,
    val featuredTitle: String,
    val stat1Main: String,
    val stat1Sub: String,
    val stat2Main: String,
    val stat2Sub: String,
    val buttonText: String
)

@Composable
fun PracticeScreen(
    contentRepository: ContentRepository,
    quizAvailability: QuizAvailability,
    onOpenTopicQuiz: () -> Unit = {},
    onOpenQuickQuiz: () -> Unit = {},
    practiceHistory: PracticeHistoryStore? = null,
    accessRefresh: Long = 0,
    onOpenRecommendedQuiz: (String) -> Unit = { onOpenTopicQuiz() }
) {
    var selectedModeId by remember { mutableStateOf("topic_quiz") }
    var activeDialogModeId by remember { mutableStateOf<String?>(null) }
    var pendingStartModeId by remember { mutableStateOf<String?>(null) }
    var pendingRecommendationId by remember { mutableStateOf<String?>(null) }
    var history by remember(practiceHistory) { mutableStateOf<PracticeHistorySnapshot?>(null) }
    var historyUnavailable by remember(practiceHistory) { mutableStateOf(false) }
    var availability by remember(contentRepository, quizAvailability) {
        mutableStateOf<PracticeAvailabilityState>(PracticeAvailabilityState.Loading)
    }
    var refreshGeneration by remember { mutableStateOf(0) }
    fun refreshAvailability() {
        availability = PracticeAvailabilityState.Loading
        refreshGeneration++
    }
    LaunchedEffect(contentRepository, quizAvailability, refreshGeneration, accessRefresh) {
        availability = PracticeAvailabilityState.Loading
        try {
            val topics = contentRepository.getTopics()
            val topicPools = quizAvailability.generalQuestions(topics)
            val questionCount = topicPools.values.sumOf { it.size }
            val quickAvailable = quizAvailability.quickQuestions(topics).size >= 8
            val titles = topics.associate { it.id to it.title }
            val counts = topics.associate { it.id to topicPools[it.id].orEmpty().size }
            history = try { (practiceHistory?.snapshot() ?: PracticeHistorySnapshot()).also { historyUnavailable = false } }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { historyUnavailable = true; null }
            availability = PracticeAvailabilityState.Ready(questionCount, quickAvailable, titles, counts)
            val recommended = pendingRecommendationId
            pendingRecommendationId = null
            if (recommended != null && questionCount > 0) {
                activeDialogModeId = null
                if ((counts[recommended] ?: 0) > 0) onOpenRecommendedQuiz(recommended) else onOpenTopicQuiz()
            }
            val startMode = pendingStartModeId
            pendingStartModeId = null
            val canStart = when (startMode) {
                "topic_quiz" -> questionCount > 0
                "quick_quiz" -> quickAvailable
                else -> false
            }
            if (canStart) {
                activeDialogModeId = null
                if (startMode == "quick_quiz") onOpenQuickQuiz() else onOpenTopicQuiz()
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            pendingStartModeId = null
            pendingRecommendationId = null
            availability = PracticeAvailabilityState.Failed
        }
    }

    val ready = availability as? PracticeAvailabilityState.Ready
    if (ready == null) {
        Box(modifier = Modifier.fillMaxSize().background(DarkBgColor).padding(AppSpacing.large),
            contentAlignment = Alignment.Center) {
            if (availability == PracticeAvailabilityState.Loading) {
                CircularProgressIndicator(color = OrangeAccent)
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                    Text("Unable to load practice availability.", color = TextSecondary, style = AppTypography.bodySecondary)
                    Surface(color = OrangeAccent, shape = RoundedCornerShape(AppCornerRadius.compact),
                        modifier = Modifier.clickable { refreshAvailability() }) {
                        Text("Retry", color = DarkBgColor, style = AppTypography.bodyPrimary,
                            modifier = Modifier.padding(horizontal = AppSpacing.large, vertical = AppSpacing.small))
                    }
                }
            }
        }
        return
    }
    val topicQuestionCount = ready.topicQuestionCount
    val topicAvailable = topicQuestionCount > 0
    val quickAvailable = ready.quickAvailable
    val recommendedId = recommendPracticeTopic(ready.counts.filterValues { it > 0 }.keys.toList(), history?.best?.values?.toList().orEmpty())
    fun openMode(modeId: String) {
        selectedModeId = modeId
        if (modeId == "topic_quiz" || modeId == "quick_quiz") {
            if (pendingStartModeId != null || pendingRecommendationId != null) return
            activeDialogModeId = null
            pendingStartModeId = modeId
            refreshAvailability()
        } else {
            activeDialogModeId = modeId
        }
    }

    val practiceModes = remember(topicAvailable, quickAvailable, topicQuestionCount) {
        listOf(
            PracticeMode(
                id = "topic_quiz",
                title = "Topic Quiz",
                description = "Focus on a specific concept",
                metaText = "$topicQuestionCount accessible questions",
                isAvailable = topicAvailable,
                icon = IconBrain,
                iconBgColor = Color(0xFF1E162A),
                iconBorderColor = PurpleAccent,
                iconTextColor = PurpleAccent,
                featuredHeader = "TOPIC QUIZ",
                featuredBadge = if (topicAvailable) "Available" else "Unavailable",
                featuredTitle = "Focus on a specific concept",
                stat1Main = "Questions",
                stat1Sub = "vary by topic",
                stat2Main = "10 min",
                stat2Sub = "estimated",
                buttonText = if (topicAvailable) "Start Topic Quiz" else "Unavailable"
            ),
            PracticeMode(
                id = "quick_quiz",
                title = "Quick Quiz",
                description = "Test your knowledge in 5 minutes",
                metaText = "8 questions",
                isAvailable = quickAvailable,
                icon = IconBolt,
                iconBgColor = Color(0xFF2A1A10),
                iconBorderColor = OrangeAccent,
                iconTextColor = OrangeAccent,
                featuredHeader = "QUICK QUIZ",
                featuredBadge = if (quickAvailable) "Available" else "Unavailable",
                featuredTitle = "Warm up with a focused set",
                stat1Main = "8 questions",
                stat1Sub = "questions",
                stat2Main = "5 min",
                stat2Sub = "estimated",
                buttonText = if (quickAvailable) "Start Quick Quiz" else "Unavailable"
            ),
            PracticeMode(
                id = "exams",
                isImplemented = false,
                title = "Exams",
                description = "Put your skills to the test",
                metaText = "Coming Soon",
                isAvailable = false,
                icon = IconMedal,
                iconBgColor = Color(0xFF122038),
                iconBorderColor = BlueAccent,
                iconTextColor = BlueAccent,
                featuredHeader = "EXAMS",
                featuredBadge = "Coming Soon",
                featuredTitle = "Put your skills to the test",
                stat1Main = "30 questions",
                stat1Sub = "questions",
                stat2Main = "35 min",
                stat2Sub = "estimated",
                buttonText = "Coming Soon"
            ),
            PracticeMode(
                id = "algorithm_prediction",
                isImplemented = false,
                title = "Algorithm Prediction",
                description = "Predict the next algorithm step",
                metaText = "Coming Soon",
                isAvailable = false,
                icon = IconPrediction,
                iconBgColor = Color(0xFF0E281E),
                iconBorderColor = GreenAccent,
                iconTextColor = GreenAccent,
                featuredHeader = "ALGORITHM PREDICTION",
                featuredBadge = "Coming Soon",
                featuredTitle = "Predict the next algorithm step",
                stat1Main = "Next step",
                stat1Sub = "prediction",
                stat2Main = "Interactive",
                stat2Sub = "format",
                buttonText = "Coming Soon"
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkBgColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.large, vertical = AppSpacing.large),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            PracticeHeader()
            RecommendedCard(available = recommendedId != null, questionCount = recommendedId?.let { ready.counts[it] } ?: 0,
                topicTitle = recommendedId?.let { ready.topicTitles[it] }, onOpenTopicQuiz = {
                    recommendedId?.let { pendingRecommendationId = it; refreshAvailability() }
                })
            RecentPracticeSection(history?.recent.orEmpty(), ready.topicTitles, historyUnavailable)
            PracticeModesSection(
                modes = practiceModes,
                selectedModeId = selectedModeId,
                onSelectMode = { modeId -> openMode(modeId) },
                onStartMode = { modeId -> openMode(modeId) }
            )
        }
    }

    val activeDialogMode = practiceModes.firstOrNull { it.id == activeDialogModeId && !it.isImplemented }
    if (activeDialogMode != null) {
        PracticeModeInfoDialog(
            mode = activeDialogMode,
            onDismiss = { activeDialogModeId = null }
        )
    }
}

@Composable
private fun PracticeHeader() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column {
            Text(
                text = "SHARPEN YOUR SKILLS",
                style = AppTypography.sectionHeader,
                color = OrangeAccent
            )
            Spacer(modifier = Modifier.height(AppSpacing.extraSmall))
            Text(
                text = "Practice",
                style = AppTypography.displayTitle,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "Turn knowledge into confidence.",
                style = AppTypography.bodySecondary,
                color = TextSecondary
            )
        }

        Box(
            modifier = Modifier
                .size(AppIconSize.boxMedium)
                .clip(CircleShape)
                .background(Color(0xFF1E1E28))
                .border(1.dp, CardBorderColor, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "DSA",
                style = AppTypography.bodySecondary.copy(fontWeight = FontWeight.Bold),
                color = OrangeAccent
            )
        }
    }
}

@Composable
private fun RecommendedCard(available: Boolean, questionCount: Int, topicTitle: String?, onOpenTopicQuiz: () -> Unit) {
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, HighlightedBorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTouchTarget.minimum)
            .testTag("practice-recommendation")
            .clickable(enabled = available) { onOpenTopicQuiz() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppCardPadding.standard),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                modifier = Modifier.weight(1f)
            ) {
                // Play Icon Box
                Box(
                    modifier = Modifier
                        .size(AppIconSize.boxLarge)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF2A180E)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = IconPlayArrow,
                        contentDescription = null,
                        tint = OrangeAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "RECOMMENDED FOR YOU",
                        style = AppTypography.sectionHeader,
                        color = OrangeAccent
                    )
                    Text(
                        text = topicTitle?.let { "$it · Topic Quiz" } ?: "Topic Quiz",
                        style = AppTypography.cardTitle,
                        color = TextPrimary
                    )
                    Text(
                        text = if (available) "$questionCount accessible questions" else "No quizzes currently available",
                        style = AppTypography.caption,
                        color = TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(AppSpacing.small))

            // Action Button
            Box(
                modifier = Modifier
                    .size(AppIconSize.boxSmall)
                    .clip(CircleShape)
                    .background(OrangeAccent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = IconArrowForward,
                    contentDescription = null,
                    tint = Color(0xFF111115),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun RecentPracticeSection(recent: List<PracticeResult>, titles: Map<String, String>, unavailable: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
        Text("YOUR ACTIVITY", style = AppTypography.sectionHeader, color = OrangeAccent)
        Text("Recent Practice", style = AppTypography.sectionTitle, color = TextPrimary)
        Surface(color = DarkCardBgColor, shape = RoundedCornerShape(AppCornerRadius.card),
            border = BorderStroke(1.dp, CardBorderColor), modifier = Modifier.fillMaxWidth().testTag("recent-practice")) {
            Column(Modifier.padding(AppCardPadding.standard), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                if (unavailable || recent.isEmpty()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                        Box(Modifier.size(AppIconSize.boxSmall).background(Color(0xFF262634), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            Icon(IconBrain, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (unavailable) "Practice history unavailable" else "No practice yet", style = AppTypography.cardTitle, color = TextPrimary)
                            Text(if (unavailable) "Your saved results could not be read." else "Your completed quizzes will appear here.",
                                style = AppTypography.caption, color = TextSecondary)
                        }
                    }
                } else recent.take(2).forEachIndexed { index, result ->
                    if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(CardBorderColor))
                    val quick = result.topicId == null
                    val date = formatPracticeDate(result.completedAtMillis, com.example.learndsandalgorithm.data.repository.SystemStudyClock)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                        Box(Modifier.size(AppIconSize.boxSmall).background(if (quick) Color(0xFF2A1A10) else Color(0xFF1E162A), RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                            Icon(if (quick) IconBolt else IconBrain, contentDescription = null, tint = if (quick) OrangeAccent else PurpleAccent, modifier = Modifier.size(18.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (quick) "Quick Quiz" else result.topicId?.let { titles[it] } ?: "Topic Quiz", style = AppTypography.cardTitle, color = TextPrimary)
                            Text(if (quick) "$date · Completed" else "$date · Topic Quiz", style = AppTypography.caption, color = TextSecondary)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${result.correct}/${result.total}", style = AppTypography.cardTitle,
                                color = if (result.correct.toLong() * 100 >= result.total.toLong() * 70) GreenAccent else OrangeAccent)
                            Text(formatPracticePercent(result.correct, result.total), style = AppTypography.caption, color = TextSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PracticeModesSection(
    modes: List<PracticeMode>,
    selectedModeId: String,
    onSelectMode: (String) -> Unit,
    onStartMode: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "CHOOSE YOUR PACE",
                    style = AppTypography.sectionHeader,
                    color = OrangeAccent
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Practice modes",
                    style = AppTypography.sectionTitle,
                    color = TextPrimary
                )
            }

            Text(
                text = "${modes.count { it.isAvailable }} available modes",
                style = AppTypography.caption,
                color = TextSecondary
            )
        }

        modes.forEach { mode ->
            val isSelected = mode.id == selectedModeId
            PracticeModeCard(
                mode = mode,
                isSelected = isSelected,
                onClickMode = { onSelectMode(mode.id) },
                onClickArrow = {
                    if (mode.isAvailable) onStartMode(mode.id)
                }
            )
        }
    }
}

@Composable
private fun PracticeModeCard(
    mode: PracticeMode,
    isSelected: Boolean,
    onClickMode: () -> Unit,
    onClickArrow: () -> Unit
) {
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) OrangeAccent else CardBorderColor
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTouchTarget.minimum)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppCardPadding.standard),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                modifier = Modifier
                    .weight(1f)
                    .testTag("practice-mode-${mode.id}")
                    .clickable { onClickMode() }
            ) {
                // Icon Box
                Box(
                    modifier = Modifier
                        .size(AppIconSize.boxLarge)
                        .clip(RoundedCornerShape(12.dp))
                        .background(mode.iconBgColor)
                        .border(1.dp, mode.iconBorderColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = mode.icon,
                        contentDescription = null,
                        tint = mode.iconTextColor,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
                    ) {
                        Text(
                            text = mode.title,
                            color = if (mode.isAvailable) TextPrimary else TextSecondary,
                            style = AppTypography.cardTitle
                        )
                        if (!mode.isAvailable && mode.id != "algorithm_prediction") {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF262634))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = practiceUnavailableLabel(mode.isImplemented),
                                    color = TextSecondary,
                                    style = AppTypography.badge.copy(fontSize = 9.sp)
                                )
                            }
                        }
                    }

                    Text(
                        text = mode.description,
                        color = TextSecondary,
                        style = AppTypography.bodySecondary
                    )
                    Text(
                        text = mode.metaText,
                        color = if (mode.isAvailable) OrangeAccent else TextSecondary,
                        style = AppTypography.caption.copy(
                            fontWeight = if (mode.isAvailable) FontWeight.Bold else FontWeight.Normal
                        )
                    )
                }
            }

            Box(
                modifier = Modifier
                    .padding(start = AppSpacing.small)
                    .testTag("practice-mode-arrow-${mode.id}")
                    .clickable(enabled = mode.isAvailable) { onClickArrow() }
            ) {
                if (mode.isAvailable) {
                    Icon(
                        imageVector = IconChevronRight,
                        contentDescription = null,
                        tint = OrangeAccent,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        imageVector = IconLock,
                        contentDescription = "Locked",
                        tint = TextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    modifier: Modifier = Modifier,
    mainText: String,
    subText: String
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E1E28))
            .padding(vertical = AppSpacing.extraSmall, horizontal = AppSpacing.small)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = mainText,
                color = TextPrimary,
                style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold)
            )
            Text(
                text = subText,
                color = TextSecondary,
                style = AppTypography.badge.copy(fontWeight = FontWeight.Normal)
            )
        }
    }
}

@Composable
private fun PracticeModeInfoDialog(
    mode: PracticeMode,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF2111115))
                .clickable(enabled = false) {}
                .padding(AppSpacing.large),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = DarkCardBgColor,
                shape = RoundedCornerShape(AppCornerRadius.cardLarge),
                border = BorderStroke(1.dp, CardBorderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(AppCardPadding.large),
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                ) {
                    // Top Bar
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = mode.featuredHeader,
                            style = AppTypography.sectionHeader,
                            color = OrangeAccent
                        )
                        Box(
                            modifier = Modifier
                                .size(AppIconSize.boxSmall)
                                .clip(CircleShape)
                                .background(Color(0xFF22222E))
                                .clickable { onDismiss() },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "✕",
                                color = TextPrimary,
                                style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }

                    // Mode Icon & Title Row
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(mode.iconBgColor)
                                .border(1.dp, mode.iconBorderColor.copy(alpha = 0.4f), RoundedCornerShape(14.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = mode.icon,
                                contentDescription = null,
                                tint = mode.iconTextColor,
                                modifier = Modifier.size(AppIconSize.large)
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = mode.title,
                                style = AppTypography.headerTitle,
                                color = TextPrimary
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (mode.isAvailable) Color(0xFF092317) else Color(0xFF22222E))
                                    .padding(horizontal = AppSpacing.small, vertical = 3.dp)
                            ) {
                                Text(
                                    text = mode.featuredBadge,
                                    color = if (mode.isAvailable) GreenAccent else TextSecondary,
                                    style = AppTypography.badge
                                )
                            }
                        }
                    }

                    Text(
                        text = mode.featuredTitle,
                        style = AppTypography.cardTitle.copy(fontWeight = FontWeight.Medium),
                        color = TextPrimary
                    )

                    // Stat tiles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
                    ) {
                        StatTile(
                            modifier = Modifier.weight(1f),
                            mainText = mode.stat1Main,
                            subText = mode.stat1Sub
                        )
                        StatTile(
                            modifier = Modifier.weight(1f),
                            mainText = mode.stat2Main,
                            subText = mode.stat2Sub
                        )
                    }

                    // Action Button
                    Surface(
                        color = if (mode.isAvailable) OrangeAccent else Color(0xFF22222E),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (mode.isAvailable) Color.Transparent else CardBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = AppTouchTarget.buttonHeight)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = AppSpacing.medium),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = mode.buttonText,
                                color = if (mode.isAvailable) Color(0xFF111115) else TextSecondary,
                                style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }
}
