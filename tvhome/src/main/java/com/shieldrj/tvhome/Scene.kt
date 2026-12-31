package com.shieldrj.tvhome

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import com.shieldrj.myday.Sky
import kotlin.math.sin
import kotlin.random.Random

/**
 * Griffith Observatory and downtown Los Angeles, with the day written in the sky. Drawn on a sheet 1920 wide. The sky
 * goes up behind Google's menu to the top of the screen; everything else is placed from [TOP] down.
 */
object Scene {
    const val WIDTH = 1920
    const val TOP = 153
    const val HEIGHT = 581
    private const val H = (HEIGHT - TOP).toFloat()
    private val light = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val plain = Typeface.create("sans-serif", Typeface.NORMAL)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun gray(sky: Sky) = when (sky) {
        Sky.RAIN, Sky.STORM, Sky.SNOW -> 1f
        Sky.CLOUDY, Sky.FOG -> .8f
        Sky.PARTLY -> .2f
        else -> 0f
    }

    fun draw(board: Board, sun: Sun, height: Int = HEIGHT): Bitmap {
        val picture = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(picture)
        c.scale(1f, height / HEIGHT.toFloat())
        c.translate(0f, TOP.toFloat())
        val p = Palette.at(sun, gray(board.sky))
        land(c, p, board.sky)
        words(c, p, board)
        return picture
    }

