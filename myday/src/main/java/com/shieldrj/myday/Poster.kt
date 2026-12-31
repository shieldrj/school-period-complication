package com.shieldrj.myday

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** What the poster says about the weather. */
data class SkyNow(val temp: Int, val words: String, val sky: Sky, val day: Boolean, val high: Int?, val low: Int?, val alert: Boolean = false, val unsure: Boolean = false)

/** Draws the picture at the top of the card. All places are on a 342 x 200 sheet, scaled to fit. */
class Poster(context: Context) {
    private val display: Typeface = context.resources.getFont(R.font.russo_one)
    private val bold: Typeface = context.resources.getFont(R.font.golos_bold)
    private val semi: Typeface = context.resources.getFont(R.font.golos_semibold)

    /** [open] leaves the ground out, for a card that sits on the [Mountains] wallpaper. */
    fun draw(m: Moment, sky: SkyNow?, width: Int = 1265, short: Boolean = false, open: Boolean = false): Bitmap = sheet(m, sky, width, short, open) { c, ink ->
        val lines = if (sky == null) listOf("No weather yet", "") else listOf("${sky.temp}° ${sky.words}", range(sky))
        words(c, m, lines, if (sky?.alert == true) "!" else if (sky?.unsure == true) "?" else null, ink, if (short) SHORT else TALL, wide = open, plus = true)
    }

    /** The top of the weather screen: the same picture, with the satellite going around the day's 24 hours. */
    fun forecast(top: String, hour: Float, sky: SkyNow, lines: List<String>, width: Int): Bitmap {
        val m = Moment(theme(sky), top, "${sky.temp}°", sky.words, range(sky), HOURS, hour / 3f)
        return sheet(m, sky, width, false, false) { c, ink -> words(c, m, lines, null, ink, TALL) }
    }

    /** One small picture of the sky, for the lists on the weather screen. */
    fun icon(sky: Sky, day: Boolean, size: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(size / 84f, size / 84f)
        c.translate(42f - CX, 42f - CY)
        weather(c, SkyNow(0, "", sky, day, null, null), BLACK, Theme.RED)
        return bitmap
    }

    private fun range(sky: SkyNow) = listOfNotNull(sky.high?.let { "High $it°" }, sky.low?.let { "Low $it°" }).joinToString("  ")

    private fun sheet(m: Moment, sky: SkyNow?, width: Int, short: Boolean, open: Boolean, rest: (Canvas, Int) -> Unit): Bitmap {
        val k = width / W
        val bitmap = Bitmap.createBitmap(width, (height(short) * k).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(k, k)
        val ground = if (open) Mountains.sky(m.theme) else ground(m.theme)
        val ink = if (m.theme == Theme.GAME && !open) BLACK else CREAM
        if (!open) c.drawColor(ground)
        if (!open) c.drawPath(Path().apply { moveTo(W, 0f); lineTo(150f, height(short)); lineTo(W, height(short)); close() }, fill(0x21000000))
        c.save()
        val size = if (short) (if (open) 0.82f else SMALL) else 1f
        // An open card is as wide as the row of icons, so the orbit goes to its right edge.
        c.translate((if (open) W - 2f - (ORBIT + 22f) * size else if (short) 236f else CX) - CX * size, (if (short) 77f else CY) - CY * size)
        c.scale(size, size)
        // The stops shrink less than the circle, so that their letters stay readable.
        orbit(c, m, sky, ground, ink, if (short) 1.25f else 1f, open)
        c.restore()
        rest(c, ink)
        return bitmap
    }

    private fun words(c: Canvas, m: Moment, lines: List<String>, sign: String?, ink: Int, y: FloatArray, wide: Boolean = false, plus: Boolean = false) {
        val x = if (wide) EDGE else 18f
        val room = if (wide) 180f else 154f
        val top = if (wide) y[0] - 4f else y[0]
        val date = text(c, m.top, x, top, semi, 15f, ink, room - 26f)
        // Beside the date, where a new event belongs, and away from the orbit.
        if (plus) plus(c, date + 17f, top - 5.2f, ink)
        val big = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = display; color = ink; textSize = if (wide) 44f else 40f }
        while (big.measureText(m.big) > room - 4f) big.textSize -= 1f
        c.drawText(m.big, x - 1f, y[1], big)
        text(c, m.first, x, y[2], semi, 14f, ink, room)
        text(c, m.second, x, y[3], semi, 14f, ink, room)
        c.drawRect(x, y[4], x + room - 4f, y[4] + 3f, fill(ink))
        val end = text(c, lines[0], x, y[5], semi, 14f, ink, if (sign != null) room - 22f else room)
        text(c, lines[1], x, y[6], semi, 14f, ink, room)
        if (sign != null) warning(c, end + 14f, y[5] - 5f, sign == "?")
    }

