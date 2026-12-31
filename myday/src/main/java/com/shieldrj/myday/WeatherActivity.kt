package com.shieldrj.myday

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The full forecast: warnings first, then the next day by the hour, then the week. */
class WeatherActivity : Activity() {
    private lateinit var bar: View
    private lateinit var page: LinearLayout
    private var asking: Job? = null

    /** Warnings he has opened, so that fresh data does not close them. */
    private val open = mutableSetOf<String>()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        bar = View(this)
        page = column()
        setContentView(column().apply {
            setBackgroundColor(BLACK)
            addView(bar, LinearLayout.LayoutParams(MATCH, 0))
            addView(ScrollView(context).apply { addView(page) }, LinearLayout.LayoutParams(MATCH, 0, 1f))
            setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                bar.layoutParams = LinearLayout.LayoutParams(MATCH, bars.top)
                setPadding(bars.left, 0, bars.right, 0)
                page.setPadding(0, 0, 0, bars.bottom + dp(16))
                insets
            }
        })
    }

    override fun onStart() {
        super.onStart()
        show()
        asking = CoroutineScope(Dispatchers.Main).launch {
            val data = Data(applicationContext)
            val fresh = withContext(Dispatchers.Default) { data.fetchSky(Instant.now()) }
            show()
            if (fresh) Card.refresh(applicationContext, null, force = true)
        }
    }

    override fun onStop() {
        super.onStop()
        asking?.cancel()
    }

    private fun show() {
        val data = Data(this)
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val here = now.atZone(zone)
        val today = here.toLocalDate()
        val weather = data.weather()
        val reading = data.reading()?.takeIf { it.fresh(now) }
        val hour = weather?.now(now, reading)
        val poster = Poster(this)
        page.removeAllViews()

        if (weather != null && hour != null) {
            val sky = data.sky(weather, hour, now, zone)
            val top = data.town()?.ifEmpty { null }?.let { "Near $it" } ?: here.format(DATE)
            val lines = listOf("Rain ${hour.rain}% this hour", "Wind ${hour.wind}")
            bar.setBackgroundColor(Poster.ground(Poster.theme(sky)))
            page.addView(ImageView(this).apply {
                val wide = resources.displayMetrics.widthPixels
                setImageBitmap(poster.forecast(top, here.toLocalTime().toSecondOfDay() / 3600f, sky, lines, wide))
                adjustViewBounds = true
                contentDescription = "$top. ${sky.temp} degrees, ${sky.words}. High ${sky.high}, low ${sky.low}. ${lines.joinToString(". ")}"
            })
        } else {
            title("Weather")
            words("No forecast yet. Check your connection, then open this again.", 16f, CREAM)
        }

        warnings(data, now, zone)

        if (weather != null && hour != null) {
            title("Next 24 hours")
            hours(listOf(hour) + weather.next(now, 24).drop(1), zone, poster)
            title("This week")
            for (day in weather.week(today, zone)) page.addView(day(day, poster))
        }

        page.addView(Button(this).apply {
            text = "Google"
            isAllCaps = false
            textSize = 16f
            typeface = resources.getFont(R.font.golos_bold)
            setTextColor(BLACK)
            background = plate(CREAM)
            minHeight = dp(48)
            contentDescription = "Open the weather on Google"
            setOnClickListener { google() }
        }, LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(20), dp(24), dp(20), dp(8)) })
        if (reading != null && hour != null) words("${reading.temp}° measured at ${reading.place}, ${Alert.clock(reading.at, zone)}", 14f, SOFT)
        words(
            (weather?.let { "Forecast from ${it.source}, updated ${Alert.clock(it.fetched, zone)}" } ?: "Forecast from the National Weather Service"), 14f, SOFT
        )
    }

    // --- Warnings -----------------------------------------------------------------------------------

    private fun warnings(data: Data, now: Instant, zone: ZoneId) {
        val alerts = data.alerts(now)
        val checked = data.alertsChecked()
        // Silence must never pass for safety: say when the last check was, and when there was none.
        val old = Duration.between(checked, now) > Duration.ofMinutes(30)
        alerts?.forEach { page.addView(warning(it, now, zone)) }
        val note = when {
            !data.warned() -> "Weather warnings are only available in the United States."
            alerts == null -> "Could not check for weather warnings."
            old -> "Weather warnings were last checked at ${Alert.clock(checked, zone)}."
            alerts.isEmpty() -> "No weather warnings here."
            else -> return
        }
        words(note, 15f, if (data.warned() && (alerts == null || old)) YELLOW else SOFT)
    }

    private fun warning(alert: Alert, now: Instant, zone: ZoneId): View {
        val ink = if (alert.urgent) CREAM else BLACK
        val key = alert.event + alert.from
        val more = label(alert.text, 15f, ink, R.font.golos_semibold).apply { setPadding(0, dp(10), 0, 0); setLineSpacing(0f, 1.15f) }
        val hint = label("", 14f, ink, R.font.golos_bold).apply { setPadding(0, dp(8), 0, 0) }
        return column().apply {
            background = plate(if (alert.urgent) RED else YELLOW)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { setMargins(dp(20), dp(14), dp(20), 0) }
            addView(label(alert.event, 20f, ink, R.font.russo_one))
            addView(label(alert.time(now, zone), 15f, ink, R.font.golos_semibold).apply { setPadding(0, dp(3), 0, 0) })
            addView(more)
            addView(hint)
            fun set() {
                more.visibility = if (key in open) View.VISIBLE else View.GONE
                hint.text = if (key in open) "Show less" else "Show details"
            }
            set()
            setOnClickListener { if (!open.remove(key)) open.add(key); set() }
        }
    }

    // --- Forecast -----------------------------------------------------------------------------------

    private fun hours(hours: List<Hour>, zone: ZoneId, poster: Poster) {
        val row = LinearLayout(this).apply { setPadding(dp(12), 0, dp(12), 0) }
        hours.forEachIndexed { i, h ->
            val name = if (i == 0) "Now" else h.start.atZone(zone).format(HOUR)
            row.addView(column().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                minimumWidth = dp(62)
                addView(middle(label(name, 14f, SOFT, R.font.golos_semibold)))
                addView(picture(poster, h.sky, h.day, 40))
                addView(middle(label("${h.temp}°", 18f, CREAM, R.font.golos_bold)))
                addView(middle(label(if (h.rain >= 10) "${h.rain}%" else " ", 14f, BLUE, R.font.golos_semibold)))
                contentDescription = "$name, ${h.temp} degrees, ${h.words}, rain ${h.rain} percent"
            })
        }
        page.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) })
    }

    private fun day(d: Day, poster: Poster) = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), dp(5), dp(20), dp(5))
        val name = d.date.format(DAY)
        addView(label(name, 16f, CREAM, R.font.golos_bold), LinearLayout.LayoutParams(dp(48), WRAP))
        addView(picture(poster, d.sky, true, 36))
        addView(label(d.words, 15f, CREAM, R.font.golos_semibold).apply { setPadding(dp(10), 0, dp(6), 0) }, LinearLayout.LayoutParams(0, WRAP, 1f))
        addView(label(if (d.rain >= 10) "${d.rain}%" else "", 14f, BLUE, R.font.golos_semibold).apply { gravity = Gravity.END })
        addView(label("${d.high}°", 16f, CREAM, R.font.golos_bold).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(48), WRAP))
        addView(label("${d.low}°", 16f, SOFT, R.font.golos_semibold).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(dp(42), WRAP))
        contentDescription = "$name, ${d.words}, high ${d.high}, low ${d.low}, rain ${d.rain} percent"
    }

    /** Google's app shows the weather better than a browser does, and it knows the place. The browser is the spare. */
    private fun google() {
        val ways = listOf(
            Intent(Intent.ACTION_MAIN).setClassName("com.google.android.googlequicksearchbox", "com.google.android.apps.search.weather.WeatherExportedActivity"),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=weather"))
        )
        for (way in ways) try {
            return startActivity(way.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            continue
        } catch (e: SecurityException) {
            continue
        }
    }

    // --- Pieces -------------------------------------------------------------------------------------

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun title(s: String) = page.addView(label(s, 20f, CREAM, R.font.russo_one).apply { setPadding(dp(20), dp(26), dp(20), dp(8)); isAccessibilityHeading = true })
    private fun words(s: String, size: Float, ink: Int) = page.addView(label(s, size, ink, R.font.golos_semibold).apply { setPadding(dp(20), dp(12), dp(20), 0) })
    private fun label(s: String, size: Float, ink: Int, face: Int) = TextView(this).apply { text = s; textSize = size; setTextColor(ink); typeface = resources.getFont(face) }
    private fun middle(t: TextView) = t.apply { gravity = Gravity.CENTER }
    private fun picture(poster: Poster, sky: Sky, day: Boolean, size: Int) = ImageView(this).apply {
        setImageBitmap(poster.icon(sky, day, dp(size)))
        layoutParams = LinearLayout.LayoutParams(dp(size), dp(size)).apply { setMargins(0, dp(4), 0, dp(4)) }
    }
    private fun plate(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private companion object {
        const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
        const val BLACK = 0xFF14110F.toInt()
        const val CREAM = 0xFFFFF4DF.toInt()
        const val SOFT = 0xFFB9AF9C.toInt()
        const val BLUE = 0xFF9FD8EA.toInt()
        const val YELLOW = 0xFFFFC72C.toInt()
        const val RED = 0xFFC3271A.toInt()
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d")
        val DAY: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE")
        val HOUR: DateTimeFormatter = DateTimeFormatter.ofPattern("h a")
    }
}
