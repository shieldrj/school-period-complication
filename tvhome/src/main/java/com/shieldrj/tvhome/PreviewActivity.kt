package com.shieldrj.tvhome

import android.app.Activity
import android.os.Bundle
import android.widget.ImageView
import android.widget.LinearLayout
import com.shieldrj.myday.Sky

/** Made-up days at different hours, two to a screen: "-e page 1" shows the next two. */
class PreviewActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val rows = listOf(Row("9:00", "Coffee with Sam", true), Row("1:30", "Dentist", true), Row("7:30 PM", "A dinner with a very long name that will not fit", true), Row("Sat All day", "Beach", false))
        val day = Board("66°", "Sunny", "High 68°", "", listOf("12 PM" to "64", "2 PM" to "67", "4 PM" to "65", "6 PM" to "59", "8 PM" to "55"),
            "Today, Thursday Dec 31", rows, "", "Next Bengals game", "Sunday 10:00 AM", "vs Ravens", "Dolby", Sky.CLEAR)
        val pages = listOf(
            day to Sun(40.0, false), day.copy(words = "Partly cloudy", sky = Sky.PARTLY) to Sun(1.0, false),
            day.copy(temp = "54°", words = "Clear", high = "Low 49°", gameTop = "Bengals, 3rd 8:03", gameBig = "CIN 17, BAL 14", gameLow = "2nd & 6, BAL 34", sound = "Stereo") to Sun(-30.0, false),
            day.copy(words = "Rain", sky = Sky.RAIN, alert = "Flood Watch", rows = rows.take(3), more = "3 more today") to Sun(30.0, true),
            day.copy(temp = "101°") to Sun(1.0, true), day.copy(words = "Cloudy", sky = Sky.CLOUDY) to Sun(6.0, false)
        )
        val page = intent.getStringExtra("page")?.toIntOrNull() ?: 0
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            pages.drop(page * 2).take(2).forEach { (b, s) ->
                addView(ImageView(context).apply { setImageBitmap(Scene.draw(b, s)); scaleType = ImageView.ScaleType.FIT_XY }, LinearLayout.LayoutParams(Scene.WIDTH, Scene.HEIGHT).apply { bottomMargin = 10; topMargin = -60 })
            }
        })
    }
}
