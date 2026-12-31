package com.shieldrj.tvhome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View

/** The whole screen: the scene on top, dark ground under it, and openings for everything of Google's that is not an ad. */
class Panel(context: Context) : View(context) {
    private val open = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 36f; color = 0xFFB4B9C0.toInt(); typeface = Typeface.create("sans-serif", Typeface.NORMAL) }
    private val ground = Paint()
    private var scene: Bitmap? = null
    private var bottom = Scene.HEIGHT
    private var holes = Holes()

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    fun paint(picture: Bitmap, colors: IntArray) {
        scene = picture
        ground.shader = LinearGradient(0f, Scene.HEIGHT.toFloat(), 0f, 1080f, colors, null, Shader.TileMode.CLAMP)
        invalidate()
    }

    fun fit(bottom: Int, holes: Holes) {
        if (bottom == this.bottom && holes == this.holes) return
        this.bottom = bottom
        this.holes = holes
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val picture = scene ?: return c.drawColor(Color.BLACK)
        // Google moves the rows a few pixels now and then; the bottom of the picture is hill, so it can be cut or run on.
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), ground)
        c.save()
        c.clipRect(0, 0, width, bottom)
        c.drawBitmap(picture, 0f, (bottom - picture.height).toFloat().coerceAtLeast(0f), null)
        c.restore()
        for (b in holes.boxes) {
            val round = if (b.height <= 170 && b.width < 200 || b.bottom <= 160) b.height / 2f else 24f
            c.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), round, round, open)
        }
        for ((words, b) in holes.labels) c.drawText(words, b.left.toFloat(), b.top + b.height * .765f, ink)
    }
}
