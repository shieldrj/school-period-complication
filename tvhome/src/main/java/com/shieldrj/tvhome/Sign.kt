package com.shieldrj.tvhome

import com.shieldrj.myday.Game
import com.shieldrj.myday.Phase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

// The letters on the drive-in's sign. No Android in this file.

/** [face] turns to [back] and round again when there is more to say than fits. A line that starts with ! is in red. */
data class Sign(val clock: String, val face: List<String>, val back: List<String>, val sound: String) {
    companion object {
        const val LINES = 4
        private val date = DateTimeFormatter.ofPattern("EEEE MMM d", Locale.US)
        private val day = DateTimeFormatter.ofPattern("EEE", Locale.US)
        private val far = DateTimeFormatter.ofPattern("MMM d", Locale.US)
        private val time = DateTimeFormatter.ofPattern("h:mm", Locale.US)

        fun of(now: Instant, zone: ZoneId, b: Board, game: Game?): Sign {
            val events = b.rows.filter { it.title != "Nothing else today" }.ifEmpty { b.rows }.map { "${it.time.removePrefix("All day").trim()} ${it.title}".trim() }
            val hours = b.hours.take(4).joinToString("  ") { (h, t) -> "${h.replace(" ", "")} $t" }
            val face = listOf(now.atZone(zone).format(date), "!${b.temp} ${b.words}", game(game, now, zone), events.first())
            val rest = listOf(if (b.alert.isNotEmpty()) "!${b.alert}" else b.high, if (b.alert.isNotEmpty() && hours.isNotEmpty()) "${b.high.replace("High", "Hi").replace("Low", "Lo")}  ${b.hours.take(2).joinToString("  ") { (h, t) -> "${h.replace(" ", "")} $t" }}" else hours) + events.drop(1) + b.more
            return Sign(b.clock, face.map(::up), rest.filter { it.isNotBlank() }.take(LINES).map(::up), "Sound: ${b.sound}".uppercase(Locale.US))
        }

        private fun up(s: String) = s.uppercase(Locale.US)

        fun game(g: Game?, now: Instant, zone: ZoneId): String {
            if (g == null) return "No Bengals game listed"
            val at = g.kickoff.atZone(zone)
            val away = ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), at.toLocalDate())
            val hour = if (g.timeSet) at.format(time) else ""
            return when (g.phase) {
                Phase.LIVE, Phase.FINAL -> "CIN ${g.us} ${g.rivalShort} ${g.them}  ${g.clock}"
                Phase.BEFORE -> when (away) {
                    0L -> "Bengals ${g.rival} $hour"
                    in 1L..6L -> "Bengals ${g.rivalShort} ${at.format(day)} $hour"
                    else -> "Bengals ${g.rivalShort} ${at.format(far)}"
                }
            }.trim()
        }
    }
}
