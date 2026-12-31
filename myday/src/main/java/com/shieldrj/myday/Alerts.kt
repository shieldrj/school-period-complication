package com.shieldrj.myday

import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// The National Weather Service's warnings, watches and advisories. No Android in this file.

data class Alert(val event: String, val rank: Int, val from: Instant?, val until: Instant?, val text: String) {
    /** A warning means it is happening or about to; a watch or an advisory asks for care. */
    val urgent get() = event.endsWith("Warning") || event.endsWith("Emergency")

    /** "Starts Thu 9 PM, ends Sat 3 AM", or "Until 3 AM" once it has begun. */
    fun time(now: Instant, zone: ZoneId): String {
        val end = until?.let { say(it, now, zone) }
        return when {
            from != null && from > now -> "Starts ${say(from, now, zone)}" + (end?.let { ", ends $it" } ?: "")
            end != null -> "Until $end"
            else -> "In effect now"
        }
    }

    companion object {
        private val RANKS = listOf("Extreme", "Severe", "Moderate", "Minor")

        /** Those still in force at [now], the worst first. */
        fun parse(json: JSONObject, now: Instant): List<Alert> {
            val features = json.getJSONArray("features")
            return (0 until features.length()).map { features.getJSONObject(it).getJSONObject("properties") }
                // A replaced or canceled one stays in the feed for a while, marked "Past".
                .filter { it.optString("status") == "Actual" && it.optString("messageType") != "Cancel" && it.optString("urgency") != "Past" }
                .map {
                    Alert(
                        event = it.getString("event"),
                        rank = RANKS.indexOf(it.optString("severity")).let { r -> if (r < 0) RANKS.size else r },
                        from = time(it, "onset") ?: time(it, "effective"),
                        // "expires" is only when this notice is due to be rewritten; "ends" is the weather.
                        until = time(it, "ends") ?: time(it, "expires"),
                        text = readable(listOf("description", "instruction").filterNot(it::isNull).joinToString("\n\n") { k -> it.optString(k) })
                    )
                }
                .filter { it.until == null || it.until > now }
                .distinctBy { listOf(it.event, it.from, it.until) }
                .sortedWith(compareBy({ !it.urgent }, { it.rank }, { it.from }))
        }

        private fun time(p: JSONObject, key: String): Instant? =
            if (p.isNull(key)) null else runCatching { OffsetDateTime.parse(p.getString(key)).toInstant() }.getOrNull()

        /** The notices come wrapped at 66 letters, with headings like "* WHAT...". This makes them paragraphs. */
        fun readable(text: String): String = text.replace("\r", "").trim().split(Regex("\n\\s*\n")).joinToString("\n\n") { part ->
            val flat = part.replace(Regex("\n(?!\\s*- )"), " ").replace(Regex(" {2,}"), " ").trim()
            Regex("^(?:\\* )?([A-Z][A-Z /]+)\\.\\.\\.\\s*").find(flat)?.let {
                val name = it.groupValues[1].lowercase().replaceFirstChar(Char::uppercase)
                val rest = flat.substring(it.range.last + 1).replaceFirstChar(Char::uppercase)
                if (rest.startsWith("- ")) "$name:\n$rest" else "$name: $rest"
            } ?: flat
        }

        private fun say(t: Instant, now: Instant, zone: ZoneId): String {
            val at = t.atZone(zone)
            val clock = clock(t, zone)
            return if (at.toLocalDate() == now.atZone(zone).toLocalDate()) clock else "${at.format(DAY)} $clock"
        }

        /** Always with AM or PM, unlike the calendar's times: "Thu 3" would not do for a warning. */
        fun clock(t: Instant, zone: ZoneId): String = t.atZone(zone).let { it.format(if (it.minute == 0) HOUR else MINUTE) }

        private val HOUR = DateTimeFormatter.ofPattern("h a")
        private val MINUTE = DateTimeFormatter.ofPattern("h:mm a")
        private val DAY = DateTimeFormatter.ofPattern("EEE")
    }
}
