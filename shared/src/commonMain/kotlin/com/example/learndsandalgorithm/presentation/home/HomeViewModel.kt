package com.example.learndsandalgorithm.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.learndsandalgorithm.data.mock.mockActivities
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonAccessDecision
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.MockProgressRepository
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.presentation.access.accessRefreshDelay
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.domain.model.Lesson
import com.example.learndsandalgorithm.domain.model.LessonAccess
import com.example.learndsandalgorithm.domain.model.FreeLessonCatalog
import com.example.learndsandalgorithm.domain.model.GeneralQuestionAccessCatalog
import com.example.learndsandalgorithm.domain.model.Question
import com.example.learndsandalgorithm.domain.model.Topic
import com.example.learndsandalgorithm.domain.model.Progress
import com.example.learndsandalgorithm.domain.model.TopicCategory
import com.example.learndsandalgorithm.domain.model.UserStats
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.domain.usecase.GetProgress
import com.example.learndsandalgorithm.domain.usecase.GetTopics
import com.example.learndsandalgorithm.domain.usecase.GetUserStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun homeRefreshDelay(state: HomeUiState, now: Long?): Long {
    val evaluated = state.accessEvaluatedAtMillis ?: return 60_000L
    val elapsed = ((now ?: evaluated) - evaluated).coerceAtLeast(0L)
    return (state.accessRefreshDelayMillis - elapsed).coerceAtLeast(1L).coerceAtMost(60_000L)
}

internal suspend fun scheduleHomeRefresh(state: HomeUiState, now: Long?,
    wait: suspend (Long) -> Unit = { delay(it) }, refresh: () -> Unit) {
    wait(homeRefreshDelay(state, now))
    refresh()
}

internal fun recommendedPracticeInfo(topic: Topic, questions: List<Question>): RecommendedPracticeInfo =
    RecommendedPracticeInfo(topic.id, "${topic.title} Quiz", questions.size,
        "${questions.size} questions to reinforce your ${topic.title.lowercase()} skills.")

internal fun permanentlyFreeGeneralQuestions(topicId: String, lessons: List<Lesson>, questions: List<Question>): List<Question> {
    val freeIds = lessons.filter { it.topicId == topicId && it.id in FreeLessonCatalog.lessonIds }.map { it.id }.toSet()
    return questions.filter { question ->
        question.topicId == topicId && question.lessonId == null &&
            GeneralQuestionAccessCatalog.requirements[question.id]?.any { group ->
                group.isNotEmpty() && group.all { it in freeIds }
            } == true
    }.distinctBy { it.id }
}

internal fun canonicalCompletedCount(lessons: List<Lesson>, completedIds: Set<String>): Int =
    lessons.count { it.id in completedIds }

internal fun readStudyStreak(repository: ProgressRepository): Int? = try {
    repository.currentStudyStreak()
} catch (e: CancellationException) { throw e } catch (_: Exception) { null }

internal fun educationalStats(repository: ProgressRepository, lessons: List<Lesson>, completedIds: Set<String>, totalXp: Int): UserStats =
    UserStats(streakDays = readStudyStreak(repository), totalXp = totalXp,
        completedLessons = canonicalCompletedCount(lessons, completedIds))

internal suspend fun loadEducationalStats(repository: ProgressRepository, content: ContentRepository): UserStats {
    repository.recoverPendingStudy()
    val completed = repository.getCompletedLessonIds()
    val xp = repository.getTotalXp()
    val lessons = content.getTopics().flatMap { content.getLessonsByTopic(it.id) }
    return educationalStats(repository, lessons, completed, xp)
}

internal fun curriculumProgressPercent(lessons: List<Lesson>, completedIds: Set<String>): Int =
    if (lessons.isEmpty()) 0 else (lessons.count { it.id in completedIds } * 100 / lessons.size).coerceIn(0, 100)

internal fun shouldShowPremiumPromotion(verifiedPremium: Boolean?): Boolean = verifiedPremium == false

