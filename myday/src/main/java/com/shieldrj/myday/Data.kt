package com.shieldrj.myday

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.CancellationSignal
import android.provider.CalendarContract.Instances
import android.util.Log
import com.shieldrj.schoolperiod.airquality.AirGradientClient
import com.shieldrj.schoolperiod.airquality.AirQualityCache
import com.shieldrj.schoolperiod.airquality.AirQualityReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.coroutines.resume

/** Everything the card reads: the phone's calendar, the weather, the game, the tank and the home air. */
class Data(private val context: Context) {
    private val prefs = context.getSharedPreferences("card", Context.MODE_PRIVATE)

    fun may(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    // --- Calendar ---------------------------------------------------------------------------------

    fun events(now: Instant): List<Event> {
        if (!may(Manifest.permission.READ_CALENDAR)) return emptyList()
        // From yesterday, because an all-day event is stored in UTC and today's may have "ended" already.
        val uri = Instances.CONTENT_URI.buildUpon()
            .appendPath("${now.minus(Duration.ofDays(1)).toEpochMilli()}")
            .appendPath("${now.plus(Duration.ofDays(15)).toEpochMilli()}").build()
        val columns = arrayOf(Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY)
        // Only calendars he has switched on, and nothing he declined (2) or that was canceled (2).
        val which = "${Instances.VISIBLE}=1 AND ${Instances.SELF_ATTENDEE_STATUS}!=2 AND (${Instances.STATUS} IS NULL OR ${Instances.STATUS}!=2)"
        return runCatching {
            context.contentResolver.query(uri, columns, which, null, "${Instances.BEGIN} ASC")?.use { c ->
                buildList {
                    while (c.moveToNext()) add(
                        Event(c.getLong(0), c.getString(1).orEmpty(), Instant.ofEpochMilli(c.getLong(2)), Instant.ofEpochMilli(c.getLong(3)), c.getInt(4) == 1)
                    )
                }
            }
        }.onFailure { Log.w(TAG, "Calendar: ${it.javaClass.simpleName}") }.getOrNull().orEmpty()
    }

    // --- What was last fetched --------------------------------------------------------------------

    fun weather(): Weather? = runCatching {
        prefs.getString("weather", null)?.let { Weather.parse(JSONObject(it), Instant.ofEpochMilli(prefs.getLong("weatherAt", 0))) }
    }.getOrNull()

    fun reading(): Reading? = runCatching {
        prefs.getString("reading", null)?.let { Reading.parse(JSONObject(it), prefs.getString("readingPlace", "").orEmpty()) }
    }.getOrNull()

    /** The weather as the pictures want it. The day's high and low must take in what it is now. */
    fun sky(weather: Weather, hour: Hour, now: Instant, zone: ZoneId): SkyNow {
        val today = now.atZone(zone).toLocalDate()
        return SkyNow(
            hour.temp, hour.words, hour.sky, hour.day,
            high = weather.high(today, zone, highSoFar(today))?.let { maxOf(it, hour.temp) },
            low = weather.low(now, zone)?.let { minOf(it, hour.temp) },
            alert = !alerts(now).isNullOrEmpty()
        )
    }

    /** The warnings where he is. Null when they have never been checked, which is not the same as none. */
    fun alerts(now: Instant): List<Alert>? = runCatching { prefs.getString("alerts", null)?.let { Alert.parse(JSONObject(it), now) } }.getOrNull()

    fun alertsChecked(): Instant = Instant.ofEpochMilli(prefs.getLong("alertsAt", 0))

    /** The nearest town the Weather Service names for his forecast square. */
    fun town(): String? = prefs.getString("town", null)

    fun game(): Game? = runCatching { prefs.getString("game", null)?.let { Game.parse(JSONObject(it)) } }.getOrNull()

    fun air(): AirQualityReading? = AirQualityCache.load(context)

    fun highSoFar(date: LocalDate): Int? = if (prefs.getString("highDay", null) == "$date") prefs.getInt("high", 0) else null

    /** "54 mi" until the gauge reads E, as on the dashboard; "on E" below that. Null when the Civic app has no figure. */
    fun tank(): String? = CIVIC.firstNotNullOfOrNull { app ->
        runCatching {
            context.contentResolver.query(Uri.parse("content://$app.tank/range"), null, null, null, null)?.use { c ->
                fun miles(i: Int) = if (c.isNull(i)) null else c.getInt(i)
                if (c.moveToFirst()) tankWords(miles(0), miles(1)) else null
            }
        }.getOrNull()
    }

    // --- Fetching ---------------------------------------------------------------------------------

    /** Asks for whatever has gone stale. True when something new came back. */
    suspend fun fetch(now: Instant): Boolean = coroutineScope {
        listOf(
            async { if (due("weather", weatherEvery(now), now)) fetchWeather(now) else false },
            async { if (due("station", Duration.ofMinutes(10), now)) fetchReading(now) else false },
            async { if (due("alerts", Duration.ofMinutes(10), now)) fetchAlerts(now) else false },
            async { if (due("game", gameEvery(now), now)) fetchGame(now) else false },
            async { if (BuildConfig.AIR_TOKEN.isNotEmpty() && due("air", Duration.ofMinutes(15), now)) fetchAir(now) else false }
        ).awaitAll().any { it }
    }

    /** For the weather screen: the forecast and the warnings, unless they were asked for moments ago. */
    suspend fun fetchSky(now: Instant): Boolean = coroutineScope {
        val every = Duration.ofMinutes(2)
        listOf(
            async { if (due("weather", every, now)) fetchWeather(now) else false },
            async { if (due("station", every, now)) fetchReading(now) else false },
            async { if (due("alerts", every, now)) fetchAlerts(now) else false }
        ).awaitAll().any { it }
    }

    /** A try counts even if it fails, so a dead connection is not hammered every minute. */
    private fun due(what: String, every: Duration, now: Instant): Boolean {
        val ago = now.toEpochMilli() - prefs.getLong("tried-$what", 0)
        if (ago in 0 until every.toMillis()) return false
        prefs.edit().putLong("tried-$what", now.toEpochMilli()).apply()
        return true
    }

    /** Forgets when things were last tried, so the next [fetch] asks for everything. */
    fun askAgain() = prefs.edit().remove("tried-weather").remove("tried-alerts").remove("tried-station").remove("tried-game").remove("tried-air").apply()

    private fun weatherEvery(now: Instant) = Duration.ofMinutes(if (weather()?.at(now) == null) 2 else 30)

    private fun gameEvery(now: Instant): Duration {
        val g = game() ?: return Duration.ofHours(1)
        val started = now > g.kickoff && now < g.kickoff.plus(Duration.ofHours(6))
        return when {
            g.phase == Phase.LIVE || (g.phase == Phase.BEFORE && started) -> Duration.ofSeconds(25)
            g.phase == Phase.BEFORE && now > g.kickoff.minus(Duration.ofHours(1)) -> Duration.ofMinutes(5)
            else -> Duration.ofHours(3)
        }
    }

    private suspend fun fetchWeather(now: Instant): Boolean {
        val here = place() ?: return false
        // The forecast square changes only when he does, so its address is kept.
        val known = prefs.getString("gridFor", null) == here && town() != null
        val point = if (known) null else json("https://api.weather.gov/points/$here")?.optJSONObject("properties") ?: return false
        val url = (if (point == null) prefs.getString("grid", null) else point.optString("forecastHourly").ifEmpty { null }) ?: return false
        val town = if (point == null) town() else point.optJSONObject("relativeLocation")?.optJSONObject("properties")?.optString("city").orEmpty()
        val forecast = json(url) ?: return false
        val fresh = runCatching { Weather.parse(forecast, now) }.getOrNull()?.takeIf { it.hours.isNotEmpty() } ?: return false
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        prefs.edit().putString("gridFor", here).putString("grid", url).putString("town", town)
            .putString("weather", forecast.toString()).putLong("weatherAt", now.toEpochMilli())
            .putString("highDay", "$today").putInt("high", fresh.high(today, zone, highSoFar(today)) ?: 0).apply()
        return true
    }

    /** The nearest station with something to say. Beyond [NEAR] meters the hills make it another place's weather. */
    private suspend fun fetchReading(now: Instant): Boolean {
        val here = place() ?: return false
        if (prefs.getString("stationsFor", null) != here) {
            val url = json("https://api.weather.gov/points/$here")?.optJSONObject("properties")?.optString("observationStations")?.ifEmpty { null } ?: return false
            val all = json(url)?.optJSONArray("features") ?: return false
            val near = (0 until all.length()).map { all.getJSONObject(it).getJSONObject("properties") }
                .filter { (it.optJSONObject("distance")?.optDouble("value") ?: 0.0) < NEAR }.take(3)
            prefs.edit().putString("stationsFor", here).putString("stations", near.joinToString("\n") { "${it.getString("stationIdentifier")}\t${it.optString("name")}" }).apply()
        }
        for (line in prefs.getString("stations", "").orEmpty().lines().filter { it.isNotBlank() }) {
            val (id, name) = line.split("\t", limit = 2)
            val found = json("https://api.weather.gov/stations/$id/observations?limit=6") ?: continue
            if (runCatching { Reading.parse(found, name) }.getOrNull()?.fresh(now) != true) continue
            prefs.edit().putString("reading", found.toString()).putString("readingPlace", name).apply()
            return true
        }
        return false
    }

    private suspend fun fetchAlerts(now: Instant): Boolean {
        val here = place() ?: return false
        val found = json("https://api.weather.gov/alerts/active?point=$here") ?: return false
        if (runCatching { Alert.parse(found, now) }.isFailure) return false
        prefs.edit().putString("alerts", found.toString()).putLong("alertsAt", now.toEpochMilli()).apply()
        return true
    }

    private suspend fun fetchGame(now: Instant): Boolean {
        val known = game()
        val following = known != null && known.phase != Phase.FINAL && now > known.kickoff.minus(Duration.ofHours(1))
        val id = if (following) known!!.id else json("$ESPN/teams/${Game.BENGALS}")?.let(Game::nextId) ?: return false
        val event = json("$ESPN/scoreboard/$id") ?: return false
        if (runCatching { Game.parse(event) }.isFailure) return false
        prefs.edit().putString("game", event.toString()).apply()
        return true
    }

    private suspend fun fetchAir(now: Instant): Boolean {
        val reading = AirGradientClient.fetchCurrentReading(BuildConfig.AIR_TOKEN, BuildConfig.AIR_SERIAL, now.toEpochMilli()) ?: return false
        AirQualityCache.save(context, reading)
        return true
    }

    /** Where the phone is, to about a kilometer, as the Weather Service wants it. The last place known if it will not say. */
    private suspend fun place(): String? {
        val saved = prefs.getString("place", null)
        if (!may(Manifest.permission.ACCESS_COARSE_LOCATION)) return saved
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull { manager.hasProvider(it) } ?: return saved
        val found = runCatching {
            val last = manager.getLastKnownLocation(provider)
            if (last != null && System.currentTimeMillis() - last.time < 20 * 60_000) last else current(manager, provider) ?: last
        }.getOrNull() ?: return saved
        return String.format(Locale.US, "%.2f,%.2f", found.latitude, found.longitude).also { prefs.edit().putString("place", it).apply() }
    }

    private suspend fun current(manager: LocationManager, provider: String): Location? = withTimeoutOrNull(4000) {
        suspendCancellableCoroutine { wait ->
            val stop = CancellationSignal()
            wait.invokeOnCancellation { stop.cancel() }
            try {
                manager.getCurrentLocation(provider, stop, context.mainExecutor) { if (wait.isActive) wait.resume(it) }
            } catch (e: SecurityException) {
                if (wait.isActive) wait.resume(null)
            }
        }
    }

    private suspend fun json(url: String): JSONObject? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                // The Weather Service refuses callers that do not name themselves.
                setRequestProperty("User-Agent", "my-day-card")
            }
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            // Not the address: it holds the location.
            Log.w(TAG, "${URL(url).host}: ${e.javaClass.simpleName}")
            null
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val TAG = "MyDay"
        private const val NEAR = 15_000.0
        private const val ESPN = "https://site.api.espn.com/apis/site/v2/sports/football/nfl"
        fun tankWords(toE: Int?, toDry: Int?): String? = when {
            toE != null && toE <= 0 -> "on E"
            toE != null -> "$toE mi"
            toDry != null -> "$toDry mi"
            else -> null
        }

        val CIVIC = listOf("com.shieldrj.civic5mt.dev", "com.shieldrj.civic5mt")
    }
}
