package com.shieldrj.myday

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId

// What the National Weather Service says, read from its hourly forecast. No Android in this file.

enum class Sky { CLEAR, PARTLY, CLOUDY, RAIN, STORM, SNOW, FOG, WIND }

data class Hour(val start: Instant, val temp: Int, val sky: Sky, val words: String, val day: Boolean, val rain: Int)

data class Weather(val hours: List<Hour>, val fetched: Instant) {

    /** The hour [now] is in, or null when the forecast is too old to cover it. */
    fun at(now: Instant): Hour? = hours.lastOrNull { it.start <= now }?.takeIf { now < it.start.plusSeconds(3600) }

    /** The warmest hour still to come today, or [soFar] if the day has already been warmer. */
    fun high(date: LocalDate, zone: ZoneId, soFar: Int?): Int? =
        (hours.filter { it.start.atZone(zone).toLocalDate() == date }.map { it.temp } + listOfNotNull(soFar)).maxOrNull()

    /** The coldest hour from now until 8 tomorrow morning, which is what people mean by tonight's low. */
    fun low(now: Instant, zone: ZoneId): Int? {
        val end = now.atZone(zone).toLocalDate().plusDays(1).atTime(8, 0).atZone(zone).toInstant()
        return hours.filter { it.start.plusSeconds(3600) > now && it.start < end }.minOfOrNull { it.temp }
    }

    /** The best chance of rain in the next twelve hours. */
    fun rain(now: Instant): Int? =
        hours.filter { it.start.plusSeconds(3600) > now && it.start < now.plusSeconds(12 * 3600) }.maxOfOrNull { it.rain }

    companion object {
        fun parse(json: JSONObject, fetched: Instant): Weather {
            val periods = json.getJSONObject("properties").getJSONArray("periods")
            return Weather(
                (0 until periods.length()).map(periods::getJSONObject).map {
                    val words = it.optString("shortForecast")
                    Hour(
                        start = OffsetDateTime.parse(it.getString("startTime")).toInstant(),
                        temp = it.getInt("temperature"),
                        sky = sky(it.optString("icon"), words),
                        words = plain(words),
                        day = it.optBoolean("isDaytime", true),
                        rain = it.optJSONObject("probabilityOfPrecipitation")?.optInt("value") ?: 0
                    )
                },
                fetched
            )
        }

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
