package com.shieldrj.myday

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

// What the National Weather Service says, or Open-Meteo outside the United States. No Android in this file.

enum class Sky { CLEAR, PARTLY, CLOUDY, RAIN, STORM, SNOW, FOG, WIND }

data class Hour(val start: Instant, val temp: Int, val sky: Sky, val words: String, val day: Boolean, val rain: Int, val wind: String = "")

/** What the pictures say about the weather. */
data class SkyNow(val temp: Int, val words: String, val sky: Sky, val day: Boolean, val high: Int?, val low: Int?, val alert: Boolean = false, val unsure: Boolean = false)

/** What a weather station measured, which beats a forecast of the same hour. [words] is blank when it only gave a temperature. */
data class Reading(val temp: Int, val sky: Sky, val words: String, val day: Boolean, val at: Instant, val place: String) {
    /** Stations report at least hourly. Older than this, the station has gone quiet. */
    fun fresh(now: Instant) = now < at.plusSeconds(75 * 60)

    companion object {
        /** The newest usable reading in a station's list, or null: some stations send blanks for hours. */
        fun parse(json: JSONObject, place: String): Reading? {
            val features = json.getJSONArray("features")
            return (0 until features.length()).map { features.getJSONObject(it).getJSONObject("properties") }.firstNotNullOfOrNull { p ->
                val t = p.optJSONObject("temperature")?.takeIf { !it.isNull("value") && it.optString("qualityControl") !in setOf("X", "Q") }
                    ?: return@firstNotNullOfOrNull null
                val icon = if (p.isNull("icon")) "" else p.optString("icon")
                val said = if (icon.isEmpty() || p.isNull("textDescription")) "" else p.optString("textDescription")
                Reading(
                    temp = Math.round(t.getDouble("value") * 9 / 5 + 32).toInt(),
                    sky = Weather.sky(icon, said), words = if (said.isBlank()) "" else Weather.plain(said), day = "/night/" !in icon,
                    at = OffsetDateTime.parse(p.getString("timestamp")).toInstant(), place = place
                )
            }
        }
    }
}

/** One line of the week. */
data class Day(val date: LocalDate, val sky: Sky, val words: String, val high: Int, val low: Int, val rain: Int)

/** Places are "34.05,-117.75", as the Weather Service wants them. */
object Place {
    fun km(a: String, b: String): Double {
        val (lat1, lon1) = a.split(",").map { Math.toRadians(it.toDouble()) }
        val (lat2, lon2) = b.split(",").map { Math.toRadians(it.toDouble()) }
        val h = sin((lat2 - lat1) / 2).pow(2) + cos(lat1) * cos(lat2) * sin((lon2 - lon1) / 2).pow(2)
        return 2 * 6371 * asin(sqrt(h))
    }

    /** An approximate location wanders a kilometer or two while the phone lies still. That is not a move. */
    fun moved(from: String?, to: String) = from == null || km(from, to) > 3

    /** Near enough that the old forecast is better than none until the new one comes. */
    fun near(a: String?, b: String?) = a != null && b != null && km(a, b) < 25
}

data class Weather(val hours: List<Hour>, val fetched: Instant, val source: String = "the National Weather Service") {

    /** The hour [now] is in, or null when the forecast is too old to cover it. */
    fun at(now: Instant): Hour? = hours.lastOrNull { it.start <= now }?.takeIf { now < it.start.plusSeconds(3600) }

    /** This hour as it really is, when a station says; the forecast's rain chance and wind stay. */
    fun now(now: Instant, reading: Reading?): Hour? = at(now)?.let { h ->
        when {
            reading == null || !reading.fresh(now) -> h
            reading.words.isBlank() -> h.copy(temp = reading.temp)
            else -> h.copy(temp = reading.temp, sky = reading.sky, words = reading.words)
        }
    }

    /** The warmest hour still to come today, or [soFar] if the day has already been warmer. */
    fun high(date: LocalDate, zone: ZoneId, soFar: Int?): Int? =
        (hours.filter { it.start.atZone(zone).toLocalDate() == date }.map { it.temp } + listOfNotNull(soFar)).maxOrNull()

    /** The coldest hour from now until 8 tomorrow morning, which is what people mean by tonight's low. */
    fun low(now: Instant, zone: ZoneId): Int? {
        val end = now.atZone(zone).toLocalDate().plusDays(1).atTime(8, 0).atZone(zone).toInstant()
        return hours.filter { it.start.plusSeconds(3600) > now && it.start < end }.minOfOrNull { it.temp }
    }

    /**
     * The chance of rain this hour, the same number the weather screen shows. When it is dry now and rain is
     * coming in the next twelve hours, the first of the likeliest hours, by name.
     */
    fun rain(now: Instant, zone: ZoneId): String? {
        val soon = hours.filter { it.start.plusSeconds(3600) > now && it.start < now.plusSeconds(12 * 3600) }
        val first = soon.firstOrNull() ?: return null
        val peak = soon.maxBy { it.rain }
        val here = first.start <= now
        return when {
            here && (first.rain >= 50 || first.rain == peak.rain && peak.rain >= 10) -> "Rain ${first.rain}% now"
            peak.rain < 10 -> "Rain ${peak.rain}%"
            else -> "Rain ${peak.rain}% ${peak.start.atZone(zone).format(HOUR)}"
        }
    }

    /** The next [n] hours, this one first. */
    fun next(now: Instant, n: Int): List<Hour> = hours.filter { it.start.plusSeconds(3600) > now }.take(n)

