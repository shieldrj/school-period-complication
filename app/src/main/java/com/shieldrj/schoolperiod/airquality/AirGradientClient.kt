package com.shieldrj.schoolperiod.airquality

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Fetches current AirGradient measurements from the AirGradient Cloud Public API.
 * Uses standard [HttpURLConnection] on [Dispatchers.IO] to keep the watch APK lightweight.
 */
object AirGradientClient {

    private const val TAG = "AirGradientClient"
    private const val ENDPOINT = "https://api.airgradient.com/public/api/v1/locations/measures/current"
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 8_000

    suspend fun fetchCurrentReading(
        token: String,
        preferredSerialNo: String = "",
        nowEpochMillis: Long = System.currentTimeMillis()
    ): AirQualityReading? = withContext(Dispatchers.IO) {
        if (token.isBlank()) return@withContext null

        val encodedToken = URLEncoder.encode(token, Charsets.UTF_8.name())
        val url = URL("$ENDPOINT?token=$encodedToken")
        var connection: HttpURLConnection? = null
        try {
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                Log.w(TAG, "AirGradient API returned HTTP $status")
                return@withContext null
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            AirGradientParser.parseCurrentMeasures(
                jsonBody = body,
                preferredSerialNo = preferredSerialNo,
                fetchedAtEpochMillis = nowEpochMillis
            )
        } catch (e: Exception) {
            // Never log the URL/token.
            Log.w(TAG, "AirGradient API fetch failed: ${e.javaClass.simpleName}")
            null
        } finally {
            connection?.disconnect()
        }
    }
}
