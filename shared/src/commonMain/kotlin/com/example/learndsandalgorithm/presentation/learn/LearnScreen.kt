package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.platform.testTag
import com.example.learndsandalgorithm.presentation.components.RootSettingsButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonAccessPresentation
import com.example.learndsandalgorithm.presentation.access.LessonIndicator
import com.example.learndsandalgorithm.presentation.access.lessonIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.learndsandalgorithm.domain.model.FreeLessonCatalog
import com.example.learndsandalgorithm.presentation.access.accessRefreshDelay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.model.TopicLevel
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.components.TopicIcon
import com.example.learndsandalgorithm.presentation.theme.AppCardPadding
import com.example.learndsandalgorithm.presentation.theme.AppCornerRadius
import com.example.learndsandalgorithm.presentation.theme.AppIconSize
import com.example.learndsandalgorithm.presentation.theme.AppSpacing
import com.example.learndsandalgorithm.presentation.theme.AppTouchTarget
import com.example.learndsandalgorithm.presentation.theme.AppTypography

private val DarkBgColor = Color(0xFF111115)
private val DarkCardBgColor = Color(0xFF181820)
private val CardBorderColor = Color(0xFF262634)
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

private val IconChevronUp = buildVectorIcon("ChevronUp") {
    moveTo(7.41f, 15.41f)
    lineTo(12f, 10.83f)
    lineTo(16.59f, 15.41f)
    lineTo(18f, 14f)
    lineTo(12f, 8f)
    lineTo(6f, 14f)
    close()
}

