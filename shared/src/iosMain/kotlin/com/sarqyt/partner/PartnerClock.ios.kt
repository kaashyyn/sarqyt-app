package com.sarqyt.partner

import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSCalendarUnitDay
import platform.Foundation.NSCalendarUnitMonth
import platform.Foundation.NSCalendarUnitYear
import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeZoneWithName

actual fun partnerDate(daysFromToday: Int, now: Long): String {
    val calendar = NSCalendar(calendarIdentifier = NSCalendarIdentifierGregorian).apply {
        timeZone = requireNotNull(NSTimeZone.timeZoneWithName("Asia/Almaty"))
    }
    val date = requireNotNull(calendar.dateByAddingUnit(
        NSCalendarUnitDay,
        value = daysFromToday.toLong(),
        toDate = NSDate.dateWithTimeIntervalSince1970(now.toDouble()),
        options = 0u,
    ))
    val parts = calendar.components(
        NSCalendarUnitYear or NSCalendarUnitMonth or NSCalendarUnitDay,
        fromDate = date,
    )
    return "${parts.year.toString().padStart(4, '0')}-${parts.month.toString().padStart(2, '0')}-${parts.day.toString().padStart(2, '0')}"
}
