package com.example.learndsandalgorithm.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.learndsandalgorithm.data.mock.mockActivities
import com.example.learndsandalgorithm.data.mock.mockUserStats
import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.data.repository.LessonAccessDecision
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.MockProgressRepository
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.domain.model.Lesson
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel

internal fun recommendedPracticeInfo(topic: Topic, questions: List<Question>): RecommendedPracticeInfo =
    RecommendedPracticeInfo(topic.id, "${topic.title} Quiz", questions.size,
        "${questions.size} questions to reinforce your ${topic.title.lowercase()} skills.")

internal fun selectContinueLearning(
    topics: List<Topic>, lessons: List<Lesson>, completed: Set<String>, access: Map<String, LessonAccessDecision>?
): ContinueLearningInfo? {
    val incomplete = lessons.filter { it.id !in completed }
    val available = incomplete.firstOrNull { access == null || access[it.id]?.allowed == true }
    val completedTarget = topics.firstOrNull()?.let { topic -> lessons.lastOrNull { it.topicId == topic.id } }
    val target = available ?: incomplete.firstOrNull() ?: completedTarget ?: return null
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
    private val lessonAccessService: LessonAccessService? = null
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
    internal fun dispose() {
        loadJob?.cancel()
        loadJob = null
        viewModelScope.cancel()
    }

    fun loadHomeData() {
        loadJob?.cancel()
        _uiState.update { it.copy(isLoading = true) }
        loadJob = viewModelScope.launch {
            try {
                val completedIds = progressRepository.getCompletedLessonIds()
                val totalXp = progressRepository.getTotalXp()
                val completedCount = completedIds.size

                val allTopics = contentRepository.getTopics()
                val availableTopics = allTopics.filter { topic ->
                    contentRepository.getLessonsByTopic(topic.id).isNotEmpty()
                }

                val allLessons = availableTopics.flatMap { contentRepository.getLessonsByTopic(it.id) }
                val totalAvailableLessons = allLessons.size

                val overallPercent = if (totalAvailableLessons > 0) {
                    ((completedCount.toFloat() / totalAvailableLessons) * 100).toInt().coerceIn(0, 100)
                } else {
                    0
                }

                // Data Structures vs Algorithms category calculations
                val dsTopics = availableTopics.filter { it.category == TopicCategory.DATA_STRUCTURES }
                val dsLessons = dsTopics.flatMap { contentRepository.getLessonsByTopic(it.id) }
                val dsCompletedCount = dsLessons.count { it.id in completedIds }
                val dsTotalCount = dsLessons.size
                val dsPercent = if (dsTotalCount > 0) ((dsCompletedCount.toFloat() / dsTotalCount) * 100).toInt().coerceIn(0, 100) else 0

                val algoTopics = availableTopics.filter { it.category == TopicCategory.ALGORITHMS }
                val algoLessons = algoTopics.flatMap { contentRepository.getLessonsByTopic(it.id) }
                val algoCompletedCount = algoLessons.count { it.id in completedIds }
                val algoTotalCount = algoLessons.size
                val algoPercent = if (algoTotalCount > 0) ((algoCompletedCount.toFloat() / algoTotalCount) * 100).toInt().coerceIn(0, 100) else 0

                // Full curriculum remains the progress denominator, including locked lessons.
                val lessonDecisions = lessonAccessService?.decisions()
                val activeContinueInfo = selectContinueLearning(availableTopics, allLessons, completedIds, lessonDecisions)

                // Recommended Practice Selection
                val questionPools = quizAvailability?.generalQuestions(availableTopics)
                    ?: availableTopics.associate { it.id to contentRepository.getQuestionsByTopic(it.id).filter { q -> q.lessonId == null } }
                val quizTopics = availableTopics.filter { !questionPools[it.id].isNullOrEmpty() }
                val targetTopic = quizTopics.firstOrNull { topic ->
                    val topicLessons = contentRepository.getLessonsByTopic(topic.id)
                    topicLessons.any { it.id !in completedIds }
                } ?: quizTopics.firstOrNull()
                val activeRecommendedInfo = targetTopic?.let { topic ->
                    recommendedPracticeInfo(topic, questionPools[topic.id].orEmpty())
                }

                // Recent Topics Progress (topics with at least 1 completed lesson)
                val recentTopicsMap = mutableMapOf<String, Int>()
                for (topic in availableTopics) {
                    val topicLessons = contentRepository.getLessonsByTopic(topic.id)
                    val completedInTopic = topicLessons.count { it.id in completedIds }
                    if (completedInTopic > 0) {
                        val percent = ((completedInTopic.toFloat() / topicLessons.size) * 100).toInt()
                        recentTopicsMap[topic.id] = percent
                    }
                }

                val stats = UserStats(
                    streakDays = mockUserStats.streakDays,
                    totalXp = totalXp,
                    completedLessons = completedCount
                )

                val progress = Progress(
                    overallProgress = overallPercent,
                    dataStructuresProgress = dsPercent,
                    algorithmsProgress = algoPercent,
                    quizScore = 0
                )

                _uiState.update {
                    it.copy(
                        userStats = stats,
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
                        isLoading = false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, recommendedPractice = null, continueLearning = null) }
            }
        }
    }
}
