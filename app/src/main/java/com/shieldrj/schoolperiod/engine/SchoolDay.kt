package com.shieldrj.schoolperiod.engine

import com.shieldrj.schoolperiod.model.BellPeriod
import com.shieldrj.schoolperiod.model.PeriodStatus
import com.shieldrj.schoolperiod.model.ScheduleType
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * The whole day as the Foothills and Next Stop faces draw it: a line of stops, one for each
 * block in [ScheduleEngine], and where Robert is on it. Pure Kotlin, so it can be tested.
 */
data class SchoolDay(
    /** Empty on a day off. */
    val periods: List<BellPeriod>,
    /** The last stop reached, or -1 when the day has not begun. */
    val reached: Int,
    /** The block happening now, or null between blocks and outside the day. */
    val current: Int?,
    /** Where the train is, from 0 to 1 along the line, or null when there is no train. */
    val trainFrom: Float?,
    /** Where the train will be at [windowEnd]. It moves only during a block. */
    val trainTo: Float?,
    val windowStart: LocalTime?,
    val windowEnd: LocalTime?,
    /** What the minutes count down to, or null when nothing is counting. */
    val countdownTo: LocalTime?,
    /** Goes beside the minutes: "Period 3", "to first bell". */
    val label: String,
    /** The next stop and its time: "Period 4, 11:40". */
    val next: String
) {
    companion object {
        private val clock = DateTimeFormatter.ofPattern("h:mm")

        /** How far toward the next stop the train gets before the bell. The rest is passing time. */
        private const val RIDE = 0.8f

        /** What a stop is called on the line, in one to four letters. */
        fun stopLabel(period: BellPeriod, isFirst: Boolean): String = when {
            isFirst -> period.startTime.format(clock)
            period.isEdge -> "Out"
            isClass(period) -> period.shortName.drop(1)
            else -> period.name.take(1)
        }

        fun isClass(period: BellPeriod): Boolean = period.isInstructional

        fun at(date: LocalDate, time: LocalTime): SchoolDay {
            val type = ScheduleEngine.getScheduleType(date)
            val periods = ScheduleEngine.getSchedule(type)
            if (type == ScheduleType.WEEKEND || periods.isEmpty()) {
                return SchoolDay(periods, -1, null, null, null, null, null, null, "", "")
            }
            val last = periods.lastIndex
            fun stop(index: Float) = index / last
            fun name(p: BellPeriod) = p.name.removeSuffix(" Break")
            fun nextLine(p: BellPeriod) =
                "${if (p.isEdge) "School out" else name(p)}, ${p.startTime.format(clock)}"
            val firstBell = "First bell, ${periods.first().endTime.format(clock)}"

            return when (val status = ScheduleEngine.getStatus(date, time)) {
                is PeriodStatus.BeforeSchool -> SchoolDay(
                    periods, 0, null, 0f, 0f, null, status.windowEnd, status.countdownTo,
                    "to first bell", firstBell
                )

                is PeriodStatus.Active -> {
                    val i = periods.indexOf(status.period)
                    val end = status.period.endTime
                    SchoolDay(
                        periods, i, i, stop(i.toFloat()), if (i == last) 1f else stop(i + RIDE),
                        status.windowStart, end, end,
                        label = when (i) {
                            0 -> "to first bell"
                            last -> "to ${end.format(clock)}"
                            else -> name(status.period)
                        },
                        next = when (i) {
                            0 -> firstBell
                            last -> "Day ends, ${end.format(clock)}"
                            else -> nextLine(periods[i + 1])
                        }
                    )
                }

                is PeriodStatus.Passing -> {
                    val n = periods.indexOf(status.nextPeriod)
                    val here = stop(n - 1 + RIDE)
                    SchoolDay(
                        periods, n - 1, null, here, here, status.windowStart, status.windowEnd,
                        status.countdownTo, "to ${name(status.nextPeriod)}", nextLine(status.nextPeriod)
                    )
                }

                else -> {
                    // Done for the day. Say when the next school day's first bell is.
                    val nextDay = ScheduleEngine.nextStatusChange(date, time).toLocalDate()
                    val bell = ScheduleEngine.getSchedule(ScheduleEngine.getScheduleType(nextDay))
                        .firstOrNull()?.endTime
                    SchoolDay(
                        periods, last, null, null, null, null, null, null, "Day done",
                        if (bell != null) "First bell, ${bell.format(clock)}" else ""
                    )
                }
            }
        }
    }
}
