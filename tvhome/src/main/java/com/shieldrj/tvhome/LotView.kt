package com.shieldrj.tvhome

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.pow

/** A picture on a screen, and the light it throws: six patches for the big screen, one for the others, as linear red, green, blue. */
class Film(val name: String, val art: Bitmap, val large: Boolean) {
    val light = FloatArray(18)
    val glow = FloatArray(3)

    private companion object { const val BRIGHT = .28f }

    init {
        val small = Bitmap.createScaledBitmap(art, 24, 16, true)
        for (y in 0 until 16) for (x in 0 until 24) {
            val c = small.getPixel(x, y)
            val p = (y / 8 * 3 + x / 8) * 3
            for ((i, v) in intArrayOf(Color.red(c), Color.green(c), Color.blue(c)).withIndex()) {
                val lit = (v / 255f).pow(2.2f)
                light[p + i] += lit / 64f
                glow[i] += lit / 384f
            }
        }
        // A white picture would drown the lot, so past a certain brightness only part of the rest counts.
        val all = glow[0] * .21f + glow[1] * .72f + glow[2] * .07f
        if (all > BRIGHT) {
            val less = (BRIGHT + (all - BRIGHT) * .3f) / all
            for (i in light.indices) light[i] *= less
            for (i in glow.indices) glow[i] *= less
        }
    }
}

