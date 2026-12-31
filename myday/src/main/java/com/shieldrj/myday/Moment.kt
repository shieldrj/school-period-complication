package com.shieldrj.myday

import com.shieldrj.schoolperiod.engine.SchoolBreaks
import com.shieldrj.schoolperiod.engine.SchoolDay
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class Theme { RED, NIGHT, RAIN, GAME }

/**
 * Everything the poster shows except the weather. The bell times come from the school app's own
 * engine, so there is one copy of them. No Android in this file.
 */
data class Moment(
    val theme: Theme,
    /** The small line at the top: the date, or the game and its clock. */
    val top: String,
    val big: String,
    val first: String,
    val second: String,
    /** The stops on the orbit. */
    val marks: List<String>,
    /** Where the satellite is, counted in stops; null hides it. */
    val at: Float?,
    val football: Boolean = false
) {
    companion object {
        private val dateLine = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
        private val clock = DateTimeFormatter.ofPattern("h:mm", Locale.US)
        val WEEK = listOf("M", "T", "W", "T", "F", "S", "S")
        val WORK_START: LocalTime = LocalTime.of(6, 0)
        val WORK_END: LocalTime = LocalTime.of(16, 30)

        fun of(now: ZonedDateTime, events: List<Event>, game: Game?, hour: Hour?): Moment {
            val date = now.toLocalDate()
            val time = now.toLocalTime()
            val zone = now.zone
            val dark = hour?.day?.not() ?: (time.hour !in 7..17)
            val wet = hour?.sky == Sky.RAIN || hour?.sky == Sky.STORM
            val theme = if (wet) Theme.RAIN else if (dark) Theme.NIGHT else Theme.RED
            val top = date.format(dateLine)
            val weekAt = date.dayOfWeek.ordinal + time.toSecondOfDay() / 86400f

            if (game?.phase == Phase.LIVE) return live(game)
            if (isSchoolDay(date) && time >= WORK_START && time < WORK_END) return school(date, time, theme, top)

            if (game != null && game.kickoff.atZone(zone).toLocalDate() == date) {
                if (game.phase == Phase.FINAL && game.clock == "Final") {
                    val words = if (game.us > game.them) "Bengals win" else if (game.us < game.them) "Bengals lose" else "Tied"
                    return Moment(Theme.GAME, top, "${game.us}–${game.them}", words, "vs ${game.rival}", WEEK, weekAt)
                }
                if (game.phase == Phase.BEFORE && game.timeSet) {
                    val left = Duration.between(now.toInstant(), game.kickoff)
                    val at = "${game.rival}, ${Agenda.clock(game.kickoff, zone)}"
                    return if (left.isNegative || left.isZero) {
                        Moment(Theme.GAME, top, "Kickoff", "any minute", at, WEEK, weekAt)
                    } else {
                        Moment(theme, top, span(left), "to kickoff", at, WEEK, weekAt)
                    }
                }
            }

            Agenda.nextToday(events, now.toInstant(), zone)?.let {
                val left = Duration.between(now.toInstant(), it.begin)
                return Moment(theme, top, span(left), "to ${it.title.ifBlank { "your next event" }}", "at ${Agenda.clock(it.begin, zone)}", WEEK, weekAt)
            }

            val next = nextSchoolDay(date, time)
            val back = when (ChronoUnit.DAYS.between(date, next)) {
                0L -> "School today, 8:00"
                1L -> "School tomorrow"
                else -> "School ${next.format(dateLine)}"
            }
            val done = isSchoolDay(date) && time >= WORK_END
            return Moment(theme, top, if (done) "Done" else if (isSchoolDay(date)) "Early" else "Day off", if (done) "for today" else if (isSchoolDay(date)) "Good morning" else "Nothing on the clock", back, WEEK, weekAt)
        }

        private fun live(game: Game): Moment {
            val words = if (game.us > game.them) "Bengals lead" else if (game.us < game.them) "${game.rival} lead" else "Tied"
            return Moment(
                Theme.GAME, "Bengals, ${game.clock}", "${game.us}–${game.them}", words, game.down.ifEmpty { "vs ${game.rival}" },
                listOf("CIN", "20", "40", "40", "20", game.rivalShort), game.ball?.let { it / 20f }, football = true
            )
        }

        private fun school(date: LocalDate, time: LocalTime, theme: Theme, top: String): Moment {
            val day = SchoolDay.at(date, time)
            val last = day.periods.lastIndex
            val left = day.countdownTo?.let { Duration.between(time, it) } ?: Duration.ZERO
            val a = day.trainFrom
            val b = day.trainTo
            val start = day.windowStart
            val end = day.windowEnd
            val at = if (a == null || b == null) null else if (start == null || end == null) a else {
                val whole = Duration.between(start, end).seconds.coerceAtLeast(1)
                a + (b - a) * (Duration.between(start, time).seconds.toFloat() / whole).coerceIn(0f, 1f)
            }
            return Moment(
                theme, top, span(left),
                when {
                    day.current == last -> "left today"
                    day.label.startsWith("to ") -> day.label
                    else -> "left in ${day.label}"
                },
                // "to Period 6, at 2:35", not "to Period 6, Period 6 at 2:35".
                if (day.label.startsWith("to ") && day.current != last) "at ${day.next.substringAfterLast(", ")}" else day.next.replace(", ", " at "),
                day.periods.mapIndexed { i, p -> if (i == 0) p.startTime.format(DateTimeFormatter.ofPattern("h")) else SchoolDay.stopLabel(p, false) },
                at?.let { it * last }
            )
        }

        /** "39 min", "1h 5m", "3 days". Rounded up, so it says 1 for the whole last minute. */
        fun span(left: Duration): String {
            val m = (left.seconds.coerceAtLeast(0) + 59) / 60
            return if (m < 60) "$m min" else "${m / 60}h ${m % 60}m"
        }

        fun isSchoolDay(date: LocalDate) =
            date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY && !SchoolBreaks.isOnBreak(date)

        private fun nextSchoolDay(date: LocalDate, time: LocalTime): LocalDate {
            var d = if (time < WORK_START) date else date.plusDays(1)
            repeat(150) { if (isSchoolDay(d)) return d else d = d.plusDays(1) }
            return d
        }
    }
}
