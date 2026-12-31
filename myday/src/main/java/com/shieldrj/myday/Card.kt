package com.shieldrj.myday

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.CalendarContract
import android.util.Log
import android.util.TypedValue
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt

/** The home screen card. */
class CardProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Card.refresh(context, goAsync(), force = true)
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        Card.refresh(context, goAsync(), force = true)
    override fun onDisabled(context: Context) = Card.disarm(context)
}

/** The minute tick, and whatever else makes the card out of date. */
class TickReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) =
        Card.refresh(context, goAsync(), force = intent.action != Card.TICK)
}

object Card {
    const val TICK = "com.shieldrj.myday.TICK"
    private const val CALENDAR = "com.google.android.calendar"
    private val scope = CoroutineScope(Dispatchers.Default)
    private val oneAtATime = Mutex()

    /** What is on the home screen now, so that a tick that changes nothing costs nothing. */
    private var shown: Any? = null
    private var wasUnsure = false

    fun refresh(context: Context, pending: BroadcastReceiver.PendingResult?, force: Boolean) {
        val app = context.applicationContext
        scope.launch {
            try {
                oneAtATime.withLock {
                    val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, CardProvider::class.java))
                    if (ids.isEmpty()) return@withLock
                    val data = Data(app)
                    // First, so that a failure further on cannot stop the clock.
                    arm(app, data.game())
                    if (force) shown = null
                    draw(app, data, ids, asked = false)
                    withTimeoutOrNull(8500) { data.fetch(Instant.now()) }
                    draw(app, data, ids, asked = true)
                }
            } catch (e: Exception) {
                Log.e(Data.TAG, "Refresh failed", e)
            } finally {
                pending?.finish()
            }
        }
    }

    /**
     * The next minute, or half a minute during a game. RTC, not RTC_WAKEUP: with the phone asleep nobody sees
     * the card, so the alarm waits and fires the moment the phone wakes.
     */
    private fun arm(context: Context, game: Game?) {
        val now = System.currentTimeMillis()
        val at = if (game?.phase == Phase.LIVE) now + 30_000 else (now / 60_000 + 1) * 60_000 + 200
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC, at, tick(context)) else alarms.set(AlarmManager.RTC, at, tick(context))
    }

    fun disarm(context: Context) = context.getSystemService(AlarmManager::class.java).cancel(tick(context))

    private fun tick(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(TICK).setClass(context, TickReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    /** [asked] is false before the fetch. A phone waking up has old warnings for a moment, which is no reason for a "?". */
    private fun draw(context: Context, data: Data, ids: IntArray, asked: Boolean) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val weather = data.weather()
        val hour = weather?.now(now, data.reading())
        val events = data.events(now)
        val moment = Moment.of(now.atZone(zone), events, data.game(), hour)
        val sky = hour?.let { data.sky(weather, it, now, zone) }?.let { it.copy(unsure = it.unsure && (asked || wasUnsure)) }
        wasUnsure = sky?.unsure == true
        val lines = Agenda.lines(events, now, zone)
        val air = data.air()?.takeIf { it.isFreshEnoughForComplication(now.toEpochMilli()) }
        val foot = listOf(
            data.tank()?.let { "Tank $it" } ?: "Tank –",
            air?.let { "Home air ${it.formattedPm25()} ${it.pm25Level().label.lowercase()}" } ?: "Home air –",
            weather?.rain(now, zone) ?: "Rain –"
        )
        val calendar = data.may(android.Manifest.permission.READ_CALENDAR)
        val open = Mountains.show(context, moment.theme)
        val signature = listOf(moment.copy(at = moment.at?.let { (it * 40).roundToInt() / 40f }), sky, lines, foot, calendar, open, ids.toList())
        if (signature == shown) return
        val poster = Poster(context)
        val manager = AppWidgetManager.getInstance(context)
        for (id in ids) manager.updateAppWidget(id, views(context, manager.getAppWidgetOptions(id), poster, moment, sky, lines, foot, calendar, open))
        shown = signature
    }

    private fun views(
        context: Context, size: Bundle, poster: Poster, moment: Moment, sky: SkyNow?,
        lines: List<Line>, foot: List<String>, calendar: Boolean, open: Boolean
    ): RemoteViews {
        // One UI lays a card out larger than the space it has and then shrinks it, so everything is sized by the width given.
        val width = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 100 } ?: 342
        val k = width / Poster.W
        // At three rows tall the full picture leaves room for only two events, so a short card gets a short picture.
        val height = size.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val short = height > 0 && height / k < 330
        val dp = TypedValue.COMPLEX_UNIT_DIP
        return RemoteViews(context.packageName, R.layout.card).apply {
            setInt(android.R.id.background, "setBackgroundResource", if (open) 0 else R.drawable.card)
            setViewLayoutHeight(R.id.hero, Poster.height(short) * k, dp)
            setImageViewBitmap(R.id.poster, poster.draw(moment, sky, short = short, open = open))
            setContentDescription(
                R.id.poster,
                listOfNotNull(moment.top, moment.big, moment.first, moment.second, sky?.let { "${it.temp} degrees, ${it.words}" }, if (sky?.alert == true) "Weather warning in effect" else if (sky?.unsure == true) "Could not check for weather warnings" else null).joinToString(". ")
            )
            val rows = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(false).setViewTypeCount(1)
            val shownLines = if (calendar) lines else listOf(Line("", "Tap the poster to finish setup", "", null))
            shownLines.forEachIndexed { i, line -> rows.addItem(i.toLong(), row(context, line, k, open)) }
            setRemoteAdapter(R.id.list, rows.build())
            setPendingIntentTemplate(
                R.id.list,
                // Mutable so that each row can fill in its own event; the package keeps it from going anywhere else.
                PendingIntent.getActivity(context, 1, Intent(Intent.ACTION_VIEW).setPackage(CALENDAR), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            // With no box to stay inside, the words line up with the edges of the app icons below.
            val side = px(context, (if (open) Poster.EDGE else 18f) * k)
            setViewPadding(R.id.list, side, px(context, (if (short) 5 else 9) * k), side, 0)
            setViewPadding(R.id.foot, side, px(context, 4 * k), side, px(context, (if (short) 11 else 13) * k))
            listOf(R.id.tank, R.id.air, R.id.rain).forEachIndexed { i, view ->
                setTextViewText(view, foot[i])
                setTextViewTextSize(view, dp, 13f * k)
            }
            val weather = Intent(context, WeatherActivity::class.java)
            open(context, R.id.tapSky, 2, weather)
            open(context, R.id.tapSkyWords, 2, weather)
            open(context, R.id.rain, 2, weather)
            open(context, R.id.tapAdd, 3, Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).setPackage(CALENDAR))
            open(context, R.id.tapMain, 4, Intent(context, MainActivity::class.java))
            Data.CIVIC.firstNotNullOfOrNull { context.packageManager.getLaunchIntentForPackage(it) }?.let {
                open(context, R.id.tank, 5, it.putExtra("open_screen", "fuel"))
            }
        }
    }

    private fun row(context: Context, line: Line, k: Float, open: Boolean) = RemoteViews(context.packageName, R.layout.row).apply {
        val dp = TypedValue.COMPLEX_UNIT_DIP
        setTextViewText(R.id.day, line.day)
        setTextViewText(R.id.title, line.title)
        setTextViewText(R.id.time, line.time)
        // The card's own red and grey are for its black box. On a colored sky they disappear.
        if (open) {
            setTextColor(R.id.day, 0xFFFFD9A0.toInt())
            setTextColor(R.id.time, 0xFFFFE9CC.toInt())
        }
        for (view in listOf(R.id.day, R.id.title, R.id.time)) setTextViewTextSize(view, dp, 14f * k)
        setViewLayoutWidth(R.id.day, 56 * k, dp)
        setViewPadding(R.id.row, 0, px(context, (if (line.day.isEmpty()) 1f else 4f) * k), 0, px(context, 1f * k))
        val open = Intent()
        if (line.event != null) {
            open.setData(ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, line.event.id))
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, line.event.begin.toEpochMilli())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, line.event.end.toEpochMilli())
        } else {
            open.setData(CalendarContract.CONTENT_URI.buildUpon().appendPath("time").appendPath("${System.currentTimeMillis()}").build())
        }
        setOnClickFillInIntent(R.id.row, open)
    }

    private fun RemoteViews.open(context: Context, view: Int, code: Int, intent: Intent) = setOnClickPendingIntent(
        view, PendingIntent.getActivity(context, code, intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    )

    private fun px(context: Context, dp: Float) = (dp * context.resources.displayMetrics.density).roundToInt()
}
