package com.shieldrj.schoolperiod.airquality

import android.content.Context
import com.shieldrj.schoolperiod.BuildConfig

/**
 * Coordinates cached + live AirGradient readings for both the watch complication and the app UI.
 */
object AirQualityRepository {

    /** Avoid redundant back-to-back API hits if Wear OS queries multiple complication types at once. */
    private const val DEDUP_CACHE_WINDOW_MILLIS = 5L * 60L * 1000L

    fun isConfigured(): Boolean = BuildConfig.AIRGRADIENT_API_TOKEN.isNotBlank()

    fun getCached(context: Context): AirQualityReading? = AirQualityCache.load(context)

    suspend fun getLatest(
        context: Context,
        forceRefresh: Boolean = false,
        nowEpochMillis: Long = System.currentTimeMillis()
    ): AirQualityReading? {
        val cached = AirQualityCache.load(context)
        if (!isConfigured()) return cached

        if (!forceRefresh && cached != null) {
            val ageMillis = nowEpochMillis - cached.fetchedAtEpochMillis
            if (ageMillis in 0L until DEDUP_CACHE_WINDOW_MILLIS) {
                return cached
            }
        }

        val fresh = AirGradientClient.fetchCurrentReading(
            token = BuildConfig.AIRGRADIENT_API_TOKEN,
            preferredSerialNo = BuildConfig.AIRGRADIENT_SERIAL_NO,
            nowEpochMillis = nowEpochMillis
        )
        if (fresh != null) {
            AirQualityCache.save(context, fresh)
            return fresh
        }
        return cached
    }
}
