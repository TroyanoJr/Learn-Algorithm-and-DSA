package com.example.learndsandalgorithm.data.repository

import java.util.Calendar

actual object SystemStudyClock : StudyClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun localDay(epochMillis: Long): Long {
        val calendar = Calendar.getInstance().apply { timeInMillis = epochMillis }
        return studyDayNumber(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH))
    }
}
