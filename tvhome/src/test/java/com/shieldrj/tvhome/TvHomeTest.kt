package com.shieldrj.tvhome

import com.shieldrj.myday.Event
import com.shieldrj.myday.Game
import com.shieldrj.myday.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TvHomeTest {
    private val la = ZoneId.of("America/Los_Angeles")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(la).toInstant()

    // --- Reading Google's home screen. The places are the ones measured on the TV on 2026-12-31. ----

    private class Page { val nodes = mutableListOf<Node>()
        fun add(kind: String, text: String, l: Int, t: Int, r: Int, b: Int, parent: Int = 0, id: String = "", focus: Boolean = false, sel: Boolean = false): Int {
            nodes += Node(kind, id, text, Box(l, t, r, b), focus, sel, if (nodes.isEmpty()) -1 else parent); return nodes.lastIndex
        }
    }
    private fun page(build: Page.() -> Unit) = HomeScreen.read(Page().apply { add("FrameLayout", "", 0, 0, 1920, 1080); build() }.nodes)
    private fun Page.menu(focus: Boolean) { add("LinearLayout", "", 436, 72, 586, 144, id = "x:id/top_nav_tab", focus = focus); add("TextView", "Home", 468, 84, 558, 132, sel = true) }
    private fun Page.banner(l: Int, t: Int, r: Int, b: Int, focus: Boolean = false) { val n = add("ViewGroup", "Sponsored. Now on Something. Watch now", l, t, r, b, focus = focus); add("TextView", "Sponsored", l, t, l + 140, t + 35, n, sel = true) }

    @Test fun `at the top the panel ends just above the first row`() {
        val look = page { banner(116, 362, 940, 576); add("TextView", "Top picks for you", 116, 585, 391, 630); add("GridView", "Top picks for you", 0, 639, 1920, 843); menu(true) }
        assertEquals(581, look.panelBottom)
        assertTrue(look.onMenu)
        assertFalse(look.onAd)
        assertEquals("the banner is not a card", emptyList<Box>(), look.cards)
    }

    @Test fun `the menu, the suggestions and the apps show through`() {
        val look = page {
            banner(116, 362, 940, 576); add("TextView", "Top picks for you", 116, 585, 391, 630)
            val a = add("GridView", "Top picks for you", 0, 639, 1920, 843); add("View", "", 116, 655, 422, 827, a); add("View", "", 1846, 655, 1920, 827, a)
            add("TextView", "Your apps", 116, 836, 277, 881); val b = add("GridView", "Your apps", 0, 890, 1920, 1074); add("View", "Netflix", 116, 906, 268, 1074, b)
            add("ImageView", "Account", 116, 68, 196, 148); menu(true); add("Button", "Screensaver", 1023, 76, 1087, 140); add("Button", "News", 1103, 76, 1167, 140)
        }
        assertEquals(listOf(Box(110, 62, 202, 154), Box(428, 64, 594, 152), Box(1011, 64, 1179, 152), Box(116, 655, 422, 827), Box(1846, 655, 1920, 827), Box(116, 906, 268, 1058)), look.holes.boxes)
        assertEquals(listOf("Top picks for you", "Your apps"), look.holes.labels.map { it.first })
    }

    @Test fun `the highlight on the banner is noticed`() {
        val look = page { banner(116, 636, 693, 768, focus = true); add("GridView", "Top picks for you", 0, 1033, 1920, 1080); menu(false) }
        assertTrue(look.onAd)
        assertNull(look.panelBottom)
        assertNotNull(look.firstRow)
    }

    @Test fun `among the suggestions the panel is gone`() {
        val look = page { add("TextView", "Top picks for you", 116, 646, 391, 691); val g = add("GridView", "Top picks for you", 0, 700, 1920, 904); add("View", "", 116, 716, 422, 888, g, focus = true) }
        assertNull(look.panelBottom)
        assertTrue(look.onFirstRow)
        assertFalse(look.onMenu)
    }

    @Test fun `a sponsored card is covered whole, and lower rows are not the first`() {
        val look = page {
            add("GridView", "Your apps", 0, 0, 1920, 81)
            add("TextView", "Continue watching", 116, 148, 423, 193)
            val g = add("GridView", "Continue watching", 0, 224, 1920, 477); add("View", "A show", 116, 240, 508, 477, g, focus = true)
            val list = add("View", "", 0, 0, 1920, 1080)
            val card = add("ViewGroup", "", 116, 602, 1804, 958, list); val words = add("ViewGroup", "", 784, 690, 1700, 930, card); add("TextView", "Sponsored", 784, 700, 904, 734, words)
        }
        assertEquals(listOf(Box(116, 602, 1804, 958)), look.cards)
        assertFalse(look.onCard)
        assertFalse(look.onFirstRow)
        assertNull(look.panelBottom)
    }

    @Test fun `other tabs and other pages are left alone`() {
        assertEquals(Look(), page { })
        assertNull(page { add("LinearLayout", "", 618, 72, 679, 144, id = "x:id/top_nav_tab", focus = true); add("TextView", "Home", 468, 84, 558, 132); add("TextView", "News", 116, 585, 391, 630); add("GridView", "News", 0, 639, 1920, 843) }.panelBottom)
    }

    // --- The receiver ----------------------------------------------------------------------------

    @Test fun `the receiver's answers become words`() {
        fun words(vararg l: String) = Sound.parse(l.toList())?.words
        assertEquals("Dolby", words("PWON", "MSDOLBY AUDIO-DSUR", "PSDRC OFF"))
        assertEquals("Stereo", words("PWON", "MSSTEREO", "MSSMART0", "MSQUICK0"))
        assertEquals("Off", words("PWSTANDBY"))
        assertEquals("Multi ch in", words("PWON", "MSMULTI CH IN"))
        assertNull(words("MSSTEREO"))
    }

    // --- The words -------------------------------------------------------------------------------

    private fun event(title: String, from: String, to: String) = Event(1, title, at(from), at(to), false)
    private val now = at("2027-01-07T09:30")

    @Test fun `today comes first and later days are named`() {
        val (rows, more) = Board.rows(listOf(event("Dentist", "2027-01-07T13:30", "2027-01-07T14:00"), event("Dinner", "2027-01-09T19:00", "2027-01-09T21:00")), now, la)
        assertEquals(listOf(Row("1:30", "Dentist", true), Row("Sat 7:00 PM", "Dinner", false)), rows)
        assertEquals("", more)
    }

    @Test fun `a full day says how much is left out`() {
        val (rows, more) = Board.rows((10..15).map { event("E$it", "2027-01-07T$it:00", "2027-01-07T$it:30") }, now, la)
        assertEquals(3, rows.size)
        assertEquals("3 more today", more)
    }

    @Test fun `an empty day says so`() = assertEquals(listOf(Row("", "Nothing else today", true)), Board.rows(emptyList(), now, la).first)

    @Test fun `the game reads in every phase`() {
        val g = Game("1", at("2027-01-10T10:00"), true, Phase.BEFORE, 0, 0, "Ravens", "BAL", "", "", null)
        fun board(g: Game?) = Board.of(now, la, null, null, null, emptyList(), g, null).let { listOf(it.gameTop, it.gameBig, it.gameLow) }
        assertEquals(listOf("Next Bengals game", "Sunday 10:00 AM", "vs Ravens"), board(g))
        assertEquals("Sunday time not set", board(g.copy(timeSet = false))[1])
        assertEquals("Today 5:15 PM", board(g.copy(kickoff = at("2027-01-07T17:15")))[1])
        assertEquals(listOf("Bengals, 3rd 8:03", "CIN 17, BAL 14", "2nd & 6"), board(g.copy(phase = Phase.LIVE, us = 17, them = 14, clock = "3rd 8:03", down = "2nd & 6")))
        assertEquals("No game listed", board(null)[1])
    }

    // --- The sun ---------------------------------------------------------------------------------

    @Test fun `the sun is where it should be over Los Angeles`() {
        fun sun(s: String) = Sun.at(at(s), 34.05, -118.24)
        // Sunset on December 31, 2026 is at 4:54 PM, and sunrise at 6:58 AM. The sun's edge touches at -0.8 degrees.
        assertEquals(-0.8, sun("2026-12-31T16:54").height, 0.5)
        assertFalse(sun("2026-12-31T16:54").rising)
        assertEquals(-0.8, sun("2026-12-31T06:58").height, 0.5)
        assertTrue(sun("2026-12-31T06:58").rising)
        assertEquals(79.4, sun("2027-06-21T12:55").height, 0.5)
    }

    @Test fun `the sky is night, dusk and day in turn`() {
        assertEquals(Palette.NIGHT, Palette.at(Sun(-30.0, false), 0f))
        assertEquals(Palette.DUSK, Palette.at(Sun(0.0, false), 0f))
        assertEquals(Palette.DAWN, Palette.at(Sun(0.0, true), 0f))
        assertEquals(Palette.DAY, Palette.at(Sun(50.0, false), 0f))
    }
}
