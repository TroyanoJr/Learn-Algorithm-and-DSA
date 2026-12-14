package com.example.learndsandalgorithm

import com.example.learndsandalgorithm.core.advertising.*
import com.example.learndsandalgorithm.data.repository.QuestionAccessResolver
import com.example.learndsandalgorithm.domain.model.*
import com.example.learndsandalgorithm.domain.repository.ContentRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DebugPracticeEvidenceVerifierTest {
    @Test fun accessChangesRevokeExactPracticeAuthorizationAndNewPassIsRecognized() = runBlocking {
        val topic = Topic("arrays", "Arrays", TopicCategory.DATA_STRUCTURES, TopicLevel.FOUNDATION, 1)
        val lessons = (1..5).map { Lesson("lesson_arrays_$it", "arrays", "Lesson $it", it, 10, "") }
        val questions = (1..8).map {
            Question("q-$it", "arrays", "Question $it", listOf("A", "B"), 0, "Explanation",
                QuestionDifficulty.EASY, lessonId = "lesson_arrays_4")
        }
        val content = object : ContentRepository {
            override suspend fun getTopics() = listOf(topic)
            override suspend fun getLessonsByTopic(topicId: String) = lessons.filter { it.topicId == topicId }
            override suspend fun getLessonById(id: String) = lessons.firstOrNull { it.id == id }
            override suspend fun getLessonContent(lesson: Lesson) = ""
            override suspend fun getQuestionsByTopic(topicId: String) = questions.filter { it.topicId == topicId }
            override suspend fun getQuestionsByLessonId(lessonId: String) = questions.filter { it.lessonId == lessonId }
        }
        val environment = MonetizationDebugEnvironment(content)
        val foundation = AdvertisingFoundation()
        foundation.requestPermission.update(AdvertisingConsent.GRANTED)
        val host = Any()
        var consent = true
        val authority = AndroidAdInvocationAuthority(foundation, { null }, { consent }, { host }, { true },
            verifiedProvider = CommercialEntitlementProvider {
                if (environment.premium.unavailable) CommercialEntitlement.UNKNOWN
                else if (environment.premium.enabled) CommercialEntitlement.VERIFIED_PREMIUM
                else CommercialEntitlement.VERIFIED_NON_PREMIUM
            }, verifiedNonPremiumNow = { !environment.premium.enabled && !environment.premium.unavailable })
        val verifier = DebugPracticeEvidenceVerifier(environment, authority,
            QuestionAccessResolver(content, environment.repository)) { questions.associateBy { it.id } }
        val ids = questions.map { it.id }
        val candidate = PracticeCompletion("attempt", ids, ids, 60_000L, completed = true, confirmed = false)
        environment.apply(DebugScenario.FREE)
        assertFalse(verifier.verifiesOriginal(candidate))
        environment.apply(DebugScenario.LESSON_ACTIVE)
        val five = ids.take(5)
        assertTrue(verifier.verifiesOriginal(candidate.copy(questionIds = five, answeredIds = five, activeMillis = 1L)))
        assertFalse(verifier.verifiesOriginal(candidate.copy(questionIds = five, answeredIds = five.dropLast(1), activeMillis = 1L)))
        assertTrue(verifier.verifiesOriginal(candidate))
        assertTrue(verifier.authorizationCurrent(candidate.copy(confirmed = true)))
        var invocations = 0
        assertTrue(verifier.runIfAuthorized(candidate) { invocations++ })
        environment.storage.unavailable = true
        environment.storage.unavailable = false
        assertFalse(verifier.authorizationCurrent(candidate))
        assertFalse(verifier.runIfAuthorized(candidate) { invocations++ })
        assertTrue(verifier.stillAuthorized(candidate))
        consent = false
        assertFalse(verifier.runIfAuthorized(candidate) { invocations++ })
        consent = true
        environment.clock.advance(PassKind.LESSON.durationMillis)
        assertFalse(verifier.authorizationCurrent(candidate))
        assertFalse(verifier.stillAuthorized(candidate))
        assertFalse(verifier.runIfAuthorized(candidate) { invocations++ })
        assertEquals(1, invocations)
    }
}