private val IconChevronDown = buildVectorIcon("ChevronDown") {
    moveTo(7.41f, 8.59f)
    lineTo(12f, 13.17f)
    lineTo(16.59f, 8.59f)
    lineTo(18f, 10f)
    lineTo(12f, 16f)
    lineTo(6f, 10f)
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

private enum class TopicStatus {
    COMPLETED, IN_PROGRESS, NOT_STARTED
}

private data class LearnTopicItem(
    val topicId: String,
    val title: String,
    val level: TopicLevel,
    val lessonProgressText: String,
    val freeLessonCount: Int?,
    val status: TopicStatus,
    val isLocked: Boolean
)

private data class CourseCategory(
    val id: String,
    val title: String,
    val topicsCountText: String,
    val percentageProgressText: String,
    val progressFloat: Float,
    val completedText: String,
    val inProgressText: String,
    val progressColor: Color,
    val topics: List<LearnTopicItem>
)

private data class LearnOverviewData(
    val totalCompletedTopics: Int,
    val totalAvailableTopics: Int,
    val totalAvailableLessons: Int,
    val totalCompletedLessons: Int,
    val overallPercent: Int
)

@Composable
internal fun LearnScreen(
    contentRepository: ContentRepository,
    progressRepository: ProgressRepository,
    lessonAccessService: LessonAccessService,
    selectedTopicId: String? = null,
    expandedCategoryId: String? = null,
    onCategoryExpandChange: (String?) -> Unit = {},
    onTopicClick: (topicId: String, topicTitle: String) -> Unit = { _, _ -> },
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    searchIndex: LearnSearchIndex?,
    onSearchIndexReady: (LearnSearchIndex) -> Unit,
    onSearchLessonClick: (String) -> Unit,
    onOpenQuickReference: () -> Unit,
    onOpenSettings: () -> Unit = {}
) {
    var categories by remember { mutableStateOf<List<CourseCategory>>(emptyList()) }
    var overviewData by remember { mutableStateOf(LearnOverviewData(0, 0, 0, 0, 0)) }
    var isLoading by remember { mutableStateOf(true) }
    var showCommercialLabels by remember { mutableStateOf(false) }
    var catalog by remember { mutableStateOf<Pair<List<Topic>, List<Lesson>>?>(null) }
    var searchAccess by remember { mutableStateOf<LessonAccessPresentation?>(null) }
    // Do not measure the restored list against a transient catalog without access labels.
    // This is a readiness marker only; the access presentation is never saved or trusted across visits.
    var accessReadyCatalog by remember { mutableStateOf<Pair<List<Topic>, List<Lesson>>?>(null) }
    var indexRetry by remember { mutableStateOf(0) }
    val isSearching = searchQuery.isNotBlank()
    LaunchedEffect(contentRepository, catalog, isSearching, searchIndex, indexRetry) {
        val current = catalog ?: return@LaunchedEffect
        if (isSearching && (searchIndex == null || (indexRetry > 0 && searchIndex.missingContentCount > 0))) {
            val index = withContext(Dispatchers.Default) { buildLearnSearchIndex(contentRepository, current.first, current.second) }
            indexRetry = 0
            onSearchIndexReady(index)
        }
    }
    val searchResults = remember(searchIndex, searchQuery) { searchIndex?.search(searchQuery).orEmpty() }
    val focusManager = LocalFocusManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    LaunchedEffect(lessonAccessService, lifecycleState, catalog) {
        val currentCatalog = catalog ?: return@LaunchedEffect
        if (!lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        while (true) {
            val nextDelay = try {
                val access = lessonAccessService.presentation(currentCatalog.first, currentCatalog.second)
                searchAccess = access
                showCommercialLabels = access.enforcementEnabled && access.premiumVerificationAvailable && !access.premium
                accessRefreshDelay(access, lessonAccessService.currentTimeMillis())
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { searchAccess = null; showCommercialLabels = false; 60_000L }
            accessReadyCatalog = currentCatalog
            delay(nextDelay)
        }
    }

    LaunchedEffect(selectedTopicId) {
        isLoading = true
        val completedIds = progressRepository.getCompletedLessonIds()
        val allTopics = contentRepository.getTopics()

        val topicLessonsMap = mutableMapOf<String, List<Lesson>>()
        allTopics.forEach { topic ->
            topicLessonsMap[topic.id] = contentRepository.getLessonsByTopic(topic.id)
        }

        fun mapToTopicItem(topic: Topic): LearnTopicItem {
            val lessons = topicLessonsMap[topic.id] ?: emptyList()
            val isLocked = lessons.isEmpty()
            val total = lessons.size
            val completed = lessons.count { it.id in completedIds }

            val status = when {
                isLocked || total == 0 -> TopicStatus.NOT_STARTED
                completed == total -> TopicStatus.COMPLETED
                completed > 0 -> TopicStatus.IN_PROGRESS
                else -> TopicStatus.NOT_STARTED
            }

            val progressText = when {
                isLocked -> getEstimatedLessonsText(topic.id)
                completed == total -> "All $total lessons complete"
                completed > 0 -> "$completed of $total lessons complete"
                else -> "$total lessons"
            }

            return LearnTopicItem(
                topicId = topic.id,
                title = topic.title,
                level = topic.level,
                lessonProgressText = progressText,
                freeLessonCount = if (total > 0) lessons.count { it.id in FreeLessonCatalog.lessonIds } else null,
                status = status,
                isLocked = isLocked
            )
        }

        fun buildCategory(
            categoryId: String,
            title: String,
            categoryEnum: TopicCategory,
            progressColor: Color
        ): CourseCategory {
            val categoryTopics = allTopics.filter { it.category == categoryEnum }
            val topicItems = categoryTopics.map { mapToTopicItem(it) }

            val implementedTopics = categoryTopics.filter { (topicLessonsMap[it.id]?.size ?: 0) > 0 }
            val categoryAvailableLessons = implementedTopics.flatMap { topicLessonsMap[it.id] ?: emptyList() }
            val categoryTotalLessons = categoryAvailableLessons.size
            val categoryCompletedLessons = categoryAvailableLessons.count { it.id in completedIds }

            val progressFloat = if (categoryTotalLessons > 0) categoryCompletedLessons.toFloat() / categoryTotalLessons else 0f
            val percentInt = (progressFloat * 100).toInt().coerceIn(0, 100)

            val completedTopicsCount = implementedTopics.count { topic ->
                val lessons = topicLessonsMap[topic.id] ?: emptyList()
                lessons.isNotEmpty() && lessons.all { it.id in completedIds }
            }
            val inProgressTopicsCount = implementedTopics.count { topic ->
                val lessons = topicLessonsMap[topic.id] ?: emptyList()
                lessons.any { it.id in completedIds } && !lessons.all { it.id in completedIds }
            }

            return CourseCategory(
                id = categoryId,
                title = title,
                topicsCountText = "${categoryTopics.size} topics",
                percentageProgressText = "$percentInt%",
                progressFloat = progressFloat.coerceIn(0f, 1f),
                completedText = "$completedTopicsCount completed",
                inProgressText = "$inProgressTopicsCount in progress",
                progressColor = progressColor,
                topics = topicItems
            )
        }

        val dsCategory = buildCategory("data_structures", "DATA STRUCTURES", TopicCategory.DATA_STRUCTURES, OrangeAccent)
        val algoCategory = buildCategory("algorithms", "ALGORITHMS", TopicCategory.ALGORITHMS, PurpleAccent)

        val allImplementedTopics = allTopics.filter { (topicLessonsMap[it.id]?.size ?: 0) > 0 }
        val allAvailableLessons = allImplementedTopics.flatMap { topicLessonsMap[it.id] ?: emptyList() }
        catalog = allTopics to allAvailableLessons
        val totalAvailableLessons = allAvailableLessons.size
        val totalCompletedLessons = allAvailableLessons.count { it.id in completedIds }
        val totalCompletedTopics = allImplementedTopics.count { topic ->
            val lessons = topicLessonsMap[topic.id] ?: emptyList()
            lessons.isNotEmpty() && lessons.all { it.id in completedIds }
        }
        val overallPercent = if (totalAvailableLessons > 0) (totalCompletedLessons * 100 / totalAvailableLessons).coerceIn(0, 100) else 0

        overviewData = LearnOverviewData(
            totalCompletedTopics = totalCompletedTopics,
            totalAvailableTopics = allImplementedTopics.size,
            totalAvailableLessons = totalAvailableLessons,
            totalCompletedLessons = totalCompletedLessons,
            overallPercent = overallPercent
        )
        categories = listOf(dsCategory, algoCategory)
        isLoading = false
    }

    val loadedListState = rememberLazyListState()
    val loadingListState = rememberLazyListState()
    val awaitingContent = isLoading || catalog == null || accessReadyCatalog != catalog || (isSearching && searchIndex == null)
    LazyColumn(
        state = if (awaitingContent) loadingListState else loadedListState,
        modifier = Modifier.fillMaxSize().background(DarkBgColor).testTag("root-learn-scroll"),
        contentPadding = PaddingValues(horizontal = AppSpacing.large, vertical = AppSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
    ) {
        item("header") { LearnHeader { focusManager.clearFocus(); onOpenSettings() } }
        item("search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { onSearchQueryChange(it.take(160)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search in Learn...") },
                leadingIcon = { Icon(IconLearnSearch, contentDescription = null, tint = TextSecondary) },
                trailingIcon = if (searchQuery.isNotEmpty()) ({
                    TextButton(onClick = { onSearchQueryChange("") }) { Text("Clear", color = OrangeAccent) }
                }) else null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focusManager.clearFocus() }),
                shape = RoundedCornerShape(AppCornerRadius.card),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary, unfocusedTextColor = TextPrimary,
                    focusedBorderColor = OrangeAccent, unfocusedBorderColor = CardBorderColor,
                    focusedContainerColor = DarkCardBgColor, unfocusedContainerColor = DarkCardBgColor,
                    focusedPlaceholderColor = TextSecondary, unfocusedPlaceholderColor = TextSecondary,
                    cursorColor = OrangeAccent
                )
            )
        }
        if (awaitingContent) {
            item("loading") {
                Box(Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = OrangeAccent)
                }
            }
        } else if (isSearching) {
            item("resultCount") {
                Text("${searchResults.size} results", color = TextSecondary, style = AppTypography.caption)
            }
            if ((searchIndex?.missingContentCount ?: 0) > 0) {
                item("partialIndex") {
                    Column {
                        Text("Some lesson text could not be indexed. Titles are still searchable.", color = TextSecondary, style = AppTypography.caption)
                        TextButton(onClick = { indexRetry++ }) { Text("Retry indexing", color = OrangeAccent) }
                    }
                }
            }
            if (searchResults.isEmpty()) item("empty") {
                Text("No matching topics or lessons.", color = TextSecondary, style = AppTypography.bodyPrimary)
            }
            items(searchResults, key = { it.key }) { result ->
                LearnSearchRow(result, searchAccess, lessonAccessService.enforcementEnabled) {
                    focusManager.clearFocus()
                    if (result.lesson != null) onSearchLessonClick(result.lesson.id)
                    else {
                        onCategoryExpandChange(if (result.topic.category == TopicCategory.DATA_STRUCTURES) "data_structures" else "algorithms")
                        onTopicClick(result.topic.id, result.topic.title)
                    }
                }
            }
        } else {
            item("overview") { CourseProgressOverview(overviewData) }
            item("quickReference") {
                Surface(color = DarkCardBgColor, shape = RoundedCornerShape(AppCornerRadius.card),
                    border = BorderStroke(1.dp, CardBorderColor)) {
                    Row(Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum)
                        .clickable { focusManager.clearFocus(); onOpenQuickReference() }.padding(AppCardPadding.standard),
                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
                        Icon(IconQuickReference, contentDescription = null, tint = OrangeAccent,
                            modifier = Modifier.size(AppIconSize.medium))
                        Column(Modifier.weight(1f)) {
                            Text("Quick Reference", color = TextPrimary, style = AppTypography.cardTitle)
                            Text("Complexities & key concepts", color = TextSecondary, style = AppTypography.caption)
                        }
                        Icon(IconChevronRight, contentDescription = null, tint = OrangeAccent, modifier = Modifier.size(AppIconSize.small))
                    }
                }
            }
            item("gap") { Spacer(modifier = Modifier.height(AppSpacing.extraSmall)) }
            items(categories, key = { it.id }) { category ->
                val isExpanded = category.id == expandedCategoryId
                CourseCategoryCard(
                    category = if (showCommercialLabels) category else category.copy(topics = category.topics.map { it.copy(freeLessonCount = null) }),
                    isExpanded = isExpanded,
                    onToggleExpand = { onCategoryExpandChange(if (isExpanded) null else category.id) },
                    onTopicClick = { topicId, topicTitle ->
                        onCategoryExpandChange(category.id)
                        onTopicClick(topicId, topicTitle)
                    }
                )
            }
        }
    }
}