    /** The days after today that the forecast covers in full. The last one is cut off part way, so it is left out. */
    fun week(today: LocalDate, zone: ZoneId): List<Day> = hours.groupBy { it.start.atZone(zone).toLocalDate() }
        .filter { (date, all) -> date > today && all.last().start.atZone(zone).hour == 23 }
        .map { (date, all) ->
            val light = all.filter { it.day }.ifEmpty { all }
            // Rain before dawn belongs to the night before, not beside a sunny day.
            val awake = all.filter { it.start.atZone(zone).hour >= 6 }
            val wettest = light.maxBy { it.rain }
            // A likely wet day is shown wet. Otherwise it looks the way most of its daylight does.
            val usual = light.groupBy { it.sky }.maxBy { it.value.size }.value
            val face = if (wettest.rain >= 50) wettest else usual.groupBy { it.words }.maxBy { it.value.size }.value.first()
            Day(date, face.sky, face.words, all.maxOf { it.temp }, all.minOf { it.temp }, awake.maxOf { it.rain })
        }

    companion object {
        private val HOUR = DateTimeFormatter.ofPattern("h a", Locale.US)

        fun parse(json: JSONObject, fetched: Instant): Weather {
            if (json.has("hourly")) return world(json.getJSONObject("hourly"), fetched)
            val periods = json.getJSONObject("properties").getJSONArray("periods")
            return Weather(
                (0 until periods.length()).map(periods::getJSONObject).map {
                    val words = it.optString("shortForecast")
                    val sky = sky(it.optString("icon"), words)
                    Hour(
                        start = OffsetDateTime.parse(it.getString("startTime")).toInstant(),
                        temp = it.getInt("temperature"),
                        sky = sky,
                        // The icon often shows thunder that the words leave out.
                        words = if (sky == Sky.STORM && "rain" in plain(words).lowercase()) "Rain and thunder" else plain(words),
                        day = it.optBoolean("isDaytime", true),
                        rain = it.optJSONObject("probabilityOfPrecipitation")?.optInt("value") ?: 0,
                        wind = "${it.optString("windSpeed")} ${it.optString("windDirection")}".trim()
                    )
                },
                fetched
            )
        }

        /** Open-Meteo sends one list for each thing it knows, all in step. */
        private fun world(h: JSONObject, fetched: Instant): Weather {
            val times = h.getJSONArray("time")
            val temps = h.getJSONArray("temperature_2m")
            return Weather((0 until times.length()).filter { !temps.isNull(it) }.map { i ->
                fun n(key: String) = h.optJSONArray(key)?.takeIf { !it.isNull(i) }?.getDouble(i)
                val day = n("is_day") != 0.0
                val (sky, words) = code(n("weather_code")?.toInt() ?: 0, day)
                val wind = n("wind_speed_10m")?.let { "${Math.round(it)} mph ${compass(n("wind_direction_10m") ?: 0.0)}" }.orEmpty()
                Hour(Instant.ofEpochSecond(times.getLong(i)), Math.round(temps.getDouble(i)).toInt(), sky, words, day, n("precipitation_probability")?.toInt() ?: 0, wind)
            }, fetched, "Open-Meteo")
        }

        /** The World Meteorological Organization's numbers for the weather. */
        fun code(c: Int, day: Boolean): Pair<Sky, String> = when (c) {
            0 -> Sky.CLEAR to if (day) "Sunny" else "Clear"
            1 -> Sky.CLEAR to if (day) "Mostly sunny" else "Mostly clear"
            2 -> Sky.PARTLY to "Partly cloudy"
            3 -> Sky.CLOUDY to "Cloudy"
            45, 48 -> Sky.FOG to "Fog"
            51, 53, 55, 61, 80 -> Sky.RAIN to "Light rain"
            63, 81 -> Sky.RAIN to "Rain"
            65, 82 -> Sky.RAIN to "Heavy rain"
            56, 57, 66, 67 -> Sky.SNOW to "Freezing rain"
            in 71..77, 85, 86 -> Sky.SNOW to "Snow"
            in 95..99 -> Sky.STORM to "Thunderstorms"
            else -> Sky.PARTLY to "Partly cloudy"
        }

        fun compass(degrees: Double) = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")[Math.floorMod(Math.round(degrees / 45), 8)]

        /** The icon's address names the sky: ".../land/night/rain,80?size=small". */
        fun sky(icon: String, words: String): Sky {
            val code = icon.substringBefore('?').substringAfterLast("/day/").substringAfterLast("/night/")
                .substringBefore('/').substringBefore(',').removePrefix("wind_")
            return when {
                code.startsWith("tsra") || code in setOf("tornado", "hurricane", "tropical_storm") -> Sky.STORM
                "snow" in code || code in setOf("sleet", "fzra", "blizzard") -> Sky.SNOW
                "rain" in code -> Sky.RAIN
                code in setOf("fog", "haze", "smoke", "dust") -> Sky.FOG
                code == "ovc" -> Sky.CLOUDY
                "/wind_" in icon -> Sky.WIND
                code == "bkn" || code == "sct" -> Sky.PARTLY
                code == "few" || code == "skc" -> Sky.CLEAR
                "cloud" in words.lowercase() -> Sky.PARTLY
                else -> Sky.CLEAR
            }
        }

        /** The forecast's words, short enough for the card: "Slight Chance Light Rain" is "Chance of rain". */
        fun plain(words: String): String {
            val w = words.lowercase()
            return when {
                "thunder" in w -> if ("chance" in w) "Chance of storms" else "Thunderstorms"
                "chance" in w && ("rain" in w || "shower" in w || "drizzle" in w) -> "Chance of rain"
                "light rain" in w || "drizzle" in w -> "Light rain"
                "heavy rain" in w -> "Heavy rain"
                "rain" in w || "shower" in w -> "Rain"
                "snow" in w -> "Snow"
                else -> words.lowercase().replaceFirstChar { it.uppercase() }
            }
        }
    }
}
