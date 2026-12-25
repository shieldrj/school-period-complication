package com.shieldrj.schoolperiod.airquality

import android.content.Context
import android.content.SharedPreferences

/**
 * Persists the most recent AirGradient reading in **device-protected storage** so that
 * `directBootAware` complication services can safely read it before the watch is unlocked.
 */
object AirQualityCache {

    private const val PREFS_NAME = "air_quality_cache"
    private const val KEY_HAS_VALUE = "has_value"
    private const val KEY_LOCATION_NAME = "location_name"
    private const val KEY_SERIAL_NO = "serial_no"
    private const val KEY_PM25_CAL = "pm25_cal"
    private const val KEY_PM25_RAW = "pm25_raw"
    private const val KEY_CO2 = "co2"
    private const val KEY_TEMP_C = "temp_c"
    private const val KEY_RHUM = "rhum"
    private const val KEY_TVOC = "tvoc"
    private const val KEY_NOX = "nox"
    private const val KEY_MEASURED_AT = "measured_at"
    private const val KEY_FETCHED_AT = "fetched_at"

    private fun prefs(context: Context): SharedPreferences =
        context.createDeviceProtectedStorageContext()
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun save(context: Context, reading: AirQualityReading) {
        runCatching {
            prefs(context).edit().apply {
                putBoolean(KEY_HAS_VALUE, true)
                putString(KEY_LOCATION_NAME, reading.locationName)
                putString(KEY_SERIAL_NO, reading.serialNo)
                putString(KEY_PM25_CAL, reading.pm25Calibrated.toString())
                if (reading.pm25Raw != null) {
                    putString(KEY_PM25_RAW, reading.pm25Raw.toString())
                } else {
                    remove(KEY_PM25_RAW)
                }
                if (reading.co2Ppm != null) putInt(KEY_CO2, reading.co2Ppm) else remove(KEY_CO2)
                if (reading.tempCelsius != null) {
                    putString(KEY_TEMP_C, reading.tempCelsius.toString())
                } else {
                    remove(KEY_TEMP_C)
                }
                if (reading.humidityPercent != null) putInt(KEY_RHUM, reading.humidityPercent) else remove(KEY_RHUM)
                if (reading.tvocIndex != null) putInt(KEY_TVOC, reading.tvocIndex) else remove(KEY_TVOC)
                if (reading.noxIndex != null) putInt(KEY_NOX, reading.noxIndex) else remove(KEY_NOX)
                if (reading.measuredAtEpochMillis != null) {
                    putLong(KEY_MEASURED_AT, reading.measuredAtEpochMillis)
                } else {
                    remove(KEY_MEASURED_AT)
                }
                putLong(KEY_FETCHED_AT, reading.fetchedAtEpochMillis)
            }.apply()
        }
    }

    fun load(context: Context): AirQualityReading? = runCatching {
        val p = prefs(context)
        if (!p.getBoolean(KEY_HAS_VALUE, false)) return@runCatching null
        val pm25Cal = p.getString(KEY_PM25_CAL, null)?.toDoubleOrNull() ?: return@runCatching null
        val fetchedAt = p.getLong(KEY_FETCHED_AT, 0L)
        if (fetchedAt <= 0L) return@runCatching null

        AirQualityReading(
            locationName = p.getString(KEY_LOCATION_NAME, null),
            serialNo = p.getString(KEY_SERIAL_NO, null),
            pm25Calibrated = pm25Cal,
            pm25Raw = p.getString(KEY_PM25_RAW, null)?.toDoubleOrNull(),
            co2Ppm = if (p.contains(KEY_CO2)) p.getInt(KEY_CO2, 0) else null,
            tempCelsius = p.getString(KEY_TEMP_C, null)?.toDoubleOrNull(),
            humidityPercent = if (p.contains(KEY_RHUM)) p.getInt(KEY_RHUM, 0) else null,
            tvocIndex = if (p.contains(KEY_TVOC)) p.getInt(KEY_TVOC, 0) else null,
            noxIndex = if (p.contains(KEY_NOX)) p.getInt(KEY_NOX, 0) else null,
            measuredAtEpochMillis = if (p.contains(KEY_MEASURED_AT)) p.getLong(KEY_MEASURED_AT, 0L) else null,
            fetchedAtEpochMillis = fetchedAt
        )
    }.getOrNull()
}
