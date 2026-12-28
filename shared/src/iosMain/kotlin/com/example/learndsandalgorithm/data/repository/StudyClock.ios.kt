package com.example.learndsandalgorithm.data.repository

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate

actual object SystemStudyClock : StudyClock {
    override fun nowMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
    override fun localDay(epochMillis: Long): Long = snapshotLocalDay()(epochMillis)
    override fun snapshotLocalDay(): (Long) -> Long {
        val calendar = NSCalendar.calendarWithIdentifier(NSCalendarIdentifierGregorian)!!
        // A non-autoupdating Gregorian calendar retains its captured timezone.
        return { epochMillis ->
            val date = NSDate.dateWithTimeIntervalSince1970(epochMillis.toDouble() / 1000)
            val parts = calendar.components(NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay, date)
            studyDayNumber(parts.year.toInt(), parts.month.toInt(), parts.day.toInt())
        }
    }
}