internal fun selectContinueLearning(
    topics: List<Topic>, lessons: List<Lesson>, completed: Set<String>, access: Map<String, LessonAccessDecision>?,
    restrictionConfirmed: Boolean = true
): ContinueLearningInfo? {
    val incomplete = lessons.filter { it.id !in completed }
    val available = incomplete.firstOrNull { access == null || access[it.id]?.allowed == true }
    val completedTarget = topics.firstOrNull()?.let { topic -> lessons.lastOrNull { it.topicId == topic.id } }
    val target = available ?: incomplete.firstOrNull()?.takeIf { restrictionConfirmed } ?:
        completedTarget?.takeIf { incomplete.isEmpty() } ?: return null
    val topic = topics.firstOrNull { it.id == target.topicId } ?: return null
    val inTopic = lessons.filter { it.topicId == topic.id }
    val complete = incomplete.isEmpty()
    val locked = available == null && !complete
    val progress = if (inTopic.isEmpty()) 0f else inTopic.count { it.id in completed }.toFloat() / inTopic.size
    return ContinueLearningInfo(
        topicId = topic.id,
        topicTitle = if (complete) "Curriculum Complete! \uD83C\uDF89" else topic.title,
        lessonId = target.id,
        lessonTitle = if (complete) "All Available Lessons Complete" else target.title,
        lessonOrder = target.order,
        totalTopicLessons = inTopic.size,
        categoryName = if (complete) "Curriculum" else if (topic.category == TopicCategory.DATA_STRUCTURES) "Data Structures" else "Algorithms",
        topicProgressFloat = if (complete) 1f else progress,
        isAllComplete = complete,
        requiresUnlock = locked
    )
}

