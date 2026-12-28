package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenuItem

import com.example.learndsandalgorithm.presentation.theme.AppOverlayMenu

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.learndsandalgorithm.data.repository.LessonAccessPresentation
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.presentation.access.LessonIndicator
import com.example.learndsandalgorithm.presentation.access.accessRefreshDelay
import com.example.learndsandalgorithm.presentation.access.lessonIndicator
import com.example.learndsandalgorithm.presentation.components.TopicIcon
import com.example.learndsandalgorithm.presentation.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val RefBackground = Color(0xFF111115)
private val RefCard = Color(0xFF181820)
private val RefBorder = Color(0xFF262634)
private val RefAccent = Color(0xFFFA6E13)
private val RefSecondary = Color(0xFF9CA3AF)
private val RefBlue = Color(0xFF38BDF8)
private val RefPurple = Color(0xFF9E66FF)

@Composable
internal fun QuickReferenceScreen(
    contentRepository: ContentRepository,
    lessonAccessService: LessonAccessService,
    topicId: String?,
    onTopic: (String) -> Unit,
    onBack: () -> Unit,
    onLesson: (String) -> Unit,
    pendingLesson: Boolean
) {
    var catalog by remember(contentRepository) { mutableStateOf<List<QuickReferenceTopic>>(emptyList()) }
    var access by remember(lessonAccessService) { mutableStateOf<LessonAccessPresentation?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableStateOf(0) }
    val listState = rememberLazyListState()
    var selectorOpen by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by remember(lifecycle) { lifecycle.currentStateFlow }.collectAsState()
    LaunchedEffect(contentRepository, retry) {
        loading = true
        failed = false
        try {
            val topics = contentRepository.getTopics()
            val lessons = topics.flatMap { contentRepository.getLessonsByTopic(it.id) }
            catalog = quickReferenceCatalog(topics, lessons)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = true }
        finally { loading = false }
    }
    LaunchedEffect(lessonAccessService, lifecycleState) {
        if (!lessonAccessService.enforcementEnabled || !lifecycleState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
        while (true) {
            val wait = try {
                val fresh = lessonAccessService.presentation()
                access = fresh
                accessRefreshDelay(fresh, lessonAccessService.currentTimeMillis())
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { access = null; 60_000L }
            delay(wait)
        }
    }
    val selected = catalog.firstOrNull { it.topic.id == topicId }
    Column(Modifier.fillMaxSize().background(RefBackground).padding(horizontal = AppSpacing.large)) {
        Row(Modifier.fillMaxWidth().padding(vertical = AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack, modifier = Modifier.heightIn(min = AppTouchTarget.minimum)) {
                Text("‹ Back", style = AppTypography.bodyPrimary, color = RefAccent)
            }
            Spacer(Modifier.width(AppSpacing.small))
            Text("Quick Reference", style = AppTypography.headerTitle, color = Color.White, modifier = Modifier.weight(1f))
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = RefAccent) }
            failed -> Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
                Text("Reference catalog unavailable.", color = RefSecondary, style = AppTypography.bodyPrimary)
                TextButton(onClick = { retry++ }) { Text("Retry", color = RefAccent) }
            }
            catalog.isEmpty() -> Text("No references available.", color = RefSecondary, style = AppTypography.bodyPrimary)
            topicId != null && selected == null -> Text("This topic is unavailable. Go back to choose another topic.", color = RefSecondary, style = AppTypography.bodyPrimary)
            else -> LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = AppSpacing.large),
                verticalArrangement = Arrangement.spacedBy(AppSpacing.medium)
            ) {
                if (selected == null) {
                    item("intro") { Text("Choose a topic to review its key concepts.", color = RefSecondary, style = AppTypography.bodyPrimary) }
                    TopicCategory.entries.forEach { category ->
                        val group = catalog.filter { it.topic.category == category }
                        if (group.isNotEmpty()) {
                            item("group:${category.name}") { Text(referenceCategoryName(category).uppercase(), color = referenceCategoryColor(category), style = AppTypography.sectionHeader) }
                            items(group, key = { it.topic.id }) { row ->
                                Surface(color = RefCard, shape = RoundedCornerShape(AppCornerRadius.card), border = BorderStroke(1.dp, RefBorder)) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum).clickable { onTopic(row.topic.id) }.padding(AppCardPadding.standard),
                                        horizontalArrangement = Arrangement.spacedBy(AppSpacing.small), verticalAlignment = Alignment.CenterVertically) {
                                        TopicIcon(topicId = row.topic.id, containerSize = AppIconSize.boxSmall, iconSize = AppIconSize.small, isLocked = false)
                                        Column(Modifier.weight(1f)) {
                                            Text(row.topic.title, color = Color.White, style = AppTypography.cardTitle)
                                            Text("${row.entries.size} reference entries", color = RefSecondary, style = AppTypography.caption)
                                        }
                                        Text("›", color = RefAccent, style = AppTypography.sectionTitle)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    item("selection") {
                        Box(Modifier.fillMaxWidth()) {
                            Surface(color = RefCard, shape = RoundedCornerShape(AppCornerRadius.card), border = BorderStroke(1.dp, RefBorder)) {
                                Row(Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum).clickable { selectorOpen = true }.padding(AppCardPadding.standard), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${selected.topic.title} · ${referenceCategoryName(selected.topic.category)}", color = Color.White, style = AppTypography.bodyPrimary, modifier = Modifier.weight(1f))
                                    Text("⌄", color = RefAccent, style = AppTypography.sectionTitle)
                                }
                            }
                            AppOverlayMenu(expanded = selectorOpen, onDismissRequest = { selectorOpen = false }) {
                                TopicCategory.entries.forEach { category ->
                                    Text(referenceCategoryName(category), style = AppTypography.sectionHeader, modifier = Modifier.padding(AppSpacing.small), color = referenceCategoryColor(category))
                                    catalog.filter { it.topic.category == category }.forEach { row ->
                                        AppOverlayMenuItem(isSelected = row.topic.id == topicId, text = { Text(row.topic.title) }, onClick = { selectorOpen = false; if (row.topic.id != topicId) onTopic(row.topic.id) })
                                    }
                                }
                            }
                        }
                    }
                    item("title") {
                        Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
                            Text(referenceCategoryName(selected.topic.category).uppercase(), color = referenceCategoryColor(selected.topic.category), style = AppTypography.sectionHeader)
                            Text(selected.topic.title, color = Color.White, style = AppTypography.displayTitle)
                            Text("Key concepts & complexity · auxiliary space excludes output unless stated", color = RefSecondary, style = AppTypography.caption)
                        }
                    }
                    items(selected.entries, key = { "${it.lessonId}:${it.title}" }) { entry ->
                        val indicator = if (!lessonAccessService.enforcementEnabled) LessonIndicator.NORMAL else lessonIndicator(access?.decisions?.get(entry.lessonId), access)
                        ReferenceCard(entry, indicator, pendingLesson) { onLesson(entry.lessonId) }
                    }
                }
            }
        }
    }
}

