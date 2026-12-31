package com.shieldrj.tvhome

import com.shieldrj.myday.Game
import com.shieldrj.myday.Phase
import com.shieldrj.myday.Sky
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** The places and the way Google words things are the ones read on the TV on 2026-12-31. The names are made up or public. */
class DriveInTest {
    private class Page { val nodes = mutableListOf(Node("FrameLayout", "", "", Box(0, 0, 1920, 1080), false, false, -1))
        fun add(kind: String, text: String, l: Int, t: Int, r: Int, b: Int, parent: Int = 0, id: String = "", focus: Boolean = false, sel: Boolean = false): Int {
            nodes += Node(kind, id, text, Box(l, t, r, b), focus, sel, parent); return nodes.lastIndex
        }
        fun row(name: String, top: Int, bottom: Int, wide: Int, gap: Int, focus: Int = -1, words: (Int) -> String = { "Column ${it + 1}" }) {
            val g = add("GridView", name, 0, top, 1920, minOf(bottom, 1080)); var x = 116; var i = 0
            while (x < 1920) { add("View", words(i), x, top + 16, minOf(x + wide, 1920), minOf(bottom, 1080), g, focus = i == focus); x += wide + gap; i++ }
        }
    }
    private fun page(build: Page.() -> Unit) = DriveIn.read(Page().apply(build).nodes)
    private val names = listOf("Netflix", "Prime Video", "TV", "YouTube", "Freeplay", "Disney+", "Jellyfin", "Core", "Hulu", "Tubi")

    @Test fun `a highlighted suggestion is on the big screen with the next three behind it`() {
        val b = page {
            row("Top picks for you", 700, 904, 306, 40, focus = 0); row("Your apps", 991, 1100, 152, 30) { names[it] }
            val logo = add("FrameLayout", "The Batman", 116, 132, 1356, 308); add("ImageView", "The Batman", 116, 132, 836, 308, logo)
            add("TextView", "HBO Max", 116, 328, 255, 368)
            add("TextView", "When political figures are murdered in Gotham City, an investigation unveils a dark web", 116, 392, 980, 473)
            add("LinearLayout", "fresh rating: 85% on Rotten Tomatoes", 116, 489, 234, 540); add("TextView", "85%", 164, 497, 218, 532)
            add("LinearLayout", "rating: 7.8 on IMDb", 254, 489, 367, 540); add("TextView", "7.8", 318, 497, 351, 532)
            add("LinearLayout", "Content rating: PG-13", 407, 494, 517, 534); add("TextView", "PG-13", 407, 494, 517, 534)
            add("TextView", "Action", 557, 497, 638, 532); add("TextView", "2022", 678, 497, 742, 532); add("TextView", "2 hr 56 min", 782, 497, 921, 532)
            add("TextView", "Brooding, Thrilling, and Gritty", 168, 564, 612, 604)
        }!!
        assertEquals(Box(116, 716, 422, 888), b.now!!.art)
        assertEquals(listOf(462, 808, 1154), b.next.map { it.art.left })
        assertEquals("The Batman" to "HBO Max, 85% on Rotten Tomatoes, Action, 2022", DriveIn.caption(b, "Top picks for you"))
        assertFalse(b.dim); assertFalse(b.onApps); assertTrue(b.large)
        assertEquals("the apps are cut off by the edge but still in order", names, b.apps!!.cards.map { it.words })
    }

    @Test fun `with the apps highlighted the films stay`() {
        val b = page { row("Your apps", 224, 408, 152, 30, focus = 3) { names[it] }; row("Continue watching", 575, 828, 392, 40) { "Show $it, YouTube • Someone" } }!!
        assertTrue(b.onApps)
        assertEquals(3, b.apps!!.at)
        assertEquals("", b.title)
        assertEquals(Box(662, 240, 814, 392), b.apps!!.cards[3].art)
    }

    @Test fun `a lower row plays too, without a large picture`() {
        val b = page { row("Your apps", 0, 81, 152, 30) { names[it] }; row("Continue watching", 224, 477, 392, 40, focus = 1) { "The Airport Lounge Race, YouTube • Wendover Productions, 27 percent watched, RESUME now" } }!!
        assertFalse(b.large)
        assertEquals(Box(548, 240, 940, 460), b.now!!.art)
        assertEquals(2, b.next.size)
        assertEquals("The Airport Lounge Race" to "Continue watching: YouTube, Wendover Productions, 27% watched", DriveIn.caption(b, "Top picks for you"))
    }

    @Test fun `the menu is read in order while it is highlighted`() {
        val b = page {
            row("Top picks for you", 639, 843, 306, 40)
            add("ImageView", "Logged in as Sam, click to choose an account", 116, 68, 196, 148)
            for ((i, n) in listOf("Gemini", "Home", "Live").withIndex()) { val x = 240 + i * 180; val t = add("LinearLayout", "", x, 72, x + 150, 144, id = "x:id/top_nav_tab", focus = n == "Home"); add("TextView", n, x + 30, 84, x + 120, 132, t, sel = n == "Home") }
            add("Button", "There are 3 notifications. Open settings", 1103, 76, 1167, 140)
        }!!
        assertEquals(listOf(Tab("Account", false), Tab("Gemini", false), Tab("Home", true), Tab("Live", false), Tab("Settings", false)), b.menu)
        assertTrue(b.dim)
        assertEquals(116, b.now!!.art.left)
    }

