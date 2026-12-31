package com.shieldrj.myday

import android.Manifest
import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Setup: what the card needs, one button each, and what it looks like at other times. */
class MainActivity : Activity() {
    private lateinit var page: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF14110F.toInt())
            addView(page)
            setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                setPadding(0, bars.top, 0, bars.bottom)
                page.setPadding(dp(20), dp(20), dp(20), dp(20))
                insets
            }
        })
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        Data(this).askAgain()
        Card.refresh(this, null, force = true)
        show()
    }

    private fun show() {
        page.removeAllViews()
        val data = Data(this)
        val manager = getSystemService(AppWidgetManager::class.java)
        val card = ComponentName(this, CardProvider::class.java)
        text("My Day", 32f)
        step(data.may(Manifest.permission.READ_CALENDAR), "Your events", "Allow calendar") {
            requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1)
        }
        val here = data.may(Manifest.permission.ACCESS_COARSE_LOCATION)
        step(here, "Weather where you are", "Allow approximate location") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION), 2)
        }
        if (here) step(data.may(Manifest.permission.ACCESS_BACKGROUND_LOCATION), "Weather that follows you when you go out", "Choose Allow all the time") {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 3)
        }
        step(manager.getAppWidgetIds(card).isNotEmpty(), "The card on your home screen", "Add the card") {
            manager.requestPinAppWidget(card, null, null)
        }
        val up = Mountains.isUp(this)
        step(up, "The mountains behind the card", "Use the mountain wallpaper") {
            Mountains.turnOn(this)
            Card.refresh(this, null, force = true)
            page.postDelayed({ show() }, 4000)
        }
        text(if (up) "The wallpaper changes color with the weather. To stop it, choose any other wallpaper in your phone's settings. The card gets its box back." else "This replaces your home screen wallpaper. Your lock screen stays the same.", 14f)
        text("Your approximate location goes only to the National Weather Service, to ask for the forecast. Outside the United States it goes to Open-Meteo instead. Your calendar stays on this phone.", 14f)
        text("At other times", 22f)
        val poster = Poster(this)
        for ((moment, sky) in Samples.all) page.addView(ImageView(this).apply {
            setImageBitmap(if (up) scene(poster, moment, sky) else poster.draw(moment, sky, 1026))
            adjustViewBounds = true
            contentDescription = "Sample: ${moment.big} ${moment.first}"
            setPadding(0, dp(8), 0, dp(8))
        })
        text("These are samples.", 14f)
    }

    /** The top half of the home screen, half size, as it looks with the card on the mountains. */
    private fun scene(poster: Poster, moment: Moment, sky: SkyNow): Bitmap {
        val whole = Mountains.draw(moment.theme, 720, 1560)
        Canvas(whole).drawBitmap(poster.draw(moment, sky, 634, short = true, open = true), 43f, 122f, null)
        return Bitmap.createBitmap(whole, 0, 0, 720, 900)
    }

    private fun step(done: Boolean, what: String, button: String, act: () -> Unit) {
        text(if (done) "✓  $what" else what, 17f)
        if (!done) page.addView(Button(this).apply {
            text = button
            isAllCaps = false
            textSize = 16f
            minHeight = dp(48)
            setOnClickListener { act() }
        })
    }

    private fun text(words: String, size: Float) = page.addView(TextView(this).apply {
        text = words
        textSize = size
        setTextColor(Color.rgb(246, 236, 216))
        if (size > 20f) typeface = resources.getFont(R.font.russo_one)
        setPadding(0, dp(12), 0, dp(4))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    })

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
}

object Samples {
    private val bells = listOf("8", "1", "2", "N", "3", "4", "A", "L", "5", "6", "Out")
    val all = listOf(
        Moment(Theme.RED, "Tue, Jan 12", "39 min", "left in Period 3", "Period 4 at 11:40", bells, 4.3f) to SkyNow(71, "Sunny", Sky.CLEAR, true, 78, 52),
        Moment(Theme.RED, "Wed, Jan 13", "12 min", "to Period 6", "at 2:35", bells, 8.8f) to SkyNow(68, "Partly sunny", Sky.PARTLY, true, 72, 50),
        Moment(Theme.NIGHT, "Tue, Jan 12", "Done", "for today", "School tomorrow", Moment.WEEK, 1.7f) to SkyNow(63, "Partly cloudy", Sky.PARTLY, false, 78, 52),
        Moment(Theme.RAIN, "Thu, Dec 31", "7h 55m", "to kickoff", "Ravens, 5:15 PM", Moment.WEEK, 3.4f) to SkyNow(57, "Thunderstorms", Sky.STORM, true, 61, 48),
        Moment(Theme.GAME, "Bengals, 3rd 8:03", "17–14", "Bengals lead", "2nd & 6, BAL 34", listOf("CIN", "20", "40", "40", "20", "BAL"), 3.3f, true) to SkyNow(55, "Mostly cloudy", Sky.CLOUDY, false, 61, 48)
    )
}
