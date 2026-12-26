package com.example.learndsandalgorithm.presentation.learn

import com.example.learndsandalgorithm.data.repository.productionTestContentRepository
import com.example.learndsandalgorithm.data.repository.LessonRouteResult
import com.example.learndsandalgorithm.presentation.navigation.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QuickReferenceProductionTest {
    @Test fun referencesResolveAgainstProductionCatalog() = runBlocking {
        val content = productionTestContentRepository()
        val topics = content.getTopics()
        val lessons = topics.flatMap { content.getLessonsByTopic(it.id) }
        val reference = quickReferenceCatalog(topics, lessons)
        assertEquals(topics.map { it.id }.toSet(), reference.map { it.topic.id }.toSet())
        assertEquals(quickReferenceEntries.size, reference.sumOf { it.entries.size })
        assertTrue(reference.all { group -> group.entries.all { entry -> lessons.any { it.id == entry.lessonId && it.topicId == group.topic.id } } })
    }
    @Test fun referenceAccessNoticeCannotEscapeItsOrigin() {
        val origin = LessonNavigationContext(AppDestination.LEARN.name, null, null, false, false, false,
            quickReferenceOpen = true, quickReferenceTopic = "arrays")
        val notice = accessNoticeFor(LessonRouteResult.Denied("lesson_arrays_4"), origin)
        assertEquals(notice, noticeInContext(notice, origin))
        assertNull(noticeInContext(notice, origin.copy(quickReferenceTopic = "sorting")))
        assertNull(noticeInContext(notice, origin.copy(quickReferenceOpen = false, quickReferenceTopic = null)))
        assertEquals(LessonRequestDisposition.IGNORE, lessonRequestDisposition(LessonRouteResult.Denied("lesson_arrays_4"), origin, origin.copy(quickReferenceTopic = "sorting")))
        assertEquals(PremiumOrigin.UNLOCK, premiumOriginForUnlock(origin))
    }
}
