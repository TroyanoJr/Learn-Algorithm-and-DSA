package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonAccessPresentation
import com.example.learndsandalgorithm.presentation.access.LessonIndicator
import com.example.learndsandalgorithm.presentation.access.accessRefreshDelay
import com.example.learndsandalgorithm.presentation.access.formatRemainingTime
import com.example.learndsandalgorithm.presentation.access.lessonRowPresentation
import com.example.learndsandalgorithm.presentation.access.nextAccessibleIncompleteLessonId
import kotlinx.coroutines.delay
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.theme.AppCardPadding
import com.example.learndsandalgorithm.presentation.theme.AppCornerRadius
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppSpacing
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography
import kotlinx.coroutines.CancellationException

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF181820)
private val CardBorderColor = Color(0xFF262634)
private val OrangeAccent = Color(0xFFFA6E13)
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

private val IconArrowBack = buildVectorIcon("ArrowBack") {
    moveTo(20f, 11f)
    horizontalLineTo(7.83f)
    lineTo(13.42f, 5.41f)
    lineTo(12f, 4f)
    lineTo(4f, 12f)
    lineTo(12f, 20f)
    lineTo(13.41f, 18.59f)
    lineTo(7.83f, 13f)
    horizontalLineTo(20f)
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

private val IconCheck = buildVectorIcon("Check") {
    moveTo(9f, 16.17f)
    lineTo(4.83f, 12f)
    lineTo(3.41f, 13.41f)
    lineTo(9f, 19f)
    lineTo(21f, 7f)
    lineTo(19.59f, 5.59f)
    close()
}

private val IconAccessLock = buildVectorIcon("AccessLock") {
    moveTo(18f, 8f); horizontalLineTo(17f); verticalLineTo(6f)
    curveTo(17f, 3.24f, 14.76f, 1f, 12f, 1f); curveTo(9.24f, 1f, 7f, 3.24f, 7f, 6f)
    verticalLineTo(8f); horizontalLineTo(6f); curveTo(4.9f, 8f, 4f, 8.9f, 4f, 10f)
    verticalLineTo(20f); horizontalLineTo(20f); verticalLineTo(10f); curveTo(20f, 8.9f, 19.1f, 8f, 18f, 8f)
    close(); moveTo(9f, 6f); curveTo(9f, 4.34f, 10.34f, 3f, 12f, 3f)
    curveTo(13.66f, 3f, 15f, 4.34f, 15f, 6f); verticalLineTo(8f); horizontalLineTo(9f); close()
}

@Composable
fun TopicLessonsScreen(
    topicId: String,
    topicTitle: String,
    contentRepository: ContentRepository,
    progressRepository: ProgressRepository,
    lessonAccessService: LessonAccessService,
    selectedLessonId: String? = null,
    onLessonClick: (Lesson) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var lessons by remember(topicId, selectedLessonId, contentRepository, progressRepository) { mutableStateOf<List<Lesson>>(emptyList()) }
    var completedLessonIds by remember(topicId, selectedLessonId, contentRepository, progressRepository) { mutableStateOf<Set<String>>(emptySet()) }
    var isLoading by remember(topicId, selectedLessonId, contentRepository, progressRepository) { mutableStateOf(true) }
    var loadError by remember(topicId, selectedLessonId, contentRepository, progressRepository) { mutableStateOf<String?>(null) }
    var access by remember { mutableStateOf<LessonAccessPresentation?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    // Hide the recommendation until this resumed lifecycle has a verified access snapshot.
    var recommendationAccess by remember(lessonAccessService, topicId, lifecycleState) {
        mutableStateOf<LessonAccessPresentation?>(null)
    }
    LaunchedEffect(lessonAccessService, topicId, lifecycleState) {
        if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        while (true) {
            val nextDelay = try {
                // A pass can expire while the next entitlement snapshot is being loaded.
                // Clear only the recommendation, not the existing row indicators.
                if (recommendationAccess?.passes?.any { it.expiresAtMillis <= lessonAccessService.currentTimeMillis() } == true) {
                    recommendationAccess = null
                }
                val latest = lessonAccessService.presentation()
                access = latest
                recommendationAccess = latest
                accessRefreshDelay(latest, lessonAccessService.currentTimeMillis())
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { access = null; recommendationAccess = null; 60_000L }
            delay(nextDelay)
        }
    }

    LaunchedEffect(topicId, selectedLessonId, contentRepository, progressRepository) {
        isLoading = true
        loadError = null
        try {
            lessons = contentRepository.getLessonsByTopic(topicId)
            completedLessonIds = progressRepository.getCompletedLessonIds()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            loadError = e.message ?: "Unable to load lessons."
        } finally {
            isLoading = false
        }
    }

    val completedCount = lessons.count { it.id in completedLessonIds }
    val totalCount = lessons.size

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(DarkBgColor)
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)
        ) {
            Box(
                modifier = Modifier
                    .size(AppTouchTarget.minimum)
                    .clickable { onBack() },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(AppIconSize.boxSmall).clip(CircleShape).background(DarkCardBgColor), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = IconArrowBack,
                        contentDescription = "Back",
                        tint = TextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column {
                Text(
                    text = "TOPIC LESSONS",
                    style = AppTypography.sectionHeader,
                    color = OrangeAccent
                )
                Text(
                    text = topicTitle,
                    style = AppTypography.headerTitle,
                    color = TextPrimary
                )
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = OrangeAccent)
            }
        } else if (loadError != null) {
            Box(modifier = Modifier.fillMaxSize().padding(AppSpacing.large), contentAlignment = Alignment.Center) {
                Text(loadError.orEmpty(), style = AppTypography.bodySecondary, color = TextSecondary)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                Text(
                    text = if (totalCount > 0) "$completedCount of $totalCount lessons complete" else "0 lessons available",
                    style = AppTypography.bodySecondary.copy(
                        fontWeight = if (completedCount > 0) FontWeight.Bold else FontWeight.Normal
                    ),
                    color = if (completedCount > 0) GreenAccent else TextSecondary
                )

                val accessTime = lessonAccessService.currentTimeMillis()
                val recommendedId = nextAccessibleIncompleteLessonId(lessons, completedLessonIds, recommendationAccess, accessTime)
                lessons.forEach { lesson ->
                    val row = lessonRowPresentation(lesson.id in completedLessonIds, access?.decisions?.get(lesson.id), access, accessTime)
                    LessonCardRow(
                        lesson = lesson,
                        isCompleted = row.completed,
                        isRecommended = lesson.id == recommendedId && !row.completed,
                        indicator = if (access == null && !lessonAccessService.enforcementEnabled) LessonIndicator.NORMAL else row.indicator,
                        remaining = access?.passes?.firstOrNull { it.targetId == lesson.id && it.expiresAtMillis > accessTime }
                            ?.let { formatRemainingTime(it.expiresAtMillis, accessTime) },
                        onClick = { onLessonClick(lesson) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LessonCardRow(
    lesson: Lesson,
    isCompleted: Boolean,
    isRecommended: Boolean,
    indicator: LessonIndicator,
    remaining: String?,
    onClick: () -> Unit
) {
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, when {
            isCompleted -> GreenAccent.copy(alpha = 0.4f)
            isRecommended -> OrangeAccent
            else -> CardBorderColor
        }),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTouchTarget.minimum)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppCardPadding.large),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall),
                modifier = Modifier.weight(1f)
            ) {
                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall),
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF2A1C12))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Lesson ${lesson.order}",
                            color = OrangeAccent,
                            style = AppTypography.badge.copy(fontSize = 10.sp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xFF13233A))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "+${lesson.xp} XP",
                            color = Color(0xFF38BDF8),
                            style = AppTypography.badge.copy(fontSize = 10.sp)
                        )
                    }
                    if (isCompleted) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF092317))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "✓ Complete",
                                color = GreenAccent,
                                style = AppTypography.badge.copy(fontSize = 10.sp)
                            )
                        }
                    }
                    if (isRecommended) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(0xFF2A1C12))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Continue here",
                                color = OrangeAccent,
                                style = AppTypography.badge.copy(fontSize = 10.sp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = lesson.title,
                    style = AppTypography.cardTitle,
                    color = TextPrimary
                )
                if (indicator == LessonIndicator.LESSON_PASS && remaining != null) {
                    Row(Modifier.semantics { contentDescription = "Lesson pass active, $remaining remaining" }
                        .background(Color(0xFF29243C), RoundedCornerShape(AppCornerRadius.compact))
                        .border(1.dp, Color(0xFF4B3C6C), RoundedCornerShape(AppCornerRadius.compact))
                        .padding(horizontal = AppSpacing.small, vertical = AppSpacing.extraSmall),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
                        Text("◷", color = Color(0xFFA78BFA), style = AppTypography.caption)
                        Text("$remaining remaining", color = Color(0xFFA78BFA), style = AppTypography.caption)
                    }
                } else if (indicator == LessonIndicator.UNAVAILABLE) {
                    Text("Access information unavailable", color = TextSecondary, style = AppTypography.caption)
                }
            }

            Box(
                modifier = Modifier
                    .padding(start = AppSpacing.small)
                    .size(AppIconSize.boxSmall)
                    .clip(CircleShape)
                    .background(if (isCompleted) Color(0xFF092317) else Color(0xFF2A1C12))
                    .border(width = if (isCompleted) 1.dp else 0.dp, color = if (isCompleted) GreenAccent else Color.Transparent, shape = CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (indicator) {
                        LessonIndicator.LOCKED -> IconAccessLock
                        else -> if (isCompleted) IconCheck else IconChevronRight
                    },
                    contentDescription = when (indicator) {
                        LessonIndicator.LOCKED -> "Restricted lesson"
                        LessonIndicator.LESSON_PASS -> "Lesson pass active"
                        LessonIndicator.UNAVAILABLE -> "Access information unavailable"
                        LessonIndicator.NORMAL -> if (isCompleted) "Completed" else "Open lesson"
                    },
                    tint = if (indicator == LessonIndicator.LOCKED) OrangeAccent else if (isCompleted) GreenAccent else OrangeAccent,
                    modifier = Modifier.size(if (isCompleted) 16.dp else 18.dp)
                )
            }
        }
    }
}
