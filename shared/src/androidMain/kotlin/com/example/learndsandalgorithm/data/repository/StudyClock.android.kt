package com.example.learndsandalgorithm.data.repository

import java.util.Calendar

actual object SystemStudyClock : StudyClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
    override fun localDay(epochMillis: Long): Long = snapshotLocalDay()(epochMillis)
    override fun snapshotLocalDay(): (Long) -> Long {
        val captured = Calendar.getInstance()
        return { epochMillis ->
            val calendar = (captured.clone() as Calendar).apply { timeInMillis = epochMillis }
            studyDayNumber(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH))
        }
    }
}
