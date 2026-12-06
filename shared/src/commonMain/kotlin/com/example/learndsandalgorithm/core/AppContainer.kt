package com.example.learndsandalgorithm.core

import com.example.learndsandalgorithm.data.repository.LessonAccessService
import com.example.learndsandalgorithm.core.advertising.AdvertisingFoundation
import com.example.learndsandalgorithm.presentation.practice.QuizAvailability
import com.example.learndsandalgorithm.data.repository.QuestionAccessResolver
import com.example.learndsandalgorithm.data.repository.MonetizationRepository
import com.example.learndsandalgorithm.data.repository.MonetizationStorage
import com.example.learndsandalgorithm.data.repository.MonetizationClock
import com.example.learndsandalgorithm.data.repository.SystemMonetizationClock
import com.example.learndsandalgorithm.domain.model.PremiumEntitlementProvider
import com.example.learndsandalgorithm.data.repository.ContentRepositoryImpl
import com.example.learndsandalgorithm.data.repository.MockLessonRepository
import com.example.learndsandalgorithm.data.repository.MockTopicRepository
import com.example.learndsandalgorithm.data.repository.MockUserRepository
import com.example.learndsandalgorithm.data.repository.ProgressRepository
import com.example.learndsandalgorithm.data.repository.SettingsProgressRepository
import com.example.learndsandalgorithm.data.repository.PlaybackPreferencesRepository
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import com.example.learndsandalgorithm.domain.usecase.GetLesson
import com.example.learndsandalgorithm.domain.usecase.GetLessons
import com.example.learndsandalgorithm.domain.usecase.GetLessonsByTopic
import com.example.learndsandalgorithm.domain.usecase.GetProgress
import com.example.learndsandalgorithm.domain.usecase.GetTopic
import com.example.learndsandalgorithm.domain.usecase.GetTopics
import com.example.learndsandalgorithm.domain.usecase.GetUserStats

class AppContainer(private val monetizationStorage: MonetizationStorage, private val enforceQuestionAccess: Boolean = false,
    private val monetizationClock: MonetizationClock = SystemMonetizationClock,
    private val premiumProvider: PremiumEntitlementProvider = PremiumEntitlementProvider { false },
    private val progressOverride: ProgressRepository? = null,
    private val playbackOverride: PlaybackPreferencesRepository? = null,
    advertisingOverride: AdvertisingFoundation? = null) {
    val advertising = advertisingOverride ?: AdvertisingFoundation()
    // Repositories
    val topicRepository by lazy { MockTopicRepository() }
    val lessonRepository by lazy { MockLessonRepository() }
    val progressRepository: ProgressRepository by lazy { progressOverride ?: SettingsProgressRepository() }
    val playbackPreferences by lazy { playbackOverride ?: PlaybackPreferencesRepository() }
    val userRepository by lazy { MockUserRepository() }
    val contentRepository: ContentRepository by lazy { ContentRepositoryImpl() }

    val monetizationRepository by lazy { MonetizationRepository(contentRepository, monetizationStorage, monetizationClock, premiumProvider) }

    val questionAccessResolver by lazy { QuestionAccessResolver(contentRepository, monetizationRepository) }

    val quizAvailability by lazy { QuizAvailability(contentRepository, questionAccessResolver, enforceQuestionAccess) }

    val lessonAccessService by lazy { LessonAccessService(contentRepository, monetizationRepository, enforceQuestionAccess) }

    // Use Cases
    val getTopics by lazy { GetTopics(topicRepository) }
    val getTopic by lazy { GetTopic(topicRepository) }
    val getLessons by lazy { GetLessons(lessonRepository) }
    val getLessonsByTopic by lazy { GetLessonsByTopic(lessonRepository) }
    val getLesson by lazy { GetLesson(lessonRepository) }
    val getProgress by lazy { GetProgress(progressRepository) }
    val getUserStats by lazy { GetUserStats(userRepository) }
}
