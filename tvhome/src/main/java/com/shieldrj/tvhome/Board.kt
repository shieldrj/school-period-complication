package com.shieldrj.tvhome

import com.shieldrj.myday.Agenda
import com.shieldrj.myday.Event
import com.shieldrj.myday.Game
import com.shieldrj.myday.Phase
import com.shieldrj.myday.Sky
import com.shieldrj.myday.SkyNow
import com.shieldrj.myday.Weather
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// The words on the panel. No Android in this file.

/** [soon] marks today's rows; later days are quieter. */
data class Row(val time: String, val title: String, val soon: Boolean)

data class Board(
    val temp: String, val words: String, val high: String, val alert: String,
    val hours: List<Pair<String, String>>,
    val today: String, val rows: List<Row>, val more: String,
    val gameTop: String, val gameBig: String, val gameLow: String,
    val sound: String, val sky: Sky, val clock: String = "5:42"
) {
    companion object {
        const val ROWS = 4
        private val long = DateTimeFormatter.ofPattern("EEEE MMM d", Locale.US)
        private val name = DateTimeFormatter.ofPattern("EEEE", Locale.US)
        private val short = DateTimeFormatter.ofPattern("EEE", Locale.US)
        private val far = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
        private val hour = DateTimeFormatter.ofPattern("h a", Locale.US)

        fun of(now: Instant, zone: ZoneId, sky: SkyNow?, alert: String?, weather: Weather?, events: List<Event>, game: Game?, sound: Sound?): Board {
            val date = now.atZone(zone).toLocalDate()
            val (rows, more) = rows(events, now, zone)
            val g = game(game, now, zone)
            return Board(
                temp = sky?.let { "${it.temp}°" } ?: "–",
                words = sky?.words ?: "No weather yet",
                high = sky?.let { s -> if (s.day) s.high?.let { "High $it°" } else s.low?.let { "Low $it°" } }.orEmpty(),
                alert = alert.orEmpty(),
                hours = weather?.next(now, 10).orEmpty().filterIndexed { i, _ -> i % 2 == 1 }.map { it.start.atZone(zone).format(hour) to "${it.temp}" },
                today = "Today, ${date.format(long)}",
                rows = rows, more = more,
                gameTop = g.first, gameBig = g.second, gameLow = g.third,
                sound = sound?.words ?: "Not answering",
                sky = sky?.sky ?: Sky.CLEAR,
                clock = now.atZone(zone).format(TIME)
            )
        }

        /** Four rows at most. What does not fit is counted, never dropped in silence. */
        fun rows(events: List<Event>, now: Instant, zone: ZoneId): Pair<List<Row>, String> {
            val date = now.atZone(zone).toLocalDate()
            var day = date
            val all = Agenda.lines(events, now, zone, 7).map { line ->
                if (line.day.isNotEmpty()) day = generateSequence(day) { it.plusDays(1) }.first { it.format(DAY) == line.day }
                val time = line.time.removePrefix("all day").ifEmpty { if (line.event == null) "" else "All day" }
                day to Row(if (day == date) time else "${day.format(short)} ${if (time == "All day") "" else time}".trim(), line.title, day == date)
            }
            val today = all.count { it.first == date }
            val fits = if (today > ROWS) ROWS - 1 else ROWS
            return all.take(fits).map { it.second } to if (today > fits) "${today - fits} more today" else ""
        }

        private val DAY = DateTimeFormatter.ofPattern("EEE d", Locale.US)

        private fun game(g: Game?, now: Instant, zone: ZoneId): Triple<String, String, String> {
            if (g == null) return Triple("Bengals", "No game listed", "")
            val away = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), g.kickoff.atZone(zone).toLocalDate())
            return when (g.phase) {
                Phase.LIVE -> Triple("Bengals, ${g.clock}", "CIN ${g.us}, ${g.rivalShort} ${g.them}", g.down)
                Phase.FINAL -> Triple("Bengals, ${g.clock}", "CIN ${g.us}, ${g.rivalShort} ${g.them}", "")
                Phase.BEFORE -> {
                    val day = when (away) {
                        0L -> "Today"
                        1L -> "Tomorrow"
                        in 2L..6L -> g.kickoff.atZone(zone).format(name)
                        else -> g.kickoff.atZone(zone).format(far)
                    }
                    val time = if (g.timeSet) g.kickoff.atZone(zone).format(CLOCK) else "time not set"
                    Triple("Next Bengals game", "$day $time", "vs ${g.rival}")
                }
            }
        }

        private val TIME = DateTimeFormatter.ofPattern("h:mm", Locale.US)
        private val CLOCK = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    }
}
