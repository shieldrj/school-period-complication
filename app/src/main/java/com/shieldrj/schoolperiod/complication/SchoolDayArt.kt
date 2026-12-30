package com.shieldrj.schoolperiod.complication

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.Icon
import com.shieldrj.schoolperiod.R
import com.shieldrj.schoolperiod.engine.SchoolDay
import com.shieldrj.schoolperiod.model.BellPeriod
import java.io.ByteArrayOutputStream
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The two pictures of the day. They are drawn in the 480 x 480 coordinates of the watch faces,
 * then cut to the slot each face gives them, so a size here must match that face's
 * watchface.xml (its tests check the slot).
 */
internal object SchoolDayArt {

    private val GREEN = Color.parseColor("#28A35C")
    private val GOLD = Color.parseColor("#FFC72C")

    /** Next Stop: a line with one stop for each block. The face draws the moving train on top. */
    fun map(context: Context, day: SchoolDay): Icon = picture(30f, 222f, 420, 68) { canvas ->
        val left = 56f
        val right = 424f
        val y = 242f
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 9f
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#33443A")
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = context.resources.getFont(R.font.golos_semibold)
            textAlign = Paint.Align.CENTER
            textSize = 22f
        }
        canvas.drawLine(left, y, right, y, line)
        if (day.periods.isEmpty()) {
            text.color = Color.parseColor("#A3B3A9")
            canvas.drawText("No school today", 240f, y + 38f, text)
            return@picture
        }

        fun x(stop: Int) = left + (right - left) * stop / day.periods.lastIndex
        if (day.reached > 0) {
            line.color = GREEN
            canvas.drawLine(left, y, x(day.reached), y, line)
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3.5f
        }
        day.periods.forEachIndexed { i, period ->
            val done = i <= day.reached
            val radius = if (SchoolDay.isClass(period)) 9f else 7f
            fill.color = if (done) GREEN else Color.BLACK
            rim.color = if (done) GREEN else Color.parseColor("#8FA197")
            canvas.drawCircle(x(i), y, radius, fill)
            canvas.drawCircle(x(i), y, radius, rim)
            text.textSize = if (period.isEdge) 20f else 22f
            text.color = when {
                i == day.current -> GOLD
                done -> Color.parseColor("#7D8F84")
                else -> Color.parseColor("#DFE7E2")
            }
            canvas.drawText(SchoolDay.stopLabel(period, isFirst = i == 0), x(i), y + 38f, text)
        }
    }

    /** Foothills: the class periods as arcs along the sun's path. The face draws the sun. */
    fun sky(day: SchoolDay): Icon = picture(30f, 44f, 420, 190) { canvas ->
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 7f
            strokeCap = Paint.Cap.ROUND
        }
        day.periods.forEachIndexed { i, period ->
            if (!SchoolDay.isClass(period)) return@forEachIndexed
            stroke.color = when {
                i == day.current -> Color.WHITE
                i <= day.reached -> Color.argb(64, 18, 69, 58)
                else -> Color.argb(204, 18, 69, 58)
            }
            canvas.drawPath(arc(period), stroke)
        }
    }

    /** The sun rises at 8:00 and sets at 4:30. Foothills moves it with the same numbers. */
    private fun arc(period: BellPeriod): Path {
        fun along(time: LocalTime) = (time.toSecondOfDay() / 60f - 480f) / 510f
        val from = along(period.startTime)
        val to = along(period.endTime)
        val path = Path()
        for (step in 0..16) {
            val angle = PI * (from + (to - from) * step / 16f)
            val px = (240 - 186 * cos(angle)).toFloat()
            val py = (222 - 164 * sin(angle)).toFloat()
            if (step == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        return path
    }

    private fun picture(x: Float, y: Float, width: Int, height: Int, draw: (Canvas) -> Unit): Icon {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply { translate(-x, -y) }.let(draw)
        // As a PNG it is a few kilobytes on its way to the watch face, not a few hundred.
        val png = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)
        bitmap.recycle()
        return Icon.createWithData(png.toByteArray(), 0, png.size())
    }
}