private val IconQuickReference = buildVectorIcon("QuickReference") {
    moveTo(4f, 3f); lineTo(11f, 3f); lineTo(12f, 5f); lineTo(13f, 3f); lineTo(20f, 3f)
    verticalLineTo(20f); lineTo(13f, 20f); lineTo(12f, 22f); lineTo(11f, 20f); lineTo(4f, 20f); close()
    moveTo(6f, 5f); verticalLineTo(18f); horizontalLineTo(10f); lineTo(11f, 19f); verticalLineTo(7f); lineTo(10f, 5f); close()
    moveTo(14f, 5f); lineTo(13f, 7f); verticalLineTo(19f); lineTo(14f, 18f); horizontalLineTo(18f); verticalLineTo(5f); close()
}

private val IconLearnSearch = buildVectorIcon("Search") {
    moveTo(10f, 3f)
    curveTo(6.13f, 3f, 3f, 6.13f, 3f, 10f)
    curveTo(3f, 13.87f, 6.13f, 17f, 10f, 17f)
    curveTo(11.62f, 17f, 13.11f, 16.45f, 14.3f, 15.53f)
    lineTo(20f, 21.23f); lineTo(21.23f, 20f); lineTo(15.53f, 14.3f)
    curveTo(16.45f, 13.11f, 17f, 11.62f, 17f, 10f)
    curveTo(17f, 6.13f, 13.87f, 3f, 10f, 3f); close()
    moveTo(10f, 5f); curveTo(12.76f, 5f, 15f, 7.24f, 15f, 10f)
    curveTo(15f, 12.76f, 12.76f, 15f, 10f, 15f)
    curveTo(7.24f, 15f, 5f, 12.76f, 5f, 10f)
    curveTo(5f, 7.24f, 7.24f, 5f, 10f, 5f); close()
}

