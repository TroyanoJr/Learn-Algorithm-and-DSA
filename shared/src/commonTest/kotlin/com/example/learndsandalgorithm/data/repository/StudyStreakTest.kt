package com.example.learndsandalgorithm.data.repository

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class StudyStreakTest {
    private class Clock(var now: Long = 0, var offset: Long = 0) : StudyClock {
        override fun nowMillis() = now
        override fun snapshotLocalDay(): (Long) -> Long {
            val captured = offset
            return { millis ->
                val value = millis + captured
                if (value >= 0) value / DAY else (value - DAY + 1) / DAY
            }
        }
        override fun localDay(epochMillis: Long): Long {
            val value = epochMillis + offset
            return if (value >= 0) value / DAY else (value - DAY + 1) / DAY
        }
    }
    private companion object { const val DAY = 86_400_000L }

    @Test fun firstSameDayConsecutiveMissedAndRestored() {
        val settings = MapSettings()
        val clock = Clock()
        val repository = SettingsProgressRepository(settings, clock)
        assertEquals(0, repository.currentStudyStreak())
        repository.recordStudyDay()
        repository.recordStudyDay()
        assertEquals(1, repository.currentStudyStreak())
        clock.now = DAY
        assertEquals(1, repository.currentStudyStreak())
        repository.recordStudyDay()
        assertEquals(2, SettingsProgressRepository(settings, clock).currentStudyStreak())
        clock.now = 3 * DAY
        assertEquals(0, repository.currentStudyStreak())
        repository.recordStudyDay()
        assertEquals(1, repository.currentStudyStreak())
        repository.resetProgress()
        assertEquals(0, SettingsProgressRepository(settings, clock).currentStudyStreak())
    }

    @Test fun calendarBoundariesIncludeLeapDays() {
        assertEquals(1L, studyDayNumber(2025, 1, 1) - studyDayNumber(2024, 12, 31))
        assertEquals(1L, studyDayNumber(2024, 2, 29) - studyDayNumber(2024, 2, 28))
        assertEquals(1L, studyDayNumber(2024, 3, 1) - studyDayNumber(2024, 2, 29))
        assertEquals(1L, studyDayNumber(2023, 3, 1) - studyDayNumber(2023, 2, 28))
    }

    @Test fun rollbackAndTimeZoneChangeDoNotInventStudyDays() {
        val clock = Clock(now = 12 * 3_600_000L)
        val repository = SettingsProgressRepository(MapSettings(), clock)
        repository.recordStudyDay()
        clock.now -= 3_600_000L
        assertEquals(0, repository.currentStudyStreak())
        repository.recordStudyDay()
        clock.now += 3_600_000L
        assertEquals(1, repository.currentStudyStreak())
        clock.offset = 14 * 3_600_000L
        repository.recordStudyDay()
        assertEquals(1, repository.currentStudyStreak())
        clock.now += DAY
        repository.recordStudyDay()
        assertEquals(1, repository.currentStudyStreak())
    }

    @Test fun localDatesRemainConsecutiveAcrossOffsetChanges() {
        val clock = Clock(now = 12 * 3_600_000L)
        val repository = SettingsProgressRepository(MapSettings(), clock)
        repository.recordStudyDay()
        clock.now += 23 * 3_600_000L
        clock.offset += 3_600_000L
        repository.recordStudyDay()
        assertEquals(2, repository.currentStudyStreak())
        clock.now += 25 * 3_600_000L
        clock.offset -= 3_600_000L
        repository.recordStudyDay()
        assertEquals(3, repository.currentStudyStreak())
    }
}