    /** What lies under the rows: the hill in the foreground, going dark. */
    fun ground(board: Board, sun: Sun): IntArray = Palette.at(sun, gray(board.sky)).hill.let { intArrayOf(it, Palette.mix(it, Color.BLACK, .75f)) }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    private fun land(c: Canvas, p: Palette, sky: Sky) {
        c.drawRect(0f, -TOP.toFloat(), WIDTH.toFloat(), H, Paint().apply {
            isDither = true
            shader = LinearGradient(0f, -TOP * .6f, 0f, H, p.sky.toIntArray(), floatArrayOf(0f, .45f, .78f, 1f), Shader.TileMode.CLAMP)
        })
        if (p.lights > .95f && gray(sky) < .5f) {
            val r = Random(11)
            repeat(70) { c.drawCircle(r.nextFloat() * WIDTH, r.nextFloat() * 440 - TOP, .8f + r.nextFloat(), fill(Color.argb(70 + r.nextInt(110), 255, 255, 255))) }
        }
        ridge(c, fill(p.ridge))

        val far = fill(p.far)
        val near = fill(p.near)
        val r = Random(4)
        repeat(46) { i -> block(c, 690f + i * 19 + r.nextInt(-4, 5), 18f + r.nextInt(35), 14f + r.nextInt(11), far) }
        block(c, 1010f, 106f, 36f, near)                                                      // Aon Center
        path(c, near) { moveTo(1062f, H); lineTo(1062f, H - 102); quadTo(1064f, H - 120, 1082f, H - 124); quadTo(1100f, H - 120, 1102f, H - 102); lineTo(1102f, H) }
        c.drawRect(1070f, H - 128, 1094f, H - 122, near)                                      // US Bank Tower
        path(c, near) { moveTo(1130f, H); lineTo(1130f, H - 112); quadTo(1140f, H - 132, 1168f, H - 138); lineTo(1168f, H) }
        c.drawRect(1163f, H - 160, 1166f, H - 130, near)                                      // Wilshire Grand
        block(c, 1190f, 88f, 44f, near); block(c, 1246f, 76f, 34f, near); block(c, 964f, 82f, 34f, near); block(c, 920f, 68f, 34f, near)
        block(c, 836f, 52f, 58f, near)                                                        // City Hall
        c.drawRect(853f, H - 86, 877f, H - 46, near)
        path(c, near) { moveTo(853f, H - 86); lineTo(859f, H - 100); lineTo(871f, H - 100); lineTo(877f, H - 86) }
        c.drawRect(863f, H - 112, 867f, H - 98, near)
        if (p.lights > .05f) {
            val lamp = fill(Color.argb((190 * p.lights).toInt(), 242, 181, 107))
            for ((x, up, w, h) in listOf(
                listOf(1010, 104, 36, 100), listOf(1064, 98, 36, 92), listOf(1132, 104, 34, 98), listOf(1192, 84, 40, 80),
                listOf(1248, 72, 30, 68), listOf(966, 78, 30, 72), listOf(922, 64, 30, 58), listOf(840, 48, 50, 42)
            )) repeat(w * h / 260) {
                val wx = x + 3f + r.nextInt(0, maxOf(1, (w - 6) / 5)) * 5
                val wy = H - up + 4 + r.nextInt(0, (h - 6) / 7) * 7
                c.drawRect(wx, wy, wx + 2.5f, wy + 3.5f, lamp)
            }
        }

        val hill = fill(p.hill)
        path(c, hill) { moveTo(0f, H); lineTo(0f, H - 32); quadTo(180f, H - 52, 300f, H - 40); quadTo(500f, H - 26, 640f, H - 20); quadTo(720f, H - 12, 780f, H) }
        observatory(c, p)
        path(c, hill) { moveTo(150f, H); quadTo(190f, H - 40, 320f, H - 40); quadTo(450f, H - 40, 520f, H) }
        palm(c, 1800f, H - 304, 14f, 1.05f, hill); palm(c, 1872f, H - 238, -10f, .85f, hill); palm(c, 1390f, H - 94, 6f, .5f, hill)

        if (sky == Sky.RAIN || sky == Sky.STORM) {
            val drop = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(46, 220, 232, 245); strokeWidth = 1.6f }
            val q = Random(7)
            repeat(240) { val x = q.nextFloat() * (WIDTH + 60); val y = q.nextFloat() * (H + TOP) - TOP; c.drawLine(x, y, x - 9, y + 26, drop) }
        }
    }

    private fun observatory(c: Canvas, p: Palette) {
        val b = 385f + (H - 424)
        val wall = fill(p.stone)
        val dome = fill(p.dome)
        val dark = fill(Palette.mix(p.dome, p.near, .45f))
        c.drawRect(212f, b - 23, 428f, b + 3, wall)
        c.drawRect(284f, b - 35, 356f, b, wall)
        c.drawArc(286f, b - 69, 354f, b - 3, 180f, 180f, true, dome)
        c.drawRect(317f, b - 74, 323f, b - 64, dome)
        for (x in listOf(212f, 390f)) {
            c.drawRect(x, b - 31, x + 38, b, wall)
            c.drawArc(x + 3, b - 47, x + 35, b - 15, 180f, 180f, true, dome)
        }
        for (x in listOf(258, 267, 276, 360, 369, 378)) c.drawRect(x.toFloat(), b - 18, x + 4f, b - 5, dark)
        c.drawRect(312f, b - 21, 328f, b, dark)
    }

    private fun ridge(c: Canvas, paint: Paint) = path(c, paint) {
        moveTo(0f, H)
        for (x in 0..WIDTH step 12) {
            val t = x / WIDTH.toFloat()
            val v = sin(t * 5 + 1.9f) * .5f + sin(t * 11 + 4.6f) * .28f + sin(t * 23 + .4f) * .13f + sin(t * 51 + 3f) * .06f + sin(t * 97 + 5f) * .03f
            lineTo(x.toFloat(), H - 86 - v * 38)
        }
        lineTo(WIDTH.toFloat(), H)
    }

    private fun palm(c: Canvas, x: Float, top: Float, lean: Float, s: Float, paint: Paint) {
        val tx = x + lean
        val mid = (H + top) / 2
        path(c, paint) {
            moveTo(x - 4 * s, H); quadTo(x + lean * .2f, mid, tx - 2 * s, top); lineTo(tx + 2 * s, top); quadTo(x + lean * .2f + 6 * s, mid, x + 5 * s, H)
        }
        for ((dx, dy, k) in listOf(
            Triple(-52, 8, -26), Triple(-46, 34, -14), Triple(-30, 50, 2), Triple(-34, -20, -34), Triple(0, -34, -22),
            Triple(52, 8, -26), Triple(46, 34, -14), Triple(30, 50, 2), Triple(34, -20, -34)
        )) path(c, paint) {
            val cx = tx + dx * .5f * s
            moveTo(tx, top); quadTo(cx, top + k * s, tx + dx * s, top + dy * s); quadTo(cx, top + (k + 13) * s, tx, top + 5 * s)
        }
    }

    private fun block(c: Canvas, x: Float, tall: Float, wide: Float, paint: Paint) = c.drawRect(x, H - tall, x + wide, H, paint)

    private fun path(c: Canvas, paint: Paint, build: Path.() -> Unit) = c.drawPath(Path().apply { build(); close() }, paint)

    private fun words(c: Canvas, p: Palette, b: Board) {
        fun say(s: String, x: Float, y: Float, size: Float, color: Int = Color.WHITE, face: Typeface = plain, wide: Float = 600f, middle: Boolean = false) {
            if (s.isEmpty()) return
            val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size; this.color = color; typeface = face
                textAlign = if (middle) Paint.Align.CENTER else Paint.Align.LEFT
            }
            c.drawText(TextUtils.ellipsize(s, ink, wide, TextUtils.TruncateAt.END).toString(), x, y, ink)
        }
        val clock = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; color = Color.WHITE; typeface = plain; textAlign = Paint.Align.RIGHT }
        c.drawText(b.clock, 1804f, 122f - TOP, clock)
        say(b.temp, 110f, 144f, 128f, face = light)
        val side = if (b.temp.length > 3) 390f else 330f
        say(b.words, side, 96f, 30f, face = medium, wide = 680f - side)
        say(b.high, side, 136f, 28f, p.soft, wide = 680f - side)
        say(b.alert, side, 50f, 26f, p.warm, medium, 680f - side)
        b.hours.forEachIndexed { i, (at, temp) ->
            say(at, 146f + i * 96, 206f, 22f, p.soft, middle = true)
            say(temp, 146f + i * 96, 242f, 28f, face = medium, middle = true)
        }

        say(b.today, 720f, 58f, 24f, p.soft)
        // Room for the widest time, so the titles line up.
        val ink = TextPaint().apply { textSize = 32f; typeface = medium }
        val left = 720f + (b.rows.maxOfOrNull { ink.measureText(it.time) } ?: 0f).let { if (it == 0f) 0f else it + 26 }
        b.rows.forEachIndexed { i, r ->
            val y = 108f + i * 50
            say(r.time, 720f, y, 32f, if (r.soon) p.warm else p.soft, medium)
            say(r.title, if (r.time.isEmpty()) 720f else left, y, 32f, if (r.soon) Color.WHITE else p.soft, wide = 1335f - left)
        }
        say(b.more, 720f, 108f + b.rows.size * 50, 28f, p.warm, medium)

        say(b.gameTop, 1370f, 58f, 24f, p.soft, wide = 380f)
        say(b.gameBig, 1370f, 106f, 34f, face = medium, wide = 390f)
        say(b.gameLow, 1370f, 142f, 26f, p.soft, wide = 380f)
        say("Denon sound", 1370f, 200f, 24f, p.soft)
        say(b.sound, 1370f, 246f, 34f, face = medium, wide = 380f)
    }
}
