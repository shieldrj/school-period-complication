package com.shieldrj.tvhome

import java.time.Instant
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin

// Where the sun is, and the colors it gives the picture. No Android in this file.

/** [height] is in degrees above the horizon. */
data class Sun(val height: Double, val rising: Boolean) {
    companion object {
        fun at(now: Instant, lat: Double, lon: Double): Sun {
            fun h(t: Instant): Double {
                val d = (t.epochSecond / 86400.0) - 10957.5
                val g = Math.toRadians((357.529 + 0.98560028 * d) % 360)
                val q = 280.459 + 0.98564736 * d
                val l = Math.toRadians(q + 1.915 * sin(g) + 0.020 * sin(2 * g))
                val e = Math.toRadians(23.439)
                val dec = asin(sin(e) * sin(l))
                val ra = kotlin.math.atan2(cos(e) * sin(l), cos(l))
                val sidereal = Math.toRadians((280.46062 + 360.98564737 * d + lon) % 360)
                val p = Math.toRadians(lat)
                return asin(sin(p) * sin(dec) + cos(p) * cos(dec) * cos(sidereal - ra)) * 180 / PI
            }
            return Sun(h(now), h(now.plusSeconds(300)) > h(now))
        }
    }
}

/** Every color in the picture. [lights] is 0 by day and 1 at night. */
data class Palette(val sky: List<Int>, val ridge: Int, val far: Int, val near: Int, val hill: Int, val stone: Int, val dome: Int, val warm: Int, val soft: Int, val lights: Float) {
    companion object {
        private fun c(hex: Long) = (0xFF000000 or hex).toInt()
        val NIGHT = Palette(listOf(c(0x090D20), c(0x111733), c(0x1E2547), c(0x3A3358)), c(0x1B2040), c(0x141832), c(0x090B18), c(0x06070F), c(0xB9A88F), c(0x5E4A3A), c(0xFFC88A), c(0xB9BFD6), 1f)
        val DAWN = Palette(listOf(c(0x232E5A), c(0x54507E), c(0x9A6480), c(0xE3A184)), c(0x4C4870), c(0x34365C), c(0x1B1D38), c(0x121326), c(0xE2CFC4), c(0x86664F), c(0xFFD2A0), c(0xDCD3E4), .7f)
        val DAY = Palette(listOf(c(0x17467A), c(0x2A669B), c(0x4380AB), c(0xA3C2CC)), c(0x55728A), c(0x3F5F7C), c(0x1F3A56), c(0x26392F), c(0xF1E9DC), c(0x9A7A58), c(0xFFE3AE), c(0xDCE9F2), 0f)
        val DUSK = Palette(listOf(c(0x17163A), c(0x553163), c(0xB3525A), c(0xE08A4A)), c(0x6B3B62), c(0x3B2550), c(0x1D1430), c(0x120D20), c(0xE9D9C6), c(0x8D6A4C), c(0xFFC88A), c(0xD9C6DA), .9f)
        private val GRAY = listOf(c(0x36424F), c(0x4B5864), c(0x5F6C77), c(0x8A959B))

        /** [gray] is how much cloud: 0 for none, 1 for a wet, dark day. */
        fun at(sun: Sun, gray: Float): Palette {
            val edge = if (sun.rising) DAWN else DUSK
            val h = sun.height.toFloat()
            val clear = when {
                h <= -12 -> NIGHT
                h < -4 -> mix(NIGHT, edge, (h + 12) / 8)
                h <= 3 -> edge
                h < 12 -> mix(edge, DAY, (h - 3) / 9)
                else -> DAY
            }
            // Clouds take the color out of the sky, but at night there is little to take.
            val much = gray * (1 - .75f * clear.lights)
            return clear.copy(sky = clear.sky.zip(GRAY) { a, b -> mix(a, b, much) }, ridge = mix(clear.ridge, GRAY[0], much * .7f))
        }

        fun mix(a: Palette, b: Palette, t: Float) = Palette(
            a.sky.zip(b.sky) { x, y -> mix(x, y, t) }, mix(a.ridge, b.ridge, t), mix(a.far, b.far, t), mix(a.near, b.near, t), mix(a.hill, b.hill, t),
            mix(a.stone, b.stone, t), mix(a.dome, b.dome, t), mix(a.warm, b.warm, t), mix(a.soft, b.soft, t), a.lights + (b.lights - a.lights) * t
        )

        fun mix(a: Int, b: Int, t: Float): Int {
            fun part(shift: Int) = ((a ushr shift and 255) + ((b ushr shift and 255) - (a ushr shift and 255)) * t).toInt().coerceIn(0, 255) shl shift
            return (255 shl 24) or part(16) or part(8) or part(0)
        }
    }
}