@Composable
private fun LearnSearchRow(result: LearnSearchResult, access: LessonAccessPresentation?, enforcementEnabled: Boolean, onClick: () -> Unit) {
    val lesson = result.lesson
    val indicator = if (lesson == null) null else if (!enforcementEnabled) LessonIndicator.NORMAL
        else lessonIndicator(access?.decisions?.get(lesson.id), access)
    val label = when (indicator) {
        LessonIndicator.LOCKED -> "Premium / Lesson Pass"
        LessonIndicator.LESSON_PASS -> "Lesson Pass active"
        LessonIndicator.UNAVAILABLE -> "Access information unavailable"
        LessonIndicator.NORMAL -> if (access?.enforcementEnabled == true && !access.premium && lesson?.id in FreeLessonCatalog.lessonIds) "Free" else null
        null -> if (!result.topicAvailable) "Coming soon" else null
    }
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, CardBorderColor)
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum)
                .clickable(enabled = lesson != null || result.topicAvailable, onClick = onClick)
                .padding(AppCardPadding.standard),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TopicIcon(topicId = result.topic.id, containerSize = AppIconSize.boxSmall, iconSize = AppIconSize.small,
                isLocked = lesson == null && !result.topicAvailable)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(result.title, color = TextPrimary, style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold))
                Text(if (lesson == null) "Topic · ${if (result.topic.category == TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms"}" else "Lesson · ${result.topic.title}", color = TextSecondary, style = AppTypography.caption)
                if (label != null) Text(label, color = if (indicator == LessonIndicator.LOCKED) OrangeAccent else TextSecondary, style = AppTypography.caption)
            }
            Icon(if (indicator == LessonIndicator.LOCKED || !result.topicAvailable) IconLock else IconChevronRight,
                contentDescription = if (indicator == LessonIndicator.LOCKED) "Restricted lesson" else null,
                tint = OrangeAccent, modifier = Modifier.size(AppIconSize.small))
        }
    }
}

