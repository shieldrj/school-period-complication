package com.shieldrj.schoolperiod.engine

import java.time.LocalDate

/**
 * Weekdays when no student bells ring. On these dates the watch behaves as it does on a
 * weekend: no periods, and home air quality all day.
 *
 * Source: the Pomona Unified School Calendar 2026-27, revised December 16, 2026. It includes
 * the student-free staff days, because no bells ring on those either. The calendar's shortened
 * days (Feb 17, May 27 and May 28 for high schools) are not handled: it gives no bell times.
 *
 * To add a date, add its first and last day off. School mode returns at 6:00 AM on the next
 * weekday that is not listed.
 */
object SchoolBreaks {

    val breaks: List<ClosedRange<LocalDate>> = listOf(
        // Winter break. Back on Monday, January 4.
        LocalDate.of(2026, 12, 21)..LocalDate.of(2027, 1, 1),
        // Martin Luther King Jr. Day, then a student-free professional development day.
        LocalDate.of(2027, 1, 18)..LocalDate.of(2027, 1, 19),
        // Lincoln's Birthday.
        LocalDate.of(2027, 2, 8)..LocalDate.of(2027, 2, 8),
        // Washington's Birthday.
        LocalDate.of(2027, 2, 15)..LocalDate.of(2027, 2, 15),
        // Spring break.
        LocalDate.of(2027, 3, 29)..LocalDate.of(2027, 4, 2),
        // Memorial Day, then summer. The last day of school is May 28. The end date is a
        // placeholder: replace it when the 2027-28 calendar comes out.
        LocalDate.of(2027, 5, 31)..LocalDate.of(2027, 7, 31)
    )

    fun isOnBreak(date: LocalDate): Boolean = breaks.any { date in it }
}
