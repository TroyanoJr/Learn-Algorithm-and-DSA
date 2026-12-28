package com.example.learndsandalgorithm.data.repository

import kotlinx.serialization.Serializable

interface StudyClock {
    fun nowMillis(): Long
    fun localDay(epochMillis: Long): Long
    /** Returns a resolver whose calendar/timezone does not change during a retry. */
    fun snapshotLocalDay(): (Long) -> Long
}

expect object SystemStudyClock : StudyClock

@Serializable
internal data class StudyStreakRecord(val lastDay: Long, val lastMillis: Long, val count: Int)

// Proleptic Gregorian day number; differences, rather than its arbitrary origin, matter.
internal fun studyDayNumber(year: Int, month: Int, day: Int): Long {
    val y = year.toLong() - if (month <= 2) 1 else 0
    val era = if (y >= 0) y / 400 else (y - 399) / 400
    val yearOfEra = y - era * 400
    val shiftedMonth = month + if (month > 2) -3 else 9
    val dayOfYear = (153 * shiftedMonth + 2) / 5 + day - 1
    return era * 146097 + yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
}