class HomeViewModel(
    private val contentRepository: ContentRepository,
    private val progressRepository: ProgressRepository,
    private val quizAvailability: QuizAvailability? = null,
    private val lessonAccessService: LessonAccessService? = null,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main
) : ViewModel() {

    @Suppress("UNUSED_PARAMETER")
    constructor(
        getTopics: GetTopics,
        getProgress: GetProgress,
        getUserStats: GetUserStats
    ) : this(
        contentRepository = ContentRepositoryImpl(),
        progressRepository = MockProgressRepository()
    )

    private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    private var loadJob: Job? = null

    init {
        loadHomeData()
    }

    /** Called by the application owner when its retained dependencies are permanently cleared. */
    internal fun cancelHomeLoad() {
        loadJob?.cancel()
        loadJob = null
        _uiState.update { it.copy(isRefreshing = false) }
    }

    internal fun dispose() {
        cancelHomeLoad()
        viewModelScope.cancel()
    }

    fun accessTimeMillis(): Long? = lessonAccessService?.currentTimeMillis()

    fun loadHomeData(refresh: Boolean = false) {
        loadJob?.cancel()
        _uiState.update { if (refresh) it.copy(isRefreshing = true) else it.copy(isLoading = true, isRefreshing = false) }
        loadJob = viewModelScope.launch(mainDispatcher) {
            try {
                progressRepository.recoverPendingStudy()
                val completedIds = progressRepository.getCompletedLessonIds()
                val totalXp = progressRepository.getTotalXp()

                val allTopics = contentRepository.getTopics()
                val lessonsByTopic = allTopics.associate { topic ->
                    topic.id to contentRepository.getLessonsByTopic(topic.id)
                }
                val availableTopics = allTopics.filter { topic ->
                    lessonsByTopic[topic.id].orEmpty().isNotEmpty()
                }

                val allLessons = availableTopics.flatMap { lessonsByTopic[it.id].orEmpty() }
                val overallPercent = curriculumProgressPercent(allLessons, completedIds)

                // Data Structures vs Algorithms category calculations
                val dsTopics = availableTopics.filter { it.category == TopicCategory.DATA_STRUCTURES }
                val dsLessons = dsTopics.flatMap { lessonsByTopic[it.id].orEmpty() }
                val dsCompletedCount = dsLessons.count { it.id in completedIds }
                val dsTotalCount = dsLessons.size
                val dsPercent = if (dsTotalCount > 0) ((dsCompletedCount.toFloat() / dsTotalCount) * 100).toInt().coerceIn(0, 100) else 0

                val algoTopics = availableTopics.filter { it.category == TopicCategory.ALGORITHMS }
                val algoLessons = algoTopics.flatMap { lessonsByTopic[it.id].orEmpty() }
                val algoCompletedCount = algoLessons.count { it.id in completedIds }
                val algoTotalCount = algoLessons.size
                val algoPercent = if (algoTotalCount > 0) ((algoCompletedCount.toFloat() / algoTotalCount) * 100).toInt().coerceIn(0, 100) else 0

                // Full curriculum remains the progress denominator, including locked lessons.
                val accessPresentation = try { lessonAccessService?.presentation() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { null }
                val fallbackDecisions = lessonAccessService?.let { service ->
                    allLessons.associate { lesson ->
                        val free = lesson.id in FreeLessonCatalog.lessonIds
                        lesson.id to LessonAccessDecision(lesson, if (free) LessonAccess.FREE else LessonAccess.LOCKED,
                            free || !service.enforcementEnabled)
                    }
                }
                val activeContinueInfo = selectContinueLearning(availableTopics, allLessons, completedIds,
                    accessPresentation?.decisions ?: fallbackDecisions,
                    lessonAccessService == null || accessPresentation?.let {
                        it.premiumVerificationAvailable && it.storageAvailable
                    } == true)

                // Recommended Practice Selection
                suspend fun fallbackQuestionPools(): Map<String, List<Question>> = availableTopics.associate { topic ->
                    val questions = contentRepository.getQuestionsByTopic(topic.id)
                    val enforced = quizAvailability?.enforcementEnabled == true || lessonAccessService?.enforcementEnabled == true
                    val eligible = if (enforced) permanentlyFreeGeneralQuestions(topic.id, allLessons, questions)
                        else questions.filter { it.topicId == topic.id && it.lessonId == null }.distinctBy { it.id }
                    topic.id to eligible
                }
                val questionPools = try {
                    if (quizAvailability != null &&
                        (quizAvailability.enforcementEnabled || lessonAccessService?.enforcementEnabled != true))
                        quizAvailability.generalQuestions(availableTopics)
                    else fallbackQuestionPools()
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    // Missing commercial information cannot grant restricted question access.
                    try { fallbackQuestionPools() }
                    catch (fallback: CancellationException) { throw fallback }
                    catch (fallback: Exception) { emptyMap() }
                }
                val quizTopics = availableTopics.filter { !questionPools[it.id].isNullOrEmpty() }
                val targetTopic = quizTopics.firstOrNull { topic ->
                    val topicLessons = lessonsByTopic[topic.id].orEmpty()
                    topicLessons.any { it.id !in completedIds }
                } ?: quizTopics.firstOrNull()
                val activeRecommendedInfo = targetTopic?.let { topic ->
                    recommendedPracticeInfo(topic, questionPools[topic.id].orEmpty())
                }

                // Recent Topics Progress (topics with at least 1 completed lesson)
                val recentTopicsMap = mutableMapOf<String, Int>()
                for (topic in availableTopics) {
                    val topicLessons = lessonsByTopic[topic.id].orEmpty()
                    val completedInTopic = topicLessons.count { it.id in completedIds }
                    if (completedInTopic > 0) {
                        val percent = ((completedInTopic.toFloat() / topicLessons.size) * 100).toInt()
                        recentTopicsMap[topic.id] = percent
                    }
                }

                val stats = educationalStats(progressRepository, allLessons, completedIds, totalXp)

                val progress = Progress(
                    overallProgress = overallPercent,
                    dataStructuresProgress = dsPercent,
                    algorithmsProgress = algoPercent,
                    quizScore = 0
                )

                currentCoroutineContext().ensureActive()
                _uiState.update {
                    it.copy(
                        userStats = stats,
                        statisticsAvailable = true,
                        progress = progress,
                        topics = availableTopics,
                        continueLearning = activeContinueInfo,
                        dsCompletedLessons = dsCompletedCount,
                        dsTotalLessons = dsTotalCount,
                        dsProgressPercent = dsPercent,
                        algoCompletedLessons = algoCompletedCount,
                        algoTotalLessons = algoTotalCount,
                        algoProgressPercent = algoPercent,
                        recentTopicsProgress = recentTopicsMap,
                        activities = mockActivities,
                        recommendedPractice = activeRecommendedInfo,
                        activePasses = accessPresentation?.passes.orEmpty(),
                        pendingUnlocks = accessPresentation?.pending.orEmpty(),
                        verifiedPremium = accessPresentation?.takeIf { it.premiumVerificationAvailable }?.premium,
                        commercialAccessEnforced = accessPresentation?.enforcementEnabled ?: false,
                        accessInformationAvailable = accessPresentation?.let { it.storageAvailable && it.premiumVerificationAvailable } ?: false,
                        accessEvaluatedAtMillis = accessPresentation?.evaluatedAtMillis,
                        accessRefreshDelayMillis = accessPresentation?.let { accessRefreshDelay(it) } ?: 60_000L,
                        accessRefreshRevision = it.accessRefreshRevision + 1,
                        isLoading = false,
                        isRefreshing = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                _uiState.update { it.copy(isLoading = false, isRefreshing = false, statisticsAvailable = false, recommendedPractice = null, continueLearning = null,
                    activePasses = emptyList(), pendingUnlocks = emptyList(), verifiedPremium = null,
                    accessInformationAvailable = false, accessEvaluatedAtMillis = null,
                    accessRefreshDelayMillis = 60_000L, accessRefreshRevision = it.accessRefreshRevision + 1) }
            }
        }
    }
}