    /** A yellow triangle when a warning is out. An empty one with a "?" when they could not be checked. */
    private fun warning(c: Canvas, x: Float, y: Float, unsure: Boolean) {
        val sign = Path().apply { moveTo(x, y - 7f); lineTo(x + 8f, y + 6.5f); lineTo(x - 8f, y + 6.5f); close() }
        c.drawPath(sign, line(BLACK, 4f))
        c.drawPath(sign, fill(if (unsure) BLACK else YELLOW))
        if (unsure) {
            c.drawPath(sign, line(CREAM, 1.3f))
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold; textAlign = Paint.Align.CENTER; textSize = 9f; color = CREAM }
            c.drawText("?", x, y + 5.2f, p)
            return
        }
        c.drawLine(x, y - 2f, x, y + 1.8f, line(BLACK, 1.8f))
        c.drawCircle(x, y + 4.4f, 1.1f, fill(BLACK))
    }

    private fun plus(c: Canvas, x: Float, y: Float, ink: Int) {
        c.drawCircle(x, y, 9.5f, line(ink, 1.8f))
        val p = line(ink, 2f)
        c.drawLine(x - 4.5f, y, x + 4.5f, y, p)
        c.drawLine(x, y - 4.5f, x, y + 4.5f, p)
    }

    private fun orbit(c: Canvas, m: Moment, sky: SkyNow?, ground: Int, ink: Int, big: Float, open: Boolean) {
        c.drawCircle(CX, CY, ORBIT, line(ink, 2.5f))
        if (sky != null) weather(c, sky, ground, if (open && m.theme == Theme.GAME) Theme.RED else m.theme)
        val n = m.marks.size
        fun angle(i: Float) = Math.toRadians(-200.0 + i * 360.0 / n)
        fun x(i: Float) = CX + ORBIT * cos(angle(i)).toFloat()
        fun y(i: Float) = CY + ORBIT * sin(angle(i)).toFloat()
        fun label(mark: String, i: Float, color: Int) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = bold
                textAlign = Paint.Align.CENTER
                textSize = (if (mark.length > 2) 7.5f else 11f) * big
                this.color = color
            }
            c.drawText(mark, x(i), y(i) - (p.ascent() + p.descent()) / 2, p)
        }
        m.marks.forEachIndexed { i, mark ->
            val f = i.toFloat()
            val done = m.at != null && f <= m.at
            c.drawCircle(x(f), y(f), 9.5f * big, if (done) fill(ink) else if (open) hole() else fill(ground))
            c.drawCircle(x(f), y(f), 9.5f * big, line(ink, 2f))
            label(mark, f, if (done) ground else ink)
        }
        val at = m.at ?: return
        c.save()
        c.translate(x(at), y(at))
        c.rotate(Math.toDegrees(angle(at)).toFloat() + 90f)
        c.scale(big, big)
        // The satellite hides a stop it is over, so it carries that stop's letter.
        val covered = if (m.football) null else m.marks.indices.firstOrNull { abs(it - at) * 360 / n < 16 * big }
        if (m.football) football(c) else satellite(c, ink, shine = covered == null)
        c.restore()
        if (covered != null) label(m.marks[covered], at, BLACK)
    }

    private fun satellite(c: Canvas, ink: Int, shine: Boolean) {
        val whisker = line(ink, 2f)
        c.drawLine(-5f, -7f, -25f, -19f, whisker)
        c.drawLine(-8f, -4f, -29f, -11f, whisker)
        c.drawLine(-5f, 7f, -22f, 16f, whisker)
        c.drawLine(-8f, 4f, -27f, 8f, whisker)
        c.drawCircle(0f, 0f, 11.5f, fill(0xFFC9D1D8.toInt()))
        c.drawPath(Path().apply {
            addArc(RectF(-11.5f, -11.5f, 11.5f, 11.5f), 0f, 180f)
            quadTo(0f, 7f, 11.5f, 0f)
            close()
        }, fill(0xFF7F8B96.toInt()))
        if (shine) c.drawCircle(3f, -5f, 3f, fill(0xFFFFFFFF.toInt()))
        c.drawCircle(0f, 0f, 11.5f, line(BLACK, 2f))
    }

    private fun football(c: Canvas) {
        c.drawOval(RectF(-15f, -9.5f, 15f, 9.5f), fill(0xFF8A3D16.toInt()))
        c.drawOval(RectF(-15f, -9.5f, 15f, 9.5f), line(CREAM, 1.5f))
        val lace = line(0xFFFFFFFF.toInt(), 1.6f)
        c.drawLine(-6f, 0f, 6f, 0f, lace)
        for (x in listOf(-3f, 0f, 3f)) c.drawLine(x, -3f, x, 3f, lace)
    }

    private fun weather(c: Canvas, w: SkyNow, ground: Int, theme: Theme) {
        val cloud = when (theme) { Theme.GAME -> BLACK; Theme.NIGHT -> 0xFF8FA3DC.toInt(); else -> CREAM }
        when (w.sky) {
            Sky.CLEAR -> if (w.day) sun(c, CX, CY, 1f) else moon(c, ground)
            Sky.PARTLY -> {
                if (w.day) sun(c, CX - 9f, CY - 8f, 0.82f) else moon(c, ground)
                cloud(c, CX - 22f, CY - 2f, 1.15f, cloud)
            }
            Sky.CLOUDY -> {
                cloud(c, CX - 15f, CY - 32f, 1.05f, mix(cloud, ground))
                cloud(c, CX - 35f, CY - 22f, 1.4f, cloud)
            }
            Sky.RAIN -> { drops(c, 4); cloud(c, CX - 31f, CY - 34f, 1.4f, cloud) }
            Sky.STORM -> {
                drops(c, 2)
                cloud(c, CX - 31f, CY - 36f, 1.4f, cloud)
                c.drawPath(Path().apply {
                    moveTo(CX + 14f, CY + 2f); lineTo(CX - 2f, CY + 22f); lineTo(CX + 8f, CY + 22f)
                    lineTo(CX + 1f, CY + 40f); lineTo(CX + 21f, CY + 16f); lineTo(CX + 11f, CY + 16f); close()
                }, fill(YELLOW))
            }
            Sky.SNOW -> {
                cloud(c, CX - 31f, CY - 36f, 1.4f, cloud)
                for (i in 0..2) c.drawCircle(CX - 16f + i * 16f, CY + 18f + (i % 2) * 11f, 4f, fill(0xFFFFFFFF.toInt()))
            }
            Sky.FOG -> for (i in 0..3) {
                val s = if (i % 2 == 0) 0f else 8f
                c.drawLine(CX - 32f + s, CY - 21f + i * 14f, CX + 24f + s, CY - 21f + i * 14f, line(cloud, 5f))
            }
            Sky.WIND -> for (i in 0..2) {
                val y = CY - 16f + i * 15f
                val end = CX + 12f + (i % 2) * 14f
                c.drawPath(Path().apply { moveTo(CX - 32f, y); lineTo(end, y); arcTo(RectF(end - 8f, y - 16f, end + 8f, y), 90f, -220f) }, line(cloud, 4.5f))
            }
        }
    }

    private fun sun(c: Canvas, x: Float, y: Float, k: Float) {
        c.save()
        c.translate(x, y)
        c.scale(k, k)
        val ray = Path().apply { moveTo(-3.5f, -27f); lineTo(0f, -40f); lineTo(3.5f, -27f); close() }
        repeat(12) { c.drawPath(ray, fill(CREAM)); c.rotate(30f) }
        c.drawCircle(0f, 0f, 25f, fill(YELLOW))
        c.drawArc(RectF(-25f, -25f, 25f, 25f), -90f, 180f, true, fill(0xFFF59A23.toInt()))
        c.restore()
    }

    private fun moon(c: Canvas, ground: Int) {
        val whole = Path().apply { addCircle(CX, CY, 30f, Path.Direction.CW) }
        val bite = Path().apply { addCircle(CX + 13f, CY - 8f, 25f, Path.Direction.CW) }
        c.drawPath(Path().apply { op(whole, bite, Path.Op.DIFFERENCE) }, fill(CREAM))
    }

    private fun cloud(c: Canvas, x: Float, y: Float, k: Float, color: Int) {
        c.save()
        c.translate(x, y)
        c.scale(k, k)
        val p = fill(color)
        c.drawCircle(9f, 21f, 9f, p)
        c.drawCircle(21.5f, 13f, 13f, p)
        c.drawCircle(36f, 19.5f, 10.5f, p)
        c.drawRect(9f, 15f, 36f, 30f, p)
        c.restore()
    }

    private fun drops(c: Canvas, n: Int) {
        for (i in 0 until n) c.drawLine(CX - 18f + i * 14f, CY + 11f, CX - 28f + i * 14f, CY + 36f, line(0xFFBFE6F2.toInt(), 4f))
    }

    private fun mix(a: Int, b: Int): Int {
        fun ch(s: Int) = ((a shr s and 255) + (b shr s and 255)) / 2 shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, face: Typeface, size: Float, ink: Int, room: Float): Float {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = size; color = ink }
        while (p.measureText(s) > room && p.textSize > size - 2f) p.textSize -= 0.5f
        val fits = TextUtils.ellipsize(s, p, room, TextUtils.TruncateAt.END).toString()
        c.drawText(fits, x, y, p)
        return x + p.measureText(fits)
    }

    /** Rubs out the orbit inside a stop, so that the wallpaper shows there too. */
    private fun hole() = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun line(color: Int, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; strokeWidth = w; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }

    companion object {
        const val W = 342f
        const val H = 200f
        /** Where an open card's words begin. */
        const val EDGE = 1f
        /** The picture's height on a card only three rows tall. */
        private const val SHORT_H = 152f
        private const val SMALL = 0.74f
        /** Where the lines of words sit: date, big, first, second, rule, weather, high and low. */
        private val TALL = floatArrayOf(34f, 81f, 104f, 122f, 133f, 157f, 176f)
        private val SHORT = floatArrayOf(25f, 62f, 80f, 96f, 103f, 122f, 139f)
        fun height(short: Boolean) = if (short) SHORT_H else H
        private val HOURS = listOf("12a", "3", "6", "9", "12p", "3", "6", "9")

        fun theme(sky: SkyNow) = if (sky.sky == Sky.RAIN || sky.sky == Sky.STORM) Theme.RAIN else if (sky.day) Theme.RED else Theme.NIGHT
        fun ground(theme: Theme) = when (theme) { Theme.RED -> RED; Theme.NIGHT -> NAVY; Theme.RAIN -> TEAL; Theme.GAME -> ORANGE }

        private const val CX = 250f
        private const val CY = 121f
        private const val ORBIT = 66f
        private const val RED = 0xFFD92B1C.toInt()
        private const val NAVY = 0xFF1B2A5C.toInt()
        private const val TEAL = 0xFF2F6D80.toInt()
        private const val ORANGE = 0xFFE2571B.toInt()
        private const val YELLOW = 0xFFFFC72C.toInt()
        private const val CREAM = 0xFFFFF4DF.toInt()
        private const val BLACK = 0xFF14110F.toInt()
    }
}
