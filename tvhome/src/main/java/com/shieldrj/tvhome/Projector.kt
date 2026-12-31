package com.shieldrj.tvhome

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.KeyEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Takes pictures of Google's hidden page and cuts the films and the app icons out of them. The pictures stay in memory;
 * only the app icons are kept, in this app's own files.
 */
class Projector(
    private val service: AccessibilityService, private val scope: CoroutineScope, private val bill: () -> Bill?, private val fresh: suspend () -> Bill?, private val window: () -> Int,
    private val play: (List<Film?>) -> Unit, private val iconsChanged: () -> Unit, private val failed: () -> Unit
) {
    private var films: List<Film?> = List(4) { null }
    /** What was left of the highlight, so that going back can show it at once. */
    private val past = ArrayDeque<Film>()
    private val prints = ArrayDeque<Pair<String, IntArray>>()
    private var made = 0
    private val icons = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
    private val sharp = mutableSetOf<String>()
    private val folder = File(service.filesDir, "apps").apply { mkdirs() }
    private var job: Job? = null
    private var until = 0L
    private var movedAt = 0L
    private var oldTitle = ""
    private var seen: Any? = null

    /** The large picture and its words have not come yet. */
    var waiting = false
        private set

    /** Every app on the page has its picture, or will have to do without. */
    fun knows(page: Bill) = page.apps?.cards.orEmpty().all { icon(it.words) != null }

    fun icon(name: String): Bitmap? = icons[name] ?: BitmapFactory.decodeFile(file(name).path)?.also { icons[name] = it }

    private fun file(name: String) = File(folder, name.filter(Char::isLetterOrDigit).ifEmpty { "app" } + ".png")

    /** The highlight went to another card. Roll the next screen forward now; Google's own pictures come half a second later. */
    fun moved(old: Bill?, now: Bill, key: Int) {
        if (now.onApps || now.dim || old == null || old.onApps || old.dim) return
        movedAt = SystemClock.uptimeMillis()
        oldTitle = old.title
        waiting = now.large && now.title == old.title
        if (old.shelf?.name != now.shelf?.name) { past.clear(); return }
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT && films[1] != null) {
            films[0]?.let { past.addLast(it); if (past.size > 30) past.removeFirst() }
            set(listOf(films[1], films[2], films[3], null))
        } else if (key == KeyEvent.KEYCODE_DPAD_LEFT) past.removeLastOrNull()?.let { set(listOf(it, films[0], films[1], films[2])) }
    }

    private fun set(now: List<Film?>) { films = now; play(now) }

    fun run(page: Bill) {
        val now = SystemClock.uptimeMillis()
        if (waiting && (page.title != oldTitle || now - movedAt > 1500)) waiting = false
        val what = listOf(page.shelf?.name, page.shelf?.cards, page.title, page.dim, page.onApps)
        if (what != seen) { seen = what; until = now + 2600 }
        if (now < until && job?.isActive != true) job = scope.launch { shoot() }
    }

    fun stop() { job?.cancel(); seen = null }

    private suspend fun shoot() {
        var misses = 0
        var same = 0
        while (SystemClock.uptimeMillis() < until) {
            val page = fresh() ?: return
            val shot = picture()
            if (shot == null) { if (++misses > 45) return failed(); delay(60); continue }
            misses = 0
            // While a row slides, its places and its pictures do not agree. So nothing may have moved from before to after.
            if (fresh() == page) { if (develop(shot, page)) same = 0 else same++ }
            shot.recycle()
            if (same >= 3 && !waiting) return
            delay(310)
        }
    }

    private suspend fun picture(): Bitmap? {
        val id = window().takeIf { it >= 0 } ?: return null
        return suspendCancellableCoroutine { k ->
            service.takeScreenshotOfWindow(id, service.mainExecutor, object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(r: AccessibilityService.ScreenshotResult) {
                    val b = Bitmap.wrapHardwareBuffer(r.hardwareBuffer, r.colorSpace)
                    r.hardwareBuffer.close()
                    if (k.isActive) k.resume(b)
                }
                override fun onFailure(e: Int) { if (k.isActive) k.resume(null) }
            })
        }
    }

    /** True when something new came out of it. */
    private suspend fun develop(shot: Bitmap, page: Bill): Boolean {
        val before = films
        val large = page.large && !waiting && !page.onApps
        val newIcons = mutableMapOf<String, Bitmap>()
        val now = withContext(Dispatchers.Default) {
            val soft = shot.copy(Bitmap.Config.ARGB_8888, false) ?: return@withContext null
            page.apps?.cards?.filter { it.art.top >= 0 && it.art.bottom <= 1075 && (page.onApps && it.words !in sharp || page.dim && icon(it.words) == null) }?.forEach { newIcons[it.words] = round(cut(soft, it.art, page.dim)) }
            val shown = if (page.onApps) null else (listOfNotNull(page.now) + page.next).map { card ->
                if (card.art.top < 0 || card.art.bottom > 1080) return@map null
                // The corners are round, so the edge is left out.
                val art = cut(soft, card.art.run { Box(left + width / 50, top + height / 50, right - width / 50, bottom - height / 50) }, page.dim)
                val print = print(art)
                val name = name(print)
                before.firstOrNull { it?.name == name && !it.large } ?: Film(name, art, false)
            }.let { it + List(4 - it.size) { null } }.toMutableList()
            if (shown != null) {
                val was = before[0]
                if (large) {
                    val art = cut(soft, DriveIn.LARGE, false)
                    page.now?.let { card -> page.over.forEach { wipe(art, cut(soft, card.art, false), it) } }
                    val name = shown[0]?.name.orEmpty()
                    shown[0] = if (was != null && was.large && was.name == name && apart(print(was.art), print(art)) < 3) was else Film(name, art, true)
                } else if (was != null && was.large && was.name == shown[0]?.name) shown[0] = was
            }
            soft.recycle()
            shown
        }
        if (newIcons.isNotEmpty()) {
            icons += newIcons
            if (page.onApps) sharp += newIcons.keys
            iconsChanged()
            scope.launch(Dispatchers.IO) { newIcons.forEach { (n, b) -> runCatching { file(n).outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } } }
        }
        if (now == null || bill()?.at != page.at) return newIcons.isNotEmpty()
        if (now.zip(films).all { (a, b) -> a === b }) return newIcons.isNotEmpty()
        set(now)
        return true
    }

    /** Google greys its rows to two thirds while the menu is highlighted; that is undone here. */
    private fun cut(from: Bitmap, b: Box, dim: Boolean): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(from, -b.left.toFloat(), -b.top.toFloat(), if (dim) lift else null)
        return out
    }
    private val lift = Paint().apply { colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setScale(1.527f, 1.527f, 1.527f, 1f) }) }

    /** Paints out white words at [over], from the small copy of the same picture. */
    private fun wipe(large: Bitmap, small: Bitmap, over: Box) {
        val left = maxOf(over.left, DriveIn.LARGE.left)
        val top = maxOf(over.top, DriveIn.LARGE.top)
        val w = minOf(over.right, DriveIn.LARGE.right) - left
        val h = minOf(over.bottom, DriveIn.LARGE.bottom) - top
        if (w < 8 || h < 8) return
        val whole = DriveIn.WHOLE
        val behind = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(behind).drawBitmap(small, null, RectF((whole.left - left).toFloat(), (whole.top - top).toFloat(), (whole.right - left).toFloat(), (whole.bottom - top).toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        val from = IntArray(w * h).also { behind.getPixels(it, 0, w, 0, 0, w, h) }
        val to = IntArray(w * h).also { large.getPixels(it, 0, w, left - DriveIn.LARGE.left, top - DriveIn.LARGE.top, w, h) }
        fun least(c: Int) = minOf(Color.red(c), Color.green(c), Color.blue(c))
        // On a bright picture white words cannot be told from what is behind them, so all of it there is replaced.
        val bright = from.sumOf { least(it).toLong() } / from.size > 120
        val word = BooleanArray(w * h) { bright || least(to[it]) > 205 && least(to[it]) - least(from[it]) > 25 }
        val out = to.copyOf()
        for (y in 0 until h) for (x in 0 until w) if (word[y * w + x])
            for (b in maxOf(0, y - 4)..minOf(h - 1, y + 4)) for (a in maxOf(0, x - 4)..minOf(w - 1, x + 4)) out[b * w + a] = from[b * w + a]
        large.setPixels(out, 0, w, left - DriveIn.LARGE.left, top - DriveIn.LARGE.top, w, h)
    }

    private fun round(b: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val r = b.width / 2f
        Canvas(out).drawCircle(r, r, r - 1f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        return out
    }

    // Google does not name the cards of its first row until they are highlighted, so they are told apart by their looks.
    private fun print(b: Bitmap): IntArray {
        val s = Bitmap.createScaledBitmap(b, 12, 7, true)
        return IntArray(84 * 3) { i -> val c = s.getPixel(i / 3 % 12, i / 3 / 12); when (i % 3) { 0 -> Color.red(c); 1 -> Color.green(c); else -> Color.blue(c) } }
    }
    private fun apart(a: IntArray, b: IntArray) = a.indices.sumOf { abs(a[it] - b[it]) } / a.size
    private fun name(p: IntArray): String = synchronized(prints) {
        prints.minByOrNull { apart(it.second, p) }?.takeIf { apart(it.second, p) < 18 }?.first ?: "film ${made++}".also {
            prints.addLast(it to p)
            if (prints.size > 60) prints.removeFirst()
        }
    }
}
