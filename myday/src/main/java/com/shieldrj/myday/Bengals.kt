package com.shieldrj.myday

import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

// One Bengals game, read from ESPN's feed. The watch app `gameday` in fremont-wellness-watchface reads
// the same feed in more detail. No Android in this file.

enum class Phase { BEFORE, LIVE, FINAL }

data class Game(
    val id: String,
    val kickoff: Instant,
    /** False while the league has set the day but not the hour. */
    val timeSet: Boolean,
    val phase: Phase,
    val us: Int,
    val them: Int,
    val rival: String,
    val rivalShort: String,
    /** "3rd 8:03", "Halftime", "Final" */
    val clock: String,
    /** "2nd & 6, BAL 34", or empty when nobody has the ball. */
    val down: String,
    /** Yards from our own goal line, 0 to 100. */
    val ball: Int?
) {
    companion object {
        const val BENGALS = "4"

        /** [json] is one event of the scoreboard feed. */
        fun parse(json: JSONObject, ourId: String = BENGALS): Game {
            val game = json.getJSONArray("competitions").getJSONObject(0)
            val sides = game.getJSONArray("competitors").let { a -> (0 until a.length()).map(a::getJSONObject) }
            val ours = sides.first { it.getJSONObject("team").getString("id") == ourId }
            val theirs = sides.first { it !== ours }
            val now = game.optJSONObject("situation") ?: JSONObject()
            val status = game.optJSONObject("status") ?: json.getJSONObject("status")
            val type = status.getJSONObject("type")
            val phase = when (type.optString("state")) {
                "in" -> Phase.LIVE
                "post" -> Phase.FINAL
                else -> Phase.BEFORE
            }
            val quarter = when (val n = status.optInt("period")) {
                0, 1 -> "1st"
                2 -> "2nd"
                3 -> "3rd"
                4 -> "4th"
                else -> if (n == 5) "OT" else "${n - 4}OT"
            }
            val name = type.optString("name")
            val held = phase == Phase.LIVE && now.optString("possession").isNotEmpty() && name != "STATUS_HALFTIME"
            val team = theirs.getJSONObject("team")
            return Game(
                id = json.getString("id"),
                kickoff = OffsetDateTime.parse(json.getString("date")).toInstant(),
                timeSet = game.optBoolean("timeValid", true),
                phase = phase,
                us = score(ours),
                them = score(theirs),
                rival = team.optString("name").ifEmpty { team.optString("shortDisplayName") },
                rivalShort = team.optString("abbreviation"),
                clock = when {
                    name == "STATUS_HALFTIME" -> "Halftime"
                    name == "STATUS_END_PERIOD" -> "End of $quarter"
                    name == "STATUS_DELAYED" || name == "STATUS_RAIN_DELAY" -> "Delayed"
                    name == "STATUS_POSTPONED" -> "Postponed"
                    name == "STATUS_CANCELED" -> "Canceled"
                    phase == Phase.FINAL -> "Final"
                    else -> "$quarter ${status.optString("displayClock")}".trim()
                },
                down = if (!held) "" else listOf(now.optString("shortDownDistanceText"), now.optString("possessionText"))
                    .filter { it.isNotEmpty() }.joinToString(", "),
                // The feed counts yards from the home team's goal line.
                ball = if (held && now.has("yardLine")) {
                    val y = now.getInt("yardLine")
                    (if (ours.optString("homeAway") == "home") y else 100 - y).coerceIn(0, 100)
                } else null
            )
        }

        private fun score(side: JSONObject) = side.optString("score").toIntOrNull() ?: 0

        /** The feed's own next or current game for a team, from the "teams" address. */
        fun nextId(json: JSONObject): String? =
            json.getJSONObject("team").optJSONArray("nextEvent")?.optJSONObject(0)?.optString("id")?.ifEmpty { null }
    }
}