/** The drive-in, over the whole screen. The scene was rendered in layers by random-projects/google-tv/drive-in. */
class LotView(context: Context) : View(context) {
    private val lit = RuntimeShader(LIGHT)
    private val scene = Paint()
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val script: Typeface = resources.getFont(R.font.yellowtail)
    private val letters = Paint(Paint.ANTI_ALIAS_FLAG)
    // Making a new width of the typeface takes the TV longer than a frame, so each is made once.
    private val faces = mutableMapOf<Int, Typeface>()
    private val fitted = object : LinkedHashMap<String, Pair<String, Int>>(64, .75f, true) { override fun removeEldestEntry(e: Map.Entry<String, Pair<String, Int>>) = size > 80 }
    private var tube: Pair<String, Bitmap>? = null
    private val neon = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = script; textSize = 150f; textAlign = Paint.Align.CENTER }
    private val shape = Paint(Paint.ANTI_ALIAS_FLAG)

    private var films: List<Film?> = List(4) { null }
    private var before: List<Film?> = List(4) { null }
    private var from = FloatArray(27)
    private var to = FloatArray(27)
    private val light = FloatArray(27)
    private var step = 1f
    private var forward = false
    private var back = false
    private val roll = ValueAnimator.ofFloat(0f, 1f).apply {
        interpolator = PathInterpolator(.16f, 1f, .3f, 1f)
        addUpdateListener { step = it.animatedValue as Float; invalidate() }
    }

    private var caption = "" to ""
    private var sign: Sign? = null
    private var turned = 0f
    private val turn = ValueAnimator().apply { duration = 500; addUpdateListener { turned = it.animatedValue as Float; invalidate() } }
    private var apps: List<Pair<String, Bitmap?>> = emptyList()
    private var app = -1
    private var menu: List<Tab> = emptyList()

    init {
        fun layer(id: Int) = BitmapFactory.decodeResource(resources, id).let { b ->
            BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                filterMode = BitmapShader.FILTER_MODE_LINEAR
                setLocalMatrix(Matrix().apply { setScale(1920f / b.width, 1080f / b.height) })
            }
        }
        lit.setInputShader("base", layer(R.drawable.lot_base))
        lit.setInputShader("tint", layer(R.drawable.lot_tint))
        lit.setInputShader("a", layer(R.drawable.lot_a))
        lit.setInputShader("b", layer(R.drawable.lot_b))
        lit.setInputShader("c", layer(R.drawable.lot_c))
    }

    /** The big screen first, then the three behind it. */
    fun play(now: List<Film?>) {
        val same = now.map { it?.name } == films.map { it?.name }
        if (same && now.zip(films).all { (a, b) -> a === b }) return
        light.copyInto(from)
        before = films
        films = now
        forward = !same && now[0] != null && now[0]?.name == before[1]?.name
        back = !same && before[0] != null && before[0]?.name == now[1]?.name
        to = FloatArray(27)
        now[0]?.light?.copyInto(to)
        for (i in 1..3) now[i]?.glow?.copyInto(to, 15 + i * 3)
        roll.cancel()
        roll.duration = if (same) 260 else 560
        roll.start()
    }

    fun say(words: Pair<String, String>) { if (words != caption) { caption = words; invalidate() } }
    fun lamps(row: List<Pair<String, Bitmap?>>, at: Int) { if (row != apps || at != app) { apps = row; app = at; invalidate() } }
    fun tabs(tabs: List<Tab>) { if (tabs != menu) { menu = tabs; invalidate() } }
    fun post(s: Sign) {
        if (s == sign) return
        sign = s
        if (s.back.isEmpty()) turned = 0f
        invalidate()
    }

    /** Shows the other face of the sign, if it has one. */
    fun turnSign() {
        val two = sign?.back?.isNotEmpty() == true
        if (!two && turned == 0f) return
        turn.setFloatValues(turned, if (turned < .5f && two) 1f else 0f)
        turn.start()
    }

    override fun onDraw(c: Canvas) {
        for (i in light.indices) light[i] = from[i] + (to[i] - from[i]) * step
        lit.setFloatUniform("k", light)
        scene.shader = lit
        c.drawRect(0f, 0f, 1920f, 1080f, scene)
        for (i in 3 downTo 1) {
            if (step < 1f && !(back && i == 1)) before[i]?.let { show(c, it, SCREENS[i], if (films[i] == null) 1 - step else 1f) }
            films[i]?.let { f -> show(c, f, if (back && i == 1) between(SCREENS[0], SCREENS[1]) else SCREENS[i], if (back && i == 1) 1f else step) }
        }
        if (step < 1f && !back) before[0]?.let { show(c, it, SCREENS[0], if (films[0] == null) 1 - step else 1f) }
        films[0]?.let { show(c, it, if (forward) between(SCREENS[1], SCREENS[0]) else SCREENS[0], if (forward) 1f else step) }
        captions(c)
        sign?.let { sign(c, it) }
        lamps(c)
        if (menu.isNotEmpty()) menu(c)
    }

    private fun between(a: RectF, b: RectF) = RectF(
        a.left + (b.left - a.left) * step, a.top + (b.top - a.top) * step, a.right + (b.right - a.right) * step, a.bottom + (b.bottom - a.bottom) * step
    )

    private fun show(c: Canvas, f: Film, at: RectF, seen: Float) {
        picture.alpha = (seen * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(f.art, null, at, picture)
    }

    /** Sets [s] in Archivo, narrower as needed to fit [room], and cut short only when that is not enough. */
    private fun fit(s: String, room: Float, wide: Int, weight: Int): String {
        val (words, width) = fitted.getOrPut("$s|$room|$wide|$weight|${letters.textSize}") {
            var w = wide
            letters.typeface = face(weight, w)
            while (w > 62 && letters.measureText(s) > room) { w = (w - 8).coerceAtLeast(62); letters.typeface = face(weight, w) }
            var n = s.length
            if (letters.measureText(s) > room) while (n > 1 && letters.measureText(s.take(n).trimEnd() + "…") > room) n--
            (if (n == s.length) s else s.take(n).trimEnd() + "…") to w
        }
        letters.typeface = face(weight, width)
        return words
    }

    private fun face(weight: Int, width: Int) = faces.getOrPut(weight * 1000 + width) {
        val font = Font.Builder(resources, R.font.archivo).setFontVariationSettings("'wght' $weight, 'wdth' $width").build()
        Typeface.CustomFallbackBuilder(FontFamily.Builder(font).build()).build()
    }

    private fun captions(c: Canvas) {
        val (title, more) = caption
        letters.textAlign = Paint.Align.LEFT
        letters.setShadowLayer(10f, 0f, 2f, 0xB0000814.toInt())
        letters.color = Color.WHITE
        letters.textSize = 50f
        val big = title.uppercase()
        val one = fit(big, 960f, 88, 800)
        if (!one.endsWith("…")) c.drawText(one, 93f, 684f, letters)
        else {
            // Too long for one line: two smaller ones, broken between words.
            letters.textSize = 34f
            letters.typeface = face(800, 88)
            var cut = letters.breakText(big, true, 960f, null)
            if (cut < big.length) cut = big.lastIndexOf(' ', cut).takeIf { it > 0 } ?: cut
            c.drawText(big.take(cut).trim(), 93f, 664f, letters)
            c.drawText(fit(big.drop(cut).trim(), 960f, 88, 800), 93f, 696f, letters)
        }
        letters.color = 0xFFFFDDA0.toInt()
        letters.textSize = 23f
        c.drawText(fit(more, 960f, 100, 600), 94f, 720f, letters)
        letters.clearShadowLayer()
    }

    private fun sign(c: Canvas, s: Sign) {
        val lit = tube?.takeIf { it.first == s.clock } ?: (s.clock to tube(s.clock)).also { tube = it }
        c.drawBitmap(lit.second, 1240f, 0f, null)
        face(c, s.face, 1f - turned)
        face(c, s.back, turned)
        letters.textAlign = Paint.Align.CENTER
        letters.textSize = 23f
        letters.color = RED
        c.drawText(fit(s.sound, 176f, 100, 800), 1585f, 447f, letters)
    }

    /** The time in neon. The glow is slow to draw, so it is drawn once a minute. */
    private fun tube(clock: String): Bitmap {
        val b = Bitmap.createBitmap(520, 200, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        neon.style = Paint.Style.STROKE
        neon.strokeWidth = 9f
        neon.color = 0xFFFF4C86.toInt()
        neon.setShadowLayer(26f, 0f, 0f, 0xFFFF2A6B.toInt())
        c.drawText(clock, 260f, 112f, neon)
        neon.clearShadowLayer()
        neon.style = Paint.Style.FILL
        neon.color = 0xFFFFF4F0.toInt()
        c.drawText(clock, 260f, 112f, neon)
        return b
    }

    private fun face(c: Canvas, lines: List<String>, seen: Float) {
        if (seen <= .01f || lines.isEmpty()) return
        letters.textAlign = Paint.Align.CENTER
        val tall = lines.map { if (it.startsWith("!")) 1.35f else 1f }
        val gap = 236f / tall.sum()
        var y = 141f
        lines.forEachIndexed { i, line ->
            val red = line.startsWith("!")
            letters.textSize = (gap * tall[i] * .70f).coerceAtMost(if (red) 60f else 44f)
            letters.color = if (red) RED else INK
            letters.alpha = (seen * 255).toInt()
            val middle = y + gap * tall[i] / 2
            c.drawText(fit(line.removePrefix("!"), 456f, 100, 800), 1538f, middle + letters.textSize * .355f, letters)
            y += gap * tall[i]
            shape.color = 0xFF9C927A.toInt()
            shape.alpha = (seen * 110).toInt()
            if (i < lines.lastIndex) c.drawRect(1300f, y - 1f, 1780f, y + 1f, shape)
        }
    }

    private fun lamps(c: Canvas) {
        for (i in 0 until 6) {
            val (name, art) = apps.getOrNull(i) ?: ("" to null)
            val x = 128f + i * 180f
            val on = i == app
            val r = if (on) 60f else 48f
            if (on) {
                shape.color = 0xFFFFE6B0.toInt()
                shape.setShadowLayer(40f, 0f, 0f, 0xFFFFC860.toInt())
                c.drawCircle(x, 858f, r + 7f, shape)
                shape.clearShadowLayer()
            }
            shape.color = 0xFF14161A.toInt()
            if (art == null) c.drawCircle(x, 858f, r, shape)
            else {
                picture.alpha = 255
                c.drawBitmap(art, null, RectF(x - r, 858f - r, x + r, 858f + r), picture)
            }
            if (on) {
                letters.textAlign = Paint.Align.CENTER
                letters.textSize = 30f
                val words = fit(name, 330f, 100, 700)
                val half = (letters.measureText(words) / 2 + 22f).coerceAtLeast(60f)
                val middle = x.coerceAtLeast(half + 40f)
                shape.color = 0xF0101318.toInt()
                c.drawRoundRect(middle - half, 942f, middle + half, 994f, 26f, 26f, shape)
                letters.color = Color.WHITE
                c.drawText(words, middle, 979f, letters)
            }
        }
    }

    private fun menu(c: Canvas) {
        letters.textAlign = Paint.Align.LEFT
        letters.textSize = 32f
        letters.typeface = face(700, 100)
        while (letters.textSize > 20f && menu.sumOf { letters.measureText(it.name) + 52.0 } > 1700) letters.textSize -= 1f
        val wide = menu.map { letters.measureText(it.name) + 52f }
        var x = 84f
        shape.color = 0xF2101318.toInt()
        c.drawRoundRect(x - 10f, 62f, x + wide.sum() + 10f, 146f, 42f, 42f, shape)
        menu.forEachIndexed { i, t ->
            if (t.focused) { shape.color = 0xFFFBF3DC.toInt(); c.drawRoundRect(x, 72f, x + wide[i], 136f, 32f, 32f, shape) }
            letters.color = if (t.focused) INK else Color.WHITE
            c.drawText(t.name, x + 26f, 115f, letters)
            x += wide[i]
        }
    }

    private companion object {
        val RED = 0xFFB51A12.toInt()
        val INK = 0xFF231D1A.toInt()
        val SCREENS = listOf(RectF(84f, 62f, 1064f, 613f), RectF(1112f, 470f, 1452f, 661f), RectF(1482f, 526f, 1708f, 653f), RectF(1790f, 556f, 1966f, 655f))

        /** Adds up light the way light does, so a film's colours land on the cars and the wet ground as in the full render. */
        const val LIGHT = """
            uniform shader base; uniform shader tint; uniform shader a; uniform shader b; uniform shader c;
            uniform float3 k[9];
            half4 main(float2 p) {
                float3 x = float3(a.eval(p).rgb); float3 y = float3(b.eval(p).rgb); float3 z = float3(c.eval(p).rgb); float3 t = float3(tint.eval(p).rgb);
                x *= x; y *= y; z *= z;
                float3 sum = x.r * k[0] + x.g * k[1] + x.b * k[2] + y.r * k[3] + y.g * k[4] + y.b * k[5] + z.r * k[6] + z.g * k[7] + z.b * k[8];
                float3 all = pow(float3(base.eval(p).rgb), float3(2.2)) + t * t * 3.0 * 2.0 * sum;
                return half4(half3(pow(clamp(all, 0.0, 1.0), float3(1.0 / 2.2))), 1.0);
            }
        """
    }
}
