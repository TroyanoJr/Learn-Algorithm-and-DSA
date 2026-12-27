package com.example.learndsandalgorithm.presentation.practice

import kotlinx.serialization.Serializable

/** A completed quiz result; lesson questions are not practice attempts. */
@Serializable
internal data class PracticeResult(
    val attemptId: String,
    val topicId: String?,
    val correct: Int,
    val total: Int,
    val completedAtMillis: Long
) {
    val valid: Boolean get() = attemptId.isNotBlank() && attemptId == attemptId.trim() &&
        (topicId == null || (topicId.isNotBlank() && topicId == topicId.trim())) &&
        total > 0 && correct in 0..total && completedAtMillis > 0
}

/** Exact fraction comparison avoids rounding changing the order of two results. */
internal fun bestTopicResults(results: List<PracticeResult>): Map<String, PracticeResult> {
    val best = mutableMapOf<String, PracticeResult>()
    for (result in results) {
        val topic = result.topicId ?: continue
        if (!result.valid) continue
        val previous = best[topic]
        if (previous == null || result.correct.toLong() * previous.total > previous.correct.toLong() * result.total) {
            best[topic] = result
        }
    }
    return best
}

/** Eligible topics are supplied in curriculum order. Scores strictly below 70% take priority;
 * then unattempted topics, then the lowest remaining score. Ties retain curriculum order. */
internal fun recommendPracticeTopic(eligibleTopicIds: List<String>, results: List<PracticeResult>): String? {
    val best = bestTopicResults(results)
    val eligible = eligibleTopicIds.distinct()
    fun lowest(ids: List<String>): String? = ids.reduceOrNull { a, b ->
        val x = best.getValue(a)
        val y = best.getValue(b)
        if (y.correct.toLong() * x.total < x.correct.toLong() * y.total) b else a
    }
    val attempted = eligible.filter { it in best }
    val low = attempted.filter { best.getValue(it).let { r -> r.correct.toLong() * 100 < r.total.toLong() * 70 } }
    return lowest(low) ?: eligible.firstOrNull { it !in best } ?: lowest(attempted)
}

/** At most one decimal; retain the exact numerator and denominator alongside it. */
internal fun formatPracticePercent(correct: Int, total: Int): String {
    require(total > 0 && correct in 0..total)
    val tenths = (correct.toLong() * 1000 + total / 2L) / total
    return if (tenths % 10 == 0L) "${tenths / 10}%" else "${tenths / 10}.${tenths % 10}%"
}

// Inverse of studyDayNumber. Dates use the current local timezone, as does the existing streak.
internal fun formatPracticeDay(day: Long, today: Long): String {
    if (day == today) return "Today"
    if (day == today - 1) return "Yesterday"
    val era = if (day >= 0) day / 146097 else (day - 146096) / 146097
    val doe = day - era * 146097
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = mp + if (mp < 10) 3 else -9
    val y = yoe + era * 400 + if (m <= 2) 1 else 0
    return "${y.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}

internal fun formatPracticeDate(completedAtMillis: Long, clock: com.example.learndsandalgorithm.data.repository.StudyClock): String =
    try { formatPracticeDay(clock.localDay(completedAtMillis), clock.localDay(clock.nowMillis())) }
    catch (e: kotlinx.coroutines.CancellationException) { throw e }
    catch (_: Exception) { "Date unavailable" }
