package com.shieldrj.schoolperiod.airquality

import java.util.Locale
import kotlin.math.roundToInt

/**
 * Snapshot of current measurements from the user's home AirGradient monitor.
 * Pure Kotlin (no Android imports) so formatting and EPA categorization are unit-tested.
 */
data class AirQualityReading(
    val locationName: String?,
    val serialNo: String?,
    val pm25Calibrated: Double,
    val pm25Raw: Double?,
    val co2Ppm: Int?,
    val tempCelsius: Double?,
    val humidityPercent: Int?,
    val tvocIndex: Int?,
    val noxIndex: Int?,
    val measuredAtEpochMillis: Long?,
    val fetchedAtEpochMillis: Long
) {
    val tempFahrenheit: Double?
        get() = tempCelsius?.let { it * 9.0 / 5.0 + 32.0 }

    /**
     * Compact calibrated PM2.5 readout suited for small watch complication slots:
     * one decimal under 10 (e.g. "2.1"), rounded whole number at 10+ (e.g. "14").
     */
    fun formattedPm25(): String {
        val clamped = pm25Calibrated.coerceAtLeast(0.0)
        return if (clamped < 10.0) {
            String.format(Locale.US, "%.1f", clamped)
        } else {
            clamped.roundToInt().toString()
        }
    }

    /**
     * Maps calibrated PM2.5 onto 0..1 across the EPA Good + Moderate range (0–35 µg/m³),
     * so the watch-face progress ring stays near empty in clean air and fills during smoke/cooking.
     */
    val pm25ProgressFraction: Float
        get() = (pm25Calibrated / PM25_RING_MAX_UGM3).toFloat().coerceIn(0f, 1f)

    /** 2024 US EPA PM2.5 breakpoint categories (µg/m³). */
    fun pm25Level(): AirQualityLevel = when {
        pm25Calibrated <= 9.0 -> AirQualityLevel.GOOD
        pm25Calibrated <= 35.4 -> AirQualityLevel.MODERATE
        pm25Calibrated <= 55.4 -> AirQualityLevel.SENSITIVE
        else -> AirQualityLevel.UNHEALTHY
    }

    fun co2Level(): Co2Level? = co2Ppm?.let { ppm ->
        when {
            ppm < 800 -> Co2Level.FRESH
            ppm <= 1200 -> Co2Level.FAIR
            else -> Co2Level.STUFFY
        }
    }

    /** Whether this cached reading is still recent enough to show on the watch face complication. */
    fun isFreshEnoughForComplication(nowEpochMillis: Long): Boolean {
        val referenceTime = measuredAtEpochMillis ?: fetchedAtEpochMillis
        val ageMillis = nowEpochMillis - referenceTime
        return ageMillis <= COMPLICATION_MAX_AGE_MILLIS
    }

    fun ageLabel(nowEpochMillis: Long): String {
        val referenceTime = measuredAtEpochMillis ?: fetchedAtEpochMillis
        val ageMinutes = ((nowEpochMillis - referenceTime).coerceAtLeast(0L)) / 60_000L
        return when {
            ageMinutes < 1L -> "Just now"
            ageMinutes < 60L -> "${ageMinutes}m ago"
            else -> "${ageMinutes / 60L}h ago"
        }
    }

    companion object {
        const val PM25_RING_MAX_UGM3: Double = 35.0
        const val COMPLICATION_MAX_AGE_MILLIS: Long = 3L * 60L * 60L * 1000L
    }
}

enum class AirQualityLevel(val label: String) {
    GOOD("Good"),
    MODERATE("Moderate"),
    SENSITIVE("Sensitive"),
    UNHEALTHY("Unhealthy")
}

enum class Co2Level(val label: String) {
    FRESH("Fresh"),
    FAIR("Fair"),
    STUFFY("Stuffy")
}
