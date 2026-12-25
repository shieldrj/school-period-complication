package com.shieldrj.schoolperiod.airquality

import com.shieldrj.schoolperiod.engine.SchoolBreaks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Decides when the watch complication and tap screen switch from school bell periods to
 * home AirGradient air quality:
 *  - Weekdays (Mon-Fri): 5:30 PM onward through 6:00 AM the next morning.
 *  - Weekends (Sat-Sun): all day (running smoothly into Monday 6:00 AM).
 *  - School breaks ([SchoolBreaks]): all day, like a weekend.
 *
 * Pure Kotlin with no Android imports so every edge case can be unit-tested directly.
 */
object AirQualitySchedule {

    /** Weekdays switch from school mode to home air quality at 5:30 PM. */
    val EVENING_START: LocalTime = LocalTime.of(17, 30)

    /** Weekdays switch back to school mode at 6:00 AM ahead of morning bells. */
    val MORNING_END: LocalTime = LocalTime.of(6, 0)

    /** Polling interval during air quality mode to keep readings fresh without draining battery. */
    const val REFRESH_INTERVAL_MINUTES: Long = 15L

    fun isAirQualityActive(dayOfWeek: DayOfWeek, time: LocalTime): Boolean {
        if (dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY) {
            return true
        }
        return !time.isBefore(EVENING_START) || time.isBefore(MORNING_END)
    }

    /** As above for a real date, so a school break counts as days off. */
    fun isAirQualityActive(date: LocalDate, time: LocalTime): Boolean =
        SchoolBreaks.isOnBreak(date) || isAirQualityActive(date.dayOfWeek, time)

    /**
     * Computes the next instant the complication alarm should wake up:
     *  - In air quality mode: every [REFRESH_INTERVAL_MINUTES], clamped so it always wakes
     *    right on time when school mode resumes at 6:00 AM on the next weekday.
     *  - In school mode: whichever comes first — the next bell status change or 5:30 PM today.
     */
    fun nextComplicationRefresh(
        date: LocalDate,
        time: LocalTime,
        schoolNextChange: LocalDateTime
    ): LocalDateTime {
        val now = LocalDateTime.of(date, time)
        if (isAirQualityActive(date, time)) {
            val pollAt = now.plusMinutes(REFRESH_INTERVAL_MINUTES)
            val resumeSchoolAt = nextSchoolModeStart(date, time)
            return if (pollAt.isBefore(resumeSchoolAt)) pollAt else resumeSchoolAt
        }

        val eveningSwitchAt = LocalDateTime.of(date, EVENING_START)
        return if (schoolNextChange.isBefore(eveningSwitchAt)) {
            schoolNextChange
        } else {
            eveningSwitchAt
        }
    }

    /** Next school-day 6:00 AM strictly after [date]/[time]. */
    fun nextSchoolModeStart(date: LocalDate, time: LocalTime): LocalDateTime {
        if (!isDayOff(date) && time.isBefore(MORNING_END)) {
            return LocalDateTime.of(date, MORNING_END)
        }
        var day = date.plusDays(1)
        while (isDayOff(day)) {
            day = day.plusDays(1)
        }
        return LocalDateTime.of(day, MORNING_END)
    }

    private fun isDayOff(date: LocalDate): Boolean =
        date.dayOfWeek == DayOfWeek.SATURDAY ||
            date.dayOfWeek == DayOfWeek.SUNDAY ||
            SchoolBreaks.isOnBreak(date)
}