@Composable
private fun LearnHeader(onOpenSettings: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "COURSE CATALOG",
                style = AppTypography.sectionHeader,
                color = OrangeAccent
            )
            Spacer(modifier = Modifier.height(AppSpacing.extraSmall))
            Text(
                text = "What will you",
                style = AppTypography.displayTitle,
                color = TextPrimary
            )
            Text(
                text = "learn today?",
                style = AppTypography.displayTitle,
                color = OrangeAccent
            )
        }

        RootSettingsButton(onOpenSettings)
    }
}

@Composable
private fun CourseProgressOverview(overviewData: LearnOverviewData) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.small)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "${overviewData.totalCompletedTopics} of ${overviewData.totalAvailableTopics} topics complete",
                style = AppTypography.bodySecondary,
                color = TextSecondary
            )
            Text(
                text = "${overviewData.overallPercent}%",
                style = AppTypography.cardTitle,
                color = OrangeAccent
            )
        }

        // Custom Progress Track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF262634))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((overviewData.overallPercent / 100f).coerceIn(0f, 1f))
                    .height(4.dp)
                    .background(OrangeAccent, RoundedCornerShape(2.dp))
            )
        }

        // Status legend
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = AppSpacing.extraSmall),
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.large),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusLegendItem(dotColor = GreenAccent, label = "Completed")
            StatusLegendItem(dotColor = OrangeAccent, label = "In progress")
            StatusLegendItem(dotColor = Color(0xFF6B7280), label = "Not started")
        }

        Spacer(modifier = Modifier.height(AppSpacing.extraSmall))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Color(0xFF1E1E2A))
        )
    }
}

@Composable
private fun StatusLegendItem(dotColor: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(
            text = label,
            style = AppTypography.caption,
            color = TextSecondary
        )
    }
}