private fun referenceCategoryName(category: TopicCategory): String = if (category == TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms"
private fun referenceCategoryColor(category: TopicCategory): Color = if (category == TopicCategory.DATA_STRUCTURES) RefBlue else RefPurple

@Composable
private fun ReferenceCard(entry: QuickReferenceEntry, indicator: LessonIndicator, pending: Boolean, onLesson: () -> Unit) {
    Surface(color = RefCard, shape = RoundedCornerShape(AppCornerRadius.card), border = BorderStroke(1.dp, RefBorder)) {
        Column(Modifier.fillMaxWidth().padding(AppCardPadding.standard), verticalArrangement = Arrangement.spacedBy(AppSpacing.small)) {
            Text(entry.title, style = AppTypography.cardTitle, color = Color.White)
            // Keep short metrics side by side; long expressions and enlarged fonts can wrap naturally.
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                if (entry.time != null && entry.space != null && maxWidth >= 260.dp && fontScale <= 1.15f &&
                    entry.time.length <= 14 && entry.space.length <= 14) {
                    Row(horizontalArrangement = Arrangement.spacedBy(AppSpacing.medium)) {
                        ReferenceMetric("Time", entry.time, RefAccent, Modifier.weight(1f))
                        ReferenceMetric("Auxiliary space", entry.space, RefBlue, Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
                        entry.time?.let { ReferenceMetric("Time", it, RefAccent) }
                        entry.space?.let { ReferenceMetric("Auxiliary space", it, RefBlue) }
                    }
                }
            }
            Text(entry.condition, color = Color.White, style = AppTypography.bodySecondary)
            val label = when (indicator) {
                LessonIndicator.LOCKED -> "View lesson · Premium / Lesson Pass"
                LessonIndicator.LESSON_PASS -> "View lesson · Lesson Pass active"
                LessonIndicator.UNAVAILABLE -> "View lesson · Access check required"
                LessonIndicator.NORMAL -> "View lesson"
            }
            TextButton(onClick = onLesson, enabled = !pending, modifier = Modifier.fillMaxWidth().heightIn(min = AppTouchTarget.minimum)) {
                Text(label, color = if (pending) RefSecondary else RefAccent, style = AppTypography.bodyPrimary, modifier = Modifier.weight(1f))
                Text("›", color = if (pending) RefSecondary else RefAccent)
            }
        }
    }
}

@Composable
private fun ReferenceMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AppSpacing.extraSmall)) {
        Text(label, color = RefSecondary, style = AppTypography.caption)
        Text(value, color = color, style = AppTypography.sectionTitle)
    }
}