    @Test fun `the open tab is only believed when the page says it`() {
        fun tab(vararg selected: Boolean) = DriveIn.tab(Page().apply { listOf("Home", "Live").forEachIndexed { i, n -> val t = add("LinearLayout", "", 240 + i * 180, 72, 390 + i * 180, 144, id = "x:id/top_nav_tab"); add("TextView", n, 260 + i * 180, 84, 370 + i * 180, 132, t, sel = selected[i]) } }.nodes)
        assertEquals("Home", tab(true, false))
        assertEquals("Live", tab(false, true))
        assertNull("no tab is marked while the highlight leaves the menu", tab(false, false))
    }

    @Test fun `a page without rows is not the drive-in`() = assertNull(page { add("TextView", "Cast & Crew", 116, 800, 400, 840) })

    @Test fun `the lower rows' one-breath words come apart`() {
        assertEquals("Bee Movie" to "The Roku Channel, 49% on Rotten Tomatoes", DriveIn.split("Bee Movie, The Roku Channel, rotten rating: 49% on Rotten Tomatoes"))
        assertEquals("Man vs. Wild" to "Pluto TV", DriveIn.split("Man vs. Wild, Pluto TV"))
        assertEquals("The Good, the Bad and the Ugly" to "Pluto TV", DriveIn.split("The Good, the Bad and the Ugly, Pluto TV"))
        assertEquals("Picks for EVERY Game" to "CBS Sports, 141K views, 1 day ago", DriveIn.split("Picks for EVERY Game, Released 1 day ago on channel CBS Sports with 141K views, Duration 52 minutes"))
        assertEquals("One Word" to "", DriveIn.split("One Word"))
    }

    @Test fun `the lamps follow the highlight and never run past the end`() {
        assertEquals(0, DriveIn.lamps(10, -1, 3))
        assertEquals(0, DriveIn.lamps(10, 5, 0))
        assertEquals(1, DriveIn.lamps(10, 6, 0))
        assertEquals(4, DriveIn.lamps(10, 9, 3))
        assertEquals(2, DriveIn.lamps(10, 2, 4))
        assertEquals(0, DriveIn.lamps(4, 3, 0))
    }

    private val la = ZoneId.of("America/Los_Angeles")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(la).toInstant()
    private val now = at("2027-01-07T09:30")
    private val board = Board("61°", "Light rain", "High 63°", "", listOf("12 PM" to "64", "2 PM" to "67"), "", listOf(Row("", "Nothing else today", true), Row("Sun 8:30", "Book club", false)), "", "", "", "", "Dolby", Sky.RAIN, "9:30")
    private val game = Game("1", at("2027-01-07T17:15"), true, Phase.BEFORE, 0, 0, "Ravens", "BAL", "", "", null)

    @Test fun `the sign says the day, the weather, the game and what is next`() {
        val s = Sign.of(now, la, board, game)
        assertEquals(listOf("THURSDAY JAN 7", "!61° LIGHT RAIN", "BENGALS RAVENS 5:15", "SUN 8:30 BOOK CLUB"), s.face)
        assertEquals(listOf("HIGH 63°", "12PM 64  2PM 67"), s.back)
        assertEquals("SOUND: DOLBY", s.sound)
    }

    @Test fun `a warning, and a day with more on it, go on the back`() {
        val s = Sign.of(now, la, board.copy(alert = "Flood Watch", rows = listOf(Row("1:30", "Dentist", true), Row("3:00", "Haircut", true)), more = "2 more today"), null)
        assertEquals("1:30 DENTIST", s.face[3])
        assertEquals("NO BENGALS GAME LISTED", s.face[2])
        assertEquals(listOf("!FLOOD WATCH", "HI 63°  12PM 64  2PM 67", "3:00 HAIRCUT", "2 MORE TODAY"), s.back)
    }

    @Test fun `the game reads in every phase on the sign`() {
        assertEquals("Bengals BAL Sun 10:00", Sign.game(game.copy(kickoff = at("2027-01-10T10:00")), now, la))
        assertEquals("Bengals BAL Sun", Sign.game(game.copy(kickoff = at("2027-01-10T10:00"), timeSet = false), now, la))
        assertEquals("Bengals BAL Sep 12", Sign.game(game.copy(kickoff = at("2027-09-12T10:00")), now, la))
        assertEquals("CIN 17 BAL 14  3rd 8:03", Sign.game(game.copy(phase = Phase.LIVE, us = 17, them = 14, clock = "3rd 8:03"), now, la))
    }
}