@Composable
private fun CourseCategoryCard(
    category: CourseCategory,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onTopicClick: (topicId: String, topicTitle: String) -> Unit
) {
    Surface(
        color = DarkCardBgColor,
        shape = RoundedCornerShape(AppCornerRadius.card),
        border = BorderStroke(1.dp, CardBorderColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AppCardPadding.standard)
        ) {
            // Header row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = AppTouchTarget.minimum)
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium),
                    modifier = Modifier.weight(1f)
                ) {
                    // Left Accent Line
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(24.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(BlueAccent)
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = category.title,
                            style = AppTypography.cardTitle,
                            color = BlueAccent,
                            letterSpacing = 0.5.sp
                        )
                        Text(
                            text = category.topicsCountText,
                            style = AppTypography.caption,
                            color = TextSecondary
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AppSpacing.small)
                ) {
                    Text(
                        text = category.percentageProgressText,
                        style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.SemiBold),
                        color = GreenAccent
                    )

                    // Expand/Collapse Chevron
                    Icon(
                        imageVector = if (isExpanded) IconChevronUp else IconChevronDown,
                        contentDescription = if (isExpanded) "Collapse" else "Expand",
                        tint = BlueAccent,
                        modifier = Modifier.size(AppIconSize.small)
                    )
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(AppSpacing.medium))

                // Progress bar inside expanded card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFF262634))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(category.progressFloat)
                            .height(4.dp)
                            .background(category.progressColor, RoundedCornerShape(2.dp))
                    )
                }

                Spacer(modifier = Modifier.height(AppSpacing.small))

                // Status counts row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = category.completedText,
                        style = AppTypography.caption.copy(fontWeight = FontWeight.Medium),
                        color = GreenAccent
                    )
                    Text(
                        text = category.inProgressText,
                        style = AppTypography.caption.copy(fontWeight = FontWeight.Medium),
                        color = OrangeAccent
                    )
                }

                Spacer(modifier = Modifier.height(AppSpacing.medium))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(Color(0xFF232330))
                )

                // Topic Items
                category.topics.forEachIndexed { index, topic ->
                    TopicItemRow(
                        topic = topic,
                        onClick = {
                            if (!topic.isLocked) {
                                onTopicClick(topic.topicId, topic.title)
                            }
                        }
                    )
                    if (index < category.topics.size - 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0xFF1E1E28))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopicItemRow(
    topic: LearnTopicItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = AppTouchTarget.minimum)
            .clickable(enabled = !topic.isLocked, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AppSpacing.small),
            modifier = Modifier.weight(1f)
        ) {
            // Topic Vector Icon
            TopicIcon(
                topicId = topic.topicId,
                containerSize = AppIconSize.boxSmall,
                iconSize = AppIconSize.small,
                isLocked = topic.isLocked
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = topic.title,
                    color = if (topic.isLocked) Color(0xFF9CA3AF) else TextPrimary,
                    style = AppTypography.bodyPrimary.copy(fontWeight = FontWeight.Bold)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TopicStatusIcon(status = topic.status)
                    TopicLevelBadge(level = topic.level)
                    Text(
                        text = topic.lessonProgressText,
                        color = TextSecondary,
                        style = AppTypography.caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                topic.freeLessonCount?.let { freeCount ->
                    Text("$freeCount permanently free lessons", color = TextSecondary, style = AppTypography.caption)
                }
            }
        }

        // Action Icon (Chevron Arrow or Lock)
        if (topic.isLocked) {
            Box(
                modifier = Modifier
                    .padding(start = AppSpacing.small)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1E1E28)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = IconLock,
                    contentDescription = "Locked",
                    tint = TextSecondary,
                    modifier = Modifier.size(13.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .padding(start = AppSpacing.small)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF2A1C12)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = IconChevronRight,
                    contentDescription = null,
                    tint = OrangeAccent,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun TopicStatusIcon(status: TopicStatus) {
    when (status) {
        TopicStatus.COMPLETED -> {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF064E3B))
                    .border(1.dp, GreenAccent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = IconCheck,
                    contentDescription = "Completed",
                    tint = GreenAccent,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        TopicStatus.IN_PROGRESS -> {
            val pulseTransition = rememberInfiniteTransition()
            val dotAlpha by pulseTransition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                )
            )

            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, OrangeAccent, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(OrangeAccent)
                        .graphicsLayer { alpha = dotAlpha }
                )
            }
        }
        TopicStatus.NOT_STARTED -> {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .border(1.5.dp, Color(0xFF374151), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF374151))
                )
            }
        }
    }
}

@Composable
private fun TopicLevelBadge(level: TopicLevel) {
    val (bgColor, textColor, label) = when (level) {
        TopicLevel.FOUNDATION -> Triple(Color(0xFF13233A), BlueAccent, "FOUNDATION")
        TopicLevel.INTERMEDIATE -> Triple(Color(0xFF3B1C08), Color(0xFFF97316), "INTERMEDIATE")
        TopicLevel.ADVANCED -> Triple(Color(0xFF2E103E), PurpleAccent, "ADVANCED")
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bgColor)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(
            text = label,
            color = textColor,
            style = AppTypography.badge.copy(fontSize = 9.sp, letterSpacing = 0.5.sp)
        )
    }
}

private fun getEstimatedLessonsText(topicId: String): String = when (topicId) {
    "introduction_ds", "introduction_algo" -> "3 lessons"
    "brute_force" -> "4 lessons"
    "stack", "queues", "heap", "iteration_recursion", "greedy", "branch_bound" -> "5 lessons"
    "hash_tables", "divide_conquer", "backtracking" -> "6 lessons"
    "linked_list" -> "7 lessons"
    "trees", "graphs", "dynamic_programming" -> "8 lessons"
    else -> "5 lessons"
}
