package com.shieldrj.myday

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.Log
import android.view.WindowManager

/**
 * The home screen wallpaper: mountains under the card's sky, in the card's colors. It is a still picture,
 * replaced only when the color changes, a few times a day. While it is up, the card has no box of its own.
 */
object Mountains {
    enum class Act { BOX, SET, KEEP }

    /**
     * [set] is the wallpaper we put up and [now] the one that is up. When they differ, Robert chose another
     * wallpaper himself. His choice stays, and the card gets its box back so that it can be read on anything.
     */
    fun plan(on: Boolean, set: Int?, now: Int, had: String?, want: String) = when {
        !on -> Act.BOX
        set == null -> Act.SET
        set != now -> Act.BOX
        had != want -> Act.SET
        else -> Act.KEEP
    }

    /** Puts up the right picture if it is not up yet. True when the card can sit on it without a box. */
    fun show(context: Context, theme: Theme): Boolean {
        val prefs = prefs(context)
        val walls = WallpaperManager.getInstance(context)
        val set = if (prefs.contains(ID)) prefs.getInt(ID, 0) else null
        val want = "$DRAWING $theme"
        val act = plan(prefs.getBoolean(ON, false), set, walls.getWallpaperId(WallpaperManager.FLAG_SYSTEM), prefs.getString(PICTURE, null), want)
        if (act != Act.SET) return act == Act.KEEP
        try {
            val screen = context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            val picture = draw(theme, minOf(screen.width(), screen.height()), maxOf(screen.width(), screen.height()))
            // Home screen only. The lock screen keeps its own.
            if (walls.setBitmap(picture, null, true, WallpaperManager.FLAG_SYSTEM) > 0) {
                prefs.edit().putInt(ID, walls.getWallpaperId(WallpaperManager.FLAG_SYSTEM)).putString(PICTURE, want).apply()
                return true
            }
            Log.w(Data.TAG, "The wallpaper was refused")
        } catch (e: Exception) {
            Log.e(Data.TAG, "The wallpaper failed", e)
        }
        // The last one is still up, in the wrong color but good to read on.
        return set != null
    }

    fun isUp(context: Context) = prefs(context).let {
        it.getBoolean(ON, false) && it.contains(ID) && it.getInt(ID, 0) == WallpaperManager.getInstance(context).getWallpaperId(WallpaperManager.FLAG_SYSTEM)
    }

    fun turnOn(context: Context) = prefs(context).edit().putBoolean(ON, true).remove(ID).remove(PICTURE).apply()

    private fun prefs(context: Context) = context.getSharedPreferences("mountains", Context.MODE_PRIVATE)

    /** The sky at the top of the picture, which is also what is behind the card's words. */
    fun sky(theme: Theme) = colors(theme)[0]

    /** Top of the sky, sky at the ridge, then four rows of hills, darker toward the bottom so app names stay readable. */
    private fun colors(theme: Theme) = when (theme) {
        Theme.RED -> DAY
        Theme.RAIN -> RAIN
        Theme.NIGHT -> NIGHT
        Theme.GAME -> GAME
    }

    /** Drawn on a 1440 x 3120 sheet, Robert's screen, and stretched to the screen it is on. */
    fun draw(theme: Theme, width: Int, height: Int): Bitmap {
        val q = colors(theme)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.scale(width / 1440f, height / 3120f)
        c.drawRect(0f, 0f, 1440f, 1760f, Paint(Paint.DITHER_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, 1700f, intArrayOf(q[0], q[0], q[1]), floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
        })
        if (theme == Theme.NIGHT) STARS.forEachIndexed { i, (x, y) -> c.drawCircle(x, y, if (i % 3 == 0) 6f else 4f, fill(0xCCFFF4DF.toInt())) }

        // The observatory. At night its dome is lit, with the slit cut out of it.
        val slit = Paint(fill(q[2])).apply { style = Paint.Style.STROKE; strokeWidth = 8f }
        c.drawRect(604f, 1322f, 676f, 1360f, fill(q[2]))
        c.drawArc(600f, 1284f, 680f, 1364f, 180f, 180f, true, fill(if (theme == Theme.NIGHT) 0xFFC5BEB6.toInt() else q[2]))
        if (theme == Theme.NIGHT) c.drawLine(640f, 1324f, 652f, 1284f, slit)

        c.drawPath(ridge(RIDGE), fill(q[2]))
        for (side in SHADE) c.drawPath(outline(side), fill(0x1F000000))
        c.drawPath(hill { moveTo(0f, 1760f); quadTo(220f, 1600f, 470f, 1700f); quadTo(720f, 1800f, 930f, 1640f); quadTo(1140f, 1480f, 1440f, 1720f) }, fill(q[3]))
        c.drawPath(hill { moveTo(0f, 2080f); quadTo(300f, 1950f, 640f, 2060f); quadTo(980f, 2170f, 1440f, 1990f) }, fill(q[4]))
        c.drawPath(hill { moveTo(0f, 2480f); quadTo(420f, 2370f, 800f, 2450f); quadTo(1180f, 2530f, 1440f, 2400f) }, fill(q[5]))
        return bitmap
    }

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun hill(top: Path.() -> Unit) = Path().apply { top(); lineTo(1440f, 3120f); lineTo(0f, 3120f); close() }
    private fun ridge(p: List<Pair<Float, Float>>) = hill { moveTo(p[0].first, p[0].second); p.drop(1).forEach { lineTo(it.first, it.second) } }
    private fun outline(p: List<Pair<Float, Float>>) = Path().apply { moveTo(p[0].first, p[0].second); p.drop(1).forEach { lineTo(it.first, it.second) }; close() }

    private val RIDGE = listOf(
        0f to 1562f, 120f to 1482f, 230f to 1517f, 380f to 1392f, 500f to 1454f, 600f to 1354f, 680f to 1354f, 760f to 1414f,
        900f to 1302f, 1010f to 1380f, 1130f to 1338f, 1260f to 1432f, 1440f to 1362f
    )
    private val SHADE = listOf(
        listOf(900f to 1302f, 1010f to 1380f, 1130f to 1338f, 1260f to 1432f, 1200f to 1482f, 1120f to 1422f, 1040f to 1492f, 960f to 1392f),
        listOf(380f to 1392f, 500f to 1454f, 560f to 1532f, 470f to 1502f, 400f to 1532f)
    )
    /** Around the card's words, never behind them. */
    private val STARS = listOf(
        60f to 190f, 420f to 170f, 700f to 235f, 1390f to 520f, 60f to 560f, 790f to 300f, 1385f to 230f, 48f to 1010f, 1400f to 1080f, 1100f to 190f, 60f to 1290f
    )

    private const val ON = "on"
    private const val ID = "id"
    private const val PICTURE = "picture"
    /** Raise this when the drawing changes, or phones keep the old one until the weather turns. */
    private const val DRAWING = 1

    private val DAY = colors(0xB9321A, 0xF08A3C, 0xB4481F, 0x7E2F1B, 0x4C1F18, 0x241311)
    private val RAIN = colors(0x2B5F70, 0x5C93A0, 0x3A6E7C, 0x28505C, 0x1A3740, 0x0F2026)
    private val NIGHT = colors(0x131D45, 0x3A4C92, 0x26356F, 0x1B2654, 0x121A3B, 0x0A0F22)
    private val GAME = colors(0x14110F, 0xE2571B, 0x9A3A12, 0x5E2510, 0x35180E, 0x14110F)
    private fun colors(vararg rgb: Int) = IntArray(rgb.size) { rgb[it] or (0xFF shl 24) }
}
